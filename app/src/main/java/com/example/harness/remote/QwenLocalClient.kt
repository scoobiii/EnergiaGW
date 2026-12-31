package com.example.harness.remote

import com.example.harness.model.QwenServerStatus
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class QwenCompletionResult(
    val content: String,
    val modelId: String,
    val latencyMs: Long,
    val httpCode: Int
)

/**
 * Cliente OpenAI-compatible para o llama-server local (ex.: http://127.0.0.1:11435/v1).
 * Sem API keys fixas e sem acesso a shell ou banco arbitrário.
 */
class QwenLocalClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun checkHealth(rawEndpoint: String): QwenServerStatus = withContext(Dispatchers.IO) {
        val baseUrl = HarnessIntentValidator.validateEndpoint(rawEndpoint)
            ?: return@withContext QwenServerStatus.Offline(
                "Endpoint rejeitado: use http://127.0.0.1:<porta>/v1, localhost ou HTTPS."
            )

        val startMs = System.currentTimeMillis()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/models")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext QwenServerStatus.Offline("HTTP ${response.code} em $baseUrl/models")
                }
                val root = JSONObject(body)
                val data = root.optJSONArray("data")
                val first = if (data != null && data.length() > 0) data.optJSONObject(0) else null
                val modelId = first?.optString("id")?.takeIf { it.isNotBlank() }
                    ?: root.optJSONArray("models")?.optJSONObject(0)?.optString("name")
                    ?: "modelo-local"
                val nCtx = first?.optJSONObject("meta")?.optInt("n_ctx")?.takeIf { it > 0 }
                QwenServerStatus.Online(
                    modelId = modelId,
                    nCtx = nCtx,
                    latencyMs = latency
                )
            }
        }.getOrElse { err ->
            QwenServerStatus.Offline(
                "Sem conexão com $baseUrl (${err.localizedMessage ?: err.javaClass.simpleName})."
            )
        }
    }

    suspend fun requestIntent(
        rawEndpoint: String,
        modelId: String?,
        userPrompt: String,
        compactContext: String
    ): Result<QwenCompletionResult> = withContext(Dispatchers.IO) {
        val baseUrl = HarnessIntentValidator.validateEndpoint(rawEndpoint)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Endpoint bloqueado pelo Harness (permitido: loopback HTTP ou HTTPS).")
            )

        val systemPrompt = """
            Roteador JSON do app Matriz BR. Escolha action e target exatos; explanation com no máximo 3 palavras.
            "ativar satelite" -> {"action":"SET_BASEMAP","target":"satellite","enabled":true,"explanation":"Ativar satélite"}
            "desativar satelite" -> {"action":"SET_BASEMAP","target":"satellite","enabled":false,"explanation":"Desativar satélite"}
            "focar ribeirao preto" -> {"action":"FOCUS_HUB","target":"ribeirao_preto","enabled":null,"explanation":"Focar Ribeirão"}
            "status etanodutos" -> {"action":"STATUS_REPORT","target":"ethanol","enabled":null,"explanation":"Status etanol"}
            "paper iso global warm 45" -> {"action":"KNOWLEDGE_QUERY","target":"iso_global_warm","enabled":null,"explanation":"Paper 45C"}
            "cidade com 4 dutos" -> {"action":"KNOWLEDGE_QUERY","target":"four_pipelines","enabled":null,"explanation":"Quatro dutos"}
            "repos integrados parametrix" -> {"action":"KNOWLEDGE_QUERY","target":"repos","enabled":null,"explanation":"Repos"}
            "auditoria osm" -> {"action":"RUN_OVERPASS_CHECK","target":"all","enabled":null,"explanation":"Overpass"}
            "ocultar openinframap" -> {"action":"TOGGLE_LAYER","target":"openinframap","enabled":false,"explanation":"Ocultar OIM"}
            "consultar siga api local" -> {"action":"QUERY_ENERGY_DATA_BR","target":"siga","enabled":null,"explanation":"SIGA local"}
            "etanoldutos infra api local" -> {"action":"QUERY_ENERGY_DATA_BR","target":"infra_etanolduto","enabled":null,"explanation":"Infra OSM"}
            Contexto: $compactContext
        """.trimIndent()

        fun branch(actionWire: String, targets: Collection<String>, allowEnabledBool: Boolean): JSONObject {
            val targetEnum = JSONArray().apply { targets.sorted().forEach { put(it) } }
            val enabledSchema = if (allowEnabledBool) {
                JSONObject().put("type", JSONArray().put("boolean").put("null"))
            } else {
                JSONObject().put("type", "null")
            }
            return JSONObject()
                .put("type", "object")
                .put("additionalProperties", false)
                .put(
                    "properties",
                    JSONObject()
                        .put("action", JSONObject().put("type", "string").put("const", actionWire))
                        .put("target", JSONObject().put("type", "string").put("enum", targetEnum))
                        .put("enabled", enabledSchema)
                        .put("explanation", JSONObject().put("type", "string"))
                )
                .put("required", JSONArray().put("action").put("target").put("enabled").put("explanation"))
        }

        // Discriminated union guarantees mathematically valid (action, target, enabled) tuples
        val schemaAnyOf = JSONObject().put(
            "anyOf",
            JSONArray()
                .put(branch("SWITCH_TAB", HarnessIntentValidator.allowedTabs, allowEnabledBool = false))
                .put(branch("SET_MAP_MODE", HarnessIntentValidator.allowedMapModes, allowEnabledBool = false))
                .put(branch("SET_BASEMAP", HarnessIntentValidator.allowedBasemaps, allowEnabledBool = true))
                .put(branch("TOGGLE_LAYER", HarnessIntentValidator.allowedLayers, allowEnabledBool = true))
                .put(branch("FOCUS_HUB", HarnessIntentValidator.allowedHubIds, allowEnabledBool = false))
                .put(branch("RUN_OVERPASS_CHECK", HarnessIntentValidator.allowedOverpassIds + "all", allowEnabledBool = false))
                .put(branch("STATUS_REPORT", HarnessIntentValidator.allowedStatusTargets, allowEnabledBool = false))
                .put(branch("KNOWLEDGE_QUERY", HarnessIntentValidator.allowedKnowledgeTargets, allowEnabledBool = false))
                .put(branch("QUERY_ENERGY_DATA_BR", HarnessIntentValidator.allowedEnergyDataTargets, allowEnabledBool = false))
        )

        val responseFormatSchema = JSONObject()
            .put("type", "json_schema")
            .put(
                "json_schema",
                JSONObject()
                    .put("name", "harness_intent")
                    .put("strict", true)
                    .put("schema", schemaAnyOf)
            )

        fun buildPayload(responseFormat: JSONObject): JSONObject = JSONObject()
            .apply { if (!modelId.isNullOrBlank()) put("model", modelId) }
            .put("temperature", 0.0)
            .put("max_tokens", 120)
            .put("response_format", responseFormat)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt.take(300)))
            )

        val startMs = System.currentTimeMillis()
        runCatching {
            val primaryRequest = Request.Builder()
                .url("$baseUrl/chat/completions")
                .post(buildPayload(responseFormatSchema).toString().toRequestBody(jsonMediaType))
                .build()

            var httpCode = 0
            var body = ""
            httpClient.newCall(primaryRequest).execute().use { response ->
                httpCode = response.code
                body = response.body?.string().orEmpty()
            }

            // Fallback for servers that support json_object but not anyOf/const json_schema
            if (httpCode == 400) {
                val fallbackRequest = Request.Builder()
                    .url("$baseUrl/chat/completions")
                    .post(
                        buildPayload(JSONObject().put("type", "json_object"))
                            .toString()
                            .toRequestBody(jsonMediaType)
                    )
                    .build()
                httpClient.newCall(fallbackRequest).execute().use { response ->
                    httpCode = response.code
                    body = response.body?.string().orEmpty()
                }
            }

            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            if (httpCode !in 200..299) {
                throw IllegalStateException("HTTP $httpCode: ${body.take(180)}")
            }
            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            val content = choices
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            val resolvedModel = root.optString("model").ifBlank { modelId ?: "local-qwen" }
            QwenCompletionResult(
                content = content,
                modelId = resolvedModel,
                latencyMs = latency,
                httpCode = httpCode
            )
        }
    }
}
