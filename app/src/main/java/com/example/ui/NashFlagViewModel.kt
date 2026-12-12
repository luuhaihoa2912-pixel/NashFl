package com.example.ui

import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceProfileRepository
import com.example.data.NashPreferencesStore
import com.example.model.CommandLogEntry
import com.example.model.DeviceProfile
import com.example.model.GameOverlayLiveStatus
import com.example.model.GuardianRuntimeState
import com.example.model.InstalledGameStatus
import com.example.model.NativeTelemetrySnapshot
import com.example.model.OptimizationConfig
import com.example.model.PythonAnalysisResult
import com.example.model.ShizukuConnectionState
import com.example.nativebridge.NativeTelemetryBridge
import com.example.optimizer.FreeFireOptimizerEngine
import com.example.pythonbridge.PythonAnalyzerBridge
import com.example.service.NashGuardianService
import com.example.shizuku.ShizukuBridgeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NashUiState(
    val telemetry: NativeTelemetrySnapshot = NativeTelemetrySnapshot(),
    val detectedProfile: DeviceProfile? = null,
    val inspectedProfile: DeviceProfile? = null,
    val vivoProfiles: List<DeviceProfile> = emptyList(),
    val analysis: PythonAnalysisResult = PythonAnalysisResult(),
    val config: OptimizationConfig = OptimizationConfig(),
    val installedGames: List<InstalledGameStatus> = emptyList(),
    val liveGameOverlayStatuses: List<GameOverlayLiveStatus> = emptyList(),
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_RUNNING,
    val shizukuVersionLabel: String = "Dang kiem tra",
    val isOptimizationActive: Boolean = false,
    val guardianRuntimeState: GuardianRuntimeState = GuardianRuntimeState.IDLE,
    val isApplying: Boolean = false,
    val statusMessage: String? = null,
    val logs: List<CommandLogEntry> = emptyList(),
    val hasUsageStatsAccess: Boolean = false,
    val nativeWidth: Int = 720,
    val nativeHeight: Int = 1612
)

class NashFlagViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val profileRepo = DeviceProfileRepository(appContext)
    private val prefsStore = NashPreferencesStore(appContext)
    val shizukuManager = ShizukuBridgeManager(appContext)
    private val optimizer = FreeFireOptimizerEngine(appContext, shizukuManager, prefsStore)

    private val _uiState = MutableStateFlow(NashUiState())
    val uiState: StateFlow<NashUiState> = _uiState.asStateFlow()

    private var analysisJob: Job? = null

    init {
        shizukuManager.register()
        loadInitialStaticData()
        observeFlows()
        startTelemetryPolling()
    }

    private fun loadInitialStaticData() {
        viewModelScope.launch(Dispatchers.IO) {
            val profiles = profileRepo.loadProfiles()
            val (w, h) = profileRepo.readPhysicalDisplaySize()
            val initialTelemetry = NativeTelemetryBridge.readSnapshot(appContext)
            val detected = profileRepo.detectCurrentDeviceProfile(profiles, initialTelemetry)
            val games = profileRepo.queryInstalledFreeFireGames()
            val usageAccess = checkUsageStatsAccess()
            PythonAnalyzerBridge.ensureStarted(appContext)

            _uiState.update {
                it.copy(
                    vivoProfiles = profiles,
                    telemetry = initialTelemetry,
                    detectedProfile = detected,
                    inspectedProfile = detected,
                    installedGames = games,
                    hasUsageStatsAccess = usageAccess,
                    nativeWidth = w,
                    nativeHeight = h
                )
            }
        }
    }

    private fun observeFlows() {
        viewModelScope.launch {
            combine(
                prefsStore.configFlow,
                prefsStore.isOptimizationActiveFlow,
                shizukuManager.state,
                shizukuManager.shizukuVersionLabel
            ) { config, active, shizukuState, shizukuVer ->
                Quad(config, active, shizukuState, shizukuVer)
            }.collect { (config, active, shizukuState, shizukuVer) ->
                val guardianState = when {
                    active -> GuardianRuntimeState.ACTIVE_SESSION
                    config.autoActivateOnGameLaunch -> GuardianRuntimeState.STANDBY_WATCHING
                    else -> GuardianRuntimeState.IDLE
                }
                _uiState.update { state ->
                    state.copy(
                        config = config,
                        isOptimizationActive = active,
                        guardianRuntimeState = guardianState,
                        shizukuState = shizukuState,
                        shizukuVersionLabel = shizukuVer
                    )
                }
                refreshPythonAnalysis()
                if (shizukuState == ShizukuConnectionState.READY && _uiState.value.liveGameOverlayStatuses.isEmpty()) {
                    verifyLiveGameConfigs(silent = true)
                }
            }
        }
    }

    private fun startTelemetryPolling() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val snapshot = NativeTelemetryBridge.readSnapshot(appContext)
                val profile = _uiState.value.detectedProfile
                    ?: profileRepo.detectCurrentDeviceProfile(_uiState.value.vivoProfiles, snapshot)
                val currentState = _uiState.value
                val analysis = PythonAnalyzerBridge.analyzeHeadroom(
                    context = appContext,
                    profile = profile,
                    telemetry = snapshot,
                    downscaleFactor = currentState.config.downscaleFactor,
                    screenWidth = currentState.nativeWidth,
                    screenHeight = currentState.nativeHeight
                )
                _uiState.update {
                    it.copy(
                        telemetry = snapshot,
                        detectedProfile = profile,
                        inspectedProfile = it.inspectedProfile ?: profile,
                        analysis = analysis
                    )
                }
                delay(1800L)
            }
        }
    }

    private fun refreshPythonAnalysis() {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch(Dispatchers.IO) {
            delay(80L)
            val state = _uiState.value
            val profile = state.detectedProfile ?: return@launch
            val analysis = PythonAnalyzerBridge.analyzeHeadroom(
                context = appContext,
                profile = profile,
                telemetry = state.telemetry,
                downscaleFactor = state.config.downscaleFactor,
                screenWidth = state.nativeWidth,
                screenHeight = state.nativeHeight
            )
            _uiState.update { it.copy(analysis = analysis) }
        }
    }

    fun requestShizukuAuthorization() {
        shizukuManager.refreshStatus(autoPrompt = false)
        shizukuManager.requestShizukuPermission()
    }

    fun openShizukuApp() {
        if (!shizukuManager.openShizukuApp()) {
            _uiState.update { it.copy(statusMessage = "Khong tim thay ung dung Shizuku tren may.") }
        }
    }

    fun refreshAllStatus() {
        shizukuManager.refreshStatus(autoPrompt = false)
        viewModelScope.launch(Dispatchers.IO) {
            val games = profileRepo.queryInstalledFreeFireGames()
            val usageAccess = checkUsageStatsAccess()
            _uiState.update { it.copy(installedGames = games, hasUsageStatsAccess = usageAccess) }
            if (_uiState.value.shizukuState == ShizukuConnectionState.READY) {
                val live = optimizer.queryLiveGameOverlayStatuses()
                _uiState.update { it.copy(liveGameOverlayStatuses = live) }
            }
        }
    }

    fun selectInspectedProfile(profile: DeviceProfile) {
        _uiState.update { it.copy(inspectedProfile = profile) }
    }

    fun applyProfilePreset(profile: DeviceProfile) {
        val current = _uiState.value.config
        val updated = current.copy(
            downscaleFactor = if (current.minecraftPixelBlurMode) profile.minecraftBlurDownscale else profile.recommendedDownscale,
            targetFps = profile.recommendedFps,
            thermalLimitCelsius = profile.thermalGuardCelsius
        )
        saveConfig(updated)
        _uiState.update {
            it.copy(
                inspectedProfile = profile,
                statusMessage = "Da nap cau hinh khuyen nghi cho ${profile.displayName}"
            )
        }
    }

    fun updateDownscaleFactor(value: Float) {
        val clamped = value.coerceIn(0.35f, 1.0f)
        val current = _uiState.value.config
        saveConfig(current.copy(downscaleFactor = clamped, minecraftPixelBlurMode = clamped <= 0.55f))
    }

    fun toggleMinecraftPixelMode(enabled: Boolean) {
        val current = _uiState.value.config
        val profile = _uiState.value.detectedProfile
        val targetScale = if (enabled) {
            profile?.minecraftBlurDownscale ?: 0.45f
        } else {
            profile?.recommendedDownscale ?: 0.65f
        }
        saveConfig(current.copy(minecraftPixelBlurMode = enabled, downscaleFactor = targetScale))
    }

    fun toggleAutoActivateOnLaunch(enabled: Boolean) {
        val updated = _uiState.value.config.copy(autoActivateOnGameLaunch = enabled)
        saveConfig(updated)
        viewModelScope.launch {
            if (enabled) {
                if (shizukuManager.state.value == ShizukuConnectionState.READY) {
                    val stageLogs = withContext(Dispatchers.IO) {
                        optimizer.preStagePerAppGameRules(updated)
                    }
                    val live = withContext(Dispatchers.IO) {
                        optimizer.queryLiveGameOverlayStatuses()
                    }
                    _uiState.update {
                        it.copy(
                            logs = (stageLogs + it.logs).take(60),
                            liveGameOverlayStatuses = live,
                            statusMessage = "Da bat Tu Kich Hoat Khi Vao Free Fire (Watchdog san sang)."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(statusMessage = "Da bat Tu Kich Hoat; hay cap quyen Shizuku de Watchdog tu chay khi mo game.")
                    }
                }
                startGuardianServiceIfNeeded(updated, _uiState.value.isOptimizationActive)
            } else {
                if (!_uiState.value.isOptimizationActive) {
                    stopGuardianService()
                }
                _uiState.update { it.copy(statusMessage = "Da tat che do Tu Kich Hoat Khi Vao Game.") }
            }
        }
    }

    fun toggleGamePackage(pkg: String) {
        val current = _uiState.value.config
        val nextSet = current.selectedPackages.toMutableSet()
        if (pkg in nextSet) {
            if (nextSet.size > 1) nextSet.remove(pkg)
        } else {
            nextSet.add(pkg)
        }
        saveConfig(current.copy(selectedPackages = nextSet))
    }

    fun updateConfig(transform: (OptimizationConfig) -> OptimizationConfig) {
        saveConfig(transform(_uiState.value.config))
    }

    private fun saveConfig(config: OptimizationConfig) {
        viewModelScope.launch {
            prefsStore.saveConfig(config)
        }
    }

    fun applySmartOptimization() {
        val state = _uiState.value
        val profile = state.detectedProfile ?: return
        viewModelScope.launch {
            if (!ensureShizukuReadyOrNotify()) return@launch

            _uiState.update { it.copy(isApplying = true, statusMessage = null) }
            val currentState = _uiState.value
            val newLogs = withContext(Dispatchers.IO) {
                optimizer.applyOptimization(currentState.config, profile, currentState.analysis)
            }
            val live = withContext(Dispatchers.IO) {
                optimizer.queryLiveGameOverlayStatuses()
            }
            startGuardianServiceIfNeeded(currentState.config, isActiveOptimization = true)
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    liveGameOverlayStatuses = live,
                    statusMessage = "Da ap dung lam mo chi trong Free Fire & Game Driver (${currentState.analysis.strategyCode})."
                )
            }
        }
    }

    fun applyAndRelaunchGame(packageName: String) {
        val state = _uiState.value
        val profile = state.detectedProfile ?: return
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            _uiState.update { it.copy(statusMessage = "Goi $packageName chua duoc cai dat tren may.") }
            return
        }

        viewModelScope.launch {
            if (!ensureShizukuReadyOrNotify()) return@launch

            _uiState.update { it.copy(isApplying = true, statusMessage = null) }
            val currentState = _uiState.value
            val newLogs = withContext(Dispatchers.IO) {
                val applyLogs = optimizer.applyOptimization(currentState.config, profile, currentState.analysis)
                val stopLog = optimizer.forceStopForFreshSurface(packageName)
                delay(350L)
                listOf(stopLog) + applyLogs
            }
            val live = withContext(Dispatchers.IO) {
                optimizer.queryLiveGameOverlayStatuses()
            }
            startGuardianServiceIfNeeded(currentState.config, isActiveOptimization = true)
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    liveGameOverlayStatuses = live,
                    statusMessage = "Dang mo lai $packageName voi lop lam mo pixel moi."
                )
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
        }
    }

    fun healExternalDisplayScale() {
        viewModelScope.launch {
            if (!ensureShizukuReadyOrNotify()) return@launch
            _uiState.update { it.copy(isApplying = true) }
            val newLogs = withContext(Dispatchers.IO) {
                optimizer.healGlobalWmOverridesExplicit()
            }
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    statusMessage = "Da khoi phuc wm size & wm density ve man hinh vat ly goc."
                )
            }
        }
    }

    fun verifyLiveGameConfigs(silent: Boolean = false) {
        viewModelScope.launch {
            if (_uiState.value.shizukuState != ShizukuConnectionState.READY) {
                if (!silent) {
                    _uiState.update { it.copy(statusMessage = "Can quyen Shizuku de doc trang thai Game Overlay.") }
                }
                return@launch
            }
            val live = withContext(Dispatchers.IO) {
                optimizer.queryLiveGameOverlayStatuses()
            }
            _uiState.update {
                it.copy(
                    liveGameOverlayStatuses = live,
                    statusMessage = if (silent) it.statusMessage else "Da cap nhat trang thai Game Overlay & Game Driver thuc te."
                )
            }
        }
    }

    fun restoreDefaults(reason: String = "Khoi phuc thu cong") {
        viewModelScope.launch {
            if (!ensureShizukuReadyOrNotify()) return@launch

            _uiState.update { it.copy(isApplying = true) }
            val keepWatchdog = _uiState.value.config.autoActivateOnGameLaunch
            val newLogs = withContext(Dispatchers.IO) {
                optimizer.restoreDefaults(reason, keepStandbyWatchdog = keepWatchdog)
            }
            val live = withContext(Dispatchers.IO) {
                optimizer.queryLiveGameOverlayStatuses()
            }
            if (!keepWatchdog) {
                stopGuardianService()
            }
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    liveGameOverlayStatuses = live,
                    statusMessage = "Da khoi phuc toan bo thong so man hinh, driver va nhiet ve mac dinh."
                )
            }
        }
    }

    private suspend fun ensureShizukuReadyOrNotify(): Boolean {
        val st = _uiState.value.shizukuState
        if (st == ShizukuConnectionState.READY) return true
        if (st == ShizukuConnectionState.CONNECTED_UNBOUND) {
            val ready = shizukuManager.awaitReady(2500L)
            if (ready) return true
            _uiState.update { it.copy(statusMessage = "Dang ket noi Shizuku UserService, vui long thu lai sau 1 giay.") }
            return false
        }
        shizukuManager.requestShizukuPermission()
        _uiState.update { it.copy(statusMessage = "Vui long cap quyen Shizuku de thuc thi toi uu he thong.") }
        return false
    }

    fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun startGuardianServiceIfNeeded(config: OptimizationConfig, isActiveOptimization: Boolean) {
        val shouldRun = config.autoActivateOnGameLaunch ||
            (isActiveOptimization && (config.autoRestoreOnExit || config.smartThermalGuardEnabled))
        if (!shouldRun) return
        val intent = Intent(appContext, NashGuardianService::class.java).apply {
            action = NashGuardianService.ACTION_START
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    private fun stopGuardianService() {
        val intent = Intent(appContext, NashGuardianService::class.java).apply {
            action = NashGuardianService.ACTION_STOP
        }
        appContext.stopService(intent)
    }

    private fun checkUsageStatsAccess(): Boolean {
        return runCatching {
            val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    override fun onCleared() {
        super.onCleared()
        shizukuManager.unregister()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
