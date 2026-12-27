package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.formatDateGroupLabel
import com.example.ui.components.formatShortDuration
import com.example.ui.components.formatTimeOnly
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldFavorite
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailSheet(
    contact: ContactEntity,
    isBlocked: Boolean,
    recentLogs: List<CallLogEntity> = emptyList(),
    onDismiss: () -> Unit,
    onSipCall: () -> Unit,
    onSimCall: () -> Unit,
    onMessage: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleBlock: () -> Unit,
    onUpdate: (String, String, Boolean) -> Unit,
    onDelete: () -> Unit,
    onEditCallingCard: () -> Unit = {}
) {
    var showEditDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ContactAvatar(name = contact.name, size = 72.dp, showFavoriteBadge = contact.isFavorite)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = contact.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = contact.phoneNumber,
                fontFamily = JetBrainsMonoFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSipCall,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("contact_detail_sip_call")
                ) {
                    Icon(Icons.Filled.Call, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("SIP")
                }
                Button(
                    onClick = onSimCall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("contact_detail_sim_call")
                ) {
                    Icon(Icons.Filled.SimCard, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("SIM")
                }
                OutlinedButton(
                    onClick = onMessage,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("contact_detail_message")
                ) {
                    Icon(Icons.Filled.ChatBubbleOutline, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("SMS")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Recent activity call history section matching Google Phone screenshot
            if (recentLogs.isNotEmpty()) {
                Text(
                    text = "Recent activity",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentLogs.take(3).forEach { log ->
                            val dir = log.directionEnum
                            val isMissed = dir == CallDirection.MISSED
                            val dirIcon = when (dir) {
                                CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
                                CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
                                CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
                                CallDirection.BLOCKED -> Icons.Filled.Block
                            }
                            val dirText = when (dir) {
                                CallDirection.INCOMING -> "Received"
                                CallDirection.OUTGOING -> "Outgoing"
                                CallDirection.MISSED -> "Missed call"
                                CallDirection.BLOCKED -> "Blocked"
                            }
                            val durStr = if (log.durationSeconds > 0 && !isMissed) " • ${formatShortDuration(log.durationSeconds)}" else ""
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = dirIcon,
                                        contentDescription = dirText,
                                        tint = if (isMissed) MissedRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(
                                            text = dirText,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = if (isMissed) MissedRed else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${log.callType} • ${formatTimeOnly(log.timestamp)}$durStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = formatDateGroupLabel(log.timestamp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ContactInfoRow("Source", if (contact.isFromDevice) "Synced from phone" else "Saved in Dial Sip")
                    ContactInfoRow("Total calls", contact.callCount.toString())
                    contact.lastCalledAt?.let { lastTs ->
                        ContactInfoRow("Last called", "${formatDateGroupLabel(lastTs)} • ${formatTimeOnly(lastTs)}")
                    }
                    ContactInfoRow("Status", if (isBlocked) "Blocked" else "Allowed")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (contact.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = null,
                        tint = if (contact.isFavorite) GoldFavorite else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(if (contact.isFavorite) "Unstar" else "Favorite")
                }
                TextButton(
                    onClick = onEditCallingCard,
                    modifier = Modifier.testTag("contact_detail_calling_card")
                ) {
                    Icon(Icons.Filled.Style, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Card")
                }
                TextButton(
                    onClick = { showEditDialog = true },
                    modifier = Modifier.testTag("contact_detail_edit")
                ) {
                    Icon(Icons.Filled.Edit, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Edit")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onToggleBlock,
                    modifier = Modifier.testTag("contact_detail_block")
                ) {
                    Icon(
                        Icons.Filled.Block,
                        null,
                        tint = if (isBlocked) EmeraldPrimary else MissedRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (isBlocked) "Unblock" else "Block number",
                        color = if (isBlocked) EmeraldPrimary else MissedRed
                    )
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("contact_detail_delete")
                ) {
                    Icon(Icons.Filled.Delete, null, tint = MissedRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.action_delete), color = MissedRed)
                }
            }
        }
    }

    if (showEditDialog) {
        var name by remember(contact.id) { mutableStateOf(contact.name) }
        var phone by remember(contact.id) { mutableStateOf(contact.phoneNumber) }
        var isFav by remember(contact.id) { mutableStateOf(contact.isFavorite) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone number or SIP extension") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isFav = !isFav }
                    ) {
                        Checkbox(checked = isFav, onCheckedChange = { isFav = it })
                        Text("Favorite contact")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdate(name.trim(), phone.trim(), isFav)
                        showEditDialog = false
                    },
                    enabled = phone.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ContactInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
