package com.example.dashboard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.energy_data_br.graph.TopologyStressReport
import com.example.energy_data_br.remote.SnapshotManifestStatus
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusWarningAmber
import com.example.ui.theme.StatusVerifiedGreen

@Composable
fun SnapshotManifestCard(
    status: SnapshotManifestStatus,
    onCheckSnapshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (status) {
        is SnapshotManifestStatus.Loaded -> if (status.manifest.errorCount == 0) StatusVerifiedGreen else StatusWarningAmber
        is SnapshotManifestStatus.Offline -> StatusErrorRed
        else -> MaterialTheme.colorScheme.secondary
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = "Snapshot agendado fora do celular",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Snapshot Agendado (SHA-256)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ETL diário fora do celular · release tag 'snapshots'",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onCheckSnapshot,
                    enabled = status !is SnapshotManifestStatus.Checking,
                    modifier = Modifier.testTag("check_snapshot_manifest_btn")
                ) {
                    if (status is SnapshotManifestStatus.Checking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Verificar", maxLines = 1, softWrap = false)
                    }
                }
            }

            when (status) {
                is SnapshotManifestStatus.Unknown -> Text(
                    text = "Toque em Verificar para consultar manifest.json publicado pelo workflow sync-snapshots.yml.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is SnapshotManifestStatus.Checking -> Text(
                    text = "Consultando manifest.json remoto…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is SnapshotManifestStatus.Offline -> Text(
                    text = "Indisponível: ${status.reason} (execute o workflow Sync Energy Snapshots no GitHub Actions).",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusErrorRed
                )
                is SnapshotManifestStatus.Loaded -> {
                    val m = status.manifest
                    Text(
                        text = "Gerado em ${m.generatedAtUtc} · ${m.okCount} ok / ${m.errorCount} erro(s) · ${status.latencyMs} ms",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "SHA-256 do manifesto: ${m.manifestSha256.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    m.artifacts.forEach { art ->
                        val rowColor = if (art.status == "ok") StatusVerifiedGreen else StatusErrorRed
                        val detail = if (art.status == "ok") {
                            "${art.recordCount ?: 0} reg. · ${art.verificationStatus} · ${art.sha256?.take(10).orEmpty()}…"
                        } else {
                            art.errorMessage ?: "Erro desconhecido"
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = rowColor.copy(alpha = 0.08f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(
                                    text = "${art.name} (${art.license.ifBlank { "n/d" }})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = rowColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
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
    }
}

@Composable
fun GridStressAuditCard(
    report: TopologyStressReport,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("grid_stress_audit_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountTree,
                    contentDescription = "Teste de estresse topológico",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Teste de Estresse · Grafo (N-1)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = report.sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = StatusWarningAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = StatusWarningAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Topologia apenas · sem fluxo de potência, sobrecarga MVA ou SCADA",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox("Nós", report.nodeCount.toString(), Modifier.weight(1f))
                MetricBox("Arestas", report.edgeCount.toString(), Modifier.weight(1f))
                MetricBox("Ilhas", report.connectedComponents.toString(), Modifier.weight(1f))
                MetricBox("Pontes", report.bridges.size.toString(), Modifier.weight(1f))
            }

            val worst = report.worstEdgeContingency
            Text(
                text = "Nós críticos (articulação): ${report.articulationPoints.size}" +
                    if (report.articulationPoints.isNotEmpty()) " (${report.articulationPoints.joinToString(", ")})" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (worst != null) {
                Text(
                    text = "Pior contingência N-1: '${worst.label}' → ${worst.componentsAfter} componente(s), ${worst.isolatedNodesFromMain} nó(s) fora do eixo principal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(1.dp))
            Text(
                text = "Pendente para sobrecarga real / quedas (ex.: Enel):",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            report.electricalReadinessMissing.forEach { req ->
                Text(
                    text = "• $req",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
