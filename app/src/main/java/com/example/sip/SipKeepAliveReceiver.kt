package com.example.sip

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Keeps NxtSip registered and reachable even when the app is swiped away, killed by OEM memory
 * savers, sleeping in Android Doze mode, or after a device reboot / app update.
 * Uses only normal install-time permissions and policy-compliant Doze-safe alarms.
 */
class SipKeepAliveReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_KEEPALIVE_TICK = "com.example.sip.ACTION_KEEPALIVE_TICK"
        const val ACTION_RESTART_SERVICE = "com.example.sip.ACTION_RESTART_SERVICE"
        const val ACTION_UPDATE_CHECK_TICK = "com.example.sip.ACTION_UPDATE_CHECK_TICK"

        private const val PREFS_NAME = "diallink_bg_prefs"
        private const val KEY_HAS_SIP_ACCOUNT = "has_sip_account"
        private const val KEY_SWITCHED_OFF = "switched_off_mode"
        private const val REQ_KEEPALIVE_ALARM = 4201
        private const val REQ_RESTART_ALARM = 4202
        private const val REQ_UPDATE_CHECK_ALARM = 4203
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 20_000L // 20s (keeps mobile CGNAT UDP pinhole alive)
        const val OPTIMIZED_HEARTBEAT_INTERVAL_MS = 45_000L // 45s fallback when battery is optimized
        const val UPDATE_CHECK_INTERVAL_MS = 15 * 60_000L // 15 min independent release check

        fun setHasSipAccount(context: Context, hasAccount: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_SIP_ACCOUNT, hasAccount)
                .apply()
        }

        fun hasSipAccount(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAS_SIP_ACCOUNT, false)
        }

        fun setSwitchedOff(context: Context, switchedOff: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SWITCHED_OFF, switchedOff)
                .apply()
        }

        fun isSwitchedOff(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SWITCHED_OFF, false)
        }

        fun scheduleNextHeartbeat(context: Context, delayMs: Long? = null) {
            if (!hasSipAccount(context) || isSwitchedOff(context)) {
                cancelHeartbeat(context)
                return
            }
            val effectiveDelay = delayMs ?: if (BackgroundPermissionHelper.isBatteryUnrestricted(context)) {
                DEFAULT_HEARTBEAT_INTERVAL_MS
            } else {
                OPTIMIZED_HEARTBEAT_INTERVAL_MS
            }
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = keepAlivePendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + effectiveDelay.coerceAtLeast(25_000L)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }

        fun cancelHeartbeat(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching { am.cancel(keepAlivePendingIntent(context)) }
        }

        fun scheduleServiceRestart(context: Context, delayMs: Long = 1_200L) {
            if (!hasSipAccount(context) || isSwitchedOff(context)) return
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, SipKeepAliveReceiver::class.java).apply {
                action = ACTION_RESTART_SERVICE
            }
            val pi = PendingIntent.getBroadcast(
                context,
                REQ_RESTART_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(500L)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }

        /**
         * Schedules an independent Doze-safe release update check alarm every 15 minutes so
         * update notifications fire reliably even when SIP is paused, signed out, or killed.
         */
        fun scheduleNextUpdateCheck(context: Context, delayMs: Long = UPDATE_CHECK_INTERVAL_MS) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = updateCheckPendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(60_000L)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }

        private fun updateCheckPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, SipKeepAliveReceiver::class.java).apply {
                action = ACTION_UPDATE_CHECK_TICK
            }
            return PendingIntent.getBroadcast(
                context,
                REQ_UPDATE_CHECK_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun keepAlivePendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, SipKeepAliveReceiver::class.java).apply {
                action = ACTION_KEEPALIVE_TICK
            }
            return PendingIntent.getBroadcast(
                context,
                REQ_KEEPALIVE_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == SipForegroundService.ACTION_DECLINE_CALL) {
            SipCallManager.getInstance(context.applicationContext).declineIncomingCall()
            return
        }
        if (action == SipForegroundService.ACTION_HANGUP_CALL) {
            SipCallManager.getInstance(context.applicationContext).endActiveCall()
            return
        }
        if (action == ACTION_UPDATE_CHECK_TICK) {
            scheduleNextUpdateCheck(context)
            val pendingResult = goAsync()
            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val wakeLock = runCatching {
                pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NxtSip:UpdateCheckWake")?.apply {
                    setReferenceCounted(false)
                    acquire(15_000L)
                }
            }.getOrNull()
            SipCallManager.getInstance(context.applicationContext).performBackgroundUpdateCheck(
                forceReleaseApiCheck = true
            ) {
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                runCatching { pendingResult.finish() }
            }
            return
        }
        val allowed = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == ACTION_KEEPALIVE_TICK ||
            action == ACTION_RESTART_SERVICE
        if (!allowed) return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            scheduleNextUpdateCheck(context, delayMs = 60_000L)
        }
        if (!hasSipAccount(context) || isSwitchedOff(context)) {
            cancelHeartbeat(context)
            return
        }

        scheduleNextHeartbeat(context)
        runCatching {
            val svcIntent = Intent(context.applicationContext, SipForegroundService::class.java).apply {
                this.action = SipForegroundService.ACTION_START
            }
            ContextCompat.startForegroundService(context.applicationContext, svcIntent)
        }
        val pendingResult = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NxtSip:ReceiverTick")?.apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        }.getOrNull()

        val manager = SipCallManager.getInstance(context.applicationContext)
        manager.performBackgroundHeartbeat {
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            runCatching { pendingResult.finish() }
        }
    }
}
