package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.ThemeMode
import com.example.ui.components.ContactAvatar
import com.example.ui.components.DialLinkFilterChip
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.EmeraldPrimary
import com.example.viewmodel.CallLogRowUi
import com.example.viewmodel.ContactRowUi
import com.example.viewmodel.HistoryFilter
import com.example.viewmodel.RecentsListItem

@Composable
fun RecentsScreen(
    items: List<RecentsListItem>,
    favorites: List<ContactEntity>,
    searchQuery: String,
    activeFilter: HistoryFilter,
    themeMode: ThemeMode,
    onSearchChange: (String) -> Unit,
    onFilterChange: (HistoryFilter) -> Unit,
    onClearAll: () -> Unit,
    onDeleteLog: (Long) -> Unit,
    onCallClick: (String, String?) -> Unit,
    onLogClick: (CallLogEntity) -> Unit,
    onContactClick: (ContactEntity) -> Unit = { onCallClick(it.phoneNumber, it.name) },
    onCopyNumber: (String) -> Unit = {},
    onEditNumberBeforeCall: (String) -> Unit = {},
    onOpenAnalytics: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenDialpad: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    onAddContactClick: (phoneNumber: String, displayName: String) -> Unit = { _, _ -> },
    onBlockOrReportClick: (phoneNumber: String) -> Unit = {},
    onClearMissedAlerts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var favoritesExpanded by remember { mutableStateOf(true) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            item(key = "recents_search", contentType = "search") {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(54.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("recents_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "Open menu",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_history_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("history_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onOpenAnalytics,
                                modifier = Modifier.testTag("open_analytics_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BarChart,
                                    contentDescription = stringResource(R.string.cd_call_analytics),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = onToggleTheme,
                                modifier = Modifier.testTag("quick_theme_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (themeMode == ThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = stringResource(R.string.cd_theme_toggle),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "recents_filters", contentType = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HistoryFilter.entries.forEach { filter ->
                        DialLinkFilterChip(
                            label = filter.label,
                            selected = activeFilter == filter,
                            onClick = { onFilterChange(filter) },
                            testTag = "history_filter_${filter.name.lowercase()}"
                        )
                    }
                    if (activeFilter == HistoryFilter.MISSED) {
                        TextButton(
                            onClick = onClearMissedAlerts,
                            modifier = Modifier.testTag("clear_missed_alerts_button")
                        ) {
                            Text(
                                text = "Clear alerts",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else if (items.isNotEmpty()) {
                        TextButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.testTag("clear_all_history_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_clear_all),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            item(key = "recents_favorites", contentType = "favorites_strip") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { favoritesExpanded = !favoritesExpanded }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.section_favorites),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (favoritesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (favoritesExpanded) "Collapse favorites" else "Expand favorites",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    AnimatedVisibility(visible = favoritesExpanded) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "fav_add_btn") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onAddContactClick("", "") }
                                        .padding(vertical = 4.dp)
                                        .testTag("recents_add_favorite_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PersonAdd,
                                            contentDescription = "Add contact",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Add",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            items(favorites, key = { it.id }, contentType = { "favorite" }) { fav ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onCallClick(fav.phoneNumber, fav.name) }
                                        .padding(vertical = 4.dp)
                                        .testTag("favorite_avatar_${fav.id}")
                                ) {
                                    ContactAvatar(
                                        name = fav.name,
                                        size = 54.dp,
                                        showFavoriteBadge = true
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = fav.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            if (items.isEmpty()) {
                item(key = "recents_empty", contentType = "empty") {
                    Spacer(modifier = Modifier.height(24.dp))
                    EmptyStateCard(
                        icon = Icons.Filled.History,
                        title = stringResource(R.string.empty_recents_title),
                        subtitle = stringResource(R.string.empty_recents_subtitle),
                        primaryActionLabel = "Open Keypad",
                        onPrimaryAction = onOpenDialpad
                    )
                }
            } else {
                itemsIndexed(
                    items = items,
                    key = { _, it -> it.stableKey },
                    contentType = { _, it ->
                        when (it) {
                            is RecentsListItem.Header -> "header"
                            is RecentsListItem.ContactMatch -> "contact_match"
                            is RecentsListItem.Row -> "call_log"
                        }
                    }
                ) { idx, entry ->
                    when (entry) {
                        is RecentsListItem.Header -> Text(
                            text = entry.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                        )
                        is RecentsListItem.ContactMatch -> {
                            val isFirst = idx == 0 || items[idx - 1] is RecentsListItem.Header
                            val isLast = idx == items.lastIndex || items[idx + 1] !is RecentsListItem.ContactMatch
                            ContactSearchMatchRow(
                                row = entry.model,
                                isFirstInGroup = isFirst,
                                isLastInGroup = isLast,
                                onContactClick = onContactClick,
                                onCallClick = onCallClick
                            )
                        }
                        is RecentsListItem.Row -> {
                            val isFirst = idx == 0 || items[idx - 1] !is RecentsListItem.Row
                            val isLast = idx == items.lastIndex || items[idx + 1] !is RecentsListItem.Row
                            CallLogCardRow(
                                row = entry.model,
                                isFirstInGroup = isFirst,
                                isLastInGroup = isLast,
                                onLogClick = onLogClick,
                                onDeleteLog = onDeleteLog,
                                onCallClick = onCallClick,
                                onCopyNumber = onCopyNumber,
                                onEditNumberBeforeCall = onEditNumberBeforeCall,
                                onBlockOrReportClick = onBlockOrReportClick
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onOpenDialpad,
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 2.dp,
                pressedElevation = 4.dp
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .size(56.dp)
                .testTag("recents_dialpad_fab")
        ) {
            Icon(
                imageVector = Icons.Filled.Dialpad,
                contentDescription = stringResource(R.string.nav_dialpad),
                modifier = Modifier.size(24.dp)
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear call history?") },
            text = { Text("This will remove all saved call records from Dial Sip.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    }
                ) {
                    Text(stringResource(R.string.action_clear_all), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ContactSearchMatchRow(
    row: ContactRowUi,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onContactClick: (ContactEntity) -> Unit,
    onCallClick: (String, String?) -> Unit
) {
    val contact = row.entity
    val topCorner = if (isFirstInGroup) 20.dp else 4.dp
    val bottomCorner = if (isLastInGroup) 20.dp else 4.dp
    val shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner, bottomStart = bottomCorner, bottomEnd = bottomCorner)
    val startsWithLetter = contact.name.trim().firstOrNull()?.isLetter() == true

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .clickable { onContactClick(contact) }
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
            .testTag("recents_contact_match_${contact.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (startsWithLetter) {
            ContactAvatar(
                name = contact.name,
                size = 44.dp,
                precomputedInitial = row.avatarInitial,
                precomputedColor = row.avatarColor
            )
        } else {
            NeutralPersonAvatar()
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.displayName,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, fontSize = 15.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = contact.phoneNumber,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(role = Role.Button) { onCallClick(contact.phoneNumber, contact.name) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Call,
                contentDescription = "Call ${contact.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun NeutralPersonAvatar() {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallLogCardRow(
    row: CallLogRowUi,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onLogClick: (CallLogEntity) -> Unit,
    onDeleteLog: (Long) -> Unit,
    onCallClick: (String, String?) -> Unit,
    onCopyNumber: (String) -> Unit,
    onEditNumberBeforeCall: (String) -> Unit,
    onBlockOrReportClick: (String) -> Unit
) {
    val log = row.log
    var menuExpanded by remember { mutableStateOf(false) }

    val isMissed = row.direction == CallDirection.MISSED
    val directionIcon = when (row.direction) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
        CallDirection.BLOCKED -> Icons.Filled.Block
    }
    val directionTint = when {
        row.isSpam || row.isBlocked || isMissed -> MaterialTheme.colorScheme.error
        row.direction == CallDirection.INCOMING -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val titleWithCount = if (row.groupedCount > 1) "${row.displayTitle} (${row.groupedCount})" else row.displayTitle
    val topCorner = if (isFirstInGroup) 20.dp else 4.dp
    val bottomCorner = if (isLastInGroup) 20.dp else 4.dp
    val cardShape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner, bottomStart = bottomCorner, bottomEnd = bottomCorner)
    val showLetterAvatar = row.isSavedContact && row.displayTitle.trim().firstOrNull()?.isLetter() == true

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surfaceContainer, cardShape)
                .combinedClickable(
                    onClick = { menuExpanded = true },
                    onLongClick = { onLogClick(log) }
                )
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
                .testTag("call_log_row_${log.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showLetterAvatar) {
                ContactAvatar(
                    name = row.displayTitle,
                    size = 44.dp,
                    precomputedInitial = row.avatarInitial,
                    precomputedColor = row.avatarColor
                )
            } else {
                NeutralPersonAvatar()
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleWithCount,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isMissed || row.isSpam) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 15.5.sp
                    ),
                    color = if (isMissed || row.isSpam) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (row.isSpam) Icons.Filled.Report else directionIcon,
                        contentDescription = row.directionText,
                        tint = directionTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = row.metaLine,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = row.carrierLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = EmeraldPrimary,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button) { onCallClick(log.phoneNumber, log.displayName) }
                    .testTag("call_log_dial_${log.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Call,
                    contentDescription = "Call ${row.displayTitle}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = log.phoneNumber.ifBlank { row.displayTitle },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DropdownMenuItem(
                text = { Text("Copy number") },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onCopyNumber(log.phoneNumber)
                }
            )
            DropdownMenuItem(
                text = { Text("Edit number before call") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onEditNumberBeforeCall(log.phoneNumber)
                }
            )
            DropdownMenuItem(
                text = { Text("Block or report") },
                leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onBlockOrReportClick(log.phoneNumber)
                }
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = {
                    menuExpanded = false
                    onDeleteLog(log.id)
                }
            )
        }
    }
}
