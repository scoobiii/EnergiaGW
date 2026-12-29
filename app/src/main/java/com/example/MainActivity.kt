package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dashboard.DashboardTab
import com.example.dashboard.DashboardViewModel
import com.example.dashboard.ui.screens.ArchitectureScreen
import com.example.dashboard.ui.screens.InfraMapScreen
import com.example.dashboard.ui.screens.OverviewScreen
import com.example.dashboard.ui.screens.PipelinesDataScreen
import com.example.ui.theme.MatrizBrTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MatrizBrTheme {
                MatrizBrApp(viewModel = viewModel)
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
private fun MatrizBrApp(viewModel: DashboardViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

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
                            onToggleEthanol = viewModel::toggleEthanolLayer,
                            onTogglePower = viewModel::togglePowerLayer,
                            onToggleHubs = viewModel::toggleHubsLayer,
                            onToggleMlOpenInfraMap = viewModel::toggleMlOpenInfraMap,
                            onToggleMlEnergyDataBr = viewModel::toggleMlEnergyDataBr,
                            onToggleMlMexPlanning = viewModel::toggleMlMexPlanning,
                            onSelectHub = viewModel::selectHub,
                            onSelectOimLayer = viewModel::selectOimLayer
                        )
                        DashboardTab.DATA -> PipelinesDataScreen(
                            state = state,
                            onRunCheck = viewModel::runSingleCheck,
                            onRunAll = viewModel::runFullOsmAudit,
                            onClearHistory = viewModel::clearVerificationCache
                        )
                        DashboardTab.ARCHITECTURE -> ArchitectureScreen(
                            state = state,
                            onToggleChecklist = viewModel::toggleChecklistItem
                        )
                    }
                }
            }
        }
    }
}
