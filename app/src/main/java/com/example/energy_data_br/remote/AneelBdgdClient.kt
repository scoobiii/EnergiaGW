package com.example.energy_data_br.remote

import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class BdgdLayerSpec(
    val code: String,
    val title: String,
    val voltageRole: String
)

data class BdgdResourceItem(
    val name: String,
    val format: String,
    val url: String,
    val sizeBytes: Long?
)

data class BdgdPackageSummary(
    val id: String,
    val title: String,
    val metadataModified: String,
    val resources: List<BdgdResourceItem>
)

sealed interface AneelBdgdStatus {
    data object Idle : AneelBdgdStatus
    data object Loading : AneelBdgdStatus
    data class Loaded(
        val query: String,
        val packages: List<BdgdPackageSummary>,
        val totalMatched: Int,
        val payloadSha256: String,
        val fetchedAtMillis: Long,
        val latencyMs: Long
    ) : AneelBdgdStatus
    data class Error(val reason: String) : AneelBdgdStatus
}

/**
 * Queries the official ANEEL Open Data CKAN API for BDGD packages
 * (Base de Dados Geográfica da Distribuidora). Zero mock data.
 */
class AneelBdgdClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {

    companion object {
        const val PORTAL_ARCGIS_URL = "https://dadosabertos-aneel.opendata.arcgis.com"
        const val DEFAULT_QUERY = "BDGD Enel_SP"
        const val CKAN_BASE_URL = "https://dadosabertos.aneel.gov.br/api/3/action/package_search"

        fun buildSearchUrl(query: String, rows: Int = 8, baseUrl: String = CKAN_BASE_URL): String {
            val encoded = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
            return "$baseUrl?q=$encoded&rows=${rows.coerceIn(1, 20)}"
        }

        val coreLayers: List<BdgdLayerSpec> = listOf(
            BdgdLayerSpec("SUB", "Subestações", "ETDs e SEs de distribuição (ex.: 88/13,8 kV)"),
            BdgdLayerSpec("CTMT", "Circuitos MT", "Alimentadores 13,8 kV que saem da ETD"),
            BdgdLayerSpec("SSDMT", "Rede MT", "Segmentos de distribuição média tensão (13,8 kV)"),
            BdgdLayerSpec("UNTRMT", "Transformadores MT", "Transformadores de distribuição / potência"),
            BdgdLayerSpec("SSDAT", "Rede AT", "Subtransmissão subterrânea/aérea (88/138 kV)"),
            BdgdLayerSpec("UNTRAT", "Transformadores AT", "Rebaixamento AT → MT nas subestações")
        )
    }

    suspend fun searchPackages(
        query: String = DEFAULT_QUERY,
        baseUrl: String = CKAN_BASE_URL
    ): AneelBdgdStatus = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().ifBlank { DEFAULT_QUERY }
        val rawUrl = buildSearchUrl(cleanQuery, baseUrl = baseUrl)
        val validatedUrl = HarnessIntentValidator.validateEndpoint(rawUrl)
            ?: return@withContext AneelBdgdStatus.Error("URL da API ANEEL rejeitada (use HTTPS ou loopback).")

        val startMs = System.currentTimeMillis()
        val req = Request.Builder()
            .url(validatedUrl)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "MatrizBR-Android/1.1")
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} na API CKAN da ANEEL")
                }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                parseCkanResponse(cleanQuery, body, elapsed).getOrThrow()
            }
        }.getOrElse { err ->
            AneelBdgdStatus.Error(err.localizedMessage ?: err.javaClass.simpleName)
        }
    }

    fun parseCkanResponse(
        query: String,
        rawJson: String,
        latencyMs: Long
    ): Result<AneelBdgdStatus.Loaded> {
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("JSON inválido retornado pela API da ANEEL."))
        }
        if (!root.optBoolean("success", false)) {
            return Result.failure(IllegalStateException("Resposta CKAN da ANEEL retornou success=false."))
        }
        val resultObj = root.optJSONObject("result")
            ?: return Result.failure(IllegalArgumentException("Resposta CKAN sem campo 'result'."))
        val totalMatched = resultObj.optInt("count", 0)
        val resultsArr = resultObj.optJSONArray("results")
            ?: return Result.failure(IllegalArgumentException("Resposta CKAN sem lista 'results'."))

        val packages = (0 until resultsArr.length()).mapNotNull { i ->
            val pkg = resultsArr.optJSONObject(i) ?: return@mapNotNull null
            val resArr = pkg.optJSONArray("resources")
            val resources = if (resArr == null) {
                emptyList()
            } else {
                (0 until resArr.length()).mapNotNull { j ->
                    val r = resArr.optJSONObject(j) ?: return@mapNotNull null
                    val url = r.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    val size = if (r.isNull("size")) null else r.optLong("size").takeIf { it > 0L }
                    BdgdResourceItem(
                        name = r.optString("name").ifBlank { r.optString("description").ifBlank { "Recurso" } },
                        format = r.optString("format").ifBlank { "n/d" }.uppercase(),
                        url = url,
                        sizeBytes = size
                    )
                }
            }
            BdgdPackageSummary(
                id = pkg.optString("name").ifBlank { pkg.optString("id") },
                title = pkg.optString("title").ifBlank { "Pacote BDGD" },
                metadataModified = pkg.optString("metadata_modified"),
                resources = resources
            )
        }

        val digest = HarnessKnowledgeBase.sha256Hex(rawJson)
        return Result.success(
            AneelBdgdStatus.Loaded(
                query = query,
                packages = packages,
                totalMatched = totalMatched,
                payloadSha256 = digest,
                fetchedAtMillis = System.currentTimeMillis(),
                latencyMs = latencyMs
            )
        )
    }
}
