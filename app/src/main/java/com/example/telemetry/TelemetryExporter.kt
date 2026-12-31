package com.example.telemetry

import com.example.harness.data.HarnessKnowledgeBase
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports local opt-in UX diagnostics and optional GitHub Releases counts
 * as deterministic JSON with local SHA-256 integrity digest (no Ed25519 claim).
 */
object TelemetryExporter {

    fun buildReportJson(
        optInEnabled: Boolean,
        summary: UxTelemetrySummary,
        events: List<TelemetryEventRecord>,
        downloadsStatus: GitHubDownloadsStatus
    ): Pair<String, String> {
        val root = JSONObject()
            .put("schema", "matriz-br.ux-telemetry-report/v1")
            .put("scope", "LOCAL_OPT_IN_ONLY_NO_AUTO_UPLOAD")
            .put("opt_in_enabled", optInEnabled)
            .put("total_events", summary.totalEvents)
            .put("unique_actions", summary.uniqueActionCount)
            .put("error_count", summary.errorCount)
            .put("slow_request_count", summary.slowRequestCount)
            .put("avg_latency_ms", summary.avgLatencyMs ?: JSONObject.NULL)

        val topArr = JSONArray()
        summary.topActions.forEach { item ->
            topArr.put(
                JSONObject()
                    .put("action_key", item.actionKey)
                    .put("category", item.category.name)
                    .put("count", item.count)
            )
        }
        root.put("top_actions", topArr)

        val fricArr = JSONArray()
        summary.frictionPoints.forEach { fp ->
            fricArr.put(
                JSONObject()
                    .put("action_key", fp.actionKey)
                    .put("error_count", fp.errorCount)
                    .put("slow_count", fp.slowCount)
                    .put("last_detail", fp.lastDetail)
            )
        }
        root.put("friction_points", fricArr)

        val recArr = JSONArray()
        summary.recommendations.forEach { recArr.put(it) }
        root.put("recommendations", recArr)

        val ghObj = when (downloadsStatus) {
            is GitHubDownloadsStatus.Loaded -> {
                val relArr = JSONArray()
                downloadsStatus.releases.forEach { rel ->
                    val assetsArr = JSONArray()
                    rel.assets.forEach { a ->
                        assetsArr.put(
                            JSONObject()
                                .put("name", a.name)
                                .put("download_count", a.downloadCount)
                                .put("size_bytes", a.sizeBytes)
                                .put("updated_at", a.updatedAt)
                        )
                    }
                    relArr.put(
                        JSONObject()
                            .put("tag", rel.tag)
                            .put("total_downloads", rel.totalDownloads)
                            .put("assets", assetsArr)
                    )
                }
                JSONObject()
                    .put("status", "loaded")
                    .put("total_downloads_all", downloadsStatus.totalDownloadsAll)
                    .put("releases", relArr)
            }
            is GitHubDownloadsStatus.Error -> JSONObject()
                .put("status", "error")
                .put("reason", downloadsStatus.reason)
            is GitHubDownloadsStatus.Loading -> JSONObject().put("status", "loading")
            is GitHubDownloadsStatus.Idle -> JSONObject().put("status", "idle")
        }
        root.put("github_releases_downloads", ghObj)

        val recentArr = JSONArray()
        events.take(50).forEach { ev ->
            recentArr.put(
                JSONObject()
                    .put("category", ev.category.name)
                    .put("action_key", ev.actionKey)
                    .put("detail", ev.detail)
                    .put("is_error", ev.isError)
                    .put("latency_ms", ev.latencyMs ?: JSONObject.NULL)
                    .put("created_at_ms", ev.createdAtMillis)
            )
        }
        root.put("recent_events", recentArr)

        val canonical = root.toString(2)
        val digest = HarnessKnowledgeBase.sha256Hex(canonical)
        val withHash = root.put("payload_sha256_local", digest).toString(2)
        return withHash to digest
    }
}
