package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.cloud.AuthScreen
import com.example.cloud.CloudSessionRepository
import com.example.cloud.attemptAutoSignIn
import com.example.cloud.performGoogleSignIn
import com.example.cloud.signOutGoogle
import com.example.dashboard.DashboardTab
import com.example.dashboard.DashboardViewModel
import com.example.dashboard.ui.screens.ArchitectureScreen
import com.example.dashboard.ui.screens.InfraMapScreen
import com.example.dashboard.ui.screens.OverviewScreen
import com.example.dashboard.ui.screens.PipelinesDataScreen
import com.example.energy_data_br.local.EnergyDatabase
import com.example.energy_data_br.repository.EnergyDataRepository
import com.example.harness.data.AuditReceiptExporter
import com.example.harness.data.GlobalWarmEngine
import com.example.harness.data.GlobalWarmInput
import com.example.harness.data.GlobalWarmSnapshot
import com.example.harness.model.QwenServerStatus
import com.example.harness.ui.GlobalWarmSheet
import com.example.harness.ui.HarnessAssistantSheet
import com.example.telemetry.TelemetryAnalyzer
import com.example.telemetry.TelemetryExporter
import com.example.telemetry.TelemetryRepository
import com.example.telemetry.ui.TelemetrySheet
import com.example.ui.theme.MatrizBrTheme
import com.example.ui.theme.StatusVerifiedGreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MatrizBrTheme {
                MatrizBrAuthGate()
            }
        }
    }
}

@Composable
private fun MatrizBrAuthGate() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentUser by remember { mutableStateOf<FirebaseUser?>(runCatching { Firebase.auth.currentUser }.getOrNull()) }
    var isCheckingAuth by remember { mutableStateOf(currentUser == null) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val auth = runCatching { Firebase.auth }.getOrNull() ?: return@DisposableEffect onDispose {}
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (currentUser == null) {
            attemptAutoSignIn(context)?.let { user ->
                currentUser = user
            }
        }
        isCheckingAuth = false
    }

    when {
        isCheckingAuth -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        currentUser == null -> {
            AuthScreen(
                isLoading = isSigningIn,
                errorMessage = authError,
                onGoogleSignInClick = {
                    if (isSigningIn) return@AuthScreen
                    authError = null
                    isSigningIn = true
                    scope.launch {
                        performGoogleSignIn(context)
                            .onSuccess { user ->
                                currentUser = user
                            }
                            .onFailure { err ->
                                authError = err.localizedMessage ?: "Falha ao autenticar com Google."
                            }
                        isSigningIn = false
                    }
                }
            )
        }
        else -> {
            val activeUser = currentUser!!
            key(activeUser.uid) {
                val app = context.applicationContext as Application
                val factory = remember(activeUser.uid) {
                    viewModelFactory {
                        initializer {
                            val db = EnergyDatabase.getInstance(app)
                            DashboardViewModel(
                                application = app,
                                repository = EnergyDataRepository(verificationDao = db.verificationDao()),
                                telemetryRepository = TelemetryRepository(
                                    telemetryDao = db.telemetryDao(),
                                    context = app
                                ),
                                cloudSessionStore = CloudSessionRepository(app)
                            )
                        }
                    }
                }
                val vm: DashboardViewModel = viewModel(key = activeUser.uid, factory = factory)
                MatrizBrApp(
                    viewModel = vm,
                    userEmail = activeUser.email,
                    onSignOut = {
                        scope.launch {
                            signOutGoogle(context)
                            currentUser = null
                        }
                    }
                )
            }
        }
    }
}

private data class NavDestination(
    val tab: DashboardTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navDestinations = listOf(
    NavDestination(DashboardTab.OVERVIEW, R.string.nav_overview, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_overview"),
    NavDestination(DashboardTab.MAP, R.string.nav_map, Icons.Filled.Map, Icons.Outlined.Map, "nav_map"),
    NavDestination(DashboardTab.DATA, R.string.nav_pipelines, Icons.Filled.Storage, Icons.Outlined.Storage, "nav_data"),
    NavDestination(DashboardTab.ARCHITECTURE, R.string.nav_architecture, Icons.Filled.AccountTree, Icons.Outlined.AccountTree, "nav_arch")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatrizBrApp(
    viewModel: DashboardViewModel,
    userEmail: String? = null,
    onSignOut: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showGlobalWarmSheet by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val copyReceiptToClipboard: (GlobalWarmSnapshot) -> Unit = { snapshot ->
        val (json, digest) = AuditReceiptExporter.buildReceiptJson(
            snapshot = snapshot,
            overpassEvidences = state.verificationHistory,
            overallEthanolStatus = state.overallEthanolStatus.labelPt
        )
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Matriz BR Audit Receipt", json))
        viewModel.notifyMessage("Recibo SHA-256 copiado (${digest.take(12)}…)")
    }

    val copyTelemetryReport: () -> Unit = {
        val summary = TelemetryAnalyzer.summarize(state.telemetryEvents)
        val (json, digest) = TelemetryExporter.buildReportJson(
            optInEnabled = state.telemetryOptInEnabled,
            summary = summary,
            events = state.telemetryEvents,
            downloadsStatus = state.githubDownloadsStatus
        )
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Matriz BR UX Telemetry", json))
        viewModel.notifyMessage("Relatório UX copiado (SHA-256 ${digest.take(12)}…)")
    }

    LaunchedEffect(state.statusBannerMessage) {
        val message = state.statusBannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissBanner()
    }

    if (state.activeTab != DashboardTab.OVERVIEW) {
        BackHandler {
            viewModel.selectTab(DashboardTab.OVERVIEW)
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("Sobre & Privacidade") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Matriz BR v1.1 · Visualizador da matriz energética e auditoria cartográfica.",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Conta e sessão: Google Sign-In (Credential Manager) salva aba ativa, camadas, polo focado, checklist e opt-in de telemetria no Cloud Firestore, isolados estritamente pelo seu UID.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Telemetria e downloads: coleta UX é opt-in (desligada por padrão) e pode ser apagada a qualquer momento. Contadores de download vêm da API pública do GitHub Releases (scoobiii/EnergiaGW).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Fontes e licença: EPE · BEN 2025 (ano-base 2024); OpenStreetMap / Overpass / OpenInfraMap sob ODbL 1.0 © OpenStreetMap contributors (descoberta colaborativa, não oficial). Cache Overpass fica local em Room.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                if (state.verificationHistory.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            viewModel.clearVerificationCache()
                            showAboutDialog = false
                        }
                    ) {
                        Text("Limpar cache")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAboutDialog = false },
                    modifier = Modifier.testTag("about_dialog_close_btn")
                ) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showGlobalWarmSheet) {
        GlobalWarmSheet(
            auditCount = state.verificationHistory.size,
            ethanolStatusLabel = state.overallEthanolStatus.labelPt,
            onDismiss = { showGlobalWarmSheet = false },
            onCopyReceipt = copyReceiptToClipboard
        )
    }

    if (state.showTelemetrySheet) {
        TelemetrySheet(
            optInEnabled = state.telemetryOptInEnabled,
            events = state.telemetryEvents,
            downloadsStatus = state.githubDownloadsStatus,
            cloudSyncStatus = state.cloudSyncStatus,
            userEmail = userEmail,
            onToggleOptIn = viewModel::setTelemetryOptIn,
            onFetchDownloads = viewModel::refreshGitHubDownloads,
            onCopyReportJson = copyTelemetryReport,
            onClearTelemetry = viewModel::clearTelemetryData,
            onDismiss = viewModel::closeTelemetrySheet
        )
    }

    if (state.showHarnessSheet) {
        HarnessAssistantSheet(
            endpoint = state.harnessEndpoint,
            serverStatus = state.qwenServerStatus,
            isQuerying = state.isHarnessQuerying,
            messages = state.harnessMessages,
            onDismiss = viewModel::closeHarnessSheet,
            onEndpointChange = viewModel::updateHarnessEndpoint,
            onCheckConnection = viewModel::checkQwenServer,
            onSubmitPrompt = viewModel::submitHarnessPrompt,
            onOpenGlobalWarm = {
                viewModel.closeHarnessSheet()
                showGlobalWarmSheet = true
            },
            onCopyReceipt = {
                copyReceiptToClipboard(GlobalWarmEngine.evaluate(GlobalWarmInput()))
            },
            energyDataEndpoint = state.energyDataEndpoint,
            energyDataStatus = state.energyDataStatus,
            onCheckEnergyData = viewModel::checkEnergyDataBrServer
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (state.activeTab) {
                                DashboardTab.OVERVIEW -> stringResource(R.string.app_name)
                                DashboardTab.MAP -> "OpenInfraMap & Camadas"
                                DashboardTab.DATA -> "energy-data-br · Auditoria"
                                DashboardTab.ARCHITECTURE -> stringResource(R.string.nav_architecture)
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = viewModel::openTelemetrySheet,
                            modifier = Modifier.testTag("telemetry_top_btn")
                        ) {
                            if (state.telemetryOptInEnabled) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = StatusVerifiedGreen,
                                            modifier = Modifier.size(9.dp)
                                        )
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Insights,
                                        contentDescription = "Telemetria UX e Downloads (opt-in ativo)"
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Insights,
                                    contentDescription = "Telemetria UX e Downloads"
                                )
                            }
                        }
                        IconButton(
                            onClick = { showGlobalWarmSheet = true },
                            modifier = Modifier.testTag("global_warm_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Thermostat,
                                contentDescription = "Abrir simulador ISO Global Warm 45 °C"
                            )
                        }
                        IconButton(
                            onClick = viewModel::openHarnessSheet,
                            modifier = Modifier.testTag("harness_top_btn")
                        ) {
                            if (state.qwenServerStatus is QwenServerStatus.Online) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = StatusVerifiedGreen,
                                            modifier = Modifier.size(9.dp)
                                        )
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Memory,
                                        contentDescription = "Abrir Harness Qwen local (online)"
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Memory,
                                    contentDescription = "Abrir Harness Qwen local"
                                )
                            }
                        }
                        IconButton(
                            onClick = { showAboutDialog = true },
                            modifier = Modifier.testTag("about_privacy_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "Sobre e política de privacidade"
                            )
                        }
                        IconButton(
                            onClick = { showAccountMenu = true },
                            modifier = Modifier.testTag("account_menu_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = "Conta Google e sair"
                            )
                        }
                        DropdownMenu(
                            expanded = showAccountMenu,
                            onDismissRequest = { showAccountMenu = false }
                        ) {
                            if (!userEmail.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text(userEmail, style = MaterialTheme.typography.labelMedium) },
                                    onClick = { showAccountMenu = false },
                                    enabled = false
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Sair da conta") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                                onClick = {
                                    showAccountMenu = false
                                    onSignOut()
                                },
                                modifier = Modifier.testTag("sign_out_menu_item")
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = state.activeTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Crossfade(
                    targetState = state.activeTab,
                    label = "tab_crossfade",
                    modifier = Modifier.weight(1f)
                ) { tab ->
                    when (tab) {
                        DashboardTab.OVERVIEW -> OverviewScreen(
                            state = state,
                            onOpenMap = { viewModel.selectTab(DashboardTab.MAP) },
                            onOpenDataAudit = { viewModel.selectTab(DashboardTab.DATA) },
                            onOpenArchitecture = { viewModel.selectTab(DashboardTab.ARCHITECTURE) },
                            onSelectSource = viewModel::selectSource
                        )
                        DashboardTab.MAP -> InfraMapScreen(
                            state = state,
                            onMapModeChange = viewModel::setMapMode,
                            onMapBasemapChange = viewModel::setMapBasemap,
                            onToggleEthanol = viewModel::toggleEthanolLayer,
                            onTogglePower = viewModel::togglePowerLayer,
                            onToggleHubs = viewModel::toggleHubsLayer,
                            onToggleMlOpenInfraMap = viewModel::toggleMlOpenInfraMap,
                            onToggleMlEnergyDataBr = viewModel::toggleMlEnergyDataBr,
                            onToggleMlMexPlanning = viewModel::toggleMlMexPlanning,
                            onImportMexGeoJson = viewModel::importMexGeoJson,
                            onClearMexLayer = viewModel::clearImportedMexLayer,
                            onBuildExportGeoJson = viewModel::buildExportGeoJson,
                            onNotify = viewModel::notifyMessage,
                            onSelectHub = viewModel::selectHub,
                            onSelectOimLayer = viewModel::selectOimLayer,
                            onOpenDataAudit = { viewModel.selectTab(DashboardTab.DATA) }
                        )
                        DashboardTab.DATA -> PipelinesDataScreen(
                            state = state,
                            onRunCheck = viewModel::runSingleCheck,
                            onRunAll = viewModel::runFullOsmAudit,
                            onClearHistory = viewModel::clearVerificationCache,
                            onCheckSnapshot = viewModel::checkRemoteSnapshot,
                            onSelectBdgdQuery = viewModel::selectAneelBdgdQuery,
                            onFetchBdgd = { viewModel.fetchAneelBdgd(it) },
                            onSelectBdgdSource = viewModel::selectAneelCkanSource
                        )
                        DashboardTab.ARCHITECTURE -> ArchitectureScreen(
                            state = state,
                            onToggleChecklist = viewModel::toggleChecklistItem,
                            onOpenTelemetry = viewModel::openTelemetrySheet
                        )
                    }
                }
            }
        }
    }
}
