package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.SipAccountEntity
import com.example.ui.theme.EmeraldBadgeText
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MissedRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Call Detail Record model supporting SIP provider web portals:
 * DATE | CALLER | CALLEE | DURATION | COST | STATUS
 */
data class CdrRecord(
    val id: String,
    val date: String,
    val caller: String,
    val callee: String,
    val duration: String,
    val cost: String,
    val status: String,
    val isRemote: Boolean = false
)

private val cdrDateFmt = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd/MM/yyyy, HH:mm:ss", Locale.US)
}

fun CallLogEntity.toCdrRecord(activeSipUsername: String?): CdrRecord {
    val sipUser = activeSipUsername?.takeIf { it.isNotBlank() } ?: accountLabel.ifBlank { "SIP" }
    val caller = when (directionEnum) {
        CallDirection.INCOMING, CallDirection.MISSED, CallDirection.BLOCKED -> phoneNumber
        CallDirection.OUTGOING -> sipUser
    }
    val callee = when (directionEnum) {
        CallDirection.INCOMING, CallDirection.MISSED, CallDirection.BLOCKED -> sipUser
        CallDirection.OUTGOING -> phoneNumber
    }
    val mm = (durationSeconds / 60).coerceAtLeast(0)
    val ss = (durationSeconds % 60).coerceAtLeast(0)
    val durStr = String.format(Locale.US, "%02d:%02d", mm, ss)
    val costStr = formatCurrency(cost, currencySymbol)
    val statusStr = when {
        durationSeconds > 0 -> "COMPLETED"
        directionEnum == CallDirection.BLOCKED -> "BLOCKED"
        directionEnum == CallDirection.MISSED -> "MISSED"
        else -> "FAILED"
    }
    return CdrRecord(
        id = "local_$id",
        date = cdrDateFmt.get()?.format(Date(timestamp)).orEmpty(),
        caller = caller,
        callee = callee,
        duration = durStr,
        cost = costStr,
        status = statusStr,
        isRemote = false
    )
}

@Composable
fun RecentCdrCard(
    remoteCdrRows: List<CdrRecord>,
    localCallLogs: List<CallLogEntity>,
    activeAccount: SipAccountEntity?,
    isSyncing: Boolean,
    onSyncClick: (() -> Unit)? = null,
    onRowClick: ((CdrRecord) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rows = remember(remoteCdrRows, localCallLogs, activeAccount?.username) {
        if (remoteCdrRows.isNotEmpty()) {
            remoteCdrRows
        } else {
            localCallLogs.map { it.toCdrRecord(activeAccount?.username) }
        }
    }
    val pageSize = 5
    val totalPages = ((rows.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    var currentPage by remember(rows.size) { mutableIntStateOf(0) }
    val safePage = currentPage.coerceIn(0, totalPages - 1)
    val startIdx = safePage * pageSize
    val endIdx = (startIdx + pageSize).coerceAtMost(rows.size)
    val pageRows = remember(rows, safePage) {
        if (rows.isNotEmpty()) rows.subList(startIdx, endIdx) else emptyList()
    }
    val providerHost = activeAccount?.portalHost.orEmpty()
    val sourceLabel = if (remoteCdrRows.isNotEmpty()) providerHost.ifBlank { "Provider" } else "Local SIP"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("recent_cdr_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(vertical = 16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Recent CDR",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$sourceLabel • ${rows.size} records",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (onSyncClick != null) {
                    Surface(
                        onClick = onSyncClick,
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        color = EmeraldContainerLight,
                        contentColor = EmeraldBadgeText,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sync_cdr_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.6.dp,
                                    color = EmeraldBadgeText
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Sync,
                                    contentDescription = "Sync CDR",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = if (isSyncing) "Syncing" else "Sync",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (rows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (providerHost.isNotBlank()) {
                            "No CDR records yet. Make a call or tap Sync to load from $providerHost."
                        } else {
                            "No CDR records yet. Make a call or add a provider website URL to sync."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val hScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp)
                        )
                ) {
                    // Header row: DATE | CALLER | CALLEE | DURATION | COST | STATUS
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CdrHeaderCell("DATE", 156.dp)
                        CdrHeaderCell("CALLER", 122.dp)
                        CdrHeaderCell("CALLEE", 122.dp)
                        CdrHeaderCell("DURATION", 82.dp)
                        CdrHeaderCell("COST", 78.dp)
                        CdrHeaderCell("STATUS", 112.dp)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    pageRows.forEachIndexed { index, rec ->
                        Row(
                            modifier = Modifier
                                .background(
                                    if (index % 2 == 1) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                )
                                .clickable(enabled = onRowClick != null) { onRowClick?.invoke(rec) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CdrDataCell(rec.date, 156.dp)
                            CdrDataCell(rec.caller, 122.dp)
                            CdrDataCell(rec.callee, 122.dp)
                            CdrDataCell(rec.duration, 82.dp)
                            CdrDataCell(rec.cost, 78.dp, highlight = true)
                            Box(modifier = Modifier.width(112.dp)) {
                                CdrStatusBadge(rec.status)
                            }
                        }
                        if (index < pageRows.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                thickness = 0.6.dp
                            )
                        }
                    }
                }

                if (totalPages > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${startIdx + 1}–$endIdx of ${rows.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { currentPage = (safePage - 1).coerceAtLeast(0) },
                                enabled = safePage > 0,
                                modifier = Modifier.testTag("cdr_prev_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous page"
                                )
                            }
                            Text(
                                text = "Page ${safePage + 1}/$totalPages",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = { currentPage = (safePage + 1).coerceAtMost(totalPages - 1) },
                                enabled = safePage < totalPages - 1,
                                modifier = Modifier.testTag("cdr_next_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next page"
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
private fun CdrHeaderCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(end = 8.dp)
    )
}

@Composable
private fun CdrDataCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    highlight: Boolean = false
) {
    Text(
        text = text,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 12.sp,
        fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
        color = if (highlight) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(end = 8.dp)
    )
}

@Composable
private fun CdrStatusBadge(status: String) {
    val upper = status.uppercase()
    val color = when {
        upper.contains("COMPLET") || upper.contains("ANSWER") || upper == "OK" -> EmeraldPrimary
        upper.contains("NO ANSWER") || upper.contains("BUSY") || upper.contains("CANCEL") -> HoldAmber
        upper.contains("MISS") || upper.contains("FAIL") || upper.contains("ERROR") -> MissedRed
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
        modifier = Modifier.border(
            width = 1.dp,
            color = color.copy(alpha = 0.35f),
            shape = RoundedCornerShape(8.dp)
        )
    ) {
        Text(
            text = upper,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
