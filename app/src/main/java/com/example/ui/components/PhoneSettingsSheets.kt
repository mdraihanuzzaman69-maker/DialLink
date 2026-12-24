package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppPreferences
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MissedRed

@Composable
fun GooglePhoneSettingsCard(
    preferences: AppPreferences,
    onCallerIdToggle: (Boolean) -> Unit,
    onSpamProtectionToggle: (Boolean) -> Unit,
    onVibrateOnRingToggle: (Boolean) -> Unit,
    onHapticDialpadToggle: (Boolean) -> Unit,
    onAssistedDialingToggle: (Boolean) -> Unit,
    onCountryCodeChange: (String) -> Unit,
    onVoicemailNumberChange: (String) -> Unit,
    onLastNameFirstToggle: (Boolean) -> Unit,
    onBlockNumber: (String) -> Unit,
    onUnblockNumber: (String) -> Unit,
    onSaveQuickResponses: (List<String>) -> Unit,
    onSetSpeedDial: (Int, String) -> Unit,
    onEmergencyDial: (String) -> Unit,
    onNearbyPlacesSearch: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showQuickRepliesDialog by remember { mutableStateOf(false) }
    var showSpeedDialDialog by remember { mutableStateOf(false) }
    var showVoicemailDialog by remember { mutableStateOf(false) }
    var showAssistedDialog by remember { mutableStateOf(false) }
    var showNearbyDialog by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }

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
                        .clip(RoundedCornerShape(10.dp))
                        .background(EmeraldPrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Phone Features & Safety",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            SettingsSwitchRow(
                icon = Icons.Filled.Security,
                title = "Caller ID",
                subtitle = "Identify incoming callers when available",
                checked = preferences.callerIdEnabled,
                onCheckedChange = onCallerIdToggle,
                testTag = "setting_caller_id_switch"
            )
            SettingsSwitchRow(
                icon = Icons.Filled.Security,
                title = "Spam call protection",
                subtitle = "Flag suspected & reported spam calls",
                checked = preferences.spamProtectionEnabled,
                onCheckedChange = onSpamProtectionToggle,
                testTag = "setting_spam_switch"
            )
            SettingsSwitchRow(
                icon = Icons.Filled.NotificationsActive,
                title = "Vibrate on ring",
                subtitle = "Vibrate on incoming full-screen SIP calls",
                checked = preferences.vibrateOnRing,
                onCheckedChange = onVibrateOnRingToggle,
                testTag = "setting_vibrate_switch"
            )
            SettingsSwitchRow(
                icon = Icons.Filled.AccessibilityNew,
                title = "Dialpad haptics",
                subtitle = "Tactile vibration feedback on keypress",
                checked = preferences.hapticDialpad,
                onCheckedChange = onHapticDialpadToggle,
                testTag = "setting_haptic_switch"
            )
            SettingsSwitchRow(
                icon = Icons.Filled.SortByAlpha,
                title = "Display last name first",
                subtitle = "Format & sort contacts as Last, First",
                checked = preferences.lastNameFirst,
                onCheckedChange = onLastNameFirstToggle,
                testTag = "setting_lastname_switch"
            )

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            SettingsNavRow(
                icon = Icons.Filled.Block,
                title = "Blocked numbers",
                subtitle = if (preferences.blockedNumbers.isEmpty()) "No numbers blocked" else "${preferences.blockedNumbers.size} blocked",
                onClick = { showBlockedDialog = true },
                testTag = "setting_blocked_numbers"
            )
            SettingsNavRow(
                icon = Icons.Filled.ChatBubbleOutline,
                title = "Quick responses",
                subtitle = "${preferences.quickResponses.size} SMS replies for incoming calls",
                onClick = { showQuickRepliesDialog = true },
                testTag = "setting_quick_responses"
            )
            SettingsNavRow(
                icon = Icons.Filled.Speed,
                title = "Speed dial (Keys 2–9)",
                subtitle = if (preferences.speedDialMap.isEmpty()) "Tap to assign quick dial keys" else "${preferences.speedDialMap.size} keys assigned",
                onClick = { showSpeedDialDialog = true },
                testTag = "setting_speed_dial"
            )
            SettingsNavRow(
                icon = Icons.Filled.Voicemail,
                title = "Voicemail extension",
                subtitle = "Long-press 1 dials ${preferences.voicemailNumber.ifBlank { "*97" }}",
                onClick = { showVoicemailDialog = true },
                testTag = "setting_voicemail"
            )
            SettingsNavRow(
                icon = Icons.Filled.Public,
                title = "Assisted dialing",
                subtitle = if (preferences.assistedDialingEnabled) "On • Prefix ${preferences.defaultCountryCode}" else "Off • Keep dialed numbers as-is",
                onClick = { showAssistedDialog = true },
                testTag = "setting_assisted_dialing"
            )
            SettingsNavRow(
                icon = Icons.Filled.LocationOn,
                title = "Nearby places search",
                subtitle = "Find nearby shops, banks or services",
                onClick = { showNearbyDialog = true },
                testTag = "setting_nearby_places"
            )
            SettingsNavRow(
                icon = Icons.Filled.Emergency,
                title = "Emergency calling",
                subtitle = "Quick-open system dialer for 999 / 112 / 911",
                onClick = { showEmergencyDialog = true },
                tint = MissedRed,
                testTag = "setting_emergency_calling"
            )
        }
    }

    if (showBlockedDialog) {
        BlockedNumbersDialog(
            blockedNumbers = preferences.blockedNumbers,
            onBlock = onBlockNumber,
            onUnblock = onUnblockNumber,
            onDismiss = { showBlockedDialog = false }
        )
    }
    if (showQuickRepliesDialog) {
        QuickResponsesDialog(
            initial = preferences.quickResponses,
            onSave = {
                onSaveQuickResponses(it)
                showQuickRepliesDialog = false
            },
            onDismiss = { showQuickRepliesDialog = false }
        )
    }
    if (showSpeedDialDialog) {
        SpeedDialDialog(
            speedDialMap = preferences.speedDialMap,
            onSaveKey = onSetSpeedDial,
            onDismiss = { showSpeedDialDialog = false }
        )
    }
    if (showVoicemailDialog) {
        VoicemailDialog(
            currentNumber = preferences.voicemailNumber,
            onSave = {
                onVoicemailNumberChange(it)
                showVoicemailDialog = false
            },
            onDismiss = { showVoicemailDialog = false }
        )
    }
    if (showAssistedDialog) {
        AssistedDialingDialog(
            enabled = preferences.assistedDialingEnabled,
            countryCode = preferences.defaultCountryCode,
            onSave = { enabled, code ->
                onAssistedDialingToggle(enabled)
                onCountryCodeChange(code)
                showAssistedDialog = false
            },
            onDismiss = { showAssistedDialog = false }
        )
    }
    if (showNearbyDialog) {
        NearbyPlacesDialog(
            onSearch = { query ->
                showNearbyDialog = false
                onNearbyPlacesSearch(query)
            },
            onDismiss = { showNearbyDialog = false }
        )
    }
    if (showEmergencyDialog) {
        EmergencyDialDialog(
            onDial = { number ->
                showEmergencyDialog = false
                onEmergencyDial(number)
            },
            onDismiss = { showEmergencyDialog = false }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: Color? = null,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp)
            .testTag(testTag),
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
private fun BlockedNumbersDialog(
    blockedNumbers: Set<String>,
    onBlock: (String) -> Unit,
    onUnblock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Blocked numbers") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Calls from these numbers are silently rejected without ringing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("Add number") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (input.isNotBlank()) {
                                onBlock(input.trim())
                                input = ""
                            }
                        },
                        enabled = input.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = MissedRed)
                    ) { Text("Block") }
                }
                if (blockedNumbers.isEmpty()) {
                    Text("No blocked numbers yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    blockedNumbers.sorted().forEach { num ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(num, style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { onUnblock(num) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Unblock $num", tint = MissedRed)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun QuickResponsesDialog(
    initial: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val items = remember { mutableStateListOf<String>().apply { addAll(initial.take(6)) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick responses") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEachIndexed { idx, value ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { items[idx] = it },
                        label = { Text("Reply ${idx + 1}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(items.toList()) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun SpeedDialDialog(
    speedDialMap: Map<Int, String>,
    onSaveKey: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Speed dial (Keys 2–9)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Long-press a key on the Dialpad to call it instantly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                (2..9).forEach { digit ->
                    var value by remember(speedDialMap[digit]) { mutableStateOf(speedDialMap[digit].orEmpty()) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("#$digit", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.width(26.dp))
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            placeholder = { Text("Unassigned") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onSaveKey(digit, value.trim()) }) {
                            Text("Set")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun VoicemailDialog(
    currentNumber: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(currentNumber.ifBlank { "*97" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Voicemail extension") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Long-press key 1 on the Dialpad to call your SIP voicemail box.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Extension (e.g. *97)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(value.trim().ifEmpty { "*97" }) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun AssistedDialingDialog(
    enabled: Boolean,
    countryCode: String,
    onSave: (Boolean, String) -> Unit,
    onDismiss: () -> Unit
) {
    var isEnabled by remember { mutableStateOf(enabled) }
    var code by remember { mutableStateOf(countryCode.ifBlank { "+880" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assisted dialing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isEnabled = !isEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-add country code")
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                    )
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Default country code") },
                    placeholder = { Text("+880") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(isEnabled, code) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun NearbyPlacesDialog(
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nearby places search") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("e.g. hospital, pharmacy, bank") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hospital", "Bank", "Police").forEach { preset ->
                        TextButton(onClick = { onSearch(preset) }) { Text(preset) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (query.isNotBlank()) onSearch(query.trim()) },
                enabled = query.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) { Text("Search") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun EmergencyDialDialog(
    onDial: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Emergency calling") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Opens your phone's carrier SIM dialer for immediate emergency calling.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf("999" to "Bangladesh Emergency", "112" to "International Emergency", "911" to "North America Emergency")
                    .forEach { (num, label) ->
                        Surface(
                            onClick = { onDial(num) },
                            shape = RoundedCornerShape(12.dp),
                            color = MissedRed.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                                Text(num, fontWeight = FontWeight.Bold, color = MissedRed)
                            }
                        }
                    }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
