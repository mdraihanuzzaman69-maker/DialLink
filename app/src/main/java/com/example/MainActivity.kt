package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.ui.components.AmarIpVerifySheet
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.DialLinkTopHeader
import com.example.ui.components.HiddenAmarIpWebSync
import com.example.sip.BackgroundPermissionHelper
import com.example.sip.CallNotificationHelper
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AddEditSipAccountSheet
import com.example.ui.screens.BalancesScreen
import com.example.ui.screens.CallDetailSheet
import com.example.ui.screens.CallStatsSheet
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.DialpadScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.RecentsScreen
import com.example.ui.theme.DialLinkTheme
import com.example.ui.theme.EmeraldPrimary
import com.example.viewmodel.CallPhase
import com.example.viewmodel.DialLinkViewModel
import com.example.viewmodel.MainTab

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingNotificationAction.value = intent?.getStringExtra(CallNotificationHelper.EXTRA_CALL_ACTION)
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
        pendingNotificationAction.value = intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_ACTION)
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
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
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
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()

    var showAddEditAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }
    var showAnalyticsSheet by remember { mutableStateOf(false) }
    var selectedCallDetail by remember { mutableStateOf<CallLogEntity?>(null) }
    var verifyAmarIpAccount by remember { mutableStateOf<SipAccountEntity?>(null) }

    var pendingCallTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }

    var hasFullScreenIntentPermission by remember {
        mutableStateOf(BackgroundPermissionHelper.canUseFullScreenCalls(context))
    }
    var isBatteryUnrestricted by remember {
        mutableStateOf(BackgroundPermissionHelper.isBatteryUnrestricted(context))
    }
    var hasConfirmedBackgroundPopup by remember {
        mutableStateOf(BackgroundPermissionHelper.isBackgroundPopupConfirmed(context))
    }
    var showFullScreenPromptDialog by remember { mutableStateOf(false) }
    var fullScreenPromptDismissed by remember { mutableStateOf(false) }
    var showBackgroundPopupDialog by remember { mutableStateOf(false) }
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    fun evaluateStartupBackgroundPrompts() {
        val canFullScreen = BackgroundPermissionHelper.canUseFullScreenCalls(context)
        val batteryOk = BackgroundPermissionHelper.isBatteryUnrestricted(context)
        val popupConfirmed = BackgroundPermissionHelper.isBackgroundPopupConfirmed(context)
        val popupDismissed = BackgroundPermissionHelper.isBackgroundPopupDismissed(context)

        hasFullScreenIntentPermission = canFullScreen
        isBatteryUnrestricted = batteryOk
        hasConfirmedBackgroundPopup = popupConfirmed

        if (!canFullScreen && !fullScreenPromptDismissed) {
            showFullScreenPromptDialog = true
            showBackgroundPopupDialog = false
        } else if (
            !popupConfirmed &&
            !popupDismissed &&
            (BackgroundPermissionHelper.isOemWithBackgroundPopupToggle() || !batteryOk)
        ) {
            showBackgroundPopupDialog = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setAppInForeground(true)
                    viewModel.checkForAppUpdate(manual = false)
                    hasFullScreenIntentPermission = BackgroundPermissionHelper.canUseFullScreenCalls(context)
                    isBatteryUnrestricted = BackgroundPermissionHelper.isBatteryUnrestricted(context)
                    hasConfirmedBackgroundPopup = BackgroundPermissionHelper.isBackgroundPopupConfirmed(context)
                    hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                    } else true
                    if (hasFullScreenIntentPermission && showFullScreenPromptDialog) {
                        showFullScreenPromptDialog = false
                        evaluateStartupBackgroundPrompts()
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
        pendingCallTarget?.let { (number, name) ->
            pendingCallTarget = null
            viewModel.placeSipCall(number, name, hasMicPermission = granted)
        }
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

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        evaluateStartupBackgroundPrompts()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            hasNotificationPermission = hasNotif
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                evaluateStartupBackgroundPrompts()
            }
        } else {
            evaluateStartupBackgroundPrompts()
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
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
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
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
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
                                onOpenDialpad = { viewModel.selectTab(MainTab.DIALPAD) }
                            )

                            MainTab.CONTACTS -> ContactsScreen(
                                contacts = filteredContacts,
                                searchQuery = contactsSearch,
                                activeFilter = contactsFilter,
                                hasContactsPermission = hasContactsPermission,
                                showPermissionBanner = !permissionPromptDismissed,
                                onSearchChange = viewModel::setContactsSearch,
                                onFilterChange = viewModel::setContactsFilter,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onCallClick = ::initiateSipCall,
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
                                hasConfirmedBackgroundPopup = hasConfirmedBackgroundPopup,
                                serviceStatus = serviceStatus,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
                                onRequestFullScreenIntentPermission = {
                                    BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                                },
                                onOpenBackgroundPopupSettings = {
                                    BackgroundPermissionHelper.openBackgroundPopupSettings(context)
                                    hasConfirmedBackgroundPopup = true
                                },
                                onOpenBatterySettings = {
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
                                onThemeModeChange = viewModel::setThemeMode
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
                IncomingCallScreen(
                    callState = activeCall,
                    onAnswer = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.answerIncomingCall(hasMicPermission = hasMic)
                    },
                    onDecline = viewModel::declineIncomingCall
                )
            } else {
                ActiveCallScreen(
                    callState = activeCall,
                    onToggleMute = viewModel::toggleMute,
                    onToggleKeypad = viewModel::toggleInCallKeypad,
                    onToggleSpeaker = viewModel::toggleSpeaker,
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
        CallDetailSheet(
            log = log,
            isFavorite = isFav,
            onDismiss = { selectedCallDetail = null },
            onSipCall = {
                selectedCallDetail = null
                initiateSipCall(log.phoneNumber, log.displayName)
            },
            onSimCall = {
                selectedCallDetail = null
                viewModel.placeSimCall(log.phoneNumber, log.displayName)
            },
            onToggleFavorite = {
                viewModel.toggleFavoriteByNumber(log.phoneNumber, log.displayName)
            },
            onDelete = {
                viewModel.deleteCallLog(log.id)
                selectedCallDetail = null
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

    if (showFullScreenPromptDialog && !hasFullScreenIntentPermission && availableUpdate?.isMandatory != true) {
        AlertDialog(
            onDismissRequest = {
                fullScreenPromptDismissed = true
                showFullScreenPromptDialog = false
                evaluateStartupBackgroundPrompts()
            },
            icon = {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = EmeraldPrimary
                )
            },
            title = {
                Text(text = "Allow full-screen incoming calls")
            },
            text = {
                Text(
                    text = "Turn on Full-screen call alerts so incoming SIP calls appear full-screen right over your lockscreen."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFullScreenPromptDialog = false
                        BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.testTag("fullscreen_prompt_allow_button")
                ) {
                    Text(text = "Allow")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        fullScreenPromptDismissed = true
                        showFullScreenPromptDialog = false
                        evaluateStartupBackgroundPrompts()
                    },
                    modifier = Modifier.testTag("fullscreen_prompt_later_button")
                ) {
                    Text(text = "Later")
                }
            }
        )
    }

    if (showBackgroundPopupDialog && !showFullScreenPromptDialog && availableUpdate?.isMandatory != true) {
        AlertDialog(
            onDismissRequest = {
                BackgroundPermissionHelper.markBackgroundPopupDismissed(context)
                showBackgroundPopupDialog = false
            },
            icon = {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = EmeraldPrimary
                )
            },
            title = {
                Text(text = "Allow display over background")
            },
            text = {
                Text(
                    text = "In the next screen, turn on 'Display pop-up windows while running in the background' and 'Show on Lock screen' so incoming calls wake your phone even when Dial Sip is closed."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackgroundPopupDialog = false
                        BackgroundPermissionHelper.openBackgroundPopupSettings(context)
                        hasConfirmedBackgroundPopup = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.testTag("background_popup_allow_button")
                ) {
                    Text(text = "Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        BackgroundPermissionHelper.markBackgroundPopupDismissed(context)
                        showBackgroundPopupDialog = false
                    },
                    modifier = Modifier.testTag("background_popup_later_button")
                ) {
                    Text(text = "Later")
                }
            }
        )
    }
}
