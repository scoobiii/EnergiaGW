package com.example

import com.example.energy_data_br.model.VerificationSnapshot
import com.example.energy_data_br.model.VerificationStatus
import com.example.harness.data.AuditReceiptExporter
import com.example.harness.data.GlobalWarmEngine
import com.example.harness.data.GlobalWarmInput
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlobalWarmAndReceiptTest {

    @Test
    fun pressureAtAltitude_computesSeaLevelPlanaltoAndClamps() {
        assertEquals(101.325, GlobalWarmEngine.pressureAtAltitudeKpa(-50.0), 1e-6)
        assertEquals(101.325, GlobalWarmEngine.pressureAtAltitudeKpa(0.0), 1e-6)
        assertEquals(92.076, GlobalWarmEngine.pressureAtAltitudeKpa(800.0), 0.02)
        val clampedHigh = GlobalWarmEngine.pressureAtAltitudeKpa(10000.0)
        assertEquals(GlobalWarmEngine.pressureAtAltitudeKpa(4000.0), clampedHigh, 1e-6)
    }

    @Test
    fun evaluate_matchesVerifiedIso45CAnd800mPhysics() {
        val iso = GlobalWarmEngine.evaluate(GlobalWarmInput(tempC = 15.0, rhPct = 60.0, altitudeM = 0.0))
        assertEquals(1.2203, iso.sitePoint.moistAirDensityKgM3, 0.001)
        assertEquals(6.33, iso.sitePoint.humidityRatioGKg, 0.05)
        assertEquals(7.30, iso.sitePoint.dewPointC, 0.05)
        assertEquals(10.52, iso.sitePoint.wetBulbStullC, 0.05)
        assertFalse(iso.wetBulbWarning)
        assertFalse(iso.altitudeStullCaveat)

        val gw45 = GlobalWarmEngine.evaluate(GlobalWarmInput(tempC = 45.0, rhPct = 60.0, altitudeM = 0.0))
        assertEquals(1.0857, gw45.sitePoint.moistAirDensityKgM3, 0.001)
        assertEquals(37.45, gw45.sitePoint.humidityRatioGKg, 0.05)
        assertEquals(35.43, gw45.sitePoint.dewPointC, 0.05)
        assertEquals(37.47, gw45.sitePoint.wetBulbStullC, 0.1)
        assertEquals(-11.03, gw45.sitePoint.densityDropVsIsoPct, 0.05)
        assertEquals(1.1240, gw45.sitePoint.minOversizeFactor, 0.002)
        assertTrue(gw45.wetBulbWarning)
        assertFalse(gw45.altitudeStullCaveat)

        // Thermotrigeneration + 800 VDC + Fuel-Flex (1 MWe, eta = 30%)
        assertEquals(3333.3, gw45.qCombKw, 0.2)
        assertEquals(2100.0, gw45.qExhaustKw, 0.2)
        assertEquals(1470.0, gw45.qHrsgKw, 0.2)
        assertEquals(1029.0, gw45.singleEffectColdKw, 0.2)
        assertEquals(292.6, gw45.singleEffectTr, 0.2)
        assertEquals(2499.0, gw45.singleEffectRejKw, 0.2)
        assertEquals(1764.0, gw45.doubleEffectColdKw, 0.2)
        assertEquals(501.6, gw45.doubleEffectTr, 0.2)
        assertEquals(3234.0, gw45.doubleEffectRejKw, 0.2)
        assertEquals(1250.0, gw45.bus800VdcNominalA, 0.1)
        assertEquals(1562.5, gw45.bus800VdcDesign125A, 0.1)
        assertEquals(4, gw45.fuelFlows.size)

        val planalto = GlobalWarmEngine.evaluate(GlobalWarmInput(tempC = 45.0, rhPct = 60.0, altitudeM = 800.0))
        assertEquals(0.9846, planalto.sitePoint.moistAirDensityKgM3, 0.002)
        assertTrue(planalto.altitudeStullCaveat)
        assertTrue(planalto.wetBulbWarning)
    }

    @Test
    fun evaluate_clampsOutOfRangeInputsAndProvidesPresets() {
        val low = GlobalWarmEngine.evaluate(
            GlobalWarmInput(tempC = -10.0, rhPct = 1.0, altitudeM = -50.0, netElectricalMw = 0.01, etaElPct = 5.0)
        )
        assertEquals(15.0, low.input.tempC, 1e-6)
        assertEquals(20.0, low.input.rhPct, 1e-6)
        assertEquals(0.0, low.input.altitudeM, 1e-6)
        assertEquals(0.5, low.input.netElectricalMw, 1e-6)
        assertEquals(25.0, low.input.etaElPct, 1e-6)

        val high = GlobalWarmEngine.evaluate(
            GlobalWarmInput(tempC = 99.0, rhPct = 100.0, altitudeM = 5000.0, netElectricalMw = 20.0, etaElPct = 90.0)
        )
        assertEquals(50.0, high.input.tempC, 1e-6)
        assertEquals(90.0, high.input.rhPct, 1e-6)
        assertEquals(1200.0, high.input.altitudeM, 1e-6)
        assertEquals(5.0, high.input.netElectricalMw, 1e-6)
        assertEquals(45.0, high.input.etaElPct, 1e-6)

        val presets = GlobalWarmEngine.presets()
        assertEquals(4, presets.size)
        assertEquals("Global Warm 45 °C", presets[2].first)
    }

    @Test
    fun auditReceiptExporter_isDeterministicAndIncludesEvidences() {
        val snapshot = GlobalWarmEngine.evaluate(GlobalWarmInput())
        val (emptyJson, emptyHash) = AuditReceiptExporter.buildReceiptJson(
            snapshot = snapshot,
            overpassEvidences = emptyList(),
            overallEthanolStatus = "Pendente",
            generatedAtMillis = 1700000000000L
        )
        val (emptyJson2, emptyHash2) = AuditReceiptExporter.buildReceiptJson(
            snapshot = snapshot,
            overpassEvidences = emptyList(),
            overallEthanolStatus = "Pendente",
            generatedAtMillis = 1700000000000L
        )
        assertEquals(64, emptyHash.length)
        assertEquals(emptyHash, emptyHash2)
        assertEquals(emptyJson, emptyJson2)

        val sampleEvidence = VerificationSnapshot(
            id = 1L,
            specId = "osm_description_alcoolduto",
            title = "Alcoolduto",
            osmTagHint = "description~\"Alcoolduto\"i",
            status = VerificationStatus.VERIFIED_OSM,
            httpCode = 200,
            elementCount = 7,
            payloadSha256 = "2829a3680000000000000000000000000000000000000000000000003b13eb07",
            payloadBytes = 1941,
            licenseAttribution = "ODbL 1.0 © OpenStreetMap contributors",
            sourceClass = "Descoberta colaborativa",
            rawSnippet = "{}",
            sampleNames = "Alcoolduto",
            errorMessage = null,
            checkedAtMillis = 1700000001234L
        )

        val (withEvJson, withEvHash) = AuditReceiptExporter.buildReceiptJson(
            snapshot = snapshot,
            overpassEvidences = listOf(sampleEvidence),
            overallEthanolStatus = "Descoberta OSM",
            generatedAtMillis = 1700000000000L
        )
        assertNotEquals(emptyHash, withEvHash)
        assertEquals(64, withEvHash.length)

        val parsed = JSONObject(withEvJson)
        assertEquals(withEvHash, parsed.getString("envelopeSha256"))
        val payload = parsed.getJSONObject("payload")
        assertEquals(AuditReceiptExporter.SCHEMA_ID, payload.getString("schema"))
        assertEquals("Descoberta OSM", payload.getString("ethanolOverallStatus"))
        assertTrue(payload.getString("signatureNote").contains("sem assinatura Ed25519"))
        assertEquals(1, payload.getJSONArray("overpassAudits").length())
        assertEquals(4, payload.getJSONObject("globalWarmSimulation").getJSONArray("fuelFlows").length())

        val (defaultJson, defaultHash) = AuditReceiptExporter.buildReceiptJson(
            snapshot = snapshot,
            overpassEvidences = emptyList(),
            overallEthanolStatus = "Pendente"
        )
        assertEquals(64, defaultHash.length)
        assertTrue(JSONObject(defaultJson).getJSONObject("payload").getLong("generatedAtMillis") > 0L)
    }
}
