package com.example

import com.example.telemetry.GitHubDownloadsStatus
import com.example.telemetry.GitHubReleaseAsset
import com.example.telemetry.GitHubReleaseStats
import com.example.telemetry.GitHubReleasesClient
import com.example.telemetry.TelemetryAnalyzer
import com.example.telemetry.TelemetryCategory
import com.example.telemetry.TelemetryEventRecord
import com.example.telemetry.TelemetryExporter
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
class TelemetryAndReleasesTest {

    @Test
    fun analyzerHandlesEmptyHealthyAndFrictionEvents() {
        val empty = TelemetryAnalyzer.summarize(emptyList())
        assertEquals(0, empty.totalEvents)
        assertNull(empty.avgLatencyMs)
        assertTrue(empty.recommendations.first().contains("Nenhum evento"))

        val healthy = TelemetryAnalyzer.summarize(
            listOf(
                TelemetryEventRecord(
                    id = 1,
                    category = TelemetryCategory.NAVIGATION,
                    actionKey = "tab:OVERVIEW",
                    detail = "aberta",
                    isError = false,
                    latencyMs = null,
                    createdAtMillis = 100L
                )
            )
        )
        assertEquals(1, healthy.totalEvents)
        assertNull(healthy.avgLatencyMs)
        assertTrue(healthy.frictionPoints.isEmpty())
        assertTrue(healthy.recommendations.first().contains("Sem atritos"))

        val friction = TelemetryAnalyzer.summarize(
            listOf(
                TelemetryEventRecord(
                    id = 1,
                    category = TelemetryCategory.NETWORK,
                    actionKey = "overpass:osm_ethanol_br",
                    detail = "Timeout",
                    isError = true,
                    latencyMs = 2500L,
                    createdAtMillis = 10L
                ),
                TelemetryEventRecord(
                    id = 2,
                    category = TelemetryCategory.NETWORK,
                    actionKey = "overpass:osm_ethanol_br",
                    detail = "Lento",
                    isError = false,
                    latencyMs = 2100L,
                    createdAtMillis = 20L
                ),
                TelemetryEventRecord(
                    id = 3,
                    category = TelemetryCategory.LAYER,
                    actionKey = "oim_layer:ETHANOL",
                    detail = "sem camada nativa",
                    isError = false,
                    latencyMs = 50L,
                    createdAtMillis = 30L
                ),
                TelemetryEventRecord(
                    id = 4,
                    category = TelemetryCategory.MAP,
                    actionKey = "map_mode:SCHEMATIC",
                    detail = "offline",
                    isError = false,
                    latencyMs = null,
                    createdAtMillis = 40L
                ),
                TelemetryEventRecord(
                    id = 5,
                    category = TelemetryCategory.MAP,
                    actionKey = "map_mode:SCHEMATIC",
                    detail = "offline 2",
                    isError = false,
                    latencyMs = -5L,
                    createdAtMillis = 50L
                )
            )
        )
        assertEquals(5, friction.totalEvents)
        assertEquals(1, friction.errorCount)
        assertEquals(2, friction.slowRequestCount)
        assertNotNull(friction.avgLatencyMs)
        assertEquals(1, friction.frictionPoints.size)
        assertEquals("Lento", friction.frictionPoints.first().lastDetail)
        assertTrue(friction.recommendations.any { it.contains("erro(s)") })
        assertTrue(friction.recommendations.any { it.contains("lenta(s)") })
        assertTrue(friction.recommendations.any { it.contains("Alcooldutos") })
        assertTrue(friction.recommendations.any { it.contains("Esquemático") })
    }

    @Test
    fun exporterBuildsValidJsonForAllDownloadStates() {
        val events = listOf(
            TelemetryEventRecord(
                id = 1,
                category = TelemetryCategory.NETWORK,
                actionKey = "github_downloads",
                detail = "ok",
                isError = false,
                latencyMs = 123L,
                createdAtMillis = 1000L
            ),
            TelemetryEventRecord(
                id = 2,
                category = TelemetryCategory.MAP,
                actionKey = "hub:maua",
                detail = "foco",
                isError = true,
                latencyMs = null,
                createdAtMillis = 2000L
            )
        )
        val summary = TelemetryAnalyzer.summarize(events)

        val (idleJson, idleHash) = TelemetryExporter.buildReportJson(
            optInEnabled = false,
            summary = summary,
            events = events,
            downloadsStatus = GitHubDownloadsStatus.Idle
        )
        assertTrue(idleJson.contains("\"idle\""))
        assertEquals(64, idleHash.length)

        val (loadingJson, _) = TelemetryExporter.buildReportJson(
            optInEnabled = true,
            summary = summary,
            events = events,
            downloadsStatus = GitHubDownloadsStatus.Loading
        )
        assertTrue(loadingJson.contains("\"loading\""))

        val (errorJson, _) = TelemetryExporter.buildReportJson(
            optInEnabled = true,
            summary = summary,
            events = events,
            downloadsStatus = GitHubDownloadsStatus.Error("HTTP 403")
        )
        assertTrue(errorJson.contains("HTTP 403"))

        val (loadedJson, loadedHash) = TelemetryExporter.buildReportJson(
            optInEnabled = true,
            summary = summary,
            events = events,
            downloadsStatus = GitHubDownloadsStatus.Loaded(
                releases = listOf(
                    GitHubReleaseStats(
                        tag = "latest",
                        releaseName = "Latest APK",
                        publishedAt = "2026-12-31T00:00:00Z",
                        totalDownloads = 12,
                        assets = listOf(
                            GitHubReleaseAsset("matriz-br-debug.apk", 12, 26_000_000L, "2026-12-31T00:00:00Z")
                        )
                    )
                ),
                totalDownloadsAll = 12,
                fetchedAtMillis = 3000L,
                latencyMs = 95L
            )
        )
        assertTrue(loadedJson.contains("matriz-br-debug.apk"))
        assertTrue(loadedJson.contains(loadedHash))
    }

    @Test
    fun githubReleasesClientParsesAndHandlesHttpStatuses() = runTest {
        assertTrue(GitHubReleasesClient.releaseTagUrl("latest").contains("/repos/scoobiii/EnergiaGW/releases/tags/latest"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        server.createContext("/latest") { ex ->
            val body = """
                {
                  "tag_name": "latest",
                  "name": "Build Latest",
                  "published_at": "2026-12-31T00:00:00Z",
                  "assets": [
                    {
                      "name": "matriz-br-debug.apk",
                      "download_count": 7,
                      "size": 1024,
                      "updated_at": "2026-12-31T01:00:00Z"
                    }
                  ]
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/fallback") { ex ->
            val body = """{"assets":[{"name":"snap.json"}]}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/forbidden") { ex ->
            val body = "rate limit".toByteArray()
            ex.sendResponseHeaders(403, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/missing") { ex ->
            val body = "not found".toByteArray()
            ex.sendResponseHeaders(404, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val client = GitHubReleasesClient()

            // Direct parse edge cases
            assertTrue(client.parseReleaseJson("t", "not json").isFailure)
            assertTrue(client.parseReleaseJson("t", """{"name":"x"}""").isFailure)

            // Loaded with partial error (one valid + one 403 + one rejected URL)
            val mixed = client.fetchDownloadStats(
                tags = listOf("latest", "fallback", "forbidden", "bad_url")
            ) { tag ->
                when (tag) {
                    "bad_url" -> "http://example.com/insecure"
                    else -> "http://127.0.0.1:$port/$tag"
                }
            }
            assertTrue(mixed is GitHubDownloadsStatus.Loaded)
            val loaded = mixed as GitHubDownloadsStatus.Loaded
            assertEquals(7, loaded.totalDownloadsAll)
            assertEquals(2, loaded.releases.size)
            assertEquals("fallback", loaded.releases[1].tag)
            assertNotNull(loaded.partialError)
            val partial = loaded.partialError
            assertTrue(partial != null && partial.contains("HTTP 403"))
            assertTrue(partial != null && partial.contains("URL rejeitada"))

            // Clean success without partialError
            val clean = client.fetchDownloadStats(tags = listOf("latest")) { "http://127.0.0.1:$port/latest" }
            assertTrue(clean is GitHubDownloadsStatus.Loaded)
            assertNull((clean as GitHubDownloadsStatus.Loaded).partialError)

            // Exercise default parameters (tags = DEFAULT_TAGS, urlBuilder = ::releaseTagUrl) via offline interceptor
            val interceptorClient = GitHubReleasesClient(
                httpClient = okhttp3.OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        okhttp3.Response.Builder()
                            .request(chain.request())
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body(okhttp3.ResponseBody.create(null, "not found"))
                            .build()
                    }
                    .build()
            )
            val defaultResult = interceptorClient.fetchDownloadStats()
            assertTrue(defaultResult is GitHubDownloadsStatus.Error)

            // All failed (404 + empty tags)
            val allFail = client.fetchDownloadStats(tags = listOf("missing")) { "http://127.0.0.1:$port/missing" }
            assertTrue(allFail is GitHubDownloadsStatus.Error)
            assertTrue((allFail as GitHubDownloadsStatus.Error).reason.contains("HTTP 404"))

            val emptyTags = client.fetchDownloadStats(tags = emptyList())
            assertTrue(emptyTags is GitHubDownloadsStatus.Error)
        } finally {
            server.stop(0)
        }
    }
}
