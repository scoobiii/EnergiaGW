package com.example.dashboard.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.dashboard.DashboardUiState
import com.example.dashboard.MapBasemap
import androidx.compose.ui.graphics.Color
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonTools
import com.example.ui.theme.EthanolAmber600
import com.example.ui.theme.GridBlue500
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusVerifiedGreen

/**
 * Integração nativa MapLibre GL JS (MVT/PBF) sem iframe:
 *  - Bases selecionáveis sem API key e sem recarregar o WebView:
 *      • Mapa (Esri World Topo Map raster)
 *      • Satélite (Esri World Imagery + rótulos/limites de referência)
 *      • Escuro (Esri World Dark Gray Canvas + rótulos)
 *  - 3 camadas independentes sobrepostas:
 *      1) OpenInfraMap  -> tiles vetoriais https://openinframap.org/tiles/{z}/{x}/{y}.pbf (ODbL 1.0)
 *      2) Energy Data BR -> terminais e linhas de referência pública (exportável em GeoJSON)
 *      3) Planejamento MEx -> vazia até o usuário importar um arquivo GeoJSON real via SAF (sem permissão ampla)
 */
@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapLibreThreeLayerView(
    state: DashboardUiState,
    onMapBasemapChange: (MapBasemap) -> Unit,
    onToggleOpenInfraMap: () -> Unit,
    onToggleEnergyDataBr: () -> Unit,
    onToggleMexPlanning: () -> Unit,
    onImportMexGeoJson: (fileName: String, rawBytes: ByteArray) -> Unit,
    onClearMexLayer: () -> Unit,
    onBuildExportGeoJson: () -> String,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val fileName = queryDisplayName(context, uri) ?: "planejamento_mex.geojson"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Não foi possível ler o arquivo.")
            onImportMexGeoJson(fileName, bytes)
        }.onFailure { err ->
            onNotify("Falha ao abrir arquivo: ${err.localizedMessage ?: err.javaClass.simpleName}")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/geo+json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val payload = onBuildExportGeoJson().toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri)?.use { it.write(payload) }
                ?: throw IllegalStateException("Não foi possível gravar o arquivo.")
            onNotify("GeoJSON exportado (${payload.size} B · SHA-256 ${GeoJsonTools.sha256Hex(payload).take(8)}…).")
        }.onFailure { err ->
            onNotify("Falha ao exportar GeoJSON: ${err.localizedMessage ?: err.javaClass.simpleName}")
        }
    }

    val energyGeoJson = remember(state.hubs, state.segments) {
        GeoJsonTools.buildEnergyDataBrGeoJson(state.hubs, state.segments)
    }
    val mexGeoJson = remember(state.importedMexLayer) {
        state.importedMexLayer?.rawGeoJson ?: """{"type":"FeatureCollection","features":[]}"""
    }

    val htmlPayload = remember(energyGeoJson, mexGeoJson) {
        buildMapLibreHtml(
            oimTilesUrl = EnergyCatalog.OPENINFRAMAP_VECTOR_TILE_ENDPOINT,
            energyDataGeoJson = energyGeoJson,
            mexDataGeoJson = mexGeoJson,
            initialShowOim = state.mlShowOpenInfraMap,
            initialShowDataBr = state.mlShowEnergyDataBr,
            initialShowMex = state.mlShowMexPlanning,
            initialBasemap = state.mapBasemap.jsKey
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Always-visible basemap switcher (Mapa / Satélite / Escuro)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple(MapBasemap.MAP, Icons.Filled.Map, "basemap_map_chip"),
                Triple(MapBasemap.SATELLITE, Icons.Filled.SatelliteAlt, "basemap_satellite_chip"),
                Triple(MapBasemap.DARK, Icons.Filled.DarkMode, "basemap_dark_chip")
            ).forEach { (basemap, icon, tag) ->
                FilterChip(
                    selected = state.mapBasemap == basemap,
                    onClick = { onMapBasemapChange(basemap) },
                    label = {
                        Text(
                            text = basemap.labelPt,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(tag)
                )
            }
        }

        // All 3 layer chips always visible without horizontal cutoff
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = state.mlShowOpenInfraMap,
                onClick = onToggleOpenInfraMap,
                label = { Text("OIM (Energia/Dutos)", maxLines = 1, softWrap = false) },
                leadingIcon = { Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_oim")
            )
            FilterChip(
                selected = state.mlShowEnergyDataBr,
                onClick = onToggleEnergyDataBr,
                label = { Text("Alcooldutos (Ref.)", maxLines = 1, softWrap = false) },
                leadingIcon = { Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_energy_data_br")
            )
            FilterChip(
                selected = state.mlShowMexPlanning,
                onClick = onToggleMexPlanning,
                label = { Text("Planejamento MEx", maxLines = 1, softWrap = false) },
                leadingIcon = { Icon(Icons.Filled.Timeline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_mex")
            )
        }

        // Compact legend strip exposing all 6 sub-layers explicitly
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MapLegendDot(color = Color(0xFFC084FC), label = "OIM ≥300 kV / SE")
                MapLegendDot(color = Color(0xFFEF4444), label = "OIM 220–245 kV")
                MapLegendDot(color = Color(0xFFEAB308), label = "OIM 88–138 kV")
                MapLegendDot(color = StatusVerifiedGreen, label = "OIM Usinas / 13,8 kV")
                MapLegendDot(color = Color(0xFF06B6D4), label = "Cabine 440/380/220 V (BDGD)")
                MapLegendDot(color = GridBlue500, label = "OIM Óleo/Gás")
                MapLegendDot(color = Color(0xFFA78BFA), label = "OIM Outros")
                MapLegendDot(color = EthanolAmber600, label = "Logum (${state.hubs.size} nós)")
                MapLegendDot(color = StatusErrorRed, label = "Expansão Mauá (tracej.)")
                MapLegendDot(color = Color(0xFFE879F9), label = "GeoJSON MEx")
            }
        }

        // SAF import / export / external Web OIM actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/geo+json", "application/json", "*/*")) },
                modifier = Modifier.testTag("ml_import_mex_geojson")
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar GeoJSON", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { exportLauncher.launch("energy_data_br_ref.geojson") },
                modifier = Modifier.testTag("ml_export_geojson")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Exportar", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("${EnergyCatalog.OPENINFRAMAP_BASE_URL}/${EnergyCatalog.OPENINFRAMAP_ANHANGUERA_HASH}")
                    )
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("ml_open_anhanguera_oim")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("SE Anhanguera (88 kV)", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(EnergyCatalog.SIN_MAPS_URL)
                    )
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("ml_open_external_sin")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("SIN ONS", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("${EnergyCatalog.OPENINFRAMAP_BASE_URL}/${EnergyCatalog.OPENINFRAMAP_BRAZIL_HASH}")
                    )
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("ml_open_external_oim")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Web OIM", maxLines = 1, softWrap = false)
            }
        }

        // Honest banner for Planejamento MEx layer state
        AnimatedVisibility(visible = state.mlShowMexPlanning) {
            val imported = state.importedMexLayer
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (imported != null) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                },
                border = BorderStroke(
                    1.dp,
                    if (imported != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = if (imported != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (imported != null) {
                            "${imported.fileName} · ${imported.featureCount} feição(ões) (${imported.geometryTypes}) · SHA-256 ${imported.sha256.take(8)}…"
                        } else {
                            "Planejamento MEx: sem GeoJSON carregado. Use Importar GeoJSON para sobrepor dados reais."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (imported != null) {
                        IconButton(
                            onClick = onClearMexLayer,
                            modifier = Modifier.testTag("ml_clear_mex_layer")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remover camada MEx importada",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Native MapLibre GL JS container (MVT/PBF + Satellite/Map/Dark raster basemap)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val payloadKey = "$reloadNonce|${state.importedMexLayer?.sha256.orEmpty()}"
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(AndroidColor.parseColor("#0E1715"))
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    return super.onConsoleMessage(consoleMessage)
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    hasError = false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    view?.evaluateJavascript(
                                        "window.resizeMap && window.resizeMap();",
                                        null
                                    )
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
                            tag = payloadKey
                            loadDataWithBaseURL(
                                "https://openinframap.org/",
                                htmlPayload,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    },
                    update = { webView ->
                        if (webView.tag != payloadKey) {
                            webView.tag = payloadKey
                            webView.loadDataWithBaseURL(
                                "https://openinframap.org/",
                                htmlPayload,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        } else {
                            val showOim = if (state.mlShowOpenInfraMap) "true" else "false"
                            val showDb = if (state.mlShowEnergyDataBr) "true" else "false"
                            val showMex = if (state.mlShowMexPlanning) "true" else "false"
                            val baseKey = state.mapBasemap.jsKey
                            webView.evaluateJavascript(
                                "window.setLayerState && window.setLayerState($showOim, $showDb, $showMex, '$baseKey');",
                                null
                            )
                            val focus = state.mapFocusRequest
                            if (focus != null && webView.getTag(R.id.tag_last_focus_nonce) != focus.nonce) {
                                webView.setTag(R.id.tag_last_focus_nonce, focus.nonce)
                                webView.evaluateJavascript(
                                    "window.focusCoords && window.focusCoords(${focus.lat}, ${focus.lon}, ${focus.zoom});",
                                    null
                                )
                            }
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

                // Bottom attribution & honesty note synced to active basemap
                val attributionText = when (state.mapBasemap) {
                    MapBasemap.SATELLITE -> "Satélite: © Esri, Maxar, Earthstar Geographics · ODbL 1.0 © OSM / OpenInfraMap"
                    MapBasemap.MAP -> "Base: © Esri, HERE, Garmin, © OSM · Camadas: ODbL 1.0 © OpenInfraMap"
                    MapBasemap.DARK -> "Base escura: © Esri, HERE, Garmin, © OSM · Camadas: ODbL 1.0 © OpenInfraMap"
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = attributionText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
                                text = "MapLibre indisponível sem rede",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Não foi possível carregar MapLibre GL / tiles. Use a aba Esquemático para consulta offline.",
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
                                Text("Tentar novamente")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 10.dp, height = 4.dp)
                .background(color, RoundedCornerShape(2.dp))
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

private fun buildMapLibreHtml(
    oimTilesUrl: String,
    energyDataGeoJson: String,
    mexDataGeoJson: String,
    initialShowOim: Boolean,
    initialShowDataBr: Boolean,
    initialShowMex: Boolean,
    initialBasemap: String
): String {
    val oimVis = if (initialShowOim) "visible" else "none"
    val dbVis = if (initialShowDataBr) "visible" else "none"
    val mexVis = if (initialShowMex) "visible" else "none"
    val mapVis = if (initialBasemap == "map") "visible" else "none"
    val satVis = if (initialBasemap == "satellite") "visible" else "none"
    val darkVis = if (initialBasemap == "dark") "visible" else "none"

    return """
<!doctype html>
<html lang="pt-BR">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
  <link id="ml-css" href="https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.css" rel="stylesheet" />
  <style>
    html, body { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #0E1715; font-family: sans-serif; }
    #map { position: absolute; inset: 0; width: 100%; height: 100%; background: #0E1715; }
    /* Critical fallback layout rules in case CDN stylesheet lags or is blocked */
    .maplibregl-map { position: relative; overflow: hidden; }
    .maplibregl-canvas-container, .maplibregl-canvas { position: absolute; left: 0; top: 0; width: 100%; height: 100%; }
    .maplibregl-control-container { position: absolute; inset: 0; pointer-events: none; z-index: 4; }
    .maplibregl-ctrl-top-right { position: absolute; top: 8px; right: 8px; pointer-events: auto; }
    .maplibregl-ctrl-group { background: rgba(255,255,255,0.92); border-radius: 10px; box-shadow: 0 2px 6px rgba(0,0,0,0.28); overflow: hidden; display: flex; flex-direction: column; }
    .maplibregl-ctrl-group button { width: 34px; height: 34px; border: 0; border-bottom: 1px solid #d5ddd9; background: transparent; color: #10241F; font-size: 16px; cursor: pointer; }
    .maplibregl-ctrl-group button:last-child { border-bottom: 0; }
    .badge { position: absolute; top: 8px; left: 8px; right: 54px; z-index: 6; background: rgba(11,18,17,0.88); color: #E6EFEC; border: 1px solid #344843; border-radius: 8px; padding: 5px 8px; font-size: 11px; line-height: 1.25; pointer-events: none; }
    .badge.err { background: rgba(120,28,28,0.92); border-color: #ef4444; }
    .maplibregl-popup-content { background: #131D1B; color: #E6EFEC; border: 1px solid #344843; border-radius: 10px; font-size: 12px; padding: 10px 12px; }
  </style>
</head>
<body>
  <div id="map"></div>
  <div id="statusBadge" class="badge">Inicializando MapLibre GL…</div>
  <script>
    const energyData = $energyDataGeoJson;
    const mexData = $mexDataGeoJson;
    const statusBadge = document.getElementById('statusBadge');
    let mapInstance = null;
    let mapLoaded = false;
    window._pendingState = {
      showOim: ${if (initialShowOim) "true" else "false"},
      showDb: ${if (initialShowDataBr) "true" else "false"},
      showMex: ${if (initialShowMex) "true" else "false"},
      basemap: '$initialBasemap'
    };

    function setBadge(text, isErr) {
      statusBadge.textContent = text;
      if (isErr) statusBadge.classList.add('err');
      else statusBadge.classList.remove('err');
    }

    function applyState(st) {
      if (!mapInstance || !mapLoaded) return;
      const setVis = function(id, on) {
        if (mapInstance.getLayer(id)) {
          mapInstance.setLayoutProperty(id, 'visibility', on ? 'visible' : 'none');
        }
      };
      setVis('basemap-map', st.basemap === 'map');
      setVis('basemap-satellite', st.basemap === 'satellite');
      setVis('basemap-satellite-labels', st.basemap === 'satellite');
      setVis('basemap-dark', st.basemap === 'dark');
      setVis('basemap-dark-labels', st.basemap === 'dark');
      setVis('oim-power-plant-fill', st.showOim);
      setVis('oim-power-plant-point', st.showOim);
      setVis('oim-power-substation-fill', st.showOim);
      setVis('oim-power-substation-line', st.showOim);
      setVis('oim-power-substation-point', st.showOim);
      setVis('oim-power-line', st.showOim);
      setVis('oim-power-generator', st.showOim);
      setVis('oim-power-tower', st.showOim);
      setVis('oim-petroleum-pipeline', st.showOim);
      setVis('oim-other-pipeline', st.showOim);
      setVis('edbr-segments-casing', st.showDb);
      setVis('edbr-segments', st.showDb);
      setVis('edbr-segments-expansion', st.showDb);
      setVis('edbr-hubs', st.showDb);
      setVis('edbr-hubs-expansion', st.showDb);
      setVis('mex-corridors-casing', st.showMex);
      setVis('mex-corridors-line', st.showMex);
      setVis('mex-corridors-point', st.showMex);
      if (mapInstance.getLayer('bg')) {
        const bgColor = st.basemap === 'map' ? '#DCE6E2' : '#0B1211';
        mapInstance.setPaintProperty('bg', 'background-color', bgColor);
      }
      const modeName = st.basemap === 'satellite' ? 'Satélite (Esri)' : (st.basemap === 'dark' ? 'Escuro' : 'Mapa');
      const active = [];
      if (st.showOim) active.push('OIM');
      if (st.showDb) active.push('Alcooldutos');
      if (st.showMex) active.push('MEx');
      setBadge('MapLibre · ' + modeName + ' · ' + (active.length ? active.join(' + ') : 'só base'), false);
    }

    window.setLayerState = function(showOim, showDb, showMex, basemap) {
      window._pendingState = {
        showOim: !!showOim,
        showDb: !!showDb,
        showMex: !!showMex,
        basemap: basemap || window._pendingState.basemap || 'map'
      };
      applyState(window._pendingState);
    };

    window.resizeMap = function() {
      if (mapInstance) {
        mapInstance.resize();
      }
    };

    window._pendingFocus = null;
    window.focusCoords = function(lat, lon, zoom) {
      if (mapInstance && mapLoaded) {
        mapInstance.flyTo({ center: [lon, lat], zoom: zoom || 9.5, essential: true });
      } else {
        window._pendingFocus = { lat: lat, lon: lon, zoom: zoom || 9.5 };
      }
    };

    window.addEventListener('error', function(ev) {
      if (ev && ev.message && !mapLoaded) {
        setBadge('Erro JS: ' + ev.message, true);
      }
    });

    function checkWebGL() {
      try {
        const c = document.createElement('canvas');
        return !!(c.getContext('webgl2') || c.getContext('webgl') || c.getContext('experimental-webgl'));
      } catch (e) {
        return false;
      }
    }

    function initMap() {
      if (typeof maplibregl === 'undefined') {
        setBadge('Falha ao carregar biblioteca MapLibre GL da rede', true);
        return;
      }
      if (!checkWebGL()) {
        setBadge('WebGL indisponível neste dispositivo — use a aba Esquemático', true);
        return;
      }

      try {
        mapInstance = new maplibregl.Map({
          container: 'map',
          antialias: false,
          fadeDuration: 0,
          preserveDrawingBuffer: true,
          style: {
            version: 8,
            sources: {
              esriTopo: {
                type: 'raster',
                tiles: [
                  'https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/{z}/{y}/{x}'
                ],
                tileSize: 256,
                maxzoom: 18,
                attribution: '© Esri, HERE, Garmin, © OpenStreetMap contributors'
              },
              esriSatellite: {
                type: 'raster',
                tiles: [
                  'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'
                ],
                tileSize: 256,
                maxzoom: 18,
                attribution: '© Esri, Maxar, Earthstar Geographics'
              },
              esriSatLabels: {
                type: 'raster',
                tiles: [
                  'https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}'
                ],
                tileSize: 256,
                maxzoom: 18
              },
              esriDark: {
                type: 'raster',
                tiles: [
                  'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}'
                ],
                tileSize: 256,
                maxzoom: 16,
                attribution: '© Esri, HERE, Garmin, © OpenStreetMap contributors'
              },
              esriDarkLabels: {
                type: 'raster',
                tiles: [
                  'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}'
                ],
                tileSize: 256,
                maxzoom: 16
              }
            },
            layers: [
              { id: 'bg', type: 'background', paint: { 'background-color': '${if (initialBasemap == "map") "#DCE6E2" else "#0B1211"}' } },
              { id: 'basemap-map', type: 'raster', source: 'esriTopo', layout: { visibility: '$mapVis' }, paint: { 'raster-opacity': 1 } },
              { id: 'basemap-satellite', type: 'raster', source: 'esriSatellite', layout: { visibility: '$satVis' }, paint: { 'raster-opacity': 1 } },
              { id: 'basemap-satellite-labels', type: 'raster', source: 'esriSatLabels', layout: { visibility: '$satVis' }, paint: { 'raster-opacity': 0.85 } },
              { id: 'basemap-dark', type: 'raster', source: 'esriDark', layout: { visibility: '$darkVis' }, paint: { 'raster-opacity': 1 } },
              { id: 'basemap-dark-labels', type: 'raster', source: 'esriDarkLabels', layout: { visibility: '$darkVis' }, paint: { 'raster-opacity': 0.9 } }
            ]
          },
          center: [-47.0, -21.8],
          zoom: 5.5,
          attributionControl: false
        });

        mapInstance.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-right');

        mapInstance.getCanvas().addEventListener('webglcontextlost', function(e) {
          e.preventDefault();
          setBadge('Contexto gráfico WebGL interrompido — toque em recarregar', true);
        }, false);

        mapInstance.on('load', function() {
          mapLoaded = true;
          mapInstance.resize();

          mapInstance.addSource('openinframap', {
            type: 'vector',
            tiles: ['$oimTilesUrl'],
            minzoom: 2,
            maxzoom: 17
          });

          mapInstance.addLayer({
            id: 'oim-power-plant-fill',
            type: 'fill',
            source: 'openinframap',
            'source-layer': 'power_plant',
            layout: { visibility: '$oimVis' },
            paint: { 'fill-color': '#10B981', 'fill-opacity': 0.25 }
          });

          mapInstance.addLayer({
            id: 'oim-power-plant-point',
            type: 'circle',
            source: 'openinframap',
            'source-layer': 'power_plant_point',
            layout: { visibility: '$oimVis' },
            paint: { 'circle-radius': 4.5, 'circle-color': '#10B981', 'circle-stroke-width': 1, 'circle-stroke-color': '#0B1211' }
          });

          mapInstance.addLayer({
            id: 'oim-power-substation-fill',
            type: 'fill',
            source: 'openinframap',
            'source-layer': 'power_substation',
            layout: { visibility: '$oimVis' },
            paint: { 'fill-color': '#C084FC', 'fill-opacity': 0.30 }
          });

          mapInstance.addLayer({
            id: 'oim-power-substation-line',
            type: 'line',
            source: 'openinframap',
            'source-layer': 'power_substation',
            layout: { visibility: '$oimVis' },
            paint: { 'line-color': '#C084FC', 'line-width': 1.4, 'line-opacity': 0.85 }
          });

          mapInstance.addLayer({
            id: 'oim-power-substation-point',
            type: 'circle',
            source: 'openinframap',
            'source-layer': 'power_substation_point',
            layout: { visibility: '$oimVis' },
            paint: { 'circle-radius': 4, 'circle-color': '#C084FC', 'circle-stroke-width': 1, 'circle-stroke-color': '#0B1211' }
          });

          mapInstance.addLayer({
            id: 'oim-power-line',
            type: 'line',
            source: 'openinframap',
            'source-layer': 'power_line',
            layout: { visibility: '$oimVis' },
            paint: {
              'line-color': [
                'case',
                ['>=', ['to-number', ['get', 'voltage'], 0], 300], '#C084FC',
                ['>=', ['to-number', ['get', 'voltage'], 0], 200], '#EF4444',
                ['>=', ['to-number', ['get', 'voltage'], 0], 80], '#EAB308',
                '#10B981'
              ],
              'line-width': [
                'interpolate', ['linear'], ['zoom'],
                4, 1.0,
                10, 1.8,
                15, 3.0
              ],
              'line-opacity': 0.85
            }
          });

          mapInstance.addLayer({
            id: 'oim-power-generator',
            type: 'circle',
            source: 'openinframap',
            'source-layer': 'power_generator',
            minzoom: 10,
            layout: { visibility: '$oimVis' },
            paint: { 'circle-radius': 3.2, 'circle-color': '#2DD4BF', 'circle-opacity': 0.85 }
          });

          mapInstance.addLayer({
            id: 'oim-power-tower',
            type: 'circle',
            source: 'openinframap',
            'source-layer': 'power_tower',
            minzoom: 13,
            layout: { visibility: '$oimVis' },
            paint: { 'circle-radius': 2.2, 'circle-color': '#FFFFFF', 'circle-stroke-width': 1.1, 'circle-stroke-color': '#111827' }
          });

          mapInstance.addLayer({
            id: 'oim-petroleum-pipeline',
            type: 'line',
            source: 'openinframap',
            'source-layer': 'petroleum_pipeline',
            layout: { visibility: '$oimVis' },
            paint: { 'line-color': '#38BDF8', 'line-width': 2.6, 'line-opacity': 0.95 }
          });

          mapInstance.addLayer({
            id: 'oim-other-pipeline',
            type: 'line',
            source: 'openinframap',
            'source-layer': 'other_pipeline',
            layout: { visibility: '$oimVis' },
            paint: { 'line-color': '#A78BFA', 'line-width': 2.6, 'line-opacity': 0.95, 'line-dasharray': [2, 1.5] }
          });

          mapInstance.addSource('energy-data-br', { type: 'geojson', data: energyData });

          mapInstance.addLayer({
            id: 'edbr-segments-casing',
            type: 'line',
            source: 'energy-data-br',
            filter: ['==', ['get', 'kind'], 'segment'],
            layout: { visibility: '$dbVis' },
            paint: { 'line-color': '#0B1211', 'line-width': 5.2, 'line-opacity': 0.65 }
          });

          mapInstance.addLayer({
            id: 'edbr-segments',
            type: 'line',
            source: 'energy-data-br',
            filter: ['all', ['==', ['get', 'kind'], 'segment'], ['!=', ['get', 'is_expansion'], true]],
            layout: { visibility: '$dbVis' },
            paint: { 'line-color': '#F59E0B', 'line-width': 3.2 }
          });

          mapInstance.addLayer({
            id: 'edbr-segments-expansion',
            type: 'line',
            source: 'energy-data-br',
            filter: ['all', ['==', ['get', 'kind'], 'segment'], ['==', ['get', 'is_expansion'], true]],
            layout: { visibility: '$dbVis' },
            paint: { 'line-color': '#F43F5E', 'line-width': 3.2, 'line-dasharray': [2.2, 1.5] }
          });

          mapInstance.addLayer({
            id: 'edbr-hubs',
            type: 'circle',
            source: 'energy-data-br',
            filter: ['all', ['==', ['get', 'kind'], 'hub'], ['!=', ['get', 'is_expansion'], true]],
            layout: { visibility: '$dbVis' },
            paint: {
              'circle-radius': 6.5,
              'circle-color': '#F59E0B',
              'circle-stroke-width': 2,
              'circle-stroke-color': '#0B1211'
            }
          });

          mapInstance.addLayer({
            id: 'edbr-hubs-expansion',
            type: 'circle',
            source: 'energy-data-br',
            filter: ['all', ['==', ['get', 'kind'], 'hub'], ['==', ['get', 'is_expansion'], true]],
            layout: { visibility: '$dbVis' },
            paint: {
              'circle-radius': 6.5,
              'circle-color': '#FFFFFF',
              'circle-stroke-width': 2.5,
              'circle-stroke-color': '#F43F5E'
            }
          });

          mapInstance.addSource('mex-planning', { type: 'geojson', data: mexData });

          mapInstance.addLayer({
            id: 'mex-corridors-casing',
            type: 'line',
            source: 'mex-planning',
            filter: ['in', ['geometry-type'], ['literal', ['LineString', 'MultiLineString', 'Polygon', 'MultiPolygon']]],
            layout: { visibility: '$mexVis' },
            paint: { 'line-color': '#0B1211', 'line-width': 5.2, 'line-opacity': 0.65 }
          });

          mapInstance.addLayer({
            id: 'mex-corridors-line',
            type: 'line',
            source: 'mex-planning',
            filter: ['in', ['geometry-type'], ['literal', ['LineString', 'MultiLineString', 'Polygon', 'MultiPolygon']]],
            layout: { visibility: '$mexVis' },
            paint: { 'line-color': '#E879F9', 'line-width': 3.2, 'line-dasharray': [3, 2] }
          });

          mapInstance.addLayer({
            id: 'mex-corridors-point',
            type: 'circle',
            source: 'mex-planning',
            filter: ['in', ['geometry-type'], ['literal', ['Point', 'MultiPoint']]],
            layout: { visibility: '$mexVis' },
            paint: { 'circle-radius': 6.5, 'circle-color': '#E879F9', 'circle-stroke-width': 2, 'circle-stroke-color': '#0B1211' }
          });

          const showHubPopup = function(e) {
            const f = e.features && e.features[0];
            if (!f) return;
            const p = f.properties || {};
            const wrap = document.createElement('div');
            const titleEl = document.createElement('strong');
            titleEl.textContent = p.name || '';
            const roleEl = document.createElement('div');
            roleEl.textContent = p.role || '';
            const provEl = document.createElement('small');
            provEl.textContent = p.provenance || '';
            wrap.appendChild(titleEl);
            wrap.appendChild(roleEl);
            wrap.appendChild(provEl);
            new maplibregl.Popup().setLngLat(e.lngLat).setDOMContent(wrap).addTo(mapInstance);
          };
          mapInstance.on('click', 'edbr-hubs', showHubPopup);
          mapInstance.on('click', 'edbr-hubs-expansion', showHubPopup);

          const showOimPopup = function(e) {
            const f = e.features && e.features[0];
            if (!f) return;
            const p = f.properties || {};
            const wrap = document.createElement('div');
            const titleEl = document.createElement('strong');
            titleEl.textContent = p.name || p.ref || f.sourceLayer || 'Ativo OIM';
            const metaEl = document.createElement('div');
            const parts = [];
            if (p.voltage) parts.push(String(p.voltage) + ' kV');
            if (p.operator) parts.push(String(p.operator));
            if (p.source) parts.push(String(p.source));
            if (p.output) parts.push(String(p.output));
            metaEl.textContent = parts.length ? parts.join(' · ') : 'Sem tensão/operador no OSM';
            const noteEl = document.createElement('small');
            noteEl.textContent = 'OSM/OIM colaborativo. Alimentador 13,8 kV → cabine 440/380/220 V e MVA real exigem BDGD ANEEL, SIGET ou ONS.';
            wrap.appendChild(titleEl);
            wrap.appendChild(metaEl);
            wrap.appendChild(noteEl);
            new maplibregl.Popup().setLngLat(e.lngLat).setDOMContent(wrap).addTo(mapInstance);
          };
          ['oim-power-line', 'oim-power-substation-fill', 'oim-power-substation-point', 'oim-power-plant-fill', 'oim-power-plant-point'].forEach(function(lid) {
            mapInstance.on('click', lid, showOimPopup);
          });

          const showSegPopup = function(e) {
            const f = e.features && e.features[0];
            if (!f) return;
            const p = f.properties || {};
            const wrap = document.createElement('div');
            const titleEl = document.createElement('strong');
            titleEl.textContent = (p.code ? p.code + ' · ' : '') + (p.name || '');
            const metaEl = document.createElement('div');
            metaEl.textContent = (p.length || '') + (p.is_expansion === true || p.is_expansion === 'true' ? ' · Expansão (tracejado)' : ' · Referência');
            const statusEl = document.createElement('small');
            statusEl.textContent = 'Status: ' + (p.status || 'Pendente');
            wrap.appendChild(titleEl);
            wrap.appendChild(metaEl);
            wrap.appendChild(statusEl);
            new maplibregl.Popup().setLngLat(e.lngLat).setDOMContent(wrap).addTo(mapInstance);
          };
          mapInstance.on('click', 'edbr-segments', showSegPopup);
          mapInstance.on('click', 'edbr-segments-expansion', showSegPopup);

          applyState(window._pendingState);
          if (window._pendingFocus) {
            const f = window._pendingFocus;
            window._pendingFocus = null;
            mapInstance.flyTo({ center: [f.lon, f.lat], zoom: f.zoom, essential: true });
          }
          setTimeout(function() { mapInstance.resize(); }, 250);
          setTimeout(function() { mapInstance.resize(); }, 900);
        });

        let tileWarned = false;
        mapInstance.on('error', function(e) {
          if (e && e.sourceId === 'openinframap' && !tileWarned) {
            tileWarned = true;
            setBadge('Tiles OpenInfraMap (.pbf) restritos/CORS — base e camadas locais ativas', false);
          } else if (e && (e.sourceId === 'esriSatellite' || e.sourceId === 'esriTopo' || e.sourceId === 'esriDark')) {
            setBadge('Falha ao baixar tiles de fundo (' + e.sourceId + ') — verifique a rede', true);
          }
        });

        if (typeof ResizeObserver !== 'undefined') {
          new ResizeObserver(function() { mapInstance.resize(); }).observe(document.getElementById('map'));
        }
      } catch (err) {
        setBadge('Erro ao iniciar MapLibre: ' + (err && err.message ? err.message : err), true);
      }
    }

    function loadScript(src, onOk, onFail) {
      const s = document.createElement('script');
      s.src = src;
      s.async = true;
      s.onload = onOk;
      s.onerror = onFail;
      document.head.appendChild(s);
    }

    loadScript(
      'https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.js',
      initMap,
      function() {
        setBadge('Tentando mirror alternativo do MapLibre GL…', false);
        loadScript(
          'https://cdn.jsdelivr.net/npm/maplibre-gl@4.7.1/dist/maplibre-gl.js',
          initMap,
          function() {
            setBadge('Sem acesso à CDN MapLibre GL — use a aba Esquemático', true);
          }
        );
      }
    );
  </script>
</body>
</html>
""".trimIndent()
}
