package com.example.dashboard.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.dashboard.DashboardUiState
import com.example.dashboard.MapBasemap
import com.example.dashboard.MapMode
import com.example.dashboard.ui.components.StatusPill
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.model.GeoPoint
import com.example.energy_data_br.model.OimLayer
import com.example.energy_data_br.model.VerificationStatus
import com.example.energy_data_br.remote.AneelBdgdClient
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import com.example.ui.theme.EthanolAmber600
import com.example.ui.theme.GridBlue500
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningAmber
import kotlin.math.hypot

@Composable
fun InfraMapScreen(
    state: DashboardUiState,
    onMapModeChange: (MapMode) -> Unit,
    onMapBasemapChange: (MapBasemap) -> Unit,
    onToggleEthanol: () -> Unit,
    onTogglePower: () -> Unit,
    onToggleHubs: () -> Unit,
    onToggleMlOpenInfraMap: () -> Unit,
    onToggleMlEnergyDataBr: () -> Unit,
    onToggleMlMexPlanning: () -> Unit,
    onImportMexGeoJson: (String, ByteArray) -> Unit,
    onClearMexLayer: () -> Unit,
    onBuildExportGeoJson: () -> String,
    onNotify: (String) -> Unit,
    onSelectHub: (String) -> Unit,
    onSelectOimLayer: (OimLayer) -> Unit,
    onOpenDataAudit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 4-mode switcher: MapLibre nativo, Esquemático offline, Web OIM, SIN ONS
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("map_mode_switcher")
        ) {
            SegmentedButton(
                selected = state.mapMode == MapMode.MAPLIBRE_3_LAYERS,
                onClick = { onMapModeChange(MapMode.MAPLIBRE_3_LAYERS) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 4),
                modifier = Modifier.testTag("map_mode_maplibre_btn")
            ) {
                Text(
                    text = "MapLibre",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }
            SegmentedButton(
                selected = state.mapMode == MapMode.SCHEMATIC,
                onClick = { onMapModeChange(MapMode.SCHEMATIC) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 4),
                modifier = Modifier.testTag("map_mode_schematic_btn")
            ) {
                Text(
                    text = "Esquem.",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }
            SegmentedButton(
                selected = state.mapMode == MapMode.OPEN_INFRA_MAP,
                onClick = { onMapModeChange(MapMode.OPEN_INFRA_MAP) },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 4),
                modifier = Modifier.testTag("map_mode_oim_btn")
            ) {
                Text(
                    text = "Web OIM",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }
            SegmentedButton(
                selected = state.mapMode == MapMode.SIN_ONS,
                onClick = { onMapModeChange(MapMode.SIN_ONS) },
                shape = SegmentedButtonDefaults.itemShape(index = 3, count = 4),
                modifier = Modifier.testTag("map_mode_sin_ons_btn")
            ) {
                Text(
                    text = "SIN ONS",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        when (state.mapMode) {
            MapMode.MAPLIBRE_3_LAYERS -> MapLibreThreeLayerView(
                state = state,
                onMapBasemapChange = onMapBasemapChange,
                onToggleOpenInfraMap = onToggleMlOpenInfraMap,
                onToggleEnergyDataBr = onToggleMlEnergyDataBr,
                onToggleMexPlanning = onToggleMlMexPlanning,
                onImportMexGeoJson = onImportMexGeoJson,
                onClearMexLayer = onClearMexLayer,
                onBuildExportGeoJson = onBuildExportGeoJson,
                onNotify = onNotify,
                modifier = Modifier.weight(1f)
            )
            MapMode.SCHEMATIC -> SchematicBrazilMapView(
                state = state,
                onToggleEthanol = onToggleEthanol,
                onTogglePower = onTogglePower,
                onToggleHubs = onToggleHubs,
                onSelectHub = onSelectHub,
                modifier = Modifier.weight(1f)
            )
            MapMode.OPEN_INFRA_MAP -> OpenInfraMapWebView(
                selectedLayer = state.selectedOimLayer,
                onSelectOimLayer = onSelectOimLayer,
                onSwitchToMapLibre = { onMapModeChange(MapMode.MAPLIBRE_3_LAYERS) },
                onSwitchToSinOns = { onMapModeChange(MapMode.SIN_ONS) },
                onOpenDataAudit = onOpenDataAudit,
                modifier = Modifier.weight(1f)
            )
            MapMode.SIN_ONS -> SinOnsWebView(
                onOpenDataAudit = onOpenDataAudit,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchematicBrazilMapView(
    state: DashboardUiState,
    onToggleEthanol: () -> Unit,
    onTogglePower: () -> Unit,
    onToggleHubs: () -> Unit,
    onSelectHub: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val mapDesc = stringResource(R.string.cd_brazil_map)
    val landColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val borderColor = MaterialTheme.colorScheme.outline
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val ethanolLineColor = if (state.overallEthanolStatus == VerificationStatus.VERIFIED_OSM) {
        StatusVerifiedGreen
    } else {
        EthanolAmber600
    }
    val expansionColor = StatusErrorRed
    val powerColor = GridBlue500
    val selectedAccent = MaterialTheme.colorScheme.primary
    val hubFill = MaterialTheme.colorScheme.surface

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Layer toggle row — wrapped so every layer chip stays visible
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = state.showEthanolLayer,
                onClick = onToggleEthanol,
                label = { Text(stringResource(R.string.map_layer_ethanol)) },
                leadingIcon = {
                    Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("layer_ethanol_chip")
            )
            FilterChip(
                selected = state.showPowerLayer,
                onClick = onTogglePower,
                label = { Text(stringResource(R.string.map_layer_power)) },
                leadingIcon = {
                    Icon(Icons.Filled.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("layer_power_chip")
            )
            FilterChip(
                selected = state.showHubsLayer,
                onClick = onToggleHubs,
                label = { Text(stringResource(R.string.map_layer_hubs)) },
                leadingIcon = {
                    Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("layer_hubs_chip")
            )
        }

        // Interactive Canvas
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val hubs = state.hubs
                val minLat = -34.5
                val maxLat = 6.0
                val minLon = -75.0
                val maxLon = -33.5

                fun project(pt: GeoPoint, w: Float, h: Float): Offset {
                    val pad = 28f
                    val drawW = (w - pad * 2f).coerceAtLeast(1f)
                    val drawH = (h - pad * 2f).coerceAtLeast(1f)
                    val lonSpan = (maxLon - minLon).toFloat()
                    val latSpan = (maxLat - minLat).toFloat()
                    val fitScale = minOf(drawW / lonSpan, drawH / latSpan)
                    val offsetX = (w - lonSpan * fitScale) / 2f
                    val offsetY = (h - latSpan * fitScale) / 2f
                    val baseX = offsetX + ((pt.lon - minLon).toFloat() * fitScale)
                    val baseY = offsetY + ((maxLat - pt.lat).toFloat() * fitScale)
                    val cx = w / 2f
                    val cy = h / 2f
                    return Offset(
                        x = cx + (baseX - cx) * scale + panOffset.x,
                        y = cy + (baseY - cy) * scale + panOffset.y
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = mapDesc }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5.5f)
                                scale = newScale
                                panOffset += pan
                            }
                        }
                        .pointerInput(hubs, state.showHubsLayer) {
                            detectTapGestures { tap ->
                                if (!state.showHubsLayer) return@detectTapGestures
                                val nearest = hubs.minByOrNull { hub ->
                                    val p = project(hub.coordinate, size.width.toFloat(), size.height.toFloat())
                                    hypot(tap.x - p.x, tap.y - p.y)
                                }
                                if (nearest != null) {
                                    val p = project(nearest.coordinate, size.width.toFloat(), size.height.toFloat())
                                    if (hypot(tap.x - p.x, tap.y - p.y) <= 68f) {
                                        onSelectHub(nearest.id)
                                    }
                                }
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    // Cartographic graticule lines
                    for (lat in -30..5 step 10) {
                        val a = project(GeoPoint(lat.toDouble(), minLon), w, h)
                        val b = project(GeoPoint(lat.toDouble(), maxLon), w, h)
                        drawLine(color = gridColor, start = a, end = b, strokeWidth = 1f)
                    }
                    for (lon in -70..-35 step 10) {
                        val a = project(GeoPoint(maxLat, lon.toDouble()), w, h)
                        val b = project(GeoPoint(minLat, lon.toDouble()), w, h)
                        drawLine(color = gridColor, start = a, end = b, strokeWidth = 1f)
                    }

                    // Brazil simplified outline polygon
                    val path = Path()
                    EnergyCatalog.brazilOutline.forEachIndexed { idx, pt ->
                        val p = project(pt, w, h)
                        if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    path.close()
                    drawPath(path = path, color = landColor)
                    drawPath(
                        path = path,
                        color = borderColor,
                        style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round)
                    )

                    // Schematic SIN power corridors
                    if (state.showPowerLayer) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                        EnergyCatalog.schematicPowerLinks.forEach { (start, end) ->
                            drawLine(
                                color = powerColor.copy(alpha = 0.7f),
                                start = project(start, w, h),
                                end = project(end, w, h),
                                strokeWidth = 2.2.dp.toPx(),
                                pathEffect = dash,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // Logum ethanol reference corridors (solid) vs planned expansion (dashed)
                    if (state.showEthanolLayer) {
                        val expansionDash = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
                        state.segments.forEach { seg ->
                            val oHub = hubs.find { it.id == seg.originHubId }
                            val dHub = hubs.find { it.id == seg.destinationHubId }
                            if (oHub != null && dHub != null) {
                                drawLine(
                                    color = if (seg.isExpansion) expansionColor else ethanolLineColor,
                                    start = project(oHub.coordinate, w, h),
                                    end = project(dHub.coordinate, w, h),
                                    strokeWidth = 3.5.dp.toPx(),
                                    pathEffect = if (seg.isExpansion) expansionDash else null,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    // Hub markers
                    if (state.showHubsLayer) {
                        hubs.forEach { hub ->
                            val p = project(hub.coordinate, w, h)
                            val isSelected = hub.id == state.selectedHubId
                            val strokeColor = when {
                                isSelected -> selectedAccent
                                hub.isExpansion -> expansionColor
                                else -> ethanolLineColor
                            }
                            if (isSelected) {
                                drawCircle(
                                    color = selectedAccent.copy(alpha = 0.25f),
                                    radius = 15.dp.toPx(),
                                    center = p
                                )
                            }
                            drawCircle(
                                color = hubFill,
                                radius = if (isSelected) 7.5.dp.toPx() else 5.5.dp.toPx(),
                                center = p
                            )
                            drawCircle(
                                color = strokeColor,
                                radius = if (isSelected) 7.5.dp.toPx() else 5.5.dp.toPx(),
                                center = p,
                                style = Stroke(
                                    width = 2.5.dp.toPx(),
                                    pathEffect = if (hub.isExpansion && !isSelected) {
                                        PathEffect.dashPathEffect(floatArrayOf(7f, 5f))
                                    } else {
                                        null
                                    }
                                )
                            )
                        }
                    }
                }

                // Top-right status + zoom controls
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(50)
                    ) {
                        StatusPill(status = state.overallEthanolStatus)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        IconButton(
                            onClick = {
                                scale = 1f
                                panOffset = Offset.Zero
                            },
                            modifier = Modifier.testTag("map_reset_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MyLocation,
                                contentDescription = stringResource(R.string.map_reset_view),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Top-left legend pill
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LegendRow(color = ethanolLineColor, label = "Alcooldutos (ref. Logum)")
                        LegendRow(color = expansionColor, label = "Expansão Mauá (tracejado)", dashed = true)
                        LegendRow(color = powerColor, label = "Corredores SIN (esquem.)", dashed = true)
                    }
                }

                // Bottom focus tips (southeast & RMSP/Vale zoom)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                scale = 3.2f
                                panOffset = Offset(-180f, -150f)
                            },
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Focar MG–SP–RJ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                scale = 5.5f
                                panOffset = Offset(-360f, -295f)
                            },
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "RMSP / Vale",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Selected Hub detail strip
        state.selectedHub?.let { hub ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${hub.name} (${hub.state})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = hub.hubType.labelPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = hub.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Coords mun. aprox.: %.3f, %.3f · %s".format(
                            hub.coordinate.lat,
                            hub.coordinate.lon,
                            stringResource(R.string.map_legend_note)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, dashed: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(modifier = Modifier.width(6.dp).height(3.dp).background(color, RoundedCornerShape(2.dp)))
                Box(modifier = Modifier.width(6.dp).height(3.dp).background(color, RoundedCornerShape(2.dp)))
            }
        } else {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(3.dp)
                    .background(color, RoundedCornerShape(2.dp))
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OpenInfraMapWebView(
    selectedLayer: OimLayer,
    onSelectOimLayer: (OimLayer) -> Unit,
    onSwitchToMapLibre: () -> Unit,
    onSwitchToSinOns: () -> Unit,
    onOpenDataAudit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var focusHash by remember { mutableStateOf(EnergyCatalog.OPENINFRAMAP_BRAZIL_HASH) }

    val targetUrl = remember(focusHash) {
        "${EnergyCatalog.OPENINFRAMAP_BASE_URL}/$focusHash"
    }
    val focusPresets = remember {
        listOf(
            "Brasil" to EnergyCatalog.OPENINFRAMAP_BRAZIL_HASH,
            "Eixo MG–SP–RJ" to "#7/-22.20/-46.20",
            "RMSP / ABC / SJC" to "#9/-23.48/-46.38",
            "SE Anhanguera / 88 kV" to EnergyCatalog.OPENINFRAMAP_ANHANGUERA_HASH,
            "Paulínia / REPLAN" to "#11/-22.73/-47.15"
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Explicit layer chips including Alcooldutos (honest non-native indicator)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OimLayer.entries.forEach { layer ->
                FilterChip(
                    selected = selectedLayer == layer,
                    onClick = { onSelectOimLayer(layer) },
                    label = { Text(layer.labelPt, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("oim_layer_${layer.hashSuffix}_chip")
                )
            }
        }

        if (!selectedLayer.isNativeOim) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = StatusWarningAmber.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = StatusWarningAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "O OpenInfraMap web não possui camada nativa separada de Alcooldutos (o OSM agrupa etanol em dutos genéricos/petróleo).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSwitchToMapLibre,
                            modifier = Modifier.testTag("oim_ethanol_open_maplibre_btn")
                        ) {
                            Text("Ver no MapLibre", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onOpenDataAudit,
                            modifier = Modifier.testTag("oim_ethanol_open_data_btn")
                        ) {
                            Text("Auditar em Dados", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Dica: no menu de camadas do OpenInfraMap abaixo, ative \"${selectedLayer.labelPt}\".",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (selectedLayer == OimLayer.POWER || focusHash == EnergyCatalog.OPENINFRAMAP_ANHANGUERA_HASH) {
            VoltageHierarchyCard(
                onOpenBdgd = onOpenDataAudit,
                onOpenSinOns = onSwitchToSinOns
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            focusPresets.forEach { (label, hash) ->
                FilterChip(
                    selected = focusHash == hash,
                    onClick = {
                        focusHash = hash
                        hasError = false
                        isLoading = true
                        reloadNonce++
                    },
                    label = { Text(label) }
                )
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("open_external_oim_btn")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.map_open_external))
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = android.view.ViewGroup.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    hasError = false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isLoading = false
                                        hasError = true
                                    }
                                }
                            }
                            tag = "$targetUrl|$reloadNonce"
                            loadUrl(targetUrl)
                        }
                    },
                    update = { webView ->
                        val expectedTag = "$targetUrl|$reloadNonce"
                        if (webView.tag != expectedTag) {
                            webView.tag = expectedTag
                            webView.loadUrl(targetUrl)
                        }
                    }
                )

                if (isLoading && !hasError) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                    )
                }

                if (hasError) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.map_offline_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.map_offline_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = {
                                hasError = false
                                isLoading = true
                                reloadNonce++
                            }) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.map_retry))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoltageHierarchyCard(
    onOpenBdgd: () -> Unit = {},
    onOpenSinOns: (() -> Unit)? = null,
    initiallyExpanded: Boolean = true
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voltage_hierarchy_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Topologia ONS → 88 kV → 13,8 kV → 440/380/220 V",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Cadeia de rebaixamento e base oficial de cada nível",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Recolher topologia" else "Expandir topologia",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                AneelBdgdClient.voltageChainStages.forEachIndexed { idx, stage ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(stage.colorHex))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}) ${stage.level}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stage.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Fonte: ${stage.operatorAndSource}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenBdgd,
                        modifier = Modifier.testTag("voltage_open_bdgd_btn")
                    ) {
                        Text("Consultar BDGD/SIGET/ONS", maxLines = 1, softWrap = false)
                    }
                    if (onOpenSinOns != null) {
                        OutlinedButton(
                            onClick = onOpenSinOns,
                            modifier = Modifier.testTag("voltage_open_sin_btn")
                        ) {
                            Text("Ver SIN Maps", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SinOnsWebView(
    onOpenDataAudit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val targetUrl = EnergyCatalog.SIN_MAPS_URL

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "SIN Maps oficial (ONS · sig.ons.org.br)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Exibe subestações, linhas de transmissão (230/345/440/500 kV e HVDC) e usinas do SIN. Use o ícone de camadas dentro do mapa.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        VoltageHierarchyCard(
            onOpenBdgd = onOpenDataAudit,
            initiallyExpanded = false
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("sin_open_external_btn")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Abrir SIN Maps", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(EnergyCatalog.ONS_OPEN_DATA_URL))
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("sin_open_data_portal_btn")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Dados Abertos ONS", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onOpenDataAudit,
                modifier = Modifier.testTag("sin_open_audit_btn")
            ) {
                Text("Auditar SE/LTs", maxLines = 1, softWrap = false)
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = android.view.ViewGroup.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    hasError = false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isLoading = false
                                        hasError = true
                                    }
                                }
                            }
                            tag = "$targetUrl|$reloadNonce"
                            loadUrl(targetUrl)
                        }
                    },
                    update = { webView ->
                        val expectedTag = "$targetUrl|$reloadNonce"
                        if (webView.tag != expectedTag) {
                            webView.tag = expectedTag
                            webView.loadUrl(targetUrl)
                        }
                    }
                )

                if (isLoading && !hasError) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                    )
                }

                if (hasError) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Não foi possível carregar o SIN Maps aqui",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Alguns navegadores/redes restringem o ArcGIS embutido. Tente recarregar ou abra direto no navegador.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    hasError = false
                                    isLoading = true
                                    reloadNonce++
                                }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.map_retry))
                                }
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
                                }) {
                                    Text("Navegador")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
