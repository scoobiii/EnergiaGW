package com.example.dashboard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dashboard.DashboardUiState
import com.example.dashboard.ui.components.HashBadge
import com.example.dashboard.ui.components.RepoTagChip
import com.example.dashboard.ui.components.StatusPill
import com.example.dashboard.ui.components.formatTimestampPtBr
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.graph.GridTopologyAnalyzer
import com.example.energy_data_br.model.OverpassCheckSpec
import com.example.energy_data_br.model.PipelineSegment
import com.example.energy_data_br.model.VerificationSnapshot
import com.example.energy_data_br.model.VerificationStatus
import com.example.energy_data_br.remote.CkanPortalSource

@Composable
fun PipelinesDataScreen(
    state: DashboardUiState,
    onRunCheck: (OverpassCheckSpec) -> Unit,
    onRunAll: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckSnapshot: () -> Unit = {},
    onSelectBdgdQuery: (String) -> Unit = {},
    onFetchBdgd: (String) -> Unit = {},
    onSelectBdgdSource: (CkanPortalSource) -> Unit = {}
) {
    val topologyReport = remember(state.importedMexLayer, state.hubs, state.segments) {
        val mex = state.importedMexLayer
        if (mex != null) {
            GridTopologyAnalyzer.analyzeGeoJson(mex.rawGeoJson, "GeoJSON MEx: ${mex.fileName}")
                .getOrElse { GridTopologyAnalyzer.analyzePipelineCatalog(state.hubs, state.segments) }
        } else {
            GridTopologyAnalyzer.analyzePipelineCatalog(state.hubs, state.segments)
        }
    }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RepoTagChip(
                            label = stringResource(R.string.data_repo_tag),
                            containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = stringResource(R.string.data_header_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.data_header_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = onRunAll,
                            enabled = !state.isRunningAuditAll,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_full_osm_audit_btn")
                        ) {
                            if (state.isRunningAuditAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.data_btn_checking))
                            } else {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.data_btn_run_all))
                            }
                        }
                    }
                }
            }

            // Measured empirical snapshot from ~/energy-data-br infra.buscar("duto")
            item {
                MeasuredDutoAuditCard()
            }

            // Off-phone scheduled snapshot manifest (SHA-256)
            item {
                SnapshotManifestCard(
                    status = state.snapshotManifestStatus,
                    onCheckSnapshot = onCheckSnapshot
                )
            }

            // Deterministic topology stress test (Tarjan + N-1) + BDGD/pandapower readiness
            item {
                GridStressAuditCard(report = topologyReport)
            }

            // Live ANEEL (BDGD/SIGA/SIGET) + ONS Open Data CKAN lookup
            item {
                AneelBdgdCard(
                    selectedQuery = state.aneelBdgdQuery,
                    status = state.aneelBdgdStatus,
                    onSelectQuery = onSelectBdgdQuery,
                    onFetch = onFetchBdgd,
                    selectedSource = state.aneelCkanSource,
                    onSelectSource = onSelectBdgdSource
                )
            }

            // Overpass query specs
            items(state.overpassSpecs, key = { it.id }) { spec ->
                val isRunning = state.runningCheckIds.contains(spec.id)
                val latest = state.latestBySpec[spec.id]
                OverpassCheckCard(
                    spec = spec,
                    latest = latest,
                    isRunning = isRunning,
                    onRun = { onRunCheck(spec) }
                )
            }

            // Pipeline reference segments
            item {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.data_segments_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.data_segments_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(state.segments, key = { it.id }) { segment ->
                val statusOverride = when (state.overallEthanolStatus) {
                    VerificationStatus.VERIFIED_OSM -> VerificationStatus.VERIFIED_OSM
                    else -> segment.status
                }
                PipelineSegmentCard(
                    segment = segment,
                    displayStatus = statusOverride
                )
            }

            // Cached history header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.data_history_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.verificationHistory.isNotEmpty()) {
                        TextButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_history_btn")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Limpar",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (state.verificationHistory.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = stringResource(R.string.data_history_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.data_history_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.verificationHistory.take(10), key = { it.id }) { snapshot ->
                    HistorySnapshotCard(snapshot = snapshot)
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun OverpassCheckCard(
    spec: OverpassCheckSpec,
    latest: VerificationSnapshot?,
    isRunning: Boolean,
    onRun: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = spec.osmTagHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(status = latest?.status ?: VerificationStatus.TO_CONFIRM)
                }
            }

            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (latest != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val summary = if (latest.errorMessage != null) {
                            "Erro: ${latest.errorMessage}"
                        } else {
                            "HTTP ${latest.httpCode} · ${latest.elementCount} elem. · ${latest.payloadBytes} B · ${formatTimestampPtBr(latest.checkedAtMillis)}"
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${latest.sourceClass} · ${latest.licenseAttribution}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (latest.sampleNames.isNotBlank()) {
                            Text(
                                text = "Amostras: ${latest.sampleNames}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (latest.rawSnippet.isNotBlank()) {
                            Text(
                                text = "Payload bruto (trecho): ${latest.rawSnippet}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HashBadge(sha256 = latest.payloadSha256)
                    }
                }
            }

            OutlinedButton(
                onClick = onRun,
                enabled = !isRunning,
                modifier = Modifier.testTag("run_check_${spec.id}")
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.data_btn_checking))
                } else {
                    Text("Consultar Overpass")
                }
            }
        }
    }
}

@Composable
private fun PipelineSegmentCard(
    segment: PipelineSegment,
    displayStatus: VerificationStatus
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Route,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = segment.code,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                StatusPill(status = displayStatus)
            }
            Text(
                text = segment.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${segment.lengthLabel} · ${segment.diameterNote} · ${segment.operatorName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Fonte: ${segment.sourceCitation}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = segment.osmCheckNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun HistorySnapshotCard(snapshot: VerificationSnapshot) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = snapshot.osmTagHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusPill(status = snapshot.status)
            }
            Text(
                text = "${snapshot.elementCount} elem. · ${snapshot.payloadBytes} B · HTTP ${snapshot.httpCode} · ${formatTimestampPtBr(snapshot.checkedAtMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${snapshot.sourceClass} · ${snapshot.licenseAttribution}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
            HashBadge(sha256 = snapshot.payloadSha256)
        }
    }
}

@Composable
private fun MeasuredDutoAuditCard() {
    val maxCount = EnergyCatalog.measuredSubstanceTop.maxOfOrNull { it.count }?.toFloat()?.coerceAtLeast(1f) ?: 1f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("measured_duto_audit_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RepoTagChip(
                    label = "Medição real · infra.buscar(\"duto\")",
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    contentColor = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "10 matches regex",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Text(
                text = "Cobertura OSM insuficiente para etanodutos",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = "Nem substance=ethanol nem operator=Logum apareceram no top do snapshot medido (2.105 dutos sem operador; 1.314 sem substance). Apenas 10 tags casaram logum|etanol|ethanol|alco+l:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Breakdown of the 10 regex matches
            EnergyCatalog.measuredEthanolMatches.forEach { finding ->
                val accent = if (finding.isFalsePositive) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.secondary
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${finding.count}x",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = finding.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = finding.tagsSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Substance top bars
            Text(
                text = "Top tags substance no snapshot",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EnergyCatalog.measuredSubstanceTop.take(6).forEach { row ->
                    val fraction = (row.count / maxCount).coerceIn(0.02f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${row.count}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(6.dp),
                                    shape = RoundedCornerShape(3.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {}
                            }
                        }
                    }
                }
            }

            Text(
                text = "Decisão: usar filtro composto (description~alco+l sem Alcoolvale) apenas como descoberta — e cruzar ANP/EPE/Logum como fonte oficial.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

