package com.example.energy_data_br.model

import androidx.compose.ui.graphics.Color

enum class VerificationStatus(val labelPt: String) {
    VERIFIED_OSM("Descoberta OSM"),
    TO_CONFIRM("Pendente"),
    NO_DATA_FOUND("Sem retorno"),
    OFFLINE_ERROR("Offline / Falha")
}

enum class InfraHubType(val labelPt: String) {
    COLLECTOR("Terminal coletor"),
    REFINERY_HUB("Polo de integração"),
    DISTRIBUTION("Distribuição / RMSP"),
    PORT_TERMINAL("Acesso aquaviário")
}

data class EnergySourceItem(
    val id: String,
    val name: String,
    val shareRangeLabel: String,
    val shareMidpointPct: Float,
    val growthLabel: String?,
    val isRenewable: Boolean,
    val color: Color,
    val sourceCitation: String
)

data class GeoPoint(
    val lat: Double,
    val lon: Double
)

data class PipelineHub(
    val id: String,
    val name: String,
    val state: String,
    val coordinate: GeoPoint,
    val hubType: InfraHubType,
    val notes: String,
    val isExpansion: Boolean = false
)

data class PipelineSegment(
    val id: String,
    val code: String,
    val name: String,
    val originHubId: String,
    val destinationHubId: String,
    val operatorName: String,
    val lengthLabel: String,
    val diameterNote: String,
    val segmentType: String,
    val sourceCitation: String,
    val status: VerificationStatus,
    val osmCheckNote: String,
    val isExpansion: Boolean = false
)

data class OverpassCheckSpec(
    val id: String,
    val title: String,
    val description: String,
    val osmTagHint: String,
    val overpassQuery: String
)

data class VerificationSnapshot(
    val id: Long = 0,
    val specId: String,
    val title: String,
    val osmTagHint: String,
    val status: VerificationStatus,
    val httpCode: Int,
    val elementCount: Int,
    val payloadSha256: String,
    val payloadBytes: Int,
    val licenseAttribution: String,
    val sourceClass: String,
    val rawSnippet: String,
    val sampleNames: String,
    val errorMessage: String?,
    val checkedAtMillis: Long
)

data class PrTrackingSpec(
    val repo: String,
    val number: Int,
    val branch: String,
    val targetBranch: String,
    val title: String,
    val statusLabel: String,
    val isMergeable: Boolean,
    val commitsCount: Int,
    val filesChanged: Int,
    val additions: Int,
    val deletions: Int,
    val checksSummary: String,
    val keyCommits: List<String>,
    val reviewNotes: List<String>
)

data class RepoArchitectureItem(
    val id: String,
    val repoName: String,
    val roleLabel: String,
    val recommendationLevel: String,
    val isRecommendedSingleTarget: Boolean,
    val isAvoidedForMap: Boolean,
    val responsibilities: List<String>,
    val artifacts: List<String>
)

data class IntegrationChecklistItem(
    val id: String,
    val title: String,
    val detail: String,
    val targetRepo: String,
    val isChecked: Boolean = false
)

data class MeasuredTagCount(
    val label: String,
    val count: Int,
    val note: String? = null
)

data class OsmRegexFinding(
    val title: String,
    val count: Int,
    val tagsSummary: String,
    val isFalsePositive: Boolean = false
)

enum class OimLayer(
    val hashSuffix: String,
    val labelPt: String,
    val isNativeOim: Boolean = true
) {
    POWER("power", "Energia"),
    OIL_GAS("oil_gas", "Dutos / Óleo & Gás"),
    ETHANOL("ethanol_local", "Alcooldutos", isNativeOim = false),
    TELECOM("telecoms", "Telecom"),
    WATER("water", "Água")
}
