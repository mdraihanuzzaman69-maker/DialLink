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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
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
import com.example.data.local.CallLogEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.ui.components.CdrRecord
import com.example.ui.components.EmptyStateCard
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

private val ProfileMissedReminderOptions = listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m")

@Composable
fun BalancesScreen(
    accounts: List<SipAccountEntity>,
    syncingBalanceIds: Set<Long>,
    balanceSyncNotes: Map<Long, String>,
    callLogs: List<CallLogEntity> = emptyList(),
    remoteCdrRows: List<CdrRecord> = emptyList(),
    missedCallReminderMinutes: Int = 0,
    onSyncCdr: () -> Unit = {},
    onCdrRowClick: (CdrRecord) -> Unit = {},
    onMissedReminderMinutesChange: (Int) -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onRecharge: (SipAccountEntity) -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onSetActive: (Long) -> Unit,
    onRegister: (SipAccountEntity) -> Unit,
    onSyncBalance: (SipAccountEntity) -> Unit,
    onPing: (SipAccountEntity) -> Unit,
    onTopUp: (SipAccountEntity, Double) -> Unit,
    onDeleteAccount: (SipAccountEntity) -> Unit,
    onOpenSettings: () -> Unit,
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
                        text = "${accounts.size}/3 SIP accounts • Switch anytime",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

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
                    onSetActive = { onSetActive(account.id) },
                    onRegister = { onRegister(account) },
                    onSyncBalance = { onSyncBalance(account) },
                    onPing = { onPing(account) },
                    onTopUp = { topUpTarget = account },
                    onEdit = { onEditAccount(account) },
                    onDelete = { deleteTarget = account }
                )
            }
        }

        if (activeAcc != null && activeAcc.rechargeUrl.isNotBlank()) {
            item(key = "recharge_card", contentType = "recharge") {
                RechargeCard(
                    account = activeAcc,
                    onRecharge = { onRecharge(activeAcc) }
                )
            }
        }

        // Single Google Phone style Settings entry card (matching Profile screenshot)
        item(key = "profile_settings_entry", contentType = "settings_entry") {
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_settings_entry_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(SettingsBadgeBlue, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Audio, Caller ID, Recording, Sounds, Notifications & Updates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Open Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Live CDR moved from bottom of Settings directly into Profile
        if (activeAcc != null) {
            item(key = "profile_recent_cdr", contentType = "cdr") {
                RecentCdrCard(
                    remoteCdrRows = remoteCdrRows,
                    localCallLogs = callLogs,
                    activeAccount = activeAcc,
                    isSyncing = syncingBalanceIds.contains(activeAcc.id),
                    onSyncClick = onSyncCdr,
                    onRowClick = onCdrRowClick
                )
            }
        }

        item(key = "profile_missed_reminder", contentType = "reminder") {
            SettingsCardBlock {
                Text(
                    "Missed call reminder",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileMissedReminderOptions.forEach { (min, label) ->
                        val selected = missedCallReminderMinutes == min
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
            }
        }

        item(key = "profile_help_feedback", contentType = "help") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsSectionLabel(stringResource(R.string.help_feedback_title))
                SettingsCardBlock {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenExternalUrl("https://t.me/mdraihan_1490") }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.help_telegram_title), fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.help_telegram_subtitle),
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenExternalUrl("https://t.me/dailsipapp") }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Forum, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.feedback_telegram_title), fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.feedback_telegram_subtitle),
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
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
    onSetActive: () -> Unit,
    onRegister: () -> Unit,
    onSyncBalance: () -> Unit,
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
                } else Modifier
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    if (account.statusEnum == SipRegistrationStatus.REGISTERING) {
                        CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = statusColor)
                    } else {
                        Box(modifier = Modifier.size(7.dp).background(statusColor, CircleShape))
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
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.6.dp, color = EmeraldBadgeText)
                        } else {
                            Icon(Icons.Filled.Sync, contentDescription = "Sync balance", modifier = Modifier.size(14.dp))
                        }
                        Text(if (isSyncingBalance) "Syncing" else "Sync", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
            Text(text = rateCaption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            val subStatus = when {
                isSyncingBalance && !balanceSyncNote.isNullOrBlank() -> balanceSyncNote
                account.statusEnum == SipRegistrationStatus.ERROR || account.statusEnum == SipRegistrationStatus.AUTH_FAILED ->
                    account.lastStatusMessage.ifBlank { balanceSyncNote.orEmpty() }
                else -> balanceSyncNote ?: account.lastStatusMessage
            }
            if (subStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subStatus,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    TextButton(onClick = onRegister, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.action_register), fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton(onClick = onPing, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                        Icon(Icons.Filled.NetworkPing, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.action_ping), fontSize = 12.sp, maxLines = 1)
                    }
                    TextButton(onClick = onTopUp, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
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
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Switch to ${account.label}", tint = EmeraldBadgeText, modifier = Modifier.size(14.dp))
                                Text("Switch", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete), tint = MissedRed.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                    }
                }
            }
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
