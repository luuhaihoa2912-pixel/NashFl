package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.NashFlagViewModel
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GameTunerScreen
import com.example.ui.screens.GuardianSystemScreen
import com.example.ui.theme.NashFlagTheme

private enum class NashRoute(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "Tong Quan", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    TUNER("tuner", "Free Fire", Icons.Filled.Tune, Icons.Outlined.Tune),
    GUARDIAN("guardian", "Bao Ve", Icons.Filled.Shield, Icons.Outlined.Shield)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: NashFlagViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            NashFlagTheme(darkTheme = state.config.darkThemeEnabled) {
                NashFlagApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun NashFlagApp(viewModel: NashFlagViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NashRoute.DASHBOARD.route
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val requestNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    val ensureNotificationAndApply: () -> Unit = {
        requestNotificationPermissionIfNeeded()
        viewModel.applySmartOptimization()
    }

    val ensureNotificationAndToggleAutoActivate: (Boolean) -> Unit = { enabled ->
        if (enabled) requestNotificationPermissionIfNeeded()
        viewModel.toggleAutoActivateOnLaunch(enabled)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        NashRoute.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(NashRoute.DASHBOARD.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.route}"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                        NashRoute.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(NashRoute.DASHBOARD.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("rail_${dest.route}"),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = NashRoute.DASHBOARD.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                    ) {
                        composable(NashRoute.DASHBOARD.route) {
                            DashboardScreen(
                                state = state,
                                onRequestShizuku = viewModel::requestShizukuAuthorization,
                                onOpenShizuku = viewModel::openShizukuApp,
                                onRefreshStatus = viewModel::refreshAllStatus,
                                onApplyOptimization = ensureNotificationAndApply,
                                onRestoreDefaults = { viewModel.restoreDefaults() },
                                onApplyAndLaunchGame = { pkg ->
                                    requestNotificationPermissionIfNeeded()
                                    viewModel.applyAndRelaunchGame(pkg)
                                },
                                onToggleAutoActivate = ensureNotificationAndToggleAutoActivate,
                                onHealDisplayScale = viewModel::healExternalDisplayScale,
                                onSelectProfile = viewModel::selectInspectedProfile,
                                onApplyProfilePreset = viewModel::applyProfilePreset,
                                onToggleTheme = {
                                    viewModel.updateConfig { it.copy(darkThemeEnabled = !it.darkThemeEnabled) }
                                }
                            )
                        }
                        composable(NashRoute.TUNER.route) {
                            GameTunerScreen(
                                state = state,
                                onToggleGamePackage = viewModel::toggleGamePackage,
                                onUpdateDownscale = viewModel::updateDownscaleFactor,
                                onToggleMinecraftBlur = viewModel::toggleMinecraftPixelMode,
                                onToggleForceGameDriver = { enabled ->
                                    viewModel.updateConfig { it.copy(forceGameDriverEnabled = enabled) }
                                },
                                onToggleSmoothRotation = { enabled ->
                                    viewModel.updateConfig { it.copy(smoothRotationEnabled = enabled) }
                                },
                                onToggleLockLandscape = { enabled ->
                                    viewModel.updateConfig { it.copy(lockLandscapeRotation = enabled) }
                                },
                                onToggleGameMode = { enabled ->
                                    viewModel.updateConfig { it.copy(gameModePerformanceEnabled = enabled) }
                                },
                                onToggleBackgroundTrim = { enabled ->
                                    viewModel.updateConfig { it.copy(backgroundTrimEnabled = enabled) }
                                },
                                onSelectTargetFps = { fps ->
                                    viewModel.updateConfig { it.copy(targetFps = fps) }
                                },
                                onVerifyLiveConfigs = { viewModel.verifyLiveGameConfigs(silent = false) },
                                onApplyOptimization = ensureNotificationAndApply
                            )
                        }
                        composable(NashRoute.GUARDIAN.route) {
                            GuardianSystemScreen(
                                state = state,
                                onToggleAutoActivate = ensureNotificationAndToggleAutoActivate,
                                onToggleAutoRestore = { enabled ->
                                    viewModel.updateConfig { it.copy(autoRestoreOnExit = enabled) }
                                },
                                onToggleSmartThermal = { enabled ->
                                    viewModel.updateConfig { it.copy(smartThermalGuardEnabled = enabled) }
                                },
                                onUpdateThermalLimit = { limit ->
                                    viewModel.updateConfig { it.copy(thermalLimitCelsius = limit) }
                                },
                                onOpenUsageAccess = viewModel::openUsageAccessSettings
                            )
                        }
                    }
                }
            }
        }
    }
}
