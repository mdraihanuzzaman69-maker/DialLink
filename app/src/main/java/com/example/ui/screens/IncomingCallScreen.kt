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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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

private val IncomingSurfaceTop = Color(0xFF1A1E1D)
private val IncomingSurfaceMid = Color(0xFF141817)
private val IncomingSurfaceBottom = Color(0xFF0E1110)
private val IncomingPillBg = Color(0xFF2B302F)
private val IncomingAccentMint = Color(0xFF4ADE80)
private val IncomingSoftRed = Color(0xFFF87171)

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
    // Back minimizes the screen so the call keeps ringing in the notification bar while unlocking
    BackHandler {
        if (showQuickReplySheet) {
            showQuickReplySheet = false
        } else {
            (context as? Activity)?.moveTaskToBack(true)
        }
    }

    val callerTitle = callState.displayName.ifBlank { callState.phoneNumber }
    val showNumber = callState.displayName.isNotBlank() &&
        callState.displayName.trim() != callState.phoneNumber.trim()
    val viaLabel = callState.accountLabel.ifBlank { "Dial Sip" }

    val infiniteTransition = rememberInfiniteTransition(label = "incoming_motion")
    val ring1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring1"
    )
    val ring2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 730, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring2"
    )
    val ring3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 1460, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring3"
    )
    val phoneWiggle by infiniteTransition.animateFloat(
        initialValue = -9f,
        targetValue = 9f,
        animationSpec = infiniteRepeatable(tween(190, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "phone_wiggle"
    )
    val knobPulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "knob_pulse"
    )
    val dotPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "dot_phase"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(IncomingSurfaceTop, IncomingSurfaceMid, IncomingSurfaceBottom)
                )
            )
    ) {
        // Subtle atmospheric ambient glow behind caller area
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        EmeraldPrimary.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.width * 0.72f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.28f),
                radius = size.width * 0.72f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // Clean Google Phone-style "Call via <provider> from" header
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)) {
                        append("Call via ")
                    }
                    withStyle(SpanStyle(color = IncomingAccentMint, fontWeight = FontWeight.SemiBold)) {
                        append(viaLabel)
                    }
                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)) {
                        append(" from")
                    }
                },
                fontFamily = PlusJakartaSansFamily,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Prominent Caller Name
            Text(
                text = callerTitle,
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                lineHeight = 42.sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (showNumber) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "SIP ${callState.phoneNumber}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }

            if (callState.callerInfoLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = callState.callerInfoLabel,
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = Color(0xFF93C5FD),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (callState.isLikelySpam) {
                Spacer(modifier = Modifier.height(10.dp))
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
                            tint = IncomingSoftRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Suspected spam caller",
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IncomingSoftRed
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Subtle codec badge
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White.copy(alpha = 0.08f)
            ) {
                Text(
                    text = "HD Voice • ${callState.codecLabel}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = IncomingAccentMint.copy(alpha = 0.92f),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Animated Sonar Ripple Rings + Contact Avatar
            Box(
                modifier = Modifier.size(220.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseRadius = 52.dp.toPx()
                    val maxExtra = 58.dp.toPx()
                    listOf(ring1, ring2, ring3).forEach { progress ->
                        val radius = baseRadius + progress * maxExtra
                        val alpha = (1f - progress) * 0.38f
                        drawCircle(
                            color = IncomingAccentMint.copy(alpha = alpha),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = EmeraldPrimary.copy(alpha = alpha * 0.25f),
                            radius = radius,
                            center = center
                        )
                    }
                }
                ContactAvatar(
                    name = callerTitle,
                    size = 104.dp
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Animated ringing indicator dots
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Ringing",
                    fontFamily = PlusJakartaSansFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = IncomingAccentMint
                )
                repeat(3) { idx ->
                    val active = ((dotPhase * 3f).toInt() % 3) == idx
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .scale(if (active) 1.35f else 0.85f)
                            .alpha(if (active) 1f else 0.35f)
                            .clip(CircleShape)
                            .background(IncomingAccentMint)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1.1f))

            if (quickResponses.isNotEmpty()) {
                Surface(
                    onClick = { showQuickReplySheet = true },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier
                        .padding(bottom = 16.dp)
                        .testTag("incoming_message_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChatBubbleOutline,
                            contentDescription = "Reply with quick message",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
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
            }

            // Google Phone-style Bottom Swipe-or-Tap Pill Control
            IncomingSwipePillControl(
                phoneWiggle = phoneWiggle,
                knobPulse = knobPulse,
                onDecline = onDecline,
                onAnswer = onAnswer
            )

            Spacer(modifier = Modifier.height(22.dp))
        }
    }

    if (showQuickReplySheet) {
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF1E2322),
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
                quickResponses.forEachIndexed { idx, msg ->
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
                            tint = IncomingAccentMint,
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
                    if (idx < quickResponses.lastIndex) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingSwipePillControl(
    phoneWiggle: Float,
    knobPulse: Float,
    onDecline: () -> Unit,
    onAnswer: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxDragPx = with(density) { 96.dp.toPx() }
    val thresholdPx = maxDragPx * 0.72f
    val dragOffset = remember { Animatable(0f) }

    val progress = (dragOffset.value / maxDragPx).coerceIn(-1f, 1f)
    val isDragging = abs(dragOffset.value) > 6f

    val pillColor by animateColorAsState(
        targetValue = when {
            progress < -0.35f -> MissedRed.copy(alpha = 0.28f + (-progress * 0.32f))
            progress > 0.35f -> EmeraldPrimary.copy(alpha = 0.28f + (progress * 0.32f))
            else -> IncomingPillBg
        },
        label = "pill_color"
    )
    val knobColor by animateColorAsState(
        targetValue = when {
            progress < -0.45f -> MissedRed
            progress > 0.45f -> EmeraldPrimary
            else -> Color.White
        },
        label = "knob_color"
    )
    val knobIconColor by animateColorAsState(
        targetValue = when {
            progress < -0.45f || progress > 0.45f -> Color.White
            else -> EmeraldPrimary
        },
        label = "knob_icon_color"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = when {
                progress < -0.45f -> "Release to decline"
                progress > 0.45f -> "Release to answer"
                else -> "Swipe or tap to respond"
            },
            fontFamily = PlusJakartaSansFamily,
            fontSize = 12.sp,
            color = when {
                progress < -0.45f -> IncomingSoftRed
                progress > 0.45f -> IncomingAccentMint
                else -> Color.White.copy(alpha = 0.55f)
            },
            modifier = Modifier.padding(bottom = 12.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 312.dp)
                .height(76.dp)
                .clip(CircleShape)
                .background(pillColor),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Decline Tap Zone
                Box(
                    modifier = Modifier
                        .height(60.dp)
                        .widthIn(min = 96.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDecline)
                        .testTag("incoming_decline_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Decline",
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = if (progress < -0.2f) IncomingSoftRed else Color.White,
                        modifier = Modifier.alpha((1f - (progress.coerceAtLeast(0f) * 1.4f)).coerceIn(0.2f, 1f))
                    )
                }

                // Answer Tap Zone
                Box(
                    modifier = Modifier
                        .height(60.dp)
                        .widthIn(min = 96.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onAnswer)
                        .testTag("incoming_answer_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Answer",
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = if (progress > 0.2f) IncomingAccentMint else Color.White,
                        modifier = Modifier.alpha((1f - ((-progress).coerceAtLeast(0f) * 1.4f)).coerceIn(0.2f, 1f))
                    )
                }
            }

            // Center Draggable Animated Phone Knob
            Box(
                modifier = Modifier
                    .offset { IntOffset(dragOffset.value.roundToInt(), 0) }
                    .scale(if (isDragging) 1.06f else knobPulse)
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(knobColor)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                val next = (dragOffset.value + delta).coerceIn(-maxDragPx, maxDragPx)
                                dragOffset.snapTo(next)
                            }
                        },
                        onDragStopped = {
                            val current = dragOffset.value
                            when {
                                current <= -thresholdPx -> onDecline()
                                current >= thresholdPx -> onAnswer()
                                else -> scope.launch {
                                    dragOffset.animateTo(
                                        0f,
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                }
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (progress < -0.45f) Icons.Filled.CallEnd else Icons.Filled.Call,
                    contentDescription = "Swipe left to decline or right to answer",
                    tint = knobIconColor,
                    modifier = Modifier
                        .size(28.dp)
                        .rotate(if (isDragging) 0f else phoneWiggle)
                )
            }
        }
    }
}
