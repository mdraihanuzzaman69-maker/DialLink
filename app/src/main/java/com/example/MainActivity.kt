package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.ui.components.AmarIpVerifySheet
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.DialLinkTopHeader
import com.example.ui.components.HiddenAmarIpWebSync
import com.example.ui.components.SinglePermissionPromptDialog
import com.example.sip.BackgroundPermissionHelper
import com.example.sip.CallNotificationHelper
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AddEditSipAccountSheet
import com.example.ui.screens.BalancesScreen
import com.example.ui.screens.CallDetailSheet
import com.example.ui.screens.CallStatsSheet
import com.example.ui.screens.ContactDetailSheet
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.DialpadScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.RecentsScreen
import com.example.ui.theme.DialLinkTheme
import com.example.ui.theme.EmeraldPrimary
import com.example.viewmodel.CallPhase
import com.example.viewmodel.DialLinkViewModel
import com.example.viewmodel.MainTab

private enum class SpecialPermStep {
    FULL_SCREEN,
    BACKGROUND_POPUP,
    BATTERY
}

private data class NavDestination(
    val tab: MainTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NavDestinations = listOf(
    NavDestination(
        tab = MainTab.RECENTS,
        labelRes = R.string.nav_recents,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_recents"
    ),
    NavDestination(
        tab = MainTab.CONTACTS,
        labelRes = R.string.nav_contacts,
        selectedIcon = Icons.Filled.Contacts,
        unselectedIcon = Icons.Outlined.Contacts,
        testTag = "nav_contacts"
    ),
    NavDestination(
        tab = MainTab.DIALPAD,
        labelRes = R.string.nav_dialpad,
        selectedIcon = Icons.Filled.Dialpad,
        unselectedIcon = Icons.Outlined.Dialpad,
        testTag = "nav_dialpad"
    ),
    NavDestination(
        tab = MainTab.BALANCES,
        labelRes = R.string.nav_balances,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile"
    )
)

class MainActivity : ComponentActivity() {
    private var pendingNotificationAction = mutableStateOf<String?>(null)
    private var pendingCallBackTarget = mutableStateOf<Pair<String, String?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureNotificationIntent(intent)
        setContent {
            val viewModel: DialLinkViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val notifAction by pendingNotificationAction

            LaunchedEffect(notifAction) {
                val action = notifAction ?: return@LaunchedEffect
                pendingNotificationAction.value = null
                when (action) {
                    CallNotificationHelper.ACTION_ANSWER_CALL -> {
                        val hasMic = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.answerIncomingCall(hasMicPermission = hasMic)
                    }
                    CallNotificationHelper.ACTION_DECLINE_CALL -> viewModel.declineIncomingCall()
                    CallNotificationHelper.ACTION_HANGUP_CALL -> viewModel.endActiveCall()
                    CallNotificationHelper.ACTION_OPEN_INCOMING_CALL -> viewModel.openIncomingCallScreen()
                    CallNotificationHelper.ACTION_CALL_BACK -> {
                        val target = pendingCallBackTarget.value
                        pendingCallBackTarget.value = null
                        if (target != null && target.first.isNotBlank()) {
                            val hasMic = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            viewModel.placeSipCall(target.first, target.second, hasMicPermission = hasMic)
                        }
                    }
                    CallNotificationHelper.ACTION_CLEAR_MISSED -> viewModel.clearMissedCallNotifications()
                }
            }

            DialLinkTheme(themeMode = preferences.themeMode) {
                DialLinkApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationIntent(intent)
    }

    private fun captureNotificationIntent(intent: Intent?) {
        val action = intent?.getStringExtra(CallNotificationHelper.EXTRA_CALL_ACTION)
        if (action == CallNotificationHelper.ACTION_CALL_BACK) {
            val number = intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_BACK_NUMBER).orEmpty()
            val name = intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_BACK_NAME)
            pendingCallBackTarget.value = number to name
        }
        pendingNotificationAction.value = action
    }
}

@Composable
private fun DialLinkApp(viewModel: DialLinkViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val filteredLogs by viewModel.filteredCallLogs.collectAsStateWithLifecycle()
    val unseenMissedCount by viewModel.unseenMissedCount.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val allContacts by viewModel.contacts.collectAsStateWithLifecycle()
    val filteredContacts by viewModel.filteredContacts.collectAsStateWithLifecycle()
    val dialpadMatches by viewModel.dialpadMatches.collectAsStateWithLifecycle()
    val dialedNumber by viewModel.dialedNumber.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val historySearch by viewModel.historySearch.collectAsStateWithLifecycle()
    val contactsFilter by viewModel.contactsFilter.collectAsStateWithLifecycle()
    val contactsSearch by viewModel.contactsSearch.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val permissionPromptDismissed by viewModel.isContactsPermissionPromptDismissed.collectAsStateWithLifecycle()
    val syncingBalanceIds by viewModel.syncingBalanceIds.collectAsStateWithLifecycle()
    val balanceSyncNotes by viewModel.balanceSyncNotes.collectAsStateWithLifecycle()
    val balanceNeedsVerifyIds by viewModel.balanceNeedsVerifyIds.collectAsStateWithLifecycle()
    val webFallbackAccount by viewModel.webFallbackAccount.collectAsStateWithLifecycle()
    val remoteCdrRows by viewModel.remoteCdrRows.collectAsStateWithLifecycle()
    val serviceStatus by viewModel.serviceStatus.collectAsStateWithLifecycle()
    val sipTraceLog by viewModel.sipTraceLog.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()

    var showAddEditAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }
    var showAnalyticsSheet by remember { mutableStateOf(false) }
    var selectedCallDetail by remember { mutableStateOf<CallLogEntity?>(null) }
    var selectedContactId by remember { mutableStateOf<Long?>(null) }
    var verifyAmarIpAccount by remember { mutableStateOf<SipAccountEntity?>(null) }

    var pendingCallTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }

    fun openSmsComposer(number: String, body: String = "") {
        val clean = number.trim()
        if (clean.isEmpty()) return
        runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(clean)}")).apply {
                if (body.isNotBlank()) putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            viewModel.emitMessage("No messaging app available")
        }
    }

    fun openNearbyPlaces(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(q)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            viewModel.emitMessage("No maps app available")
        }
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasFullScreenIntentPermission by remember {
        mutableStateOf(BackgroundPermissionHelper.canUseFullScreenCalls(context))
    }
    var isBatteryUnrestricted by remember {
        mutableStateOf(BackgroundPermissionHelper.isBatteryUnrestricted(context))
    }
    var hasOpenedBatterySettings by remember {
        mutableStateOf(BackgroundPermissionHelper.isBatterySettingsOpened(context))
    }
    var hasConfirmedBackgroundPopup by remember {
        mutableStateOf(BackgroundPermissionHelper.canDrawOverlays(context))
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var activeSpecialPermStep by remember { mutableStateOf<SpecialPermStep?>(null) }
    var dismissedSpecialSteps by remember { mutableStateOf(setOf<SpecialPermStep>()) }
    var startupRuntimeFinished by remember { mutableStateOf(false) }

    fun refreshAllPermissions() {
        hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        hasFullScreenIntentPermission = BackgroundPermissionHelper.canUseFullScreenCalls(context)
        isBatteryUnrestricted = BackgroundPermissionHelper.isBatteryUnrestricted(context)
        hasOpenedBatterySettings = BackgroundPermissionHelper.isBatterySettingsOpened(context)
        hasConfirmedBackgroundPopup = BackgroundPermissionHelper.canDrawOverlays(context)
    }

    fun showNextSpecialPermissionStep() {
        refreshAllPermissions()
        activeSpecialPermStep = when {
            !hasFullScreenIntentPermission && !dismissedSpecialSteps.contains(SpecialPermStep.FULL_SCREEN) ->
                SpecialPermStep.FULL_SCREEN
            !hasConfirmedBackgroundPopup && !dismissedSpecialSteps.contains(SpecialPermStep.BACKGROUND_POPUP) ->
                SpecialPermStep.BACKGROUND_POPUP
            !isBatteryUnrestricted && !hasOpenedBatterySettings && !dismissedSpecialSteps.contains(SpecialPermStep.BATTERY) ->
                SpecialPermStep.BATTERY
            else -> null
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setAppInForeground(true)
                    viewModel.checkForAppUpdate(manual = false)
                    refreshAllPermissions()
                    if (startupRuntimeFinished) {
                        showNextSpecialPermissionStep()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.setAppInForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setAppInForeground(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Wake screen and display call UI directly over lockscreen when a call is incoming/active
    LaunchedEffect(activeCall.isVisible) {
        val activity = context as? Activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(activeCall.isVisible)
            activity.setTurnScreenOn(activeCall.isVisible)
        }
        if (activeCall.isVisible) {
            @Suppress("DEPRECATION")
            activity.window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        } else {
            @Suppress("DEPRECATION")
            activity.window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    LaunchedEffect(activeCall.phase) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.volumeControlStream = when (activeCall.phase) {
            CallPhase.INCOMING -> AudioManager.STREAM_RING
            CallPhase.CONNECTING, CallPhase.RINGING, CallPhase.CONNECTED -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.USE_DEFAULT_STREAM_TYPE
        }
    }

    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) {
            viewModel.syncPhoneContacts()
        } else {
            viewModel.dismissContactsPermissionPrompt()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        pendingCallTarget?.let { (number, name) ->
            pendingCallTarget = null
            viewModel.placeSipCall(number, name, hasMicPermission = granted)
        }
        refreshAllPermissions()
    }

    fun initiateSipCall(number: String, name: String?) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted || accounts.isEmpty()) {
            viewModel.placeSipCall(number, name, hasMicPermission = granted)
        } else {
            pendingCallTarget = number to name
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val startupBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        startupRuntimeFinished = true
        showNextSpecialPermissionStep()
    }

    val startupPhoneStateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            startupBluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            startupRuntimeFinished = true
            showNextSpecialPermissionStep()
        }
    }

    fun continueAfterMicPermission() {
        val needPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        val needBluetooth = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        when {
            needPhoneState -> startupPhoneStateLauncher.launch(Manifest.permission.READ_PHONE_STATE)
            needBluetooth -> startupBluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            else -> {
                startupRuntimeFinished = true
                showNextSpecialPermissionStep()
            }
        }
    }

    val startupMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        continueAfterMicPermission()
    }

    val startupContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) {
            viewModel.syncPhoneContacts()
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            startupMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            continueAfterMicPermission()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            startupContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            startupMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            continueAfterMicPermission()
        }
    }

    // Sequential native Android popups on launch: Notifications -> Contacts -> Microphone -> Phone -> Nearby devices -> Special Access
    LaunchedEffect(Unit) {
        val needNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        val needContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        val needMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED

        when {
            needNotif -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            needContacts -> startupContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            needMic -> startupMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            else -> continueAfterMicPermission()
        }
    }

    LaunchedEffect(Unit) {
        com.example.data.remote.AppUpdateChecker.consumeJustUpdatedMessage(context)?.let { updatedMsg ->
            snackbarHostState.showSnackbar(updatedMsg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Keep background SIP foreground service alive whenever at least one SIP account exists
    LaunchedEffect(accounts.isNotEmpty()) {
        viewModel.ensureBackgroundServiceRunning(accounts.isNotEmpty())
        if (accounts.isNotEmpty()) {
            viewModel.syncActiveAccountBalanceOnLaunch()
        }
    }

    // Back gesture returns secondary tabs back to Recents
    BackHandler(enabled = selectedTab != MainTab.RECENTS && !activeCall.isVisible) {
        viewModel.selectTab(MainTab.RECENTS)
    }

    val activeAccount = remember(accounts) {
        accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }
    val totalBalance = activeAccount?.balance ?: 0.0
    val totalMinutes = activeAccount?.estimatedMinutes ?: 0.0
    val primaryCurrency = activeAccount?.currencySymbol ?: preferences.currencySymbol
    val anyRegistered = activeAccount?.statusEnum == SipRegistrationStatus.REGISTERED

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !activeCall.isVisible) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavDestinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    val showMissedBadge = dest.tab == MainTab.RECENTS && unseenMissedCount > 0
                                    if (showMissedBadge) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text(if (unseenMissedCount > 99) "99+" else unseenMissedCount.toString())
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !activeCall.isVisible) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NavDestinations.forEach { dest ->
                            val selected = selectedTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    val showMissedBadge = dest.tab == MainTab.RECENTS && unseenMissedCount > 0
                                    if (showMissedBadge) {
                                        BadgedBox(
                                            badge = {
                                                Badge {
                                                    Text(if (unseenMissedCount > 99) "99+" else unseenMissedCount.toString())
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.background),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Persistent top brand bar + live balance & minutes pill
                    DialLinkTopHeader(
                        totalBalance = totalBalance,
                        totalMinutes = totalMinutes,
                        currencySymbol = primaryCurrency,
                        isRegistered = anyRegistered,
                        hasAccounts = accounts.isNotEmpty(),
                        onBalanceClick = { viewModel.selectTab(MainTab.BALANCES) },
                        modifier = Modifier.widthIn(max = 720.dp)
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                    ) {
                        when (selectedTab) {
                            MainTab.RECENTS -> RecentsScreen(
                                callLogs = filteredLogs,
                                favorites = favorites,
                                searchQuery = historySearch,
                                activeFilter = historyFilter,
                                themeMode = preferences.themeMode,
                                onSearchChange = viewModel::setHistorySearch,
                                onFilterChange = viewModel::setHistoryFilter,
                                onClearAll = viewModel::clearAllCallLogs,
                                onDeleteLog = viewModel::deleteCallLog,
                                onCallClick = ::initiateSipCall,
                                onLogClick = { selectedCallDetail = it },
                                onOpenAnalytics = { showAnalyticsSheet = true },
                                onToggleTheme = viewModel::toggleQuickTheme,
                                onOpenDialpad = { viewModel.selectTab(MainTab.DIALPAD) },
                                onClearMissedAlerts = viewModel::clearMissedCallNotifications
                            )

                            MainTab.CONTACTS -> ContactsScreen(
                                contacts = filteredContacts,
                                searchQuery = contactsSearch,
                                activeFilter = contactsFilter,
                                hasContactsPermission = hasContactsPermission,
                                showPermissionBanner = !permissionPromptDismissed,
                                lastNameFirst = preferences.lastNameFirst,
                                onSearchChange = viewModel::setContactsSearch,
                                onFilterChange = viewModel::setContactsFilter,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onCallClick = ::initiateSipCall,
                                onContactClick = { contact -> selectedContactId = contact.id },
                                onRequestContactsPermission = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                onSyncContacts = viewModel::syncPhoneContacts,
                                onAddContact = viewModel::addOrUpdateContact
                            )

                            MainTab.DIALPAD -> DialpadScreen(
                                dialedNumber = dialedNumber,
                                matchingContacts = dialpadMatches,
                                accounts = accounts,
                                voicemailNumber = preferences.voicemailNumber,
                                speedDialMap = preferences.speedDialMap,
                                hapticEnabled = preferences.hapticDialpad,
                                onDigitPress = viewModel::appendDialDigit,
                                onSetNumber = viewModel::setDialedNumber,
                                onBackspace = viewModel::backspaceDialDigit,
                                onClearNumber = viewModel::clearDialedNumber,
                                onSipCall = ::initiateSipCall,
                                onSimCall = viewModel::placeSimCall,
                                onSelectAccount = viewModel::setActiveAccount,
                                onOpenAddAccount = {
                                    if (accounts.size >= DialLinkViewModel.MAX_SIP_ACCOUNTS) {
                                        viewModel.notifyMaxAccountsReached()
                                    } else {
                                        editingAccount = null
                                        showAddEditAccountSheet = true
                                    }
                                },
                                onSpeedDialUnassigned = { digit ->
                                    viewModel.emitMessage("Speed dial #$digit unassigned — set it in Profile → Speed dial")
                                }
                            )

                            MainTab.BALANCES -> BalancesScreen(
                                accounts = accounts,
                                callLogs = allCallLogs,
                                remoteCdrRows = remoteCdrRows,
                                preferences = preferences,
                                syncingBalanceIds = syncingBalanceIds,
                                balanceSyncNotes = balanceSyncNotes,
                                balanceNeedsVerifyIds = balanceNeedsVerifyIds,
                                hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                                hasNotificationPermission = hasNotificationPermission,
                                isBatteryUnrestricted = isBatteryUnrestricted,
                                hasOpenedBatterySettings = hasOpenedBatterySettings,
                                hasConfirmedBackgroundPopup = hasConfirmedBackgroundPopup,
                                serviceStatus = serviceStatus,
                                sipTraceLog = sipTraceLog,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
                                onRequestFullScreenIntentPermission = {
                                    BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                                },
                                onOpenBackgroundPopupSettings = {
                                    BackgroundPermissionHelper.openBackgroundPopupSettings(context)
                                },
                                onOpenBatterySettings = {
                                    BackgroundPermissionHelper.markBatterySettingsOpened(context)
                                    hasOpenedBatterySettings = true
                                    BackgroundPermissionHelper.openBatteryOptimizationSettings(context)
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onRecharge = { acc ->
                                    val url = acc.rechargeUrl
                                    if (url.isNotBlank()) {
                                        runCatching {
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(url)
                                            ).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    }
                                },
                                onSyncCdr = { viewModel.syncCdrFromAmarIp() },
                                onCdrRowClick = { rec ->
                                    val activeUser = activeAccount?.username.orEmpty()
                                    val numberToCall = if (rec.caller == activeUser && rec.callee != "—") {
                                        rec.callee
                                    } else {
                                        rec.caller
                                    }
                                    if (numberToCall.isNotBlank() && numberToCall != "—") {
                                        initiateSipCall(numberToCall, null)
                                    }
                                },
                                onAddAccount = {
                                    if (accounts.size >= DialLinkViewModel.MAX_SIP_ACCOUNTS) {
                                        viewModel.notifyMaxAccountsReached()
                                    } else {
                                        editingAccount = null
                                        showAddEditAccountSheet = true
                                    }
                                },
                                onEditAccount = { acc ->
                                    editingAccount = acc
                                    showAddEditAccountSheet = true
                                },
                                onSetActive = viewModel::setActiveAccount,
                                onRegister = viewModel::registerAccount,
                                onSyncBalance = { viewModel.syncBalanceFromAmarIp(it, silent = false) },
                                onVerifyAmarIp = { verifyAmarIpAccount = it },
                                onPing = viewModel::pingAccount,
                                onTopUp = viewModel::topUpAccount,
                                onDeleteAccount = viewModel::deleteAccount,
                                onCurrencyChange = viewModel::setCurrency,
                                onCodecChange = viewModel::setDefaultCodec,
                                onDtmfToggle = viewModel::setDtmfTonesEnabled,
                                onAutoRecordToggle = viewModel::setAutoRecordCalls,
                                onThemeModeChange = viewModel::setThemeMode,
                                onCallerIdToggle = viewModel::setCallerIdEnabled,
                                onSpamProtectionToggle = viewModel::setSpamProtectionEnabled,
                                onVibrateOnRingToggle = viewModel::setVibrateOnRing,
                                onHapticDialpadToggle = viewModel::setHapticDialpad,
                                onAssistedDialingToggle = viewModel::setAssistedDialingEnabled,
                                onCountryCodeChange = viewModel::setDefaultCountryCode,
                                onVoicemailNumberChange = viewModel::setVoicemailNumber,
                                onLastNameFirstToggle = viewModel::setLastNameFirst,
                                onBlockNumber = viewModel::blockNumber,
                                onUnblockNumber = viewModel::unblockNumber,
                                onSaveQuickResponses = viewModel::saveQuickResponses,
                                onSetSpeedDial = viewModel::setSpeedDial,
                                onEmergencyDial = { num -> viewModel.placeSimCall(num, "Emergency $num") },
                                onNearbyPlacesSearch = ::openNearbyPlaces,
                                onAnnounceModeChange = viewModel::setAnnounceCallerMode,
                                onAnnounceRepeatToggle = viewModel::setAnnounceRepeat,
                                onAnnounceMissedToggle = viewModel::setAnnounceMissedCalls,
                                onFlashAlertToggle = viewModel::setFlashOnIncomingCall,
                                onBlockUnknownToggle = viewModel::setBlockUnknownNumbers,
                                onBlockPrivateToggle = viewModel::setBlockPrivateNumbers,
                                onAutoAnswerSecondsChange = viewModel::setAutoAnswerSeconds,
                                onAutoRedialBusyToggle = viewModel::setAutoRedialOnBusy,
                                onRecordingAnnounceToggle = viewModel::setCallRecordingAnnouncement,
                                onAutoRouteBluetoothToggle = viewModel::setAutoRouteBluetooth,
                                onLargeCallButtonsToggle = viewModel::setLargeCallButtons,
                                onMissedReminderMinutesChange = viewModel::setMissedCallReminderMinutes,
                                onNotify = viewModel::emitMessage
                            )
                        }
                    }
                }
            }
        }

        // Full-screen Incoming / Active Call Overlay
        AnimatedVisibility(
            visible = activeCall.isVisible,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            if (activeCall.phase == CallPhase.INCOMING) {
                LaunchedEffect(activeCall.phoneNumber, activeCall.showFullScreenIncoming) {
                    if (activeCall.showFullScreenIncoming) {
                        viewModel.onIncomingFullScreenShown()
                    }
                }
                IncomingCallScreen(
                    callState = activeCall,
                    quickResponses = preferences.quickResponses,
                    onAnswer = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.answerIncomingCall(hasMicPermission = hasMic)
                    },
                    onDecline = viewModel::declineIncomingCall,
                    onSendQuickResponse = { reply ->
                        val number = activeCall.phoneNumber
                        viewModel.declineIncomingCall()
                        openSmsComposer(number, reply)
                    }
                )
            } else {
                ActiveCallScreen(
                    callState = activeCall,
                    largeButtons = preferences.largeCallButtons,
                    onToggleMute = viewModel::toggleMute,
                    onToggleKeypad = viewModel::toggleInCallKeypad,
                    onToggleSpeaker = viewModel::toggleSpeaker,
                    onToggleBluetooth = viewModel::toggleBluetooth,
                    onToggleHold = viewModel::toggleHold,
                    onToggleRecording = viewModel::toggleRecording,
                    onSendDtmf = viewModel::sendInCallDtmf,
                    onRetrySipCall = {
                        val number = activeCall.phoneNumber
                        val name = activeCall.displayName
                        viewModel.endActiveCall()
                        initiateSipCall(number, name.takeIf { it != number })
                    },
                    onFallbackSimCall = {
                        val number = activeCall.phoneNumber
                        val name = activeCall.displayName
                        viewModel.endActiveCall()
                        viewModel.placeSimCall(number, name.takeIf { it != number })
                    },
                    onEndCall = viewModel::endActiveCall
                )
            }
        }
    }

    if (showAddEditAccountSheet) {
        AddEditSipAccountSheet(
            existingAccount = editingAccount,
            defaultCurrency = preferences.currencySymbol,
            defaultCodec = preferences.defaultCodec,
            onDismiss = {
                showAddEditAccountSheet = false
                editingAccount = null
            },
            onSave = { id, label, username, domain, port, password, transport, codec, balance, rate, currency, setActive, portalUrl ->
                viewModel.saveSipAccount(
                    existingId = id,
                    label = label,
                    username = username,
                    domain = domain,
                    port = port,
                    password = password,
                    transport = transport,
                    codec = codec,
                    balance = balance,
                    ratePerMinute = rate,
                    currencySymbol = currency,
                    setActive = setActive,
                    portalUrl = portalUrl
                )
                showAddEditAccountSheet = false
                editingAccount = null
            }
        )
    }

    if (showAnalyticsSheet) {
        val analytics = remember(allCallLogs) { viewModel.computeAnalytics(allCallLogs) }
        CallStatsSheet(
            analytics = analytics,
            currencySymbol = primaryCurrency,
            onDismiss = { showAnalyticsSheet = false }
        )
    }

    selectedCallDetail?.let { log ->
        val isFav = favorites.any { it.phoneNumber == log.phoneNumber }
        val isBlocked = PreferencesRepository.matchesNumber(log.phoneNumber, preferences.blockedNumbers)
        val isSpam = PreferencesRepository.matchesNumber(log.phoneNumber, preferences.spamNumbers)
        CallDetailSheet(
            log = log,
            isFavorite = isFav,
            isBlocked = isBlocked,
            isSpam = isSpam,
            onDismiss = { selectedCallDetail = null },
            onSipCall = {
                selectedCallDetail = null
                initiateSipCall(log.phoneNumber, log.displayName)
            },
            onSimCall = {
                selectedCallDetail = null
                viewModel.placeSimCall(log.phoneNumber, log.displayName)
            },
            onMessage = {
                selectedCallDetail = null
                openSmsComposer(log.phoneNumber)
            },
            onToggleFavorite = {
                viewModel.toggleFavoriteByNumber(log.phoneNumber, log.displayName)
            },
            onToggleBlock = {
                if (isBlocked) viewModel.unblockNumber(log.phoneNumber)
                else viewModel.blockNumber(log.phoneNumber)
            },
            onToggleSpam = {
                viewModel.markSpam(log.phoneNumber, !isSpam)
            },
            onDelete = {
                viewModel.deleteCallLog(log.id)
                selectedCallDetail = null
            }
        )
    }

    val selectedContact: ContactEntity? = remember(selectedContactId, allContacts) {
        selectedContactId?.let { id -> allContacts.firstOrNull { it.id == id } }
    }
    selectedContact?.let { contact ->
        val isBlocked = PreferencesRepository.matchesNumber(contact.phoneNumber, preferences.blockedNumbers)
        ContactDetailSheet(
            contact = contact,
            isBlocked = isBlocked,
            onDismiss = { selectedContactId = null },
            onSipCall = {
                selectedContactId = null
                initiateSipCall(contact.phoneNumber, contact.name)
            },
            onSimCall = {
                selectedContactId = null
                viewModel.placeSimCall(contact.phoneNumber, contact.name)
            },
            onMessage = {
                selectedContactId = null
                openSmsComposer(contact.phoneNumber)
            },
            onToggleFavorite = { viewModel.toggleFavorite(contact) },
            onToggleBlock = {
                if (isBlocked) viewModel.unblockNumber(contact.phoneNumber)
                else viewModel.blockNumber(contact.phoneNumber)
            },
            onUpdate = { name, phone, isFav ->
                viewModel.updateContact(contact, name, phone, isFav)
            },
            onDelete = {
                viewModel.deleteContact(contact)
                selectedContactId = null
            }
        )
    }

    // Invisible Chromium WebView sync runs while provider portal requires JS/AJAX execution (balance + Recent CDR)
    webFallbackAccount?.let { acc ->
        if (acc.effectivePortalUrl.isNotBlank()) {
            HiddenAmarIpWebSync(
                portalUrl = acc.effectivePortalUrl,
                username = acc.username,
                password = acc.password,
                onBalanceFound = { balance, raw, cdrRows ->
                    viewModel.onWebBalanceFound(acc, balance, raw, cdrRows)
                },
                onNeedsManualVerify = { reason ->
                    viewModel.onWebSyncNeedsVerify(acc, reason)
                }
            )
        }
    }

    // One-time verification sheet only opened if user taps "Verify" on the Profile card
    verifyAmarIpAccount?.let { acc ->
        if (acc.effectivePortalUrl.isNotBlank()) {
            AmarIpVerifySheet(
                portalUrl = acc.effectivePortalUrl,
                username = acc.username,
                password = acc.password,
                onBalanceFound = { balance, raw, cdrRows ->
                    viewModel.onWebBalanceFound(acc, balance, raw, cdrRows)
                    verifyAmarIpAccount = null
                },
                onDismiss = { verifyAmarIpAccount = null }
            )
        } else {
            verifyAmarIpAccount = null
        }
    }

    availableUpdate?.let { update ->
        AppUpdateDialog(
            updateInfo = update,
            onUpdateNow = {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            },
            onLater = { viewModel.dismissOptionalUpdate() },
            onExitApp = {
                (context as? Activity)?.finishAffinity()
            }
        )
    }

    if (availableUpdate?.isMandatory != true && activeCall.phase == CallPhase.IDLE) {
        when (activeSpecialPermStep) {
            SpecialPermStep.FULL_SCREEN -> SinglePermissionPromptDialog(
                icon = Icons.Filled.Fullscreen,
                title = "Allow Dial Sip to show full-screen call alerts?",
                subtitle = "Lets incoming calls wake your screen with Answer & Decline.",
                onAllow = {
                    activeSpecialPermStep = null
                    BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                },
                onDeny = {
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.FULL_SCREEN
                    showNextSpecialPermissionStep()
                }
            )
            SpecialPermStep.BACKGROUND_POPUP -> SinglePermissionPromptDialog(
                icon = Icons.Filled.Layers,
                title = "Allow Dial Sip to display over other apps?",
                subtitle = "Enable Dial Sip in Display over other apps so calls pop up from the background. If blocked, unlock App Info → ⋮ → Allow restricted settings once.",
                onAllow = {
                    activeSpecialPermStep = null
                    BackgroundPermissionHelper.openBackgroundPopupSettings(context)
                },
                onDeny = {
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.BACKGROUND_POPUP
                    showNextSpecialPermissionStep()
                }
            )
            SpecialPermStep.BATTERY -> SinglePermissionPromptDialog(
                icon = Icons.Filled.BatteryChargingFull,
                title = "Allow Dial Sip unrestricted battery usage?",
                subtitle = "On Nothing/Android 14+, tap 'Allow background usage' text → Unrestricted.",
                onAllow = {
                    activeSpecialPermStep = null
                    BackgroundPermissionHelper.markBatterySettingsOpened(context)
                    hasOpenedBatterySettings = true
                    BackgroundPermissionHelper.openBatteryOptimizationSettings(context)
                },
                onDeny = {
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.BATTERY
                    showNextSpecialPermissionStep()
                }
            )
            null -> Unit
        }
    }
}
