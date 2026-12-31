package com.example.telemetry

/**
 * Pure deterministic aggregator turning real recorded local events into
 * actionable UX diagnostics without mock data or external transmission.
 */
object TelemetryAnalyzer {

    const val SLOW_REQUEST_THRESHOLD_MS = 2000L

    fun summarize(events: List<TelemetryEventRecord>): UxTelemetrySummary {
        if (events.isEmpty()) {
            return UxTelemetrySummary(
                totalEvents = 0,
                uniqueActionCount = 0,
                errorCount = 0,
                avgLatencyMs = null,
                slowRequestCount = 0,
                topActions = emptyList(),
                frictionPoints = emptyList(),
                recommendations = listOf(
                    "Nenhum evento registrado ainda. Ative a telemetria local e navegue pelo app para gerar diagnósticos reais."
                )
            )
        }

        val errorEvents = events.filter { it.isError }
        val latencies = events.mapNotNull { it.latencyMs }.filter { it >= 0L }
        val avgLatency = if (latencies.isNotEmpty()) latencies.sum() / latencies.size else null
        val slowCount = latencies.count { it >= SLOW_REQUEST_THRESHOLD_MS }

        val topActions = events
            .groupBy { it.actionKey }
            .map { (key, list) ->
                TelemetryActionCount(
                    actionKey = key,
                    category = list.first().category,
                    count = list.size
                )
            }
            .sortedWith(compareByDescending<TelemetryActionCount> { it.count }.thenBy { it.actionKey })
            .take(6)

        val frictionPoints = events
            .filter { it.isError || (it.latencyMs != null && it.latencyMs >= SLOW_REQUEST_THRESHOLD_MS) }
            .groupBy { it.actionKey }
            .map { (key, list) ->
                val latest = list.maxBy { it.createdAtMillis }
                TelemetryFrictionPoint(
                    actionKey = key,
                    errorCount = list.count { it.isError },
                    slowCount = list.count { it.latencyMs != null && it.latencyMs >= SLOW_REQUEST_THRESHOLD_MS },
                    lastDetail = latest.detail
                )
            }
            .sortedWith(compareByDescending<TelemetryFrictionPoint> { it.errorCount * 10 + it.slowCount }.thenBy { it.actionKey })
            .take(5)

        val recommendations = buildRecommendations(
            events = events,
            errorCount = errorEvents.size,
            slowCount = slowCount,
            avgLatencyMs = avgLatency
        )

        return UxTelemetrySummary(
            totalEvents = events.size,
            uniqueActionCount = events.map { it.actionKey }.toSet().size,
            errorCount = errorEvents.size,
            avgLatencyMs = avgLatency,
            slowRequestCount = slowCount,
            topActions = topActions,
            frictionPoints = frictionPoints,
            recommendations = recommendations
        )
    }

    private fun buildRecommendations(
        events: List<TelemetryEventRecord>,
        errorCount: Int,
        slowCount: Int,
        avgLatencyMs: Long?
    ): List<String> {
        val tips = mutableListOf<String>()
        if (errorCount > 0) {
            tips += "$errorCount erro(s) ou falha(s) registrada(s): destaque o modo Esquemático offline e mensagens claras de recuperação."
        }
        if (slowCount > 0 || (avgLatencyMs != null && avgLatencyMs >= SLOW_REQUEST_THRESHOLD_MS)) {
            tips += "$slowCount consulta(s) lenta(s) (>= ${SLOW_REQUEST_THRESHOLD_MS} ms): priorize snapshots pré-gerados e cache local Room."
        }
        val ethanolOimCount = events.count { it.actionKey == "oim_layer:ETHANOL" }
        if (ethanolOimCount > 0) {
            tips += "Camada Alcooldutos foi buscada $ethanolOimCount vez(es) no Web OIM: mantenha o atalho direto para o MapLibre visível."
        }
        val mapLibreCount = events.count { it.actionKey == "map_mode:MAPLIBRE_3_LAYERS" }
        val schematicCount = events.count { it.actionKey == "map_mode:SCHEMATIC" }
        if (schematicCount > mapLibreCount && schematicCount >= 2) {
            tips += "Uso frequente do modo Esquemático ($schematicCount×): considere manter filtros offline e zoom RMSP no topo."
        }
        if (tips.isEmpty()) {
            tips += "Sem atritos ou lentidão crítica detectados nos registros atuais."
        }
        return tips
    }
}
