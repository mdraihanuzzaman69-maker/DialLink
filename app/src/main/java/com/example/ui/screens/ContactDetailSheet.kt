package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.formatDateGroupLabel
import com.example.ui.components.formatShortDuration
import com.example.ui.components.formatTimeOnly
import com.example.ui.components.groupCardShape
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
    onToggleBlock: () -> Unit = {},
    onUpdate: (String, String, Boolean) -> Unit,
    onDelete: () -> Unit,
    onEditCallingCard: () -> Unit = {}
) {
    val context = LocalContext.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showCallingCardBanner by rememberSaveable(contact.id) { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val showCollapsedTitle by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 220 }
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (showCollapsedTitle) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("contact_detail_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    title = {
                        AnimatedVisibility(
                            visible = showCollapsedTitle,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Text(
                                text = contact.name,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.testTag("contact_detail_favorite")
                        ) {
                            Icon(
                                imageVector = if (contact.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = if (contact.isFavorite) "Remove favorite" else "Add favorite",
                                tint = if (contact.isFavorite) GoldFavorite else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier.testTag("contact_detail_edit")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit contact"
                            )
                        }
                        IconButton(
                            onClick = onEditCallingCard,
                            modifier = Modifier.testTag("contact_detail_calling_card")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Style,
                                contentDescription = "Calling card"
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "profile_hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ContactAvatar(
                            name = contact.name,
                            size = 112.dp,
                            showFavoriteBadge = false
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = contact.name,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Normal,
                                fontSize = 28.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .widthIn(min = 104.dp)
                                    .height(52.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button, onClick = onSipCall)
                                    .testTag("contact_detail_sip_call")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 24.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Call,
                                        contentDescription = "Call ${contact.name}",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Call",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (showCallingCardBanner) {
                    item(key = "calling_card_promo") {
                        CallingCardPromoBanner(
                            contactName = contact.name,
                            isDark = isDark,
                            onClick = onEditCallingCard,
                            onDismiss = { showCallingCardBanner = false }
                        )
                    }
                }

                item(key = "phone_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onSipCall)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.phoneNumber,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBlocked) "Mobile • Blocked" else "Mobile",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isBlocked) MissedRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onSimCall,
                                modifier = Modifier.testTag("contact_detail_sim_call")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SimCard,
                                    contentDescription = "SIM call",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onMessage,
                                modifier = Modifier.testTag("contact_detail_message")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = "Send SMS",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                item(key = "recent_activity_section") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 20.dp,
                                topEnd = 20.dp,
                                bottomStart = if (recentLogs.isEmpty()) 20.dp else 4.dp,
                                bottomEnd = if (recentLogs.isEmpty()) 20.dp else 4.dp
                            ),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent activity",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (recentLogs.isEmpty()) {
                                    Text(
                                        text = "No calls yet",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (recentLogs.isNotEmpty()) {
                    val displayedLogs = recentLogs.take(20)
                    itemsIndexed(
                        items = displayedLogs,
                        key = { _, log -> "activity_${log.id}" }
                    ) { idx, log ->
                        val isLast = idx == displayedLogs.lastIndex
                        RecentActivityRow(
                            log = log,
                            shape = RoundedCornerShape(
                                topStart = 4.dp,
                                topEnd = 4.dp,
                                bottomStart = if (isLast) 20.dp else 4.dp,
                                bottomEnd = if (isLast) 20.dp else 4.dp
                            )
                        )
                    }
                }

                item(key = "contact_settings_header") {
                    Text(
                        text = "Contact settings",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 0.dp)
                    )
                }

                item(key = "contact_settings_group") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ContactSettingRow(
                            icon = Icons.Outlined.Share,
                            label = "Share contact",
                            shape = groupCardShape(isFirst = true, isLast = false),
                            testTag = "contact_detail_share",
                            onClick = { shareContact(context, contact) }
                        )
                        ContactSettingRow(
                            icon = Icons.Outlined.AddToHomeScreen,
                            label = "Add to home screen",
                            shape = groupCardShape(isFirst = false, isLast = false),
                            testTag = "contact_detail_pin_shortcut",
                            onClick = { pinContactShortcut(context, contact) }
                        )
                        ContactSettingRow(
                            icon = Icons.Outlined.Delete,
                            label = stringResource(R.string.action_delete),
                            tint = MissedRed,
                            shape = groupCardShape(isFirst = false, isLast = true),
                            testTag = "contact_detail_delete",
                            onClick = onDelete
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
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
                            .height(48.dp)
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
private fun CallingCardPromoBanner(
    contactName: String,
    isDark: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val cardColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cardColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Minimal geometric illustration representing a customizable calling card
            Box(
                modifier = Modifier.size(56.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Warm sun accent behind the card
                    drawCircle(
                        color = Color(0xFFFFB74D),
                        radius = size.minDimension * 0.24f,
                        center = Offset(size.width * 0.34f, size.height * 0.22f)
                    )
                    // Card body
                    drawRoundRect(
                        color = Color(0xFFE8EEF5),
                        topLeft = Offset(size.width * 0.16f, size.height * 0.16f),
                        size = Size(size.width * 0.66f, size.height * 0.76f),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )
                    // Stylized portrait silhouette
                    drawCircle(
                        color = Color(0xFF263238),
                        radius = size.minDimension * 0.16f,
                        center = Offset(size.width * 0.49f, size.height * 0.44f)
                    )
                    drawRoundRect(
                        color = Color(0xFF37474F),
                        topLeft = Offset(size.width * 0.29f, size.height * 0.60f),
                        size = Size(size.width * 0.40f, size.height * 0.28f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    )
                    // Tiny green badge dot at bottom right
                    drawCircle(
                        color = Color(0xFF22C55E),
                        radius = size.minDimension * 0.08f,
                        center = Offset(size.width * 0.84f, size.height * 0.80f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Try adding a calling card",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Customize how $contactName appears during calls",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("contact_detail_dismiss_calling_card")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss calling card suggestion",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun RecentActivityRow(
    log: CallLogEntity,
    shape: RoundedCornerShape
) {
    val dir = log.directionEnum
    val isMissed = dir == CallDirection.MISSED
    val isBlocked = dir == CallDirection.BLOCKED
    val dirIcon = when (dir) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
        CallDirection.BLOCKED -> Icons.Filled.Block
    }
    val dirText = when (dir) {
        CallDirection.INCOMING -> "Received call"
        CallDirection.OUTGOING -> "Outgoing call"
        CallDirection.MISSED -> "Missed call"
        CallDirection.BLOCKED -> "Blocked call"
    }
    val dayLabel = formatDateGroupLabel(log.timestamp)
    val timeLabel = formatTimeOnly(log.timestamp)
    val dateTimeText = if (dayLabel.equals("Today", ignoreCase = true)) {
        timeLabel
    } else {
        "$dayLabel\n$timeLabel"
    }
    val durStr = if (log.durationSeconds > 0 && !isMissed && !isBlocked) {
        " • ${formatShortDuration(log.durationSeconds)}"
    } else {
        ""
    }
    val typeLabel = when {
        log.callType.equals("SIM", ignoreCase = true) -> "Mobile"
        log.accountLabel.isNotBlank() -> log.accountLabel
        else -> "SIP"
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Call,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dirText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp
                    ),
                    color = if (isMissed || isBlocked) MissedRed else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = dirIcon,
                        contentDescription = dirText,
                        tint = if (isMissed || isBlocked) MissedRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "$typeLabel$durStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = dateTimeText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable
private fun ContactSettingRow(
    icon: ImageVector,
    label: String,
    shape: RoundedCornerShape,
    testTag: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.5.sp
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun shareContact(context: Context, contact: ContactEntity) {
    val shareText = "${contact.name}\n${contact.phoneNumber}"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, contact.name)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share contact"))
    }.onFailure {
        Toast.makeText(context, "Unable to share contact", Toast.LENGTH_SHORT).show()
    }
}

private fun pinContactShortcut(context: Context, contact: ContactEntity) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
        Toast.makeText(context, "Home screen shortcuts are not supported on this launcher", Toast.LENGTH_SHORT).show()
        return
    }
    val launchIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra("shortcut_phone_number", contact.phoneNumber)
    }
    val shortcut = ShortcutInfoCompat.Builder(context, "contact_${contact.id}_${contact.phoneNumber}")
        .setShortLabel(contact.name.ifBlank { contact.phoneNumber }.take(20))
        .setLongLabel(contact.name.ifBlank { contact.phoneNumber })
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(launchIntent)
        .build()
    val ok = runCatching {
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }.getOrDefault(false)
    Toast.makeText(
        context,
        if (ok) "Shortcut added to home screen" else "Could not add shortcut",
        Toast.LENGTH_SHORT
    ).show()
}
