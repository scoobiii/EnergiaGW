package com.example.energy_data_br.remote

import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SnapshotArtifactInfo(
    val name: String,
    val file: String,
    val status: String,
    val recordCount: Int?,
    val bytes: Long?,
    val sha256: String?,
    val license: String,
    val verificationStatus: String,
    val errorMessage: String?
)

data class SnapshotManifest(
    val schema: String,
    val generatedAtUtc: String,
    val manifestSha256: String,
    val okCount: Int,
    val errorCount: Int,
    val artifacts: List<SnapshotArtifactInfo>
)

sealed interface SnapshotManifestStatus {
    data object Unknown : SnapshotManifestStatus
    data object Checking : SnapshotManifestStatus
    data class Loaded(val manifest: SnapshotManifest, val latencyMs: Long) : SnapshotManifestStatus
    data class Offline(val reason: String) : SnapshotManifestStatus
}

/**
 * Cliente HTTP para ler e validar manifest.json publicado pelo workflow agendado
 * `sync-snapshots.yml` fora do celular. Sem mocks e com checagem explícita de SHA-256.
 */
class SnapshotClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {

    companion object {
        const val EXPECTED_SCHEMA = "matriz-br.snapshot-manifest/v1"
        const val DEFAULT_MANIFEST_URL =
            "https://github.com/scoobiii/EnergiaGW/releases/download/snapshots/manifest.json"
    }

    suspend fun fetchManifest(rawUrl: String = DEFAULT_MANIFEST_URL): SnapshotManifestStatus =
        withContext(Dispatchers.IO) {
            val validatedUrl = HarnessIntentValidator.validateEndpoint(rawUrl)
                ?: return@withContext SnapshotManifestStatus.Offline(
                    "URL de snapshot rejeitada: use HTTPS ou loopback local."
                )
            val startMs = System.currentTimeMillis()
            runCatching {
                val req = Request.Builder()
                    .url(validatedUrl)
                    .get()
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext SnapshotManifestStatus.Offline("HTTP ${resp.code} em $validatedUrl")
                    }
                    val manifest = parseManifest(body).getOrElse { err ->
                        return@withContext SnapshotManifestStatus.Offline(err.localizedMessage ?: "Manifest inválido")
                    }
                    SnapshotManifestStatus.Loaded(manifest = manifest, latencyMs = latency)
                }
            }.getOrElse { err ->
                SnapshotManifestStatus.Offline(err.localizedMessage ?: err.javaClass.simpleName)
            }
        }

    fun parseManifest(rawJson: String): Result<SnapshotManifest> {
        val obj = runCatching { JSONObject(rawJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("manifest.json não é um objeto JSON válido."))
        }
        val schema = obj.optString("schema")
        if (schema != EXPECTED_SCHEMA) {
            return Result.failure(IllegalArgumentException("Schema inesperado: '$schema' (esperado: $EXPECTED_SCHEMA)."))
        }
        val generatedAt = obj.optString("generated_at_utc")
        val arr = obj.optJSONArray("artifacts")
            ?: return Result.failure(IllegalArgumentException("manifest.json sem array 'artifacts'."))
        val artifacts = (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            SnapshotArtifactInfo(
                name = item.optString("name"),
                file = item.optString("file"),
                status = item.optString("status"),
                recordCount = if (item.has("record_count") && !item.isNull("record_count")) item.optInt("record_count") else null,
                bytes = if (item.has("bytes") && !item.isNull("bytes")) item.optLong("bytes") else null,
                sha256 = item.optString("sha256").takeIf { it.isNotBlank() && !item.isNull("sha256") },
                license = item.optString("license"),
                verificationStatus = item.optString("verification_status"),
                errorMessage = item.optString("error_message").takeIf { it.isNotBlank() && !item.isNull("error_message") }
            )
        }
        return Result.success(
            SnapshotManifest(
                schema = schema,
                generatedAtUtc = generatedAt,
                manifestSha256 = HarnessKnowledgeBase.sha256Hex(rawJson),
                okCount = obj.optInt("ok_count"),
                errorCount = obj.optInt("error_count"),
                artifacts = artifacts
            )
        )
    }

    fun verifyArtifactSha256(content: String, expectedSha256: String): Boolean =
        HarnessKnowledgeBase.sha256Hex(content).equals(expectedSha256.trim(), ignoreCase = true)
}
