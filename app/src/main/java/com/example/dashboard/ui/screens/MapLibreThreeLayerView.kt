package com.example.dashboard.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.dashboard.DashboardUiState
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonTools

/**
 * Integração nativa MapLibre GL JS (MVT/PBF) sem iframe:
 *  1) OpenInfraMap  -> tiles vetoriais https://openinframap.org/tiles/{z}/{x}/{y}.pbf (ODbL 1.0)
 *  2) Energy Data BR -> terminais e linhas de referência pública (exportável em GeoJSON)
 *  3) Planejamento MEx -> vazia até o usuário importar um arquivo GeoJSON real via SAF (sem permissão ampla)
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapLibreThreeLayerView(
    state: DashboardUiState,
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
            initialShowMex = state.mlShowMexPlanning
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 3 independent layer controls + SAF import/export
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = state.mlShowOpenInfraMap,
                onClick = onToggleOpenInfraMap,
                label = { Text("OpenInfraMap") },
                leadingIcon = { Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_oim")
            )
            FilterChip(
                selected = state.mlShowEnergyDataBr,
                onClick = onToggleEnergyDataBr,
                label = { Text("Energy Data BR") },
                leadingIcon = { Icon(Icons.Filled.Route, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_energy_data_br")
            )
            FilterChip(
                selected = state.mlShowMexPlanning,
                onClick = onToggleMexPlanning,
                label = { Text("Planejamento MEx") },
                leadingIcon = { Icon(Icons.Filled.Timeline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("ml_toggle_mex")
            )
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/geo+json", "application/json", "*/*")) },
                modifier = Modifier.testTag("ml_import_mex_geojson")
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar GeoJSON")
            }
            OutlinedButton(
                onClick = { exportLauncher.launch("energy_data_br_ref.geojson") },
                modifier = Modifier.testTag("ml_export_geojson")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Exportar")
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
                Text("Web OIM")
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

        // Native MapLibre GL JS container (MVT/PBF)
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
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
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
                            webView.evaluateJavascript(
                                "window.setLayerState && window.setLayerState($showOim, $showDb, $showMex);",
                                null
                            )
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

                // Bottom attribution & honesty note
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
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
                            text = "MapLibre MVT/PBF · ODbL 1.0 © OpenStreetMap · OpenInfraMap (visualização, não oficial)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                text = "Não foi possível carregar MapLibre GL / tiles .pbf. Use a aba Esquemático para consulta offline.",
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
    initialShowMex: Boolean
): String {
    val oimVis = if (initialShowOim) "visible" else "none"
    val dbVis = if (initialShowDataBr) "visible" else "none"
    val mexVis = if (initialShowMex) "visible" else "none"

    return """
<!doctype html>
<html lang="pt-BR">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
  <link href="https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.css" rel="stylesheet" />
  <script src="https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.js" onerror="document.getElementById('statusBadge').textContent='ERRO: MapLibre GL JS não carregou de unpkg.com';"></script>
  <style>
    html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #0B1211; font-family: sans-serif; }
    .badge { position: absolute; top: 8px; left: 8px; z-index: 5; background: rgba(11,18,17,0.85); color: #E6EFEC; border: 1px solid #344843; border-radius: 8px; padding: 5px 8px; font-size: 11px; }
    .maplibregl-popup-content { background: #131D1B; color: #E6EFEC; border: 1px solid #344843; border-radius: 10px; font-size: 12px; }
  </style>
</head>
<body>
  <div id="map"></div>
  <div id="statusBadge" class="badge">Carregando tiles OpenInfraMap (.pbf)…</div>
  <script>
    const energyData = $energyDataGeoJson;
    const mexData = $mexDataGeoJson;
    const statusBadge = document.getElementById('statusBadge');

    if (!window.maplibregl) {
      statusBadge.textContent = 'ERRO: biblioteca MapLibre GL JS indisponível';
      throw new Error('MapLibre GL JS não foi carregado; verifique CDN/rede/TLS.');
    }

    const map = new maplibregl.Map({
      container: 'map',
      style: {
        version: 8,
        sources: {
          osmRaster: {
            type: 'raster',
            tiles: ['https://a.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png'],
            tileSize: 256,
            attribution: '© OpenStreetMap · CARTO'
          }
        },
        layers: [
          { id: 'bg', type: 'background', paint: { 'background-color': '#0B1211' } },
          { id: 'basemap', type: 'raster', source: 'osmRaster', paint: { 'raster-opacity': 0.9 } }
        ]
      },
      center: [-47.0, -21.8],
      zoom: 5.5,
      attributionControl: false
    });

    map.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-right');

    map.on('load', () => {
      map.addSource('openinframap', {
        type: 'vector',
        tiles: ['$oimTilesUrl'],
        minzoom: 2,
        maxzoom: 17
      });

      map.addLayer({
        id: 'oim-power-line',
        type: 'line',
        source: 'openinframap',
        'source-layer': 'power_line',
        layout: { visibility: '$oimVis' },
        paint: { 'line-color': '#4FD1B2', 'line-width': 1.4, 'line-opacity': 0.85 }
      });

      map.addLayer({
        id: 'oim-petroleum-pipeline',
        type: 'line',
        source: 'openinframap',
        'source-layer': 'petroleum_pipeline',
        layout: { visibility: '$oimVis' },
        paint: { 'line-color': '#5DC4E8', 'line-width': 2.0, 'line-opacity': 0.9 }
      });

      map.addLayer({
        id: 'oim-other-pipeline',
        type: 'line',
        source: 'openinframap',
        'source-layer': 'other_pipeline',
        layout: { visibility: '$oimVis' },
        paint: { 'line-color': '#A78BFA', 'line-width': 1.8, 'line-opacity': 0.85, 'line-dasharray': [2, 1.5] }
      });

      map.addSource('energy-data-br', { type: 'geojson', data: energyData });

      map.addLayer({
        id: 'edbr-segments',
        type: 'line',
        source: 'energy-data-br',
        filter: ['==', ['get', 'kind'], 'segment'],
        layout: { visibility: '$dbVis' },
        paint: { 'line-color': '#F4B24A', 'line-width': 3.2, 'line-dasharray': [2, 1.5] }
      });

      map.addLayer({
        id: 'edbr-hubs',
        type: 'circle',
        source: 'energy-data-br',
        filter: ['==', ['get', 'kind'], 'hub'],
        layout: { visibility: '$dbVis' },
        paint: {
          'circle-radius': 6.5,
          'circle-color': '#F4B24A',
          'circle-stroke-width': 2,
          'circle-stroke-color': '#0B1211'
        }
      });

      map.addSource('mex-planning', { type: 'geojson', data: mexData });

      map.addLayer({
        id: 'mex-corridors-line',
        type: 'line',
        source: 'mex-planning',
        filter: ['in', ['geometry-type'], ['literal', ['LineString', 'MultiLineString', 'Polygon', 'MultiPolygon']]],
        layout: { visibility: '$mexVis' },
        paint: { 'line-color': '#C084FC', 'line-width': 3.2, 'line-dasharray': [3, 2] }
      });

      map.addLayer({
        id: 'mex-corridors-point',
        type: 'circle',
        source: 'mex-planning',
        filter: ['in', ['geometry-type'], ['literal', ['Point', 'MultiPoint']]],
        layout: { visibility: '$mexVis' },
        paint: { 'circle-radius': 6, 'circle-color': '#C084FC', 'circle-stroke-width': 1.5, 'circle-stroke-color': '#0B1211' }
      });

      map.on('click', 'edbr-hubs', (e) => {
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
        new maplibregl.Popup().setLngLat(e.lngLat).setDOMContent(wrap).addTo(map);
      });

      statusBadge.textContent = 'Estilo carregado · verificando tiles…';
      map.once('idle', () => {
        statusBadge.textContent = 'Mapa renderizado · camadas vetoriais carregadas';
      });
    });

    map.on('error', (e) => {
      const source = e && e.sourceId ? ' [' + e.sourceId + ']' : '';
      const detail = e && e.error && e.error.message ? e.error.message : 'erro de recurso ou renderização';
      statusBadge.textContent = ('ERRO MapLibre' + source + ': ' + detail).slice(0, 180);
    });

    window.setLayerState = (showOim, showDb, showMex) => {
      const setVis = (id, on) => {
        if (map.getLayer(id)) map.setLayoutProperty(id, 'visibility', on ? 'visible' : 'none');
      };
      setVis('oim-power-line', showOim);
      setVis('oim-petroleum-pipeline', showOim);
      setVis('oim-other-pipeline', showOim);
      setVis('edbr-segments', showDb);
      setVis('edbr-hubs', showDb);
      setVis('mex-corridors-line', showMex);
      setVis('mex-corridors-point', showMex);
    };
  </script>
</body>
</html>
""".trimIndent()
}
