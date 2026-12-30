package com.example.harness.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

data class GlobalWarmInput(
    val tempC: Double = 45.0,
    val rhPct: Double = 60.0,
    val altitudeM: Double = 0.0,
    val netElectricalMw: Double = 1.0,
    val etaElPct: Double = 30.0
)

data class GlobalWarmSnapshot(
    val input: GlobalWarmInput,
    val pressureKpa: Double,
    val isoReference: PsychrometricPoint,
    val sitePoint: PsychrometricPoint,
    val wetBulbWarning: Boolean,
    val altitudeStullCaveat: Boolean,
    val qCombKw: Double,
    val qExhaustKw: Double,
    val qHrsgKw: Double,
    val singleEffectColdKw: Double,
    val singleEffectTr: Double,
    val singleEffectRejKw: Double,
    val doubleEffectColdKw: Double,
    val doubleEffectTr: Double,
    val doubleEffectRejKw: Double,
    val bus800VdcNominalA: Double,
    val bus800VdcDesign125A: Double,
    val fuelFlows: List<FuelFlowPoint>
)

/**
 * Motor determinístico interativo para estudo conceitual ISO Global Warm (45 °C / 60% UR).
 * Todas as saídas são calculadas em tempo real a partir da física básica
 * (ISA, Magnus-Tetens, Stull 2011) — NÃO substitui mapa OEM nem projeto certificado.
 */
object GlobalWarmEngine {

    private const val KW_PER_TR = 3.51685

    fun pressureAtAltitudeKpa(altitudeM: Double): Double {
        val clamped = altitudeM.coerceIn(0.0, 4000.0)
        return 101.325 * (1.0 - 2.25577e-5 * clamped).pow(5.25588)
    }

    fun evaluate(rawInput: GlobalWarmInput): GlobalWarmSnapshot {
        val input = rawInput.copy(
            tempC = rawInput.tempC.coerceIn(15.0, 50.0),
            rhPct = rawInput.rhPct.coerceIn(20.0, 90.0),
            altitudeM = rawInput.altitudeM.coerceIn(0.0, 1200.0),
            netElectricalMw = rawInput.netElectricalMw.coerceIn(0.5, 5.0),
            etaElPct = rawInput.etaElPct.coerceIn(25.0, 45.0)
        )
        val iso = HarnessKnowledgeBase.computePsychrometricPoint(
            label = "ISO 3977-2 (15 °C / 60% / 0 m)",
            tempC = 15.0,
            rhPct = 60.0,
            pressureKpa = 101.325
        )
        val pressureKpa = pressureAtAltitudeKpa(input.altitudeM)
        val site = HarnessKnowledgeBase.computePsychrometricPoint(
            label = "Site (${input.tempC.toInt()} °C / ${input.rhPct.toInt()}% / ${input.altitudeM.toInt()} m)",
            tempC = input.tempC,
            rhPct = input.rhPct,
            pressureKpa = pressureKpa,
            referenceIsoDensity = iso.moistAirDensityKgM3
        )

        val netKw = input.netElectricalMw * 1000.0
        val eta = input.etaElPct / 100.0
        val qComb = netKw / eta
        val qExh = qComb * (1.0 - eta) * 0.90
        val qHrsg = qExh * 0.70

        val cold1 = qHrsg * 0.70
        val tr1 = cold1 / KW_PER_TR
        val rej1 = qHrsg + cold1

        val cold2 = qHrsg * 1.20
        val tr2 = cold2 / KW_PER_TR
        val rej2 = qHrsg + cold2

        val iNom = (netKw * 1000.0) / 800.0
        val i125 = iNom * 1.25
        val flows = HarnessKnowledgeBase.computeFuelFlows(netElectricalKw = netKw, etaEl = eta)

        return GlobalWarmSnapshot(
            input = input,
            pressureKpa = pressureKpa,
            isoReference = iso,
            sitePoint = site,
            wetBulbWarning = site.wetBulbStullC >= 32.0,
            altitudeStullCaveat = input.altitudeM > 0.0,
            qCombKw = qComb,
            qExhaustKw = qExh,
            qHrsgKw = qHrsg,
            singleEffectColdKw = cold1,
            singleEffectTr = tr1,
            singleEffectRejKw = rej1,
            doubleEffectColdKw = cold2,
            doubleEffectTr = tr2,
            doubleEffectRejKw = rej2,
            bus800VdcNominalA = iNom,
            bus800VdcDesign125A = i125,
            fuelFlows = flows
        )
    }

    fun presets(): List<Pair<String, GlobalWarmInput>> = listOf(
        "ISO 15 °C" to GlobalWarmInput(tempC = 15.0, rhPct = 60.0, altitudeM = 0.0),
        "UK 40 °C" to GlobalWarmInput(tempC = 40.0, rhPct = 60.0, altitudeM = 0.0),
        "Global Warm 45 °C" to GlobalWarmInput(tempC = 45.0, rhPct = 60.0, altitudeM = 0.0),
        "Planalto 800 m" to GlobalWarmInput(tempC = 45.0, rhPct = 60.0, altitudeM = 800.0)
    )
}

/**
 * Gera recibo JSON verificável por humanos e agentes de IA, contendo
 * hashes SHA-256 individuais das auditorias Overpass e o hash SHA-256 do envelope.
 */
object AuditReceiptExporter {

    const val SCHEMA_ID = "matriz-br.audit-receipt/v1"

    fun buildReceiptJson(
        snapshot: GlobalWarmSnapshot,
        overpassEvidences: List<com.example.energy_data_br.model.VerificationSnapshot>,
        overallEthanolStatus: String,
        generatedAtMillis: Long = System.currentTimeMillis()
    ): Pair<String, String> {
        val checksArray = JSONArray()
        overpassEvidences.forEach { ev ->
            checksArray.put(
                JSONObject()
                    .put("specId", ev.specId)
                    .put("tag", ev.osmTagHint)
                    .put("httpCode", ev.httpCode)
                    .put("elementCount", ev.elementCount)
                    .put("payloadBytes", ev.payloadBytes)
                    .put("payloadSha256", ev.payloadSha256)
                    .put("status", ev.status.name)
                    .put("sourceClass", ev.sourceClass)
                    .put("license", ev.licenseAttribution)
                    .put("checkedAtMillis", ev.checkedAtMillis)
            )
        }

        val fuelsArray = JSONArray()
        snapshot.fuelFlows.forEach { f ->
            fuelsArray.put(
                JSONObject()
                    .put("fuel", f.fuel)
                    .put("lhvMjKg", f.lhvMjKg)
                    .put("kgPerHour", round2(f.kgPerHour))
            )
        }

        val body = JSONObject()
            .put("schema", SCHEMA_ID)
            .put("classification", HarnessKnowledgeBase.PAPER_CLASSIFICATION)
            .put("paperVersion", HarnessKnowledgeBase.PAPER_VERSION)
            .put("generatedAtMillis", generatedAtMillis)
            .put("ethanolOverallStatus", overallEthanolStatus)
            .put(
                "globalWarmSimulation",
                JSONObject()
                    .put("tempC", round2(snapshot.input.tempC))
                    .put("rhPct", round2(snapshot.input.rhPct))
                    .put("altitudeM", round2(snapshot.input.altitudeM))
                    .put("pressureKpa", round3(snapshot.pressureKpa))
                    .put("netElectricalMw", round2(snapshot.input.netElectricalMw))
                    .put("etaElPct", round2(snapshot.input.etaElPct))
                    .put("moistAirDensityKgM3", round4(snapshot.sitePoint.moistAirDensityKgM3))
                    .put("humidityRatioGKg", round2(snapshot.sitePoint.humidityRatioGKg))
                    .put("dewPointC", round2(snapshot.sitePoint.dewPointC))
                    .put("wetBulbStullC", round2(snapshot.sitePoint.wetBulbStullC))
                    .put("densityDropVsIsoPct", round2(snapshot.sitePoint.densityDropVsIsoPct))
                    .put("minOversizeFactor", round4(snapshot.sitePoint.minOversizeFactor))
                    .put("altitudeStullCaveat", snapshot.altitudeStullCaveat)
                    .put("wetBulbWarning", snapshot.wetBulbWarning)
                    .put("qCombKw", round2(snapshot.qCombKw))
                    .put("qHrsgKw", round2(snapshot.qHrsgKw))
                    .put("singleEffectColdKw", round2(snapshot.singleEffectColdKw))
                    .put("singleEffectRejKw", round2(snapshot.singleEffectRejKw))
                    .put("doubleEffectColdKw", round2(snapshot.doubleEffectColdKw))
                    .put("doubleEffectRejKw", round2(snapshot.doubleEffectRejKw))
                    .put("bus800VdcNominalA", round2(snapshot.bus800VdcNominalA))
                    .put("bus800VdcDesign125A", round2(snapshot.bus800VdcDesign125A))
                    .put("fuelFlows", fuelsArray)
            )
            .put("overpassAudits", checksArray)
            .put("signatureNote", "Integridade SHA-256 local (sem assinatura Ed25519 neste cliente).")

        val canonical = body.toString()
        val digest = HarnessKnowledgeBase.sha256Hex(canonical)
        val envelope = JSONObject()
            .put("payload", body)
            .put("envelopeSha256", digest)
            .toString(2)
        return envelope to digest
    }

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
    private fun round3(v: Double): Double = kotlin.math.round(v * 1000.0) / 1000.0
    private fun round4(v: Double): Double = kotlin.math.round(v * 10000.0) / 10000.0
}
