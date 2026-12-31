package com.example.energy_data_br.remote

import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class EnergyDataBrPayload(
    val path: String,
    val httpCode: Int,
    val bodyBytes: Int,
    val sha256: String,
    val latencyMs: Long,
    val rawJson: String
)

sealed interface EnergyDataBrServerStatus {
    data object Unknown : EnergyDataBrServerStatus
    data object Checking : EnergyDataBrServerStatus
    data class Online(
        val latencyMs: Long,
        val sha256: String,
        val summary: String
    ) : EnergyDataBrServerStatus
    data class Offline(val reason: String) : EnergyDataBrServerStatus
}

/**
 * Cliente HTTP loopback para a API local stdlib do `energy-data-br` (padrão: http://127.0.0.1:8080).
 * - Aceita apenas http://127.0.0.1, http://localhost ou HTTPS (HarnessIntentValidator.validateEndpoint).
 * - Sem mocks ou fallback silencioso: falha explicitamente se o serviço estiver offline ou HTTP != 2xx.
 * - Calcula SHA-256 local do payload bruto recebido para rastreabilidade.
 */
class EnergyDataBrClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
) {

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8080"
        val INFRA_LAYERS: Set<String> = setOf("etanolduto", "duto", "linha", "subestacao", "usina")
    }

    suspend fun checkHealth(rawBaseUrl: String = DEFAULT_BASE_URL): EnergyDataBrServerStatus {
        return fetchStats(rawBaseUrl).fold(
            onSuccess = { payload ->
                EnergyDataBrServerStatus.Online(
                    latencyMs = payload.latencyMs,
                    sha256 = payload.sha256,
                    summary = formatStatsSummary(payload.rawJson)
                )
            },
            onFailure = { err ->
                EnergyDataBrServerStatus.Offline(
                    err.localizedMessage ?: "Sem conexão com $rawBaseUrl"
                )
            }
        )
    }

    suspend fun fetchStats(rawBaseUrl: String = DEFAULT_BASE_URL): Result<EnergyDataBrPayload> =
        executeGet(rawBaseUrl, "/stats", emptyMap())

    suspend fun fetchSiga(
        rawBaseUrl: String = DEFAULT_BASE_URL,
        tipo: String? = null,
        limit: Int = 5
    ): Result<EnergyDataBrPayload> {
        val params = buildMap {
            if (!tipo.isNullOrBlank()) put("tipo", tipo.trim().uppercase())
            put("limit", limit.coerceIn(1, 50).toString())
        }
        return executeGet(rawBaseUrl, "/siga", params)
    }

    suspend fun fetchInfraGeoJson(
        rawBaseUrl: String = DEFAULT_BASE_URL,
        tipo: String = "etanolduto"
    ): Result<EnergyDataBrPayload> {
        val normalized = tipo.trim().lowercase()
        if (normalized !in INFRA_LAYERS) {
            return Result.failure(
                IllegalArgumentException(
                    "Camada /infra/geojson inválida: '$normalized'. Aceitas: ${INFRA_LAYERS.sorted().joinToString(", ")}."
                )
            )
        }
        return executeGet(rawBaseUrl, "/infra/geojson", mapOf("tipo" to normalized))
    }

    private suspend fun executeGet(
        rawBaseUrl: String,
        path: String,
        queryParams: Map<String, String>
    ): Result<EnergyDataBrPayload> = withContext(Dispatchers.IO) {
        val baseUrl = HarnessIntentValidator.validateEndpoint(rawBaseUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException(
                    "Endpoint energy-data-br rejeitado: use http://127.0.0.1:<porta>, localhost ou HTTPS."
                )
            )
        val parsedBase = baseUrl.toHttpUrlOrNull()
            ?: return@withContext Result.failure(
                IllegalArgumentException("URL inválida para energy-data-br: $baseUrl")
            )
        val urlBuilder = parsedBase.newBuilder()
        path.trimStart('/').split('/').filter { it.isNotBlank() }.forEach { seg ->
            urlBuilder.addPathSegment(seg)
        }
        queryParams.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val finalUrl = urlBuilder.build()

        val startMs = System.currentTimeMillis()
        runCatching {
            val request = Request.Builder()
                .url(finalUrl)
                .get()
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code} em $finalUrl")
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                val sha = HarnessKnowledgeBase.sha256Hex(body)
                EnergyDataBrPayload(
                    path = path,
                    httpCode = response.code,
                    bodyBytes = bytes.size,
                    sha256 = sha,
                    latencyMs = latency,
                    rawJson = body
                )
            }
        }
    }

    fun formatStatsSummary(rawJson: String): String {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return "Payload /stats não é um objeto JSON válido (${rawJson.length} chars)."
        val keys = root.keys().asSequence().toList()
        if (keys.isEmpty()) return "/stats respondeu objeto JSON vazio."
        val pairs = keys.take(6).map { key ->
            val v = root.opt(key)
            val rendered = when (v) {
                is JSONObject -> "{${v.length()} campos}"
                is JSONArray -> "[${v.length()} itens]"
                else -> v?.toString().orEmpty().take(32)
            }
            "$key=$rendered"
        }
        return "/stats (${keys.size} campo(s)): ${pairs.joinToString(" · ")}"
    }

    fun formatSigaSummary(rawJson: String): String {
        val trimmed = rawJson.trim()
        val items = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull()
            else -> runCatching { JSONObject(trimmed) }.getOrNull()?.let { obj ->
                obj.optJSONArray("features")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("data")
                    ?: obj.optJSONArray("results")
                    ?: obj.optJSONArray("usinas")
            }
        }
        if (items == null) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
                ?: return "Payload /siga não reconhecido (${trimmed.length} chars)."
            return "/siga respondeu ${obj.length()} campo(s)."
        }
        val names = (0 until minOf(3, items.length())).mapNotNull { i ->
            val entry = items.optJSONObject(i) ?: return@mapNotNull null
            val props = entry.optJSONObject("properties") ?: entry
            props.optString("nome")
                .ifBlank { props.optString("nom_empreendimento") }
                .ifBlank { props.optString("name") }
                .takeIf { it.isNotBlank() }
        }
        val sample = if (names.isNotEmpty()) " · ex.: ${names.joinToString(", ")}" else ""
        return "/siga retornou ${items.length()} usina(s)$sample."
    }

    fun formatInfraGeoJsonSummary(rawJson: String, tipo: String = "etanolduto"): String {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return "Payload /infra/geojson?tipo=$tipo não é um objeto JSON válido (${rawJson.length} chars)."
        val features = root.optJSONArray("features")
            ?: return "/infra/geojson?tipo=$tipo respondeu ${root.length()} campo(s) sem array 'features'."
        val sampleNames = (0 until minOf(3, features.length())).mapNotNull { i ->
            val props = features.optJSONObject(i)?.optJSONObject("properties") ?: return@mapNotNull null
            props.optString("nome")
                .ifBlank { props.optString("name") }
                .takeIf { it.isNotBlank() }
        }
        val sample = if (sampleNames.isNotEmpty()) " · ex.: ${sampleNames.joinToString(", ")}" else ""
        return "/infra/geojson?tipo=$tipo (OSM/ODbL 1.0, UNVERIFIED) retornou ${features.length()} feição(ões)$sample."
    }
}
