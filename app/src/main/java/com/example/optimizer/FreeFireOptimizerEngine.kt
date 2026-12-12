package com.example.optimizer

import android.content.Context
import android.os.Build
import com.example.data.NashPreferencesStore
import com.example.model.CommandLogEntry
import com.example.model.DeviceProfile
import com.example.model.FreeFireEdition
import com.example.model.GameOverlayLiveStatus
import com.example.model.OptimizationConfig
import com.example.model.OriginalSystemSnapshot
import com.example.model.PythonAnalysisResult
import com.example.shizuku.ShizukuBridgeManager
import kotlinx.coroutines.flow.firstOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DriverListUtils {
    private val splitRegex = Regex("[,;\\s]+")

    fun parseList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val trimmed = raw.trim()
        if (trimmed.equals("null", ignoreCase = true) || trimmed.startsWith("ERR:") || trimmed.startsWith("EXIT(")) {
            return emptyList()
        }
        return trimmed.split(splitRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            .distinct()
    }

    fun mergePackages(existingRaw: String?, packagesToAdd: Collection<String>): String {
        val merged = LinkedHashSet<String>(parseList(existingRaw))
        packagesToAdd.map { it.trim() }.filter { it.isNotEmpty() }.forEach { merged.add(it) }
        return merged.joinToString(",")
    }

    fun removePackages(existingRaw: String?, packagesToRemove: Collection<String>): String {
        val removeSet = packagesToRemove.map { it.trim() }.toSet()
        return parseList(existingRaw)
            .filter { it !in removeSet }
            .joinToString(",")
    }
}

class FreeFireOptimizerEngine(
    private val context: Context,
    private val shizuku: ShizukuBridgeManager,
    private val prefsStore: NashPreferencesStore
) {
    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val allowedPackages = FreeFireEdition.entries.map { it.packageName }.toSet()

    suspend fun applyOptimization(
        config: OptimizationConfig,
        profile: DeviceProfile,
        analysis: PythonAnalysisResult
    ): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()

        // 1. Capture baseline settings if not captured yet so Auto-Restore is exact
        var snapshot = prefsStore.getOriginalSnapshot()
        if (!snapshot.captured) {
            val winScale = sanitizeFloatSetting(shizuku.executeCommand("settings get global window_animation_scale").getOrNull(), "1.0")
            val transScale = sanitizeFloatSetting(shizuku.executeCommand("settings get global transition_animation_scale").getOrNull(), "1.0")
            val animScale = sanitizeFloatSetting(shizuku.executeCommand("settings get global animator_duration_scale").getOrNull(), "1.0")
            val accelRot = sanitizeIntSetting(shizuku.executeCommand("settings get system accelerometer_rotation").getOrNull(), "1", 0..1)
            val userRot = sanitizeIntSetting(shizuku.executeCommand("settings get system user_rotation").getOrNull(), "0", 0..3)
            val rawUpdatableDriver = sanitizeDriverSetting(
                shizuku.executeCommand("settings get global updatable_driver_production_opt_in_apps").getOrNull()
            )
            val rawLegacyDriver = sanitizeDriverSetting(
                shizuku.executeCommand("settings get global game_driver_opt_in_apps").getOrNull()
            )

            snapshot = OriginalSystemSnapshot(
                captured = true,
                windowAnimationScale = winScale,
                transitionAnimationScale = transScale,
                animatorDurationScale = animScale,
                accelerometerRotation = accelRot,
                userRotation = userRot,
                updatableDriverOptInApps = rawUpdatableDriver,
                legacyGameDriverOptInApps = rawLegacyDriver
            )
            prefsStore.saveOriginalSnapshot(snapshot)
            logs.add(
                logEntry(
                    "Snapshot he thong goc",
                    true,
                    "Anim=$winScale/$transScale/$animScale Rot=$accelRot/$userRot Driver=${rawUpdatableDriver.ifBlank { "none" }}"
                )
            )
        }

        // 2. Self-heal any leftover global wm size/density override from older builds so outside UI stays 100% normal
        logs.addAll(healGlobalWmOverridesIfPresent())

        // 3. Per-app only Minecraft-style graphics downscale & Game Mode strictly for selected Free Fire packages
        val targets = config.selectedPackages.intersect(allowedPackages).ifEmpty { allowedPackages }
        val unselected = allowedPackages - targets
        logs.addAll(applyPerAppGraphicsAndDriver(config, targets, unselected))

        // 4. Reduce orientation/rotation stutter & UI jank during active gameplay
        if (config.smoothRotationEnabled) {
            val targetScale = if (profile.id == "vivo_y17s") "0.25" else "0.35"
            logs.add(runLogged("settings put global window_animation_scale $targetScale"))
            logs.add(runLogged("settings put global transition_animation_scale $targetScale"))
            logs.add(runLogged("settings put global animator_duration_scale $targetScale"))
        }

        if (config.lockLandscapeRotation) {
            logs.add(runLogged("settings put system accelerometer_rotation 0"))
            logs.add(runLogged("settings put system user_rotation 1"))
        }

        // 5. Selective background memory trim excluding Free Fire, Shizuku, and NASH FLAG
        if (config.backgroundTrimEnabled || analysis.recommendTrimRam) {
            logs.add(trimBackgroundAppsSafely())
            logs.add(runLogged("cmd package trim-caches 512M"))
        }

        // 6. Smart thermal relaxation ONLY when temperature headroom is safe
        if (config.smartThermalGuardEnabled) {
            if (analysis.allowMildThermalRelax) {
                logs.add(runLogged("cmd thermalservice override-status 0"))
            } else {
                logs.add(runLogged("cmd thermalservice reset"))
            }
        }

        prefsStore.setOptimizationActive(true)
        return logs
    }

    /**
     * Pre-stages strictly per-package Game Overlay & Game Driver opt-in without mutating
     * global animations, rotation, or thermal state. Ensures the very first frame of Free Fire
     * launches with pixel downscale & Game Driver when Standby Watchdog triggers.
     */
    suspend fun preStagePerAppGameRules(config: OptimizationConfig): List<CommandLogEntry> {
        val targets = config.selectedPackages.intersect(allowedPackages).ifEmpty { allowedPackages }
        val unselected = allowedPackages - targets
        return applyPerAppGraphicsAndDriver(config, targets, unselected)
    }

    private suspend fun applyPerAppGraphicsAndDriver(
        config: OptimizationConfig,
        targets: Set<String>,
        unselected: Set<String>
    ): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        val effectiveDownscale = if (config.minecraftPixelBlurMode) {
            config.downscaleFactor.coerceIn(0.35f, 0.55f)
        } else {
            config.downscaleFactor.coerceIn(0.45f, 1.0f)
        }
        val scaleStr = String.format(Locale.US, "%.2f", effectiveDownscale)

        for (pkg in targets) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val overlayValue =
                    "mode=2,downscaleFactor=$scaleStr,fps=${config.targetFps}:mode=3,downscaleFactor=$scaleStr,fps=60"
                logs.add(runLogged("device_config put game_overlay $pkg $overlayValue"))

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val downscaleArg = if (effectiveDownscale < 0.99f) scaleStr else "disable"
                    val setLog = runLogged("cmd game set --downscale $downscaleArg --fps ${config.targetFps} $pkg")
                    logs.add(setLog)
                    if (setLog.success) {
                        logs.add(runLogged("cmd game mode custom $pkg"))
                    } else {
                        logs.add(runLogged("cmd game downscale $downscaleArg $pkg"))
                        val mode = if (config.gameModePerformanceEnabled) "performance" else "standard"
                        logs.add(runLogged("cmd game mode $mode $pkg"))
                    }
                } else {
                    val mode = if (config.gameModePerformanceEnabled) "performance" else "standard"
                    logs.add(runLogged("cmd game mode $mode $pkg"))
                }
            }
            logs.add(runLogged("am set-standby-bucket $pkg active"))
        }

        // Clean any unselected Free Fire packages so user choice is strictly respected
        for (pkg in unselected) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                logs.add(runLogged("device_config delete game_overlay $pkg"))
                logs.add(runLogged("cmd game mode standard $pkg"))
            }
        }

        // Safe per-app Game Driver opt-in preserving existing user apps
        logs.addAll(applyPerAppGameDriver(config.forceGameDriverEnabled, targets))
        return logs
    }

    private suspend fun applyPerAppGameDriver(
        enableDriver: Boolean,
        targets: Set<String>
    ): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "updatable_driver_production_opt_in_apps"
        } else {
            "game_driver_opt_in_apps"
        }
        val currentRaw = shizuku.executeCommand("settings get global $key").getOrNull()
        val updatedValue = if (enableDriver) {
            DriverListUtils.mergePackages(currentRaw, targets)
        } else {
            DriverListUtils.removePackages(currentRaw, allowedPackages)
        }

        if (updatedValue.isBlank()) {
            logs.add(runLogged("settings delete global $key"))
        } else {
            logs.add(runLogged("settings put global $key $updatedValue"))
        }
        return logs
    }

    suspend fun healGlobalWmOverridesExplicit(): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        logs.add(runLogged("wm size reset"))
        logs.add(runLogged("wm density reset"))
        logs.add(logEntry("Sua loi man hinh ngoai", true, "Da dua wm size va wm density ve kich thuoc vat ly goc"))
        return logs
    }

    private suspend fun healGlobalWmOverridesIfPresent(): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        val wmSizeOut = shizuku.executeCommand("wm size").getOrNull().orEmpty()
        val wmDensityOut = shizuku.executeCommand("wm density").getOrNull().orEmpty()
        if ("Override size" in wmSizeOut) {
            logs.add(runLogged("wm size reset"))
        }
        if ("Override density" in wmDensityOut) {
            logs.add(runLogged("wm density reset"))
        }
        return logs
    }

    suspend fun forceStopForFreshSurface(packageName: String): CommandLogEntry {
        if (packageName !in allowedPackages) {
            return logEntry("force-stop", false, "Goi khong thuoc danh sach Free Fire muc tieu")
        }
        return runLogged("am force-stop $packageName")
    }

    suspend fun queryLiveGameOverlayStatuses(): List<GameOverlayLiveStatus> {
        val driverKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "updatable_driver_production_opt_in_apps"
        } else {
            "game_driver_opt_in_apps"
        }
        val driverList = DriverListUtils.parseList(
            shizuku.executeCommand("settings get global $driverKey").getOrNull()
        ).toSet()

        return FreeFireEdition.entries.map { edition ->
            val pkg = edition.packageName
            val rawOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                shizuku.executeCommand("device_config get game_overlay $pkg").getOrNull().orEmpty()
            } else {
                ""
            }
            val rawConfigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                shizuku.executeCommand("cmd game list-configs $pkg").getOrNull().orEmpty()
            } else {
                ""
            }

            val downscaleRegex = Regex("""downscale(?:Factor)?=([0-9.]+)""")
            val parsedScale = downscaleRegex.find(rawConfigs)?.groupValues?.getOrNull(1)
                ?: downscaleRegex.find(rawOverlay)?.groupValues?.getOrNull(1)

            val modeLabel = when {
                "custom" in rawConfigs.lowercase(Locale.US) -> "Custom Downscale"
                "performance" in rawConfigs.lowercase(Locale.US) -> "Performance Mode"
                "mode=2" in rawOverlay -> "Game Overlay Mode 2"
                else -> "Standard"
            }

            GameOverlayLiveStatus(
                edition = edition,
                modeLabel = modeLabel,
                downscaleLabel = parsedScale?.let { "${it}x" } ?: "1.00x (Goc)",
                driverOptedIn = pkg in driverList
            )
        }
    }

    suspend fun restoreDefaults(reason: String, keepStandbyWatchdog: Boolean = false): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        val snapshot = prefsStore.getOriginalSnapshot()
        val config = prefsStore.configFlow.firstOrNull()

        if (!keepStandbyWatchdog) {
            for (edition in FreeFireEdition.entries) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    logs.add(runLogged("cmd game mode standard ${edition.packageName}"))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        logs.add(runLogged("cmd game set --downscale disable --fps disable ${edition.packageName}"))
                    }
                    logs.add(runLogged("device_config delete game_overlay ${edition.packageName}"))
                }
            }
            // Restore original Game Driver lists cleanly
            if (snapshot.captured) {
                val upClean = DriverListUtils.removePackages(snapshot.updatableDriverOptInApps, emptyList())
                if (upClean.isBlank()) {
                    logs.add(runLogged("settings delete global updatable_driver_production_opt_in_apps"))
                } else {
                    logs.add(runLogged("settings put global updatable_driver_production_opt_in_apps $upClean"))
                }
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    val legClean = DriverListUtils.removePackages(snapshot.legacyGameDriverOptInApps, emptyList())
                    if (legClean.isBlank()) {
                        logs.add(runLogged("settings delete global game_driver_opt_in_apps"))
                    } else {
                        logs.add(runLogged("settings put global game_driver_opt_in_apps $legClean"))
                    }
                }
            } else {
                val currentUp = shizuku.executeCommand("settings get global updatable_driver_production_opt_in_apps").getOrNull()
                val strippedUp = DriverListUtils.removePackages(currentUp, allowedPackages)
                if (strippedUp.isBlank()) {
                    logs.add(runLogged("settings delete global updatable_driver_production_opt_in_apps"))
                } else {
                    logs.add(runLogged("settings put global updatable_driver_production_opt_in_apps $strippedUp"))
                }
            }
        } else if (config != null) {
            // Re-stage per-app rules silently so next FF launch immediately uses per-app downscale
            logs.addAll(preStagePerAppGameRules(config))
        }

        // Only clear wm size/density if an override was lingering from older builds
        logs.addAll(healGlobalWmOverridesIfPresent())
        logs.add(runLogged("cmd thermalservice reset"))

        if (snapshot.captured) {
            logs.add(runLogged("settings put global window_animation_scale ${snapshot.windowAnimationScale}"))
            logs.add(runLogged("settings put global transition_animation_scale ${snapshot.transitionAnimationScale}"))
            logs.add(runLogged("settings put global animator_duration_scale ${snapshot.animatorDurationScale}"))
            logs.add(runLogged("settings put system accelerometer_rotation ${snapshot.accelerometerRotation}"))
            logs.add(runLogged("settings put system user_rotation ${snapshot.userRotation}"))
        } else {
            logs.add(runLogged("settings put global window_animation_scale 1.0"))
            logs.add(runLogged("settings put global transition_animation_scale 1.0"))
            logs.add(runLogged("settings put global animator_duration_scale 1.0"))
            logs.add(runLogged("settings put system accelerometer_rotation 1"))
            logs.add(runLogged("settings put system user_rotation 0"))
        }

        logs.add(logEntry("Auto-Restore: $reason", true, "Da tra he thong ngoai game ve mac dinh an toan"))
        prefsStore.clearOriginalSnapshot()
        return logs
    }

    private suspend fun trimBackgroundAppsSafely(): CommandLogEntry {
        val protectedPkgs = buildSet {
            add(context.packageName)
            add("moe.shizuku.privileged.api")
            FreeFireEdition.entries.forEach { add(it.packageName) }
        }
        val thirdPartyRes = shizuku.executeCommand("pm list packages -3")
        val packages = thirdPartyRes.getOrNull()
            ?.lineSequence()
            ?.map { it.removePrefix("package:").trim() }
            ?.filter { it.isNotEmpty() && it !in protectedPkgs }
            ?.take(25)
            ?.toList()
            .orEmpty()

        if (packages.isEmpty()) {
            return logEntry("Selective RAM Trim", true, "Khong co goi nen can don")
        }

        var trimmed = 0
        for (pkg in packages) {
            val res = shizuku.executeCommand("am kill $pkg")
            if (res.isSuccess) trimmed++
        }
        return logEntry("Selective RAM Trim (${packages.size} goi)", true, "Da giai phong cache nen an toan ($trimmed/${packages.size})")
    }

    private suspend fun runLogged(command: String): CommandLogEntry {
        val res = shizuku.executeCommand(command)
        val out = res.getOrElse { it.message ?: "Loi thuc thi" }
        val ok = res.isSuccess && !out.startsWith("ERR:") && !out.startsWith("EXIT(")
        return logEntry(command, ok, out)
    }

    private fun logEntry(command: String, success: Boolean, output: String): CommandLogEntry {
        return CommandLogEntry(
            timestampLabel = timeFormatter.format(Date()),
            command = command,
            success = success,
            output = output.take(160)
        )
    }

    private fun sanitizeFloatSetting(raw: String?, default: String): String {
        val clean = raw?.trim()?.toFloatOrNull()
        return if (clean != null && clean in 0f..5f) clean.toString() else default
    }

    private fun sanitizeIntSetting(raw: String?, default: String, range: IntRange): String {
        val clean = raw?.trim()?.toIntOrNull()
        return if (clean != null && clean in range) clean.toString() else default
    }

    private fun sanitizeDriverSetting(raw: String?): String {
        return DriverListUtils.parseList(raw).joinToString(",")
    }
}
