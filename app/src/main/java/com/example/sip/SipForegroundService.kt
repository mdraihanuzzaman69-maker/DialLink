package com.example.sip

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Persistent phoneCall foreground service that keeps the SIP socket reader and NAT keepalive alive
 * while an active SIP account is online (without holding WakeLock/WifiLock when idle), and
 * acquires CPU + low-latency Wi-Fi locks when ringing or in an active call.
 */
class SipForegroundService : Service() {
    companion object {
        const val ACTION_START_CALL = "com.example.sip.ACTION_START_CALL"
        const val ACTION_STOP_CALL = "com.example.sip.ACTION_STOP_CALL"
        const val ACTION_START = "com.example.sip.ACTION_START"
        const val ACTION_STOP = "com.example.sip.ACTION_STOP"
        const val ACTION_KEEPALIVE_TICK = "com.example.sip.ACTION_KEEPALIVE_TICK"
        const val ACTION_DECLINE_CALL = "com.example.sip.ACTION_DECLINE_CALL"
        const val ACTION_HANGUP_CALL = "com.example.sip.ACTION_HANGUP_CALL"
        const val EXTRA_INCLUDE_MIC = "com.example.sip.EXTRA_INCLUDE_MIC"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var callManager: SipCallManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isForegroundStarted = false
    private var activeFgsType: Int = 0
    private var sawNonIdleCall = false
    private var lastNotificationStatus: String = ""

    override fun onCreate() {
        super.onCreate()
        callManager = SipCallManager.getInstance(applicationContext)
        serviceScope.launch {
            callManager.activeCall.collectLatest { state ->
                if (state.phase != com.example.viewmodel.CallPhase.IDLE) {
                    sawNonIdleCall = true
                    ensureForeground(
                        statusText = state.statusText.ifBlank { "Call in progress" },
                        includeMic = state.phase != com.example.viewmodel.CallPhase.INCOMING
                    )
                } else if (sawNonIdleCall && !callManager.isCallInProgress()) {
                    sawNonIdleCall = false
                    releaseLocks()
                    if (callManager.shouldRunBackgroundService()) {
                        ensureForeground(standbyStatusText(), includeMic = false)
                    } else {
                        stopCallForegroundAndExit()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DECLINE_CALL -> {
                callManager.declineIncomingCall()
                releaseLocks()
                if (callManager.shouldRunBackgroundService()) {
                    ensureForeground(standbyStatusText())
                    return START_STICKY
                }
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_HANGUP_CALL -> {
                callManager.endActiveCall()
                releaseLocks()
                if (callManager.shouldRunBackgroundService()) {
                    ensureForeground(standbyStatusText())
                    return START_STICKY
                }
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                sawNonIdleCall = false
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_STOP_CALL -> {
                sawNonIdleCall = false
                releaseLocks()
                if (callManager.shouldRunBackgroundService()) {
                    ensureForeground(standbyStatusText())
                    return START_STICKY
                }
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_START_CALL -> {
                val phase = callManager.activeCall.value.phase
                val forceIncludeMic = intent.getBooleanExtra(EXTRA_INCLUDE_MIC, false)
                if (phase != com.example.viewmodel.CallPhase.IDLE) {
                    sawNonIdleCall = true
                }
                acquireLocks()
                ensureForeground(
                    statusText = callManager.activeCall.value.statusText.ifBlank { "Call in progress" },
                    includeMic = forceIncludeMic || phase != com.example.viewmodel.CallPhase.INCOMING
                )
                return START_STICKY
            }
            ACTION_KEEPALIVE_TICK -> {
                val wake = pulseWakeLock(12_000L)
                if (callManager.shouldRunBackgroundService() || callManager.isCallInProgress()) {
                    val status = if (callManager.isCallInProgress()) {
                        callManager.activeCall.value.statusText.ifBlank { "Call in progress" }
                    } else {
                        standbyStatusText()
                    }
                    ensureForeground(status)
                }
                callManager.performBackgroundHeartbeat {
                    runCatching { if (wake?.isHeld == true) wake.release() }
                    if (!callManager.isCallInProgress() && !callManager.shouldRunBackgroundService()) {
                        stopCallForegroundAndExit()
                    }
                }
                SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
                return if (callManager.shouldRunBackgroundService() || callManager.isCallInProgress()) {
                    START_STICKY
                } else {
                    START_NOT_STICKY
                }
            }
            else -> {
                if (callManager.isCallInProgress()) {
                    acquireLocks()
                    ensureForeground(callManager.activeCall.value.statusText.ifBlank { "Call in progress" })
                    return START_STICKY
                } else if (callManager.shouldRunBackgroundService()) {
                    releaseLocks()
                    ensureForeground(standbyStatusText())
                    callManager.ensureActiveAccountListening()
                    SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
                    return START_STICKY
                } else {
                    stopCallForegroundAndExit()
                    return START_NOT_STICKY
                }
            }
        }
    }

    private fun standbyStatusText(): String {
        val status = callManager.serviceStatus.value
        return when {
            status.startsWith("Online") -> "Connected • Ready for incoming calls"
            status.startsWith("Offline") -> "Waiting for network…"
            else -> "SIP standby • Ready for calls"
        }
    }

    private fun stopCallForegroundAndExit() {
        releaseLocks()
        lastNotificationStatus = ""
        activeFgsType = 0
        if (isForegroundStarted) {
            isForegroundStarted = false
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            }
        }
        stopSelf()
    }

    private fun pulseWakeLock(timeoutMs: Long): PowerManager.WakeLock? {
        return runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DialSip:HeartbeatPulse")?.apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
        }.getOrNull()
    }

    private fun hasMicPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(
            applicationContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun ensureForeground(statusText: String, includeMic: Boolean = false) {
        val cleanStatus = statusText.ifBlank { "Ready for calls" }
        val notification = callManager.notificationHelper.buildServiceNotification(cleanStatus)
        val desiredType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeMic && hasMicPermission()) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        } else {
            0
        }

        if (isForegroundStarted && desiredType == activeFgsType) {
            if (cleanStatus != lastNotificationStatus) {
                lastNotificationStatus = cleanStatus
                runCatching {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(CallNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
                }
            }
            return
        }

        lastNotificationStatus = cleanStatus
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CallNotificationHelper.SERVICE_NOTIFICATION_ID,
                    notification,
                    desiredType
                )
            } else {
                startForeground(CallNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
            }
            activeFgsType = desiredType
            isForegroundStarted = true
        }.onFailure {
            // Safe fallback to PHONE_CALL only if Android blocks mic FGS upgrade during transition
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && desiredType != ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL) {
                runCatching {
                    startForeground(
                        CallNotificationHelper.SERVICE_NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    )
                    activeFgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    isForegroundStarted = true
                }
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DialLink:SipCallLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(30 * 60_000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "DialLink:SipWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (::callManager.isInitialized && callManager.shouldRunBackgroundService()) {
            SipKeepAliveReceiver.scheduleServiceRestart(applicationContext, 600L)
        }
    }

    override fun onDestroy() {
        releaseLocks()
        isForegroundStarted = false
        serviceScope.cancel()
        if (::callManager.isInitialized && callManager.shouldRunBackgroundService()) {
            SipKeepAliveReceiver.scheduleServiceRestart(applicationContext, 1_000L)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
