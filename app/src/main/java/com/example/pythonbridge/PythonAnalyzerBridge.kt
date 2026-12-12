package com.example.pythonbridge

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.example.model.DeviceProfile
import com.example.model.NativeTelemetrySnapshot
import com.example.model.PythonAnalysisResult
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

object PythonAnalyzerBridge {

    @Volatile
    private var initialized = false

    fun ensureStarted(context: Context): Boolean {
        if (initialized) return true
        return synchronized(this) {
            if (initialized) return@synchronized true
            runCatching {
                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(context.applicationContext))
                }
                initialized = true
                true
            }.getOrDefault(false)
        }
    }

    fun analyzeHeadroom(
        context: Context,
        profile: DeviceProfile,
        telemetry: NativeTelemetrySnapshot,
        downscaleFactor: Float,
        screenWidth: Int,
        screenHeight: Int
    ): PythonAnalysisResult {
        val payload = JSONObject().apply {
            put("deviceId", profile.id)
            put("cpuLoadPercent", telemetry.cpuLoadPercent)
            put("totalRamMb", telemetry.totalRamMb.coerceAtLeast(1024L))
            put("availableRamMb", telemetry.availableRamMb)
            put("swapUsedMb", telemetry.swapUsedMb)
            put("swapTotalMb", telemetry.swapTotalMb.coerceAtLeast(1L))
            put("effectiveTempC", telemetry.effectiveTempCelsius.toDouble())
            put("downscaleFactor", downscaleFactor.toDouble())
            put("screenWidth", screenWidth)
            put("screenHeight", screenHeight)
        }.toString()

        if (ensureStarted(context)) {
            runCatching {
                val py = Python.getInstance()
                val module = py.getModule("nash_analyzer")
                val resultStr = module.callAttr("analyze_device_headroom", payload).toString()
                val json = JSONObject(resultStr)
                return PythonAnalysisResult(
                    engineSource = "Python 3.11 (Chaquopy)",
                    headroomScore = json.optInt("headroomScore", 75),
                    thermalScore = json.optInt("thermalScore", 75),
                    memoryScore = json.optInt("memoryScore", 75),
                    gpuFillSavingsPercent = json.optDouble("gpuFillSavingsPercent", 0.0),
                    effectiveRenderSize = json.optString("effectiveRenderSize", "${screenWidth}x${screenHeight}"),
                    allowMildThermalRelax = json.optBoolean("allowMildThermalRelax", true),
                    recommendPixelBlur = json.optBoolean("recommendPixelBlur", false),
                    recommendTrimRam = json.optBoolean("recommendTrimRam", false),
                    recommendGameDriver = json.optBoolean("recommendGameDriver", true),
                    driverPolicyCode = json.optString("driverPolicyCode", "UPDATABLE_GAME_DRIVER"),
                    strategyCode = json.optString("strategyCode", "ADAPTIVE_BALANCED"),
                    recommendedDownscale = json.optDouble("recommendedDownscale", profile.recommendedDownscale.toDouble()).toFloat(),
                    recommendedFps = json.optInt("recommendedFps", profile.recommendedFps)
                )
            }
        }

        // Deterministic fallback mirroring nash_analyzer.py when running in JVM tests without Chaquopy native runtime
        val scale = downscaleFactor.coerceIn(0.35f, 1.0f)
        val savings = ((1.0 - scale * scale) * 100.0).let { (it * 10.0).roundToInt() / 10.0 }
        val scaledW = ((screenWidth * scale / 2f).roundToInt() * 2).coerceAtLeast(240)
        val scaledH = ((screenHeight * scale / 2f).roundToInt() * 2).coerceAtLeast(480)
        val tempC = telemetry.effectiveTempCelsius
        val thermalScore = (((43.0f - tempC) / 9.0f) * 100f).roundToInt().coerceIn(0, 100)
        val ramScore = if (telemetry.totalRamMb > 0L) {
            ((telemetry.availableRamMb.toFloat() / telemetry.totalRamMb.toFloat()) * 130f).roundToInt().coerceIn(0, 100)
        } else 75
        val cpuHeadroom = (100 - telemetry.cpuLoadPercent).coerceIn(0, 100)
        val headroom = ((thermalScore * 0.45f) + (ramScore * 0.35f) + (cpuHeadroom * 0.20f)).roundToInt()
        val recDriver = tempC < (profile.thermalGuardCelsius - 1.2f)

        return PythonAnalysisResult(
            engineSource = "Adaptive Kotlin Fallback",
            headroomScore = headroom,
            thermalScore = thermalScore,
            memoryScore = ramScore,
            gpuFillSavingsPercent = savings,
            effectiveRenderSize = "${scaledW}x${scaledH}",
            allowMildThermalRelax = tempC < (profile.thermalGuardCelsius - 3.0f),
            recommendPixelBlur = scale <= 0.55f,
            recommendTrimRam = ramScore < 50 || profile.id == "vivo_y17s",
            recommendGameDriver = recDriver,
            driverPolicyCode = if (recDriver) "UPDATABLE_GAME_DRIVER" else "THERMAL_SYSTEM_DRIVER",
            strategyCode = if (tempC >= profile.thermalGuardCelsius) "THERMAL_COOLDOWN" else "ADAPTIVE_BALANCED",
            recommendedDownscale = profile.recommendedDownscale,
            recommendedFps = profile.recommendedFps
        )
    }

    fun evaluateThermalSafety(
        context: Context,
        currentTempC: Float,
        thresholdC: Float,
        recentTemps: List<Float>
    ): Boolean {
        if (ensureStarted(context)) {
            runCatching {
                val arr = JSONArray()
                recentTemps.forEach { arr.put(it.toDouble()) }
                val module = Python.getInstance().getModule("nash_analyzer")
                val resultStr = module.callAttr(
                    "evaluate_thermal_safety",
                    currentTempC.toDouble(),
                    thresholdC.toDouble(),
                    arr.toString()
                ).toString()
                return JSONObject(resultStr).optBoolean("shouldRestore", currentTempC >= thresholdC)
            }
        }
        return currentTempC >= thresholdC
    }
}
