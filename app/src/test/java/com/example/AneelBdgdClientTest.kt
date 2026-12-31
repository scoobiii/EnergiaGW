package com.example

import com.example.energy_data_br.remote.AneelBdgdClient
import com.example.energy_data_br.remote.AneelBdgdStatus
import com.example.energy_data_br.remote.BdgdLayerSpec
import com.example.energy_data_br.remote.BdgdPackageSummary
import com.example.energy_data_br.remote.BdgdResourceItem
import com.example.energy_data_br.remote.CkanPortalSource
import com.example.energy_data_br.remote.VoltageChainStage
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AneelBdgdClientTest {

    @Test
    fun companionConstantsSourcesAndDictionaries() {
        assertEquals("https://dadosabertos-aneel.opendata.arcgis.com", AneelBdgdClient.PORTAL_ARCGIS_URL)
        assertEquals("BDGD Enel_SP", AneelBdgdClient.DEFAULT_QUERY)
        assertTrue(AneelBdgdClient.CKAN_BASE_URL.startsWith("https://dadosabertos.aneel.gov.br/"))
        assertTrue(AneelBdgdClient.ONS_CKAN_BASE_URL.startsWith("https://dados.ons.org.br/"))

        val layers: List<BdgdLayerSpec> = AneelBdgdClient.coreLayers
        assertEquals(6, layers.size)
        assertEquals(
            setOf("SUB", "CTMT", "SSDMT", "UNTRMT", "SSDAT", "UNTRAT"),
            layers.map { it.code }.toSet()
        )
        assertTrue(layers.all { it.title.isNotBlank() && it.voltageRole.isNotBlank() })

        // Verify all 4 CKAN sources, presets, dictionaries, and metadata properties
        CkanPortalSource.entries.forEach { src ->
            assertTrue(src.label.isNotBlank())
            assertTrue(src.titlePt.isNotBlank())
            assertTrue(src.subtitlePt.isNotBlank())
            assertTrue(src.baseUrl.startsWith("https://"))
            assertTrue(src.portalUrl.startsWith("https://"))
            assertTrue(src.defaultQuery.isNotBlank())
            assertTrue(src.dictionaryTitle.isNotBlank())
            val presets = AneelBdgdClient.presetsFor(src)
            assertTrue(presets.isNotEmpty())
            val dict = AneelBdgdClient.dictionaryFor(src)
            assertTrue(dict.isNotEmpty())
            assertTrue(dict.all { it.code.isNotBlank() && it.title.isNotBlank() && it.voltageRole.isNotBlank() })
        }

        // Verify 6-stage ONS -> 88 kV -> 13,8 kV -> 440/380/220 V voltage hierarchy
        val stages: List<VoltageChainStage> = AneelBdgdClient.voltageChainStages
        assertEquals(6, stages.size)
        assertTrue(stages.first().level.contains("500"))
        assertTrue(stages.last().level.contains("440 / 380 / 220 V"))
        assertTrue(stages.all { it.role.isNotBlank() && it.operatorAndSource.isNotBlank() && it.colorHex != 0L })

        // formatBytes coverage
        assertNull(AneelBdgdClient.formatBytes(null))
        assertNull(AneelBdgdClient.formatBytes(0L))
        assertNull(AneelBdgdClient.formatBytes(-10L))
        assertEquals("512 B", AneelBdgdClient.formatBytes(512L))
        assertEquals("2 KB", AneelBdgdClient.formatBytes(2048L))
        assertEquals("1.5 MB", AneelBdgdClient.formatBytes(1_572_864L))

        val defaultUrl = AneelBdgdClient.buildSearchUrl("  BDGD Enel_SP  ")
        assertTrue(defaultUrl.startsWith("${AneelBdgdClient.CKAN_BASE_URL}?q=BDGD+Enel_SP&rows=8"))

        val clampedLow = AneelBdgdClient.buildSearchUrl("CPFL", rows = 0, baseUrl = "http://127.0.0.1:9/search")
        assertEquals("http://127.0.0.1:9/search?q=CPFL&rows=1", clampedLow)

        val clampedHigh = AneelBdgdClient.buildSearchUrl("Cemig", rows = 99, baseUrl = "http://127.0.0.1:9/search")
        assertEquals("http://127.0.0.1:9/search?q=Cemig&rows=20", clampedHigh)
    }

    @Test
    fun parseCkanResponseHandlesValidationAndFallbacks() {
        val client = AneelBdgdClient()

        assertTrue(client.parseCkanResponse("q", "not-json", 10L).isFailure)
        assertTrue(client.parseCkanResponse("q", """{"success":false}""", 10L, CkanPortalSource.ANEEL_SIGA).isFailure)
        assertTrue(client.parseCkanResponse("q", """{"success":true}""", 10L, CkanPortalSource.ANEEL_SIGET).isFailure)
        assertTrue(client.parseCkanResponse("q", """{"success":true,"result":{"count":0}}""", 10L, CkanPortalSource.ONS_REDE).isFailure)

        val richPayload = """
            {
              "success": true,
              "result": {
                "count": 3,
                "results": [
                  "not-an-object",
                  {
                    "name": "bdgd-enel-sp-2025",
                    "title": "BDGD Enel SP 2025",
                    "metadata_modified": "2026-12-01T12:00:00",
                    "resources": [
                      "skip-me",
                      {"url": "   "},
                      {
                        "name": "Arquivo GDB",
                        "format": "gdb",
                        "url": "https://dadosabertos.aneel.gov.br/dataset/enel.gdb.zip",
                        "size": 1048576
                      },
                      {
                        "name": "",
                        "description": "Descrição fallback",
                        "format": "csv",
                        "url": "https://dadosabertos.aneel.gov.br/dataset/meta.csv",
                        "size": 0
                      },
                      {
                        "name": "",
                        "description": "",
                        "format": "",
                        "url": "https://dadosabertos.aneel.gov.br/dataset/raw.bin",
                        "size": null
                      }
                    ]
                  },
                  {
                    "name": "",
                    "id": "fallback-id",
                    "title": "",
                    "metadata_modified": ""
                  }
                ]
              }
            }
        """.trimIndent()

        val loaded = client.parseCkanResponse("BDGD Enel_SP", richPayload, 42L, CkanPortalSource.ANEEL_SIGET).getOrThrow()
        assertEquals("BDGD Enel_SP", loaded.query)
        assertEquals(CkanPortalSource.ANEEL_SIGET, loaded.source)
        assertEquals(3, loaded.totalMatched)
        assertEquals(42L, loaded.latencyMs)
        assertEquals(64, loaded.payloadSha256.length)
        assertTrue(loaded.fetchedAtMillis > 0L)
        assertEquals(2, loaded.packages.size)

        val firstPkg: BdgdPackageSummary = loaded.packages[0]
        assertEquals("bdgd-enel-sp-2025", firstPkg.id)
        assertEquals("BDGD Enel SP 2025", firstPkg.title)
        assertEquals("2026-12-01T12:00:00", firstPkg.metadataModified)
        assertEquals(3, firstPkg.resources.size)

        val r0: BdgdResourceItem = firstPkg.resources[0]
        assertEquals("Arquivo GDB", r0.name)
        assertEquals("GDB", r0.format)
        assertEquals(1048576L, r0.sizeBytes)

        val r1 = firstPkg.resources[1]
        assertEquals("Descrição fallback", r1.name)
        assertEquals("CSV", r1.format)
        assertNull(r1.sizeBytes)

        val r2 = firstPkg.resources[2]
        assertEquals("Recurso", r2.name)
        assertEquals("N/D", r2.format)
        assertNull(r2.sizeBytes)

        val secondPkg = loaded.packages[1]
        assertEquals("fallback-id", secondPkg.id)
        assertEquals("Pacote SIGET", secondPkg.title)
        assertTrue(secondPkg.resources.isEmpty())
    }

    @Test
    fun searchPackagesHandlesSuccessErrorsAndDefaults() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        var lastQuery = ""

        server.createContext("/ok") { ex ->
            lastQuery = ex.requestURI.rawQuery.orEmpty()
            val body = """
                {
                  "success": true,
                  "result": {
                    "count": 1,
                    "results": [
                      {
                        "name": "siga-test",
                        "title": "SIGA Teste Loopback",
                        "metadata_modified": "2026-12-30T00:00:00",
                        "resources": [
                          {
                            "name": "Dicionário",
                            "format": "pdf",
                            "url": "https://dadosabertos.aneel.gov.br/doc.pdf",
                            "size": 2048
                          }
                        ]
                      }
                    ]
                  }
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/err500") { ex ->
            val body = "internal error".toByteArray()
            ex.sendResponseHeaders(500, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val client = AneelBdgdClient()

            // Verify sealed interface singletons
            assertEquals(AneelBdgdStatus.Idle, AneelBdgdStatus.Idle)
            assertEquals(AneelBdgdStatus.Loading, AneelBdgdStatus.Loading)

            // Rejected non-HTTPS / non-loopback endpoint
            val rejected = client.searchPackages(query = "SIGA", baseUrl = "http://example.com/api", source = CkanPortalSource.ANEEL_SIGA)
            assertTrue(rejected is AneelBdgdStatus.Error)
            assertTrue((rejected as AneelBdgdStatus.Error).reason.contains("rejeitada"))

            // Blank query falls back to source.defaultQuery
            val okSiga = client.searchPackages(query = "   ", baseUrl = "http://127.0.0.1:$port/ok", source = CkanPortalSource.ANEEL_SIGA)
            assertTrue(okSiga is AneelBdgdStatus.Loaded)
            assertEquals("SIGA", (okSiga as AneelBdgdStatus.Loaded).query)
            assertEquals(CkanPortalSource.ANEEL_SIGA, okSiga.source)
            assertTrue(lastQuery.contains("q=SIGA"))
            assertEquals(1, okSiga.packages.size)

            // HTTP 500 error for ONS
            val httpErr = client.searchPackages(query = "subestacao", baseUrl = "http://127.0.0.1:$port/err500", source = CkanPortalSource.ONS_REDE)
            assertTrue(httpErr is AneelBdgdStatus.Error)
            assertTrue((httpErr as AneelBdgdStatus.Error).reason.contains("HTTP 500"))
            assertTrue(httpErr.reason.contains("ONS"))

            // Default args via offline OkHttp interceptor (HTTP 503) — also exercises baseUrl == null -> source.baseUrl
            var requestedHost = ""
            val interceptorClient = AneelBdgdClient(
                httpClient = OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        requestedHost = chain.request().url.host
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Unavailable")
                            .body("unavailable".toResponseBody(null))
                            .build()
                    }
                    .build()
            )
            val defaultResult = interceptorClient.searchPackages()
            assertTrue(defaultResult is AneelBdgdStatus.Error)
            assertEquals("dadosabertos.aneel.gov.br", requestedHost)

            val onsResult = interceptorClient.searchPackages(query = "subestacao", source = CkanPortalSource.ONS_REDE)
            assertTrue(onsResult is AneelBdgdStatus.Error)
            assertEquals("dados.ons.org.br", requestedHost)

            // IOException without message exercises fallback simpleName branch
            val nullMsgClient = AneelBdgdClient(
                httpClient = OkHttpClient.Builder()
                    .addInterceptor { throw IOException() }
                    .build()
            )
            val ioErr = nullMsgClient.searchPackages(baseUrl = "http://127.0.0.1:$port/ok")
            assertTrue(ioErr is AneelBdgdStatus.Error)
            assertEquals("IOException", (ioErr as AneelBdgdStatus.Error).reason)
        } finally {
            server.stop(0)
        }
    }
}
