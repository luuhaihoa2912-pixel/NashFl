package com.example.model

enum class FreeFireEdition(
    val packageName: String,
    val displayName: String,
    val shortCode: String
) {
    FREE_FIRE("com.dts.freefireth", "Free Fire", "FF"),
    FREE_FIRE_MAX("com.dts.freefiremax", "Free Fire MAX", "MAX"),
    FREE_FIRE_VN("com.garena.ffvn", "Free Fire VN", "VN")
}

data class InstalledGameStatus(
    val edition: FreeFireEdition,
    val isInstalled: Boolean,
    val versionName: String? = null
)

data class GameOverlayLiveStatus(
    val edition: FreeFireEdition,
    val modeLabel: String = "Chua kiem tra",
    val downscaleLabel: String = "--",
    val driverOptedIn: Boolean = false
)

data class DeviceProfile(
    val id: String,
    val displayName: String,
    val modelPatterns: List<String>,
    val boardPatterns: List<String>,
    val socName: String,
    val gpuName: String,
    val ramSummary: String,
    val nativeResolution: String,
    val refreshRateHz: Int,
    val thermalGuardCelsius: Float,
    val recommendedDownscale: Float,
    val minecraftBlurDownscale: Float,
    val recommendedFps: Int,
    val primaryBottleneck: String,
    val tuningNotes: String
)

data class NativeTelemetrySnapshot(
    val engineSource: String = "Kernel ProcFS",
    val cpuLoadPercent: Int = 0,
    val cpuCores: Int = 8,
    val peakCurFreqMhz: Long = 0L,
    val loadAvg1m: Double = 0.0,
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val swapTotalMb: Long = 0L,
    val swapUsedMb: Long = 0L,
    val socTempCelsius: Double = -1.0,
    val batteryTempCelsius: Float = 32.0f,
    val model: String = "",
    val brand: String = "",
    val board: String = "",
    val hardware: String = "",
    val abi: String = ""
) {
    val effectiveTempCelsius: Float
        get() = if (socTempCelsius in 15.0..95.0) {
            maxOf(batteryTempCelsius, socTempCelsius.toFloat())
        } else {
            batteryTempCelsius
        }

    val usedRamMb: Long
        get() = (totalRamMb - availableRamMb).coerceAtLeast(0L)

    val ramUsageFraction: Float
        get() = if (totalRamMb > 0L) (usedRamMb.toFloat() / totalRamMb.toFloat()).coerceIn(0f, 1f) else 0f
}

data class PythonAnalysisResult(
    val engineSource: String = "Python Chaquopy",
    val headroomScore: Int = 80,
    val thermalScore: Int = 80,
    val memoryScore: Int = 80,
    val gpuFillSavingsPercent: Double = 0.0,
    val effectiveRenderSize: String = "720x1612",
    val allowMildThermalRelax: Boolean = true,
    val recommendPixelBlur: Boolean = false,
    val recommendTrimRam: Boolean = false,
    val recommendGameDriver: Boolean = true,
    val driverPolicyCode: String = "UPDATABLE_GAME_DRIVER",
    val strategyCode: String = "ADAPTIVE_BALANCED",
    val recommendedDownscale: Float = 0.70f,
    val recommendedFps: Int = 60
)

enum class ShizukuConnectionState {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    PERMISSION_DENIED,
    CONNECTED_UNBOUND,
    READY
}

enum class GuardianRuntimeState {
    IDLE,
    STANDBY_WATCHING,
    ACTIVE_SESSION
}

data class OptimizationConfig(
    val selectedPackages: Set<String> = FreeFireEdition.entries.map { it.packageName }.toSet(),
    val downscaleFactor: Float = 0.65f,
    val minecraftPixelBlurMode: Boolean = false,
    val forceGameDriverEnabled: Boolean = true,
    val autoActivateOnGameLaunch: Boolean = false,
    val smoothRotationEnabled: Boolean = true,
    val lockLandscapeRotation: Boolean = false,
    val gameModePerformanceEnabled: Boolean = true,
    val backgroundTrimEnabled: Boolean = true,
    val smartThermalGuardEnabled: Boolean = true,
    val thermalLimitCelsius: Float = 42.5f,
    val autoRestoreOnExit: Boolean = true,
    val targetFps: Int = 60,
    val darkThemeEnabled: Boolean = true
)

data class OriginalSystemSnapshot(
    val captured: Boolean = false,
    val windowAnimationScale: String = "1.0",
    val transitionAnimationScale: String = "1.0",
    val animatorDurationScale: String = "1.0",
    val accelerometerRotation: String = "1",
    val userRotation: String = "0",
    val updatableDriverOptInApps: String = "",
    val legacyGameDriverOptInApps: String = ""
)

data class CommandLogEntry(
    val timestampLabel: String,
    val command: String,
    val success: Boolean,
    val output: String
)
