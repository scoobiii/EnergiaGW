package com.example.telemetry.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cloud.CloudSyncStatus
import com.example.dashboard.ui.components.formatTimestampPtBr
import com.example.telemetry.GitHubDownloadsStatus
import com.example.telemetry.TelemetryAnalyzer
import com.example.telemetry.TelemetryEventRecord
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelemetrySheet(
    optInEnabled: Boolean,
    events: List<TelemetryEventRecord>,
    downloadsStatus: GitHubDownloadsStatus,
    cloudSyncStatus: CloudSyncStatus = CloudSyncStatus.Idle,
    userEmail: String? = null,
    onToggleOptIn: (Boolean) -> Unit,
    onFetchDownloads: () -> Unit,
    onCopyReportJson: () -> Unit,
    onClearTelemetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val summary = remember(events) { TelemetryAnalyzer.summarize(events) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Insights,
                    contentDescription = "Telemetria UX e Downloads",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Telemetria UX & Downloads",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Sessão Firestore por UID, telemetria opt-in e contadores GitHub Releases",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Privacy opt-in card
            val consentAccent = if (optInEnabled) StatusVerifiedGreen else MaterialTheme.colorScheme.outline
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, consentAccent.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (optInEnabled) "Coleta opt-in ativa (Room + Firestore)" else "Coleta de telemetria pausada",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (optInEnabled) StatusVerifiedGreen else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (userEmail != null) {
                                "Padrão desligada. Com opt-in ativo, eventos não pessoais vão para seu UID ($userEmail) no Firestore. Sem anúncios."
                            } else {
                                "Salvo localmente neste aparelho (Room). Sem anúncios e sem envio automático."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val syncText = when (cloudSyncStatus) {
                            is CloudSyncStatus.Idle -> null
                            is CloudSyncStatus.Syncing -> "Sincronizando sessão no Firestore…"
                            is CloudSyncStatus.Synced -> "Sessão sincronizada · ${formatTimestampPtBr(cloudSyncStatus.lastSyncedAtMillis)}"
                            is CloudSyncStatus.Error -> "Falha de sync na nuvem: ${cloudSyncStatus.reason}"
                        }
                        if (syncText != null) {
                            Text(
                                text = syncText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cloudSyncStatus is CloudSyncStatus.Error) StatusErrorRed else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Switch(
                        checked = optInEnabled,
                        onCheckedChange = onToggleOptIn,
                        modifier = Modifier.testTag("telemetry_opt_in_switch")
                    )
                }
            }

            // 2. Real GitHub Releases download counts
            DownloadsCard(
                status = downloadsStatus,
                onFetch = onFetchDownloads
            )

            // 3. UX Health KPI row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryKpi(
                    label = "Eventos",
                    value = summary.totalEvents.toString(),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                TelemetryKpi(
                    label = "Erros",
                    value = summary.errorCount.toString(),
                    accent = if (summary.errorCount > 0) StatusErrorRed else StatusVerifiedGreen,
                    modifier = Modifier.weight(1f)
                )
                TelemetryKpi(
                    label = "Latência",
                    value = summary.avgLatencyMs?.let { "${it}ms" } ?: "—",
                    accent = if ((summary.avgLatencyMs ?: 0L) >= TelemetryAnalyzer.SLOW_REQUEST_THRESHOLD_MS) {
                        StatusWarningAmber
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.weight(1f)
                )
                TelemetryKpi(
                    label = "Ações",
                    value = summary.uniqueActionCount.toString(),
                    accent = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }

            // 4. Top used features
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Recursos mais usados",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (summary.topActions.isEmpty()) {
                        Text(
                            text = "Ainda sem registros locais. Ative o opt-in acima e navegue pelas abas e camadas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val maxCount = summary.topActions.maxOf { it.count }.coerceAtLeast(1)
                        summary.topActions.forEach { item ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${item.category.labelPt} · ${formatActionLabel(item.actionKey)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${item.count}×",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { item.count.toFloat() / maxCount.toFloat() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }
            }

            // 5. Friction points (errors & slow requests)
            if (summary.frictionPoints.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusErrorRed.copy(alpha = 0.06f)),
                    border = BorderStroke(1.dp, StatusErrorRed.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = StatusErrorRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Pontos de atrito detectados",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = StatusErrorRed
                            )
                        }
                        summary.frictionPoints.forEach { fp ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${formatActionLabel(fp.actionKey)} · ${fp.errorCount} erro(s), ${fp.slowCount} lento(s)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = fp.lastDetail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Actionable UX improvements (rule-based from real events)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Melhorias de UX sugeridas (regras locais)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    summary.recommendations.forEach { rec ->
                        Text(
                            text = "• $rec",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 7. Export / Clear actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCopyReportJson,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("telemetry_copy_json_btn")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar JSON", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onClearTelemetry,
                    enabled = events.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("telemetry_clear_btn")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Limpar dados", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun DownloadsCard(
    status: GitHubDownloadsStatus,
    onFetch: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("github_downloads_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = "Downloads no GitHub Releases",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Downloads reais (GitHub Releases)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "scoobiii/EnergiaGW · tags latest e snapshots",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onFetch,
                    enabled = status !is GitHubDownloadsStatus.Loading,
                    modifier = Modifier.testTag("telemetry_fetch_downloads_btn")
                ) {
                    if (status is GitHubDownloadsStatus.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Atualizar", maxLines = 1, softWrap = false)
                    }
                }
            }

            when (status) {
                is GitHubDownloadsStatus.Idle -> Text(
                    text = "Toque em Atualizar para ler download_count real da API pública do GitHub (sem mock).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is GitHubDownloadsStatus.Loading -> Text(
                    text = "Consultando API pública do GitHub…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is GitHubDownloadsStatus.Error -> Text(
                    text = "Falha ao consultar GitHub: ${status.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusErrorRed
                )
                is GitHubDownloadsStatus.Loaded -> {
                    Text(
                        text = "Total: ${status.totalDownloadsAll} download(s) · ${status.latencyMs} ms · ${formatTimestampPtBr(status.fetchedAtMillis)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = StatusVerifiedGreen
                    )
                    status.releases.forEach { rel ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Release '${rel.tag}' · ${rel.totalDownloads} download(s)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                rel.assets.forEach { asset ->
                                    Text(
                                        text = "• ${asset.name}: ${asset.downloadCount}× (${formatSize(asset.sizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (!status.partialError.isNullOrBlank()) {
                        Text(
                            text = "Aviso parcial: ${status.partialError}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusWarningAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryKpi(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private fun formatActionLabel(key: String): String = when {
    key.startsWith("tab:") -> "Aba ${key.removePrefix("tab:")}"
    key.startsWith("map_mode:") -> "Modo ${key.removePrefix("map_mode:")}"
    key.startsWith("basemap:") -> "Base ${key.removePrefix("basemap:")}"
    key.startsWith("oim_layer:") -> "Web OIM · ${key.removePrefix("oim_layer:")}"
    key.startsWith("layer:") -> "Camada ${key.removePrefix("layer:")}"
    key.startsWith("hub:") -> "Polo ${key.removePrefix("hub:")}"
    key.startsWith("overpass:") -> "Overpass ${key.removePrefix("overpass:")}"
    key == "snapshot_manifest" -> "Manifesto snapshot"
    key == "energy_data_br_health" -> "API energy-data-br"
    key == "import_mex_geojson" -> "Importar GeoJSON"
    key == "github_downloads" -> "Downloads GitHub"
    else -> key
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
