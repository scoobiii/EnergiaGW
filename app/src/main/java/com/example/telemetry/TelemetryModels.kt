package com.example.telemetry

enum class TelemetryCategory(val labelPt: String) {
    NAVIGATION("Navegação"),
    MAP("Mapa"),
    LAYER("Camada"),
    NETWORK("Rede / API"),
    IMPORT_EXPORT("Importar / Exportar"),
    ERROR("Erro / Atrito")
}

data class TelemetryEventRecord(
    val id: Long = 0,
    val category: TelemetryCategory,
    val actionKey: String,
    val detail: String,
    val isError: Boolean = false,
    val latencyMs: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class TelemetryActionCount(
    val actionKey: String,
    val category: TelemetryCategory,
    val count: Int
)

data class TelemetryFrictionPoint(
    val actionKey: String,
    val errorCount: Int,
    val slowCount: Int,
    val lastDetail: String
)

data class UxTelemetrySummary(
    val totalEvents: Int,
    val uniqueActionCount: Int,
    val errorCount: Int,
    val avgLatencyMs: Long?,
    val slowRequestCount: Int,
    val topActions: List<TelemetryActionCount>,
    val frictionPoints: List<TelemetryFrictionPoint>,
    val recommendations: List<String>
)

data class GitHubReleaseAsset(
    val name: String,
    val downloadCount: Int,
    val sizeBytes: Long,
    val updatedAt: String
)

data class GitHubReleaseStats(
    val tag: String,
    val releaseName: String,
    val publishedAt: String,
    val totalDownloads: Int,
    val assets: List<GitHubReleaseAsset>
)

sealed interface GitHubDownloadsStatus {
    data object Idle : GitHubDownloadsStatus
    data object Loading : GitHubDownloadsStatus
    data class Loaded(
        val releases: List<GitHubReleaseStats>,
        val totalDownloadsAll: Int,
        val fetchedAtMillis: Long,
        val latencyMs: Long,
        val partialError: String? = null
    ) : GitHubDownloadsStatus
    data class Error(val reason: String) : GitHubDownloadsStatus
}
