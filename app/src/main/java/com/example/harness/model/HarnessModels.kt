package com.example.harness.model

enum class HarnessActionType(val wireName: String, val labelPt: String) {
    SWITCH_TAB("SWITCH_TAB", "Trocar aba"),
    SET_MAP_MODE("SET_MAP_MODE", "Modo do mapa"),
    SET_BASEMAP("SET_BASEMAP", "Base cartográfica"),
    TOGGLE_LAYER("TOGGLE_LAYER", "Camada do mapa"),
    FOCUS_HUB("FOCUS_HUB", "Centralizar terminal"),
    RUN_OVERPASS_CHECK("RUN_OVERPASS_CHECK", "Auditoria Overpass"),
    STATUS_REPORT("STATUS_REPORT", "Relatório de evidências"),
    KNOWLEDGE_QUERY("KNOWLEDGE_QUERY", "Consulta de conhecimento"),
    QUERY_ENERGY_DATA_BR("QUERY_ENERGY_DATA_BR", "API energy-data-br")
}

data class HarnessIntent(
    val action: HarnessActionType,
    val target: String,
    val enabled: Boolean? = null,
    val explanation: String = ""
)

sealed interface HarnessValidationResult {
    data class Valid(val intent: HarnessIntent, val normalizedJson: String) : HarnessValidationResult
    data class Rejected(val reason: String, val rawResponse: String) : HarnessValidationResult
}

data class HarnessEvidence(
    val source: String,
    val timestampMillis: Long?,
    val sha256: String?,
    val confirmationLevel: String
)

data class HarnessMessage(
    val id: Long,
    val userPrompt: String,
    val summary: String,
    val intent: HarnessIntent? = null,
    val executed: Boolean = false,
    val rejectedReason: String? = null,
    val rawModelOutput: String = "",
    val modelId: String = "",
    val endpoint: String = "",
    val latencyMs: Long = 0L,
    val evidences: List<HarnessEvidence> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis()
)

sealed interface QwenServerStatus {
    data object Unknown : QwenServerStatus
    data object Checking : QwenServerStatus
    data class Online(
        val modelId: String,
        val nCtx: Int?,
        val latencyMs: Long
    ) : QwenServerStatus
    data class Offline(val reason: String) : QwenServerStatus
}

data class MapFocusRequest(
    val lat: Double,
    val lon: Double,
    val zoom: Double,
    val label: String,
    val nonce: Long
)
