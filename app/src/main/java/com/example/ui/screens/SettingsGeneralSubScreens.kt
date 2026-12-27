package com.example.ui.screens

import android.media.MediaPlayer
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.SipAccountEntity
import com.example.data.local.ThemeMode
import com.example.sip.CallStatusPromptType
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.MissedRed
import java.io.File
import java.util.Locale

private val TtyModes = listOf(
    "OFF" to "TTY Off",
    "FULL" to "TTY Full",
    "HCO" to "TTY HCO",
    "VCO" to "TTY VCO"
)

private val AutoAnswerOptions = listOf(0 to "Off", 3 to "3s", 5 to "5s", 10 to "10s")

@Composable
internal fun CallerIdSpamSubScreen(
    preferences: AppPreferences,
    onCallerIdToggle: (Boolean) -> Unit,
    onSpamProtectionToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSwitchCard(
                title = "See caller and spam ID",
                subtitle = "Identify incoming callers and numbers when available",
                checked = preferences.callerIdEnabled,
                onCheckedChange = onCallerIdToggle,
                testTag = "setting_caller_id_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Filter spam calls",
                subtitle = "Prevent suspected and reported spam numbers from disturbing you",
                checked = preferences.spamProtectionEnabled,
                onCheckedChange = onSpamProtectionToggle,
                testTag = "setting_spam_switch"
            )
        }
    }
}

@Composable
internal fun AccessibilitySubScreen(
    preferences: AppPreferences,
    onTtyModeChange: (String) -> Unit,
    onHearingAidsToggle: (Boolean) -> Unit,
    onRttToggle: (Boolean) -> Unit,
    onNoiseReductionToggle: (Boolean) -> Unit,
    onLargeCallButtonsToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showTtyDialog by remember { mutableStateOf(false) }
    val ttyLabel = TtyModes.firstOrNull { it.first.equals(preferences.ttyMode, ignoreCase = true) }?.second ?: "TTY Off"

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                onClick = { showTtyDialog = true },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tty_mode_row")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccessibilityNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TTY mode", fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                        Text(ttyLabel, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            SettingsSwitchCard(
                title = "Hearing aids",
                subtitle = "Enable Hearing Aid Compatibility (HAC) audio routing.",
                checked = preferences.hearingAidsEnabled,
                onCheckedChange = onHearingAidsToggle,
                testTag = "hearing_aids_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Real-time text (RTT) call",
                subtitle = "Allow text messaging indicator during active voice calls.",
                checked = preferences.rttEnabled,
                onCheckedChange = onRttToggle,
                testTag = "rtt_call_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Noise reduction",
                subtitle = "Suppresses background noise during voice calls using hardware audio processing.",
                checked = preferences.noiseReductionEnabled,
                onCheckedChange = onNoiseReductionToggle,
                testTag = "noise_reduction_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Large call buttons",
                subtitle = "Use larger in-call controls for easier accessibility.",
                checked = preferences.largeCallButtons,
                onCheckedChange = onLargeCallButtonsToggle,
                testTag = "large_call_buttons_switch"
            )
        }
    }

    if (showTtyDialog) {
        AlertDialog(
            onDismissRequest = { showTtyDialog = false },
            title = { Text("TTY mode") },
            text = {
                Column {
                    TtyModes.forEach { (code, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onTtyModeChange(code)
                                    showTtyDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.ttyMode.equals(code, ignoreCase = true),
                                onClick = {
                                    onTtyModeChange(code)
                                    showTtyDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, fontSize = 15.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTtyDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
internal fun BlockedNumbersSubScreen(
    preferences: AppPreferences,
    onBlockUnknownToggle: (Boolean) -> Unit,
    onBlockPrivateToggle: (Boolean) -> Unit,
    onBlockNumber: (String) -> Unit,
    onUnblockNumber: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    val blockedList = remember(preferences.blockedNumbers) { preferences.blockedNumbers.sorted() }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSwitchCard(
                title = "Unknown",
                subtitle = "Block calls from unidentified or unsaved callers",
                checked = preferences.blockUnknownNumbers,
                onCheckedChange = onBlockUnknownToggle,
                testTag = "block_unknown_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Private / hidden numbers",
                subtitle = "Auto-decline anonymous or withheld caller IDs",
                checked = preferences.blockPrivateNumbers,
                onCheckedChange = onBlockPrivateToggle,
                testTag = "block_private_switch"
            )
        }
        item {
            SettingsCardBlock {
                Text("Add a number", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Phone or SIP number") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (input.isNotBlank()) {
                                onBlockNumber(input.trim())
                                input = ""
                            }
                        },
                        enabled = input.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MissedRed),
                        modifier = Modifier.height(50.dp)
                    ) { Text("Block") }
                }
            }
        }
        item {
            SettingsSectionLabel("Blocked numbers (${blockedList.size})")
        }
        if (blockedList.isEmpty()) {
            item {
                SettingsCardBlock {
                    Text(
                        text = "No blocked numbers yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        } else {
            items(blockedList, key = { it }) { num ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(num, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                        IconButton(onClick = { onUnblockNumber(num) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Unblock $num", tint = MissedRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VoipCodecSubScreen(
    preferences: AppPreferences,
    activeAccount: SipAccountEntity?,
    onCodecChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val codecs = listOf("AUTO" to "Auto", "PCMU" to "G.711u", "PCMA" to "G.711a")

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeAccount != null) {
            item {
                SettingsCardBlock {
                    Text(
                        "Active SIP account",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(activeAccount.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        activeAccount.sipUri,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            SettingsCardBlock {
                Text(
                    "Preferred VoIP Codec",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    codecs.forEach { (code, label) ->
                        val selected = preferences.defaultCodec.equals(code, ignoreCase = true)
                        Surface(
                            onClick = { onCodecChange(code) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = if (code == "AUTO") "Auto" else "$code ($label)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PermissionsDisplaySubScreen(
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isDefaultDialer: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onOpenBackgroundPopupSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSectionLabel("Background & Call Display")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                PermStatusRow(
                    "Default phone app",
                    if (isDefaultDialer) "Dial Sip is default" else "Tap to set as default",
                    isDefaultDialer,
                    "Default",
                    true,
                    onRequestDefaultDialer
                )
                PermStatusRow(
                    "Full-screen call alerts",
                    if (hasFullScreenIntentPermission) "Alerts wake screen" else "Tap to allow full-screen",
                    hasFullScreenIntentPermission,
                    "Allowed",
                    false,
                    onRequestFullScreenIntentPermission
                )
                PermStatusRow(
                    "Display over other apps",
                    if (hasConfirmedBackgroundPopup) "Popup over background active" else "Tap to enable overlay",
                    hasConfirmedBackgroundPopup,
                    "Allowed",
                    false,
                    onOpenBackgroundPopupSettings
                )
                PermStatusRow(
                    "Call notifications",
                    if (hasNotificationPermission) "Notifications allowed" else "Tap to enable alerts",
                    hasNotificationPermission,
                    "Allowed",
                    false,
                    onRequestNotificationPermission
                )
                PermStatusRow(
                    "Unrestricted battery",
                    if (isBatteryUnrestricted) "Unrestricted background"
                    else if (hasOpenedBatterySettings) "Select Unrestricted"
                    else "Tap to optimize",
                    isBatteryUnrestricted,
                    "Active",
                    true,
                    onOpenBatterySettings
                )
            }
        }
    }
}

@Composable
internal fun CallRecordingSubScreen(
    preferences: AppPreferences,
    onAutoRecordToggle: (Boolean) -> Unit,
    onRecordingAnnounceToggle: (Boolean) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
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

    DisposableEffect(Unit) { onDispose { stopPlayback() } }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsSwitchCard(
                title = "Always record SIP calls",
                subtitle = "Automatically starts WAV voice recording once a SIP call connects.",
                checked = preferences.autoRecordCalls,
                onCheckedChange = onAutoRecordToggle,
                testTag = "always_record_switch"
            )
        }
        item {
            SettingsSwitchCard(
                title = "Recording voice notice",
                subtitle = "Announce aloud when call recording begins.",
                checked = preferences.callRecordingAnnouncement,
                onCheckedChange = onRecordingAnnounceToggle
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsSectionLabel("Saved Recordings (${files.size})")
                if (files.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            stopPlayback()
                            files.forEach { it.delete() }
                            files = emptyList()
                            onNotify("All recordings deleted")
                        }
                    ) { Text("Clear all", color = MissedRed) }
                }
            }
        }
        if (files.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "No saved call recordings yet. Tap Record on an active call or enable Always record above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(files, key = { it.absolutePath }) { file ->
                val isPlaying = playingPath == file.absolutePath
                val kb = String.format(Locale.US, "%.1f KB", file.length() / 1024.0)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (isPlaying) stopPlayback() else {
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
                                    }.onFailure { onNotify("Unable to play recording") }
                                }
                            }
                        ) {
                            Icon(if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, tint = EmeraldPrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.nameWithoutExtension.removePrefix("call_"), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(kb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(
                            onClick = {
                                if (isPlaying) stopPlayback()
                                if (file.delete()) files = files.filterNot { it.absolutePath == file.absolutePath }
                            }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete recording", tint = MissedRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DisplayOptionsSubScreen(
    preferences: AppPreferences,
    onSortByLastNameToggle: (Boolean) -> Unit,
    onLastNameFirstToggle: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSectionLabel("Sort by")
            Spacer(Modifier.height(6.dp))
            SettingsRadioCard(
                options = listOf(false to "First name", true to "Last name"),
                selected = preferences.sortByLastName,
                onSelect = onSortByLastNameToggle
            )
        }
        item {
            SettingsSectionLabel("Name format")
            Spacer(Modifier.height(6.dp))
            SettingsRadioCard(
                options = listOf(false to "First name first", true to "Last name first"),
                selected = preferences.lastNameFirst,
                onSelect = onLastNameFirstToggle
            )
        }
        item {
            SettingsSectionLabel("Choose theme")
            Spacer(Modifier.height(6.dp))
            SettingsRadioCard(
                options = listOf(
                    ThemeMode.SYSTEM to "System default",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.DARK to "Dark"
                ),
                selected = preferences.themeMode,
                onSelect = onThemeModeChange
            )
        }
    }
}

@Composable
internal fun IncomingCallGestureSubScreen(
    incomingCallGesture: String,
    onGestureChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isTap = incomingCallGesture.equals("TAP", ignoreCase = true)

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!isTap) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Decline", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MissedRed)
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Swipe, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(19.dp))
                                }
                                Text("Answer", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = EmeraldPrimary)
                            }
                        }
                        Text(
                            text = "Swipe left to decline or swipe right to answer",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(50.dp).background(Color(0xFFDF2929), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Box(
                                modifier = Modifier.size(50.dp).background(Color(0xFF1DB954), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                        Text(
                            text = "Tap once to answer or decline incoming calls",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            SettingsRadioCard(
                options = listOf("SWIPE" to "Horizontal swipe", "TAP" to "Single tap"),
                selected = if (isTap) "TAP" else "SWIPE",
                onSelect = onGestureChange,
                leadingIcon = { mode -> if (mode == "TAP") Icons.Filled.TouchApp else Icons.Filled.Swipe }
            )
        }
    }
}

@Composable
private fun CallStatusPromptPreviewCard(
    promptType: CallStatusPromptType,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit
) {
    Surface(
        onClick = onTogglePlay,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_prompt_card_${promptType.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(promptType.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(promptType.bengaliText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 18.sp)
                Text(promptType.englishText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
            }
            IconButton(onClick = onTogglePlay) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Stop" else "Play",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SettingsActionInnerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = tint ?: MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun PermStatusRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    grantedLabel: String,
    allowWhenGranted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isGranted || allowWhenGranted, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isGranted) EmeraldPrimary.copy(alpha = 0.14f) else HoldAmber.copy(alpha = 0.16f)
        ) {
            Text(
                text = if (isGranted) grantedLabel else "Allow",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isGranted) EmeraldPrimary else HoldAmber,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
