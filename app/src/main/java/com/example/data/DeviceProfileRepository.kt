package com.example.data

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import com.example.model.DeviceProfile
import com.example.model.FreeFireEdition
import com.example.model.InstalledGameStatus
import com.example.model.NativeTelemetrySnapshot
import org.json.JSONArray

class DeviceProfileRepository(private val context: Context) {

    fun loadProfiles(): List<DeviceProfile> {
        return runCatching {
            val raw = context.assets.open("device_profiles.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        DeviceProfile(
                            id = obj.getString("id"),
                            displayName = obj.getString("displayName"),
                            modelPatterns = obj.getJSONArray("modelPatterns").toStringList(),
                            boardPatterns = obj.getJSONArray("boardPatterns").toStringList(),
                            socName = obj.getString("socName"),
                            gpuName = obj.getString("gpuName"),
                            ramSummary = obj.getString("ramSummary"),
                            nativeResolution = obj.getString("nativeResolution"),
                            refreshRateHz = obj.getInt("refreshRateHz"),
                            thermalGuardCelsius = obj.getDouble("thermalGuardCelsius").toFloat(),
                            recommendedDownscale = obj.getDouble("recommendedDownscale").toFloat(),
                            minecraftBlurDownscale = obj.getDouble("minecraftBlurDownscale").toFloat(),
                            recommendedFps = obj.getInt("recommendedFps"),
                            primaryBottleneck = obj.getString("primaryBottleneck"),
                            tuningNotes = obj.getString("tuningNotes")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun detectCurrentDeviceProfile(
        profiles: List<DeviceProfile>,
        telemetry: NativeTelemetrySnapshot
    ): DeviceProfile {
        val model = telemetry.model.ifBlank { Build.MODEL.orEmpty() }.lowercase()
        val board = telemetry.board.ifBlank { Build.BOARD.orEmpty() }.lowercase()
        val hardware = telemetry.hardware.ifBlank { Build.HARDWARE.orEmpty() }.lowercase()

        val matched = profiles.firstOrNull { profile ->
            profile.modelPatterns.any { model.contains(it.lowercase()) }
        } ?: profiles.firstOrNull { profile ->
            val boardMatch = profile.boardPatterns.any { board.contains(it.lowercase()) || hardware.contains(it.lowercase()) }
            boardMatch && model.contains("vivo")
        }

        if (matched != null) return matched

        val (width, height) = readPhysicalDisplaySize()
        val refreshRate = readDisplayRefreshRate()
        val ramGb = (telemetry.totalRamMb / 1024.0).let { if (it <= 0.0) 4 else kotlin.math.ceil(it).toInt() }
        val isFhd = width >= 1000

        return DeviceProfile(
            id = "generic",
            displayName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            modelPatterns = listOf(Build.MODEL.orEmpty()),
            boardPatterns = listOf(board),
            socName = telemetry.board.ifBlank { Build.HARDWARE.orEmpty() },
            gpuName = if (isFhd) "FHD+ Mobile GPU" else "HD+ Mobile GPU",
            ramSummary = "${ramGb}GB RAM",
            nativeResolution = "${width}x${height}",
            refreshRateHz = refreshRate,
            thermalGuardCelsius = 42.5f,
            recommendedDownscale = if (isFhd) 0.65f else 0.75f,
            minecraftBlurDownscale = if (isFhd) 0.40f else 0.45f,
            recommendedFps = if (refreshRate >= 90) 90 else 60,
            primaryBottleneck = if (isFhd) {
                "Do phan giai FHD+ tai GPU cao va nen Funtouch/Android giu RAM"
            } else {
                "Gioi han nhiet SoC va xung dot RAM nen khi giao tranh"
            },
            tuningNotes = "Ap dung profile thich ung tu dong theo tai CPU, RAM kha dung va nguong nhiet thuc te."
        )
    }

    fun queryInstalledFreeFireGames(): List<InstalledGameStatus> {
        val pm = context.packageManager
        return FreeFireEdition.entries.map { edition ->
            val pkgInfo = runCatching { pm.getPackageInfo(edition.packageName, 0) }.getOrNull()
            InstalledGameStatus(
                edition = edition,
                isInstalled = pkgInfo != null,
                versionName = pkgInfo?.versionName
            )
        }
    }

    fun readPhysicalDisplaySize(): Pair<Int, Int> {
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                minOf(bounds.width(), bounds.height()) to maxOf(bounds.width(), bounds.height())
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(dm)
                minOf(dm.widthPixels, dm.heightPixels) to maxOf(dm.widthPixels, dm.heightPixels)
            }
        }.getOrDefault(720 to 1612)
    }

    fun readDisplayRefreshRate(): Int {
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            wm.defaultDisplay.refreshRate.toInt().coerceIn(60, 144)
        }.getOrDefault(60)
    }

    private fun JSONArray.toStringList(): List<String> {
        return List(length()) { idx -> getString(idx) }
    }
}
