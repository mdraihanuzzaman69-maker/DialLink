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
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.viewmodel.ActiveCallState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val IncomingBgTop = Color(0xFF282A29)
private val IncomingBgMid = Color(0xFF222423)
private val IncomingBgBottom = Color(0xFF1C1E1D)
private val IncomingPillSurface = Color(0xFF353837)
private val IncomingMessageBg = Color(0xFF383B3A)
private val IncomingMint = Color(0xFF4ADE80)
private val IncomingMintBright = Color(0xFF6EE7B7)
private val IncomingCoral = Color(0xFFF87171)

private val DefaultQuickReplies = listOf(
    "Can't talk now. What's up?",
    "I'll call you right back.",
    "In a meeting, text me please."
)

private fun formatIncomingNumber(raw: String): String {
    val cleaned = raw.trim()
    val digits = cleaned.filter { it.isDigit() }
    return when {
        digits.startsWith("880") && digits.length == 13 ->
            "+880 ${digits.substring(3, 7)}-${digits.substring(7)}"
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingCallScreen(
    callState: ActiveCallState,
    quickResponses: List<String> = emptyList(),
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onSendQuickResponse: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var showQuickReplySheet by remember { mutableStateOf(false) }

    BackHandler {
        if (showQuickReplySheet) {
            showQuickReplySheet = false
        } else {
            (context as? Activity)?.moveTaskToBack(true)
        }
    }

    val rawNumber = callState.phoneNumber.trim()
    val hasSavedName = callState.displayName.isNotBlank() &&
        callState.displayName.trim() != rawNumber
    val headlineText = remember(callState.displayName, rawNumber) {
        if (hasSavedName) callState.displayName.trim() else formatIncomingNumber(rawNumber)
    }
    val subtitleText = remember(callState.callerInfoLabel, rawNumber, hasSavedName) {
        when {
            callState.callerInfoLabel.isNotBlank() -> callState.callerInfoLabel
            hasSavedName -> formatIncomingNumber(rawNumber)
            else -> inferCountryLabel(rawNumber)
        }
    }
    val viaLabel = callState.accountLabel.ifBlank { "Dial Sip" }
    val replyOptions = quickResponses.ifEmpty { DefaultQuickReplies }

    val infiniteTransition = rememberInfiniteTransition(label = "google_incoming_anim")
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
    val knobPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "knob_pulse"
    )
    val phoneWiggle by infiniteTransition.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(tween(210, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "phone_wiggle"
    )
    val chevronWave by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "chevron_wave"
    )

    val bgBrush = remember {
        Brush.verticalGradient(colors = listOf(IncomingBgTop, IncomingBgMid, IncomingBgBottom))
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
            Spacer(modifier = Modifier.height(48.dp))

            // Clean Google Phone header: "Call via <provider> from"
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Medium)) {
                        append("Call via ")
                    }
                    withStyle(SpanStyle(color = IncomingMint, fontWeight = FontWeight.SemiBold)) {
                        append(viaLabel)
                    }
                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Medium)) {
                        append(" from")
                    }
                },
                fontFamily = PlusJakartaSansFamily,
                fontSize = 15.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Big crisp caller number or saved name
            Text(
                text = headlineText,
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 35.sp,
                lineHeight = 42.sp,
                letterSpacing = (-0.4).sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (subtitleText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitleText,
                    fontFamily = if (hasSavedName) JetBrainsMonoFamily else PlusJakartaSansFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (callState.isLikelySpam) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MissedRed.copy(alpha = 0.24f),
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
                            tint = IncomingCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Suspected spam caller",
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IncomingCoral
                        )
                    }
                }
            }

            // Spacious middle canvas with ultra-clean breathing ring animation
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (hasSavedName) {
                    Canvas(modifier = Modifier.size(210.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val baseR = 52.dp.toPx()
                        val expand = 48.dp.toPx()
                        listOf(ring1, ring2).forEach { p ->
                            val r = baseR + p * expand
                            val a = (1f - p) * 0.26f
                            drawCircle(
                                color = IncomingMint.copy(alpha = a),
                                radius = r,
                                center = c,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                    ContactAvatar(
                        name = callState.displayName,
                        size = 104.dp
                    )
                } else {
                    // Airy minimalist pulse echoing the clean Google Phone screen in the user's screenshots
                    Canvas(modifier = Modifier.size(200.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        listOf(ring1, ring2).forEach { p ->
                            val r = 24.dp.toPx() + p * 74.dp.toPx()
                            val a = (1f - p) * 0.14f
                            drawCircle(
                                color = IncomingMint.copy(alpha = a),
                                radius = r,
                                center = c,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                }
            }

            // Floating "Message" pill right above the slider (exact Google Phone placement)
            Surface(
                onClick = { showQuickReplySheet = true },
                shape = CircleShape,
                color = IncomingMessageBg,
                modifier = Modifier
                    .padding(bottom = 26.dp)
                    .testTag("incoming_message_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChatBubbleOutline,
                        contentDescription = "Reply with quick message",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Message",
                        fontFamily = PlusJakartaSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }

            // Smooth, glitch-free horizontal Decline / Answer pill slider
            IncomingSwipePillControl(
                knobPulse = knobPulse,
                phoneWiggle = phoneWiggle,
                chevronWave = chevronWave,
                onDecline = onDecline,
                onAnswer = onAnswer
            )

            Spacer(modifier = Modifier.height(52.dp))
        }
    }

    if (showQuickReplySheet) {
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF262928),
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Decline with quick message",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                replyOptions.forEachIndexed { idx, msg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showQuickReplySheet = false
                                onSendQuickResponse(msg)
                            }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                            .testTag("quick_reply_option_$idx"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChatBubbleOutline,
                            contentDescription = null,
                            tint = IncomingMint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = msg,
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                    if (idx < replyOptions.lastIndex) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingSwipePillControl(
    knobPulse: Float,
    phoneWiggle: Float,
    chevronWave: Float,
    onDecline: () -> Unit,
    onAnswer: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxDragPx = with(density) { 104.dp.toPx() }
    val thresholdPx = maxDragPx * 0.68f
    val dragOffset = remember { Animatable(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    val progress = (dragOffset.value / maxDragPx).coerceIn(-1f, 1f)
    val absProgress = abs(progress)
    val isDragging = abs(dragOffset.value) > 4f

    val trackColor = when {
        progress < 0f -> lerp(IncomingPillSurface, Color(0xFF4F2A2A), (-progress).coerceIn(0f, 1f))
        progress > 0f -> lerp(IncomingPillSurface, Color(0xFF204532), progress.coerceIn(0f, 1f))
        else -> IncomingPillSurface
    }
    val knobColor by animateColorAsState(
        targetValue = when {
            progress < -0.5f -> MissedRed
            progress > 0.5f -> EmeraldPrimary
            else -> Color.White
        },
        label = "knob_color"
    )
    val knobIconColor by animateColorAsState(
        targetValue = when {
            progress < -0.5f || progress > 0.5f -> Color.White
            else -> EmeraldPrimary
        },
        label = "knob_icon_color"
    )
    val declineTextColor = lerp(Color.White, IncomingCoral, (-progress * 1.6f).coerceIn(0f, 1f))
    val answerTextColor = lerp(Color.White, IncomingMintBright, (progress * 1.6f).coerceIn(0f, 1f))

    val leftChevronAlpha = if (isDragging) 0f else (0.18f + 0.34f * abs(chevronWave - 0.5f) * 2f)
    val rightChevronAlpha = if (isDragging) 0f else (0.18f + 0.34f * abs(((chevronWave + 0.5f) % 1f) - 0.5f) * 2f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 324.dp)
            .height(74.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.Center
    ) {
        // Subtle animated concentric breathing ring strictly clipped inside the pill (zero dark oval glitch!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val knobCenter = Offset(size.width / 2f + dragOffset.value, size.height / 2f)
            val baseR = 29.dp.toPx()
            val haloR = baseR + (if (isDragging) 7.dp.toPx() else (3.dp.toPx() + knobPulse * 7.dp.toPx()))
            val haloColor = when {
                progress < -0.25f -> IncomingCoral.copy(alpha = 0.22f + absProgress * 0.22f)
                progress > 0.25f -> IncomingMint.copy(alpha = 0.22f + absProgress * 0.22f)
                else -> Color.White.copy(alpha = 0.08f + knobPulse * 0.07f)
            }
            drawCircle(
                color = haloColor,
                radius = haloR,
                center = knobCenter
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Decline tap zone + subtle chevron hint
            Box(
                modifier = Modifier
                    .height(62.dp)
                    .widthIn(min = 104.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDecline)
                    .testTag("incoming_decline_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.alpha((1f - (progress.coerceAtLeast(0f) * 1.5f)).coerceIn(0.15f, 1f))
                ) {
                    Text(
                        text = "Decline",
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = declineTextColor
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronLeft,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = leftChevronAlpha),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Answer tap zone + subtle chevron hint
            Box(
                modifier = Modifier
                    .height(62.dp)
                    .widthIn(min = 104.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onAnswer)
                    .testTag("incoming_answer_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.alpha((1f - ((-progress).coerceAtLeast(0f) * 1.5f)).coerceIn(0.15f, 1f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = rightChevronAlpha),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Answer",
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = answerTextColor
                    )
                }
            }
        }

        // Smooth center draggable white knob with subtle breathing scale & ring wiggle
        Box(
            modifier = Modifier
                .offset { IntOffset(dragOffset.value.roundToInt(), 0) }
                .scale(if (isDragging) 1.05f else (1f + knobPulse * 0.045f))
                .size(58.dp)
                .shadow(elevation = if (isDragging) 6.dp else 3.dp, shape = CircleShape)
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
                    .size(26.dp)
                    .rotate(if (isDragging) 0f else phoneWiggle)
            )
        }
    }
}
