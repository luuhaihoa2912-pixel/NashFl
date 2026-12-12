package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.DeviceProfileRepository
import com.example.data.NashPreferencesStore
import com.example.model.FreeFireEdition
import com.example.nativebridge.NativeTelemetryBridge
import com.example.optimizer.FreeFireOptimizerEngine
import com.example.pythonbridge.PythonAnalyzerBridge
import com.example.shizuku.ShizukuBridgeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class NashGuardianService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_GUARDIAN"
        const val ACTION_STOP = "com.example.action.STOP_GUARDIAN"
        private const val CHANNEL_ID = "nash_guardian_channel"
        private const val NOTIFICATION_ID = 707
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private lateinit var shizuku: ShizukuBridgeManager
    private lateinit var prefsStore: NashPreferencesStore
    private lateinit var profileRepo: DeviceProfileRepository
    private lateinit var optimizer: FreeFireOptimizerEngine

    private val tempHistory = ArrayDeque<Float>(10)
    private var sawFreeFireInForeground = false
    private var preStagedStandby = false
    private var cooldownUntilMs = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        shizuku = ShizukuBridgeManager(applicationContext)
        shizuku.register()
        prefsStore = NashPreferencesStore(applicationContext)
        profileRepo = DeviceProfileRepository(applicationContext)
        optimizer = FreeFireOptimizerEngine(
            context = applicationContext,
            shizuku = shizuku,
            prefsStore = prefsStore
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("Guardian san sang giam sat Free Fire & nhiet do")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startMonitoringLoop()
        return START_STICKY
    }

    private fun startMonitoringLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            val allFreeFirePackages = FreeFireEdition.entries.map { it.packageName }.toSet()
            var consecutiveNonGameChecks = 0

            while (isActive) {
                val active = prefsStore.isOptimizationActiveFlow.first()
                val config = prefsStore.configFlow.first()

                if (!active && !config.autoActivateOnGameLaunch) {
                    stopSelf()
                    break
                }

                val targetPackages = config.selectedPackages.intersect(allFreeFirePackages)
                    .ifEmpty { allFreeFirePackages }

                if (!active && config.autoActivateOnGameLaunch) {
                    // STANDBY WATCHDOG MODE
                    if (!preStagedStandby && shizuku.awaitReady(2000L)) {
                        optimizer.preStagePerAppGameRules(config)
                        preStagedStandby = true
                    }

                    val now = System.currentTimeMillis()
                    if (now >= cooldownUntilMs) {
                        val topPkg = shizuku.queryTopPackage() ?: queryUsageStatsForegroundPkg()
                        if (topPkg != null && topPkg in targetPackages) {
                            val telemetry = NativeTelemetryBridge.readSnapshot(applicationContext)
                            val profiles = profileRepo.loadProfiles()
                            val profile = profileRepo.detectCurrentDeviceProfile(profiles, telemetry)
                            val (w, h) = profileRepo.readPhysicalDisplaySize()
                            val analysis = PythonAnalyzerBridge.analyzeHeadroom(
                                context = applicationContext,
                                profile = profile,
                                telemetry = telemetry,
                                downscaleFactor = config.downscaleFactor,
                                screenWidth = w,
                                screenHeight = h
                            )

                            if (shizuku.awaitReady(3500L)) {
                                optimizer.applyOptimization(config, profile, analysis)
                                sawFreeFireInForeground = true
                                consecutiveNonGameChecks = 0
                                updateNotification("Tu dong kich hoat cho Free Fire (${analysis.strategyCode})")
                            }
                        } else {
                            updateNotification("Che do Cho Thong Minh • San sang khi vao Free Fire")
                        }
                    } else {
                        updateNotification("Dang nghi mat may truoc khi kich hoat lai")
                    }

                    delay(2500L)
                    continue
                }

                // ACTIVE SESSION GUARD MODE
                preStagedStandby = false
                delay(3800L)

                val currentActive = prefsStore.isOptimizationActiveFlow.first()
                val latestConfig = prefsStore.configFlow.first()
                if (!currentActive) {
                    if (!latestConfig.autoActivateOnGameLaunch) {
                        stopSelf()
                        break
                    }
                    continue
                }

                val snapshot = NativeTelemetryBridge.readSnapshot(applicationContext)
                val tempC = snapshot.effectiveTempCelsius
                if (tempHistory.size >= 8) tempHistory.removeFirst()
                tempHistory.addLast(tempC)

                // 1. Python thermal slope & ceiling evaluation
                if (latestConfig.smartThermalGuardEnabled) {
                    val shouldThermalRestore = PythonAnalyzerBridge.evaluateThermalSafety(
                        context = applicationContext,
                        currentTempC = tempC,
                        thresholdC = latestConfig.thermalLimitCelsius,
                        recentTemps = tempHistory.toList()
                    )

                    if (shouldThermalRestore) {
                        shizuku.awaitReady(3500L)
                        optimizer.restoreDefaults(
                            reason = "Nhiet do dat ${String.format(Locale.US, "%.1f", tempC)}°C",
                            keepStandbyWatchdog = latestConfig.autoActivateOnGameLaunch
                        )
                        sawFreeFireInForeground = false
                        cooldownUntilMs = System.currentTimeMillis() + 30_000L
                        updateNotification("Da tu khoi phuc bao ve nhiet: ${String.format(Locale.US, "%.1f", tempC)}°C")
                        if (!latestConfig.autoActivateOnGameLaunch) {
                            delay(1500L)
                            stopSelf()
                            break
                        }
                        continue
                    }
                }

                // 2. Game-exit detection via Shizuku top-activity + UsageStatsManager
                if (latestConfig.autoRestoreOnExit) {
                    val topPkg = shizuku.queryTopPackage() ?: queryUsageStatsForegroundPkg()
                    if (topPkg != null && topPkg in allFreeFirePackages) {
                        sawFreeFireInForeground = true
                        consecutiveNonGameChecks = 0
                    } else if (sawFreeFireInForeground && topPkg != null && topPkg != packageName) {
                        consecutiveNonGameChecks++
                        if (consecutiveNonGameChecks >= 2) {
                            shizuku.awaitReady(3500L)
                            optimizer.restoreDefaults(
                                reason = "Da thoat Free Fire",
                                keepStandbyWatchdog = latestConfig.autoActivateOnGameLaunch
                            )
                            sawFreeFireInForeground = false
                            cooldownUntilMs = System.currentTimeMillis() + 10_000L
                            updateNotification("Da tu khoi phuc ve mac dinh sau khi thoat game")
                            if (!latestConfig.autoActivateOnGameLaunch) {
                                delay(1500L)
                                stopSelf()
                                break
                            }
                            continue
                        }
                    }
                }

                updateNotification(
                    "Dang toi uu trong game • ${String.format(Locale.US, "%.1f", tempC)}°C / ${latestConfig.thermalLimitCelsius}°C"
                )
            }
        }
    }

    private fun queryUsageStatsForegroundPkg(): String? {
        return runCatching {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 12_000L, now)
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                    latestPkg = event.packageName
                }
            }
            latestPkg
        }.getOrNull()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NASH FLAG Guardian",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Tu kich hoat khi vao Free Fire, giam sat nhiet do va tu dong khoi phuc khi thoat game"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nash_status)
            .setContentTitle("NASH FLAG Guardian")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        shizuku.unregister()
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
