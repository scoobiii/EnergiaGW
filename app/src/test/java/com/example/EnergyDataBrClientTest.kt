package com.example

import com.example.energy_data_br.remote.EnergyDataBrClient
import com.example.energy_data_br.remote.EnergyDataBrServerStatus
import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessValidationResult
import com.example.harness.validation.HarnessDeterministicRouter
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EnergyDataBrClientTest {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun stubClient(handler: (Request) -> Response): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain -> handler(chain.request()) }
        .build()

    private fun resp(req: Request, code: Int, body: String): Response = Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("stub")
        .body(body.toResponseBody(jsonType))
        .build()

    @Test
    fun checkHealth_andFetchEndpoints_coverOnlineOfflineAndValidation() = runBlocking {
        var lastUrl = ""
        val client = EnergyDataBrClient(
            stubClient { req ->
                lastUrl = req.url.toString()
                when (req.url.encodedPath) {
                    "/stats" -> resp(req, 200, """{"mmgd":10,"meta":{"ok":true},"tags":["a","b"]}""")
                    "/siga" -> resp(req, 200, """{"items":[{"nome":"UHE Itaipu"},{"nom_empreendimento":"UFV Sol"}]}""")
                    "/infra/geojson" -> resp(
                        req,
                        200,
                        """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"nome":"ETA-01"},"geometry":{"type":"LineString","coordinates":[[-47,-22],[-46,-22]]}},{"type":"Feature","properties":{"name":"Trecho OSM"},"geometry":{"type":"LineString","coordinates":[[-47,-22],[-46,-22]]}}]}"""
                    )
                    else -> resp(req, 404, "{}")
                }
            }
        )

        // Default arguments + health check Online
        val healthOnline = client.checkHealth()
        assertTrue(healthOnline is EnergyDataBrServerStatus.Online)
        healthOnline as EnergyDataBrServerStatus.Online
        assertEquals(64, healthOnline.sha256.length)
        assertTrue(healthOnline.summary.contains("/stats"))

        // fetchStats default
        val statsRes = client.fetchStats()
        assertTrue(statsRes.isSuccess)
        assertEquals("http://127.0.0.1:8080/stats", lastUrl)

        // fetchSiga with default and explicit params (tipo + clamped limit)
        assertTrue(client.fetchSiga().isSuccess)
        assertEquals("http://127.0.0.1:8080/siga?limit=5", lastUrl)
        assertTrue(client.fetchSiga("http://127.0.0.1:8080", tipo = "uhe", limit = 999).isSuccess)
        assertEquals("http://127.0.0.1:8080/siga?tipo=UHE&limit=50", lastUrl)

        // fetchInfraGeoJson default (etanolduto) + explicit layer + invalid layer
        val infraRes = client.fetchInfraGeoJson()
        assertTrue(infraRes.isSuccess)
        assertEquals("http://127.0.0.1:8080/infra/geojson?tipo=etanolduto", lastUrl)
        val infraSummary = client.formatInfraGeoJsonSummary(infraRes.getOrThrow().rawJson)
        assertTrue(infraSummary.contains("ETA-01"))
        assertTrue(infraSummary.contains("Trecho OSM"))
        assertTrue(infraSummary.contains("ODbL 1.0"))
        assertTrue(infraSummary.contains("UNVERIFIED"))

        assertTrue(client.fetchInfraGeoJson("http://127.0.0.1:8080", tipo = " SUBESTACAO ").isSuccess)
        assertEquals("http://127.0.0.1:8080/infra/geojson?tipo=subestacao", lastUrl)
        assertTrue(client.fetchInfraGeoJson(tipo = "invalido").isFailure)

        // Rejected non-loopback HTTP endpoint
        val rejected = client.checkHealth("http://evil.example:8080")
        assertTrue(rejected is EnergyDataBrServerStatus.Offline)

        // Non-2xx HTTP response
        val http500Client = EnergyDataBrClient(stubClient { req -> resp(req, 500, "err") })
        assertTrue(http500Client.fetchStats().isFailure)

        // Network IOException
        val ioClient = EnergyDataBrClient(
            OkHttpClient.Builder().addInterceptor { throw IOException("refused") }.build()
        )
        assertTrue(ioClient.checkHealth() is EnergyDataBrServerStatus.Offline)

        // Default constructor path
        val defaultClient = EnergyDataBrClient()
        assertTrue(defaultClient.fetchStats("http://invalid.example").isFailure)

        // Malformed URL after passing validator edge check
        assertTrue(client.fetchStats("http://127.0.0.1:99999").isFailure)
    }

    @Test
    fun formatters_coverAllJsonShapes() {
        val client = EnergyDataBrClient(stubClient { req -> resp(req, 200, "{}") })

        // Stats variants
        assertTrue(client.formatStatsSummary("not-json").contains("não é um objeto"))
        assertTrue(client.formatStatsSummary("{}").contains("vazio"))
        assertTrue(client.formatStatsSummary("""{"a":1,"b":{"x":2},"c":[1,2]}""").contains("{1 campos}"))

        // SIGA variants
        assertTrue(client.formatSigaSummary("""[{"name":"UTE Teste"}]""").contains("UTE Teste"))
        assertTrue(client.formatSigaSummary("""{"features":[{"properties":{"nome":"EOL Vento"}}]}""").contains("EOL Vento"))
        assertTrue(client.formatSigaSummary("""{"data":[{"nome":"UHE X"}]}""").contains("UHE X"))
        assertTrue(client.formatSigaSummary("""{"results":[{"nome":"UFV Y"}]}""").contains("UFV Y"))
        assertTrue(client.formatSigaSummary("""{"usinas":[{}]}""").contains("1 usina(s)"))
        assertTrue(client.formatSigaSummary("""{"count":0}""").contains("1 campo(s)"))
        assertTrue(client.formatSigaSummary("invalid").contains("não reconhecido"))

        // Infra GeoJSON variants
        assertTrue(client.formatInfraGeoJsonSummary("invalid", tipo = "duto").contains("não é um objeto"))
        assertTrue(client.formatInfraGeoJsonSummary("""{"ok":true}""", tipo = "linha").contains("sem array"))
        assertTrue(client.formatInfraGeoJsonSummary("""{"type":"FeatureCollection","features":[{"properties":{}}]}""", tipo = "usina").contains("1 feição(ões)"))
        assertTrue(client.formatInfraGeoJsonSummary("""{"type":"FeatureCollection","features":[{}]}""", tipo = "subestacao").contains("1 feição(ões)"))
    }

    @Test
    fun routerAndValidator_routeAndValidateEnergyDataBrIntents() {
        // Deterministic router
        assertEquals("siga", HarnessDeterministicRouter.routeOrNull("SIGA :8080")?.target)
        assertEquals(HarnessActionType.QUERY_ENERGY_DATA_BR, HarnessDeterministicRouter.routeOrNull("usinas ANEEL")?.action)
        assertEquals("infra_etanolduto", HarnessDeterministicRouter.routeOrNull("Etanolduto :8080")?.target)
        assertEquals("infra_etanolduto", HarnessDeterministicRouter.routeOrNull("consultar /infra/geojson")?.target)
        assertEquals("infra_subestacao", HarnessDeterministicRouter.routeOrNull("Subestação :8080")?.target)
        assertEquals("infra_linha", HarnessDeterministicRouter.routeOrNull("GET /infra/geojson?tipo=linha")?.target)
        assertEquals("infra_usina", HarnessDeterministicRouter.routeOrNull("GET /infra/geojson?tipo=usina")?.target)
        assertEquals("infra_duto", HarnessDeterministicRouter.routeOrNull("GET /infra/geojson?tipo=duto")?.target)
        assertEquals("stats", HarnessDeterministicRouter.routeOrNull("Stats :8080")?.target)
        assertEquals("stats", HarnessDeterministicRouter.routeOrNull("energy-data-br")?.target)
        assertEquals("stats", HarnessDeterministicRouter.routeOrNull("estatisticas sqlite")?.target)

        // Existing status report unaffected
        assertEquals(HarnessActionType.STATUS_REPORT, HarnessDeterministicRouter.routeOrNull("status etanodutos")?.action)

        // Strict validator
        val vStats = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"QUERY_ENERGY_DATA_BR","target":"estatisticas","enabled":null,"explanation":"Stats"}"""
        )
        assertTrue(vStats is HarnessValidationResult.Valid)
        assertEquals("stats", (vStats as HarnessValidationResult.Valid).intent.target)

        val vSiga = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"QUERY_ENERGY_DATA_BR","target":"usinas","enabled":null,"explanation":"SIGA"}"""
        )
        assertTrue(vSiga is HarnessValidationResult.Valid)
        assertEquals("siga", (vSiga as HarnessValidationResult.Valid).intent.target)

        val vDutos = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"QUERY_ENERGY_DATA_BR","target":"dutos_etanol","enabled":null,"explanation":"Infra"}"""
        )
        assertTrue(vDutos is HarnessValidationResult.Valid)
        assertEquals("infra_etanolduto", (vDutos as HarnessValidationResult.Valid).intent.target)

        assertEquals(
            "infra_duto",
            (HarnessIntentValidator.validateRawModelOutput(
                """{"action":"QUERY_ENERGY_DATA_BR","target":"duto","enabled":null,"explanation":"Duto"}"""
            ) as HarnessValidationResult.Valid).intent.target
        )
        assertEquals(
            "infra_linha",
            (HarnessIntentValidator.validateRawModelOutput(
                """{"action":"QUERY_ENERGY_DATA_BR","target":"linha","enabled":null,"explanation":"Linha"}"""
            ) as HarnessValidationResult.Valid).intent.target
        )
        assertEquals(
            "infra_subestacao",
            (HarnessIntentValidator.validateRawModelOutput(
                """{"action":"QUERY_ENERGY_DATA_BR","target":"subestacao","enabled":null,"explanation":"SE"}"""
            ) as HarnessValidationResult.Valid).intent.target
        )
        assertEquals(
            "infra_usina",
            (HarnessIntentValidator.validateRawModelOutput(
                """{"action":"QUERY_ENERGY_DATA_BR","target":"usina","enabled":null,"explanation":"Usina"}"""
            ) as HarnessValidationResult.Valid).intent.target
        )

        val vBadEnabled = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"QUERY_ENERGY_DATA_BR","target":"stats","enabled":true,"explanation":"Bad"}"""
        )
        assertTrue(vBadEnabled is HarnessValidationResult.Rejected)

        val vBadTarget = HarnessIntentValidator.validateRawModelOutput(
            """{"action":"QUERY_ENERGY_DATA_BR","target":"drop_all","enabled":null,"explanation":"Bad"}"""
        )
        assertTrue(vBadTarget is HarnessValidationResult.Rejected)
    }
}
