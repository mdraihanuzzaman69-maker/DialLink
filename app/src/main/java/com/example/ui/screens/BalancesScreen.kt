package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.CallLogEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.data.local.ThemeMode
import com.example.sip.CallStatusPromptType
import com.example.ui.components.AdvancedCallSettingsCard
import com.example.ui.components.CdrRecord
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GooglePhoneSettingsCard
import com.example.ui.components.RecentCdrCard
import com.example.ui.components.formatCurrency
import com.example.ui.components.formatMinutesSeconds
import com.example.ui.theme.EmeraldBadgeText
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily
import kotlin.math.roundToInt

@Composable
fun BalancesScreen(
    accounts: List<SipAccountEntity>,
    callLogs: List<CallLogEntity>,
    remoteCdrRows: List<CdrRecord>,
    preferences: AppPreferences,
    syncingBalanceIds: Set<Long>,
    balanceSyncNotes: Map<Long, String>,
    balanceNeedsVerifyIds: Set<Long>,
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isDefaultDialer: Boolean = false,
    onRequestDefaultDialer: () -> Unit = {},
    serviceStatus: String,
    sipTraceLog: List<String> = emptyList(),
    isCheckingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onOpenBackgroundPopupSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRecharge: (SipAccountEntity) -> Unit,
    onSyncCdr: () -> Unit,
    onCdrRowClick: (CdrRecord) -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onSetActive: (Long) -> Unit,
    onRegister: (SipAccountEntity) -> Unit,
    onSyncBalance: (SipAccountEntity) -> Unit,
    onVerifyAmarIp: (SipAccountEntity) -> Unit,
    onPing: (SipAccountEntity) -> Unit,
    onTopUp: (SipAccountEntity, Double) -> Unit,
    onDeleteAccount: (SipAccountEntity) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onCodecChange: (String) -> Unit,
    onDtmfToggle: (Boolean) -> Unit,
    onAutoRecordToggle: (Boolean) -> Unit,
    onLowData2gToggle: (Boolean) -> Unit = {},
    onReconnectSip: () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit,
    onCallerIdToggle: (Boolean) -> Unit = {},
    onSpamProtectionToggle: (Boolean) -> Unit = {},
    onVibrateOnRingToggle: (Boolean) -> Unit = {},
    onHapticDialpadToggle: (Boolean) -> Unit = {},
    onAssistedDialingToggle: (Boolean) -> Unit = {},
    onCountryCodeChange: (String) -> Unit = {},
    onVoicemailNumberChange: (String) -> Unit = {},
    onLastNameFirstToggle: (Boolean) -> Unit = {},
    onBlockNumber: (String) -> Unit = {},
    onUnblockNumber: (String) -> Unit = {},
    onSaveQuickResponses: (List<String>) -> Unit = {},
    onSetSpeedDial: (Int, String) -> Unit = { _, _ -> },
    onEmergencyDial: (String) -> Unit = {},
    onNearbyPlacesSearch: (String) -> Unit = {},
    onAnnounceModeChange: (String) -> Unit = {},
    onAnnounceRepeatToggle: (Boolean) -> Unit = {},
    onAnnounceMissedToggle: (Boolean) -> Unit = {},
    onFlashAlertToggle: (Boolean) -> Unit = {},
    onBlockUnknownToggle: (Boolean) -> Unit = {},
    onBlockPrivateToggle: (Boolean) -> Unit = {},
    onAutoAnswerSecondsChange: (Int) -> Unit = {},
    onAutoRedialBusyToggle: (Boolean) -> Unit = {},
    onRecordingAnnounceToggle: (Boolean) -> Unit = {},
    onAutoRouteBluetoothToggle: (Boolean) -> Unit = {},
    onLargeCallButtonsToggle: (Boolean) -> Unit = {},
    onMissedReminderMinutesChange: (Int) -> Unit = {},
    playingStatusPrompt: CallStatusPromptType? = null,
    onSwitchedOffModeToggle: (Boolean) -> Unit = {},
    onCallWaitingToggle: (Boolean) -> Unit = {},
    onCallStatusVoicePromptsToggle: (Boolean) -> Unit = {},
    onToggleStatusPromptPreview: (CallStatusPromptType) -> Unit = {},
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var topUpTarget by remember { mutableStateOf<SipAccountEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<SipAccountEntity?>(null) }

    val activeAcc = remember(accounts) {
        accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }
    val maxReached = accounts.size >= 3

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section Header
        item(key = "balances_header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.balances_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (accounts.isEmpty()) {
                            stringResource(R.string.balances_subtitle)
                        } else {
                            "${accounts.size}/3 SIP accounts • Switch anytime"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (accounts.isNotEmpty()) {
                    Surface(
                        onClick = onAddAccount,
                        shape = CircleShape,
                        color = if (maxReached) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (maxReached) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_sip_account_button")
                    ) {
                        Text(
                            text = if (maxReached) "3/3 Saved" else stringResource(R.string.action_add_sip_account),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        if (accounts.size > 1) {
            item(key = "account_switcher_strip", contentType = "switcher") {
                AccountSwitcherStrip(
                    accounts = accounts,
                    onSelectAccount = onSetActive
                )
            }
        }

        if (accounts.isEmpty()) {
            item(key = "accounts_empty", contentType = "empty") {
                EmptyStateCard(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = stringResource(R.string.empty_accounts_title),
                    subtitle = stringResource(R.string.empty_accounts_subtitle),
                    primaryActionLabel = stringResource(R.string.action_add_sip_account),
                    onPrimaryAction = onAddAccount,
                    modifier = Modifier.padding(horizontal = 0.dp)
                )
            }
        } else {
            items(accounts, key = { it.id }, contentType = { "sip_account" }) { account ->
                SipAccountBalanceCard(
                    account = account,
                    isSyncingBalance = syncingBalanceIds.contains(account.id),
                    balanceSyncNote = balanceSyncNotes[account.id],
                    needsManualVerify = balanceNeedsVerifyIds.contains(account.id),
                    onSetActive = { onSetActive(account.id) },
                    onRegister = { onRegister(account) },
                    onSyncBalance = { onSyncBalance(account) },
                    onVerifyAmarIp = { onVerifyAmarIp(account) },
                    onPing = { onPing(account) },
                    onTopUp = { topUpTarget = account },
                    onEdit = { onEditAccount(account) },
                    onDelete = { deleteTarget = account }
                )
            }
        }

        // Dynamic Recharge card opening the active provider's recharge/portal URL
        if (activeAcc != null && activeAcc.rechargeUrl.isNotBlank()) {
            item(key = "recharge_card", contentType = "recharge") {
                RechargeCard(
                    account = activeAcc,
                    onRecharge = { onRecharge(activeAcc) }
                )
            }
        }

        // Recent CDR table only shown when a SIP account is configured
        if (activeAcc != null) {
            item(key = "recent_cdr_card", contentType = "cdr") {
                val isAnySyncing = syncingBalanceIds.contains(activeAcc.id)
                RecentCdrCard(
                    remoteCdrRows = remoteCdrRows,
                    localCallLogs = callLogs,
                    activeAccount = activeAcc,
                    isSyncing = isAnySyncing,
                    onSyncClick = onSyncCdr,
                    onRowClick = onCdrRowClick
                )
            }
        }

        // Clean Audio Codecs, Background Service & Calling Preferences Card
        item(key = "audio_settings_card", contentType = "settings_audio") {
            CallingPreferencesCard(
                preferences = preferences,
                hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                hasNotificationPermission = hasNotificationPermission,
                isBatteryUnrestricted = isBatteryUnrestricted,
                hasOpenedBatterySettings = hasOpenedBatterySettings,
                hasConfirmedBackgroundPopup = hasConfirmedBackgroundPopup,
                isDefaultDialer = isDefaultDialer,
                onRequestDefaultDialer = onRequestDefaultDialer,
                serviceStatus = serviceStatus,
                sipTraceLog = sipTraceLog,
                isCheckingUpdate = isCheckingUpdate,
                onCheckUpdate = onCheckUpdate,
                onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission,
                onOpenBackgroundPopupSettings = onOpenBackgroundPopupSettings,
                onOpenBatterySettings = onOpenBatterySettings,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onCurrencyChange = onCurrencyChange,
                onCodecChange = onCodecChange,
                onDtmfToggle = onDtmfToggle,
                onAutoRecordToggle = onAutoRecordToggle,
                onLowData2gToggle = onLowData2gToggle,
                onReconnectSip = onReconnectSip,
                onThemeModeChange = onThemeModeChange
            )
        }

        // Google Phone Features, Caller ID, Spam, Blocked Numbers, Speed Dial & Safety
        item(key = "google_phone_settings_card", contentType = "settings_phone") {
            GooglePhoneSettingsCard(
                preferences = preferences,
                onCallerIdToggle = onCallerIdToggle,
                onSpamProtectionToggle = onSpamProtectionToggle,
                onVibrateOnRingToggle = onVibrateOnRingToggle,
                onHapticDialpadToggle = onHapticDialpadToggle,
                onAssistedDialingToggle = onAssistedDialingToggle,
                onCountryCodeChange = onCountryCodeChange,
                onVoicemailNumberChange = onVoicemailNumberChange,
                onLastNameFirstToggle = onLastNameFirstToggle,
                onBlockNumber = onBlockNumber,
                onUnblockNumber = onUnblockNumber,
                onSaveQuickResponses = onSaveQuickResponses,
                onSetSpeedDial = onSetSpeedDial,
                onEmergencyDial = onEmergencyDial,
                onNearbyPlacesSearch = onNearbyPlacesSearch
            )
        }

        // Advanced Calling, Voice Announcements, Flash, Bluetooth, Auto-Answer & Recordings
        item(key = "advanced_call_settings_card", contentType = "settings_advanced") {
            AdvancedCallSettingsCard(
                preferences = preferences,
                onAnnounceModeChange = onAnnounceModeChange,
                onAnnounceRepeatToggle = onAnnounceRepeatToggle,
                onAnnounceMissedToggle = onAnnounceMissedToggle,
                onFlashAlertToggle = onFlashAlertToggle,
                onBlockUnknownToggle = onBlockUnknownToggle,
                onBlockPrivateToggle = onBlockPrivateToggle,
                onAutoAnswerSecondsChange = onAutoAnswerSecondsChange,
                onAutoRedialBusyToggle = onAutoRedialBusyToggle,
                onRecordingAnnounceToggle = onRecordingAnnounceToggle,
                onAutoRouteBluetoothToggle = onAutoRouteBluetoothToggle,
                onLargeCallButtonsToggle = onLargeCallButtonsToggle,
                onMissedReminderMinutesChange = onMissedReminderMinutesChange,
                playingStatusPrompt = playingStatusPrompt,
                onSwitchedOffModeToggle = onSwitchedOffModeToggle,
                onCallWaitingToggle = onCallWaitingToggle,
                onCallStatusVoicePromptsToggle = onCallStatusVoicePromptsToggle,
                onToggleStatusPromptPreview = onToggleStatusPromptPreview,
                onNotify = onNotify
            )
        }
    }

    topUpTarget?.let { acc ->
        TopUpBalanceDialog(
            account = acc,
            onDismiss = { topUpTarget = null },
            onConfirm = { amount ->
                onTopUp(acc, amount)
                topUpTarget = null
            }
        )
    }

    deleteTarget?.let { acc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${acc.label}?") },
            text = { Text("This removes the saved SIP credentials and balance tracking for ${acc.sipUri}.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAccount(acc)
                        deleteTarget = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MissedRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun AccountSwitcherStrip(
    accounts: List<SipAccountEntity>,
    onSelectAccount: (Long) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sip_account_switcher"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Switch Active SIP Line",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${accounts.size}/3 slots used",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                accounts.forEach { acc ->
                    val dotColor = when {
                        acc.isActive && acc.statusEnum == SipRegistrationStatus.REGISTERED -> EmeraldPrimary
                        acc.statusEnum == SipRegistrationStatus.REGISTERING -> HoldAmber
                        acc.isActive && (acc.statusEnum == SipRegistrationStatus.ERROR || acc.statusEnum == SipRegistrationStatus.AUTH_FAILED) -> MissedRed
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    }
                    Surface(
                        onClick = { onSelectAccount(acc.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (acc.isActive) EmeraldContainerLight else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .then(
                                if (acc.isActive) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = EmeraldPrimary.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                } else Modifier
                            )
                            .testTag("switch_sip_pill_${acc.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(dotColor, CircleShape)
                            )
                            Text(
                                text = acc.label,
                                fontSize = 13.sp,
                                fontWeight = if (acc.isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (acc.isActive) EmeraldBadgeText else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RechargeCard(
    account: SipAccountEntity,
    onRecharge: () -> Unit
) {
    val host = remember(account.portalUrl, account.label, account.domain) {
        account.portalHost.ifBlank { "provider portal" }
    }
    Surface(
        onClick = onRecharge,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = EmeraldPrimary.copy(alpha = 0.38f),
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("recharge_amarip_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(EmeraldPrimary.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.recharge_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$host • Instant online recharge",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Button(
                onClick = onRecharge,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("recharge_amarip_button")
            ) {
                Text(
                    text = stringResource(R.string.action_recharge),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1
                )
                Spacer(Modifier.width(5.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open recharge link",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun SipAccountBalanceCard(
    account: SipAccountEntity,
    isSyncingBalance: Boolean,
    balanceSyncNote: String?,
    needsManualVerify: Boolean,
    onSetActive: () -> Unit,
    onRegister: () -> Unit,
    onSyncBalance: () -> Unit,
    onVerifyAmarIp: () -> Unit,
    onPing: () -> Unit,
    onTopUp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = when (account.statusEnum) {
        SipRegistrationStatus.REGISTERED -> EmeraldPrimary
        SipRegistrationStatus.REGISTERING -> HoldAmber
        SipRegistrationStatus.AUTH_FAILED, SipRegistrationStatus.ERROR -> MissedRed
        SipRegistrationStatus.UNREGISTERED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (account.isActive) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = EmeraldPrimary.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(22.dp)
                    )
                } else {
                    Modifier
                }
            )
            .testTag("sip_account_card_${account.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = account.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (account.isActive) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = EmeraldContainerLight
                            ) {
                                Text(
                                    text = "Active",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EmeraldBadgeText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = account.sipUri,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Registration status dot
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    if (account.statusEnum == SipRegistrationStatus.REGISTERING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(10.dp),
                            strokeWidth = 1.5.dp,
                            color = statusColor
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(statusColor, CircleShape)
                        )
                    }
                    Text(
                        text = when (account.statusEnum) {
                            SipRegistrationStatus.REGISTERED -> "Online"
                            SipRegistrationStatus.REGISTERING -> "Syncing"
                            SipRegistrationStatus.AUTH_FAILED -> "Auth Error"
                            SipRegistrationStatus.ERROR -> "Offline"
                            SipRegistrationStatus.UNREGISTERED -> if (account.isActive) "Ready" else "Standby"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Big Emerald Balance + Blue Approx Minutes + Sync pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = formatCurrency(account.balance, account.currencySymbol),
                        fontFamily = PlusJakartaSansFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        color = EmeraldPrimary,
                        letterSpacing = (-0.8).sp,
                        maxLines = 1
                    )
                    Text(
                        text = "≈ ${formatMinutesSeconds(account.estimatedMinutes)}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }

                Surface(
                    onClick = onSyncBalance,
                    enabled = !isSyncingBalance,
                    shape = RoundedCornerShape(16.dp),
                    color = EmeraldContainerLight,
                    contentColor = EmeraldBadgeText,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sync_balance_button_${account.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isSyncingBalance) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 1.6.dp,
                                color = EmeraldBadgeText
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = "Sync balance from ${account.portalHost.ifBlank { "provider" }}",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = if (isSyncingBalance) "Syncing" else "Sync",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val transportDisplay = if (account.transport.equals("AUTO", ignoreCase = true)) "Auto" else account.transport
            val codecDisplay = if (account.preferredCodec.equals("AUTO", ignoreCase = true)) "Auto" else account.preferredCodec
            val rateCaption = if (account.currencySymbol == "৳" && account.ratePerMinute < 1.0) {
                "At ${(account.ratePerMinute * 100).roundToInt()} poisha/minute • $transportDisplay • $codecDisplay"
            } else {
                "At ${formatCurrency(account.ratePerMinute, account.currencySymbol)}/minute • $transportDisplay • $codecDisplay"
            }
            Text(
                text = rateCaption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val subStatus = when {
                isSyncingBalance && !balanceSyncNote.isNullOrBlank() -> balanceSyncNote
                account.statusEnum == SipRegistrationStatus.ERROR || account.statusEnum == SipRegistrationStatus.AUTH_FAILED ->
                    account.lastStatusMessage.ifBlank { balanceSyncNote.orEmpty() }
                else -> balanceSyncNote ?: account.lastStatusMessage
            }
            if (subStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = subStatus,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    TextButton(
                        onClick = onRegister,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.action_register), fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton(
                        onClick = onPing,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.NetworkPing, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.action_ping), fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton(
                        onClick = onTopUp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text(stringResource(R.string.action_top_up), fontSize = 12.sp, maxLines = 1)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!account.isActive) {
                        Surface(
                            onClick = onSetActive,
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldContainerLight,
                            contentColor = EmeraldBadgeText,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("activate_sip_button_${account.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Switch to ${account.label}",
                                    tint = EmeraldBadgeText,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Switch",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MissedRed.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallingPreferencesCard(
    preferences: AppPreferences,
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isDefaultDialer: Boolean = false,
    onRequestDefaultDialer: () -> Unit = {},
    serviceStatus: String,
    sipTraceLog: List<String>,
    isCheckingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onOpenBackgroundPopupSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onCurrencyChange: (String) -> Unit,
    onCodecChange: (String) -> Unit,
    onDtmfToggle: (Boolean) -> Unit,
    onAutoRecordToggle: (Boolean) -> Unit,
    onLowData2gToggle: (Boolean) -> Unit = {},
    onReconnectSip: () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit
) {
    val codecs = listOf("AUTO" to "Auto", "PCMU" to "G.711u", "PCMA" to "G.711a")

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Default Audio Codec
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Preferred VoIP Codec",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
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

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onLowData2gToggle(!preferences.lowData2gMode) }
                    .padding(vertical = 4.dp)
                    .testTag("low_data_2g_mode_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Low Data / 2G Voice Mode", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (preferences.lowData2gMode) {
                            "Always On • 40ms framing, silence saving & deeper buffer"
                        } else {
                            "Auto • Turns on automatically on weak or 2G networks"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.lowData2gMode,
                    onCheckedChange = onLowData2gToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary),
                    modifier = Modifier.testTag("low_data_2g_mode_switch")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Appearance Theme
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    val selected = preferences.themeMode == mode
                    Surface(
                        onClick = { onThemeModeChange(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            // Switches
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDtmfToggle(!preferences.dtmfTonesEnabled) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Dialpad DTMF Tones", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Play keypad feedback tones when dialing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.dtmfTonesEnabled,
                    onCheckedChange = onDtmfToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAutoRecordToggle(!preferences.autoRecordCalls) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-record SIP Calls", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Save WAV recordings privately on this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = preferences.autoRecordCalls,
                    onCheckedChange = onAutoRecordToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Background & Call Display",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            PermissionStatusRow(
                title = "Default phone app",
                subtitle = if (isDefaultDialer) "Dial Sip is set as your default phone app" else "Tap to set Dial Sip as your default phone app",
                isGranted = isDefaultDialer,
                grantedLabel = "Default",
                allowClickWhenGranted = true,
                onClick = onRequestDefaultDialer
            )
            PermissionStatusRow(
                title = "Full-screen call alerts",
                subtitle = if (hasFullScreenIntentPermission) "Incoming calls wake screen with Answer & Decline" else "Tap to allow full-screen lockscreen call alerts",
                isGranted = hasFullScreenIntentPermission,
                onClick = onRequestFullScreenIntentPermission
            )
            PermissionStatusRow(
                title = "Display over other apps",
                subtitle = if (hasConfirmedBackgroundPopup) "Incoming calls can appear over other apps & background" else "Tap to enable Dial Sip in Display over other apps",
                isGranted = hasConfirmedBackgroundPopup,
                onClick = onOpenBackgroundPopupSettings
            )
            PermissionStatusRow(
                title = "Call notifications",
                subtitle = if (hasNotificationPermission) "Ringtone & lockscreen alerts active" else "Tap to enable incoming call alerts",
                isGranted = hasNotificationPermission,
                onClick = onRequestNotificationPermission
            )
            PermissionStatusRow(
                title = "Unrestricted battery (Keep alive)",
                subtitle = if (isBatteryUnrestricted) {
                    "App stays online in background & Doze mode"
                } else if (hasOpenedBatterySettings) {
                    "Select 'Unrestricted' so incoming calls never drop"
                } else {
                    "Tap to prevent Android from sleeping Dial Sip"
                },
                isGranted = isBatteryUnrestricted,
                grantedLabel = "Active",
                allowClickWhenGranted = true,
                onClick = onOpenBatterySettings
            )
            val isListenerOnline = serviceStatus.startsWith("Online")
            val isSwitchedOff = serviceStatus.startsWith("Switched off") || preferences.switchedOffMode
            val isListenerOffline = isSwitchedOff || serviceStatus.startsWith("Offline") || serviceStatus.startsWith("Auth failed")
            val listenerDotColor = when {
                isListenerOnline -> EmeraldPrimary
                isListenerOffline -> MissedRed
                else -> HoldAmber
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isSwitchedOff, onClick = onReconnectSip)
                    .padding(vertical = 6.dp)
                    .testTag("sip_listener_reconnect_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Background SIP listener", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        serviceStatus.ifBlank { "Ready" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isListenerOnline) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = listenerDotColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (isSwitchedOff) "Switched off" else "Reconnect",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = listenerDotColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(listenerDotColor, CircleShape)
                    )
                }
            }

            if (sipTraceLog.isNotEmpty()) {
                var showTrace by remember { mutableStateOf(false) }
                val traceContext = androidx.compose.ui.platform.LocalContext.current
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { showTrace = !showTrace }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SIP event log (${sipTraceLog.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                sipTraceLog.first(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            if (showTrace) "Hide" else "View",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (showTrace) {
                        Spacer(modifier = Modifier.height(8.dp))
                        sipTraceLog.forEach { entry ->
                            Text(
                                entry,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                val cm = traceContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                cm?.setPrimaryClip(
                                    android.content.ClipData.newPlainText("SIP Log", sipTraceLog.joinToString("\n"))
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Copy SIP log")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isCheckingUpdate, onClick = onCheckUpdate)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("App Updates", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Dial Sip v${com.example.BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = onCheckUpdate,
                    enabled = !isCheckingUpdate,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("check_update_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.6.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = if (isCheckingUpdate) "Checking…" else "Check",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    allowClickWhenGranted: Boolean = false,
    grantedLabel: String = "Allowed",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isGranted || allowClickWhenGranted, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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

@Composable
private fun TopUpBalanceDialog(
    account: SipAccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amountText by remember { mutableStateOf("50") }
    val presets = listOf("20", "50", "100", "200")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Top up ${account.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current balance: ${formatCurrency(account.balance, account.currencySymbol)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Amount (${account.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        Surface(
                            onClick = { amountText = preset },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "+${account.currencySymbol}$preset",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amountText.toDoubleOrNull() ?: 0.0
                    if (value > 0.0) onConfirm(value)
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                Text("Add Balance")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
