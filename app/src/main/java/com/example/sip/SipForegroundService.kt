package com.example.sip

import android.annotation.SuppressLint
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
 * Call-only foreground service (phoneCall type).
 * Runs ONLY while an incoming call is ringing or an active/outgoing call is in progress,
 * and stops immediately when the call ends so Dial Sip does NOT appear in Android's
 * system "Active apps" panel when idle.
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
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var callManager: SipCallManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isForegroundStarted = false
    private var sawNonIdleCall = false

    override fun onCreate() {
        super.onCreate()
        callManager = SipCallManager.getInstance(applicationContext)
        serviceScope.launch {
            callManager.activeCall.collectLatest { state ->
                if (state.phase != com.example.viewmodel.CallPhase.IDLE) {
                    sawNonIdleCall = true
                } else if (isForegroundStarted && sawNonIdleCall && !callManager.isCallInProgress()) {
                    sawNonIdleCall = false
                    stopCallForegroundAndExit()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DECLINE_CALL -> {
                callManager.declineIncomingCall()
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_HANGUP_CALL -> {
                callManager.endActiveCall()
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_STOP, ACTION_STOP_CALL -> {
                sawNonIdleCall = false
                stopCallForegroundAndExit()
                return START_NOT_STICKY
            }
            ACTION_START_CALL -> {
                if (callManager.activeCall.value.phase != com.example.viewmodel.CallPhase.IDLE) {
                    sawNonIdleCall = true
                }
                acquireLocks()
                ensureForeground()
                return START_NOT_STICKY
            }
            ACTION_KEEPALIVE_TICK -> {
                // Lightweight one-shot heartbeat without keeping a permanent foreground service alive
                val wake = pulseWakeLock(12_000L)
                callManager.performBackgroundHeartbeat {
                    runCatching { if (wake?.isHeld == true) wake.release() }
                    if (!callManager.isCallInProgress()) {
                        stopCallForegroundAndExit()
                    }
                }
                SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
                return START_NOT_STICKY
            }
            else -> {
                // Only stay foreground if a call is actually in progress
                if (callManager.isCallInProgress()) {
                    acquireLocks()
                    ensureForeground()
                } else {
                    callManager.ensureActiveAccountListening()
                    SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
                    stopCallForegroundAndExit()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun stopCallForegroundAndExit() {
        releaseLocks()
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

    private fun ensureForeground() {
        if (isForegroundStarted) return
        val status = callManager.activeCall.value.statusText.ifBlank { "Call in progress" }
        val notification = callManager.notificationHelper.buildServiceNotification(status)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CallNotificationHelper.SERVICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                )
            } else {
                startForeground(CallNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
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

    override fun onDestroy() {
        releaseLocks()
        isForegroundStarted = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
