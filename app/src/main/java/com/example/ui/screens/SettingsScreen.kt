package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppPreferences
import com.example.data.local.CallLogEntity
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.ThemeMode
import com.example.sip.AnnounceCallerMode
import com.example.sip.CallStatusPromptType
import com.example.ui.components.CdrRecord
import com.example.ui.theme.EmeraldPrimary

enum class SettingsSubRoute(val title: String) {
    MAIN("Settings"),
    CALLER_ID_SPAM("Caller ID & spam"),
    ACCESSIBILITY("Accessibility"),
    BLOCKED_NUMBERS("Blocked numbers"),
    VOIP_CODEC("VoIP & Codec"),
    PERMISSIONS_DISPLAY("Permissions & Display"),
    CALL_RECORDING("Call recording"),
    DISPLAY_OPTIONS("Display options"),
    INCOMING_CALL_GESTURE("Incoming call gesture"),
    SOUNDS_AND_VIBRATION("Sounds and vibration"),
    CONTACT_RINGTONES("Contact ringtones"),
    CALLING_CARD("Calling card"),
    CALLER_ID_ANNOUNCEMENT("Caller ID announcement"),
    FLIP_TO_SILENCE("Flip To Silence")
}

internal val SettingsBadgeBlue = Color(0xFF1557B0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    accounts: List<SipAccountEntity>,
    contacts: List<ContactEntity>,
    callLogs: List<CallLogEntity>,
    remoteCdrRows: List<CdrRecord>,
    snackbarHostState: SnackbarHostState,
    initialSubRoute: SettingsSubRoute = SettingsSubRoute.MAIN,
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isDefaultDialer: Boolean,
    serviceStatus: String,
    sipTraceLog: List<String>,
    isCheckingUpdate: Boolean,
    syncingBalanceIds: Set<Long>,
    playingStatusPrompt: CallStatusPromptType?,
    onNavigateBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onOpenBackgroundPopupSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onReconnectSip: () -> Unit,
    onSyncCdr: () -> Unit,
    onCdrRowClick: (CdrRecord) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onCodecChange: (String) -> Unit,
    onDtmfToggle: (Boolean) -> Unit,
    onAutoRecordToggle: (Boolean) -> Unit,
    onLowData2gToggle: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onCallerIdToggle: (Boolean) -> Unit,
    onSpamProtectionToggle: (Boolean) -> Unit,
    onVibrateOnRingToggle: (Boolean) -> Unit,
    onHapticDialpadToggle: (Boolean) -> Unit,
    onAssistedDialingToggle: (Boolean) -> Unit,
    onCountryCodeChange: (String) -> Unit,
    onVoicemailNumberChange: (String) -> Unit,
    onLastNameFirstToggle: (Boolean) -> Unit,
    onSortByLastNameToggle: (Boolean) -> Unit,
    onIncomingCallGestureChange: (String) -> Unit,
    onCustomRingtoneChange: (String, String) -> Unit,
    onTtyModeChange: (String) -> Unit,
    onHearingAidsToggle: (Boolean) -> Unit,
    onRttToggle: (Boolean) -> Unit,
    onNoiseReductionToggle: (Boolean) -> Unit,
    onFlipToSilenceToggle: (Boolean) -> Unit,
    onContactRingtoneChange: (String, String, String) -> Unit,
    onBlockNumber: (String) -> Unit,
    onUnblockNumber: (String) -> Unit,
    onSaveQuickResponses: (List<String>) -> Unit,
    onSetSpeedDial: (Int, String) -> Unit,
    onEmergencyDial: (String) -> Unit,
    onNearbyPlacesSearch: (String) -> Unit,
    onAnnounceModeChange: (String) -> Unit,
    onAnnounceRepeatToggle: (Boolean) -> Unit,
    onAnnounceMissedToggle: (Boolean) -> Unit,
    onFlashAlertToggle: (Boolean) -> Unit,
    onBlockUnknownToggle: (Boolean) -> Unit,
    onBlockPrivateToggle: (Boolean) -> Unit,
    onAutoAnswerSecondsChange: (Int) -> Unit,
    onAutoRedialBusyToggle: (Boolean) -> Unit,
    onRecordingAnnounceToggle: (Boolean) -> Unit,
    onAutoRouteBluetoothToggle: (Boolean) -> Unit,
    onLargeCallButtonsToggle: (Boolean) -> Unit,
    onMissedReminderMinutesChange: (Int) -> Unit,
    onSwitchedOffModeToggle: (Boolean) -> Unit,
    onCallWaitingToggle: (Boolean) -> Unit,
    onCallStatusVoicePromptsToggle: (Boolean) -> Unit,
    onToggleStatusPromptPreview: (CallStatusPromptType) -> Unit,
    onOpenCallingCardSheet: (key: String, title: String, defaultName: String) -> Unit,
    onSaveCallingCard: (CallingCard) -> Unit,
    onDeleteCallingCard: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentRoute by remember(initialSubRoute) { mutableStateOf(initialSubRoute) }
    val activeAccount = remember(accounts) { accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull() }

    BackHandler {
        if (currentRoute != SettingsSubRoute.MAIN) {
            currentRoute = SettingsSubRoute.MAIN
        } else {
            onNavigateBack()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentRoute.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (currentRoute != SettingsSubRoute.MAIN) {
                                currentRoute = SettingsSubRoute.MAIN
                            } else {
                                onNavigateBack()
                            }
                        },
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (currentRoute) {
            SettingsSubRoute.MAIN -> SettingsMainList(
                preferences = preferences,
                activeAccount = activeAccount,
                isCheckingUpdate = isCheckingUpdate,
                onCheckUpdate = onCheckUpdate,
                onSelectRoute = { currentRoute = it },
                modifier = contentModifier
            )
            SettingsSubRoute.CALLER_ID_SPAM -> CallerIdSpamSubScreen(
                preferences = preferences,
                onCallerIdToggle = onCallerIdToggle,
                onSpamProtectionToggle = onSpamProtectionToggle,
                modifier = contentModifier
            )
            SettingsSubRoute.ACCESSIBILITY -> AccessibilitySubScreen(
                preferences = preferences,
                onTtyModeChange = onTtyModeChange,
                onHearingAidsToggle = onHearingAidsToggle,
                onRttToggle = onRttToggle,
                onNoiseReductionToggle = onNoiseReductionToggle,
                onLargeCallButtonsToggle = onLargeCallButtonsToggle,
                modifier = contentModifier
            )
            SettingsSubRoute.BLOCKED_NUMBERS -> BlockedNumbersSubScreen(
                preferences = preferences,
                onBlockUnknownToggle = onBlockUnknownToggle,
                onBlockPrivateToggle = onBlockPrivateToggle,
                onBlockNumber = onBlockNumber,
                onUnblockNumber = onUnblockNumber,
                modifier = contentModifier
            )
            SettingsSubRoute.VOIP_CODEC -> VoipCodecSubScreen(
                preferences = preferences,
                activeAccount = activeAccount,
                onCodecChange = onCodecChange,
                modifier = contentModifier
            )
            SettingsSubRoute.PERMISSIONS_DISPLAY -> PermissionsDisplaySubScreen(
                hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                hasNotificationPermission = hasNotificationPermission,
                isBatteryUnrestricted = isBatteryUnrestricted,
                hasOpenedBatterySettings = hasOpenedBatterySettings,
                hasConfirmedBackgroundPopup = hasConfirmedBackgroundPopup,
                isDefaultDialer = isDefaultDialer,
                onRequestDefaultDialer = onRequestDefaultDialer,
                onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission,
                onOpenBackgroundPopupSettings = onOpenBackgroundPopupSettings,
                onOpenBatterySettings = onOpenBatterySettings,
                onRequestNotificationPermission = onRequestNotificationPermission,
                modifier = contentModifier
            )
            SettingsSubRoute.CALL_RECORDING -> CallRecordingSubScreen(
                preferences = preferences,
                onAutoRecordToggle = onAutoRecordToggle,
                onRecordingAnnounceToggle = onRecordingAnnounceToggle,
                onNotify = onNotify,
                modifier = contentModifier
            )
            SettingsSubRoute.DISPLAY_OPTIONS -> DisplayOptionsSubScreen(
                preferences = preferences,
                onSortByLastNameToggle = onSortByLastNameToggle,
                onLastNameFirstToggle = onLastNameFirstToggle,
                onThemeModeChange = onThemeModeChange,
                modifier = contentModifier
            )
            SettingsSubRoute.INCOMING_CALL_GESTURE -> IncomingCallGestureSubScreen(
                incomingCallGesture = preferences.incomingCallGesture,
                onGestureChange = onIncomingCallGestureChange,
                modifier = contentModifier
            )
            SettingsSubRoute.SOUNDS_AND_VIBRATION -> SoundsAndVibrationSubScreen(
                preferences = preferences,
                onThemeModeChange = onThemeModeChange,
                onDtmfToggle = onDtmfToggle,
                onCustomRingtoneChange = onCustomRingtoneChange,
                onVibrateOnRingToggle = onVibrateOnRingToggle,
                onFlashAlertToggle = onFlashAlertToggle,
                onNotify = onNotify,
                modifier = contentModifier
            )
            SettingsSubRoute.CONTACT_RINGTONES -> ContactRingtonesSubScreen(
                contacts = contacts,
                contactRingtones = preferences.contactRingtones,
                onSetContactRingtone = onContactRingtoneChange,
                onNotify = onNotify,
                modifier = contentModifier
            )
            SettingsSubRoute.CALLING_CARD -> CallingCardSubScreen(
                preferences = preferences,
                activeAccount = activeAccount,
                contacts = contacts,
                onOpenCallingCardSheet = onOpenCallingCardSheet,
                onSaveCallingCard = onSaveCallingCard,
                onDeleteCallingCard = onDeleteCallingCard,
                modifier = contentModifier
            )
            SettingsSubRoute.CALLER_ID_ANNOUNCEMENT -> CallerIdAnnouncementSubScreen(
                preferences = preferences,
                onAnnounceModeChange = onAnnounceModeChange,
                onAnnounceRepeatToggle = onAnnounceRepeatToggle,
                onAnnounceMissedToggle = onAnnounceMissedToggle,
                modifier = contentModifier
            )
            SettingsSubRoute.FLIP_TO_SILENCE -> FlipToSilenceSubScreen(
                enabled = preferences.flipToSilenceEnabled,
                onToggle = onFlipToSilenceToggle,
                modifier = contentModifier
            )
        }
    }
}

@Composable
private fun SettingsMainList(
    preferences: AppPreferences,
    activeAccount: SipAccountEntity?,
    isCheckingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    onSelectRoute: (SettingsSubRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val callerIdSubtitle = when {
        preferences.callerIdEnabled && preferences.spamProtectionEnabled -> "Caller ID & spam protection on"
        preferences.callerIdEnabled -> "Caller ID on"
        preferences.spamProtectionEnabled -> "Spam protection on"
        else -> "Off"
    }
    val ttyLabel = when (preferences.ttyMode.uppercase()) {
        "FULL" -> "TTY Full"
        "HCO" -> "TTY HCO"
        "VCO" -> "TTY VCO"
        else -> "TTY Off"
    }
    val accessibilitySubtitle = "$ttyLabel • Noise reduction ${if (preferences.noiseReductionEnabled) "on" else "off"}"
    val blockedCount = preferences.blockedNumbers.size
    val blockedSubtitle = "$blockedCount blocked • Tap to manage"
    val callingAccountSubtitle = if (activeAccount != null) {
        "${activeAccount.label} (${activeAccount.domain.ifBlank { "SIP" }})"
    } else {
        "Configure SIP codecs, 2G mode & call status"
    }
    val themeLabel = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> "System default theme"
        ThemeMode.LIGHT -> "Light theme"
        ThemeMode.DARK -> "Dark theme"
    }
    val displaySubtitle = "Sort by ${if (preferences.sortByLastName) "last name" else "first name"} • $themeLabel"
    val gestureSubtitle = if (preferences.incomingCallGesture.equals("TAP", ignoreCase = true)) {
        "Single tap"
    } else {
        "Horizontal swipe"
    }
    val themeShort = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }
    val soundsSubtitle = "Dial pad tones ${if (preferences.dtmfTonesEnabled) "on" else "off"} • $themeShort"
    val contactCardCount = preferences.callingCards.keys.count { it != CallingCardCodec.MY_CARD_KEY }
    val callingCardSubtitle = "$contactCardCount contact card(s) • Everyone you talk to"
    val announceLabel = AnnounceCallerMode.entries.firstOrNull {
        it.name.equals(preferences.announceCallerMode, ignoreCase = true)
    }?.label ?: "Never"
    val cdrSubtitle = if (activeAccount != null) {
        "Synced ${activeAccount.portalHost.ifBlank { activeAccount.domain }} CDR & support"
    } else {
        "Configure SIP account, CDR & support"
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sec_call_assist") {
            SettingsSectionLabel("Call Assist")
        }
        item(key = "row_caller_id_spam") {
            SettingsMainRow(
                icon = Icons.Filled.Shield,
                title = "Caller ID & spam",
                subtitle = callerIdSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.CALLER_ID_SPAM) },
                testTag = "settings_row_caller_id_spam"
            )
        }

        item(key = "sec_general") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel("General")
        }
        item(key = "row_accessibility") {
            SettingsMainRow(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility",
                subtitle = accessibilitySubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.ACCESSIBILITY) },
                testTag = "settings_row_accessibility"
            )
        }
        item(key = "row_blocked") {
            SettingsMainRow(
                icon = Icons.Filled.Block,
                title = "Blocked numbers",
                subtitle = blockedSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.BLOCKED_NUMBERS) },
                testTag = "settings_row_blocked_numbers"
            )
        }
        item(key = "row_voip_codec") {
            SettingsMainRow(
                icon = Icons.Filled.GraphicEq,
                title = "VoIP & Codec",
                subtitle = if (activeAccount != null) {
                    "${activeAccount.label} • Codec ${preferences.defaultCodec}"
                } else {
                    "Preferred VoIP Codec: ${preferences.defaultCodec}"
                },
                onClick = { onSelectRoute(SettingsSubRoute.VOIP_CODEC) },
                testTag = "settings_row_voip_codec"
            )
        }
        item(key = "row_permissions_display") {
            SettingsMainRow(
                icon = Icons.Filled.AdminPanelSettings,
                title = "Background & Call Display",
                subtitle = "Default phone, alerts, overlay & battery",
                onClick = { onSelectRoute(SettingsSubRoute.PERMISSIONS_DISPLAY) },
                testTag = "settings_row_permissions_display"
            )
        }
        item(key = "row_call_recording") {
            SettingsMainRow(
                icon = Icons.Filled.FiberManualRecord,
                title = "Call recording",
                subtitle = if (preferences.autoRecordCalls) "Always record SIP calls on" else "Record SIP calls & listen back",
                onClick = { onSelectRoute(SettingsSubRoute.CALL_RECORDING) },
                testTag = "settings_row_call_recording"
            )
        }
        item(key = "row_display_options") {
            SettingsMainRow(
                icon = Icons.Filled.SortByAlpha,
                title = "Display options",
                subtitle = displaySubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.DISPLAY_OPTIONS) },
                testTag = "settings_row_display_options"
            )
        }
        item(key = "row_incoming_gesture") {
            SettingsMainRow(
                icon = Icons.Filled.Swipe,
                title = "Incoming call gesture",
                subtitle = gestureSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.INCOMING_CALL_GESTURE) },
                testTag = "settings_row_incoming_gesture"
            )
        }
        item(key = "row_sounds_vibration") {
            SettingsMainRow(
                icon = Icons.Filled.VolumeUp,
                title = "Sounds and vibration",
                subtitle = soundsSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.SOUNDS_AND_VIBRATION) },
                testTag = "settings_row_sounds_vibration"
            )
        }
        item(key = "row_contact_ringtones") {
            SettingsMainRow(
                icon = Icons.Filled.MusicNote,
                title = "Contact ringtones",
                subtitle = if (preferences.contactRingtones.isEmpty()) {
                    "Set custom ringtones per contact"
                } else {
                    "${preferences.contactRingtones.size} custom ringtone(s)"
                },
                onClick = { onSelectRoute(SettingsSubRoute.CONTACT_RINGTONES) },
                testTag = "settings_row_contact_ringtones"
            )
        }
        item(key = "row_calling_card") {
            SettingsMainRow(
                icon = Icons.Filled.Badge,
                title = "Calling card",
                subtitle = callingCardSubtitle,
                onClick = { onSelectRoute(SettingsSubRoute.CALLING_CARD) },
                testTag = "settings_row_calling_card"
            )
        }

        item(key = "sec_advanced") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel("Advanced")
        }
        item(key = "row_caller_id_announcement") {
            SettingsMainRow(
                icon = Icons.Filled.RecordVoiceOver,
                title = "Caller ID announcement",
                subtitle = announceLabel,
                onClick = { onSelectRoute(SettingsSubRoute.CALLER_ID_ANNOUNCEMENT) },
                testTag = "settings_row_caller_id_announcement"
            )
        }
        item(key = "row_flip_to_silence") {
            SettingsMainRow(
                icon = Icons.Filled.ScreenRotation,
                title = "Flip To Silence",
                subtitle = if (preferences.flipToSilenceEnabled) "On" else "Off",
                onClick = { onSelectRoute(SettingsSubRoute.FLIP_TO_SILENCE) },
                testTag = "settings_row_flip_to_silence"
            )
        }

        item(key = "row_app_updates") {
            Spacer(Modifier.height(4.dp))
            SettingsCardBlock {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !isCheckingUpdate, onClick = onCheckUpdate)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "App Updates",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Dial Sip v${com.example.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = onCheckUpdate,
                        enabled = !isCheckingUpdate,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.6.dp
                                )
                            }
                            Text(
                                text = if (isCheckingUpdate) "Checking…" else "Check",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
internal fun SettingsMainRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun SettingsCardBlock(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), content = content)
    }
}

@Composable
internal fun SettingsSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    testTag: String? = null
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
            )
        }
    }
}

@Composable
internal fun <T> SettingsRadioCard(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    leadingIcon: ((T) -> ImageVector)? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            options.forEach { (value, label) ->
                val isSelected = selected == value
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon(value),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                    } else {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(value) }
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        text = label,
                        fontSize = 15.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (leadingIcon != null) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(value) }
                        )
                    }
                }
            }
        }
    }
}

internal fun openSystemSettingsIntent(context: Context, action: String, onNotify: (String) -> Unit) {
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        onNotify("Settings screen not available on this device")
    }
}
