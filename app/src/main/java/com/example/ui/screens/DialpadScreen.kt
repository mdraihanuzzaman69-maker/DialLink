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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PlusJakartaSansFamily

private data class DialKey(val digit: Char, val letters: String = "")

private val DialKeys = listOf(
    listOf(DialKey('1', ""), DialKey('2', "ABC"), DialKey('3', "DEF")),
    listOf(DialKey('4', "GHI"), DialKey('5', "JKL"), DialKey('6', "MNO")),
    listOf(DialKey('7', "PQRS"), DialKey('8', "TUV"), DialKey('9', "WXYZ")),
    listOf(DialKey('*', ""), DialKey('0', "+"), DialKey('#', ""))
)

private val DialCallButtonBrush = Brush.horizontalGradient(listOf(EmeraldPrimary, EmeraldDeep))

@Composable
fun DialpadScreen(
    dialedNumber: String,
    matchingContacts: List<ContactEntity>,
    accounts: List<SipAccountEntity>,
    voicemailNumber: String = "*97",
    speedDialMap: Map<Int, String> = emptyMap(),
    hapticEnabled: Boolean = true,
    onDigitPress: (Char) -> Unit,
    onSetNumber: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearNumber: () -> Unit,
    onSipCall: (String, String?) -> Unit,
    onSimCall: (String, String?) -> Unit,
    onSelectAccount: (Long) -> Unit,
    onOpenAddAccount: () -> Unit,
    onSpeedDialUnassigned: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeAccount = remember(accounts) {
        accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top area: Smart T9 matching contacts / quick account info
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

        // Elevated rounded keypad panel — splits display row from static keys grid to prevent lag
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DialpadDisplayRow(
                    dialedNumber = dialedNumber,
                    accounts = accounts,
                    onSetNumber = onSetNumber,
                    onBackspace = onBackspace,
                    onClearNumber = onClearNumber,
                    onSimCall = { onSimCall(dialedNumber, null) },
                    onSelectAccount = onSelectAccount,
                    onOpenAddAccount = onOpenAddAccount
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Static isolated keypad grid (never recomposes when digits change!)
                DialpadKeysGrid(
                    hapticEnabled = hapticEnabled,
                    speedDialMap = speedDialMap,
                    voicemailNumber = voicemailNumber,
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
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                DialpadCallRow(
                    hasDigits = dialedNumber.isNotBlank(),
                    hasActiveAccount = activeAccount != null,
                    onSipCall = { onSipCall(dialedNumber, null) },
                    onSimCall = { onSimCall(dialedNumber, null) }
                )
            }
        }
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
    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        if (matchingContacts.isNotEmpty()) {
            Text(
                text = if (dialedNumberEmpty) {
                    stringResource(R.string.section_most_called)
                } else {
                    stringResource(R.string.section_matching_contacts)
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(matchingContacts, key = { it.id }, contentType = { "match" }) { contact ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onContactCall(contact) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContactAvatar(name = contact.name, size = 44.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = contact.phoneNumber,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable(role = Role.Button) { onContactCall(contact) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = "Call ${contact.name}",
                                tint = EmeraldPrimary,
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
                    Text(
                        text = if (activeAccount != null) {
                            "Calling via ${activeAccount.label}"
                        } else {
                            "Smart T9 Dialpad"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (activeAccount != null) {
                            "${activeAccount.transport} • ${activeAccount.preferredCodec}"
                        } else {
                            stringResource(R.string.dialpad_empty_hint)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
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
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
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
                            showMenu = false
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("+ Add SIP Account") },
                    onClick = {
                        showMenu = false
                        onOpenAddAccount()
                    }
                )
                if (dialedNumber.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Dial via SIM") },
                        onClick = {
                            showMenu = false
                            onSimCall()
                        }
                    )
                }
            }
        }

        Text(
            text = dialedNumber.ifEmpty { "01XXX-XXXXXX" },
            fontFamily = JetBrainsMonoFamily,
            fontWeight = if (dialedNumber.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
            fontSize = when {
                dialedNumber.length > 15 -> 20.sp
                dialedNumber.length > 11 -> 23.sp
                else -> 26.sp
            },
            color = if (dialedNumber.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .testTag("dialpad_number_display")
        )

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
                modifier = Modifier.size(20.dp)
            )
        }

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
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialpadKeysGrid(
    hapticEnabled: Boolean,
    speedDialMap: Map<Int, String>,
    voicemailNumber: String,
    onDigitPress: (Char) -> Unit,
    onVoicemailCall: () -> Unit,
    onSpeedDialCall: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val keyBg = MaterialTheme.colorScheme.surfaceVariant
    val keyText = MaterialTheme.colorScheme.onSurface
    val subText = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DialKeys.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val speedDigit = key.digit.digitToIntOrNull()
                    val hasLongAction = key.digit == '0' || key.digit == '1' || (speedDigit != null && speedDigit in 2..9)
                    val clickMod = if (hasLongAction) {
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = ripple(bounded = true, radius = 36.dp),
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
                            indication = ripple(bounded = true, radius = 36.dp),
                            onClick = {
                                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDigitPress(key.digit)
                            }
                        )
                    }

                    val subLabel = when {
                        key.digit == '1' -> "VM"
                        speedDigit != null && speedDialMap.containsKey(speedDigit) -> "${key.letters} •"
                        else -> key.letters
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(keyBg, CircleShape)
                            .then(clickMod)
                            .testTag("dial_key_${key.digit}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = key.digit.toString(),
                                fontFamily = PlusJakartaSansFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 27.sp,
                                lineHeight = 28.sp,
                                color = keyText
                            )
                            if (subLabel.isNotEmpty()) {
                                Text(
                                    text = subLabel,
                                    fontSize = 10.sp,
                                    fontWeight = if (key.digit == '1' || (speedDigit != null && speedDialMap.containsKey(speedDigit))) FontWeight.SemiBold else FontWeight.Medium,
                                    letterSpacing = 0.8.sp,
                                    color = if (speedDigit != null && speedDialMap.containsKey(speedDigit)) MaterialTheme.colorScheme.primary else subText
                                )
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
    hasDigits: Boolean,
    hasActiveAccount: Boolean,
    onSipCall: () -> Unit,
    onSimCall: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasDigits) {
            Surface(
                onClick = onSimCall,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(54.dp)
                    .testTag("dialpad_sim_call_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.SimCard,
                        contentDescription = stringResource(R.string.action_call_sim),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
        }

        Box(
            modifier = Modifier
                .height(58.dp)
                .width(if (hasDigits) 172.dp else 196.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(DialCallButtonBrush)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSipCall()
                }
                .testTag("dialpad_call_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = stringResource(R.string.action_call_sip),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (hasActiveAccount) "SIP Call" else "Call",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }
    }
}
