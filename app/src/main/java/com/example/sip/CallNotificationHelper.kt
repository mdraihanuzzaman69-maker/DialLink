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
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.remote.AppUpdateChecker
import kotlin.math.abs

/**
 * Manages call notifications with separate channels:
 * - Incoming calls channel configured with the device's real default calling ringtone, vibration & full-screen intent
 * - Outgoing / ongoing calls channel for clean live call status alerts
 * - Persistent SIP standby channel for the background phoneCall foreground service
 */
class CallNotificationHelper(private val context: Context) {
    companion object {
        private const val OLD_CHANNEL_INCOMING_CALLS_ID = "diallink_incoming_calls_ringtone"
        private const val OLD_CHANNEL_INCOMING_CALLS_V2_ID = "diallink_incoming_calls_v2"
        private const val OLD_CHANNEL_INCOMING_CALLS_V3_ID = "diallink_incoming_calls_v3"
        private const val OLD_CHANNEL_INCOMING_CALLS_V4_ID = "diallink_incoming_calls_v4"
        private const val OLD_CHANNEL_INCOMING_CALLS_V5_ID = "diallink_incoming_calls_v5"
        private const val OLD_CHANNEL_INCOMING_CALLS_V6_ID = "diallink_incoming_calls_v6"
        private const val OLD_CHANNEL_INCOMING_CALLS_V7_ID = "diallink_incoming_calls_v7"
        private const val OLD_CHANNEL_INCOMING_CALLS_V8_ID = "diallink_incoming_calls_v8"
        private const val OLD_CHANNEL_INCOMING_CALLS_V9_ID = "diallink_incoming_calls_v9"
        private const val OLD_CHANNEL_INCOMING_FULLSCREEN_V1_ID = "diallink_incoming_fullscreen_v1"
        private const val OLD_CHANNEL_INCOMING_FULLSCREEN_V2_ID = "diallink_incoming_fullscreen_v2"
        const val CHANNEL_INCOMING_CALLS_ID = "diallink_incoming_calls_v10"
        const val CHANNEL_INCOMING_FULLSCREEN_ID = "diallink_incoming_fullscreen_v3"
        const val CHANNEL_MISSED_CALLS_ID = "diallink_missed_calls_v1"
        const val CHANNEL_BLOCKED_CALLS_ID = "diallink_blocked_calls_v1"
        const val CHANNEL_SPAM_CALLS_ID = "diallink_spam_calls_v1"
        const val CHANNEL_RECORDING_ID = "diallink_recording_v1"
        const val CHANNEL_ACTIVE_CALLS_ID = "diallink_active_calls_channel"
        const val CHANNEL_OUTGOING_ALERTS_ID = "diallink_outgoing_calls_sound"
        const val CHANNEL_SERVICE_STANDBY_ID = "diallink_service_standby_channel"
        private const val OLD_CHANNEL_APP_UPDATES_ID = "diallink_app_updates_channel"
        const val CHANNEL_APP_UPDATES_ID = "diallink_app_updates_v2"

        const val SERVICE_NOTIFICATION_ID = 4100
        private const val ACTIVE_CALL_NOTIFICATION_ID = 4101
        private const val INCOMING_CALL_NOTIFICATION_ID = 4102
        private const val CALL_EVENT_NOTIFICATION_ID = 4103
        private const val APP_UPDATE_NOTIFICATION_ID = 4104
        private const val BLOCKED_CALL_NOTIFICATION_ID = 4105
        private const val RECORDING_NOTIFICATION_ID = 4106
        private const val MISSED_REMINDER_NOTIFICATION_ID = 4107
        private const val CALL_WAITING_NOTIFICATION_ID = 4108
        private const val INCOMING_FULLSCREEN_NOTIFICATION_ID = 4109

        const val EXTRA_CALL_ACTION = "diallink_call_action"
        const val EXTRA_INCOMING_CALL = "diallink_incoming_call"
        const val EXTRA_LAUNCHED_FOR_CALL = "diallink_launched_for_call"
        const val EXTRA_CALL_BACK_NUMBER = "diallink_call_back_number"
        const val EXTRA_CALL_BACK_NAME = "diallink_call_back_name"
        const val ACTION_ANSWER_CALL = "answer"
        const val ACTION_DECLINE_CALL = "decline"
        const val ACTION_HANGUP_CALL = "hangup"
        const val ACTION_OPEN_INCOMING_CALL = "open_incoming"
        const val ACTION_CALL_BACK = "call_back"
        const val ACTION_CLEAR_MISSED = "clear_missed"

        private val AVATAR_PALETTE = intArrayOf(
            Color.parseColor("#B91C1C"),
            Color.parseColor("#047857"),
            Color.parseColor("#1D4ED8"),
            Color.parseColor("#6D28D9"),
            Color.parseColor("#B45309"),
            Color.parseColor("#0F766E")
        )
        private val AVATAR_TYPEFACE: Typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        private val BRAND_NOTIFICATION_COLOR: Int = Color.parseColor("#124FA6")
    }

    @Volatile
    private var cachedBrandLogoBitmap: Bitmap? = null

    private fun getBrandLogoBitmap(): Bitmap? {
        cachedBrandLogoBitmap?.let { return it }
        return runCatching {
            val decoded = android.graphics.BitmapFactory.decodeResource(
                context.resources,
                R.drawable.img_nxtsip_icon
            ) ?: return null
            val scaled = if (decoded.width > 128 || decoded.height > 128) {
                Bitmap.createScaledBitmap(decoded, 128, 128, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            cachedBrandLogoBitmap = scaled
            scaled
        }.getOrNull()
    }

    private val avatarIconCache = LruCache<String, IconCompat>(24)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val notifyLock = Any()
    @Volatile
    private var incomingNotifyToken: Long = 0L
    @Volatile
    private var activeIncomingCallId: String = ""
    private val cancelledNotifyCallIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun normalizeCallId(raw: String?): String =
        raw?.trim()?.trim('<', '>', '"')?.lowercase().orEmpty()

    private fun isNotifyCallCancelled(normId: String): Boolean {
        if (normId.isEmpty()) return false
        val at = cancelledNotifyCallIds[normId] ?: return false
        return if (System.currentTimeMillis() - at < 35_000L) {
            true
        } else {
            cancelledNotifyCallIds.remove(normId)
            false
        }
    }

    fun clearCancelledCall(callId: String?) {
        val norm = normalizeCallId(callId)
        if (norm.isNotEmpty()) {
            synchronized(notifyLock) {
                cancelledNotifyCallIds.remove(norm)
            }
        }
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V2_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V3_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V4_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V5_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V6_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V7_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V8_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_CALLS_V9_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_FULLSCREEN_V1_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_INCOMING_FULLSCREEN_V2_ID)
            nm.deleteNotificationChannel(OLD_CHANNEL_APP_UPDATES_ID)

            // Unlocked / lockscreen wake channel: IMPORTANCE_HIGH + real silent-audio ringtone URI
            // (USAGE_NOTIFICATION_RINGTONE) + vibration so Android 10-16 & OEM skins (MIUI/HyperOS,
            // OneUI, ColorOS, OxygenOS, Nothing OS) ALWAYS pop the floating CallStyle heads-up
            // banner when unlocked AND fire fullScreenIntent when locked. PhoneTonePlayer still
            // owns audible ringtone playback exclusively and silences in <5ms on CANCEL.
            val silentRingUri = android.net.Uri.parse(
                "android.resource://${context.packageName}/${R.raw.incoming_silent_pulse}"
            )
            val ringChannelAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val incomingHeadsUpChannel = NotificationChannel(
                CHANNEL_INCOMING_CALLS_ID,
                "Incoming calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming call pop-up banner and lock screen alert"
                setSound(silentRingUri, ringChannelAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 140L, 180L)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            // Locked / full-screen channel: IMPORTANCE_LOW silent ongoing call status notification.
            // Prevents any floating heads-up banner over IncomingCallScreen and avoids stealing audio focus
            // from PhoneTonePlayer's multi-tier lockscreen ringtone engine.
            val incomingFullScreenChannel = NotificationChannel(
                CHANNEL_INCOMING_FULLSCREEN_ID,
                "Incoming calls (Full screen)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lockscreen full-screen incoming call status without floating banner"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val missedCallChannel = NotificationChannel(
                CHANNEL_MISSED_CALLS_ID,
                "Missed calls",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts for missed incoming SIP calls"
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val outgoingAlertChannel = NotificationChannel(
                CHANNEL_OUTGOING_ALERTS_ID,
                "Default",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Outgoing call status and general alerts"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val activeChannel = NotificationChannel(
                CHANNEL_ACTIVE_CALLS_ID,
                "Ongoing calls",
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
                "Background processing",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps NxtSip connected so you receive incoming SIP calls in background"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }

            val updateSoundAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val updateSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val updateChannel = NotificationChannel(
                CHANNEL_APP_UPDATES_ID,
                "App updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a new NxtSip version is available"
                setSound(updateSoundUri, updateSoundAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 250L, 120L, 250L)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val blockedChannel = NotificationChannel(
                CHANNEL_BLOCKED_CALLS_ID,
                "Blocked calls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Silent log notifications for automatically blocked numbers"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }

            val spamChannel = NotificationChannel(
                CHANNEL_SPAM_CALLS_ID,
                "Spam warnings",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts and warnings for suspected spam callers"
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val recordingChannel = NotificationChannel(
                CHANNEL_RECORDING_ID,
                "Call recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when a SIP call is actively being recorded"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            nm.createNotificationChannel(incomingHeadsUpChannel)
            nm.createNotificationChannel(incomingFullScreenChannel)
            nm.createNotificationChannel(missedCallChannel)
            nm.createNotificationChannel(blockedChannel)
            nm.createNotificationChannel(spamChannel)
            nm.createNotificationChannel(recordingChannel)
            nm.createNotificationChannel(outgoingAlertChannel)
            nm.createNotificationChannel(activeChannel)
            nm.createNotificationChannel(serviceChannel)
            nm.createNotificationChannel(updateChannel)
        }
    }

    fun canPostNotifications(): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /**
     * Returns true only when incoming calls can actually peek as a high-priority heads-up banner
     * (notification permission granted, channel not blocked/demoted below IMPORTANCE_HIGH, and
     * DND not blocking all interruptions).
     */
    fun canPostIncomingHeadsUp(): Boolean {
        if (!canPostNotifications()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            val channel = nm.getNotificationChannel(CHANNEL_INCOMING_CALLS_ID)
            if (channel != null && channel.importance < NotificationManager.IMPORTANCE_HIGH) {
                return false
            }
            val filter = nm.currentInterruptionFilter
            if (filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
                filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
            ) {
                return false
            }
        }
        return true
    }

    private fun activityPendingIntent(
        action: String? = null,
        requestCode: Int = 0,
        isIncomingCall: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                if (isIncomingCall && action == null) Intent.FLAG_ACTIVITY_NO_USER_ACTION else 0
            if (action != null) {
                putExtra(EXTRA_CALL_ACTION, action)
            }
            if (isIncomingCall) {
                putExtra(EXTRA_INCOMING_CALL, true)
                putExtra(EXTRA_LAUNCHED_FOR_CALL, true)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isIncomingCall) {
            val options = android.app.ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options.toBundle()
            )
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun receiverActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, SipKeepAliveReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildServiceNotification(statusText: String): Notification {
        return NotificationCompat.Builder(context, CHANNEL_SERVICE_STANDBY_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle("NxtSip")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(activityPendingIntent(requestCode = 5))
            .build()
    }

    private fun buildCallerAvatarIcon(name: String): IconCompat {
        val trimmed = name.trim().ifBlank { "?" }
        val initial = trimmed.first().uppercaseChar().toString()
        val bgColor = AVATAR_PALETTE[abs(trimmed.hashCode()) % AVATAR_PALETTE.size]
        val cacheKey = "$initial|$bgColor"
        avatarIconCache.get(cacheKey)?.let { return it }

        val sizePx = 128
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, bgPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            textAlign = Paint.Align.CENTER
            typeface = AVATAR_TYPEFACE
        }
        val y = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, sizePx / 2f, y, textPaint)
        return IconCompat.createWithBitmap(bitmap).also { avatarIconCache.put(cacheKey, it) }
    }

    private fun buildCallerPerson(name: String): Person {
        return Person.Builder()
            .setName(name.ifBlank { "Unknown Caller" })
            .setIcon(buildCallerAvatarIcon(name))
            .setImportant(true)
            .build()
    }

    /**
     * Posts the incoming call notification:
     * - When [headsUpWithRingtone] is true (phone unlocked, or waking lockscreen without overlay):
     *   uses IMPORTANCE_HIGH channel with real default ringtone + FLAG_INSISTENT (Google Phone style).
     * - When [headsUpWithRingtone] is false (full-screen IncomingCallScreen is already visible):
     *   uses silent IMPORTANCE_DEFAULT channel so NO heads-up banner floats over IncomingCallScreen.
     */
    fun showIncomingCallNotification(
        callerName: String,
        callerNumber: String,
        accountLabel: String = "NxtSip",
        headsUpWithRingtone: Boolean = true,
        isLikelySpam: Boolean = false,
        attachFullScreenIntent: Boolean = false,
        callId: String? = null
    ) {
        if (!canPostNotifications()) return
        val normCallId = normalizeCallId(callId)
        val postToken: Long
        synchronized(notifyLock) {
            if (isNotifyCallCancelled(normCallId)) return
            activeIncomingCallId = normCallId
            postToken = ++incomingNotifyToken
        }
        val via = accountLabel.ifBlank { "NxtSip" }
        val baseTitle = callerName.ifBlank { callerNumber }
        val displayTitle = if (isLikelySpam) "Suspected spam • $baseTitle" else baseTitle
        val subtitle = when {
            isLikelySpam -> "Warning: Likely spam caller via $via • $callerNumber"
            callerName != callerNumber && callerName.isNotBlank() ->
                "Incoming call via $via • $callerNumber"
            else -> "Incoming call via $via"
        }
        val openIncomingIntent = activityPendingIntent(
            action = ACTION_OPEN_INCOMING_CALL,
            requestCode = 14,
            isIncomingCall = true
        )
        val fullScreenIntent = activityPendingIntent(
            action = null,
            requestCode = 15,
            isIncomingCall = true
        )
        val answerIntent = activityPendingIntent(
            action = ACTION_ANSWER_CALL,
            requestCode = 11,
            isIncomingCall = true
        )
        val declineIntent = receiverActionPendingIntent(SipForegroundService.ACTION_DECLINE_CALL, requestCode = 12)
        val callerPerson = buildCallerPerson(displayTitle)

        val channelId = if (headsUpWithRingtone) CHANNEL_INCOMING_CALLS_ID else CHANNEL_INCOMING_FULLSCREEN_ID
        val priority = if (headsUpWithRingtone) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setContentTitle(displayTitle)
            .setContentText(subtitle)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(28_000L)
            .setOnlyAlertOnce(!headsUpWithRingtone)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(priority)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIncomingIntent)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declineIntent,
                    answerIntent
                )
                    .setAnswerButtonColorHint(Color.parseColor("#10B981"))
                    .setDeclineButtonColorHint(Color.parseColor("#EF4444"))
            )
        if (headsUpWithRingtone) {
            // Do NOT call setSilent(true) on heads-up/fullScreenIntent calls — Android suppresses both
            // heads-up peeking and fullScreenIntent launch when setSilent(true) is set.
            builder.setTicker("Incoming call from $displayTitle")
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                val silentUri = android.net.Uri.parse(
                    "android.resource://${context.packageName}/${R.raw.incoming_silent_pulse}"
                )
                @Suppress("DEPRECATION")
                builder.setSound(silentUri, android.media.AudioManager.STREAM_RING)
                builder.setVibrate(longArrayOf(0L, 180L, 140L, 180L))
            }
            if (attachFullScreenIntent) {
                builder.setFullScreenIntent(fullScreenIntent, true)
            }
        } else {
            builder.setSilent(true)
        }
        val notification = builder.build()
        synchronized(notifyLock) {
            if (incomingNotifyToken != postToken || isNotifyCallCancelled(normCallId)) return
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java)
                val compat = NotificationManagerCompat.from(context)
                if (headsUpWithRingtone) {
                    nm?.cancel(INCOMING_FULLSCREEN_NOTIFICATION_ID)
                    compat.cancel(INCOMING_FULLSCREEN_NOTIFICATION_ID)
                    nm?.notify(INCOMING_CALL_NOTIFICATION_ID, notification)
                        ?: compat.notify(INCOMING_CALL_NOTIFICATION_ID, notification)
                } else {
                    // Immediately retract any peeking heads-up banner before posting silent status
                    // so NOTHING ever floats over IncomingCallScreen on the lockscreen.
                    retractHeadsUpBannerLocked(nm, compat)
                    nm?.notify(INCOMING_FULLSCREEN_NOTIFICATION_ID, notification)
                        ?: compat.notify(INCOMING_FULLSCREEN_NOTIFICATION_ID, notification)
                }
            }
        }
    }

    /**
     * Immediately retracts any peeking heads-up notification banner and swaps to a quiet
     * non-peeking status notification on CHANNEL_INCOMING_FULLSCREEN_ID.
     */
    fun replaceWithSilentFullScreenNotification(
        callerName: String,
        callerNumber: String,
        accountLabel: String = "NxtSip",
        isLikelySpam: Boolean = false,
        callId: String? = null
    ) {
        showIncomingCallNotification(
            callerName = callerName,
            callerNumber = callerNumber,
            accountLabel = accountLabel,
            headsUpWithRingtone = false,
            isLikelySpam = isLikelySpam,
            attachFullScreenIntent = false,
            callId = callId
        )
    }

    private fun retractHeadsUpBannerLocked(nm: NotificationManager?, compat: NotificationManagerCompat) {
        runCatching {
            val hadHeadsUp = nm?.activeNotifications?.any { it.id == INCOMING_CALL_NOTIFICATION_ID } == true
            nm?.cancel(INCOMING_CALL_NOTIFICATION_ID)
            compat.cancel(INCOMING_CALL_NOTIFICATION_ID)
            if (hadHeadsUp && nm != null) {
                val flush = NotificationCompat.Builder(context, CHANNEL_SERVICE_STANDBY_ID)
                    .setSmallIcon(R.drawable.ic_stat_nxtsip)
                    .setContentTitle("")
                    .setSilent(true)
                    .setOngoing(false)
                    .setAutoCancel(true)
                    .setTimeoutAfter(1L)
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .build()
                nm.notify(INCOMING_CALL_NOTIFICATION_ID, flush)
                nm.cancel(INCOMING_CALL_NOTIFICATION_ID)
            }
        }
    }

    fun cancelIncomingCallForId(callId: String?) {
        val norm = normalizeCallId(callId)
        val shouldCancel: Boolean
        synchronized(notifyLock) {
            if (norm.isNotEmpty()) {
                val now = System.currentTimeMillis()
                if (cancelledNotifyCallIds.size > 64) {
                    cancelledNotifyCallIds.entries.removeIf { now - it.value > 35_000L }
                }
                cancelledNotifyCallIds[norm] = now
            }
            shouldCancel = norm.isEmpty() || activeIncomingCallId.isEmpty() || activeIncomingCallId == norm
        }
        if (shouldCancel) {
            cancelIncomingCallNotification()
        }
    }

    fun cancelIncomingCallNotification() {
        val cancelToken: Long
        synchronized(notifyLock) {
            cancelToken = ++incomingNotifyToken
            activeIncomingCallId = ""
        }
        fun dismissNow() {
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java)
                val compat = NotificationManagerCompat.from(context)
                nm?.cancel(INCOMING_CALL_NOTIFICATION_ID)
                nm?.cancel(INCOMING_FULLSCREEN_NOTIFICATION_ID)
                compat.cancel(INCOMING_CALL_NOTIFICATION_ID)
                compat.cancel(INCOMING_FULLSCREEN_NOTIFICATION_ID)
            }
        }
        fun forceFlushIfStillActive(checkActive: Boolean = true) {
            if (incomingNotifyToken != cancelToken) return
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val activeIds = nm.activeNotifications.map { it.id }.toSet()
                val stillHeadsUp = !checkActive || INCOMING_CALL_NOTIFICATION_ID in activeIds
                val stillFs = !checkActive || INCOMING_FULLSCREEN_NOTIFICATION_ID in activeIds
                if (stillHeadsUp || stillFs) {
                    // Replace sticky CallStyle banner with a silent 1ms non-ongoing stub & cancel it.
                    val flush = NotificationCompat.Builder(context, CHANNEL_SERVICE_STANDBY_ID)
                        .setSmallIcon(R.drawable.ic_stat_nxtsip)
                        .setContentTitle("")
                        .setSilent(true)
                        .setOngoing(false)
                        .setAutoCancel(true)
                        .setTimeoutAfter(1L)
                        .setPriority(NotificationCompat.PRIORITY_MIN)
                        .build()
                    if (stillHeadsUp) {
                        nm.notify(INCOMING_CALL_NOTIFICATION_ID, flush)
                        nm.cancel(INCOMING_CALL_NOTIFICATION_ID)
                    }
                    if (stillFs) {
                        nm.notify(INCOMING_FULLSCREEN_NOTIFICATION_ID, flush)
                        nm.cancel(INCOMING_FULLSCREEN_NOTIFICATION_ID)
                    }
                }
            }
        }
        dismissNow()
        forceFlushIfStillActive(checkActive = true)
        mainHandler.postDelayed({ forceFlushIfStillActive(checkActive = true) }, 80L)
        mainHandler.postDelayed({ forceFlushIfStillActive(checkActive = true) }, 260L)
        mainHandler.postDelayed({ forceFlushIfStillActive(checkActive = true) }, 750L)
    }

    private fun ensureMissedCallChannel(soundUri: String, vibrateEnabled: Boolean): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return CHANNEL_MISSED_CALLS_ID
        val nm = context.getSystemService(NotificationManager::class.java) ?: return CHANNEL_MISSED_CALLS_ID
        val customChannelId = "diallink_missed_calls_${if (vibrateEnabled) "v" else "nv"}_${abs(soundUri.hashCode()) % 100000}"
        if (nm.getNotificationChannel(customChannelId) != null) {
            return customChannelId
        }
        // Clean up older custom missed-call channels so Android notification settings stay tidy
        runCatching {
            nm.notificationChannels
                .filter { it.id.startsWith("diallink_missed_calls_") && it.id != CHANNEL_MISSED_CALLS_ID && it.id != customChannelId }
                .forEach { nm.deleteNotificationChannel(it.id) }
        }
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val resolvedSound = when {
            soundUri.equals("SILENT", ignoreCase = true) -> null
            soundUri.isNotBlank() -> runCatching { android.net.Uri.parse(soundUri) }.getOrNull()
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }
        val ch = NotificationChannel(
            customChannelId,
            "Missed calls",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts for missed incoming SIP calls"
            setSound(resolvedSound, if (resolvedSound != null) audioAttrs else null)
            enableVibration(vibrateEnabled)
            if (vibrateEnabled) {
                vibrationPattern = longArrayOf(0L, 160L, 100L, 160L)
            }
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
        return customChannelId
    }

    fun showMissedCallNotification(
        callerName: String,
        callerNumber: String,
        missedCount: Int = 1,
        soundUri: String = "",
        vibrateEnabled: Boolean = true
    ) {
        if (!canPostNotifications()) return
        val displayTitle = callerName.ifBlank { callerNumber }
        val countPrefix = if (missedCount > 1) "$missedCount missed calls • Latest: " else "Missed call"
        val text = if (callerName != callerNumber && callerName.isNotBlank()) {
            if (missedCount > 1) "$countPrefix$callerNumber" else "Missed call • $callerNumber"
        } else {
            if (missedCount > 1) "$missedCount missed calls" else "Missed call"
        }
        val callBackIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(EXTRA_CALL_ACTION, ACTION_CALL_BACK)
            putExtra(EXTRA_CALL_BACK_NUMBER, callerNumber)
            putExtra(EXTRA_CALL_BACK_NAME, callerName.takeIf { it.isNotBlank() && it != callerNumber })
        }
        val callBackPendingIntent = PendingIntent.getActivity(
            context,
            32,
            callBackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val clearPendingIntent = activityPendingIntent(ACTION_CLEAR_MISSED, requestCode = 33)
        val channelId = ensureMissedCallChannel(soundUri, vibrateEnabled)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle(displayTitle)
            .setContentText(text)
            .setNumber(missedCount.coerceAtLeast(1))
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent(requestCode = 31))
            .addAction(0, "Call back", callBackPendingIntent)
            .addAction(0, "Clear", clearPendingIntent)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            val resolvedSound = when {
                soundUri.equals("SILENT", ignoreCase = true) -> null
                soundUri.isNotBlank() -> runCatching { android.net.Uri.parse(soundUri) }.getOrNull()
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            builder.setSound(resolvedSound)
            if (vibrateEnabled) {
                builder.setVibrate(longArrayOf(0L, 160L, 100L, 160L))
            }
        }
        val notification = builder.build()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(CALL_EVENT_NOTIFICATION_ID, notification)
        }
    }

    fun showMissedCallReminderNotification(missedCount: Int) {
        if (!canPostNotifications() || missedCount <= 0) return
        val label = if (missedCount == 1) "1 missed call" else "$missedCount missed calls"
        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED_CALLS_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle("Missed call reminder")
            .setContentText("You have $label waiting in NxtSip")
            .setNumber(missedCount)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent(requestCode = 36))
            .addAction(0, "Clear", activityPendingIntent(ACTION_CLEAR_MISSED, requestCode = 37))
            .build()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(MISSED_REMINDER_NOTIFICATION_ID, notification)
        }
    }

    fun cancelMissedCallNotifications() {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(CALL_EVENT_NOTIFICATION_ID)
            nm?.cancel(MISSED_REMINDER_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(CALL_EVENT_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(MISSED_REMINDER_NOTIFICATION_ID)
        }
    }

    fun showActiveCallNotification(title: String, statusText: String, isOutgoingStart: Boolean = false) {
        if (!canPostNotifications()) return
        val channelId = if (isOutgoingStart) CHANNEL_OUTGOING_ALERTS_ID else CHANNEL_ACTIVE_CALLS_ID
        val hangupIntent = receiverActionPendingIntent(SipForegroundService.ACTION_HANGUP_CALL, requestCode = 21)
        val callerPerson = buildCallerPerson(title)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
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

    fun showCallWaitingNotification(callerName: String, callerNumber: String) {
        if (!canPostNotifications()) return
        val title = callerName.ifBlank { callerNumber.ifBlank { "Incoming call" } }
        val subtitle = if (callerName.isNotBlank() && callerName != callerNumber && callerNumber.isNotBlank()) {
            "Call waiting • $callerNumber"
        } else {
            "Call waiting — tap to view"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALLS_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent(requestCode = 24))
            .build()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(CALL_WAITING_NOTIFICATION_ID, notification)
        }
    }

    fun cancelCallWaitingNotification() {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(CALL_WAITING_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(CALL_WAITING_NOTIFICATION_ID)
        }
    }

    fun cancelActiveCallNotification() {
        cancelIncomingCallNotification()
        cancelCallWaitingNotification()
        cancelRecordingNotification()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(ACTIVE_CALL_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(ACTIVE_CALL_NOTIFICATION_ID)
        }
    }

    fun showBlockedCallNotification(callerNumber: String, callerName: String = "") {
        if (!canPostNotifications()) return
        val label = callerName.takeIf { it.isNotBlank() && it != callerNumber } ?: callerNumber
        val notification = NotificationCompat.Builder(context, CHANNEL_BLOCKED_CALLS_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle("Blocked call • $label")
            .setContentText("Automatically declined from your blocked list")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(activityPendingIntent(requestCode = 34))
            .build()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(BLOCKED_CALL_NOTIFICATION_ID, notification)
        }
    }

    fun showRecordingNotification(callerLabel: String) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_RECORDING_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle("Recording call • ${callerLabel.ifBlank { "SIP Call" }}")
            .setContentText("Saved privately on this device")
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(activityPendingIntent(requestCode = 35))
            .build()
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(RECORDING_NOTIFICATION_ID, notification)
        }
    }

    fun cancelRecordingNotification() {
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(RECORDING_NOTIFICATION_ID)
            NotificationManagerCompat.from(context).cancel(RECORDING_NOTIFICATION_ID)
        }
    }

    fun showCallFailedNotification(title: String, reason: String) {
        cancelActiveCallNotification()
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALLS_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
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
        isMandatory: Boolean,
        versionCode: Int = 0,
        sizeLabel: String? = null
    ): Boolean {
        if (!canPostNotifications()) return false
        createChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val ch = nm?.getNotificationChannel(CHANNEL_APP_UPDATES_ID)
            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
        }
        val prefs = context.getSharedPreferences("diallink_update_prefs", Context.MODE_PRIVATE)
        val previousId = prefs.getInt("last_update_notif_id", APP_UPDATE_NOTIFICATION_ID)
        val notifId = if (versionCode > 0) {
            APP_UPDATE_NOTIFICATION_ID + (versionCode % 500)
        } else {
            APP_UPDATE_NOTIFICATION_ID
        }
        // Remove previous version's notification so each new release pops up as a fresh heads-up banner.
        runCatching {
            val nm = NotificationManagerCompat.from(context)
            if (previousId != notifId) nm.cancel(previousId)
            nm.cancel(APP_UPDATE_NOTIFICATION_ID)
        }
        val downloadIntent = AppUpdateChecker.buildDownloadIntent(context, downloadUrl)
        val downloadPendingIntent = PendingIntent.getActivity(
            context,
            41,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openAppIntent = activityPendingIntent(requestCode = 40)
        val displayMessage = if (!sizeLabel.isNullOrBlank() && !message.contains("MB", ignoreCase = true)) {
            "$message ($sizeLabel)"
        } else {
            message
        }
        val title = "NxtSip Update Available (v$versionName)"
        val builder = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES_ID)
            .setSmallIcon(R.drawable.ic_stat_nxtsip)
            .setColor(BRAND_NOTIFICATION_COLOR)
            .setLargeIcon(getBrandLogoBitmap())
            .setContentTitle(title)
            .setContentText(displayMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayMessage))
            .setAutoCancel(!isMandatory)
            .setOngoing(isMandatory)
            .setOnlyAlertOnce(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(if (isMandatory) openAppIntent else downloadPendingIntent)
            .addAction(0, "Update Now", downloadPendingIntent)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            builder.setVibrate(longArrayOf(0L, 250L, 120L, 250L))
        }
        val notification = builder.build()
        return runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm != null) {
                nm.notify(notifId, notification)
            } else {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            }
            prefs.edit().putInt("last_update_notif_id", notifId).apply()
            true
        }.getOrDefault(false)
    }

    fun cancelUpdateNotification() {
        runCatching {
            val prefs = context.getSharedPreferences("diallink_update_prefs", Context.MODE_PRIVATE)
            val lastId = prefs.getInt("last_update_notif_id", APP_UPDATE_NOTIFICATION_ID)
            val nm = NotificationManagerCompat.from(context)
            nm.cancel(lastId)
            nm.cancel(APP_UPDATE_NOTIFICATION_ID)
        }
    }
}
