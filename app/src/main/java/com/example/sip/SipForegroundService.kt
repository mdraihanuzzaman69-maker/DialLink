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
 * Foreground service keeping DialLink's SIP socket registered and listening for incoming
 * calls even when the user leaves the app or locks their screen.
 */
class SipForegroundService : Service() {
    companion object {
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

    override fun onCreate() {
        super.onCreate()
        callManager = SipCallManager.getInstance(applicationContext)
        acquireLocks()
        serviceScope.launch {
            callManager.serviceStatus.collectLatest { status ->
                if (isForegroundStarted) {
                    val nm = getSystemService(android.app.NotificationManager::class.java)
                    nm?.notify(
                        CallNotificationHelper.SERVICE_NOTIFICATION_ID,
                        callManager.notificationHelper.buildServiceNotification(status)
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        when (intent?.action) {
            ACTION_DECLINE_CALL -> callManager.declineIncomingCall()
            ACTION_HANGUP_CALL -> callManager.endActiveCall()
            ACTION_KEEPALIVE_TICK -> {
                pulseWakeLock()
                callManager.performBackgroundHeartbeat()
                SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
            }
            ACTION_STOP -> {
                SipKeepAliveReceiver.cancelHeartbeat(applicationContext)
                callManager.stopServiceLoops()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext)
                callManager.ensureActiveAccountListening()
            }
        }
        return START_STICKY
    }

    private fun pulseWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DialSip:HeartbeatPulse")?.apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (SipKeepAliveReceiver.hasSipAccount(applicationContext)) {
            SipKeepAliveReceiver.scheduleServiceRestart(applicationContext, 1_200L)
            SipKeepAliveReceiver.scheduleNextHeartbeat(applicationContext, 45_000L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun ensureForeground() {
        if (isForegroundStarted) return
        val notification = callManager.notificationHelper.buildServiceNotification(
            callManager.serviceStatus.value.ifBlank { "Listening for incoming SIP calls" }
        )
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
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DialLink:SipKeepAlive")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm?.createWifiLock(lockMode, "DialLink:SipWifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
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
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
