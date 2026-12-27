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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.ContactAvatar
import com.example.ui.components.formatCallTimer
import com.example.ui.theme.DarkCallBgBottom
import com.example.ui.theme.DarkCallBgTop
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LightCallBgBottom
import com.example.ui.theme.LightCallBgTop
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.viewmodel.ActiveCallState
import com.example.viewmodel.CallPhase

private val GoogleEndCallRed = Color(0xFFD93025)
private val GoogleAnswerGreen = Color(0xFF1A7F3C)

@Composable
fun ActiveCallScreen(
    callState: ActiveCallState,
    largeButtons: Boolean = false,
    rttEnabled: Boolean = false,
    onToggleMute: () -> Unit,
    onToggleKeypad: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleBluetooth: () -> Unit = {},
    onToggleHold: () -> Unit,
    onToggleRecording: () -> Unit,
    onSendDtmf: (Char) -> Unit,
    onRetrySipCall: () -> Unit,
    onFallbackSimCall: () -> Unit,
    onDeclineWaiting: () -> Unit = {},
    onAnswerWaiting: () -> Unit = {},
    onEndCall: () -> Unit
) {
    BackHandler {
        if (callState.showKeypad) onToggleKeypad() else onEndCall()
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgBrush = Brush.verticalGradient(
        if (isDark) listOf(Color(0xFF282A29), DarkCallBgTop, DarkCallBgBottom)
        else listOf(LightCallBgTop, LightCallBgBottom)
    )
    val dockColor = if (isDark) Color(0xFF282A2B) else Color(0xFFE9EEF6)
    val accentMint = if (isDark) Color(0xFF6EE7B7) else GoogleAnswerGreen

    val isEnding = callState.phase == CallPhase.ENDING
    val isWaiting = callState.phase == CallPhase.CONNECTING || callState.phase == CallPhase.RINGING
    val isLiveAudio = callState.phase == CallPhase.CONNECTED && !callState.isOnHold && !callState.isMuted
    val viaLabel = callState.accountLabel.ifBlank { "Dial Sip" }
    val statusColor = when {
        callState.phase == CallPhase.FAILED || isEnding -> if (isDark) Color(0xFFF2B8B5) else GoogleEndCallRed
        callState.isOnHold -> HoldAmber
        callState.phase == CallPhase.CONNECTED -> accentMint
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val infiniteTransition = rememberInfiniteTransition(label = "call_motion")
    val ring1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring1"
    )
    val ring2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 1100, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ring2"
    )
    val breatheScale by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Clean Google Phone header matching IncomingCallScreen
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        append("Call via ")
                    }
                    withStyle(SpanStyle(color = accentMint, fontWeight = FontWeight.SemiBold)) {
                        append(viaLabel)
                    }
                },
                fontFamily = PlusJakartaSansFamily,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Subtle neutral SIP status chip
            Surface(
                shape = CircleShape,
                color = if (callState.phase == CallPhase.FAILED) {
                    MaterialTheme.colorScheme.errorContainer
                } else if (isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.Black.copy(alpha = 0.06f)
                }
            ) {
                Text(
                    text = buildString {
                        append("SIP • ${callState.transportLabel} (${callState.codecLabel}) • ")
                        append(stringResource(R.string.status_unencrypted))
                        if (rttEnabled) append(" • RTT")
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (callState.phase == CallPhase.FAILED) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (callState.phase == CallPhase.CONNECTED && callState.callQualityLabel.isNotBlank()) {
                val dotColor = when {
                    callState.isCallQualityWeak -> GoogleEndCallRed
                    callState.isLowDataActive -> HoldAmber
                    else -> accentMint
                }
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = CircleShape,
                    color = dotColor.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("call_quality_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = callState.callQualityLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = dotColor,
                            maxLines = 1
                        )
                    }
                }
            }

            // Google Phone-style live Call Waiting banner
            AnimatedVisibility(
                visible = callState.hasCallWaiting,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isDark) Color(0xFF2B312F) else Color(0xFFE7F2EC),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .border(
                            width = 1.dp,
                            color = accentMint.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .testTag("call_waiting_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = if (callState.waitingIsLikelySpam) "Call waiting • Suspected spam" else "Call waiting",
                                fontFamily = PlusJakartaSansFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (callState.waitingIsLikelySpam) MaterialTheme.colorScheme.error else accentMint
                            )
                            Text(
                                text = callState.waitingCallerName.ifBlank { callState.waitingCallerNumber },
                                fontFamily = PlusJakartaSansFamily,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (callState.waitingCallerName.isNotBlank() &&
                                callState.waitingCallerName != callState.waitingCallerNumber
                            ) {
                                Text(
                                    text = callState.waitingCallerNumber,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDeclineWaiting,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("call_waiting_decline_button")
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = null, tint = GoogleEndCallRed, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Decline", color = GoogleEndCallRed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Button(
                                onClick = onAnswerWaiting,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = GoogleAnswerGreen),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("call_waiting_answer_button")
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("End & Answer", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (callState.hasCallWaiting) 14.dp else 30.dp))

            // Caller name & number prominently at top (authentic Phone by Google hierarchy)
            Text(
                text = callState.displayName.ifBlank { callState.phoneNumber },
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.4).sp,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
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
                Spacer(modifier = Modifier.height(4.dp))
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

            Spacer(modifier = Modifier.height(10.dp))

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
                fontWeight = FontWeight.Medium,
                fontSize = if (callState.phase == CallPhase.FAILED) 15.sp else 18.sp,
                color = statusColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Center breathing avatar canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier.size(196.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isWaiting) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val baseR = 56.dp.toPx()
                                val maxExtra = 40.dp.toPx()
                                listOf(ring1, ring2).forEach { progress ->
                                    val r = baseR + progress * maxExtra
                                    val a = (1f - progress) * 0.25f
                                    drawCircle(
                                        color = accentMint.copy(alpha = a),
                                        radius = r,
                                        center = center,
                                        style = Stroke(width = 1.5.dp.toPx())
                                    )
                                }
                            }
                        } else if (callState.phase == CallPhase.CONNECTED) {
                            Box(
                                modifier = Modifier
                                    .size(134.dp)
                                    .scale(breatheScale)
                                    .clip(CircleShape)
                                    .background(accentMint.copy(alpha = if (callState.isOnHold) 0.10f else 0.12f))
                            )
                        }
                        ContactAvatar(
                            name = callState.displayName.ifBlank { callState.phoneNumber },
                            size = 112.dp
                        )
                    }

                    // Live Voice Waveform Equalizer when connected
                    AnimatedVisibility(
                        visible = callState.phase == CallPhase.CONNECTED,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        LiveCallWaveform(
                            active = isLiveAudio,
                            color = if (callState.isOnHold) HoldAmber else accentMint,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    if ((callState.isSpeakerOn || callState.isBluetoothOn) && callState.phase != CallPhase.FAILED) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = CircleShape,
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
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (callState.isBluetoothOn) "Bluetooth active" else "Speaker on",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    if (callState.isRecording) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GoogleEndCallRed.copy(alpha = 0.16f))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .alpha(recDotAlpha)
                                    .clip(CircleShape)
                                    .background(GoogleEndCallRed)
                            )
                            Text(
                                text = "Recording",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFF2B8B5) else GoogleEndCallRed
                            )
                        }
                    }

                    if (callState.phase == CallPhase.FAILED) {
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = onRetrySipCall,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = GoogleAnswerGreen),
                                modifier = Modifier.testTag("call_retry_button")
                            ) {
                                Icon(Icons.Filled.Call, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry SIP")
                            }
                            OutlinedButton(
                                onClick = onFallbackSimCall,
                                shape = CircleShape,
                                modifier = Modifier.testTag("call_sim_fallback_button")
                            ) {
                                Icon(Icons.Filled.SimCard, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Call via SIM")
                            }
                        }
                    }
                }
            }

            if (!isEnding) {
                AnimatedVisibility(
                    visible = callState.showKeypad,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    InCallDtmfPad(
                        buffer = callState.dtmfBuffer,
                        onDigit = onSendDtmf,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                }

                if (callState.isBluetoothConnected || callState.isBluetoothOn) {
                    Surface(
                        onClick = onToggleBluetooth,
                        shape = CircleShape,
                        color = if (callState.isBluetoothOn) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            dockColor
                        },
                        modifier = Modifier
                            .padding(bottom = 12.dp)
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
                                tint = if (callState.isBluetoothOn) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (callState.isBluetoothOn) "Bluetooth active" else "Switch to Bluetooth",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (callState.isBluetoothOn) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                // Authentic Phone by Google rounded M3 bottom control dock
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = dockColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val ctrlSize = if (largeButtons) 60.dp else 54.dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.Top
                        ) {
                            CallControlCircle(
                                icon = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                label = if (callState.isMuted) stringResource(R.string.call_unmute) else stringResource(R.string.call_mute),
                                active = callState.isMuted,
                                isDark = isDark,
                                buttonSize = ctrlSize,
                                onClick = onToggleMute,
                                testTag = "call_mute_button"
                            )
                            CallControlCircle(
                                icon = Icons.Filled.Dialpad,
                                label = stringResource(R.string.call_keypad),
                                active = callState.showKeypad,
                                isDark = isDark,
                                buttonSize = ctrlSize,
                                onClick = onToggleKeypad,
                                testTag = "call_keypad_button"
                            )
                            CallControlCircle(
                                icon = if (callState.isSpeakerOn) Icons.Filled.VolumeUp else Icons.Outlined.VolumeUp,
                                label = stringResource(R.string.call_speaker),
                                active = callState.isSpeakerOn,
                                isDark = isDark,
                                buttonSize = ctrlSize,
                                onClick = onToggleSpeaker,
                                testTag = "call_speaker_button"
                            )
                            CallControlCircle(
                                icon = if (callState.isOnHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                label = if (callState.isOnHold) stringResource(R.string.call_resume) else stringResource(R.string.call_hold),
                                active = callState.isOnHold,
                                isDark = isDark,
                                buttonSize = ctrlSize,
                                onClick = onToggleHold,
                                testTag = "call_hold_button"
                            )
                            CallControlCircle(
                                icon = Icons.Filled.FiberManualRecord,
                                label = if (callState.isRecording) stringResource(R.string.call_stop_record) else stringResource(R.string.call_record),
                                active = callState.isRecording,
                                isRecordButton = true,
                                isDark = isDark,
                                buttonSize = ctrlSize,
                                onClick = onToggleRecording,
                                testTag = "call_record_button"
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Signature wide red Google Phone End Call pill button
                        Surface(
                            onClick = onEndCall,
                            shape = CircleShape,
                            color = GoogleEndCallRed,
                            contentColor = Color.White,
                            modifier = Modifier
                                .width(116.dp)
                                .height(62.dp)
                                .testTag("call_end_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = stringResource(R.string.call_end),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(96.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))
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
            modifier = modifier.height(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(5) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.3f))
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "voice_wave")
    val barDurations = listOf(420, 560, 390, 610, 470)
    val barMins = listOf(6f, 10f, 12f, 8f, 6f)
    val barMaxs = listOf(16f, 24f, 28f, 22f, 14f)

    Row(
        modifier = modifier.height(28.dp),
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
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.85f))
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
    isDark: Boolean = true,
    buttonSize: Dp = 54.dp,
    onClick: () -> Unit,
    testTag: String
) {
    val bgColor = when {
        isRecordButton && active -> GoogleEndCallRed
        active && isDark -> Color.White
        active -> MaterialTheme.colorScheme.primary
        isDark -> Color(0xFF3A3D3E)
        else -> Color.White
    }
    val iconColor = when {
        isRecordButton && active -> Color.White
        isRecordButton -> GoogleEndCallRed
        active && isDark -> Color(0xFF1F1F1F)
        active -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val scale by animateFloatAsState(
        targetValue = if (active) 1.05f else 1f,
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
                .clip(if (active) RoundedCornerShape(18.dp) else CircleShape)
                .background(bgColor)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(24.dp)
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
                isRecordButton && active -> if (isDark) Color(0xFFF2B8B5) else MissedRed
                active -> MaterialTheme.colorScheme.onSurface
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
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = buffer.ifEmpty { "Keypad" },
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { d ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onDigit(d) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = d.toString(),
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.Medium,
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
