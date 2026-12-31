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
import com.example.energy_data_br.remote.EnergyDataBrClient
import com.example.energy_data_br.remote.EnergyDataBrServerStatus
import com.example.energy_data_br.remote.SnapshotClient
import com.example.energy_data_br.remote.SnapshotManifestStatus
import com.example.energy_data_br.repository.EnergyDataRepository
import com.example.harness.data.HarnessKnowledgeBase
import com.example.harness.model.HarnessActionType
import com.example.harness.model.HarnessEvidence
import com.example.harness.model.HarnessIntent
import com.example.harness.model.HarnessMessage
import com.example.harness.model.HarnessValidationResult
import com.example.harness.model.MapFocusRequest
import com.example.harness.model.QwenServerStatus
import com.example.harness.remote.QwenLocalClient
import com.example.harness.validation.HarnessDeterministicRouter
import com.example.harness.validation.HarnessIntentValidator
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
    val verificationHistory: List<VerificationSnapshot> = emptyList(),
    val mapFocusRequest: MapFocusRequest? = null,
    val showHarnessSheet: Boolean = false,
    val harnessEndpoint: String = HarnessIntentValidator.DEFAULT_ENDPOINT,
    val qwenServerStatus: QwenServerStatus = QwenServerStatus.Unknown,
    val isHarnessQuerying: Boolean = false,
    val harnessMessages: List<HarnessMessage> = emptyList(),
    val energyDataEndpoint: String = EnergyDataBrClient.DEFAULT_BASE_URL,
    val energyDataStatus: EnergyDataBrServerStatus = EnergyDataBrServerStatus.Unknown,
    val snapshotManifestStatus: SnapshotManifestStatus = SnapshotManifestStatus.Unknown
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
    private val repository: EnergyDataRepository,
    private val qwenClient: QwenLocalClient = QwenLocalClient(),
    private val energyDataBrClient: EnergyDataBrClient = EnergyDataBrClient(),
    private val snapshotClient: SnapshotClient = SnapshotClient()
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = EnergyDataRepository(
            verificationDao = EnergyDatabase.getInstance(application).verificationDao()
        ),
        qwenClient = QwenLocalClient(),
        energyDataBrClient = EnergyDataBrClient(),
        snapshotClient = SnapshotClient()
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

    fun openHarnessSheet() {
        _localState.update { it.copy(showHarnessSheet = true) }
        if (_localState.value.qwenServerStatus is QwenServerStatus.Unknown) {
            checkQwenServer()
        }
        if (_localState.value.energyDataStatus is EnergyDataBrServerStatus.Unknown) {
            checkEnergyDataBrServer()
        }
    }

    fun closeHarnessSheet() {
        _localState.update { it.copy(showHarnessSheet = false) }
    }

    fun updateHarnessEndpoint(endpoint: String) {
        _localState.update { it.copy(harnessEndpoint = endpoint) }
    }

    fun updateEnergyDataEndpoint(endpoint: String) {
        _localState.update { it.copy(energyDataEndpoint = endpoint) }
    }

    fun checkQwenServer() {
        val endpoint = _localState.value.harnessEndpoint
        viewModelScope.launch {
            _localState.update { it.copy(qwenServerStatus = QwenServerStatus.Checking) }
            val status = qwenClient.checkHealth(endpoint)
            _localState.update { it.copy(qwenServerStatus = status) }
        }
    }

    fun checkEnergyDataBrServer() {
        val endpoint = _localState.value.energyDataEndpoint
        viewModelScope.launch {
            _localState.update { it.copy(energyDataStatus = EnergyDataBrServerStatus.Checking) }
            val status = energyDataBrClient.checkHealth(endpoint)
            _localState.update { it.copy(energyDataStatus = status) }
        }
    }

    fun checkRemoteSnapshot() {
        viewModelScope.launch {
            _localState.update { it.copy(snapshotManifestStatus = SnapshotManifestStatus.Checking) }
            val status = snapshotClient.fetchManifest()
            _localState.update { it.copy(snapshotManifestStatus = status) }
        }
    }

    private fun runEnergyDataBrIntent(
        prompt: String,
        intent: HarnessIntent,
        modelId: String,
        rawModelOutput: String = "",
        wasDisambiguated: Boolean = false
    ) {
        val apiEndpoint = _localState.value.energyDataEndpoint
        viewModelScope.launch {
            _localState.update { it.copy(isHarnessQuerying = true) }
            val infraType = intent.target.removePrefix("infra_").takeIf { intent.target.startsWith("infra_") }
            val result = when {
                intent.target == "siga" -> energyDataBrClient.fetchSiga(apiEndpoint)
                infraType != null -> energyDataBrClient.fetchInfraGeoJson(apiEndpoint, tipo = infraType)
                else -> energyDataBrClient.fetchStats(apiEndpoint)
            }
            val msgId = System.currentTimeMillis()
            result.fold(
                onSuccess = { payload ->
                    val baseSummary = when {
                        intent.target == "siga" -> energyDataBrClient.formatSigaSummary(payload.rawJson)
                        infraType != null -> energyDataBrClient.formatInfraGeoJsonSummary(payload.rawJson, tipo = infraType)
                        else -> energyDataBrClient.formatStatsSummary(payload.rawJson)
                    }
                    val displayPath = if (infraType != null) "${payload.path}?tipo=$infraType" else payload.path
                    val note = if (wasDisambiguated) " [Sub-alvo ajustado para '${intent.target}'.]" else ""
                    val newMessage = HarnessMessage(
                        id = msgId,
                        userPrompt = prompt,
                        summary = "$baseSummary (HTTP ${payload.httpCode} · ${payload.bodyBytes} B)$note",
                        intent = intent,
                        executed = true,
                        rawModelOutput = rawModelOutput,
                        modelId = modelId,
                        endpoint = "$apiEndpoint$displayPath",
                        latencyMs = payload.latencyMs,
                        evidences = listOf(
                            HarnessEvidence(
                                source = "energy-data-br $displayPath (${payload.bodyBytes} B)",
                                timestampMillis = msgId,
                                sha256 = payload.sha256,
                                confirmationLevel = "API local loopback (HTTP ${payload.httpCode})"
                            )
                        )
                    )
                    _localState.update {
                        it.copy(
                            isHarnessQuerying = false,
                            energyDataStatus = EnergyDataBrServerStatus.Online(
                                latencyMs = payload.latencyMs,
                                sha256 = payload.sha256,
                                summary = baseSummary
                            ),
                            harnessMessages = (listOf(newMessage) + it.harnessMessages).take(20)
                        )
                    }
                },
                onFailure = { err ->
                    val reason = err.localizedMessage ?: err.javaClass.simpleName
                    val failed = HarnessMessage(
                        id = msgId,
                        userPrompt = prompt,
                        summary = "energy-data-br indisponível em $apiEndpoint (${intent.target}).",
                        intent = intent,
                        executed = false,
                        rejectedReason = reason,
                        rawModelOutput = rawModelOutput,
                        modelId = modelId,
                        endpoint = apiEndpoint
                    )
                    _localState.update {
                        it.copy(
                            isHarnessQuerying = false,
                            energyDataStatus = EnergyDataBrServerStatus.Offline(reason),
                            harnessMessages = (listOf(failed) + it.harnessMessages).take(20)
                        )
                    }
                }
            )
        }
    }

    fun submitHarnessPrompt(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty() || _localState.value.isHarnessQuerying) return

        val endpoint = _localState.value.harnessEndpoint
        val currentStatus = _localState.value.qwenServerStatus
        val modelId = (currentStatus as? QwenServerStatus.Online)?.modelId
        val latestState = uiState.value

        // 1. Deterministic Router first (< 1 ms, 100% consistent even when Qwen 0.5B is offline)
        val deterministicIntent = HarnessDeterministicRouter.routeOrNull(cleanPrompt)
        if (deterministicIntent != null) {
            if (deterministicIntent.action == HarnessActionType.QUERY_ENERGY_DATA_BR) {
                runEnergyDataBrIntent(
                    prompt = cleanPrompt,
                    intent = deterministicIntent,
                    modelId = "router-deterministico"
                )
                return
            }
            val startMs = System.currentTimeMillis()
            val execution = executeValidatedIntent(deterministicIntent)
            val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val msgId = System.currentTimeMillis()
            val newMessage = HarnessMessage(
                id = msgId,
                userPrompt = cleanPrompt,
                summary = execution.summary,
                intent = deterministicIntent,
                executed = true,
                rawModelOutput = "",
                modelId = "router-deterministico",
                endpoint = "local://harness",
                latencyMs = latencyMs,
                evidences = execution.evidences
            )
            _localState.update {
                it.copy(
                    harnessMessages = (listOf(newMessage) + it.harnessMessages).take(20)
                )
            }
            return
        }

        val compactContext = buildString {
            append("tab=").append(latestState.activeTab.name.lowercase())
            append(", map=").append(latestState.mapMode.name.lowercase())
            append(", base=").append(latestState.mapBasemap.jsKey)
            append(", oim=").append(latestState.mlShowOpenInfraMap)
            append(", ethanolStatus=").append(latestState.overallEthanolStatus.labelPt)
        }

        viewModelScope.launch {
            _localState.update { it.copy(isHarnessQuerying = true) }
            val result = qwenClient.requestIntent(
                rawEndpoint = endpoint,
                modelId = modelId,
                userPrompt = cleanPrompt,
                compactContext = compactContext
            )
            val msgId = System.currentTimeMillis()
            result.fold(
                onSuccess = { completion ->
                    when (val validation = HarnessIntentValidator.validateRawModelOutput(completion.content)) {
                        is HarnessValidationResult.Valid -> {
                            val (finalIntent, wasDisambiguated) = HarnessIntentValidator.refineStatusIntentForPrompt(
                                intent = validation.intent,
                                userPrompt = cleanPrompt
                            )
                            if (finalIntent.action == HarnessActionType.QUERY_ENERGY_DATA_BR) {
                                _localState.update {
                                    it.copy(
                                        qwenServerStatus = QwenServerStatus.Online(
                                            modelId = completion.modelId,
                                            nCtx = (it.qwenServerStatus as? QwenServerStatus.Online)?.nCtx,
                                            latencyMs = completion.latencyMs
                                        )
                                    )
                                }
                                runEnergyDataBrIntent(
                                    prompt = cleanPrompt,
                                    intent = finalIntent,
                                    modelId = completion.modelId,
                                    rawModelOutput = completion.content,
                                    wasDisambiguated = wasDisambiguated
                                )
                                return@fold
                            }
                            val execution = executeValidatedIntent(finalIntent)
                            val summaryText = if (wasDisambiguated) {
                                "${execution.summary} [Harness ajustou sub-alvo de '${validation.intent.target}' para '${finalIntent.target}' pelas palavras-chave da pergunta.]"
                            } else {
                                execution.summary
                            }
                            val newMessage = HarnessMessage(
                                id = msgId,
                                userPrompt = cleanPrompt,
                                summary = summaryText,
                                intent = finalIntent,
                                executed = true,
                                rawModelOutput = completion.content,
                                modelId = completion.modelId,
                                endpoint = endpoint,
                                latencyMs = completion.latencyMs,
                                evidences = execution.evidences
                            )
                            _localState.update {
                                it.copy(
                                    isHarnessQuerying = false,
                                    qwenServerStatus = QwenServerStatus.Online(
                                        modelId = completion.modelId,
                                        nCtx = (it.qwenServerStatus as? QwenServerStatus.Online)?.nCtx,
                                        latencyMs = completion.latencyMs
                                    ),
                                    harnessMessages = (listOf(newMessage) + it.harnessMessages).take(20)
                                )
                            }
                        }
                        is HarnessValidationResult.Rejected -> {
                            val blocked = HarnessMessage(
                                id = msgId,
                                userPrompt = cleanPrompt,
                                summary = "Resposta recebida do Qwen, mas bloqueada pelo validador do Harness.",
                                executed = false,
                                rejectedReason = validation.reason,
                                rawModelOutput = completion.content,
                                modelId = completion.modelId,
                                endpoint = endpoint,
                                latencyMs = completion.latencyMs
                            )
                            _localState.update {
                                it.copy(
                                    isHarnessQuerying = false,
                                    harnessMessages = (listOf(blocked) + it.harnessMessages).take(20)
                                )
                            }
                        }
                    }
                },
                onFailure = { err ->
                    val failed = HarnessMessage(
                        id = msgId,
                        userPrompt = cleanPrompt,
                        summary = "Não foi possível consultar o Qwen local em $endpoint.",
                        executed = false,
                        rejectedReason = err.localizedMessage ?: err.javaClass.simpleName,
                        endpoint = endpoint
                    )
                    _localState.update {
                        it.copy(
                            isHarnessQuerying = false,
                            qwenServerStatus = QwenServerStatus.Offline(
                                err.localizedMessage ?: "Falha de conexão local."
                            ),
                            harnessMessages = (listOf(failed) + it.harnessMessages).take(20)
                        )
                    }
                }
            )
        }
    }

    private data class HarnessExecutionOutcome(
        val summary: String,
        val evidences: List<HarnessEvidence>
    )

    private fun executeValidatedIntent(intent: HarnessIntent): HarnessExecutionOutcome {
        val current = uiState.value
        val latestEvidence = current.verificationHistory.take(2).map { snap ->
            HarnessEvidence(
                source = "${snap.osmTagHint} (${snap.elementCount} elem.)",
                timestampMillis = snap.checkedAtMillis,
                sha256 = snap.payloadSha256,
                confirmationLevel = snap.sourceClass
            )
        }

        return when (intent.action) {
            HarnessActionType.SWITCH_TAB -> {
                val tab = when (intent.target) {
                    "overview" -> DashboardTab.OVERVIEW
                    "map" -> DashboardTab.MAP
                    "data" -> DashboardTab.DATA
                    else -> DashboardTab.ARCHITECTURE
                }
                selectTab(tab)
                HarnessExecutionOutcome(
                    summary = "Aba alterada para ${intent.target}.",
                    evidences = emptyList()
                )
            }
            HarnessActionType.SET_MAP_MODE -> {
                val mode = when (intent.target) {
                    "schematic" -> MapMode.SCHEMATIC
                    "web_oim" -> MapMode.OPEN_INFRA_MAP
                    else -> MapMode.MAPLIBRE_3_LAYERS
                }
                _localState.update { it.copy(activeTab = DashboardTab.MAP, mapMode = mode) }
                HarnessExecutionOutcome(
                    summary = "Mapa alterado para o modo ${intent.target}.",
                    evidences = emptyList()
                )
            }
            HarnessActionType.SET_BASEMAP -> {
                val requested = when (intent.target) {
                    "satellite" -> MapBasemap.SATELLITE
                    "dark" -> MapBasemap.DARK
                    else -> MapBasemap.MAP
                }
                val basemap = if (intent.enabled == false) MapBasemap.MAP else requested
                _localState.update {
                    it.copy(
                        activeTab = DashboardTab.MAP,
                        mapMode = MapMode.MAPLIBRE_3_LAYERS,
                        mapBasemap = basemap
                    )
                }
                val sourceLabel = when (basemap) {
                    MapBasemap.SATELLITE -> "Esri World Imagery + Boundaries & Places"
                    MapBasemap.DARK -> "Esri World Dark Gray Canvas"
                    MapBasemap.MAP -> "Esri World Topo Map"
                }
                HarnessExecutionOutcome(
                    summary = if (intent.enabled == false) {
                        "${requested.labelPt} desativado; base retornada para ${basemap.labelPt}."
                    } else {
                        "Base cartográfica alterada para ${basemap.labelPt}."
                    },
                    evidences = listOf(
                        HarnessEvidence(
                            source = sourceLabel,
                            timestampMillis = System.currentTimeMillis(),
                            sha256 = null,
                            confirmationLevel = "Visualização de fundo (não é cadastro oficial de dutos)"
                        )
                    )
                )
            }
            HarnessActionType.TOGGLE_LAYER -> {
                _localState.update { s ->
                    when (intent.target) {
                        "openinframap" -> s.copy(mlShowOpenInfraMap = intent.enabled ?: !s.mlShowOpenInfraMap)
                        "energy_data_br" -> s.copy(mlShowEnergyDataBr = intent.enabled ?: !s.mlShowEnergyDataBr)
                        "mex_planning" -> s.copy(mlShowMexPlanning = intent.enabled ?: !s.mlShowMexPlanning)
                        "ethanol" -> s.copy(showEthanolLayer = intent.enabled ?: !s.showEthanolLayer)
                        "power" -> s.copy(showPowerLayer = intent.enabled ?: !s.showPowerLayer)
                        "hubs" -> s.copy(showHubsLayer = intent.enabled ?: !s.showHubsLayer)
                        else -> s
                    }
                }
                HarnessExecutionOutcome(
                    summary = "Camada '${intent.target}' atualizada (${intent.enabled?.let { if (it) "visível" else "oculta" } ?: "alternada"}).",
                    evidences = listOf(
                        HarnessEvidence(
                            source = "OpenInfraMap / catálogo local",
                            timestampMillis = null,
                            sha256 = current.importedMexLayer?.sha256?.takeIf { intent.target == "mex_planning" },
                            confirmationLevel = "Descoberta colaborativa / referência local"
                        )
                    )
                )
            }
            HarnessActionType.FOCUS_HUB -> {
                val hub = current.hubs.first { it.id == intent.target }
                _localState.update {
                    it.copy(
                        activeTab = DashboardTab.MAP,
                        mapMode = MapMode.MAPLIBRE_3_LAYERS,
                        selectedHubId = hub.id,
                        mapFocusRequest = MapFocusRequest(
                            lat = hub.coordinate.lat,
                            lon = hub.coordinate.lon,
                            zoom = 9.5,
                            label = "${hub.name} (${hub.state})",
                            nonce = System.currentTimeMillis()
                        )
                    )
                }
                HarnessExecutionOutcome(
                    summary = "Mapa centralizado em ${hub.name} (${hub.state}). Coordenadas municipais aproximadas.",
                    evidences = listOf(
                        HarnessEvidence(
                            source = "EnergyCatalog (${hub.id}: ${hub.coordinate.lat}, ${hub.coordinate.lon})",
                            timestampMillis = null,
                            sha256 = null,
                            confirmationLevel = "Coordenada municipal aproximada (Pendente)"
                        )
                    )
                )
            }
            HarnessActionType.RUN_OVERPASS_CHECK -> {
                _localState.update { it.copy(activeTab = DashboardTab.DATA) }
                if (intent.target == "all") {
                    runFullOsmAudit()
                    HarnessExecutionOutcome(
                        summary = "Auditoria Overpass completa iniciada na aba Dados.",
                        evidences = latestEvidence
                    )
                } else {
                    val spec = current.overpassSpecs.first { it.id == intent.target }
                    runSingleCheck(spec)
                    HarnessExecutionOutcome(
                        summary = "Consulta Overpass '${spec.osmTagHint}' iniciada na aba Dados.",
                        evidences = latestEvidence
                    )
                }
            }
            HarnessActionType.KNOWLEDGE_QUERY -> {
                val ethCount = current.latestBySpec["osm_ethanol_br"]?.elementCount
                val logumCount = current.latestBySpec["osm_operator_logum"]?.elementCount
                val alcCount = current.latestBySpec["osm_description_alcoolduto"]?.elementCount
                val report = when (intent.target) {
                    "iso_global_warm" -> HarnessKnowledgeBase.buildIsoGlobalWarmReport()
                    "four_pipelines" -> HarnessKnowledgeBase.buildFourPipelinesReport(
                        ethanolOsmCount = ethCount,
                        logumOsmCount = logumCount,
                        alcooldutoOsmCount = alcCount
                    )
                    else -> HarnessKnowledgeBase.buildIntegratedReposReport()
                }
                HarnessExecutionOutcome(summary = report.summary, evidences = report.evidences)
            }
            HarnessActionType.STATUS_REPORT -> {
                val ethCount = current.latestBySpec["osm_ethanol_br"]?.elementCount
                val logumCount = current.latestBySpec["osm_operator_logum"]?.elementCount
                val alcCount = current.latestBySpec["osm_description_alcoolduto"]?.elementCount
                when (intent.target) {
                    "matrix" -> {
                        HarnessExecutionOutcome(
                            summary = "Matriz elétrica (BEN 2025, base 2024): ${EnergyCatalog.RENEWABLE_SHARE_LABEL} renovável, ${EnergyCatalog.OIEE_TOTAL_LABEL}, eólica+solar ${EnergyCatalog.WIND_SOLAR_COMBINED_LABEL}.",
                            evidences = listOf(
                                HarnessEvidence(
                                    source = EnergyCatalog.SOURCE_BEN_LABEL,
                                    timestampMillis = null,
                                    sha256 = null,
                                    confirmationLevel = "Resumo público oficial (sem feed ao vivo)"
                                )
                            )
                        )
                    }
                    else -> {
                        HarnessExecutionOutcome(
                            summary = "Etanodutos: status ${current.overallEthanolStatus.labelPt}. " +
                                "Última auditoria local → substance=ethanol: ${ethCount ?: "não medido"}, " +
                                "operator~Logum: ${logumCount ?: "não medido"}, " +
                                "description~Alcoolduto: ${alcCount ?: "não medido"}. " +
                                "Registros OSM são descoberta colaborativa, não confirmação oficial.",
                            evidences = latestEvidence.ifEmpty {
                                listOf(
                                    HarnessEvidence(
                                        source = "Nenhuma consulta Overpass em cache ainda",
                                        timestampMillis = null,
                                        sha256 = null,
                                        confirmationLevel = "Pendente"
                                    )
                                )
                            }
                        )
                    }
                }
            }
            HarnessActionType.QUERY_ENERGY_DATA_BR -> {
                HarnessExecutionOutcome(
                    summary = "Consulta HTTP loopback para energy-data-br (${intent.target}) em andamento.",
                    evidences = emptyList()
                )
            }
        }
    }
}
