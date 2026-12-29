package com.example

import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonParseResult
import com.example.energy_data_br.data.GeoJsonTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeoJsonToolsEdgeTest {

    @Test
    fun parseAndValidate_coversAllErrorAndNormalizationBranches() {
        assertTrue(GeoJsonTools.parseAndValidate("a.geojson", ByteArray(0)) is GeoJsonParseResult.Invalid)
        assertTrue(
            GeoJsonTools.parseAndValidate("huge.geojson", ByteArray(5 * 1024 * 1024 + 1)) is GeoJsonParseResult.Invalid
        )
        assertTrue(
            GeoJsonTools.parseAndValidate(
                "nofeat.geojson",
                """{"type":"FeatureCollection"}""".toByteArray()
            ) is GeoJsonParseResult.Invalid
        )
        assertTrue(
            GeoJsonTools.parseAndValidate(
                "badtype.geojson",
                """{"type":"Point","coordinates":[0,0]}""".toByteArray()
            ) is GeoJsonParseResult.Invalid
        )
        assertTrue(
            GeoJsonTools.parseAndValidate(
                "featNoGeom.geojson",
                """{"type":"Feature","properties":{}}""".toByteArray()
            ) is GeoJsonParseResult.Invalid
        )

        // Single valid Feature with blank fileName normalizes to FeatureCollection
        val singleOk = GeoJsonTools.parseAndValidate(
            "",
            """{"type":"Feature","geometry":{"type":"Point","coordinates":[-47.1,-22.7]},"properties":{}}""".toByteArray()
        )
        assertTrue(singleOk is GeoJsonParseResult.Valid)
        val singleLayer = (singleOk as GeoJsonParseResult.Valid).layer
        assertEquals("corredor.geojson", singleLayer.fileName)
        assertEquals("Point", singleLayer.geometryTypes)
        assertEquals(1, singleLayer.featureCount)

        // FeatureCollection containing non-object entry and missing geometry type yields "N/D"
        val partialFc = GeoJsonTools.parseAndValidate(
            "partial.geojson",
            """{"type":"FeatureCollection","features":[123,{"type":"Feature","properties":{}}]}""".toByteArray()
        )
        assertTrue(partialFc is GeoJsonParseResult.Valid)
        assertEquals("N/D", (partialFc as GeoJsonParseResult.Valid).layer.geometryTypes)
    }

    @Test
    fun buildEnergyDataBrGeoJson_skipsSegmentsWithMissingEndpoints() {
        val hub = EnergyCatalog.pipelineHubs.first()
        val orphanDest = EnergyCatalog.pipelineSegments.first().copy(
            originHubId = hub.id,
            destinationHubId = "missing"
        )
        val json = GeoJsonTools.buildEnergyDataBrGeoJson(
            hubs = listOf(hub),
            segments = listOf(orphanDest)
        )
        val parsed = GeoJsonTools.parseAndValidate("check.geojson", json.toByteArray())
        assertTrue(parsed is GeoJsonParseResult.Valid)
        assertEquals(1, (parsed as GeoJsonParseResult.Valid).layer.featureCount)

        val orphanOrigin = orphanDest.copy(originHubId = "missing", destinationHubId = hub.id)
        val json2 = GeoJsonTools.buildEnergyDataBrGeoJson(
            hubs = listOf(hub),
            segments = listOf(orphanOrigin)
        )
        val parsed2 = GeoJsonTools.parseAndValidate("check2.geojson", json2.toByteArray())
        assertEquals(1, (parsed2 as GeoJsonParseResult.Valid).layer.featureCount)

        // Ensure standard catalog export succeeds cleanly
        assertTrue(
            GeoJsonTools.buildEnergyDataBrGeoJson(
                EnergyCatalog.pipelineHubs,
                EnergyCatalog.pipelineSegments
            ).contains("FeatureCollection")
        )
    }
}
