package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    onToggleMute: () -> Unit,
    onToggleKeypad: () -> Unit,
    onToggleSpeaker: () -> Unit,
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
        if (isDark) listOf(DarkCallBgTop, DarkCallBgBottom)
        else listOf(LightCallBgTop, LightCallBgBottom)
    )

    val isWaiting = callState.phase == CallPhase.CONNECTING || callState.phase == CallPhase.RINGING
    val pulseTransition = rememberInfiniteTransition(label = "ring_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isWaiting) 1.2f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val showSubtitle = callState.displayName.isNotBlank() &&
        callState.displayName.trim() != callState.phoneNumber.trim()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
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
                    text = "SIP • Direct ${callState.transportLabel} (${callState.codecLabel}) • ${stringResource(R.string.status_unencrypted)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (callState.phase == CallPhase.FAILED) MissedRed else EmeraldBadgeText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(44.dp))

            // Large Circular Avatar with pulsing ring while dialing/ringing
            Box(contentAlignment = Alignment.Center) {
                if (isWaiting) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                    )
                }
                ContactAvatar(
                    name = callState.displayName.ifBlank { callState.phoneNumber },
                    size = 104.dp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = callState.displayName.ifBlank { callState.phoneNumber },
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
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

            Spacer(modifier = Modifier.height(12.dp))

            val statusDisplay = when (callState.phase) {
                CallPhase.CONNECTED -> if (callState.isOnHold) "On hold • ${formatCallTimer(callState.durationSeconds)}"
                else formatCallTimer(callState.durationSeconds)
                CallPhase.FAILED -> callState.statusText.ifBlank { "Call failed" }
                else -> callState.statusText.ifBlank { "Calling…" }
            }
            Text(
                text = statusDisplay,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (callState.phase == CallPhase.FAILED) 15.sp else 20.sp,
                color = when (callState.phase) {
                    CallPhase.FAILED -> MissedRed
                    else -> if (callState.isOnHold) HoldAmber else MaterialTheme.colorScheme.primary
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            if (callState.isSpeakerOn && callState.phase != CallPhase.FAILED) {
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
                            imageVector = Icons.Filled.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Loud Speaker ON",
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

            // Optional In-Call DTMF Keypad Overlay
            AnimatedVisibility(visible = callState.showKeypad) {
                InCallDtmfPad(
                    buffer = callState.dtmfBuffer,
                    onDigit = onSendDtmf,
                    modifier = Modifier.padding(bottom = 20.dp)
                )
            }

            // 5-button circular action row with clear Loudspeaker button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                CallControlCircle(
                    icon = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = if (callState.isMuted) stringResource(R.string.call_unmute) else stringResource(R.string.call_mute),
                    active = callState.isMuted,
                    onClick = onToggleMute,
                    testTag = "call_mute_button"
                )
                CallControlCircle(
                    icon = Icons.Filled.Dialpad,
                    label = stringResource(R.string.call_keypad),
                    active = callState.showKeypad,
                    onClick = onToggleKeypad,
                    testTag = "call_keypad_button"
                )
                CallControlCircle(
                    icon = if (callState.isSpeakerOn) Icons.Filled.VolumeUp else Icons.Outlined.VolumeUp,
                    label = stringResource(R.string.call_speaker),
                    active = callState.isSpeakerOn,
                    highlightColor = EmeraldPrimary,
                    onClick = onToggleSpeaker,
                    testTag = "call_speaker_button"
                )
                CallControlCircle(
                    icon = if (callState.isOnHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    label = if (callState.isOnHold) stringResource(R.string.call_resume) else stringResource(R.string.call_hold),
                    active = callState.isOnHold,
                    onClick = onToggleHold,
                    testTag = "call_hold_button"
                )
                CallControlCircle(
                    icon = Icons.Filled.FiberManualRecord,
                    label = if (callState.isRecording) stringResource(R.string.call_stop_record) else stringResource(R.string.call_record),
                    active = callState.isRecording,
                    isRecordButton = true,
                    onClick = onToggleRecording,
                    testTag = "call_record_button"
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Prominent Red End Call / Close Button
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

            Spacer(modifier = Modifier.height(10.dp))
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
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
