package com.example.harness.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dashboard.ui.components.formatTimestampPtBr
import com.example.energy_data_br.remote.EnergyDataBrClient
import com.example.energy_data_br.remote.EnergyDataBrServerStatus
import com.example.harness.model.HarnessMessage
import com.example.harness.model.QwenServerStatus
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HarnessAssistantSheet(
    endpoint: String,
    serverStatus: QwenServerStatus,
    isQuerying: Boolean,
    messages: List<HarnessMessage>,
    onDismiss: () -> Unit,
    onEndpointChange: (String) -> Unit,
    onCheckConnection: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onOpenGlobalWarm: () -> Unit = {},
    onCopyReceipt: () -> Unit = {},
    energyDataEndpoint: String = EnergyDataBrClient.DEFAULT_BASE_URL,
    energyDataStatus: EnergyDataBrServerStatus = EnergyDataBrServerStatus.Unknown,
    onCheckEnergyData: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var promptText by remember { mutableStateOf("") }
    var editingEndpoint by remember(endpoint) { mutableStateOf(endpoint) }

    val quickPrompts = remember {
        listOf(
            "Stats :8080",
            "SIGA :8080",
            "Etanolduto :8080",
            "Subestação :8080",
            "ISO Global Warm 45 °C",
            "Cidade com 4 dutos?",
            "Repos integrados",
            "Ativar satélite",
            "Focar Ribeirão Preto",
            "Status etanodutos",
            "Abrir auditoria OSM"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Harness · Qwen Local",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Apenas ações JSON validadas · sem shell ou SQL livre",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Server status card
            val statusColor = when (serverStatus) {
                is QwenServerStatus.Online -> StatusVerifiedGreen
                is QwenServerStatus.Offline -> StatusErrorRed
                else -> MaterialTheme.colorScheme.secondary
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = statusColor.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (serverStatus) {
                        is QwenServerStatus.Checking -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        is QwenServerStatus.Online -> Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Online",
                            tint = StatusVerifiedGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        is QwenServerStatus.Offline -> Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = "Offline",
                            tint = StatusErrorRed,
                            modifier = Modifier.size(18.dp)
                        )
                        is QwenServerStatus.Unknown -> Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        when (serverStatus) {
                            is QwenServerStatus.Online -> {
                                Text(
                                    text = "Online · ctx ${serverStatus.nCtx ?: "n/d"} · ${serverStatus.latencyMs} ms",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = StatusVerifiedGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = serverStatus.modelId.substringAfterLast('/'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            is QwenServerStatus.Offline -> Text(
                                text = serverStatus.reason,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            is QwenServerStatus.Checking -> Text(
                                text = "Consultando $endpoint/models…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            is QwenServerStatus.Unknown -> Text(
                                text = "Clique em Testar para checar o llama-server local.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Endpoint config row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = editingEndpoint,
                    onValueChange = {
                        editingEndpoint = it
                        onEndpointChange(it)
                    },
                    label = { Text("Endpoint OpenAI-compat.") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("harness_endpoint_input")
                )
                OutlinedButton(
                    onClick = onCheckConnection,
                    enabled = serverStatus !is QwenServerStatus.Checking,
                    modifier = Modifier.testTag("harness_test_btn")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Testar", maxLines = 1, softWrap = false)
                }
            }

            // Compact energy-data-br (:8080) loopback status row
            val apiColor = when (energyDataStatus) {
                is EnergyDataBrServerStatus.Online -> StatusVerifiedGreen
                is EnergyDataBrServerStatus.Offline -> StatusErrorRed
                else -> MaterialTheme.colorScheme.secondary
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = apiColor.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, apiColor.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (energyDataStatus) {
                                is EnergyDataBrServerStatus.Online ->
                                    "energy-data-br Online · ${energyDataStatus.latencyMs} ms"
                                is EnergyDataBrServerStatus.Offline ->
                                    "energy-data-br Offline"
                                is EnergyDataBrServerStatus.Checking ->
                                    "Consultando $energyDataEndpoint/stats…"
                                is EnergyDataBrServerStatus.Unknown ->
                                    "energy-data-br · $energyDataEndpoint"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = apiColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val detail = when (energyDataStatus) {
                            is EnergyDataBrServerStatus.Online ->
                                "SHA-256 ${energyDataStatus.sha256.take(12)}… · /stats · /siga · /infra/geojson"
                            is EnergyDataBrServerStatus.Offline -> energyDataStatus.reason
                            else -> "Loopback HTTP local (/stats · /siga · /infra/geojson)"
                        }
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckEnergyData,
                        enabled = energyDataStatus !is EnergyDataBrServerStatus.Checking,
                        modifier = Modifier.testTag("energy_api_test_btn")
                    ) {
                        Text("Testar", maxLines = 1, softWrap = false)
                    }
                }
            }

            // Quick utility actions (no FAB clutter)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenGlobalWarm,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("harness_open_global_warm_btn")
                ) {
                    Icon(Icons.Filled.Thermostat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Simulador 45 °C", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onCopyReceipt,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("harness_copy_receipt_btn")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Recibo SHA-256", maxLines = 1, softWrap = false)
                }
            }

            // Quick prompt chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickPrompts.forEach { sample ->
                    AssistChip(
                        onClick = { if (!isQuerying) onSubmitPrompt(sample) },
                        label = { Text(sample, maxLines = 1, softWrap = false) }
                    )
                }
            }

            // Message / Evidence history
            if (messages.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        HarnessMessageCard(msg = msg)
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        text = "Peça uma ação de mapa ou consulta de evidências. O Qwen retorna apenas JSON; o Harness valida antes de executar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Prompt input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    placeholder = { Text("Ex.: ativar satélite e focar Paulínia") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("harness_prompt_input")
                )
                FilledIconButton(
                    onClick = {
                        val trimmed = promptText.trim()
                        if (trimmed.isNotEmpty() && !isQuerying) {
                            promptText = ""
                            onSubmitPrompt(trimmed)
                        }
                    },
                    enabled = !isQuerying && promptText.isNotBlank(),
                    modifier = Modifier.testTag("harness_send_btn")
                ) {
                    if (isQuerying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Enviar comando ao Harness"
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun HarnessMessageCard(msg: HarnessMessage) {
    val accent = if (msg.executed) StatusVerifiedGreen else StatusErrorRed
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (msg.executed) Icons.Filled.CheckCircle else Icons.Filled.Block,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = msg.userPrompt,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${msg.latencyMs} ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = msg.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (msg.intent != null) {
                Text(
                    text = "Ação validada: ${msg.intent.action.wireName} → ${msg.intent.target}" +
                        (msg.intent.enabled?.let { " (enabled=$it)" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            if (!msg.rejectedReason.isNullOrBlank()) {
                Text(
                    text = "Bloqueio: ${msg.rejectedReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusErrorRed
                )
            }
            msg.evidences.forEach { ev ->
                val hashText = ev.sha256?.take(12)?.let { " · SHA-256 $it…" }.orEmpty()
                val dateText = ev.timestampMillis?.let { " · ${formatTimestampPtBr(it)}" }.orEmpty()
                Text(
                    text = "Evidência: ${ev.source} · ${ev.confirmationLevel}$dateText$hashText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (msg.rawModelOutput.isNotBlank()) {
                Text(
                    text = "JSON bruto (${msg.modelId.substringAfterLast('/')}): ${msg.rawModelOutput.take(220)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
