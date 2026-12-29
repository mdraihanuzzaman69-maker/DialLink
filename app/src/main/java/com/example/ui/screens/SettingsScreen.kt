package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppPreferences
import com.example.data.local.CallLogEntity
import com.example.data.local.CallingCard
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.data.local.ThemeMode
import com.example.sip.CallStatusPromptType
import com.example.ui.components.CdrRecord
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.MissedRed

enum class SettingsSubRoute(val title: String) {
    MAIN("Settings"),
    AUDIO("Audio"),
    MY_ACCOUNTS("My Accounts"),
    LANGUAGE("Language"),
    BACKGROUND_SETUP("Background setup"),
    ABOUT_APP("About NxtSip"),
    PRIVACY_POLICY("Privacy Policy"),
    CALLING_ADVANCED("Calling & Advanced"),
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

private fun SettingsSubRoute.isAdvancedChild(): Boolean = when (this) {
    SettingsSubRoute.CALLER_ID_SPAM,
    SettingsSubRoute.ACCESSIBILITY,
    SettingsSubRoute.BLOCKED_NUMBERS,
    SettingsSubRoute.VOIP_CODEC,
    SettingsSubRoute.PERMISSIONS_DISPLAY,
    SettingsSubRoute.CALL_RECORDING,
    SettingsSubRoute.DISPLAY_OPTIONS,
    SettingsSubRoute.INCOMING_CALL_GESTURE,
    SettingsSubRoute.SOUNDS_AND_VIBRATION,
    SettingsSubRoute.CONTACT_RINGTONES,
    SettingsSubRoute.CALLING_CARD,
    SettingsSubRoute.CALLER_ID_ANNOUNCEMENT,
    SettingsSubRoute.FLIP_TO_SILENCE -> true
    else -> false
}

private fun createSystemSoundPickerIntent(type: Int, currentUri: String): Intent {
    val existing = currentUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(type))
        if (existing != null) {
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
        }
    }
}

private fun extractRingtoneUri(data: Intent?): Uri? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }
}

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
    hasDisplayOverAppsPermission: Boolean,
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasContactsPermission: Boolean,
    hasMicPermission: Boolean,
    hasPhonePermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    isDefaultDialer: Boolean,
    serviceStatus: String,
    sipTraceLog: List<String>,
    isCheckingUpdate: Boolean,
    updateCheckStatusText: String?,
    syncingBalanceIds: Set<Long>,
    playingStatusPrompt: CallStatusPromptType?,
    onNavigateBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onRequestDisplayOverAppsPermission: () -> Unit,
    onRequestFullScreenIntentPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestPhonePermission: () -> Unit,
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
    onVibrateOnNotificationsToggle: (Boolean) -> Unit,
    onHapticDialpadToggle: (Boolean) -> Unit,
    onAssistedDialingToggle: (Boolean) -> Unit,
    onCountryCodeChange: (String) -> Unit,
    onVoicemailNumberChange: (String) -> Unit,
    onLastNameFirstToggle: (Boolean) -> Unit,
    onSortByLastNameToggle: (Boolean) -> Unit,
    onIncomingCallGestureChange: (String) -> Unit,
    onCustomRingtoneChange: (String, String) -> Unit,
    onNotificationSoundChange: (String, String) -> Unit,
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
    onAskCallingAccountEveryTimeChange: (Boolean) -> Unit,
    onLanguageSelected: (String) -> Unit,
    onCodecPriorityModeChange: (String) -> Unit,
    onCodecOrderChange: (List<String>) -> Unit,
    onEchoCancellationToggle: (Boolean) -> Unit,
    onAutoGainControlToggle: (Boolean) -> Unit,
    onPacketCycleChange: (Int) -> Unit,
    onDtmfModeChange: (String) -> Unit,
    onSetDefaultAccount: (Long) -> Unit,
    onConnectAccount: (SipAccountEntity) -> Unit,
    onDisconnectAccount: (SipAccountEntity) -> Unit,
    onPingAccount: (SipAccountEntity) -> Unit,
    onSyncBalance: (SipAccountEntity) -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onDeleteAccount: (SipAccountEntity) -> Unit,
    onLogout: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedParams = listOf(
        callLogs, remoteCdrRows, sipTraceLog, syncingBalanceIds,
        playingStatusPrompt, onSyncCdr, onCdrRowClick, onCurrencyChange, onLowData2gToggle,
        onAssistedDialingToggle, onCountryCodeChange, onVoicemailNumberChange,
        onSaveQuickResponses, onSetSpeedDial, onEmergencyDial, onNearbyPlacesSearch,
        onAutoAnswerSecondsChange, onAutoRedialBusyToggle, onAutoRouteBluetoothToggle,
        onMissedReminderMinutesChange, onCallWaitingToggle, onCallStatusVoicePromptsToggle,
        onToggleStatusPromptPreview, updateCheckStatusText
    )

    val context = LocalContext.current
    var currentRoute by remember(initialSubRoute) { mutableStateOf(initialSubRoute) }
    val activeAccount = remember(accounts) { accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull() }

    var showCallingAccountSheet by remember { mutableStateOf(false) }
    var showRingtoneSheet by remember { mutableStateOf(false) }
    var showNotificationSoundSheet by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractRingtoneUri(result.data)
            if (uri == null) {
                onCustomRingtoneChange("", context.getString(R.string.sound_silent))
            } else {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom ringtone"
                onCustomRingtoneChange(uri.toString(), title)
            }
            showRingtoneSheet = false
        }
    }

    val notificationSoundPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = extractRingtoneUri(result.data)
            if (uri == null) {
                onNotificationSoundChange("", context.getString(R.string.sound_silent))
            } else {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom sound"
                onNotificationSoundChange(uri.toString(), title)
            }
            showNotificationSoundSheet = false
        }
    }

    fun navigateUp() {
        currentRoute = when {
            currentRoute.isAdvancedChild() -> SettingsSubRoute.CALLING_ADVANCED
            currentRoute != SettingsSubRoute.MAIN -> SettingsSubRoute.MAIN
            else -> {
                onNavigateBack()
                return
            }
        }
    }

    BackHandler { navigateUp() }

    val topBarTitle = when (currentRoute) {
        SettingsSubRoute.MAIN -> stringResource(R.string.settings_title)
        SettingsSubRoute.AUDIO -> stringResource(R.string.settings_audio)
        SettingsSubRoute.MY_ACCOUNTS -> stringResource(R.string.settings_my_accounts)
        SettingsSubRoute.LANGUAGE -> stringResource(R.string.settings_language)
        SettingsSubRoute.BACKGROUND_SETUP -> stringResource(R.string.settings_background_setup)
        SettingsSubRoute.ABOUT_APP -> stringResource(R.string.settings_about_app)
        SettingsSubRoute.PRIVACY_POLICY -> stringResource(R.string.settings_privacy_policy)
        SettingsSubRoute.CALLING_ADVANCED -> stringResource(R.string.settings_sec_advanced)
        else -> currentRoute.title
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
            ) { data ->
                Snackbar(
                    modifier = Modifier.testTag("update_check_popup"),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface
                ) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = topBarTitle,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = { navigateUp() },
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = GenPbxCobalt,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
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
                accounts = accounts,
                activeAccount = activeAccount,
                serviceStatus = serviceStatus,
                hasDisplayOverAppsPermission = hasDisplayOverAppsPermission,
                hasNotificationPermission = hasNotificationPermission,
                hasContactsPermission = hasContactsPermission,
                hasMicPermission = hasMicPermission,
                hasPhonePermission = hasPhonePermission,
                isCheckingUpdate = isCheckingUpdate,
                updateCheckStatusText = updateCheckStatusText,
                onSwitchedOffModeToggle = onSwitchedOffModeToggle,
                onReconnectSip = onReconnectSip,
                onOpenCallingAccountSheet = { showCallingAccountSheet = true },
                onThemeDarkToggle = { dark ->
                    onThemeModeChange(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                },
                onVibrateOnRingToggle = onVibrateOnRingToggle,
                onVibrateOnNotificationsToggle = onVibrateOnNotificationsToggle,
                onHapticDialpadToggle = onHapticDialpadToggle,
                onDtmfToggle = onDtmfToggle,
                onOpenRingtoneSheet = { showRingtoneSheet = true },
                onOpenNotificationSoundSheet = { showNotificationSoundSheet = true },
                onRequestDisplayOverAppsPermission = onRequestDisplayOverAppsPermission,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onRequestContactsPermission = onRequestContactsPermission,
                onRequestMicPermission = onRequestMicPermission,
                onRequestPhonePermission = onRequestPhonePermission,
                onCheckUpdate = onCheckUpdate,
                onRequestLogout = { showLogoutConfirm = true },
                onSelectRoute = { currentRoute = it },
                modifier = contentModifier
            )
            SettingsSubRoute.AUDIO -> AudioSubScreen(
                preferences = preferences,
                onCodecPriorityModeChange = onCodecPriorityModeChange,
                onCodecOrderChange = onCodecOrderChange,
                onEchoCancellationToggle = onEchoCancellationToggle,
                onNoiseReductionToggle = onNoiseReductionToggle,
                onAutoGainControlToggle = onAutoGainControlToggle,
                onPacketCycleChange = onPacketCycleChange,
                onDtmfModeChange = onDtmfModeChange,
                modifier = contentModifier
            )
            SettingsSubRoute.MY_ACCOUNTS -> MyAccountsSubScreen(
                accounts = accounts,
                serviceStatus = serviceStatus,
                onAddAccount = onAddAccount,
                onEditAccount = onEditAccount,
                onSetDefaultAccount = onSetDefaultAccount,
                onConnectAccount = onConnectAccount,
                onDisconnectAccount = onDisconnectAccount,
                onPingAccount = onPingAccount,
                onSyncBalance = onSyncBalance,
                onDeleteAccount = onDeleteAccount,
                modifier = contentModifier
            )
            SettingsSubRoute.LANGUAGE -> LanguageSubScreen(
                currentLanguage = preferences.appLanguage,
                onSelectLanguage = onLanguageSelected,
                modifier = contentModifier
            )
            SettingsSubRoute.BACKGROUND_SETUP -> BackgroundSetupSubScreen(
                isBatteryUnrestricted = isBatteryUnrestricted,
                hasNotificationPermission = hasNotificationPermission,
                hasDisplayOverAppsPermission = hasDisplayOverAppsPermission,
                hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                hasMicPermission = hasMicPermission,
                onOpenBatterySettings = onOpenBatterySettings,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onRequestDisplayOverAppsPermission = onRequestDisplayOverAppsPermission,
                onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission,
                onRequestMicPermission = onRequestMicPermission,
                modifier = contentModifier
            )
            SettingsSubRoute.ABOUT_APP -> AboutAppSubScreen(
                onOpenExternalUrl = onOpenExternalUrl,
                modifier = contentModifier
            )
            SettingsSubRoute.PRIVACY_POLICY -> PrivacyPolicySubScreen(
                modifier = contentModifier
            )
            SettingsSubRoute.CALLING_ADVANCED -> CallingAdvancedSubScreen(
                preferences = preferences,
                activeAccount = activeAccount,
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
                hasDisplayOverAppsPermission = hasDisplayOverAppsPermission,
                hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                hasNotificationPermission = hasNotificationPermission,
                isBatteryUnrestricted = isBatteryUnrestricted,
                hasOpenedBatterySettings = hasOpenedBatterySettings,
                isDefaultDialer = isDefaultDialer,
                onRequestDefaultDialer = onRequestDefaultDialer,
                onRequestDisplayOverAppsPermission = onRequestDisplayOverAppsPermission,
                onRequestFullScreenIntentPermission = onRequestFullScreenIntentPermission,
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

    if (showCallingAccountSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCallingAccountSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_calling_account),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                accounts.forEach { acc ->
                    val selected = !preferences.askCallingAccountEveryTime && acc.isActive
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onAskCallingAccountEveryTimeChange(false)
                                onSetDefaultAccount(acc.id)
                                showCallingAccountSheet = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                onAskCallingAccountEveryTimeChange(false)
                                onSetDefaultAccount(acc.id)
                                showCallingAccountSheet = false
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = GenPbxCobalt)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = acc.username.ifBlank { acc.label },
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Ext ${acc.username.ifBlank { acc.label }} · ${stringResource(R.string.calling_account_always_sub)}",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onAskCallingAccountEveryTimeChange(true)
                            showCallingAccountSheet = false
                        }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                        .testTag("calling_account_ask_every_time"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = preferences.askCallingAccountEveryTime,
                        onClick = {
                            onAskCallingAccountEveryTimeChange(true)
                            showCallingAccountSheet = false
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = GenPbxCobalt)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.calling_account_ask_every_time),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.calling_account_ask_sub),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showRingtoneSheet) {
        val defaultRingtoneTitle = stringResource(R.string.sound_phone_default_ringtone)
        val isPhoneDefault = preferences.customRingtoneUri.isBlank() &&
            !preferences.customRingtoneTitle.equals("Silent", ignoreCase = true)
        ModalBottomSheet(
            onDismissRequest = { showRingtoneSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.sound_custom_ringtone),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onCustomRingtoneChange("", defaultRingtoneTitle)
                            showRingtoneSheet = false
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isPhoneDefault,
                        onClick = {
                            onCustomRingtoneChange("", defaultRingtoneTitle)
                            showRingtoneSheet = false
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = GenPbxCobalt)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(defaultRingtoneTitle, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            runCatching {
                                ringtonePickerLauncher.launch(
                                    createSystemSoundPickerIntent(RingtoneManager.TYPE_RINGTONE, preferences.customRingtoneUri)
                                )
                            }.onFailure {
                                onNotify("Ringtone picker not available on this device")
                            }
                        }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(GenPbxCobaltSoft, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = GenPbxCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = stringResource(R.string.sound_choose_from_device),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GenPbxCobalt
                    )
                }
            }
        }
    }

    if (showNotificationSoundSheet) {
        val defaultNotifTitle = stringResource(R.string.sound_phone_default_notif)
        val isPhoneDefault = preferences.notificationSoundUri.isBlank() &&
            !preferences.notificationSoundTitle.equals("Silent", ignoreCase = true)
        ModalBottomSheet(
            onDismissRequest = { showNotificationSoundSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.sound_notification_sound),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onNotificationSoundChange("", defaultNotifTitle)
                            showNotificationSoundSheet = false
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isPhoneDefault,
                        onClick = {
                            onNotificationSoundChange("", defaultNotifTitle)
                            showNotificationSoundSheet = false
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = GenPbxCobalt)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(defaultNotifTitle, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            runCatching {
                                notificationSoundPickerLauncher.launch(
                                    createSystemSoundPickerIntent(
                                        RingtoneManager.TYPE_NOTIFICATION,
                                        preferences.notificationSoundUri
                                    )
                                )
                            }.onFailure {
                                onNotify("Sound picker not available on this device")
                            }
                        }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(GenPbxCobaltSoft, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = GenPbxCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = stringResource(R.string.sound_choose_from_device),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GenPbxCobalt
                    )
                }
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text(stringResource(R.string.logout_confirm_title)) },
            text = { Text(stringResource(R.string.logout_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        onLogout()
                    }
                ) {
                    Text(stringResource(R.string.settings_logout), color = MissedRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsMainList(
    preferences: AppPreferences,
    accounts: List<SipAccountEntity>,
    activeAccount: SipAccountEntity?,
    serviceStatus: String,
    hasDisplayOverAppsPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasContactsPermission: Boolean,
    hasMicPermission: Boolean,
    hasPhonePermission: Boolean,
    isCheckingUpdate: Boolean,
    updateCheckStatusText: String?,
    onSwitchedOffModeToggle: (Boolean) -> Unit,
    onReconnectSip: () -> Unit,
    onOpenCallingAccountSheet: () -> Unit,
    onThemeDarkToggle: (Boolean) -> Unit,
    onVibrateOnRingToggle: (Boolean) -> Unit,
    onVibrateOnNotificationsToggle: (Boolean) -> Unit,
    onHapticDialpadToggle: (Boolean) -> Unit,
    onDtmfToggle: (Boolean) -> Unit,
    onOpenRingtoneSheet: () -> Unit,
    onOpenNotificationSoundSheet: () -> Unit,
    onRequestDisplayOverAppsPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestPhonePermission: () -> Unit,
    onCheckUpdate: () -> Unit,
    onRequestLogout: () -> Unit,
    onSelectRoute: (SettingsSubRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val callsEnabled = !preferences.switchedOffMode
    val regStatus = activeAccount?.statusEnum
    val isOnline = callsEnabled && regStatus == SipRegistrationStatus.REGISTERED
    val isSyncing = callsEnabled && regStatus == SipRegistrationStatus.REGISTERING
    val regBadgeText = when {
        !callsEnabled -> "PAUSED"
        isOnline -> "ONLINE"
        isSyncing -> "SYNCING"
        else -> "OFFLINE"
    }
    val regBadgeColor = when {
        !callsEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        isOnline -> GenPbxGreen
        isSyncing -> HoldAmber
        else -> MissedRed
    }
    val regSubtitle = when {
        !callsEnabled -> stringResource(R.string.reg_status_paused)
        isOnline -> stringResource(R.string.reg_status_ready)
        isSyncing -> stringResource(R.string.reg_status_syncing)
        else -> serviceStatus.ifBlank { "Tap to reconnect SIP" }
    }

    val callingAccountSub = when {
        accounts.isEmpty() -> stringResource(R.string.calling_account_none)
        preferences.askCallingAccountEveryTime -> stringResource(R.string.calling_account_ask_every_time)
        else -> "Default account · ${activeAccount?.username?.ifBlank { activeAccount.label } ?: ""}"
    }
    val accountsSub = if (accounts.isEmpty()) {
        "0 of 3 · tap to add"
    } else {
        "${accounts.size} of 3 · default ${activeAccount?.username?.ifBlank { activeAccount.label } ?: ""}"
    }
    val langLabel = when (preferences.appLanguage.uppercase()) {
        "BN" -> stringResource(R.string.lang_bangla)
        "EN" -> stringResource(R.string.lang_english)
        else -> stringResource(R.string.lang_use_system)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sec_calls") {
            SettingsSectionLabel(stringResource(R.string.settings_sec_calls))
        }
        item(key = "card_calls") {
            SettingsCardBlock {
                GenPbxSwitchRow(
                    icon = Icons.Filled.Call,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.calls_sip_title),
                    subtitle = if (callsEnabled) {
                        stringResource(R.string.calls_sip_on_sub)
                    } else {
                        stringResource(R.string.calls_sip_off_sub)
                    },
                    checked = callsEnabled,
                    onCheckedChange = { enabled -> onSwitchedOffModeToggle(!enabled) },
                    testTag = "settings_sip_calls_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxActionRow(
                    icon = Icons.Filled.Wifi,
                    iconBg = Color(0xFFE6F6EC),
                    iconTint = GenPbxGreen,
                    title = stringResource(R.string.calls_reg_status_title),
                    subtitle = regSubtitle,
                    onClick = onReconnectSip,
                    trailingContent = {
                        Surface(
                            shape = CircleShape,
                            color = regBadgeColor.copy(alpha = 0.12f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(Modifier.size(7.dp).background(regBadgeColor, CircleShape))
                                Text(
                                    text = regBadgeText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = regBadgeColor
                                )
                            }
                        }
                    },
                    testTag = "settings_row_reg_status"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.Dns,
                    iconBg = Color(0xFFEAF4FF),
                    iconTint = Color(0xFF0E76D0),
                    title = stringResource(R.string.settings_calling_account),
                    subtitle = callingAccountSub,
                    onClick = onOpenCallingAccountSheet,
                    testTag = "settings_row_calling_account"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.Tune,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.settings_audio),
                    subtitle = stringResource(R.string.settings_audio_sub),
                    onClick = { onSelectRoute(SettingsSubRoute.AUDIO) },
                    testTag = "settings_row_audio"
                )
            }
        }

        item(key = "sec_account") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_account))
        }
        item(key = "card_account") {
            SettingsCardBlock {
                GenPbxNavRow(
                    icon = Icons.Filled.Dns,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF444C5C),
                    title = stringResource(R.string.settings_accounts),
                    subtitle = accountsSub,
                    onClick = { onSelectRoute(SettingsSubRoute.MY_ACCOUNTS) },
                    testTag = "settings_row_accounts"
                )
            }
        }

        item(key = "sec_preferences") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_preferences))
        }
        item(key = "card_preferences") {
            SettingsCardBlock {
                GenPbxSwitchRow(
                    icon = Icons.Filled.DarkMode,
                    iconBg = Color(0xFFF3EBFF),
                    iconTint = Color(0xFF7B48CE),
                    title = stringResource(R.string.settings_theme),
                    subtitle = stringResource(R.string.settings_theme_sub),
                    checked = preferences.themeMode == ThemeMode.DARK,
                    onCheckedChange = onThemeDarkToggle,
                    testTag = "settings_theme_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.Translate,
                    iconBg = Color(0xFFF3EBFF),
                    iconTint = Color(0xFF7B48CE),
                    title = stringResource(R.string.settings_language),
                    subtitle = langLabel,
                    onClick = { onSelectRoute(SettingsSubRoute.LANGUAGE) },
                    testTag = "settings_row_language"
                )
            }
        }

        item(key = "sec_vibration") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_vibration))
        }
        item(key = "card_vibration") {
            SettingsCardBlock {
                GenPbxSwitchRow(
                    icon = Icons.Filled.Call,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.vib_incoming_title),
                    subtitle = stringResource(R.string.vib_incoming_sub),
                    checked = preferences.vibrateOnRing,
                    onCheckedChange = onVibrateOnRingToggle,
                    testTag = "vibrate_incoming_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxSwitchRow(
                    icon = Icons.Filled.Notifications,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.vib_notif_title),
                    subtitle = stringResource(R.string.vib_notif_sub),
                    checked = preferences.vibrateOnNotifications,
                    onCheckedChange = onVibrateOnNotificationsToggle,
                    testTag = "vibrate_notifications_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxSwitchRow(
                    icon = Icons.Filled.Dialpad,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.vib_keypad_title),
                    subtitle = stringResource(R.string.vib_keypad_sub),
                    checked = preferences.hapticDialpad,
                    onCheckedChange = onHapticDialpadToggle,
                    testTag = "vibrate_keypad_switch"
                )
            }
        }

        item(key = "sec_sound") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_sound))
        }
        item(key = "card_sound") {
            SettingsCardBlock {
                GenPbxSwitchRow(
                    icon = Icons.Filled.VolumeUp,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.sound_keypad_tones),
                    subtitle = stringResource(R.string.sound_keypad_tones_sub),
                    checked = preferences.dtmfTonesEnabled,
                    onCheckedChange = onDtmfToggle,
                    testTag = "dialpad_tones_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.MusicNote,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.sound_custom_ringtone),
                    subtitle = preferences.customRingtoneTitle.ifBlank {
                        stringResource(R.string.sound_phone_default_ringtone)
                    },
                    onClick = onOpenRingtoneSheet,
                    testTag = "phone_ringtone_picker_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.Notifications,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.sound_notification_sound),
                    subtitle = preferences.notificationSoundTitle.ifBlank {
                        stringResource(R.string.sound_phone_default_notif)
                    },
                    onClick = onOpenNotificationSoundSheet,
                    testTag = "notification_sound_picker_row"
                )
            }
        }

        item(key = "sec_permissions") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_permissions))
        }
        item(key = "card_permissions") {
            SettingsCardBlock {
                GenPbxNavRow(
                    icon = Icons.Filled.Security,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.settings_background_setup),
                    subtitle = stringResource(R.string.settings_background_setup_sub),
                    onClick = { onSelectRoute(SettingsSubRoute.BACKGROUND_SETUP) },
                    testTag = "settings_row_background_setup"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                PermissionStatusRow(
                    icon = Icons.Filled.Notifications,
                    iconBg = Color(0xFFFFF4E3),
                    iconTint = HoldAmber,
                    title = stringResource(R.string.perm_notifications),
                    subtitle = stringResource(R.string.perm_notifications_sub),
                    granted = hasNotificationPermission,
                    onClick = onRequestNotificationPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                PermissionStatusRow(
                    icon = Icons.Filled.Layers,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.perm_display_over_apps),
                    subtitle = stringResource(R.string.perm_display_over_apps_sub),
                    granted = hasDisplayOverAppsPermission,
                    onClick = onRequestDisplayOverAppsPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                PermissionStatusRow(
                    icon = Icons.Filled.Contacts,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.perm_contacts),
                    subtitle = stringResource(R.string.perm_contacts_sub),
                    granted = hasContactsPermission,
                    onClick = onRequestContactsPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                PermissionStatusRow(
                    icon = Icons.Filled.Mic,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.perm_microphone),
                    subtitle = stringResource(R.string.perm_microphone_sub),
                    granted = hasMicPermission,
                    onClick = onRequestMicPermission
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                PermissionStatusRow(
                    icon = Icons.Filled.Phone,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.perm_phone),
                    subtitle = stringResource(R.string.perm_phone_sub),
                    granted = hasPhonePermission,
                    onClick = onRequestPhonePermission
                )
            }
        }

        item(key = "sec_advanced") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_advanced))
        }
        item(key = "card_advanced") {
            SettingsCardBlock {
                GenPbxNavRow(
                    icon = Icons.Filled.SettingsApplications,
                    iconBg = Color(0xFFEAF0FF),
                    iconTint = GenPbxCobalt,
                    title = stringResource(R.string.settings_sec_advanced),
                    subtitle = "Caller ID, call recording, calling card & more",
                    onClick = { onSelectRoute(SettingsSubRoute.CALLING_ADVANCED) },
                    testTag = "settings_row_calling_advanced"
                )
            }
        }

        item(key = "sec_about") {
            Spacer(Modifier.height(4.dp))
            SettingsSectionLabel(stringResource(R.string.settings_sec_about))
        }
        item(key = "card_about") {
            SettingsCardBlock {
                GenPbxNavRow(
                    icon = Icons.Filled.Info,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.settings_about_app),
                    subtitle = stringResource(R.string.settings_about_app_sub),
                    onClick = { onSelectRoute(SettingsSubRoute.ABOUT_APP) },
                    testTag = "settings_row_about_app"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxNavRow(
                    icon = Icons.Filled.Policy,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.settings_privacy_policy),
                    subtitle = stringResource(R.string.settings_privacy_policy_sub),
                    onClick = { onSelectRoute(SettingsSubRoute.PRIVACY_POLICY) },
                    testTag = "settings_row_privacy_policy"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxActionRow(
                    icon = Icons.Filled.LocalOffer,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.settings_app_version),
                    subtitle = BuildConfig.VERSION_NAME,
                    onClick = onCheckUpdate,
                    trailingContent = {},
                    testTag = "settings_row_app_version"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                GenPbxActionRow(
                    icon = Icons.Filled.Refresh,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = stringResource(R.string.settings_check_update),
                    subtitle = if (isCheckingUpdate) {
                        "Checking for updates…"
                    } else {
                        stringResource(R.string.settings_check_update_sub)
                    },
                    onClick = { if (!isCheckingUpdate) onCheckUpdate() },
                    trailingContent = {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    testTag = "settings_row_check_update"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                val logoContext = LocalContext.current
                val logoScope = rememberCoroutineScope()
                GenPbxActionRow(
                    icon = Icons.Filled.Download,
                    iconBg = Color(0xFFECEFF4),
                    iconTint = Color(0xFF4B5565),
                    title = "Download Logo (JPG)",
                    subtitle = "Save NxtSip brand logo to Pictures/NxtSip",
                    onClick = {
                        logoScope.launch {
                            com.example.util.LogoDownloadHelper.saveLogoAndToast(logoContext)
                        }
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    testTag = "settings_row_download_logo"
                )
            }
        }

        item(key = "card_logout") {
            Spacer(Modifier.height(4.dp))
            SettingsCardBlock {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onRequestLogout)
                        .padding(vertical = 10.dp)
                        .testTag("settings_row_logout"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(MissedRed.copy(alpha = 0.12f), RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null,
                            tint = MissedRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_logout),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MissedRed
                        )
                        Text(
                            text = stringResource(R.string.settings_logout_sub),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenPbxNavRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String? = null
) {
    GenPbxActionRow(
        icon = icon,
        iconBg = iconBg,
        iconTint = iconTint,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailingContent = {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        },
        testTag = testTag
    )
}

@Composable
private fun GenPbxActionRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingContent: @Composable () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(iconBg, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        trailingContent()
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    GenPbxActionRow(
        icon = icon,
        iconBg = iconBg,
        iconTint = iconTint,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailingContent = {
            if (granted) {
                Surface(
                    shape = CircleShape,
                    color = GenPbxGreenSoft
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(7.dp).background(GenPbxGreen, CircleShape))
                        Text(
                            text = stringResource(R.string.perm_allowed),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GenPbxGreen
                        )
                    }
                }
            } else {
                Surface(
                    onClick = onClick,
                    shape = CircleShape,
                    color = GenPbxCobalt,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = stringResource(R.string.perm_allow),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    )
}

@Composable
internal fun SettingsSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), content = content)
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
