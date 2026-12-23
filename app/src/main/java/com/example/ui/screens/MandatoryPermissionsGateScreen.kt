package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.MissedRed
import com.example.ui.theme.PlusJakartaSansFamily

@Composable
fun MandatoryPermissionsGateScreen(
    hasMicPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasFullScreenIntentPermission: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isBatteryUnrestricted: Boolean,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestFullScreen: () -> Unit,
    onRequestBackgroundPopup: () -> Unit,
    onRequestBattery: () -> Unit,
    onQuitApp: () -> Unit
) {
    BackHandler {
        onQuitApp()
    }

    val states = listOf(
        hasMicPermission,
        hasNotificationPermission,
        hasFullScreenIntentPermission,
        hasConfirmedBackgroundPopup,
        isBatteryUnrestricted
    )
    val allowedCount = states.count { it }
    val totalCount = states.size

    val nextAction: (() -> Unit)? = when {
        !hasMicPermission -> onRequestMic
        !hasNotificationPermission -> onRequestNotifications
        !hasFullScreenIntentPermission -> onRequestFullScreen
        !hasConfirmedBackgroundPopup -> onRequestBackgroundPopup
        !isBatteryUnrestricted -> onRequestBattery
        else -> null
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(EmeraldPrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = "Permissions required",
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Allow Required Permissions",
                    fontFamily = PlusJakartaSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Dial Sip cannot open until all required permissions below are allowed so calls ring properly over your lockscreen and in the background.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = EmeraldPrimary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "$allowedCount / $totalCount Allowed",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = EmeraldPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GatePermissionCard(
                        icon = Icons.Filled.Mic,
                        title = "Microphone",
                        subtitle = "Needed for two-way voice audio on SIP calls",
                        isAllowed = hasMicPermission,
                        tag = "gate_perm_mic",
                        onClick = onRequestMic
                    )
                    GatePermissionCard(
                        icon = Icons.Filled.NotificationsActive,
                        title = "Call notifications",
                        subtitle = "Incoming ringtone & lockscreen call alerts",
                        isAllowed = hasNotificationPermission,
                        tag = "gate_perm_notifications",
                        onClick = onRequestNotifications
                    )
                    GatePermissionCard(
                        icon = Icons.Filled.Fullscreen,
                        title = "Full-screen call alerts",
                        subtitle = "Show Answer & Decline full-screen over lockscreen",
                        isAllowed = hasFullScreenIntentPermission,
                        tag = "gate_perm_fullscreen",
                        onClick = onRequestFullScreen
                    )
                    GatePermissionCard(
                        icon = Icons.Filled.Layers,
                        title = "Display over background",
                        subtitle = "Enable background pop-up & Show on lock screen",
                        isAllowed = hasConfirmedBackgroundPopup,
                        allowedLabel = "Allowed",
                        tag = "gate_perm_bg_popup",
                        onClick = onRequestBackgroundPopup
                    )
                    GatePermissionCard(
                        icon = Icons.Filled.BatteryChargingFull,
                        title = "Unrestricted battery",
                        subtitle = "Keep SIP online without battery optimization",
                        isAllowed = isBatteryUnrestricted,
                        tag = "gate_perm_battery",
                        onClick = onRequestBattery
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { nextAction?.invoke() },
                    enabled = nextAction != null,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("gate_allow_next_button")
                ) {
                    Text(
                        text = if (nextAction != null) "Allow Next Permission" else "All Permissions Granted",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White
                    )
                }

                OutlinedButton(
                    onClick = onQuitApp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("gate_quit_app_button")
                ) {
                    Text(
                        text = "Quit App",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = MissedRed
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun GatePermissionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isAllowed: Boolean,
    allowedLabel: String = "Allowed",
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isAllowed) {
                    Modifier.border(
                        width = 1.dp,
                        color = EmeraldPrimary.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(18.dp)
                    )
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = HoldAmber.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(18.dp)
                    )
                }
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = !isAllowed, onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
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
                        .clip(CircleShape)
                        .background(
                            if (isAllowed) EmeraldPrimary.copy(alpha = 0.14f)
                            else HoldAmber.copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isAllowed) Icons.Filled.Check else icon,
                        contentDescription = null,
                        tint = if (isAllowed) EmeraldPrimary else HoldAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isAllowed) EmeraldPrimary.copy(alpha = 0.14f) else EmeraldPrimary,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(
                    text = if (isAllowed) allowedLabel else "Allow",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isAllowed) EmeraldPrimary else Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}
