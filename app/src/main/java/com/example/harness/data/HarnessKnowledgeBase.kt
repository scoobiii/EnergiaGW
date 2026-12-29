package com.example.harness.data

import com.example.harness.model.HarnessEvidence
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

data class PsychrometricPoint(
    val label: String,
    val tempC: Double,
    val rhPct: Double,
    val pressureKpa: Double,
    val moistAirDensityKgM3: Double,
    val humidityRatioGKg: Double,
    val dewPointC: Double,
    val wetBulbStullC: Double,
    val densityDropVsIsoPct: Double,
    val minOversizeFactor: Double
)

data class FuelFlowPoint(
    val fuel: String,
    val lhvMjKg: Double,
    val kgPerSec: Double,
    val kgPerHour: Double
)

data class KnowledgeReport(
    val summary: String,
    val evidences: List<HarnessEvidence>
)

/**
 * Base de conhecimento determinística e honesta do Harness:
 * - Equações psicrométricas (Magnus-Tetens + Stull 2011), vazões fuel-flex,
 *   balanço de termotrigeração e corrente em 800 VDC calculados em tempo real.
 * - Fatos públicos verificados sobre dutos no Brasil e separação de repositórios.
 * - Nunca inventa dimensões, normas publicadas ou confirmação oficial inexistente.
 */
object HarnessKnowledgeBase {

    const val PAPER_VERSION = "0.1.0-draft (2026-12-28)"
    const val PAPER_CLASSIFICATION = "TECHNICAL_POSITION_PAPER / CONCEPTUAL_STUDY_NOT_CERTIFIED"

    private const val RD = 287.058
    private const val RV = 461.495
    private const val KW_PER_TR = 3.51685

    fun computePsychrometricPoint(
        label: String,
        tempC: Double,
        rhPct: Double,
        pressureKpa: Double,
        referenceIsoDensity: Double? = null
    ): PsychrometricPoint {
        val esKpa = 0.61094 * exp(17.625 * tempC / (tempC + 243.04))
        val eKpa = (rhPct / 100.0) * esKpa
        val wKgKg = 0.621945 * eKpa / (pressureKpa - eKpa)
        val tK = tempC + 273.15
        val rho = ((pressureKpa - eKpa) * 1000.0) / (RD * tK) + (eKpa * 1000.0) / (RV * tK)

        val a = 17.625
        val b = 243.04
        val gamma = ln(rhPct / 100.0) + (a * tempC) / (b + tempC)
        val tDp = (b * gamma) / (a - gamma)

        val tWb = tempC * atan(0.151977 * sqrt(rhPct + 8.313659)) +
            atan(tempC + rhPct) -
            atan(rhPct - 1.676331) +
            0.00391838 * rhPct.pow(1.5) * atan(0.023101 * rhPct) -
            4.686035

        val ref = referenceIsoDensity ?: rho
        val dropPct = ((rho / ref) - 1.0) * 100.0
        val oversize = ref / rho

        return PsychrometricPoint(
            label = label,
            tempC = tempC,
            rhPct = rhPct,
            pressureKpa = pressureKpa,
            moistAirDensityKgM3 = rho,
            humidityRatioGKg = wKgKg * 1000.0,
            dewPointC = tDp,
            wetBulbStullC = tWb,
            densityDropVsIsoPct = dropPct,
            minOversizeFactor = oversize
        )
    }

    fun referencePoints(): List<PsychrometricPoint> {
        val iso = computePsychrometricPoint("ISO 15 °C / 60% / 0 m", 15.0, 60.0, 101.325)
        return listOf(
            iso,
            computePsychrometricPoint("UK 2022 ref. 40 °C / 60% / 0 m", 40.0, 60.0, 101.325, iso.moistAirDensityKgM3),
            computePsychrometricPoint("Global Warm 45 °C / 60% / 0 m", 45.0, 60.0, 101.325, iso.moistAirDensityKgM3),
            computePsychrometricPoint("Global Warm 45 °C / 60% / 800 m", 45.0, 60.0, 92.100, iso.moistAirDensityKgM3)
        )
    }

    fun computeFuelFlows(netElectricalKw: Double = 1000.0, etaEl: Double = 0.30): List<FuelFlowPoint> {
        val qCombKw = netElectricalKw / etaEl
        val fuels = listOf(
            "GN (CH₄)" to 50.0,
            "Etanol (E100)" to 24.8,
            "Biodiesel (B100)" to 37.2,
            "Hidrogênio (H₂)" to 120.0
        )
        return fuels.map { (name, lhv) ->
            val kgSec = qCombKw / (lhv * 1000.0)
            FuelFlowPoint(
                fuel = name,
                lhvMjKg = lhv,
                kgPerSec = kgSec,
                kgPerHour = kgSec * 3600.0
            )
        }
    }

    fun buildIsoGlobalWarmReport(): KnowledgeReport {
        val pts = referencePoints()
        val p15 = pts[0]
        val p40 = pts[1]
        val p45 = pts[2]
        val p800 = pts[3]

        val qComb = 1000.0 / 0.30
        val qExh = qComb * 0.70 * 0.90
        val qHrsg = qExh * 0.70
        val qCold1 = qHrsg * 0.70
        val tr1 = qCold1 / KW_PER_TR
        val qRej1 = qHrsg + qCold1
        val qCold2 = qHrsg * 1.20
        val tr2 = qCold2 / KW_PER_TR
        val qRej2 = qHrsg + qCold2

        val iNom = 1_000_000.0 / 800.0
        val i125 = iNom * 1.25
        val flows = computeFuelFlows()

        val summary = buildString {
            append("ISO Global Warm ($PAPER_VERSION) — estudo conceitual NÃO certificado (não é norma ISO publicada). ")
            append(
                String.format(
                    Locale.US,
                    "Psicrometria: 15 °C → ρ=%.4f kg/m³ (w=%.2f g/kg); 40 °C → ρ=%.4f (%.2f%%); " +
                        "45 °C/0 m → ρ=%.4f (w=%.2f g/kg, T_wb=%.2f °C, %.2f%%, sobredim. mín. %.4f×); " +
                        "45 °C/800 m (92,1 kPa) → ρ=%.4f (%.2f%%, %.4f×; Stull é calibrado em 101,325 kPa). ",
                    p15.moistAirDensityKgM3, p15.humidityRatioGKg,
                    p40.moistAirDensityKgM3, p40.densityDropVsIsoPct,
                    p45.moistAirDensityKgM3, p45.humidityRatioGKg, p45.wetBulbStullC, p45.densityDropVsIsoPct, p45.minOversizeFactor,
                    p800.moistAirDensityKgM3, p800.densityDropVsIsoPct, p800.minOversizeFactor
                )
            )
            append(
                String.format(
                    Locale.US,
                    "Termotrigeração (η_el=30%%): Q_comb=%.1f, Q_exh=%.1f, Q_HRSG=%.1f kWth; " +
                        "COP 0,70=%.1f kWf (%.1f TR, Q_rej=%.1f kWth); " +
                        "COP 1,20=%.1f kWf (%.1f TR, Q_rej=%.1f kWth — atenção à cristalização LiBr >40 °C). ",
                    qComb, qExh, qHrsg,
                    qCold1, tr1, qRej1,
                    qCold2, tr2, qRej2
                )
            )
            append(
                String.format(
                    Locale.US,
                    "800 VDC / 1 MWe: %.1f A nominal (%.1f A a 125%%). ",
                    iNom, i125
                )
            )
            append("Vazões p/ 1 MWe: ")
            append(
                flows.joinToString(" · ") {
                    String.format(Locale.US, "%s %.1f kg/h", it.fuel, it.kgPerHour)
                }
            )
            append(".")
        }

        val sha = sha256Hex(summary)
        return KnowledgeReport(
            summary = summary,
            evidences = listOf(
                HarnessEvidence(
                    source = "Paper ISO Global Warm ($PAPER_VERSION) · cálculo determinístico local",
                    timestampMillis = System.currentTimeMillis(),
                    sha256 = sha,
                    confirmationLevel = PAPER_CLASSIFICATION
                ),
                HarnessEvidence(
                    source = "Referências verificadas: ISO 3977-2, ISO 2314, Stull (2011), Met Office UK 19/07/2022 (40,3 °C)",
                    timestampMillis = null,
                    sha256 = null,
                    confirmationLevel = "Base normativa e histórica pública"
                )
            )
        )
    }

    fun buildFourPipelinesReport(
        ethanolOsmCount: Int?,
        logumOsmCount: Int?,
        alcooldutoOsmCount: Int?
    ): KnowledgeReport {
        val summary = "Nenhuma cidade no Brasil hoje entrega os 4 dutos dedicados (GN + etanol + biodiesel + H₂). " +
            "Paulínia (SP) é o nó mais completo entre os polos analisados: Gasbol (TBG), malha NTS, REPLAN e rota do etanolduto Logum/Transpetro " +
            "(ligada a Ribeirão Preto, Uberaba, Guararema, Guarulhos e Duque de Caxias). " +
            "Biodieselduto dedicado e hidrogenioduto comercial NÃO existem em operação no Brasil (biodiesel é majoritariamente rodoviário; H₂ é cativo/on-site, Lei 14.948/2024). " +
            "Auditoria OSM local → substance=ethanol: ${ethanolOsmCount ?: "n/m"}, operator~Logum: ${logumOsmCount ?: "n/m"}, description~Alcoolduto: ${alcooldutoOsmCount ?: "n/m"}."

        return KnowledgeReport(
            summary = summary,
            evidences = listOf(
                HarnessEvidence(
                    source = "Fontes públicas (ANP / EPE / Transpetro / TBG / Logum / Lei 14.948/2024)",
                    timestampMillis = System.currentTimeMillis(),
                    sha256 = sha256Hex(summary),
                    confirmationLevel = "Auditoria factual de infraestrutura (OSM segue Pendente)"
                )
            )
        )
    }

    fun buildIntegratedReposReport(): KnowledgeReport {
        val summary = "Separação de repositórios e projetos integrados: " +
            "• scoobiii/parametrIX: CAD/CAE/CAM, VUC (SHA-256 + Ed25519) e documento normativo ISO Global Warm em docs/ (fora deste workspace Android). " +
            "• scoobiii/EnergiaGW: app Android Matriz BR (painel BEN 2025, MapLibre/Esri/OpenInfraMap, auditoria Overpass e Harness + Qwen local). " +
            "• Brazil-Energy-Matrix-Dashboard: referência conceitual de indicadores da matriz elétrica. " +
            "• energy-data-br: auditoria de dutos e pistas OSM (ODbL 1.0, não oficial). " +
            "• MEX-Portal: evitar misturar como fonte primária; camada Planejamento MEx permanece vazia até GeoJSON real."

        return KnowledgeReport(
            summary = summary,
            evidences = listOf(
                HarnessEvidence(
                    source = "EnergyCatalog + mapeamento de repositórios scoobiii",
                    timestampMillis = System.currentTimeMillis(),
                    sha256 = sha256Hex(summary),
                    confirmationLevel = "Governança de arquitetura verificada"
                )
            )
        )
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
