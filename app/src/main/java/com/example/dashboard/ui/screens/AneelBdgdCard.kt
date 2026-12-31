package com.example.dashboard.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dataset
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dashboard.ui.components.formatTimestampPtBr
import com.example.energy_data_br.remote.AneelBdgdClient
import com.example.energy_data_br.remote.AneelBdgdStatus
import com.example.energy_data_br.remote.CkanPortalSource
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AneelBdgdCard(
    selectedQuery: String,
    status: AneelBdgdStatus,
    onSelectQuery: (String) -> Unit,
    onFetch: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedSource: CkanPortalSource = CkanPortalSource.ANEEL_BDGD,
    onSelectSource: (CkanPortalSource) -> Unit = {}
) {
    val context = LocalContext.current
    val presets = AneelBdgdClient.presetsFor(selectedSource)
    val dictionary = AneelBdgdClient.dictionaryFor(selectedSource)
    val accent = when (status) {
        is AneelBdgdStatus.Loaded -> StatusVerifiedGreen
        is AneelBdgdStatus.Error -> StatusErrorRed
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("aneel_bdgd_card"),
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
                    imageVector = Icons.Filled.Dataset,
                    contentDescription = "ANEEL e ONS CKAN",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ANEEL & ONS · API CKAN ao vivo",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = selectedSource.subtitlePt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Source switcher: BDGD / SIGA / SIGET / ONS
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CkanPortalSource.entries.forEach { src ->
                    FilterChip(
                        selected = selectedSource == src,
                        onClick = { onSelectSource(src) },
                        label = { Text(src.label, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("ckan_source_${src.name.lowercase()}")
                    )
                }
            }

            Text(
                text = selectedSource.titlePt,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )

            // Concessionária / ativo presets
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                presets.forEach { (label, query) ->
                    FilterChip(
                        selected = selectedQuery == query,
                        onClick = { onSelectQuery(query) },
                        label = { Text(label, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("bdgd_preset_${label.lowercase().replace(" ", "_").replace("/", "_")}")
                    )
                }
            }

            // Free-text query for any concessionária, substation or line
            OutlinedTextField(
                value = selectedQuery,
                onValueChange = onSelectQuery,
                label = { Text("Filtro livre (ex.: Enel, ISA CTEEP, Copel, Anhanguera)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ckan_query_input")
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = { onFetch(selectedQuery) },
                    enabled = status !is AneelBdgdStatus.Loading,
                    modifier = Modifier.testTag("bdgd_fetch_btn")
                ) {
                    if (status is AneelBdgdStatus.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Consultar ${selectedSource.label}", maxLines = 1, softWrap = false)
                    }
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(selectedSource.portalUrl))
                            )
                        }
                    },
                    modifier = Modifier.testTag("bdgd_open_portal_btn")
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (selectedSource == CkanPortalSource.ONS_REDE) "Portal ONS" else "Portal ANEEL",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            when (status) {
                is AneelBdgdStatus.Idle -> Text(
                    text = "Consulta ao vivo em ${if (selectedSource == CkanPortalSource.ONS_REDE) "dados.ons.org.br" else "dadosabertos.aneel.gov.br"} (CKAN público). Sem dados simulados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is AneelBdgdStatus.Loading -> Text(
                    text = "Consultando pacotes ${selectedSource.label} via API CKAN…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is AneelBdgdStatus.Error -> Text(
                    text = "Falha ao consultar ${selectedSource.label}: ${status.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusErrorRed
                )
                is AneelBdgdStatus.Loaded -> {
                    Text(
                        text = "${status.totalMatched} pacote(s) (${status.source.label}) para '${status.query}' · ${status.latencyMs} ms · ${formatTimestampPtBr(status.fetchedAtMillis)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = StatusVerifiedGreen
                    )
                    Text(
                        text = "SHA-256 local do retorno: ${status.payloadSha256.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (status.packages.isEmpty()) {
                        Text(
                            text = "Nenhum pacote retornado para este filtro. Tente '${presets.first().first}' ou abra o portal oficial.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        status.packages.take(6).forEach { pkg ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = pkg.title,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (pkg.metadataModified.isNotBlank()) {
                                        Text(
                                            text = "Atualizado: ${pkg.metadataModified.take(10)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    pkg.resources.take(4).forEach { res ->
                                        val sizeLabel = AneelBdgdClient.formatBytes(res.sizeBytes)
                                        val metaSuffix = if (sizeLabel != null) "(${res.format} · $sizeLabel)" else "(${res.format})"
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "• ${res.name} $metaSuffix",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.url)))
                                                    }
                                                }
                                            ) {
                                                Text("Abrir", maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic official layer/field dictionary for active source
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = selectedSource.dictionaryTitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    dictionary.forEach { layer ->
                        Text(
                            text = "${layer.code}: ${layer.title} — ${layer.voltageRole}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
