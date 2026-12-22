package com.example.sip

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Manages call status notifications for active, failed, and ended SIP calls.
 */
class CallNotificationHelper(private val context: Context) {
    companion object {
        const val CHANNEL_CALLS_ID = "diallink_calls_channel"
        private const val ACTIVE_CALL_NOTIFICATION_ID = 4101
        private const val CALL_EVENT_NOTIFICATION_ID = 4102
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_CALLS_ID,
                "SIP Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Shows active and recent DialLink SIP call alerts"
                setShowBadge(true)
            }
            nm.createNotificationChannel(channel)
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

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showActiveCallNotification(title: String, statusText: String) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppPendingIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(ACTIVE_CALL_NOTIFICATION_ID, notification)
        }
    }

    fun cancelActiveCallNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ACTIVE_CALL_NOTIFICATION_ID)
        }
    }

    fun showCallFailedNotification(title: String, reason: String) {
        cancelActiveCallNotification()
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Call ended • $title")
            .setContentText(reason)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openAppPendingIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(CALL_EVENT_NOTIFICATION_ID, notification)
        }
    }
}
