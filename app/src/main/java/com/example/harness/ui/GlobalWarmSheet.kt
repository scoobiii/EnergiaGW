package com.example.harness.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.harness.data.GlobalWarmEngine
import com.example.harness.data.GlobalWarmInput
import com.example.harness.data.GlobalWarmSnapshot
import com.example.harness.data.HarnessKnowledgeBase
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningAmber
import java.util.Locale
import kotlin.math.abs

private val PtBrLocale: Locale = Locale.forLanguageTag("pt-BR")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalWarmSheet(
    auditCount: Int,
    ethanolStatusLabel: String,
    onDismiss: () -> Unit,
    onCopyReceipt: (GlobalWarmSnapshot) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = remember { GlobalWarmEngine.presets() }
    var input by remember { mutableStateOf(GlobalWarmInput()) }
    val snapshot = remember(input) { GlobalWarmEngine.evaluate(input) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusWarningAmber.copy(alpha = 0.14f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Thermostat,
                        contentDescription = null,
                        tint = StatusWarningAmber,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Simulador Global Warm 45 °C",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${HarnessKnowledgeBase.PAPER_CLASSIFICATION} · v${HarnessKnowledgeBase.PAPER_VERSION}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { (label, preset) ->
                    val selected = abs(input.tempC - preset.tempC) < 0.05 &&
                        abs(input.rhPct - preset.rhPct) < 0.05 &&
                        abs(input.altitudeM - preset.altitudeM) < 0.5
                    FilterChip(
                        selected = selected,
                        onClick = { input = preset },
                        label = { Text(label, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("gw_preset_${label.lowercase().replace(' ', '_')}")
                    )
                }
            }

            // Interactive sliders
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
                    ParamSlider(
                        label = "Temperatura bulbo seco",
                        valueText = "${fmt(input.tempC, 0)} °C",
                        value = input.tempC.toFloat(),
                        valueRange = 15f..50f,
                        onValueChange = { input = input.copy(tempC = it.toDouble()) }
                    )
                    ParamSlider(
                        label = "Umidade relativa (UR)",
                        valueText = "${fmt(input.rhPct, 0)}%",
                        value = input.rhPct.toFloat(),
                        valueRange = 20f..90f,
                        onValueChange = { input = input.copy(rhPct = it.toDouble()) }
                    )
                    ParamSlider(
                        label = "Altitude (ISA ${fmt(snapshot.pressureKpa, 1)} kPa)",
                        valueText = "${fmt(input.altitudeM, 0)} m",
                        value = input.altitudeM.toFloat(),
                        valueRange = 0f..1200f,
                        onValueChange = { input = input.copy(altitudeM = it.toDouble()) }
                    )
                    ParamSlider(
                        label = "Potência elétrica líquida",
                        valueText = "${fmt(input.netElectricalMw, 1)} MWe",
                        value = input.netElectricalMw.toFloat(),
                        valueRange = 0.5f..5.0f,
                        onValueChange = { input = input.copy(netElectricalMw = it.toDouble()) }
                    )
                    ParamSlider(
                        label = "Eficiência elétrica (η_el)",
                        valueText = "${fmt(input.etaElPct, 0)}%",
                        value = input.etaElPct.toFloat(),
                        valueRange = 25f..45f,
                        onValueChange = { input = input.copy(etaElPct = it.toDouble()) }
                    )
                }
            }

            // Conditional warnings
            if (snapshot.wetBulbWarning) {
                WarningBanner(
                    accent = StatusErrorRed,
                    title = "Bulbo úmido crítico (${fmt(snapshot.sitePoint.wetBulbStullC, 2)} °C)",
                    body = "Acima de 32 °C, torres abertas e condensação evaporativa perdem margem severa — avaliar rejeição a seco ou híbrida."
                )
            }
            if (snapshot.altitudeStullCaveat) {
                WarningBanner(
                    accent = StatusWarningAmber,
                    title = "Ressalva de altitude (${fmt(input.altitudeM, 0)} m · ${fmt(snapshot.pressureKpa, 2)} kPa)",
                    body = "A aproximação de Stull (2011) é calibrada ao nível do mar (101,325 kPa). Para projeto executivo, use psicrometria corrigida por pressão."
                )
            }

            // Psychrometrics vs ISO 3977-2
            SectionHeader("Psicrometria vs ISO 3977-2 (15 °C / 60% / 0 m)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Densidade ar úmido",
                    value = "${fmt(snapshot.sitePoint.moistAirDensityKgM3, 4)} kg/m³",
                    sub = "${signedFmt(snapshot.sitePoint.densityDropVsIsoPct, 2)}% vs ISO",
                    accent = if (snapshot.sitePoint.densityDropVsIsoPct < -5.0) StatusWarningAmber else StatusVerifiedGreen
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Sobredim. mínimo",
                    value = "${fmt(snapshot.sitePoint.minOversizeFactor, 4)}×",
                    sub = "1 / razão de densidade",
                    accent = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Umidade absoluta (w)",
                    value = "${fmt(snapshot.sitePoint.humidityRatioGKg, 2)} g/kg",
                    sub = "ISO: ${fmt(snapshot.isoReference.humidityRatioGKg, 2)} g/kg",
                    accent = MaterialTheme.colorScheme.secondary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "Orvalho / Bulbo úmido",
                    value = "${fmt(snapshot.sitePoint.dewPointC, 1)}° / ${fmt(snapshot.sitePoint.wetBulbStullC, 1)}°",
                    sub = "Magnus-Tetens / Stull",
                    accent = if (snapshot.wetBulbWarning) StatusErrorRed else MaterialTheme.colorScheme.primary
                )
            }

            // Thermotrigeneration
            SectionHeader("Termotrigeração & Rejeição de Calor")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KeyValueLine("Q_combustão", "${fmt(snapshot.qCombKw, 1)} kWth")
                    KeyValueLine("Q_exaustão (90% perdas)", "${fmt(snapshot.qExhaustKw, 1)} kWth")
                    KeyValueLine("Q_HRSG (70% recuperado)", "${fmt(snapshot.qHrsgKw, 1)} kWth")
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    KeyValueLine(
                        "Efeito simples (COP 0,70)",
                        "${fmt(snapshot.singleEffectColdKw, 1)} kWf · ${fmt(snapshot.singleEffectTr, 1)} TR"
                    )
                    KeyValueLine(
                        "Rejeição (COP 0,70)",
                        "${fmt(snapshot.singleEffectRejKw, 1)} kWth"
                    )
                    KeyValueLine(
                        "Efeito duplo (COP 1,20)",
                        "${fmt(snapshot.doubleEffectColdKw, 1)} kWf · ${fmt(snapshot.doubleEffectTr, 1)} TR"
                    )
                    KeyValueLine(
                        "Rejeição (COP 1,20)",
                        "${fmt(snapshot.doubleEffectRejKw, 1)} kWth"
                    )
                }
            }

            // 800 VDC bus + Fuel-Flex
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "800 VDC nominal",
                    value = "${fmt(snapshot.bus800VdcNominalA, 1)} A",
                    sub = "${fmt(input.netElectricalMw, 1)} MWe contínuos",
                    accent = MaterialTheme.colorScheme.primary
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    label = "800 VDC (125%)",
                    value = "${fmt(snapshot.bus800VdcDesign125A, 1)} A",
                    sub = "Dimensionamento proteção",
                    accent = StatusWarningAmber
                )
            }

            SectionHeader("Fluxos Fuel-Flex (${fmt(input.netElectricalMw, 1)} MWe · η=${fmt(input.etaElPct, 0)}%)")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    snapshot.fuelFlows.forEach { f ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalGasStation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${f.fuel} (PCI ${fmt(f.lhvMjKg, 1)} MJ/kg)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${fmt(f.kgPerHour, 1)} kg/h",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Receipt CTA + disclaimer
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Estudo conceitual não certificado (não é norma ISO publicada). O recibo inclui $auditCount auditoria(s) Overpass · Etanodutos: $ethanolStatusLabel · integridade SHA-256 local.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = { onCopyReceipt(snapshot) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gw_copy_receipt_btn")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Copiar Recibo JSON SHA-256")
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ParamSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun WarningBanner(accent: Color, title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun KeyValueLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun fmt(v: Double, decimals: Int): String = String.format(PtBrLocale, "%.${decimals}f", v)

private fun signedFmt(v: Double, decimals: Int): String {
    val prefix = if (v > 0.0) "+" else ""
    return "$prefix${fmt(v, decimals)}"
}
