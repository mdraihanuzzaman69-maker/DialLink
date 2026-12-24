package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldFavorite
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.SlateAvatarBlue
import com.example.ui.theme.SlateAvatarIndigo
import com.example.ui.theme.SlateAvatarOcean
import com.example.ui.theme.SlateAvatarPlum
import com.example.ui.theme.SlateAvatarTeal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val AvatarColors = listOf(
    SlateAvatarBlue,
    SlateAvatarOcean,
    SlateAvatarTeal,
    SlateAvatarIndigo,
    SlateAvatarPlum
)

private val BrandBadgeBrush = Brush.linearGradient(listOf(EmeraldBright, EmeraldDeep))
private val ActivePillBrush = Brush.horizontalGradient(listOf(Color(0xFF06D68B), Color(0xFF04B47B)))
private val IdlePillBrush = Brush.horizontalGradient(listOf(Color(0xFF08B87E), Color(0xFF0B9571)))
private val FavoriteBadgeBg = Color(0xFF1F2A38)
private val RegisteredDotColor = Color(0xFFB5FFE1)

fun avatarColorFor(name: String): Color {
    if (name.isBlank()) return SlateAvatarBlue
    return AvatarColors[abs(name.hashCode()) % AvatarColors.size]
}

fun avatarInitialFor(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.isEmpty()) "#" else trimmed[0].uppercaseChar().toString()
}

fun formatCurrency(amount: Double, symbol: String): String {
    return "$symbol${String.format(Locale.US, "%.2f", amount.coerceAtLeast(0.0))}"
}

fun formatMinutesSeconds(totalMinutes: Double): String {
    val totalSecs = (totalMinutes * 60.0).toLong().coerceAtLeast(0L)
    val mins = totalSecs / 60L
    val secs = totalSecs % 60L
    return String.format(Locale.US, "%d min %02d sec", mins, secs)
}

fun formatCallTimer(totalSeconds: Int): String {
    val hours = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun formatShortDuration(totalSeconds: Int): String {
    if (totalSeconds <= 0) return "0s"
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return if (mins > 0) "${mins}m ${String.format(Locale.US, "%02d", secs)}s" else "${secs}s"
}

private val timeFormatLocal = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("h:mm a", Locale.US)
}

private val dayMonthFormatLocal = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("EEE, MMM d", Locale.US)
}

fun formatTimeOnly(timestamp: Long): String {
    return timeFormatLocal.get()?.format(Date(timestamp)).orEmpty()
}

fun formatDateGroupLabel(
    timestamp: Long,
    todayStartMs: Long = currentDayStartMs(),
    yesterdayStartMs: Long = todayStartMs - 86_400_000L
): String {
    return when {
        timestamp >= todayStartMs -> "Today"
        timestamp >= yesterdayStartMs -> "Yesterday"
        else -> dayMonthFormatLocal.get()?.format(Date(timestamp)).orEmpty()
    }
}

fun currentDayStartMs(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

@Composable
fun DialLinkTopHeader(
    totalBalance: Double,
    totalMinutes: Double,
    currencySymbol: String,
    isRegistered: Boolean,
    hasAccounts: Boolean,
    onBalanceClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Brand Wordmark
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(BrandBadgeBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.ic_diallink_emblem),
                    contentDescription = "Dial Sip logo",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Dial",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = EmeraldPrimary,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = " Sip",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    letterSpacing = (-0.5).sp
                )
            }
        }

        // Live Balance & Minutes Emerald Pill
        val pillBrush = if (hasAccounts) ActivePillBrush else IdlePillBrush
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(pillBrush)
                .clickable(onClick = onBalanceClick)
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("header_balance_pill"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(
                            if (isRegistered) RegisteredDotColor else Color.White.copy(alpha = 0.25f),
                            CircleShape
                        )
                        .border(
                            width = 1.5.dp,
                            color = Color.White,
                            shape = CircleShape
                        )
                )
                val pillText = if (hasAccounts) {
                    "${formatCurrency(totalBalance, currencySymbol)} • ${formatMinutesSeconds(totalMinutes)}"
                } else {
                    "Add SIP Account"
                }
                Text(
                    text = pillText,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ContactAvatar(
    name: String,
    size: Dp = 46.dp,
    showFavoriteBadge: Boolean = false,
    modifier: Modifier = Modifier,
    precomputedInitial: String? = null,
    precomputedColor: Color? = null
) {
    val initial = precomputedInitial ?: remember(name) { avatarInitialFor(name) }
    val bgColor = precomputedColor ?: remember(name) { avatarColorFor(name) }
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .background(bgColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.42f).sp,
                color = Color.White
            )
        }
        if (showFavoriteBadge) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.BottomEnd)
                    .background(FavoriteBadgeBg, CircleShape)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = "Favorite",
                    tint = GoldFavorite,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
fun DialLinkFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    testTag: String = "filter_chip_$label"
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPrimaryAction,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Text(primaryActionLabel, style = MaterialTheme.typography.labelLarge)
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        Surface(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = secondaryActionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
