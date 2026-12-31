package com.example.energy_data_br.data

import com.example.energy_data_br.model.PipelineHub
import com.example.energy_data_br.model.PipelineSegment
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class ImportedGeoJsonLayer(
    val fileName: String,
    val rawGeoJson: String,
    val featureCount: Int,
    val geometryTypes: String,
    val sha256: String,
    val byteSize: Int,
    val importedAtMillis: Long
)

sealed interface GeoJsonParseResult {
    data class Valid(val layer: ImportedGeoJsonLayer) : GeoJsonParseResult
    data class Invalid(val reason: String) : GeoJsonParseResult
}

object GeoJsonTools {

    private const val MAX_IMPORT_BYTES = 5 * 1024 * 1024 // 5 MB safety cap

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun parseAndValidate(fileName: String, rawBytes: ByteArray): GeoJsonParseResult {
        if (rawBytes.isEmpty()) {
            return GeoJsonParseResult.Invalid("Arquivo vazio.")
        }
        if (rawBytes.size > MAX_IMPORT_BYTES) {
            return GeoJsonParseResult.Invalid("Arquivo excede o limite de 5 MB.")
        }

        val text = rawBytes.toString(Charsets.UTF_8)
        return try {
            val root = JSONObject(text)
            val type = root.optString("type")
            val geomTypes = linkedSetOf<String>()

            val normalizedJson: String
            val count: Int
            when (type) {
                "FeatureCollection" -> {
                    val features = root.optJSONArray("features")
                        ?: return GeoJsonParseResult.Invalid("FeatureCollection sem array 'features'.")
                    for (i in 0 until features.length()) {
                        val f = features.optJSONObject(i) ?: continue
                        val gType = f.optJSONObject("geometry")?.optString("type").orEmpty()
                        if (gType.isNotBlank()) geomTypes.add(gType)
                    }
                    count = features.length()
                    normalizedJson = root.toString()
                }
                "Feature" -> {
                    val gType = root.optJSONObject("geometry")?.optString("type").orEmpty()
                    if (gType.isBlank()) {
                        return GeoJsonParseResult.Invalid("Feature sem campo 'geometry.type' válido.")
                    }
                    geomTypes.add(gType)
                    count = 1
                    normalizedJson = JSONObject()
                        .put("type", "FeatureCollection")
                        .put("features", JSONArray().put(root))
                        .toString()
                }
                else -> {
                    return GeoJsonParseResult.Invalid(
                        "Tipo GeoJSON não suportado: '$type'. Use FeatureCollection ou Feature."
                    )
                }
            }

            if (count == 0) {
                return GeoJsonParseResult.Invalid("GeoJSON não contém nenhuma feição (0 features).")
            }

            GeoJsonParseResult.Valid(
                ImportedGeoJsonLayer(
                    fileName = fileName.ifBlank { "corredor.geojson" },
                    rawGeoJson = normalizedJson,
                    featureCount = count,
                    geometryTypes = geomTypes.joinToString(", ").ifBlank { "N/D" },
                    sha256 = sha256Hex(rawBytes),
                    byteSize = rawBytes.size,
                    importedAtMillis = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            GeoJsonParseResult.Invalid("JSON inválido: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    fun buildEnergyDataBrGeoJson(
        hubs: List<PipelineHub>,
        segments: List<PipelineSegment>
    ): String {
        val features = JSONArray()
        val hubsById = hubs.associateBy { it.id }

        hubs.forEach { hub ->
            val geometry = JSONObject()
                .put("type", "Point")
                .put("coordinates", JSONArray().put(hub.coordinate.lon).put(hub.coordinate.lat))
            val props = JSONObject()
                .put("kind", "hub")
                .put("name", "${hub.name} (${hub.state})")
                .put("role", hub.hubType.labelPt)
                .put("is_expansion", hub.isExpansion)
                .put("provenance", "Coordenada municipal aproximada · GeoPackage oficial pendente")
            features.put(
                JSONObject()
                    .put("type", "Feature")
                    .put("geometry", geometry)
                    .put("properties", props)
            )
        }

        segments.forEach { seg ->
            val o = hubsById[seg.originHubId] ?: return@forEach
            val d = hubsById[seg.destinationHubId] ?: return@forEach
            val coords = JSONArray()
                .put(JSONArray().put(o.coordinate.lon).put(o.coordinate.lat))
                .put(JSONArray().put(d.coordinate.lon).put(d.coordinate.lat))
            val geometry = JSONObject()
                .put("type", "LineString")
                .put("coordinates", coords)
            val props = JSONObject()
                .put("kind", "segment")
                .put("name", seg.name)
                .put("code", seg.code)
                .put("length", seg.lengthLabel)
                .put("status", seg.status.labelPt)
                .put("is_expansion", seg.isExpansion)
            features.put(
                JSONObject()
                    .put("type", "Feature")
                    .put("geometry", geometry)
                    .put("properties", props)
            )
        }

        return JSONObject()
            .put("type", "FeatureCollection")
            .put("features", features)
            .toString()
    }
}
