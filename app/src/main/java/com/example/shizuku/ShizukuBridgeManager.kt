package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.example.BuildConfig
import com.example.model.ShizukuConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class ShizukuBridgeManager(private val appContext: Context) {

    companion object {
        private const val REQUEST_CODE_SHIZUKU = 2048
        private const val SHIZUKU_MANAGER_PKG = "moe.shizuku.privileged.api"
        private const val USER_SERVICE_TAG = "NashPrivilegedServiceV1"
    }

    private val _state = MutableStateFlow(ShizukuConnectionState.NOT_RUNNING)
    val state: StateFlow<ShizukuConnectionState> = _state.asStateFlow()

    private val _shizukuVersionLabel = MutableStateFlow("Chua ket noi")
    val shizukuVersionLabel: StateFlow<String> = _shizukuVersionLabel.asStateFlow()

    @Volatile
    private var userService: INashPrivilegedService? = null
    private var isServiceBound = false
    private var listenersRegistered = false
    private var autoRequestedOnce = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, NashPrivilegedService::class.java.name)
        )
            .daemon(false)
            .tag(USER_SERVICE_TAG)
            .processNameSuffix("nash_shizuku")
            .debuggable(BuildConfig.DEBUG)
            .version(1)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            userService = INashPrivilegedService.Stub.asInterface(service)
            isServiceBound = userService != null
            refreshStatus(autoPrompt = false)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            isServiceBound = false
            refreshStatus(autoPrompt = false)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus(autoPrompt = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        isServiceBound = false
        _state.value = ShizukuConnectionState.NOT_RUNNING
        _shizukuVersionLabel.value = "Shizuku Binder da ngat"
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _state.value = ShizukuConnectionState.PERMISSION_DENIED
                }
            }
        }

    fun register() {
        if (!listenersRegistered) {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = true
        }
        refreshStatus(autoPrompt = true)
    }

    fun unregister() {
        if (listenersRegistered) {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = false
        }
        unbindServiceSafely()
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            appContext.packageManager.getPackageInfo(SHIZUKU_MANAGER_PKG, 0)
            true
        }.getOrDefault(false)
    }

    fun openShizukuApp(): Boolean {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(SHIZUKU_MANAGER_PKG)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
        return true
    }

    fun refreshStatus(autoPrompt: Boolean = false) {
        if (!isShizukuInstalled()) {
            _state.value = ShizukuConnectionState.NOT_INSTALLED
            _shizukuVersionLabel.value = "Chua cai dat Shizuku"
            return
        }

        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _state.value = ShizukuConnectionState.NOT_RUNNING
            _shizukuVersionLabel.value = "Shizuku chua khoi chay"
            return
        }

        val apiVersion = runCatching { Shizuku.getVersion() }.getOrDefault(-1)
        val uidMode = runCatching { if (Shizuku.getUid() == 0) "ROOT" else "ADB" }.getOrDefault("ADB")
        _shizukuVersionLabel.value = "Shizuku v$apiVersion ($uidMode)"

        if (Shizuku.isPreV11() || apiVersion < 11) {
            _state.value = ShizukuConnectionState.NOT_RUNNING
            _shizukuVersionLabel.value = "Can Shizuku v11+"
            return
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            _state.value = ShizukuConnectionState.PERMISSION_REQUIRED
            if (autoPrompt && !autoRequestedOnce) {
                autoRequestedOnce = true
                requestShizukuPermission()
            }
            return
        }

        if (userService != null && isServiceBound) {
            _state.value = ShizukuConnectionState.READY
        } else {
            _state.value = ShizukuConnectionState.CONNECTED_UNBOUND
            bindUserService()
        }
    }

    fun requestShizukuPermission() {
        runCatching {
            val binderAlive = Shizuku.pingBinder()
            if (!binderAlive) {
                refreshStatus(autoPrompt = false)
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindUserService()
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        }
    }

    private fun bindUserService() {
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }
    }

    private fun unbindServiceSafely() {
        if (isServiceBound) {
            runCatching {
                userService?.destroy()
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
            userService = null
            isServiceBound = false
        }
    }

    suspend fun awaitReady(timeoutMs: Long = 3500L): Boolean {
        if (userService != null && isServiceBound) return true
        refreshStatus(autoPrompt = false)
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            while (userService == null || !isServiceBound) {
                val s = _state.value
                if (s == ShizukuConnectionState.NOT_INSTALLED ||
                    s == ShizukuConnectionState.NOT_RUNNING ||
                    s == ShizukuConnectionState.PERMISSION_DENIED ||
                    s == ShizukuConnectionState.PERMISSION_REQUIRED
                ) {
                    return@withTimeoutOrNull false
                }
                kotlinx.coroutines.delay(150L)
            }
            true
        } ?: false
    }

    suspend fun executeCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        val svc = userService
        if (svc != null && isServiceBound) {
            return@withContext runCatching { svc.executeCommand(command) }
        }
        return@withContext Result.failure(IllegalStateException("Shizuku UserService chua ket noi"))
    }

    suspend fun queryTopPackage(): String? = withContext(Dispatchers.IO) {
        runCatching {
            userService?.getTopActivityPackage()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
