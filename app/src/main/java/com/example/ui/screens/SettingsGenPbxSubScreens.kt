package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.util.LogoDownloadHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.LocaleHelper
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.MissedRed

internal val GenPbxCobalt = Color(0xFF1A3A9C)
internal val GenPbxCobaltSoft = Color(0xFFEAF0FF)
internal val GenPbxGreenSoft = Color(0xFFE6F6EC)
internal val GenPbxGreen = Color(0xFF1E9E52)

@Composable
internal fun AudioSubScreen(
    preferences: AppPreferences,
    onCodecPriorityModeChange: (String) -> Unit,
    onCodecOrderChange: (List<String>) -> Unit,
    onEchoCancellationToggle: (Boolean) -> Unit,
    onNoiseReductionToggle: (Boolean) -> Unit,
    onAutoGainControlToggle: (Boolean) -> Unit,
    onPacketCycleChange: (Int) -> Unit,
    onDtmfModeChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedMode = preferences.codecPriorityMode.uppercase()
    val effectiveOrder = remember(selectedMode, preferences.codecOrder) {
        when (selectedMode) {
            "DATA_SAVER" -> listOf("PCMA", "PCMU")
            "MANUAL" -> preferences.codecOrder.ifEmpty { listOf("PCMU", "PCMA") }
            else -> listOf("PCMU", "PCMA")
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSectionLabel(stringResource(R.string.audio_codec_priority))
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                val modes = listOf(
                    Triple("AUTO", stringResource(R.string.audio_mode_auto), stringResource(R.string.audio_mode_auto_sub)),
                    Triple("HD_ONLY", stringResource(R.string.audio_mode_hd), stringResource(R.string.audio_mode_hd_sub)),
                    Triple("DATA_SAVER", stringResource(R.string.audio_mode_saver), stringResource(R.string.audio_mode_saver_sub)),
                    Triple("MANUAL", stringResource(R.string.audio_mode_manual), stringResource(R.string.audio_mode_manual_sub))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    modes.forEach { (key, title, subtitle) ->
                        val selected = selectedMode == key
                        Surface(
                            onClick = { onCodecPriorityModeChange(key) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("audio_mode_${key.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                effectiveOrder.forEachIndexed { idx, code ->
                    val title = if (code.equals("PCMU", ignoreCase = true)) {
                        "G.711u (PCMU)"
                    } else {
                        "G.711a (PCMA)"
                    }
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            Text("8 kHz", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selectedMode == "MANUAL") {
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    if (idx > 0) {
                                        val mutable = effectiveOrder.toMutableList()
                                        val item = mutable.removeAt(idx)
                                        mutable.add(idx - 1, item)
                                        onCodecOrderChange(mutable)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = idx < effectiveOrder.lastIndex,
                                onClick = {
                                    if (idx < effectiveOrder.lastIndex) {
                                        val mutable = effectiveOrder.toMutableList()
                                        val item = mutable.removeAt(idx)
                                        mutable.add(idx + 1, item)
                                        onCodecOrderChange(mutable)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (selectedMode == "MANUAL") {
                    "Use arrows above to set preferred codec order."
                } else {
                    "Choose \"Manual\" to reorder codecs yourself."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        item {
            SettingsSectionLabel(stringResource(R.string.audio_voice_processing))
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                GenPbxSwitchRow(
                    icon = Icons.Filled.Mic,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.audio_aec_title),
                    subtitle = stringResource(R.string.audio_aec_sub),
                    checked = preferences.echoCancellationEnabled,
                    onCheckedChange = onEchoCancellationToggle,
                    testTag = "audio_aec_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                GenPbxSwitchRow(
                    icon = Icons.Filled.Tune,
                    iconBg = Color(0xFFE6F6EC),
                    iconTint = GenPbxGreen,
                    title = stringResource(R.string.audio_ns_title),
                    subtitle = stringResource(R.string.audio_ns_sub),
                    checked = preferences.noiseReductionEnabled,
                    onCheckedChange = onNoiseReductionToggle,
                    testTag = "audio_ns_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                GenPbxSwitchRow(
                    icon = Icons.Filled.GraphicEq,
                    iconBg = Color(0xFFFFF5E0),
                    iconTint = Color(0xFFC77D00),
                    title = stringResource(R.string.audio_agc_title),
                    subtitle = stringResource(R.string.audio_agc_sub),
                    checked = preferences.autoGainControlEnabled,
                    onCheckedChange = onAutoGainControlToggle,
                    testTag = "audio_agc_switch"
                )
            }
        }

        item {
            SettingsSectionLabel(stringResource(R.string.audio_packet_cycle))
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                val cycles = listOf(10, 20, 30, 40)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cycles.forEach { ms ->
                        val selected = preferences.packetCycleMs == ms
                        Surface(
                            onClick = { onPacketCycleChange(ms) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("packet_cycle_${ms}ms")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "$ms ms",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                if (ms == 20) {
                                    Text(
                                        text = "Default",
                                        fontSize = 10.5.sp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsSectionLabel(stringResource(R.string.audio_dtmf_mode))
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                val dtmfOptions = listOf(
                    Triple("RFC2833", "RFC2833", stringResource(R.string.audio_dtmf_rfc2833_sub)),
                    Triple("SIP_INFO", "SIP INFO", stringResource(R.string.audio_dtmf_sipinfo_sub)),
                    Triple("IN_BAND", "In-band", stringResource(R.string.audio_dtmf_inband_sub))
                )
                dtmfOptions.forEachIndexed { idx, (key, title, subtitle) ->
                    val selected = preferences.dtmfMode.equals(key, ignoreCase = true)
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onDtmfModeChange(key) }
                            .padding(vertical = 10.dp, horizontal = 4.dp)
                            .testTag("dtmf_mode_${key.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onDtmfModeChange(key) },
                            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MyAccountsSubScreen(
    accounts: List<SipAccountEntity>,
    serviceStatus: String,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onSetDefaultAccount: (Long) -> Unit,
    onConnectAccount: (SipAccountEntity) -> Unit,
    onDisconnectAccount: (SipAccountEntity) -> Unit,
    onPingAccount: (SipAccountEntity) -> Unit,
    onSyncBalance: (SipAccountEntity) -> Unit,
    onDeleteAccount: (SipAccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var deleteTarget by remember { mutableStateOf<SipAccountEntity?>(null) }
    val activeAcc = remember(accounts) { accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull() }
    val isRegistered = activeAcc?.statusEnum == SipRegistrationStatus.REGISTERED
    val bannerGreen = isRegistered

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val containerBg = if (bannerGreen) {
                    EmeraldPrimary.copy(alpha = 0.12f)
                } else {
                    HoldAmber.copy(alpha = 0.12f)
                }
                val accent = if (bannerGreen) GenPbxGreen else HoldAmber
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = containerBg,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(accent.copy(alpha = 0.18f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    accounts.isEmpty() -> "No SIP account"
                                    isRegistered -> "SIP Registered"
                                    else -> serviceStatus.ifBlank { "Offline" }
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isRegistered) {
                                    "SIP account is registered and ready to use"
                                } else if (accounts.isEmpty()) {
                                    "Tap + to add your SIP extension"
                                } else {
                                    "Tap Connect on any account to register"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isRegistered) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(Modifier.size(8.dp).background(GenPbxGreen, CircleShape))
                                Text("Live", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GenPbxGreen)
                            }
                        }
                    }
                }
            }

            items(accounts, key = { it.id }) { account ->
                var menuOpen by remember { mutableStateOf(false) }
                val connected = account.statusEnum == SipRegistrationStatus.REGISTERED
                val connecting = account.statusEnum == SipRegistrationStatus.REGISTERING
                val statusAccent = when {
                    connected -> GenPbxGreen
                    connecting -> HoldAmber
                    account.statusEnum == SipRegistrationStatus.AUTH_FAILED || account.statusEnum == SipRegistrationStatus.ERROR -> MissedRed
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val initials = account.username.take(2).ifBlank { account.label.take(2) }.uppercase()

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (account.isActive) 1.dp else 0.8.dp,
                        color = if (connected) GenPbxGreen.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("my_account_card_${account.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    if (connected) GenPbxGreen.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primaryContainer,
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initials,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (connected) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = account.username.ifBlank { account.label },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = statusAccent.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = when {
                                            connected -> "• Connected"
                                            connecting -> "• Syncing"
                                            else -> "• Offline"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = statusAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Ext: ${account.username} • ${account.domain}",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (account.isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "DEFAULT",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                if (connected || connecting) onDisconnectAccount(account)
                                else onConnectAccount(account)
                            },
                            shape = CircleShape,
                            color = if (connected || connecting) MissedRed.copy(alpha = 0.1f) else GenPbxGreen.copy(alpha = 0.12f),
                            border = BorderStroke(
                                1.dp,
                                if (connected || connecting) MissedRed.copy(alpha = 0.35f) else GenPbxGreen.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = if (connected || connecting) MissedRed else GenPbxGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (connected || connecting) "Disconnect" else "Connect",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (connected || connecting) MissedRed else GenPbxGreen
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Account options")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (!account.isActive) {
                                    DropdownMenuItem(
                                        text = { Text("Set as default") },
                                        leadingIcon = { Icon(Icons.Filled.CheckCircle, null) },
                                        onClick = {
                                            menuOpen = false
                                            onSetDefaultAccount(account.id)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Edit") },
                                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = {
                                        menuOpen = false
                                        onEditAccount(account)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ping server") },
                                    leadingIcon = { Icon(Icons.Filled.NetworkPing, null) },
                                    onClick = {
                                        menuOpen = false
                                        onPingAccount(account)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sync balance") },
                                    leadingIcon = { Icon(Icons.Filled.Sync, null) },
                                    onClick = {
                                        menuOpen = false
                                        onSyncBalance(account)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MissedRed) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MissedRed) },
                                    onClick = {
                                        menuOpen = false
                                        deleteTarget = account
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.accounts_usage_footer, accounts.size),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                )
            }
        }

        FloatingActionButton(
            onClick = onAddAccount,
            shape = CircleShape,
            containerColor = GenPbxCobalt,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("my_accounts_add_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add SIP Account")
        }
    }

    deleteTarget?.let { acc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${acc.label}?") },
            text = { Text("Remove SIP account ${acc.sipUri} from this device?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAccount(acc)
                        deleteTarget = null
                    }
                ) { Text("Delete", color = MissedRed) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun LanguageSubScreen(
    currentLanguage: String,
    onSelectLanguage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val systemLabel = remember { LocaleHelper.systemLanguageDisplayName() }
    val options = listOf(
        Triple("SYSTEM", stringResource(R.string.lang_use_system), "$systemLabel (phone setting)"),
        Triple("en", stringResource(R.string.lang_english), "English"),
        Triple("bn", stringResource(R.string.lang_bangla), "Bangla")
    )

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(options, key = { it.first }) { (code, title, subtitle) ->
            val selected = currentLanguage.equals(code, ignoreCase = true)
            Surface(
                onClick = { onSelectLanguage(code) },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("language_option_$code")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(subtitle, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(
                        selected = selected,
                        onClick = { onSelectLanguage(code) },
                        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

@Composable
internal fun BackgroundSetupSubScreen(
    isBatteryUnrestricted: Boolean,
    hasNotificationPermission: Boolean,
    hasDisplayOverAppsPermission: Boolean,
    hasFullScreenIntentPermission: Boolean,
    hasMicPermission: Boolean,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestDisplayOverAppsPermission: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val completedCount = listOf(
        isBatteryUnrestricted,
        hasNotificationPermission,
        hasDisplayOverAppsPermission,
        hasFullScreenIntentPermission,
        hasMicPermission
    ).count { it }
    val progress by animateFloatAsState(
        targetValue = completedCount / 5f,
        label = "bg_setup_progress"
    )

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.bg_setup_intro),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = GenPbxGreen,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .weight(1f)
                        .height(7.dp)
                )
                Text(
                    text = "$completedCount / 5",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        item {
            SettingsCardBlock {
                BackgroundChecklistRow(
                    icon = Icons.Filled.BatteryChargingFull,
                    title = stringResource(R.string.bg_step_battery),
                    subtitle = stringResource(R.string.bg_step_battery_sub),
                    done = isBatteryUnrestricted,
                    onClick = onOpenBatterySettings
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackgroundChecklistRow(
                    icon = Icons.Filled.Notifications,
                    title = stringResource(R.string.bg_step_notifications),
                    subtitle = stringResource(R.string.bg_step_notifications_sub),
                    done = hasNotificationPermission,
                    onClick = onRequestNotificationPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackgroundChecklistRow(
                    icon = Icons.Filled.Layers,
                    title = stringResource(R.string.perm_display_over_apps),
                    subtitle = stringResource(R.string.perm_display_over_apps_sub),
                    done = hasDisplayOverAppsPermission,
                    onClick = onRequestDisplayOverAppsPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackgroundChecklistRow(
                    icon = Icons.Filled.Fullscreen,
                    title = stringResource(R.string.bg_step_fullscreen),
                    subtitle = stringResource(R.string.bg_step_fullscreen_sub),
                    done = hasFullScreenIntentPermission,
                    onClick = onRequestFullScreenIntentPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                BackgroundChecklistRow(
                    icon = Icons.Filled.Mic,
                    title = stringResource(R.string.perm_microphone),
                    subtitle = stringResource(R.string.perm_microphone_sub),
                    done = hasMicPermission,
                    onClick = onRequestMicPermission
                )
            }
        }

        item {
            Text(
                text = "If NxtSip ever goes offline, tap Registration Status in Settings to reconnect.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun BackgroundChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    done: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        if (done) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Configured",
                tint = GenPbxGreen,
                modifier = Modifier.size(24.dp)
            )
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "Fix",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
internal fun AboutAppSubScreen(
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val features = remember {
        listOf(
            "HD Voice Calling",
            "Flexible Sign-in & Multi-Account Switching",
            "Call Hold, Transfer & In-Call Dialpad",
            "Detailed Call History & Live CDR Sync",
            "Contacts & Smart T9 Search",
            "Incoming Call Full-Screen & Alerts",
            "Background SIP Keepalive Service",
            "Connection Status Monitor",
            "Dark Mode, Bangla Language & Custom Ringtones"
        )
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logoPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var savingLogo by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        logoPreviewBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                context.resources.openRawResource(R.raw.nxtsip_logo).use { input ->
                    BitmapFactory.decodeStream(input, null, opts)
                }
            }.getOrNull()
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = GenPbxCobalt,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 26.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.img_nxtsip_icon),
                        contentDescription = "NxtSip logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("NxtSip", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text("Reliable SIP & Carrier Calling, Anywhere", fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        item {
            SettingsSectionLabel("BRAND LOGO (JPG)")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val bmp = logoPreviewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "NxtSip brand logo JPG preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(132.dp)
                                .clip(RoundedCornerShape(20.dp))
                        )
                    }
                    Button(
                        onClick = {
                            if (!savingLogo) {
                                savingLogo = true
                                scope.launch {
                                    LogoDownloadHelper.saveLogoAndToast(context)
                                    savingLogo = false
                                }
                            }
                        },
                        enabled = !savingLogo,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GenPbxCobalt),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_logo_jpg_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (savingLogo) "Saving JPG…" else "Download Logo (JPG)",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item {
            SettingsSectionLabel("ABOUT APPLICATION")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                Text(
                    text = "NxtSip is a lightweight, fast SIP calling app that connects your extensions directly to your VoIP provider for clear, reliable voice calls.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Text(
                    text = "It keeps registration active in the background so incoming calls ring even when the app is closed or your screen is off.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        item {
            SettingsSectionLabel("FEATURES")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                features.forEachIndexed { idx, label ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(GenPbxGreen.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = GenPbxGreen, modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        item {
            SettingsSectionLabel("APPLICATION INFORMATION")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                AboutInfoRow("Application Name", "NxtSip")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                AboutInfoRow("Version", BuildConfig.VERSION_NAME)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                AboutInfoRow("Platform", "Android")
            }
        }

        item {
            SettingsSectionLabel("SUPPORT")
            Spacer(Modifier.height(6.dp))
            SettingsCardBlock {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenExternalUrl("https://t.me/mdraihan_1490") }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Telegram Support Inbox", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                        Text("@mdraihan_1490", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun PrivacyPolicySubScreen(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsCardBlock {
                Text("Local-First Privacy", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Your SIP usernames, passwords, call history, custom ringtones, and contacts remain stored locally on your device. Credentials are only sent directly to your configured SIP server and provider portal to establish calls and sync your balance or CDR.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )
            }
        }
        item {
            SettingsCardBlock {
                Text("Permissions Usage", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Microphone is used exclusively during active voice calls.\n• Notifications & Full-screen alerts display incoming calls when your phone is locked.\n• Contacts (optional) displays caller names from your address book.\n• Phone permission enables optional direct SIM fallback calling.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 21.sp
                )
            }
        }
    }
}

@Composable
internal fun CallingAdvancedSubScreen(
    preferences: AppPreferences,
    activeAccount: SipAccountEntity?,
    onSelectRoute: (SettingsSubRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val gestureSubtitle = if (preferences.incomingCallGesture.equals("TAP", ignoreCase = true)) {
        "Single tap"
    } else {
        "Horizontal swipe"
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SettingsMainRow(
                icon = Icons.Filled.Shield,
                title = "Caller ID & spam",
                subtitle = if (preferences.callerIdEnabled) "Caller ID protection active" else "Off",
                onClick = { onSelectRoute(SettingsSubRoute.CALLER_ID_SPAM) },
                testTag = "settings_row_caller_id_spam"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility",
                subtitle = "TTY, hearing aids & RTT options",
                onClick = { onSelectRoute(SettingsSubRoute.ACCESSIBILITY) },
                testTag = "settings_row_accessibility"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.Block,
                title = "Blocked numbers",
                subtitle = "${preferences.blockedNumbers.size} blocked • Tap to manage",
                onClick = { onSelectRoute(SettingsSubRoute.BLOCKED_NUMBERS) },
                testTag = "settings_row_blocked_numbers"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.GraphicEq,
                title = "VoIP & FCM Push Proxy",
                subtitle = activeAccount?.label ?: "Configure codecs & FCM push wake",
                onClick = { onSelectRoute(SettingsSubRoute.VOIP_CODEC) },
                testTag = "settings_row_voip_codec"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.FiberManualRecord,
                title = "Call recording",
                subtitle = if (preferences.autoRecordCalls) "Always record SIP calls on" else "Record SIP calls & listen back",
                onClick = { onSelectRoute(SettingsSubRoute.CALL_RECORDING) },
                testTag = "settings_row_call_recording"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.SortByAlpha,
                title = "Display options",
                subtitle = "Sort by ${if (preferences.sortByLastName) "last name" else "first name"}",
                onClick = { onSelectRoute(SettingsSubRoute.DISPLAY_OPTIONS) },
                testTag = "settings_row_display_options"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.Swipe,
                title = "Incoming call gesture",
                subtitle = gestureSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.INCOMING_CALL_GESTURE) },
                testTag = "settings_row_incoming_gesture"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.VolumeUp,
                title = "Sounds, flash & extra vibration",
                subtitle = "Dial pad tones & flash alert",
                onClick = { onSelectRoute(SettingsSubRoute.SOUNDS_AND_VIBRATION) },
                testTag = "settings_row_sounds_vibration"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.MusicNote,
                title = "Contact ringtones",
                subtitle = "${preferences.contactRingtones.size} custom ringtone(s)",
                onClick = { onSelectRoute(SettingsSubRoute.CONTACT_RINGTONES) },
                testTag = "settings_row_contact_ringtones"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.Badge,
                title = "Calling card",
                subtitle = "Customize caller screen photos",
                onClick = { onSelectRoute(SettingsSubRoute.CALLING_CARD) },
                testTag = "settings_row_calling_card"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.RecordVoiceOver,
                title = "Caller ID announcement",
                subtitle = "Speak caller ID aloud",
                onClick = { onSelectRoute(SettingsSubRoute.CALLER_ID_ANNOUNCEMENT) },
                testTag = "settings_row_caller_id_announcement"
            )
        }
        item {
            SettingsMainRow(
                icon = Icons.Filled.ScreenRotation,
                title = "Flip To Silence",
                subtitle = if (preferences.flipToSilenceEnabled) "On" else "Off",
                onClick = { onSelectRoute(SettingsSubRoute.FLIP_TO_SILENCE) },
                testTag = "settings_row_flip_to_silence"
            )
        }
    }
}

@Composable
internal fun GenPbxSwitchRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(iconBg, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedThumbColor = Color.White
            )
        )
    }
}
