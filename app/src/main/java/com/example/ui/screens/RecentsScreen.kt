package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.ui.components.currentDayStartMs
import com.example.ui.components.formatDateGroupLabel
import com.example.ui.components.formatShortDuration
import com.example.ui.components.formatTimeOnly
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MissedRed
import com.example.viewmodel.HistoryFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecentsScreen(
    callLogs: List<CallLogEntity>,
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
    onOpenAnalytics: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenDialpad: () -> Unit,
    onClearMissedAlerts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }

    val groupedLogs by produceState<Map<String, List<CallLogEntity>>>(
        initialValue = emptyMap(),
        callLogs
    ) {
        value = withContext(Dispatchers.Default) {
            val todayStart = currentDayStartMs()
            val yesterdayStart = todayStart - 86_400_000L
            callLogs.groupBy { formatDateGroupLabel(it.timestamp, todayStart, yesterdayStart) }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Search Bar + Analytics & Theme action buttons (matches screenshot 2)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_history_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Analytics button
                Surface(
                    onClick = onOpenAnalytics,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_analytics_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.BarChart,
                            contentDescription = stringResource(R.string.cd_call_analytics),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Theme quick toggle button (emerald circle like screenshot 2)
                Surface(
                    onClick = onToggleTheme,
                    shape = CircleShape,
                    color = EmeraldPrimary,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_theme_toggle_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (themeMode == ThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = stringResource(R.string.cd_theme_toggle),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Filter Chips Row + Clear All
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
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
                } else if (callLogs.isNotEmpty()) {
                    TextButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier.testTag("clear_all_history_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_clear_all),
                            color = MissedRed,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Favorites Horizontal Strip
        if (favorites.isNotEmpty()) {
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.section_favorites),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(favorites, key = { "fav_${it.id}" }, contentType = { "favorite" }) { fav ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onCallClick(fav.phoneNumber, fav.name) }
                                    .padding(vertical = 4.dp)
                                    .testTag("favorite_avatar_${fav.id}")
                            ) {
                                ContactAvatar(
                                    name = fav.name,
                                    size = 58.dp,
                                    showFavoriteBadge = true
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = fav.name,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        if (callLogs.isEmpty()) {
            item {
                Spacer(modifier = Modifier.height(20.dp))
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = stringResource(R.string.empty_recents_title),
                    subtitle = stringResource(R.string.empty_recents_subtitle),
                    primaryActionLabel = "Open Dialpad",
                    onPrimaryAction = onOpenDialpad
                )
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.recents_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            groupedLogs.forEach { (dateHeader, logs) ->
                item(key = "hdr_$dateHeader", contentType = "header") {
                    Text(
                        text = dateHeader,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                items(logs, key = { it.id }, contentType = { "call_log" }) { log ->
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                onDeleteLog(log.id)
                                true
                            } else {
                                false
                            }
                        }
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        backgroundContent = {
                            val bgColor = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                                MissedRed
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(bgColor)
                                    .padding(end = 24.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = Color.White
                                )
                            }
                        }
                    ) {
                        CallLogRow(
                            log = log,
                            onRowClick = { onLogClick(log) },
                            onRowLongClick = { onDeleteLog(log.id) },
                            onCallClick = { onCallClick(log.phoneNumber, log.displayName) }
                        )
                    }
                }
            }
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
                    Text(stringResource(R.string.action_clear_all), color = MissedRed)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallLogRow(
    log: CallLogEntity,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit,
    onCallClick: () -> Unit
) {
    val isMissed = log.directionEnum == CallDirection.MISSED
    val isBlocked = log.directionEnum == CallDirection.BLOCKED
    val directionIcon = when (log.directionEnum) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
        CallDirection.BLOCKED -> Icons.Filled.Block
    }
    val directionTint = when (log.directionEnum) {
        CallDirection.MISSED, CallDirection.BLOCKED -> MissedRed
        CallDirection.INCOMING -> EmeraldPrimary
        CallDirection.OUTGOING -> MaterialTheme.colorScheme.primary
    }
    val directionText = when (log.directionEnum) {
        CallDirection.INCOMING -> "Received"
        CallDirection.OUTGOING -> "Outgoing"
        CallDirection.MISSED -> "Missed call"
        CallDirection.BLOCKED -> "Blocked"
    }
    val durationPart = if (log.durationSeconds > 0 && !isMissed && !isBlocked) {
        " • ${formatShortDuration(log.durationSeconds)}"
    } else {
        ""
    }
    val metaLine = remember(log.direction, log.callType, log.timestamp, log.durationSeconds) {
        "$directionText • ${log.callType} • ${formatTimeOnly(log.timestamp)}$durationPart"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = onRowLongClick
            )
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag("call_log_row_${log.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            name = log.displayName.ifBlank { log.phoneNumber },
            size = 48.dp
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.displayName.ifBlank { log.phoneNumber },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp
                ),
                color = if (isMissed) MissedRed else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = directionIcon,
                    contentDescription = directionText,
                    tint = directionTint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(
            onClick = onCallClick,
            modifier = Modifier.testTag("call_log_dial_${log.id}")
        ) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = "Call ${log.displayName}",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
