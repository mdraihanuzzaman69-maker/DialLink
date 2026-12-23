package com.example.sip

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import kotlin.math.abs

/**
 * Manages call notifications with separate channels:
 * - Incoming calls channel configured with the device's real default calling ringtone, vibration & full-screen intent
 * - Outgoing / ongoing calls channel for clean live call status alerts
 * - Persistent SIP standby channel for the background phoneCall foreground service
 */
class CallNotificationHelper(private val context: Context) {
    companion object {
        const val CHANNEL_INCOMING_CALLS_ID = "diallink_incoming_calls_ringtone"
        const val CHANNEL_ACTIVE_CALLS_ID = "diallink_active_calls_channel"
        const val CHANNEL_OUTGOING_ALERTS_ID = "diallink_outgoing_calls_sound"
        const val CHANNEL_SERVICE_STANDBY_ID = "diallink_service_standby_channel"
        const val CHANNEL_APP_UPDATES_ID = "diallink_app_updates_channel"

        const val SERVICE_NOTIFICATION_ID = 4100
        private const val ACTIVE_CALL_NOTIFICATION_ID = 4101
        private const val INCOMING_CALL_NOTIFICATION_ID = 4102
        private const val CALL_EVENT_NOTIFICATION_ID = 4103
        private const val APP_UPDATE_NOTIFICATION_ID = 4104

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
                description = "Full-screen incoming call alerts with your device's default ringtone"
                setSound(ringtoneUri, ringtoneAudioAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 900L, 700L)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val outgoingAlertChannel = NotificationChannel(
                CHANNEL_OUTGOING_ALERTS_ID,
                "Outgoing SIP Call Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Outgoing call status alerts"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE_STANDBY_ID,
                "SIP Background Calling Service",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps Dial Sip connected so you receive incoming SIP calls in background"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }

            val updateChannel = NotificationChannel(
                CHANNEL_APP_UPDATES_ID,
                "App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a new Dial Sip version is available"
                enableVibration(true)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            nm.createNotificationChannel(incomingChannel)
            nm.createNotificationChannel(outgoingAlertChannel)
            nm.createNotificationChannel(activeChannel)
            nm.createNotificationChannel(serviceChannel)
            nm.createNotificationChannel(updateChannel)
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

    private fun activityPendingIntent(action: String? = null, requestCode: Int = 0): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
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

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, SipForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildServiceNotification(statusText: String): Notification {
        return NotificationCompat.Builder(context, CHANNEL_SERVICE_STANDBY_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Dial Sip")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(activityPendingIntent(requestCode = 5))
            .build()
    }

    private fun buildCallerAvatarIcon(name: String): IconCompat {
        val sizePx = 128
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val palette = intArrayOf(
            Color.parseColor("#B91C1C"),
            Color.parseColor("#047857"),
            Color.parseColor("#1D4ED8"),
            Color.parseColor("#6D28D9"),
            Color.parseColor("#B45309"),
            Color.parseColor("#0F766E")
        )
        val trimmed = name.trim().ifBlank { "?" }
        val bgColor = palette[abs(trimmed.hashCode()) % palette.size]
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, bgPaint)

        val initial = trimmed.first().uppercaseChar().toString()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val y = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, sizePx / 2f, y, textPaint)
        return IconCompat.createWithBitmap(bitmap)
    }

    private fun buildCallerPerson(name: String): Person {
        return Person.Builder()
            .setName(name.ifBlank { "Unknown Caller" })
            .setIcon(buildCallerAvatarIcon(name))
            .setImportant(true)
            .build()
    }

    fun showIncomingCallNotification(
        callerName: String,
        callerNumber: String,
        accountLabel: String = "Dial Sip"
    ) {
        if (!canPostNotifications()) return
        val via = accountLabel.ifBlank { "Dial Sip" }
        val subtitle = if (callerName != callerNumber) {
            "Incoming call via $via • $callerNumber"
        } else {
            "Incoming call via $via"
        }
        val fullScreenIntent = activityPendingIntent(requestCode = 14)
        val answerIntent = activityPendingIntent(ACTION_ANSWER_CALL, requestCode = 11)
        val declineIntent = serviceActionPendingIntent(SipForegroundService.ACTION_DECLINE_CALL, requestCode = 12)
        val callerPerson = buildCallerPerson(callerName.ifBlank { callerNumber })

        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING_CALLS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(callerName.ifBlank { callerNumber })
            .setContentText(subtitle)
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            .setVibrate(longArrayOf(0L, 900L, 700L))
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declineIntent,
                    answerIntent
                )
                    .setAnswerButtonColorHint(Color.parseColor("#10B981"))
                    .setDeclineButtonColorHint(Color.parseColor("#EF4444"))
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
        val hangupIntent = serviceActionPendingIntent(SipForegroundService.ACTION_HANGUP_CALL, requestCode = 21)
        val callerPerson = buildCallerPerson(title)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(if (isOutgoingStart) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent(requestCode = 20))
            .setStyle(
                NotificationCompat.CallStyle.forOngoingCall(
                    callerPerson,
                    hangupIntent
                )
                    .setDeclineButtonColorHint(Color.parseColor("#EF4444"))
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
            .setContentIntent(activityPendingIntent(requestCode = 30))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(CALL_EVENT_NOTIFICATION_ID, notification)
        }
    }

    fun showUpdateAvailableNotification(
        versionName: String,
        message: String,
        downloadUrl: String,
        isMandatory: Boolean
    ) {
        if (!canPostNotifications()) return
        val downloadIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(downloadUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val downloadPendingIntent = PendingIntent.getActivity(
            context,
            41,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openAppIntent = activityPendingIntent(requestCode = 40)
        val title = if (isMandatory) {
            "Dial Sip Update Required (v$versionName)"
        } else {
            "Dial Sip Update Available (v$versionName)"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(!isMandatory)
            .setOngoing(isMandatory)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(if (isMandatory) openAppIntent else downloadPendingIntent)
            .addAction(R.mipmap.ic_launcher, "Update Now", downloadPendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(APP_UPDATE_NOTIFICATION_ID, notification)
        }
    }
}
