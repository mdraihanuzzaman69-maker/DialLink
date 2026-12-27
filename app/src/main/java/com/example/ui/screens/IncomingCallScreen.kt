package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CallingCardPhotoAvatar
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.viewmodel.ActiveCallState
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val IncomingDarkBgTop = Color(0xFF282A29)
private val IncomingDarkBgMid = Color(0xFF232524)
private val IncomingDarkBgBottom = Color(0xFF1C1E1D)
private val IncomingDarkTrackBase = Color(0xFF3E403E)

private val IncomingLightBgTop = Color(0xFFE6E8E5)
private val IncomingLightBgMid = Color(0xFFE1E3E0)
private val IncomingLightBgBottom = Color(0xFFDCDDDA)
private val IncomingLightTrackBase = Color(0xFFC6C8C5)

private val IncomingMintDark = Color(0xFF4ADE80)
private val IncomingMintBright = Color(0xFF6EE7B7)
private val IncomingGreenLight = Color(0xFF147D3B)
private val IncomingCoral = Color(0xFFF87171)

private val IncomingTapCoralPill = Color(0xFFEB5A50)
private val IncomingTapGreenPill = Color(0xFF4BB66D)
private val IncomingTapIconDark = Color(0xFF1B1C1B)

private fun formatIncomingNumber(raw: String): String {
    val cleaned = raw.trim()
    val digits = cleaned.filter { it.isDigit() }
    return when {
        digits.startsWith("880") && digits.length == 13 -> "+$digits"
        digits.startsWith("01") && digits.length == 11 ->
            "${digits.substring(0, 5)}-${digits.substring(5)}"
        else -> cleaned
    }
}

private fun inferCountryLabel(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    return when {
        digits.startsWith("880") || (digits.startsWith("01") && digits.length == 11) -> "Bangladesh"
        digits.startsWith("91") && digits.length >= 12 -> "India"
        digits.startsWith("92") && digits.length >= 12 -> "Pakistan"
        digits.startsWith("971") -> "UAE"
        digits.startsWith("966") -> "Saudi Arabia"
        digits.startsWith("44") && digits.length >= 11 -> "United Kingdom"
        digits.startsWith("1") && digits.length == 11 -> "United States / Canada"
        digits.startsWith("60") && digits.length >= 11 -> "Malaysia"
        digits.startsWith("65") && digits.length == 10 -> "Singapore"
        else -> ""
    }
}

@Composable
fun IncomingCallScreen(
    callState: ActiveCallState,
    @Suppress("UNUSED_PARAMETER") quickResponses: List<String> = emptyList(),
    callingCard: com.example.data.local.CallingCard? = null,
    incomingCallGesture: String = "TAP",
    isDarkTheme: Boolean = MaterialTheme.colorScheme.background.red <= 0.5f,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onSendQuickResponse: (String) -> Unit = {}
) {
    val context = LocalContext.current

    BackHandler {
        (context as? Activity)?.moveTaskToBack(true)
    }

    val isTapMode = incomingCallGesture.equals("TAP", ignoreCase = true)
    val effectiveDark = if (callingCard != null) true else isDarkTheme
    val rawNumber = callState.phoneNumber.trim()
    val hasSavedName = callState.displayName.isNotBlank() &&
        callState.displayName.trim() != rawNumber
    val formattedNumber = remember(rawNumber) { formatIncomingNumber(rawNumber) }
    val headlineText = remember(callState.displayName, formattedNumber, hasSavedName) {
        if (hasSavedName) callState.displayName.trim() else formattedNumber
    }
    val subtitleText = remember(callState.callerInfoLabel, formattedNumber, rawNumber, hasSavedName) {
        when {
            callState.callerInfoLabel.isNotBlank() -> callState.callerInfoLabel
            hasSavedName -> if (formattedNumber.isNotBlank()) "Mobile $formattedNumber" else ""
            else -> inferCountryLabel(rawNumber)
        }
    }
    val viaLabel = callState.accountLabel.ifBlank { "Dial Sip" }

    val primaryTextColor = if (effectiveDark) Color.White else Color(0xFF1B1C1B)
    val secondaryTextColor = if (effectiveDark) Color.White.copy(alpha = 0.80f) else Color(0xFF2E302E)
    val carrierAccentColor = if (effectiveDark) IncomingMintDark else IncomingGreenLight

    val infiniteTransition = rememberInfiniteTransition(label = "incoming_anim")
    val ring1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring1"
    )
    val ring2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, delayMillis = 800, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring2"
    )
    val wave1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pill_wave_1"
    )
    val wave2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, delayMillis = 950, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pill_wave_2"
    )
    val knobBreathe by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "knob_breathe"
    )
    val shimmerSweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer_sweep"
    )
    val tapUpwardPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1350, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "tap_upward_phase"
    )

    val bgBrush = remember(callingCard, effectiveDark) {
        when {
            callingCard != null -> Brush.verticalGradient(
                colors = listOf(
                    callingCard.theme.topColor,
                    callingCard.theme.bottomColor,
                    Color(0xFF141516)
                )
            )
            effectiveDark -> Brush.verticalGradient(
                colors = listOf(IncomingDarkBgTop, IncomingDarkBgMid, IncomingDarkBgBottom)
            )
            else -> Brush.verticalGradient(
                colors = listOf(IncomingLightBgTop, IncomingLightBgMid, IncomingLightBgBottom)
            )
        }
    }
    val headlineFont = when (callingCard?.fontStyle) {
        2 -> JetBrainsMonoFamily
        else -> PlusJakartaSansFamily
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(52.dp))

            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = primaryTextColor.copy(alpha = 0.90f), fontWeight = FontWeight.Medium)) {
                        append("Call via ")
                    }
                    withStyle(SpanStyle(color = carrierAccentColor, fontWeight = FontWeight.SemiBold)) {
                        append(viaLabel)
                    }
                    withStyle(SpanStyle(color = primaryTextColor.copy(alpha = 0.90f), fontWeight = FontWeight.Medium)) {
                        append(" from")
                    }
                },
                fontFamily = PlusJakartaSansFamily,
                fontSize = 15.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = callingCard?.displayName?.takeIf { it.isNotBlank() } ?: headlineText,
                fontFamily = headlineFont,
                fontWeight = FontWeight.Medium,
                fontSize = 35.sp,
                lineHeight = 42.sp,
                letterSpacing = (-0.4).sp,
                color = primaryTextColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (callingCard != null && callingCard.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = CircleShape,
                    color = primaryTextColor.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = callingCard.subtitle,
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = callingCard.theme.accentColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
            }

            if (subtitleText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitleText,
                    fontFamily = if (hasSavedName) PlusJakartaSansFamily else PlusJakartaSansFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = secondaryTextColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (callState.isLikelySpam) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MissedRed.copy(alpha = if (effectiveDark) 0.28f else 0.14f),
                    modifier = Modifier.testTag("incoming_spam_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Report,
                            contentDescription = "Suspected spam",
                            tint = if (effectiveDark) IncomingCoral else MissedRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Suspected spam caller",
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (effectiveDark) IncomingCoral else MissedRed
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val cardPhoto = callingCard?.photoUri.orEmpty()
                if (hasSavedName || cardPhoto.isNotBlank()) {
                    Canvas(modifier = Modifier.size(210.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val baseR = 52.dp.toPx()
                        val expand = 48.dp.toPx()
                        listOf(ring1, ring2).forEach { p ->
                            val r = baseR + p * expand
                            val a = (1f - p) * if (effectiveDark) 0.26f else 0.30f
                            drawCircle(
                                color = carrierAccentColor.copy(alpha = a),
                                radius = r,
                                center = c,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                    if (cardPhoto.isNotBlank()) {
                        CallingCardPhotoAvatar(
                            photoPath = cardPhoto,
                            fallbackName = callingCard?.displayName?.ifBlank { headlineText } ?: headlineText,
                            size = 112.dp
                        )
                    } else {
                        ContactAvatar(
                            name = callState.displayName,
                            size = 104.dp
                        )
                    }
                }
            }

            if (isTapMode) {
                IncomingTapControls(
                    isDarkTheme = effectiveDark,
                    upwardPhase = tapUpwardPhase,
                    onDecline = onDecline,
                    onAnswer = onAnswer
                )
                Spacer(modifier = Modifier.height(52.dp))
            } else {
                IncomingSwipePillControl(
                    isDarkTheme = effectiveDark,
                    wave1 = wave1,
                    wave2 = wave2,
                    knobBreathe = knobBreathe,
                    shimmerSweep = shimmerSweep,
                    onDecline = onDecline,
                    onAnswer = onAnswer
                )
                Spacer(modifier = Modifier.height(64.dp))
            }
        }
    }
}

@Composable
private fun IncomingTapControls(
    isDarkTheme: Boolean,
    upwardPhase: Float,
    onDecline: () -> Unit,
    onAnswer: () -> Unit
) {
    val labelColor = if (isDarkTheme) Color.White else Color(0xFF1B1C1B)
    // Smooth upward bounce curve (rises smoothly toward the top to invite upward swipe or tap)
    val bounceCurve = sin(upwardPhase * PI).toFloat()
    val floatOffsetDp = -12f * bounceCurve

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 310.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        IncomingUpwardActionButton(
            label = "Decline",
            icon = Icons.Filled.CallEnd,
            contentDescription = "Decline call",
            pillColor = IncomingTapCoralPill,
            iconTint = IncomingTapIconDark,
            labelColor = labelColor,
            idleFloatDp = floatOffsetDp * 0.65f,
            chevronPhase = upwardPhase,
            testTag = "incoming_decline_button",
            onAction = onDecline
        )
        IncomingUpwardActionButton(
            label = "Answer",
            icon = Icons.Filled.Call,
            contentDescription = "Answer call",
            pillColor = IncomingTapGreenPill,
            iconTint = IncomingTapIconDark,
            labelColor = labelColor,
            idleFloatDp = floatOffsetDp,
            chevronPhase = upwardPhase,
            testTag = "incoming_answer_button",
            onAction = onAnswer
        )
    }
}

@Composable
private fun IncomingUpwardActionButton(
    label: String,
    icon: ImageVector,
    contentDescription: String,
    pillColor: Color,
    iconTint: Color,
    labelColor: Color,
    idleFloatDp: Float,
    chevronPhase: Float,
    testTag: String,
    onAction: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxUpDragPx = with(density) { 104.dp.toPx() }
    val triggerThresholdPx = with(density) { 52.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }
    var crossed by remember { mutableStateOf(false) }
    val isDragging = abs(dragOffsetY.value) > 4f
    val idleFloatPx = with(density) { idleFloatDp.dp.toPx() }
    val effectiveTranslationY = if (isDragging) dragOffsetY.value else idleFloatPx

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(104.dp)
    ) {
        // Subtle upward chevron trail indicating upward swipe motion
        Box(
            modifier = Modifier
                .height(26.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = null,
                tint = pillColor.copy(alpha = if (isDragging) 0.9f else (0.35f + 0.45f * sin(chevronPhase * PI).toFloat())),
                modifier = Modifier
                    .size(22.dp)
                    .offset(y = (-6f * chevronPhase).dp)
            )
        }

        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onAction()
            },
            shape = CircleShape,
            color = pillColor,
            shadowElevation = if (isDragging) 8.dp else 4.dp,
            modifier = Modifier
                .width(86.dp)
                .height(66.dp)
                .graphicsLayer {
                    translationY = effectiveTranslationY
                    val dragScale = if (isDragging) 1.06f else 1f
                    scaleX = dragScale
                    scaleY = dragScale
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        scope.launch {
                            val next = (dragOffsetY.value + delta).coerceIn(-maxUpDragPx, 16f)
                            val nowCrossed = next <= -triggerThresholdPx
                            if (nowCrossed && !crossed) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            crossed = nowCrossed
                            dragOffsetY.snapTo(next)
                        }
                    },
                    onDragStopped = {
                        val current = dragOffsetY.value
                        crossed = false
                        if (current <= -triggerThresholdPx) {
                            onAction()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    }
                )
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(29.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = label,
            fontFamily = PlusJakartaSansFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = labelColor
        )
    }
}

@Composable
private fun IncomingSwipePillControl(
    isDarkTheme: Boolean,
    wave1: Float,
    wave2: Float,
    knobBreathe: Float,
    shimmerSweep: Float,
    onDecline: () -> Unit,
    onAnswer: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxDragPx = with(density) { 106.dp.toPx() }
    val thresholdPx = maxDragPx * 0.60f
    val dragOffset = remember { Animatable(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    val progress = (dragOffset.value / maxDragPx).coerceIn(-1f, 1f)
    val absProgress = abs(progress)
    val isDragging = abs(dragOffset.value) > 4f

    val trackBase = if (isDarkTheme) IncomingDarkTrackBase else IncomingLightTrackBase
    val declineTargetTrack = if (isDarkTheme) Color(0xFF632828) else Color(0xFFE7B6B4)
    val answerTargetTrack = if (isDarkTheme) Color(0xFF1D5435) else Color(0xFFB5DFC2)
    val labelBaseColor = if (isDarkTheme) Color.White else Color(0xFF1B1C1B)
    val declineActiveColor = if (isDarkTheme) IncomingCoral else MissedRed
    val answerActiveColor = if (isDarkTheme) IncomingMintBright else IncomingGreenLight
    val knobIdleIconColor = if (isDarkTheme) Color(0xFF28A44E) else IncomingGreenLight

    val trackColor = when {
        progress < 0f -> lerp(trackBase, declineTargetTrack, (-progress).coerceIn(0f, 1f))
        progress > 0f -> lerp(trackBase, answerTargetTrack, progress.coerceIn(0f, 1f))
        else -> trackBase
    }
    val knobColor by animateColorAsState(
        targetValue = when {
            progress < -0.52f -> MissedRed
            progress > 0.52f -> EmeraldPrimary
            else -> Color.White
        },
        label = "knob_color"
    )
    val knobIconColor by animateColorAsState(
        targetValue = when {
            progress < -0.52f || progress > 0.52f -> Color.White
            else -> knobIdleIconColor
        },
        label = "knob_icon_color"
    )
    val declineTextColor = lerp(labelBaseColor, declineActiveColor, (-progress * 1.6f).coerceIn(0f, 1f))
    val answerTextColor = lerp(labelBaseColor, answerActiveColor, (progress * 1.6f).coerceIn(0f, 1f))
    val subtleIdleNudgePx = with(density) { (sin(shimmerSweep * 2.0 * PI) * 2.5).toFloat().dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 318.dp)
            .height(78.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = size.height
            val cx = size.width / 2f + dragOffset.value
            val cy = h / 2f

            if (!isDragging) {
                val baseHalfW = 39.dp.toPx()
                val maxExpandX = (size.width / 2f) - baseHalfW + 8.dp.toPx()
                val baseH = 58.dp.toPx()
                val maxExpandH = h - baseH

                val waveColor = if (isDarkTheme) Color.White else Color.White
                listOf(wave1, wave2).forEach { w ->
                    val halfW = baseHalfW + w * maxExpandX
                    val curH = baseH + w * maxExpandH
                    val alpha = ((1f - w) * (1f - w)) * if (isDarkTheme) 0.24f else 0.42f
                    val topLeft = Offset(cx - halfW, cy - curH / 2f)
                    drawRoundRect(
                        color = waveColor.copy(alpha = alpha),
                        topLeft = topLeft,
                        size = Size(halfW * 2f, curH),
                        cornerRadius = CornerRadius(curH / 2f, curH / 2f)
                    )
                }

                val sweepR = (size.width * 0.16f) + (shimmerSweep * size.width * 0.42f)
                val sweepAlpha = (1f - shimmerSweep) * if (isDarkTheme) 0.18f else 0.30f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = sweepAlpha), Color.Transparent),
                        center = Offset(cx - sweepR * 0.72f, cy),
                        radius = 64.dp.toPx()
                    ),
                    radius = 64.dp.toPx(),
                    center = Offset(cx - sweepR * 0.72f, cy)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = sweepAlpha), Color.Transparent),
                        center = Offset(cx + sweepR * 0.72f, cy),
                        radius = 64.dp.toPx()
                    ),
                    radius = 64.dp.toPx(),
                    center = Offset(cx + sweepR * 0.72f, cy)
                )
            } else {
                val dragGlowColor = if (progress < 0f) {
                    IncomingCoral.copy(alpha = 0.24f + absProgress * 0.28f)
                } else {
                    IncomingMintDark.copy(alpha = 0.24f + absProgress * 0.28f)
                }
                drawCircle(
                    color = dragGlowColor,
                    radius = 48.dp.toPx(),
                    center = Offset(cx, cy)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .height(64.dp)
                    .widthIn(min = 102.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDecline)
                    .testTag("incoming_decline_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Decline",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    color = declineTextColor,
                    modifier = Modifier.graphicsLayer {
                        alpha = (1f - (progress.coerceAtLeast(0f) * 1.5f)).coerceIn(0.18f, 1f)
                    }
                )
            }

            Box(
                modifier = Modifier
                    .height(64.dp)
                    .widthIn(min = 102.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onAnswer)
                    .testTag("incoming_answer_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Answer",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    color = answerTextColor,
                    modifier = Modifier.graphicsLayer {
                        alpha = (1f - ((-progress).coerceAtLeast(0f) * 1.5f)).coerceIn(0.18f, 1f)
                    }
                )
            }
        }

        val idleScale = 1f + knobBreathe * 0.045f
        val thumbScale = if (isDragging) 1.07f else idleScale
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = if (isDragging) dragOffset.value else dragOffset.value + subtleIdleNudgePx
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .width(78.dp)
                .height(58.dp)
                .shadow(elevation = if (isDragging) 8.dp else 4.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(knobColor)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        scope.launch {
                            val next = (dragOffset.value + delta).coerceIn(-maxDragPx, maxDragPx)
                            val nowCrossed = abs(next) >= thresholdPx
                            if (nowCrossed && !crossedThreshold) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            crossedThreshold = nowCrossed
                            dragOffset.snapTo(next)
                        }
                    },
                    onDragStopped = {
                        val current = dragOffset.value
                        crossedThreshold = false
                        when {
                            current <= -thresholdPx -> onDecline()
                            current >= thresholdPx -> onAnswer()
                            else -> scope.launch {
                                dragOffset.animateTo(
                                    0f,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (progress < -0.4f) Icons.Filled.CallEnd else Icons.Filled.Call,
                contentDescription = "Swipe left to decline or right to answer",
                tint = knobIconColor,
                modifier = Modifier
                    .size(27.dp)
                    .graphicsLayer {
                        rotationZ = if (isDragging) progress * 14f else (knobBreathe - 0.5f) * 6f
                    }
            )
        }
    }
}
