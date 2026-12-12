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
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_RUNNING,
    val shizukuVersionLabel: String = "Dang kiem tra",
    val isOptimizationActive: Boolean = false,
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
    private val optimizer = FreeFireOptimizerEngine(appContext, shizukuManager, prefsStore, profileRepo)

    private val _uiState = MutableStateFlow(NashUiState())
    val uiState: StateFlow<NashUiState> = _uiState.asStateFlow()

    private var analysisJob: kotlinx.coroutines.Job? = null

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
                _uiState.update { state ->
                    state.copy(
                        config = config,
                        isOptimizationActive = active,
                        shizukuState = shizukuState,
                        shizukuVersionLabel = shizukuVer
                    )
                }
                refreshPythonAnalysis()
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
            if (state.shizukuState == ShizukuConnectionState.CONNECTED_UNBOUND) {
                val ready = shizukuManager.awaitReady(2500L)
                if (!ready) {
                    _uiState.update { it.copy(statusMessage = "Dang ket noi Shizuku UserService, vui long thu lai sau 1 giay.") }
                    return@launch
                }
            } else if (state.shizukuState != ShizukuConnectionState.READY) {
                shizukuManager.requestShizukuPermission()
                _uiState.update { it.copy(statusMessage = "Vui long cap quyen Shizuku de thuc thi toi uu he thong.") }
                return@launch
            }

            _uiState.update { it.copy(isApplying = true, statusMessage = null) }
            val currentState = _uiState.value
            val newLogs = withContext(Dispatchers.IO) {
                optimizer.applyOptimization(currentState.config, profile, currentState.analysis)
            }
            startGuardianServiceIfNeeded(currentState.config)
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    statusMessage = "Da ap dung profile ${currentState.analysis.strategyCode} qua Shizuku."
                )
            }
        }
    }

    fun restoreDefaults(reason: String = "Khoi phuc thu cong") {
        val state = _uiState.value
        viewModelScope.launch {
            if (state.shizukuState == ShizukuConnectionState.CONNECTED_UNBOUND) {
                val ready = shizukuManager.awaitReady(2500L)
                if (!ready) {
                    _uiState.update { it.copy(statusMessage = "Dang ket noi Shizuku UserService, vui long thu lai.") }
                    return@launch
                }
            } else if (state.shizukuState != ShizukuConnectionState.READY) {
                _uiState.update { it.copy(statusMessage = "Can ket noi Shizuku de khoi phuc thong so goc.") }
                return@launch
            }

            _uiState.update { it.copy(isApplying = true) }
            val newLogs = withContext(Dispatchers.IO) {
                optimizer.restoreDefaults(reason)
            }
            stopGuardianService()
            _uiState.update {
                it.copy(
                    isApplying = false,
                    logs = (newLogs + it.logs).take(60),
                    statusMessage = "Da khoi phuc toan bo thong so man hinh va nhiet ve mac dinh."
                )
            }
        }
    }

    fun launchGame(packageName: String) {
        val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        } else {
            _uiState.update { it.copy(statusMessage = "Goi $packageName chua duoc cai dat tren may.") }
        }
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

    private fun startGuardianServiceIfNeeded(config: OptimizationConfig) {
        if (!config.autoRestoreOnExit && !config.smartThermalGuardEnabled) return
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
