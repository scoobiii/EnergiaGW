package com.example.energy_data_br.remote

import com.example.energy_data_br.model.OverpassCheckSpec
import com.example.energy_data_br.model.VerificationSnapshot
import com.example.energy_data_br.model.VerificationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Cliente real para a API pública Overpass (OpenStreetMap).
 * Proveniência conforme PR #1 (energy-data-br):
 *  - Fonte colaborativa de descoberta, NÃO é registro regulatório oficial.
 *  - Registra payload bruto (snippet), tamanho em bytes, SHA-256, timestamp e licença ODbL 1.0.
 */
class OverpassService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val overpassUrl = "https://overpass-api.de/api/interpreter"
    private val licenseText = "ODbL 1.0 · © OpenStreetMap contributors"
    private val sourceClassText = "Descoberta colaborativa (não oficial)"

    suspend fun runCheck(spec: OverpassCheckSpec): VerificationSnapshot = withContext(Dispatchers.IO) {
        val checkedAt = System.currentTimeMillis()
        try {
            val formBody = FormBody.Builder()
                .add("data", spec.overpassQuery)
                .build()

            val request = Request.Builder()
                .url(overpassUrl)
                .header("User-Agent", "MatrizBR-Android/1.0 (energy-data-br provenance audit)")
                .post(formBody)
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val rawBytes = rawBody.toByteArray(Charsets.UTF_8)
                val sha256 = sha256Hex(rawBody.ifEmpty { "${spec.id}:HTTP_${response.code}:$checkedAt" })
                val snippet = rawBody.take(320).replace("\n", " ").trim()

                if (!response.isSuccessful) {
                    return@withContext VerificationSnapshot(
                        specId = spec.id,
                        title = spec.title,
                        osmTagHint = spec.osmTagHint,
                        status = VerificationStatus.OFFLINE_ERROR,
                        httpCode = response.code,
                        elementCount = 0,
                        payloadSha256 = sha256,
                        payloadBytes = rawBytes.size,
                        licenseAttribution = licenseText,
                        sourceClass = sourceClassText,
                        rawSnippet = snippet,
                        sampleNames = "",
                        errorMessage = "Overpass retornou HTTP ${response.code}",
                        checkedAtMillis = checkedAt
                    )
                }

                val json = JSONObject(rawBody)
                val elements = json.optJSONArray("elements")
                val count = elements?.length() ?: 0
                val samples = linkedSetOf<String>()

                if (elements != null) {
                    for (i in 0 until minOf(count, 20)) {
                        val el = elements.optJSONObject(i) ?: continue
                        val tags = el.optJSONObject("tags")
                        val label = tags?.optString("name").orEmpty()
                            .ifBlank { tags?.optString("operator").orEmpty() }
                            .ifBlank { tags?.optString("substance").orEmpty() }
                            .ifBlank { "${el.optString("type")} #${el.optLong("id")}" }
                        if (label.isNotBlank()) samples.add(label)
                        if (samples.size >= 4) break
                    }
                }

                VerificationSnapshot(
                    specId = spec.id,
                    title = spec.title,
                    osmTagHint = spec.osmTagHint,
                    status = if (count > 0) VerificationStatus.VERIFIED_OSM else VerificationStatus.NO_DATA_FOUND,
                    httpCode = response.code,
                    elementCount = count,
                    payloadSha256 = sha256,
                    payloadBytes = rawBytes.size,
                    licenseAttribution = licenseText,
                    sourceClass = sourceClassText,
                    rawSnippet = snippet,
                    sampleNames = samples.joinToString(" · "),
                    errorMessage = null,
                    checkedAtMillis = checkedAt
                )
            }
        } catch (e: Exception) {
            val fallbackPayload = "${spec.id}:ERROR:${e.javaClass.simpleName}:$checkedAt"
            VerificationSnapshot(
                specId = spec.id,
                title = spec.title,
                osmTagHint = spec.osmTagHint,
                status = VerificationStatus.OFFLINE_ERROR,
                httpCode = 0,
                elementCount = 0,
                payloadSha256 = sha256Hex(fallbackPayload),
                payloadBytes = 0,
                licenseAttribution = licenseText,
                sourceClass = sourceClassText,
                rawSnippet = "",
                sampleNames = "",
                errorMessage = e.localizedMessage ?: e.javaClass.simpleName,
                checkedAtMillis = checkedAt
            )
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
