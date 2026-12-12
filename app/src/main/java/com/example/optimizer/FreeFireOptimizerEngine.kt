package com.example.optimizer

import android.content.Context
import android.os.Build
import com.example.data.DeviceProfileRepository
import com.example.data.NashPreferencesStore
import com.example.model.CommandLogEntry
import com.example.model.DeviceProfile
import com.example.model.FreeFireEdition
import com.example.model.OptimizationConfig
import com.example.model.OriginalSystemSnapshot
import com.example.model.PythonAnalysisResult
import com.example.shizuku.ShizukuBridgeManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class FreeFireOptimizerEngine(
    private val context: Context,
    private val shizuku: ShizukuBridgeManager,
    private val prefsStore: NashPreferencesStore,
    private val profileRepo: DeviceProfileRepository
) {
    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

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
            val wmOut = shizuku.executeCommand("wm size").getOrNull().orEmpty()
            val densityOut = shizuku.executeCommand("wm density").getOrNull().orEmpty()
            val parsedDensity = parsePhysicalDensity(densityOut)
                ?: context.resources.displayMetrics.densityDpi

            snapshot = OriginalSystemSnapshot(
                captured = true,
                windowAnimationScale = winScale,
                transitionAnimationScale = transScale,
                animatorDurationScale = animScale,
                accelerometerRotation = accelRot,
                userRotation = userRot,
                physicalWmSize = wmOut,
                physicalWmDensity = parsedDensity
            )
            prefsStore.saveOriginalSnapshot(snapshot)
            logs.add(
                logEntry(
                    "Snapshot cau hinh goc",
                    true,
                    "Anim=$winScale/$transScale/$animScale Rot=$accelRot/$userRot DPI=$parsedDensity"
                )
            )
        }

        val effectiveDownscale = if (config.minecraftPixelBlurMode) {
            config.downscaleFactor.coerceIn(0.35f, 0.55f)
        } else {
            config.downscaleFactor.coerceIn(0.45f, 1.0f)
        }
        val scaleStr = String.format(Locale.US, "%.2f", effectiveDownscale)

        // 2. Optimize target Free Fire packages (FF, FF MAX, FF VN)
        val targets = config.selectedPackages.ifEmpty {
            FreeFireEdition.entries.map { it.packageName }.toSet()
        }

        for (pkg in targets) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val overlayValue = "mode=2,downscaleFactor=$scaleStr,fps=${config.targetFps}"
                logs.add(runLogged("device_config put game_overlay $pkg $overlayValue"))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    if (effectiveDownscale < 0.99f) {
                        logs.add(runLogged("cmd game downscale $scaleStr $pkg"))
                    } else {
                        logs.add(runLogged("cmd game downscale disable $pkg"))
                    }
                }
                if (config.gameModePerformanceEnabled) {
                    logs.add(runLogged("cmd game mode performance $pkg"))
                } else {
                    logs.add(runLogged("cmd game mode standard $pkg"))
                }
            }
            logs.add(runLogged("am set-standby-bucket $pkg active"))
        }

        // 3. Optional wm size + proportional wm density scaling fallback for extreme Minecraft pixel mode
        if (config.forceWmSizeFallback && effectiveDownscale < 0.95f) {
            val (w, h) = profileRepo.readPhysicalDisplaySize()
            val targetW = (((w * effectiveDownscale) / 2f).roundToInt() * 2).coerceAtLeast(360)
            val targetH = (((h * effectiveDownscale) / 2f).roundToInt() * 2).coerceAtLeast(720)
            val baseDensity = snapshot.physicalWmDensity.takeIf { it > 0 }
                ?: context.resources.displayMetrics.densityDpi
            val scaledDensity = (baseDensity * effectiveDownscale).roundToInt().coerceIn(160, baseDensity)
            logs.add(runLogged("wm size ${targetW}x${targetH}"))
            logs.add(runLogged("wm density $scaledDensity"))
        } else if (!config.forceWmSizeFallback) {
            // Ensure leftover wm overrides are cleared if user disabled the fallback toggle
            logs.add(runLogged("wm size reset"))
            logs.add(runLogged("wm density reset"))
        }

        // 4. Reduce orientation/rotation stutter & UI jank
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

    suspend fun restoreDefaults(reason: String): List<CommandLogEntry> {
        val logs = mutableListOf<CommandLogEntry>()
        val snapshot = prefsStore.getOriginalSnapshot()

        for (edition in FreeFireEdition.entries) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                logs.add(runLogged("cmd game mode standard ${edition.packageName}"))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    logs.add(runLogged("cmd game downscale disable ${edition.packageName}"))
                }
                logs.add(runLogged("device_config delete game_overlay ${edition.packageName}"))
            }
        }

        logs.add(runLogged("wm size reset"))
        logs.add(runLogged("wm density reset"))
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

        logs.add(logEntry("Auto-Restore: $reason", true, "Da tra thong so he thong ve mac dinh"))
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

    private fun parsePhysicalDensity(raw: String): Int? {
        val regex = Regex("""Physical density:\s*(\d+)""")
        return regex.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("""\b(\d{3})\b""").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun sanitizeFloatSetting(raw: String?, default: String): String {
        val clean = raw?.trim()?.toFloatOrNull()
        return if (clean != null && clean in 0f..5f) clean.toString() else default
    }

    private fun sanitizeIntSetting(raw: String?, default: String, range: IntRange): String {
        val clean = raw?.trim()?.toIntOrNull()
        return if (clean != null && clean in range) clean.toString() else default
    }
}
