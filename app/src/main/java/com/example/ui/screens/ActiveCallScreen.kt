package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.ContactAvatar
import com.example.ui.components.formatCallTimer
import com.example.ui.theme.DarkCallBgBottom
import com.example.ui.theme.DarkCallBgTop
import com.example.ui.theme.EmeraldBadgeText
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LightCallBgBottom
import com.example.ui.theme.LightCallBgTop
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.viewmodel.ActiveCallState
import com.example.viewmodel.CallPhase

@Composable
fun ActiveCallScreen(
    callState: ActiveCallState,
    largeButtons: Boolean = false,
    onToggleMute: () -> Unit,
    onToggleKeypad: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleBluetooth: () -> Unit = {},
    onToggleHold: () -> Unit,
    onToggleRecording: () -> Unit,
    onSendDtmf: (Char) -> Unit,
    onRetrySipCall: () -> Unit,
    onFallbackSimCall: () -> Unit,
    onEndCall: () -> Unit
) {
    BackHandler {
        if (callState.showKeypad) onToggleKeypad() else onEndCall()
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgBrush = Brush.verticalGradient(
        if (isDark) listOf(Color(0xFF1A1E1D), DarkCallBgTop, DarkCallBgBottom)
        else listOf(LightCallBgTop, LightCallBgBottom)
    )

    val isEnding = callState.phase == CallPhase.ENDING
    val isWaiting = callState.phase == CallPhase.CONNECTING || callState.phase == CallPhase.RINGING
    val isLiveAudio = callState.phase == CallPhase.CONNECTED && !callState.isOnHold && !callState.isMuted
    val viaLabel = callState.accountLabel.ifBlank { "Dial Sip" }
    val glowColor = when {
        callState.phase == CallPhase.FAILED || isEnding -> MissedRed
        callState.isOnHold -> HoldAmber
        else -> EmeraldPrimary
    }

    val infiniteTransition = rememberInfiniteTransition(label = "call_motion")
    val ring1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2100, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring1"
    )
    val ring2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2100, delayMillis = 700, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring2"
    )
    val ring3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2100, delayMillis = 1400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring3"
    )
    val breatheScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )
    val recDotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_alpha"
    )

    val showSubtitle = callState.displayName.isNotBlank() &&
        callState.displayName.trim() != callState.phoneNumber.trim()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        // Subtle ambient radial halo behind avatar
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor.copy(alpha = if (isDark) 0.16f else 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.width * 0.68f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.28f),
                radius = size.width * 0.68f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top "Call via <provider>" subtitle
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        append("Call via ")
                    }
                    withStyle(SpanStyle(color = glowColor, fontWeight = FontWeight.SemiBold)) {
                        append(viaLabel)
                    }
                },
                fontFamily = PlusJakartaSansFamily,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Top SIP Status Pill
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (callState.phase == CallPhase.FAILED) {
                    MissedRed.copy(alpha = 0.14f)
                } else {
                    EmeraldContainerLight
                }
            ) {
                Text(
                    text = "SIP • ${callState.transportLabel} (${callState.codecLabel}) • ${stringResource(R.string.status_unencrypted)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (callState.phase == CallPhase.FAILED) MissedRed else EmeraldBadgeText,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Avatar with animated sonar ripples while dialing/ringing, gentle halo when connected
            Box(
                modifier = Modifier.size(196.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isWaiting) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val baseR = 52.dp.toPx()
                        val maxExtra = 46.dp.toPx()
                        listOf(ring1, ring2, ring3).forEach { progress ->
                            val r = baseR + progress * maxExtra
                            val a = (1f - progress) * 0.42f
                            drawCircle(
                                color = EmeraldPrimary.copy(alpha = a),
                                radius = r,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                            drawCircle(
                                color = EmeraldPrimary.copy(alpha = a * 0.2f),
                                radius = r,
                                center = center
                            )
                        }
                    }
                } else if (callState.phase == CallPhase.CONNECTED) {
                    Box(
                        modifier = Modifier
                            .size(126.dp)
                            .scale(breatheScale)
                            .clip(CircleShape)
                            .background(glowColor.copy(alpha = if (callState.isOnHold) 0.16f else 0.14f))
                    )
                }

                ContactAvatar(
                    name = callState.displayName.ifBlank { callState.phoneNumber },
                    size = 104.dp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = callState.displayName.ifBlank { callState.phoneNumber },
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (showSubtitle) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = callState.phoneNumber,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            if (callState.callerInfoLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = callState.callerInfoLabel,
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val statusDisplay = when (callState.phase) {
                CallPhase.CONNECTED -> if (callState.isOnHold) "On hold • ${formatCallTimer(callState.durationSeconds)}"
                else formatCallTimer(callState.durationSeconds)
                CallPhase.ENDING -> callState.statusText.ifBlank { "Call Ended" }
                CallPhase.FAILED -> callState.statusText.ifBlank { "Call failed" }
                else -> callState.statusText.ifBlank { "Calling…" }
            }
            Text(
                text = statusDisplay,
                fontFamily = if (isEnding) PlusJakartaSansFamily else JetBrainsMonoFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (callState.phase == CallPhase.FAILED) 15.sp else 20.sp,
                color = glowColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Live Animated Voice Waveform Equalizer when connected
            AnimatedVisibility(
                visible = callState.phase == CallPhase.CONNECTED,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                LiveCallWaveform(
                    active = isLiveAudio,
                    color = if (callState.isOnHold) HoldAmber else EmeraldPrimary,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }

            if ((callState.isSpeakerOn || callState.isBluetoothOn) && callState.phase != CallPhase.FAILED) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isBluetoothOn) Icons.Filled.BluetoothAudio else Icons.Filled.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (callState.isBluetoothOn) "Bluetooth Audio Active" else "Loud Speaker ON",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (callState.isRecording) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MissedRed.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(recDotAlpha)
                            .clip(CircleShape)
                            .background(MissedRed)
                    )
                    Text(
                        text = "Recording locally",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MissedRed
                    )
                }
            }

            // Helpful Retry / SIM fallback buttons when call fails
            if (callState.phase == CallPhase.FAILED) {
                Spacer(modifier = Modifier.height(22.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onRetrySipCall,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        modifier = Modifier.testTag("call_retry_button")
                    ) {
                        Icon(Icons.Filled.Call, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry SIP")
                    }
                    OutlinedButton(
                        onClick = onFallbackSimCall,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("call_sim_fallback_button")
                    ) {
                        Icon(Icons.Filled.SimCard, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Call via SIM")
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (!isEnding) {
                // Optional In-Call DTMF Keypad Overlay
                AnimatedVisibility(
                    visible = callState.showKeypad,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    InCallDtmfPad(
                        buffer = callState.dtmfBuffer,
                        onDigit = onSendDtmf,
                        modifier = Modifier.padding(bottom = 20.dp)
                    )
                }

                // Optional Bluetooth audio route toggle pill when headset/car audio is connected
                if (callState.isBluetoothConnected || callState.isBluetoothOn) {
                    Surface(
                        onClick = onToggleBluetooth,
                        shape = RoundedCornerShape(20.dp),
                        color = if (callState.isBluetoothOn) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .padding(bottom = 14.dp)
                            .testTag("call_bluetooth_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BluetoothAudio,
                                contentDescription = "Bluetooth audio",
                                tint = if (callState.isBluetoothOn) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (callState.isBluetoothOn) "Bluetooth ON • Tap to switch" else "Route via Bluetooth",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (callState.isBluetoothOn) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 5-button circular action row with smooth spring feedback
                val ctrlSize = if (largeButtons) 64.dp else 58.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    CallControlCircle(
                        icon = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        label = if (callState.isMuted) stringResource(R.string.call_unmute) else stringResource(R.string.call_mute),
                        active = callState.isMuted,
                        buttonSize = ctrlSize,
                        onClick = onToggleMute,
                        testTag = "call_mute_button"
                    )
                    CallControlCircle(
                        icon = Icons.Filled.Dialpad,
                        label = stringResource(R.string.call_keypad),
                        active = callState.showKeypad,
                        buttonSize = ctrlSize,
                        onClick = onToggleKeypad,
                        testTag = "call_keypad_button"
                    )
                    CallControlCircle(
                        icon = if (callState.isSpeakerOn) Icons.Filled.VolumeUp else Icons.Outlined.VolumeUp,
                        label = stringResource(R.string.call_speaker),
                        active = callState.isSpeakerOn,
                        highlightColor = EmeraldPrimary,
                        buttonSize = ctrlSize,
                        onClick = onToggleSpeaker,
                        testTag = "call_speaker_button"
                    )
                    CallControlCircle(
                        icon = if (callState.isOnHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        label = if (callState.isOnHold) stringResource(R.string.call_resume) else stringResource(R.string.call_hold),
                        active = callState.isOnHold,
                        buttonSize = ctrlSize,
                        onClick = onToggleHold,
                        testTag = "call_hold_button"
                    )
                    CallControlCircle(
                        icon = Icons.Filled.FiberManualRecord,
                        label = if (callState.isRecording) stringResource(R.string.call_stop_record) else stringResource(R.string.call_record),
                        active = callState.isRecording,
                        isRecordButton = true,
                        buttonSize = ctrlSize,
                        onClick = onToggleRecording,
                        testTag = "call_record_button"
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Prominent Red End Call / Close Button with soft outer glow
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(MissedRed.copy(alpha = 0.2f))
                    )
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MissedRed)
                            .clickable(onClick = onEndCall)
                            .testTag("call_end_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = stringResource(R.string.call_end),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(96.dp))
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun LiveCallWaveform(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    if (!active) {
        Row(
            modifier = modifier.height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(5) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(color.copy(alpha = 0.35f))
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "voice_wave")
    val barDurations = listOf(420, 560, 390, 610, 470)
    val barMins = listOf(6f, 10f, 14f, 8f, 6f)
    val barMaxs = listOf(18f, 26f, 30f, 24f, 16f)

    Row(
        modifier = modifier.height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        barDurations.forEachIndexed { idx, duration ->
            val animHeight by transition.animateFloat(
                initialValue = barMins[idx],
                targetValue = barMaxs[idx],
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = duration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "wave_bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(animHeight.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color.copy(alpha = 0.9f))
            )
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    isRecordButton: Boolean = false,
    highlightColor: Color? = null,
    buttonSize: androidx.compose.ui.unit.Dp = 58.dp,
    onClick: () -> Unit,
    testTag: String
) {
    val activeBg = highlightColor ?: MaterialTheme.colorScheme.primary
    val bgColor = when {
        isRecordButton && active -> MissedRed
        isRecordButton -> MaterialTheme.colorScheme.surface
        active -> activeBg
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
    }
    val iconColor = when {
        isRecordButton && active -> Color.White
        isRecordButton -> MissedRed
        active -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderMod = if (isRecordButton) {
        Modifier.border(1.5.dp, MissedRed, CircleShape)
    } else if (active && highlightColor != null) {
        Modifier.border(2.dp, highlightColor.copy(alpha = 0.45f), CircleShape)
    } else {
        Modifier
    }
    val scale by animateFloatAsState(
        targetValue = if (active) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "ctrl_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .scale(scale)
                .size(buttonSize)
                .clip(CircleShape)
                .background(bgColor)
                .then(borderMod)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 11.5.sp
            ),
            color = when {
                isRecordButton && active -> MissedRed
                active && highlightColor != null -> highlightColor
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1
        )
    }
}

@Composable
private fun InCallDtmfPad(
    buffer: String,
    onDigit: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = buffer.ifEmpty { "DTMF keypad" },
                fontFamily = JetBrainsMonoFamily,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { d ->
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onDigit(d) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = d.toString(),
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
