package com.example.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonParseResult
import com.example.energy_data_br.data.GeoJsonTools
import com.example.energy_data_br.data.ImportedGeoJsonLayer
import com.example.energy_data_br.local.EnergyDatabase
import com.example.energy_data_br.model.EnergySourceItem
import com.example.energy_data_br.model.IntegrationChecklistItem
import com.example.energy_data_br.model.OimLayer
import com.example.energy_data_br.model.OverpassCheckSpec
import com.example.energy_data_br.model.PipelineHub
import com.example.energy_data_br.model.PipelineSegment
import com.example.energy_data_br.model.RepoArchitectureItem
import com.example.energy_data_br.model.VerificationSnapshot
import com.example.energy_data_br.model.VerificationStatus
import com.example.energy_data_br.repository.EnergyDataRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DashboardTab {
    OVERVIEW,
    MAP,
    DATA,
    ARCHITECTURE
}

enum class MapMode {
    SCHEMATIC,
    MAPLIBRE_3_LAYERS,
    OPEN_INFRA_MAP
}

enum class MapBasemap(val jsKey: String, val labelPt: String) {
    MAP("map", "Mapa"),
    SATELLITE("satellite", "Satélite"),
    DARK("dark", "Escuro")
}

data class DashboardUiState(
    val activeTab: DashboardTab = DashboardTab.OVERVIEW,
    val selectedSourceId: String? = null,
    val mapMode: MapMode = MapMode.MAPLIBRE_3_LAYERS,
    val mapBasemap: MapBasemap = MapBasemap.MAP,
    val showEthanolLayer: Boolean = true,
    val showPowerLayer: Boolean = true,
    val showHubsLayer: Boolean = true,
    val mlShowOpenInfraMap: Boolean = true,
    val mlShowEnergyDataBr: Boolean = true,
    val mlShowMexPlanning: Boolean = false,
    val importedMexLayer: ImportedGeoJsonLayer? = null,
    val selectedHubId: String = "ribeirao_preto",
    val selectedOimLayer: OimLayer = OimLayer.OIL_GAS,
    val runningCheckIds: Set<String> = emptySet(),
    val isRunningAuditAll: Boolean = false,
    val checklist: List<IntegrationChecklistItem> = EnergyCatalog.initialChecklist,
    val statusBannerMessage: String? = null,
    val energySources: List<EnergySourceItem> = EnergyCatalog.energyMatrixSources,
    val hubs: List<PipelineHub> = EnergyCatalog.pipelineHubs,
    val segments: List<PipelineSegment> = EnergyCatalog.pipelineSegments,
    val overpassSpecs: List<OverpassCheckSpec> = EnergyCatalog.overpassChecks,
    val architectureRepos: List<RepoArchitectureItem> = EnergyCatalog.architectureRepos,
    val prTrackingList: List<com.example.energy_data_br.model.PrTrackingSpec> = EnergyCatalog.energyDataBrPrs,
    val verificationHistory: List<VerificationSnapshot> = emptyList()
) {
    val latestBySpec: Map<String, VerificationSnapshot>
        get() = verificationHistory.groupBy { it.specId }
            .mapValues { (_, items) -> items.maxBy { it.checkedAtMillis } }

    val overallEthanolStatus: VerificationStatus
        get() {
            val ethanol = latestBySpec["osm_ethanol_br"]
            val logum = latestBySpec["osm_operator_logum"]
            return when {
                ethanol?.status == VerificationStatus.VERIFIED_OSM ||
                    logum?.status == VerificationStatus.VERIFIED_OSM -> VerificationStatus.VERIFIED_OSM
                ethanol?.status == VerificationStatus.NO_DATA_FOUND ||
                    logum?.status == VerificationStatus.NO_DATA_FOUND -> VerificationStatus.NO_DATA_FOUND
                ethanol?.status == VerificationStatus.OFFLINE_ERROR ||
                    logum?.status == VerificationStatus.OFFLINE_ERROR -> VerificationStatus.OFFLINE_ERROR
                else -> VerificationStatus.TO_CONFIRM
            }
        }

    val selectedHub: PipelineHub?
        get() = hubs.find { it.id == selectedHubId }

    val selectedSource: EnergySourceItem?
        get() = energySources.find { it.id == selectedSourceId }
}

class DashboardViewModel(
    application: Application,
    private val repository: EnergyDataRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = EnergyDataRepository(
            verificationDao = EnergyDatabase.getInstance(application).verificationDao()
        )
    )

    private val _localState = MutableStateFlow(DashboardUiState())

    val uiState: StateFlow<DashboardUiState> = combine(
        _localState,
        repository.verificationHistory
    ) { local, history ->
        local.copy(verificationHistory = history)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    fun selectTab(tab: DashboardTab) {
        _localState.update { it.copy(activeTab = tab) }
    }

    fun selectSource(sourceId: String?) {
        _localState.update { state ->
            state.copy(selectedSourceId = if (state.selectedSourceId == sourceId) null else sourceId)
        }
    }

    fun setMapMode(mode: MapMode) {
        _localState.update { it.copy(mapMode = mode) }
    }

    fun setMapBasemap(basemap: MapBasemap) {
        _localState.update { it.copy(mapBasemap = basemap) }
    }

    fun toggleEthanolLayer() {
        _localState.update { it.copy(showEthanolLayer = !it.showEthanolLayer) }
    }

    fun togglePowerLayer() {
        _localState.update { it.copy(showPowerLayer = !it.showPowerLayer) }
    }

    fun toggleHubsLayer() {
        _localState.update { it.copy(showHubsLayer = !it.showHubsLayer) }
    }

    fun toggleMlOpenInfraMap() {
        _localState.update { it.copy(mlShowOpenInfraMap = !it.mlShowOpenInfraMap) }
    }

    fun toggleMlEnergyDataBr() {
        _localState.update { it.copy(mlShowEnergyDataBr = !it.mlShowEnergyDataBr) }
    }

    fun toggleMlMexPlanning() {
        _localState.update { it.copy(mlShowMexPlanning = !it.mlShowMexPlanning) }
    }

    fun importMexGeoJson(fileName: String, rawBytes: ByteArray) {
        when (val parsed = GeoJsonTools.parseAndValidate(fileName, rawBytes)) {
            is GeoJsonParseResult.Valid -> {
                _localState.update {
                    it.copy(
                        importedMexLayer = parsed.layer,
                        mlShowMexPlanning = true,
                        mapMode = MapMode.MAPLIBRE_3_LAYERS,
                        statusBannerMessage = "Camada MEx carregada: ${parsed.layer.featureCount} feição(ões) · ${parsed.layer.sha256.take(8)}…"
                    )
                }
            }
            is GeoJsonParseResult.Invalid -> {
                _localState.update {
                    it.copy(statusBannerMessage = "GeoJSON rejeitado: ${parsed.reason}")
                }
            }
        }
    }

    fun clearImportedMexLayer() {
        _localState.update {
            it.copy(
                importedMexLayer = null,
                statusBannerMessage = "Camada Planejamento MEx removida da sessão."
            )
        }
    }

    fun buildExportGeoJson(): String {
        val s = _localState.value
        return GeoJsonTools.buildEnergyDataBrGeoJson(s.hubs, s.segments)
    }

    fun notifyMessage(message: String) {
        _localState.update { it.copy(statusBannerMessage = message) }
    }

    fun selectHub(hubId: String) {
        _localState.update { it.copy(selectedHubId = hubId) }
    }

    fun selectOimLayer(layer: OimLayer) {
        _localState.update { it.copy(selectedOimLayer = layer) }
    }

    fun toggleChecklistItem(id: String) {
        _localState.update { state ->
            state.copy(
                checklist = state.checklist.map { item ->
                    if (item.id == id) item.copy(isChecked = !item.isChecked) else item
                }
            )
        }
    }

    fun dismissBanner() {
        _localState.update { it.copy(statusBannerMessage = null) }
    }

    fun runSingleCheck(spec: OverpassCheckSpec) {
        if (_localState.value.runningCheckIds.contains(spec.id)) return
        viewModelScope.launch {
            _localState.update { it.copy(runningCheckIds = it.runningCheckIds + spec.id) }
            val result = repository.executeOverpassCheck(spec)
            _localState.update { state ->
                val message = when (result.status) {
                    VerificationStatus.VERIFIED_OSM -> "${spec.osmTagHint}: ${result.elementCount} elemento(s) retornado(s)."
                    VerificationStatus.NO_DATA_FOUND -> "${spec.osmTagHint}: 0 elementos encontrados no recorte."
                    VerificationStatus.OFFLINE_ERROR -> "Falha ao consultar Overpass (${result.errorMessage ?: "sem rede"})."
                    VerificationStatus.TO_CONFIRM -> null
                }
                state.copy(
                    runningCheckIds = state.runningCheckIds - spec.id,
                    statusBannerMessage = message
                )
            }
        }
    }

    fun runFullOsmAudit() {
        if (_localState.value.isRunningAuditAll) return
        viewModelScope.launch {
            val specs = repository.overpassChecks
            _localState.update {
                it.copy(
                    isRunningAuditAll = true,
                    runningCheckIds = specs.map { s -> s.id }.toSet()
                )
            }
            var verifiedCount = 0
            var errorCount = 0
            for (spec in specs) {
                val res = repository.executeOverpassCheck(spec)
                if (res.status == VerificationStatus.VERIFIED_OSM) verifiedCount++
                if (res.status == VerificationStatus.OFFLINE_ERROR) errorCount++
                _localState.update { it.copy(runningCheckIds = it.runningCheckIds - spec.id) }
            }
            _localState.update {
                it.copy(
                    isRunningAuditAll = false,
                    statusBannerMessage = when {
                        errorCount == specs.size -> "Sem acesso à Overpass API. Resultados mantidos em cache offline."
                        else -> "Auditoria concluída: $verifiedCount/${specs.size} consultas retornaram dados OSM."
                    }
                )
            }
        }
    }

    fun clearVerificationCache() {
        viewModelScope.launch {
            repository.clearHistory()
            _localState.update { it.copy(statusBannerMessage = "Cache local de verificações limpo.") }
        }
    }
}
