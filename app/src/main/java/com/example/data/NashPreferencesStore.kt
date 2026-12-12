package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FreeFireEdition
import com.example.model.OptimizationConfig
import com.example.model.OriginalSystemSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nashDataStore: DataStore<Preferences> by preferencesDataStore(name = "nash_flag_prefs")

class NashPreferencesStore(private val context: Context) {

    private object Keys {
        val SELECTED_PKGS = stringSetPreferencesKey("selected_packages")
        val DOWNSCALE = floatPreferencesKey("downscale_factor")
        val MINECRAFT_BLUR = booleanPreferencesKey("minecraft_pixel_blur")
        val FORCE_GAME_DRIVER = booleanPreferencesKey("force_game_driver")
        val AUTO_ACTIVATE_LAUNCH = booleanPreferencesKey("auto_activate_launch")
        val SMOOTH_ROTATION = booleanPreferencesKey("smooth_rotation")
        val LOCK_LANDSCAPE = booleanPreferencesKey("lock_landscape")
        val GAME_MODE_PERF = booleanPreferencesKey("game_mode_perf")
        val BACKGROUND_TRIM = booleanPreferencesKey("background_trim")
        val SMART_THERMAL_GUARD = booleanPreferencesKey("smart_thermal_guard")
        val THERMAL_LIMIT = floatPreferencesKey("thermal_limit_c")
        val AUTO_RESTORE_EXIT = booleanPreferencesKey("auto_restore_exit")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val DARK_THEME = booleanPreferencesKey("dark_theme")

        val OPTIMIZATION_ACTIVE = booleanPreferencesKey("optimization_active")
        val SNAPSHOT_CAPTURED = booleanPreferencesKey("snapshot_captured")
        val SNAPSHOT_WIN_ANIM = stringPreferencesKey("snap_win_anim")
        val SNAPSHOT_TRANS_ANIM = stringPreferencesKey("snap_trans_anim")
        val SNAPSHOT_ANIMATOR = stringPreferencesKey("snap_animator")
        val SNAPSHOT_ACCEL_ROT = stringPreferencesKey("snap_accel_rot")
        val SNAPSHOT_USER_ROT = stringPreferencesKey("snap_user_rot")
        val SNAPSHOT_UPDATABLE_DRIVER = stringPreferencesKey("snap_updatable_driver")
        val SNAPSHOT_LEGACY_DRIVER = stringPreferencesKey("snap_legacy_driver")
    }

    private val allowedPackages = FreeFireEdition.entries.map { it.packageName }.toSet()

    val configFlow: Flow<OptimizationConfig> = context.nashDataStore.data.map { prefs ->
        val storedPkgs = prefs[Keys.SELECTED_PKGS]?.intersect(allowedPackages).orEmpty()
        OptimizationConfig(
            selectedPackages = storedPkgs.ifEmpty { allowedPackages },
            downscaleFactor = (prefs[Keys.DOWNSCALE] ?: 0.65f).coerceIn(0.35f, 1.0f),
            minecraftPixelBlurMode = prefs[Keys.MINECRAFT_BLUR] ?: false,
            forceGameDriverEnabled = prefs[Keys.FORCE_GAME_DRIVER] ?: true,
            autoActivateOnGameLaunch = prefs[Keys.AUTO_ACTIVATE_LAUNCH] ?: false,
            smoothRotationEnabled = prefs[Keys.SMOOTH_ROTATION] ?: true,
            lockLandscapeRotation = prefs[Keys.LOCK_LANDSCAPE] ?: false,
            gameModePerformanceEnabled = prefs[Keys.GAME_MODE_PERF] ?: true,
            backgroundTrimEnabled = prefs[Keys.BACKGROUND_TRIM] ?: true,
            smartThermalGuardEnabled = prefs[Keys.SMART_THERMAL_GUARD] ?: true,
            thermalLimitCelsius = (prefs[Keys.THERMAL_LIMIT] ?: 42.5f).coerceIn(40.0f, 44.5f),
            autoRestoreOnExit = prefs[Keys.AUTO_RESTORE_EXIT] ?: true,
            targetFps = prefs[Keys.TARGET_FPS] ?: 60,
            darkThemeEnabled = prefs[Keys.DARK_THEME] ?: true
        )
    }

    val isOptimizationActiveFlow: Flow<Boolean> = context.nashDataStore.data.map { prefs ->
        prefs[Keys.OPTIMIZATION_ACTIVE] ?: false
    }

    suspend fun saveConfig(config: OptimizationConfig) {
        val sanitizedPkgs = config.selectedPackages.intersect(allowedPackages).ifEmpty { allowedPackages }
        context.nashDataStore.edit { prefs ->
            prefs[Keys.SELECTED_PKGS] = sanitizedPkgs
            prefs[Keys.DOWNSCALE] = config.downscaleFactor.coerceIn(0.35f, 1.0f)
            prefs[Keys.MINECRAFT_BLUR] = config.minecraftPixelBlurMode
            prefs[Keys.FORCE_GAME_DRIVER] = config.forceGameDriverEnabled
            prefs[Keys.AUTO_ACTIVATE_LAUNCH] = config.autoActivateOnGameLaunch
            prefs[Keys.SMOOTH_ROTATION] = config.smoothRotationEnabled
            prefs[Keys.LOCK_LANDSCAPE] = config.lockLandscapeRotation
            prefs[Keys.GAME_MODE_PERF] = config.gameModePerformanceEnabled
            prefs[Keys.BACKGROUND_TRIM] = config.backgroundTrimEnabled
            prefs[Keys.SMART_THERMAL_GUARD] = config.smartThermalGuardEnabled
            prefs[Keys.THERMAL_LIMIT] = config.thermalLimitCelsius.coerceIn(40.0f, 44.5f)
            prefs[Keys.AUTO_RESTORE_EXIT] = config.autoRestoreOnExit
            prefs[Keys.TARGET_FPS] = config.targetFps
            prefs[Keys.DARK_THEME] = config.darkThemeEnabled
        }
    }

    suspend fun setOptimizationActive(active: Boolean) {
        context.nashDataStore.edit { it[Keys.OPTIMIZATION_ACTIVE] = active }
    }

    suspend fun saveOriginalSnapshot(snapshot: OriginalSystemSnapshot) {
        context.nashDataStore.edit { prefs ->
            prefs[Keys.SNAPSHOT_CAPTURED] = snapshot.captured
            prefs[Keys.SNAPSHOT_WIN_ANIM] = snapshot.windowAnimationScale
            prefs[Keys.SNAPSHOT_TRANS_ANIM] = snapshot.transitionAnimationScale
            prefs[Keys.SNAPSHOT_ANIMATOR] = snapshot.animatorDurationScale
            prefs[Keys.SNAPSHOT_ACCEL_ROT] = snapshot.accelerometerRotation
            prefs[Keys.SNAPSHOT_USER_ROT] = snapshot.userRotation
            prefs[Keys.SNAPSHOT_UPDATABLE_DRIVER] = snapshot.updatableDriverOptInApps
            prefs[Keys.SNAPSHOT_LEGACY_DRIVER] = snapshot.legacyGameDriverOptInApps
        }
    }

    suspend fun getOriginalSnapshot(): OriginalSystemSnapshot {
        val prefs = context.nashDataStore.data.first()
        return OriginalSystemSnapshot(
            captured = prefs[Keys.SNAPSHOT_CAPTURED] ?: false,
            windowAnimationScale = prefs[Keys.SNAPSHOT_WIN_ANIM] ?: "1.0",
            transitionAnimationScale = prefs[Keys.SNAPSHOT_TRANS_ANIM] ?: "1.0",
            animatorDurationScale = prefs[Keys.SNAPSHOT_ANIMATOR] ?: "1.0",
            accelerometerRotation = prefs[Keys.SNAPSHOT_ACCEL_ROT] ?: "1",
            userRotation = prefs[Keys.SNAPSHOT_USER_ROT] ?: "0",
            updatableDriverOptInApps = prefs[Keys.SNAPSHOT_UPDATABLE_DRIVER] ?: "",
            legacyGameDriverOptInApps = prefs[Keys.SNAPSHOT_LEGACY_DRIVER] ?: ""
        )
    }

    suspend fun clearOriginalSnapshot() {
        context.nashDataStore.edit { prefs ->
            prefs[Keys.SNAPSHOT_CAPTURED] = false
            prefs[Keys.OPTIMIZATION_ACTIVE] = false
        }
    }
}
