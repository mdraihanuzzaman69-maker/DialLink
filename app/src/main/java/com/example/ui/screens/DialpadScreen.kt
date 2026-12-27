package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.telecom.SimSlotInfo
import com.example.ui.components.ContactAvatar
import com.example.ui.components.groupCardShape
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PlusJakartaSansFamily

private data class DialKey(val digit: Char, val letters: String = "")

private val DialKeys = listOf(
    listOf(DialKey('1', ""), DialKey('2', "ABC"), DialKey('3', "DEF")),
    listOf(DialKey('4', "GHI"), DialKey('5', "JKL"), DialKey('6', "MNO")),
    listOf(DialKey('7', "PQRS"), DialKey('8', "TUV"), DialKey('9', "WXYZ")),
    listOf(DialKey('*', ""), DialKey('0', "+"), DialKey('#', ""))
)

private val GoogleCallGreen = Color(0xFF1A7F3C)
private val DarkCallGreen = Color(0xFF4BB66D)
private val DarkCallContent = Color(0xFF111C14)
private val DarkDialpadSheet = Color(0xFF2B2D2B)
private val DarkDialpadKey = Color(0xFF161716)

@Composable
fun DialpadScreen(
    dialedNumber: String,
    matchingContacts: List<ContactEntity>,
    accounts: List<SipAccountEntity>,
    availableSims: List<SimSlotInfo> = emptyList(),
    voicemailNumber: String = "*97",
    speedDialMap: Map<Int, String> = emptyMap(),
    hapticEnabled: Boolean = true,
    onDigitPress: (Char) -> Unit,
    onSetNumber: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearNumber: () -> Unit,
    onSipCall: (String, String?) -> Unit,
    onSimCall: (String, String?, SimSlotInfo?) -> Unit,
    onSelectAccount: (Long) -> Unit,
    onOpenAddAccount: () -> Unit,
    onSpeedDialUnassigned: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeAccount = remember(accounts) {
        accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }
    var showDualSimPicker by remember { mutableStateOf(false) }

    fun triggerSimCall() {
        val target = dialedNumber.trim()
        if (target.isEmpty()) return
        if (availableSims.size > 1) {
            showDualSimPicker = true
        } else {
            onSimCall(target, null, availableSims.firstOrNull())
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top area: Smart T9 matching / Suggested contacts
        DialpadMatchesSection(
            dialedNumberEmpty = dialedNumber.isBlank(),
            matchingContacts = matchingContacts,
            activeAccount = activeAccount,
            onContactCall = { contact ->
                onSetNumber(contact.phoneNumber)
                onSipCall(contact.phoneNumber, contact.name)
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )

        val isLight = MaterialTheme.colorScheme.background.red > 0.5f
        val sheetBg = if (isLight) com.example.ui.theme.LightKeypadSheet else DarkDialpadSheet

        // Material 3 Expressive Dialpad bottom area (preserves dialer box & SIM options)
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = sheetBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DialpadDisplayRow(
                    dialedNumber = dialedNumber,
                    accounts = accounts,
                    onSetNumber = onSetNumber,
                    onBackspace = onBackspace,
                    onClearNumber = onClearNumber,
                    onSimCall = ::triggerSimCall,
                    onSelectAccount = onSelectAccount,
                    onOpenAddAccount = onOpenAddAccount
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Oval pill keys with stacked digit + letters / voicemail / + underneath
                DialpadKeysGrid(
                    hapticEnabled = hapticEnabled,
                    speedDialMap = speedDialMap,
                    onDigitPress = onDigitPress,
                    onVoicemailCall = {
                        val vm = voicemailNumber.trim().ifEmpty { "*97" }
                        onSipCall(vm, "Voicemail")
                    },
                    onSpeedDialCall = { digit ->
                        val assigned = speedDialMap[digit]
                        if (!assigned.isNullOrBlank()) {
                            onSipCall(assigned, "Speed Dial #$digit")
                        } else {
                            onSpeedDialUnassigned(digit)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                DialpadCallRow(
                    hasNumber = dialedNumber.isNotBlank(),
                    hasActiveAccount = activeAccount != null,
                    simCount = availableSims.size,
                    isLight = isLight,
                    onSipCall = { onSipCall(dialedNumber, null) },
                    onSimCall = ::triggerSimCall
                )
            }
        }
    }

    if (showDualSimPicker) {
        AlertDialog(
            onDismissRequest = { showDualSimPicker = false },
            title = { Text("Choose SIM card") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableSims.forEach { sim ->
                        Surface(
                            onClick = {
                                showDualSimPicker = false
                                onSimCall(dialedNumber.trim(), null, sim)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sim_picker_slot_${sim.slotIndex}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SimCard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column {
                                    Text(
                                        text = sim.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = sim.carrierName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDualSimPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DialpadMatchesSection(
    dialedNumberEmpty: Boolean,
    matchingContacts: List<ContactEntity>,
    activeAccount: SipAccountEntity?,
    onContactCall: (ContactEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(horizontal = 12.dp)) {
        if (matchingContacts.isNotEmpty()) {
            Text(
                text = if (dialedNumberEmpty) "Suggested" else stringResource(R.string.section_matching_contacts),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 6.dp)
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = matchingContacts,
                    key = { _, c -> c.id },
                    contentType = { _, _ -> "match" }
                ) { idx, contact ->
                    val shape = groupCardShape(idx == 0, idx == matchingContacts.lastIndex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { onContactCall(contact) }
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContactAvatar(name = contact.name, size = 40.dp)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.5.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Mobile ${contact.phoneNumber}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onContactCall(contact) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Call,
                                contentDescription = "Call ${contact.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (activeAccount != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "Calling via ${activeAccount.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${activeAccount.transport} • ${activeAccount.preferredCodec}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = "Keypad",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.dialpad_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialpadDisplayRow(
    dialedNumber: String,
    accounts: List<SipAccountEntity>,
    onSetNumber: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearNumber: () -> Unit,
    onSimCall: () -> Unit,
    onSelectAccount: (Long) -> Unit,
    onOpenAddAccount: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    var showMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dialedNumber.isEmpty()) {
            IconButton(
                onClick = {
                    val pasted = clipboard.getText()?.text.orEmpty()
                    if (pasted.isNotBlank()) onSetNumber(pasted)
                },
                modifier = Modifier.testTag("dialpad_paste_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentPaste,
                    contentDescription = stringResource(R.string.action_paste),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        } else {
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.testTag("dialpad_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Dialpad options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showMenu) {
                    DialpadOptionsMenu(
                        accounts = accounts,
                        dialedNumber = dialedNumber,
                        onDismiss = { showMenu = false },
                        onSelectAccount = onSelectAccount,
                        onOpenAddAccount = onOpenAddAccount,
                        onSimCall = onSimCall
                    )
                }
            }
        }

        Text(
            text = dialedNumber,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Medium,
            fontSize = when {
                dialedNumber.length > 15 -> 22.sp
                dialedNumber.length > 11 -> 26.sp
                else -> 32.sp
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .testTag("dialpad_number_display")
        )

        if (dialedNumber.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onBackspace()
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClearNumber()
                        }
                    )
                    .testTag("dialpad_backspace_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = stringResource(R.string.action_backspace),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else {
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.testTag("dialpad_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Dialpad options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (showMenu) {
                    DialpadOptionsMenu(
                        accounts = accounts,
                        dialedNumber = dialedNumber,
                        onDismiss = { showMenu = false },
                        onSelectAccount = onSelectAccount,
                        onOpenAddAccount = onOpenAddAccount,
                        onSimCall = onSimCall
                    )
                }
            }
        }
    }
}

@Composable
private fun DialpadOptionsMenu(
    accounts: List<SipAccountEntity>,
    dialedNumber: String,
    onDismiss: () -> Unit,
    onSelectAccount: (Long) -> Unit,
    onOpenAddAccount: () -> Unit,
    onSimCall: () -> Unit
) {
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss
    ) {
        accounts.forEach { acc ->
            DropdownMenuItem(
                text = {
                    Text(
                        if (acc.isActive) "✓ ${acc.label} (${acc.preferredCodec})"
                        else acc.label
                    )
                },
                onClick = {
                    onSelectAccount(acc.id)
                    onDismiss()
                }
            )
        }
        DropdownMenuItem(
            text = { Text("+ Add SIP Account") },
            onClick = {
                onDismiss()
                onOpenAddAccount()
            }
        )
        if (dialedNumber.isNotBlank()) {
            DropdownMenuItem(
                text = { Text("Dial via SIM") },
                onClick = {
                    onDismiss()
                    onSimCall()
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialpadKeysGrid(
    hapticEnabled: Boolean,
    speedDialMap: Map<Int, String>,
    onDigitPress: (Char) -> Unit,
    onVoicemailCall: () -> Unit,
    onSpeedDialCall: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isLight = MaterialTheme.colorScheme.background.red > 0.5f
    val keyBg = if (isLight) Color.White else DarkDialpadKey
    val keyText = if (isLight) MaterialTheme.colorScheme.onSurface else Color.White
    val subText = if (isLight) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFD2D4D0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DialKeys.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val speedDigit = key.digit.digitToIntOrNull()
                    val hasLongAction = key.digit == '0' || key.digit == '1' || (speedDigit != null && speedDigit in 2..9)
                    val clickMod = if (hasLongAction) {
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true),
                            onClick = {
                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigitPress(key.digit)
                            },
                            onLongClick = {
                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (key.digit) {
                                    '0' -> onDigitPress('+')
                                    '1' -> onVoicemailCall()
                                    else -> speedDigit?.let(onSpeedDialCall)
                                }
                            }
                        )
                    } else {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true),
                            onClick = {
                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigitPress(key.digit)
                            }
                        )
                    }

                    val hasSpeedDial = speedDigit != null && speedDialMap.containsKey(speedDigit)
                    val subLabel = when {
                        hasSpeedDial && key.letters.isNotEmpty() -> "${key.letters}•"
                        hasSpeedDial -> "•"
                        else -> key.letters
                    }

                    // Oval pill key with digit stacked centered above letters / voicemail / +
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp)
                            .clip(CircleShape)
                            .background(keyBg)
                            .then(clickMod)
                            .testTag("dial_key_${key.digit}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = key.digit.toString(),
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = if (key.digit == '*') 30.sp else 27.sp,
                                lineHeight = 28.sp,
                                color = keyText
                            )
                            when {
                                key.digit == '1' -> {
                                    Icon(
                                        imageVector = Icons.Outlined.Voicemail,
                                        contentDescription = "Voicemail",
                                        tint = subText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                subLabel.isNotEmpty() -> {
                                    Text(
                                        text = subLabel,
                                        fontSize = if (key.digit == '0') 13.sp else 10.5.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.7.sp,
                                        color = if (hasSpeedDial) MaterialTheme.colorScheme.primary else subText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialpadCallRow(
    hasNumber: Boolean,
    hasActiveAccount: Boolean,
    simCount: Int,
    isLight: Boolean = false,
    onSipCall: () -> Unit,
    onSimCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Compact centered Call pill (matches green Call pill in Dark & Light themes)
        val callContainer = if (isLight) GoogleCallGreen else DarkCallGreen
        val callContent = if (isLight) Color.White else DarkCallContent
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onSipCall()
            },
            shape = CircleShape,
            color = callContainer,
            contentColor = callContent,
            modifier = Modifier
                .widthIn(min = 132.dp)
                .height(54.dp)
                .testTag("dialpad_call_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = stringResource(R.string.action_call_sip),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (hasNumber && hasActiveAccount) "SIP Call" else "Call",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.5.sp
                    )
                )
            }
        }

        // Sleek compact SIM pill when a number is typed (keeps empty state ultra-clean like Google Phone)
        if (hasNumber) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSimCall()
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .widthIn(min = 98.dp)
                    .height(54.dp)
                    .testTag("dialpad_sim_call_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SimCard,
                        contentDescription = stringResource(R.string.action_call_sim),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (simCount > 1) "SIM ▾" else "SIM",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.5.sp
                        )
                    )
                }
            }
        }
    }
}
