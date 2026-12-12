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
    private lateinit var optimizer: FreeFireOptimizerEngine

    private val tempHistory = ArrayDeque<Float>(10)
    private var sawFreeFireInForeground = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        shizuku = ShizukuBridgeManager(applicationContext)
        shizuku.register()
        prefsStore = NashPreferencesStore(applicationContext)
        optimizer = FreeFireOptimizerEngine(
            context = applicationContext,
            shizuku = shizuku,
            prefsStore = prefsStore,
            profileRepo = DeviceProfileRepository(applicationContext)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("Dang giam sat nhiet do va tien trinh Free Fire")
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
            val ffPackages = FreeFireEdition.entries.map { it.packageName }.toSet()
            var consecutiveNonGameChecks = 0

            while (isActive) {
                delay(4000L)
                val active = prefsStore.isOptimizationActiveFlow.first()
                if (!active) {
                    stopSelf()
                    break
                }

                val config = prefsStore.configFlow.first()
                val snapshot = NativeTelemetryBridge.readSnapshot(applicationContext)
                val tempC = snapshot.effectiveTempCelsius
                if (tempHistory.size >= 8) tempHistory.removeFirst()
                tempHistory.addLast(tempC)

                // 1. Python thermal slope & ceiling evaluation
                val shouldThermalRestore = PythonAnalyzerBridge.evaluateThermalSafety(
                    context = applicationContext,
                    currentTempC = tempC,
                    thresholdC = config.thermalLimitCelsius,
                    recentTemps = tempHistory.toList()
                )

                if (shouldThermalRestore) {
                    shizuku.awaitReady(3500L)
                    optimizer.restoreDefaults("Nhiet do dat ${String.format("%.1f", tempC)}°C")
                    updateNotification("Da tu khoi phuc: nhiet do ${String.format("%.1f", tempC)}°C")
                    delay(1500L)
                    stopSelf()
                    break
                }

                // 2. Game-exit detection via Shizuku top-activity + UsageStatsManager
                if (config.autoRestoreOnExit) {
                    val topPkg = shizuku.queryTopPackage() ?: queryUsageStatsForegroundPkg()
                    if (topPkg != null && topPkg in ffPackages) {
                        sawFreeFireInForeground = true
                        consecutiveNonGameChecks = 0
                    } else if (sawFreeFireInForeground && topPkg != null && topPkg != packageName) {
                        consecutiveNonGameChecks++
                        if (consecutiveNonGameChecks >= 2) {
                            shizuku.awaitReady(3500L)
                            optimizer.restoreDefaults("Da thoat Free Fire")
                            updateNotification("Da tu khoi phuc sau khi thoat game")
                            delay(1500L)
                            stopSelf()
                            break
                        }
                    }
                }

                updateNotification(
                    "Bao ve hoat dong • ${String.format("%.1f", tempC)}°C / ${config.thermalLimitCelsius}°C"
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
                description = "Giam sat nhiet do va tu dong khoi phuc khi thoat Free Fire"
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
