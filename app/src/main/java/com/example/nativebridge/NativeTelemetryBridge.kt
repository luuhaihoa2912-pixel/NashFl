package com.example.nativebridge

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.example.model.NativeTelemetrySnapshot
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

object NativeTelemetryBridge {

    private var prevCpuTotal: Long = 0L
    private var prevCpuIdle: Long = 0L

    val isNativeCppLoaded: Boolean = try {
        System.loadLibrary("nashflag_engine")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    private external fun nativeReadTelemetryJson(): String
    private external fun nativeComputeGpuFillSavings(
        downscaleFactor: Float,
        nativeWidth: Int,
        nativeHeight: Int
    ): Double

    fun computeGpuFillSavings(downscaleFactor: Float, nativeWidth: Int, nativeHeight: Int): Double {
        return if (isNativeCppLoaded) {
            nativeComputeGpuFillSavings(downscaleFactor, nativeWidth, nativeHeight)
        } else {
            val clamped = downscaleFactor.toDouble().coerceIn(0.30, 1.0)
            ((1.0 - clamped * clamped) * 100.0).coerceIn(0.0, 95.0)
        }
    }

    fun readSnapshot(context: Context): NativeTelemetrySnapshot {
        val batteryTempC = readBatteryTempCelsius(context)

        if (isNativeCppLoaded) {
            runCatching {
                val json = JSONObject(nativeReadTelemetryJson())
                return NativeTelemetrySnapshot(
                    engineSource = "C++ NDK (libnashflag_engine.so)",
                    cpuLoadPercent = json.optInt("cpuLoadPercent", 0),
                    cpuCores = json.optInt("cpuCores", Runtime.getRuntime().availableProcessors()),
                    peakCurFreqMhz = json.optLong("peakCurFreqMhz", 0L),
                    loadAvg1m = json.optDouble("loadAvg1m", 0.0),
                    totalRamMb = json.optLong("totalRamMb", 0L),
                    availableRamMb = json.optLong("availableRamMb", 0L),
                    swapTotalMb = json.optLong("swapTotalMb", 0L),
                    swapUsedMb = json.optLong("swapUsedMb", 0L),
                    socTempCelsius = json.optDouble("socTempCelsius", -1.0),
                    batteryTempCelsius = batteryTempC,
                    model = json.optString("model", Build.MODEL.orEmpty()),
                    brand = json.optString("brand", Build.BRAND.orEmpty()),
                    board = json.optString("board", Build.BOARD.orEmpty()),
                    hardware = json.optString("hardware", Build.HARDWARE.orEmpty()),
                    abi = json.optString("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
                )
            }
        }

        return readProcFsSnapshot(context, batteryTempC)
    }

    private fun readBatteryTempCelsius(context: Context): Float {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
            (tenths / 10.0f).coerceIn(15.0f, 75.0f)
        }.getOrDefault(32.0f)
    }

    private fun readProcFsSnapshot(context: Context, batteryTempC: Float): NativeTelemetrySnapshot {
        var totalKb = 0L
        var availKb = -1L
        var freeKb = 0L
        var buffersKb = 0L
        var cachedKb = 0L
        var swapTotalKb = 0L
        var swapFreeKb = 0L

        runCatching {
            File("/proc/meminfo").forEachLine { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val value = parts[1].toLongOrNull() ?: 0L
                    when (parts[0]) {
                        "MemTotal:" -> totalKb = value
                        "MemAvailable:" -> availKb = value
                        "MemFree:" -> freeKb = value
                        "Buffers:" -> buffersKb = value
                        "Cached:" -> cachedKb = value
                        "SwapTotal:" -> swapTotalKb = value
                        "SwapFree:" -> swapFreeKb = value
                    }
                }
            }
        }
        if (availKb < 0L) availKb = freeKb + buffersKb + cachedKb

        // Fallback via ActivityManager if /proc/meminfo is restricted
        if (totalKb == 0L) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            totalKb = mi.totalMem / 1024L
            availKb = mi.availMem / 1024L
        }

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val load1m = runCatching {
            File("/proc/loadavg").readText().trim().split(Regex("\\s+")).firstOrNull()?.toDoubleOrNull() ?: 0.0
        }.getOrDefault(0.0)

        val cpuLoad = readCpuStatPercent(cores, load1m)
        val peakFreqMhz = readPeakCpuFreqKhz(cores) / 1000L
        val socTemp = readThermalZoneTempC()

        return NativeTelemetrySnapshot(
            engineSource = "Kernel ProcFS Bridge",
            cpuLoadPercent = cpuLoad,
            cpuCores = cores,
            peakCurFreqMhz = peakFreqMhz,
            loadAvg1m = load1m,
            totalRamMb = totalKb / 1024L,
            availableRamMb = availKb / 1024L,
            swapTotalMb = swapTotalKb / 1024L,
            swapUsedMb = ((swapTotalKb - swapFreeKb).coerceAtLeast(0L)) / 1024L,
            socTempCelsius = socTemp,
            batteryTempCelsius = batteryTempC,
            model = Build.MODEL.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            board = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.BOARD.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        )
    }

    private fun readCpuStatPercent(cores: Int, load1m: Double): Int {
        return runCatching {
            val firstLine = File("/proc/stat").bufferedReader().use { it.readLine() } ?: return@runCatching -1
            val tokens = firstLine.trim().split(Regex("\\s+"))
            if (tokens.size < 8) return@runCatching -1
            val user = tokens[1].toLongOrNull() ?: 0L
            val nice = tokens[2].toLongOrNull() ?: 0L
            val sys = tokens[3].toLongOrNull() ?: 0L
            val idle = tokens[4].toLongOrNull() ?: 0L
            val iowait = tokens[5].toLongOrNull() ?: 0L
            val irq = tokens[6].toLongOrNull() ?: 0L
            val softirq = tokens[7].toLongOrNull() ?: 0L
            val steal = tokens.getOrNull(8)?.toLongOrNull() ?: 0L

            val totalIdle = idle + iowait
            val total = totalIdle + user + nice + sys + irq + softirq + steal
            val pct = if (prevCpuTotal > 0L && total > prevCpuTotal) {
                val dTotal = (total - prevCpuTotal).toDouble()
                val dIdle = (totalIdle - prevCpuIdle).toDouble()
                (((dTotal - dIdle) / dTotal) * 100.0).roundToInt().coerceIn(0, 100)
            } else {
                ((load1m / cores) * 100.0).roundToInt().coerceIn(5, 100)
            }
            prevCpuTotal = total
            prevCpuIdle = totalIdle
            pct
        }.getOrElse {
            ((load1m / cores) * 100.0).roundToInt().coerceIn(5, 100)
        }.let { if (it < 0) ((load1m / cores) * 100.0).roundToInt().coerceIn(5, 100) else it }
    }

    private fun readPeakCpuFreqKhz(cores: Int): Long {
        var maxKhz = 0L
        for (i in 0 until cores.coerceAtMost(12)) {
            runCatching {
                val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                if (f.canRead()) {
                    val v = f.readText().trim().toLongOrNull() ?: 0L
                    if (v > maxKhz) maxKhz = v
                }
            }
        }
        return maxKhz
    }

    private fun readThermalZoneTempC(): Double {
        var best = -1.0
        runCatching {
            val zones = File("/sys/class/thermal").listFiles { _, name -> name.startsWith("thermal_zone") }
                ?: return@runCatching
            for (zone in zones) {
                val tempFile = File(zone, "temp")
                if (!tempFile.canRead()) continue
                val raw = tempFile.readText().trim().toDoubleOrNull() ?: continue
                val c = when {
                    abs(raw) > 1000.0 -> raw / 1000.0
                    abs(raw) > 150.0 -> raw / 10.0
                    else -> raw
                }
                if (c in 15.0..95.0) {
                    val typeText = runCatching { File(zone, "type").readText().lowercase() }.getOrDefault("")
                    if (typeText.contains("cpu") || typeText.contains("soc") ||
                        typeText.contains("mtkts") || typeText.contains("tsens") ||
                        typeText.contains("gpu")
                    ) {
                        if (c > best) best = c
                    } else if (best < 0.0) {
                        best = c
                    }
                }
            }
        }
        return best
    }
}
