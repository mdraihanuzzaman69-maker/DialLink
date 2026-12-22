package com.example.sip

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Manages call notifications with separate channels:
 * - Incoming calls channel configured with the device's real default calling ringtone & vibration
 * - Outgoing / ongoing calls channel for clean live call status alerts
 */
class CallNotificationHelper(private val context: Context) {
    companion object {
        const val CHANNEL_INCOMING_CALLS_ID = "diallink_incoming_calls_ringtone"
        const val CHANNEL_ACTIVE_CALLS_ID = "diallink_active_calls_channel"
        const val CHANNEL_OUTGOING_ALERTS_ID = "diallink_outgoing_calls_sound"
        private const val ACTIVE_CALL_NOTIFICATION_ID = 4101
        private const val INCOMING_CALL_NOTIFICATION_ID = 4102
        private const val CALL_EVENT_NOTIFICATION_ID = 4103

        const val EXTRA_CALL_ACTION = "diallink_call_action"
        const val ACTION_ANSWER_CALL = "answer"
        const val ACTION_DECLINE_CALL = "decline"
        const val ACTION_HANGUP_CALL = "hangup"
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtoneAudioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val incomingChannel = NotificationChannel(
                CHANNEL_INCOMING_CALLS_ID,
                "Incoming SIP Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming call alerts with your device's default ringtone"
                setSound(ringtoneUri, ringtoneAudioAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 900L, 700L)
                setShowBadge(true)
            }

            val outgoingAlertChannel = NotificationChannel(
                CHANNEL_OUTGOING_ALERTS_ID,
                "Outgoing SIP Call Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Outgoing call status alerts using device calling tone"
                setSound(ringtoneUri, ringtoneAudioAttrs)
                enableVibration(true)
                setShowBadge(true)
            }

            val activeChannel = NotificationChannel(
                CHANNEL_ACTIVE_CALLS_ID,
                "Ongoing SIP Calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows your currently connected or dialing call"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }

            nm.createNotificationChannel(incomingChannel)
            nm.createNotificationChannel(outgoingAlertChannel)
            nm.createNotificationChannel(activeChannel)
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun actionPendingIntent(action: String? = null, requestCode: Int = 0): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (action != null) {
                putExtra(EXTRA_CALL_ACTION, action)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showIncomingCallNotification(callerName: String, callerNumber: String) {
        if (!canPostNotifications()) return
        val subtitle = if (callerName != callerNumber) "Incoming SIP call • $callerNumber" else "Incoming SIP call"
        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING_CALLS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(callerName)
            .setContentText(subtitle)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            .setVibrate(longArrayOf(0L, 900L, 700L))
            .setContentIntent(actionPendingIntent(requestCode = 10))
            .addAction(
                R.mipmap.ic_launcher,
                "Answer",
                actionPendingIntent(ACTION_ANSWER_CALL, requestCode = 11)
            )
            .addAction(
                R.mipmap.ic_launcher,
                "Decline",
                actionPendingIntent(ACTION_DECLINE_CALL, requestCode = 12)
            )
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(INCOMING_CALL_NOTIFICATION_ID, notification)
        }
    }

    fun cancelIncomingCallNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(INCOMING_CALL_NOTIFICATION_ID)
        }
    }

    fun showActiveCallNotification(title: String, statusText: String, isOutgoingStart: Boolean = false) {
        if (!canPostNotifications()) return
        val channelId = if (isOutgoingStart) CHANNEL_OUTGOING_ALERTS_ID else CHANNEL_ACTIVE_CALLS_ID
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (isOutgoingStart) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setContentIntent(actionPendingIntent(requestCode = 20))
            .addAction(
                R.mipmap.ic_launcher,
                "Hang Up",
                actionPendingIntent(ACTION_HANGUP_CALL, requestCode = 21)
            )
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(ACTIVE_CALL_NOTIFICATION_ID, notification)
        }
    }

    fun cancelActiveCallNotification() {
        cancelIncomingCallNotification()
        runCatching {
            NotificationManagerCompat.from(context).cancel(ACTIVE_CALL_NOTIFICATION_ID)
        }
    }

    fun showCallFailedNotification(title: String, reason: String) {
        cancelActiveCallNotification()
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALLS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Call ended • $title")
            .setContentText(reason)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(actionPendingIntent(requestCode = 30))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(CALL_EVENT_NOTIFICATION_ID, notification)
        }
    }
}
