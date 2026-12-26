package com.example.sip

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Native WindowManager floating heads-up incoming call banner for unlocked screens.
 * Never launches MainActivity on show or Decline — only opens the app on Answer or body tap.
 */
class IncomingCallPopupOverlay(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val lock = Any()
    private var currentView: View? = null
    @Volatile
    private var activeCallId: String = ""
    @Volatile
    private var sessionToken: Long = 0L
    private val cancelledCallIds = ConcurrentHashMap<String, Long>()

    private fun normalizeId(raw: String?): String =
        raw?.trim()?.trim('<', '>', '"')?.lowercase().orEmpty()

    private fun isCancelled(normId: String): Boolean {
        if (normId.isEmpty()) return false
        val at = cancelledCallIds[normId] ?: return false
        return if (System.currentTimeMillis() - at < 180_000L) {
            true
        } else {
            cancelledCallIds.remove(normId)
            false
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics
    ).toInt()

    fun canShow(): Boolean =
        windowManager != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context))

    fun show(
        callId: String,
        callerName: String,
        callerNumber: String,
        accountLabel: String,
        isLikelySpam: Boolean,
        onAnswer: () -> Unit,
        onDecline: () -> Unit,
        onExpand: () -> Unit
    ): Boolean {
        if (!canShow()) return false
        val normId = normalizeId(callId)
        val token: Long
        synchronized(lock) {
            if (isCancelled(normId)) return false
            activeCallId = normId
            token = ++sessionToken
        }

        mainHandler.post {
            val stillValid = synchronized(lock) {
                sessionToken == token && !isCancelled(normId)
            }
            if (!stillValid) return@post
            removeViewImmediate()
            runCatching {
                val view = buildPopupView(
                    callerName = callerName,
                    callerNumber = callerNumber,
                    accountLabel = accountLabel,
                    isLikelySpam = isLikelySpam,
                    onAnswer = {
                        dismiss()
                        onAnswer()
                    },
                    onDecline = {
                        cancelForCall(callId)
                        onDecline()
                    },
                    onExpand = {
                        dismiss()
                        onExpand()
                    }
                )
                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dp(10)
                }
                view.alpha = 0f
                view.translationY = -dp(90).toFloat()
                windowManager?.addView(view, params)
                synchronized(lock) {
                    if (sessionToken != token || isCancelled(normId)) {
                        runCatching { windowManager?.removeViewImmediate(view) }
                        return@post
                    }
                    currentView = view
                }
                view.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(190L)
                    .start()
            }.onFailure {
                synchronized(lock) {
                    if (sessionToken == token) {
                        activeCallId = ""
                    }
                }
            }
        }
        return true
    }

    fun cancelForCall(callId: String?) {
        val norm = normalizeId(callId)
        val shouldDismiss: Boolean
        synchronized(lock) {
            if (norm.isNotEmpty()) {
                val now = System.currentTimeMillis()
                if (cancelledCallIds.size > 64) {
                    cancelledCallIds.entries.removeIf { now - it.value > 180_000L }
                }
                cancelledCallIds[norm] = now
            }
            shouldDismiss = norm.isEmpty() || activeCallId.isEmpty() || activeCallId == norm
        }
        if (shouldDismiss) {
            dismiss()
        }
    }

    fun dismiss() {
        synchronized(lock) {
            sessionToken++
            activeCallId = ""
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeViewImmediate()
        } else {
            mainHandler.post { removeViewImmediate() }
        }
    }

    private fun removeViewImmediate() {
        val view: View?
        synchronized(lock) {
            view = currentView
            currentView = null
        }
        if (view != null) {
            runCatching { view.animate().cancel() }
            runCatching { windowManager?.removeViewImmediate(view) }
        }
    }

    private fun buildPopupView(
        callerName: String,
        callerNumber: String,
        accountLabel: String,
        isLikelySpam: Boolean,
        onAnswer: () -> Unit,
        onDecline: () -> Unit,
        onExpand: () -> Unit
    ): View {
        val root = FrameLayout(context).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor(if (isLikelySpam) "#321C1D" else "#1F2226"))
            setStroke(dp(1), Color.parseColor(if (isLikelySpam) "#7F1D1D" else "#383C42"))
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            elevation = dp(12).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { onExpand() }
        }

        // Header row: Avatar + Name/Subtitle
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val displayTitle = callerName.ifBlank { callerNumber.ifBlank { "Unknown Caller" } }
        val viaLabel = accountLabel.ifBlank { "Dial Sip" }
        val subtitleText = when {
            isLikelySpam -> "Suspected spam • $viaLabel • $callerNumber"
            callerName.isNotBlank() && callerName != callerNumber && callerNumber.isNotBlank() ->
                "Incoming via $viaLabel • $callerNumber"
            else -> "Incoming call via $viaLabel"
        }

        val palette = intArrayOf(
            Color.parseColor("#B91C1C"),
            Color.parseColor("#047857"),
            Color.parseColor("#1D4ED8"),
            Color.parseColor("#6D28D9"),
            Color.parseColor("#B45309"),
            Color.parseColor("#0F766E")
        )
        val avatarBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (isLikelySpam) Color.parseColor("#DC2626") else palette[abs(displayTitle.hashCode()) % palette.size])
        }
        val avatar = TextView(context).apply {
            text = displayTitle.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = avatarBg
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                marginEnd = dp(12)
            }
        }

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(context).apply {
            text = displayTitle
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val subView = TextView(context).apply {
            text = subtitleText
            setTextColor(Color.parseColor(if (isLikelySpam) "#FCA5A5" else "#B8BDC5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
        }
        textCol.addView(titleView)
        textCol.addView(subView)

        headerRow.addView(avatar)
        headerRow.addView(textCol)
        card.addView(headerRow)

        // Action row: Decline | Answer
        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        }

        val declineBtn = buildPillButton(
            label = "Decline",
            bgColor = Color.parseColor("#E5484D"),
            onClick = onDecline
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(6)
            }
        }
        val answerBtn = buildPillButton(
            label = "Answer",
            bgColor = Color.parseColor("#10B981"),
            onClick = onAnswer
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(6)
            }
        }
        actionRow.addView(declineBtn)
        actionRow.addView(answerBtn)
        card.addView(actionRow)

        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return root
    }

    private fun buildPillButton(label: String, bgColor: Int, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(bgColor)
        }
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = bg
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }
}
