package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RingVolume
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppPreferences
import com.example.sip.AnnounceCallerMode
import com.example.sip.CallStatusPromptType
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MissedRed
import java.io.File
import java.util.Locale

private val AutoAnswerOptions = listOf(0 to "Off", 3 to "3s", 5 to "5s", 10 to "10s")
private val MissedReminderOptions = listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m")

@Composable
fun AdvancedCallSettingsCard(
    preferences: AppPreferences,
    onAnnounceModeChange: (String) -> Unit,
    onAnnounceRepeatToggle: (Boolean) -> Unit,
    onAnnounceMissedToggle: (Boolean) -> Unit,
    onFlashAlertToggle: (Boolean) -> Unit,
    onBlockUnknownToggle: (Boolean) -> Unit,
    onBlockPrivateToggle: (Boolean) -> Unit,
    onAutoAnswerSecondsChange: (Int) -> Unit,
    onAutoRedialBusyToggle: (Boolean) -> Unit,
    onRecordingAnnounceToggle: (Boolean) -> Unit,
    onAutoRouteBluetoothToggle: (Boolean) -> Unit,
    onLargeCallButtonsToggle: (Boolean) -> Unit,
    onMissedReminderMinutesChange: (Int) -> Unit,
    playingStatusPrompt: CallStatusPromptType? = null,
    onSwitchedOffModeToggle: (Boolean) -> Unit = {},
    onCallWaitingToggle: (Boolean) -> Unit = {},
    onCallStatusVoicePromptsToggle: (Boolean) -> Unit = {},
    onToggleStatusPromptPreview: (CallStatusPromptType) -> Unit = {},
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showRecordingsDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Advanced Calling & Voice",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Voice Caller ID Announcement Mode
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.RecordVoiceOver,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Announce Caller ID (Voice)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnnounceCallerMode.entries.forEach { mode ->
                    val selected = preferences.announceCallerMode.equals(mode.name, ignoreCase = true)
                    Surface(
                        onClick = { onAnnounceModeChange(mode.name) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("announce_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            AdvSwitchRow(
                title = "Repeat caller announcement",
                subtitle = "Repeat name while the phone keeps ringing",
                checked = preferences.announceRepeat,
                onCheckedChange = onAnnounceRepeatToggle
            )
            AdvSwitchRow(
                title = "Announce missed calls",
                subtitle = "Speak who called when an incoming call ends missed",
                checked = preferences.announceMissedCalls,
                onCheckedChange = onAnnounceMissedToggle
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Bluetooth, Auto-Answer, Auto-Redial & Flash
            AdvSwitchRow(
                icon = Icons.Filled.BluetoothAudio,
                title = "Auto-route Bluetooth audio",
                subtitle = "Send call audio straight to connected headsets or car audio",
                checked = preferences.autoRouteBluetooth,
                onCheckedChange = onAutoRouteBluetoothToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.FlashlightOn,
                title = "Flash call alerts",
                subtitle = "Pulse camera flashlight on incoming SIP calls",
                checked = preferences.flashOnIncomingCall,
                onCheckedChange = onFlashAlertToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.Repeat,
                title = "Auto-redial on busy",
                subtitle = "Retry once automatically after 3s if line returns busy",
                checked = preferences.autoRedialOnBusy,
                onCheckedChange = onAutoRedialBusyToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.PhoneInTalk,
                title = "Recording voice notice",
                subtitle = "Announce aloud when call recording begins",
                checked = preferences.callRecordingAnnouncement,
                onCheckedChange = onRecordingAnnounceToggle
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Auto-answer incoming calls",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoAnswerOptions.forEach { (sec, label) ->
                    val selected = preferences.autoAnswerSeconds == sec
                    Surface(
                        onClick = { onAutoAnswerSecondsChange(sec) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Missed call reminder",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MissedReminderOptions.forEach { (min, label) ->
                    val selected = preferences.missedCallReminderMinutes == min
                    Surface(
                        onClick = { onMissedReminderMinutesChange(min) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Blocking & Accessibility
            AdvSwitchRow(
                icon = Icons.Filled.Security,
                title = "Block unknown callers",
                subtitle = "Auto-decline callers not saved in your contacts",
                checked = preferences.blockUnknownNumbers,
                onCheckedChange = onBlockUnknownToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.Security,
                title = "Block private / hidden numbers",
                subtitle = "Auto-decline anonymous or withheld caller IDs",
                checked = preferences.blockPrivateNumbers,
                onCheckedChange = onBlockPrivateToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.AccessibilityNew,
                title = "Large call buttons",
                subtitle = "Bigger in-call controls for easier accessibility",
                checked = preferences.largeCallButtons,
                onCheckedChange = onLargeCallButtonsToggle
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Call Status Responses (Switched Off / Waiting / Busy) & Voice Prompt Cards
            AdvSwitchRow(
                icon = Icons.Filled.PowerSettingsNew,
                title = "Switched off mode",
                subtitle = "Unregister from SIP server so callers hear your phone is switched off",
                checked = preferences.switchedOffMode,
                onCheckedChange = onSwitchedOffModeToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.CallSplit,
                title = "Call waiting",
                subtitle = "Alert you and signal callers you are on another call",
                checked = preferences.callWaitingEnabled,
                onCheckedChange = onCallWaitingToggle
            )
            AdvSwitchRow(
                icon = Icons.Filled.RecordVoiceOver,
                title = "Call status voice prompts",
                subtitle = "Speak Bengali & English voice notice when busy, waiting or switched off",
                checked = preferences.callStatusVoicePromptsEnabled,
                onCheckedChange = onCallStatusVoicePromptsToggle
            )

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Call Status Voice Prompts",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CallStatusPromptType.entries.forEach { promptType ->
                    CallStatusPromptCard(
                        promptType = promptType,
                        isPlaying = playingStatusPrompt == promptType,
                        onTogglePlay = { onToggleStatusPromptPreview(promptType) }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            AdvActionRow(
                icon = Icons.Filled.FolderOpen,
                title = "Call recordings & storage",
                subtitle = "Play, manage or delete saved WAV call recordings",
                onClick = { showRecordingsDialog = true },
                testTag = "open_recordings_manager"
            )
            AdvActionRow(
                icon = Icons.Filled.RingVolume,
                title = "Ringtone & notification sound",
                subtitle = "Open Android sound settings to change ringtone",
                onClick = { openSystemIntent(context, Settings.ACTION_SOUND_SETTINGS, onNotify) },
                testTag = "open_sound_settings"
            )
            AdvActionRow(
                icon = Icons.Filled.Tune,
                title = "Default phone & apps",
                subtitle = "Manage system default calling app preferences",
                onClick = { openSystemIntent(context, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, onNotify) },
                testTag = "open_default_apps_settings"
            )
        }
    }

    if (showRecordingsDialog) {
        RecordingsManagerDialog(
            onDismiss = { showRecordingsDialog = false },
            onNotify = onNotify
        )
    }
}

private fun openSystemIntent(context: Context, action: String, onNotify: (String) -> Unit) {
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        onNotify("Settings screen not available on this device")
    }
}

@Composable
private fun AdvSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
        )
    }
}

@Composable
private fun AdvActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = EmeraldPrimary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CallStatusPromptCard(
    promptType: CallStatusPromptType,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit
) {
    Surface(
        onClick = onTogglePlay,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF161920),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_prompt_card_${promptType.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = promptType.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFF1F3F4)
                )
                Text(
                    text = promptType.bengaliText,
                    fontSize = 13.5.sp,
                    color = Color(0xFFDDE2E8),
                    lineHeight = 19.sp
                )
                Text(
                    text = promptType.englishText,
                    fontSize = 12.5.sp,
                    color = Color(0xFF9AA3B0),
                    lineHeight = 17.5.sp
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.testTag("status_prompt_play_${promptType.name.lowercase()}")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Stop ${promptType.title}" else "Play ${promptType.title}",
                    tint = Color(0xFF8AB4F8),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun RecordingsManagerDialog(
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "recordings") }
    var files by remember {
        mutableStateOf(
            dir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        )
    }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingPath = null
    }

    DisposableEffect(Unit) {
        onDispose { stopPlayback() }
    }

    val totalBytes = remember(files) { files.sumOf { it.length() } }
    val totalMb = String.format(Locale.US, "%.2f", totalBytes / (1024.0 * 1024.0))

    AlertDialog(
        onDismissRequest = {
            stopPlayback()
            onDismiss()
        },
        title = { Text("Call Recordings ($totalMb MB)") },
        text = {
            if (files.isEmpty()) {
                Text("No saved call recordings yet. Record any active SIP call or enable Auto-record.")
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    files.forEach { file ->
                        val isPlaying = playingPath == file.absolutePath
                        val kb = String.format(Locale.US, "%.1f KB", file.length() / 1024.0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (isPlaying) {
                                        stopPlayback()
                                    } else {
                                        stopPlayback()
                                        runCatching {
                                            val mp = MediaPlayer().apply {
                                                setDataSource(file.absolutePath)
                                                setOnCompletionListener { stopPlayback() }
                                                prepare()
                                                start()
                                            }
                                            player = mp
                                            playingPath = file.absolutePath
                                        }.onFailure {
                                            onNotify("Unable to play recording")
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) "Stop" else "Play",
                                    tint = EmeraldPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.nameWithoutExtension.removePrefix("call_"),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = kb,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isPlaying) stopPlayback()
                                    if (file.delete()) {
                                        files = files.filterNot { it.absolutePath == file.absolutePath }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete recording",
                                    tint = MissedRed
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (files.isNotEmpty()) {
                TextButton(
                    onClick = {
                        stopPlayback()
                        files.forEach { it.delete() }
                        files = emptyList()
                        onNotify("All recordings deleted")
                    }
                ) {
                    Text("Clear All", color = MissedRed)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    stopPlayback()
                    onDismiss()
                }
            ) {
                Text("Close")
            }
        }
    )
}
