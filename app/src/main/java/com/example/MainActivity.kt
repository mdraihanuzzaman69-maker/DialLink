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
import com.example.data.local.ThemeMode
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class SpecialPermStep {
    FULL_SCREEN,
    BACKGROUND_POPUP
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
    private var launchedForIncomingCall = mutableStateOf(false)
    private var pendingDialNumber = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, false) == true) {
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF222423.toInt()))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            }
        }
        enableEdgeToEdge()
        captureNotificationIntent(intent)
        setContent {
            val viewModel: DialLinkViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val notifAction by pendingNotificationAction
            val dialPrefill by pendingDialNumber
            val isIncomingLaunch by launchedForIncomingCall

            LaunchedEffect(dialPrefill) {
                val num = dialPrefill ?: return@LaunchedEffect
                pendingDialNumber.value = null
                viewModel.setDialedNumber(num)
                viewModel.selectTab(MainTab.DIALPAD)
            }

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
                DialLinkApp(
                    viewModel = viewModel,
                    launchedForIncoming = isIncomingLaunch,
                    onConsumeIncomingLaunch = { launchedForIncomingCall.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, false)) {
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF222423.toInt()))
        }
        captureNotificationIntent(intent)
    }

    private fun captureNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, false) == true) {
            launchedForIncomingCall.value = true
        }
        val dataUri = intent?.data
        if ((intent?.action == Intent.ACTION_DIAL || intent?.action == Intent.ACTION_VIEW) &&
            dataUri?.scheme.equals("tel", ignoreCase = true)
        ) {
            val number = dataUri?.schemeSpecificPart?.trim().orEmpty()
            if (number.isNotEmpty()) {
                pendingDialNumber.value = number
            }
        }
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
private fun DialLinkApp(
    viewModel: DialLinkViewModel,
    launchedForIncoming: Boolean = false,
    onConsumeIncomingLaunch: () -> Unit = {}
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val unseenMissedCount by viewModel.unseenMissedCount.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isCallVisibleFlow = remember(viewModel) {
        viewModel.activeCall.map { it.isVisible }.distinctUntilChanged()
    }
    val callPhaseFlow = remember(viewModel) {
        viewModel.activeCall.map { it.phase }.distinctUntilChanged()
    }
    val isCallVisible by isCallVisibleFlow.collectAsStateWithLifecycle(
        initialValue = viewModel.activeCall.value.isVisible
    )
    val callPhase by callPhaseFlow.collectAsStateWithLifecycle(
        initialValue = viewModel.activeCall.value.phase
    )
    val webFallbackAccount by viewModel.webFallbackAccount.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()

    var showAddEditAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }
    var showAnalyticsSheet by remember { mutableStateOf(false) }
    var selectedCallDetail by remember { mutableStateOf<CallLogEntity?>(null) }
    var selectedContactId by remember { mutableStateOf<Long?>(null) }

    var pendingCallTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var pendingSimCallTarget by remember { mutableStateOf<Triple<String, String?, com.example.telecom.SimSlotInfo?>?>(null) }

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
    var isDefaultDialer by remember {
        mutableStateOf(BackgroundPermissionHelper.isDefaultDialer(context))
    }
    var hasPhoneStatePermission by remember {
        mutableStateOf(com.example.telecom.SimCallHelper.hasReadPhoneStatePermission(context))
    }
    val availableSims = remember(hasPhoneStatePermission) {
        if (hasPhoneStatePermission) com.example.telecom.SimCallHelper.getAvailableSims(context) else emptyList()
    }
    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = BackgroundPermissionHelper.isDefaultDialer(context)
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
        isDefaultDialer = BackgroundPermissionHelper.isDefaultDialer(context)
        hasPhoneStatePermission = com.example.telecom.SimCallHelper.hasReadPhoneStatePermission(context)
    }

    fun showNextSpecialPermissionStep() {
        refreshAllPermissions()
        activeSpecialPermStep = when {
            !hasFullScreenIntentPermission && !dismissedSpecialSteps.contains(SpecialPermStep.FULL_SCREEN) ->
                SpecialPermStep.FULL_SCREEN
            !hasConfirmedBackgroundPopup && !dismissedSpecialSteps.contains(SpecialPermStep.BACKGROUND_POPUP) ->
                SpecialPermStep.BACKGROUND_POPUP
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
    LaunchedEffect(isCallVisible) {
        val activity = context as? Activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(isCallVisible)
            activity.setTurnScreenOn(isCallVisible)
        }
        if (isCallVisible) {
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

    LaunchedEffect(callPhase) {
        if (callPhase == CallPhase.IDLE && launchedForIncoming) {
            onConsumeIncomingLaunch()
        }
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.volumeControlStream = when (callPhase) {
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

    val callPhonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingSimCallTarget?.let { (number, name, simSlot) ->
            pendingSimCallTarget = null
            viewModel.placeSimCall(number, name, simSlot)
        }
        refreshAllPermissions()
    }

    fun initiateSimCall(
        number: String,
        name: String? = null,
        simSlot: com.example.telecom.SimSlotInfo? = null
    ) {
        val clean = number.trim()
        if (clean.isEmpty()) return
        if (com.example.telecom.SimCallHelper.hasCallPhonePermission(context)) {
            viewModel.placeSimCall(clean, name, simSlot)
        } else {
            pendingSimCallTarget = Triple(clean, name, simSlot)
            callPhonePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    fun initiateSipCall(number: String, name: String?) {
        if (accounts.isEmpty()) {
            initiateSimCall(number, name, availableSims.firstOrNull())
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.placeSipCall(number, name, hasMicPermission = true)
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
    // Defer network balance sync slightly so initial frames render smoothly with zero contention
    LaunchedEffect(accounts.isNotEmpty()) {
        viewModel.ensureBackgroundServiceRunning(accounts.isNotEmpty())
        if (accounts.isNotEmpty()) {
            delay(2500L)
            viewModel.syncActiveAccountBalanceOnLaunch()
        }
    }

    // Back gesture returns secondary tabs back to Recents
    BackHandler(enabled = selectedTab != MainTab.RECENTS && !isCallVisible) {
        viewModel.selectTab(MainTab.RECENTS)
    }

    val activeAccount = remember(accounts) {
        accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }
    val totalBalance = activeAccount?.balance ?: 0.0
    val totalMinutes = activeAccount?.estimatedMinutes ?: 0.0
    val primaryCurrency = activeAccount?.currencySymbol ?: preferences.currencySymbol
    val anyRegistered = activeAccount?.statusEnum == SipRegistrationStatus.REGISTERED

    val showIncomingInstant = (callPhase == CallPhase.INCOMING && (isCallVisible || launchedForIncoming)) ||
        (callPhase == CallPhase.ENDING && launchedForIncoming)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (!showIncomingInstant) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail && !isCallVisible) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 0.dp,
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
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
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
                    if (useRail && !isCallVisible) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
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
                                MainTab.RECENTS -> RecentsTabContent(
                                    viewModel = viewModel,
                                    themeMode = preferences.themeMode,
                                    onCallClick = ::initiateSipCall,
                                    onLogClick = { selectedCallDetail = it },
                                    onOpenAnalytics = { showAnalyticsSheet = true }
                                )

                                MainTab.CONTACTS -> ContactsTabContent(
                                    viewModel = viewModel,
                                    hasContactsPermission = hasContactsPermission,
                                    onCallClick = ::initiateSipCall,
                                    onContactClick = { contact -> selectedContactId = contact.id },
                                    onRequestContactsPermission = {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                )

                                MainTab.DIALPAD -> DialpadTabContent(
                                    viewModel = viewModel,
                                    accounts = accounts,
                                    availableSims = availableSims,
                                    voicemailNumber = preferences.voicemailNumber,
                                    speedDialMap = preferences.speedDialMap,
                                    hapticEnabled = preferences.hapticDialpad,
                                    onSipCall = { number, name ->
                                        if (accounts.isEmpty()) {
                                            viewModel.selectTab(MainTab.BALANCES)
                                            viewModel.emitMessage("Add a SIP account to make SIP calls — or tap SIM to call directly")
                                        } else {
                                            initiateSipCall(number, name)
                                        }
                                    },
                                    onSimCall = ::initiateSimCall,
                                    onOpenAddAccount = {
                                        if (accounts.size >= DialLinkViewModel.MAX_SIP_ACCOUNTS) {
                                            viewModel.notifyMaxAccountsReached()
                                        } else {
                                            editingAccount = null
                                            showAddEditAccountSheet = true
                                        }
                                    }
                                )

                                MainTab.BALANCES -> BalancesTabContent(
                                    viewModel = viewModel,
                                    accounts = accounts,
                                    activeAccountUsername = activeAccount?.username.orEmpty(),
                                    hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                                    hasNotificationPermission = hasNotificationPermission,
                                    isBatteryUnrestricted = isBatteryUnrestricted,
                                    hasOpenedBatterySettings = hasOpenedBatterySettings,
                                    hasConfirmedBackgroundPopup = hasConfirmedBackgroundPopup,
                                    isDefaultDialer = isDefaultDialer,
                                    onRequestDefaultDialer = {
                                        BackgroundPermissionHelper.createDefaultDialerIntent(context)?.let { intent ->
                                            runCatching { defaultDialerLauncher.launch(intent) }
                                        }
                                    },
                                    onBatterySettingsOpened = { hasOpenedBatterySettings = true },
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onInitiateSipCall = ::initiateSipCall,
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
                                    onVerifyAmarIp = {},
                                    onNearbyPlacesSearch = ::openNearbyPlaces
                                )
                            }
                        }
                    }
                }
            }
        }

        // Instant zero-flash Incoming Call Screen on frame 1 (never shows main app UI underneath)
        if (showIncomingInstant) {
            CallOverlayHost(
                viewModel = viewModel,
                onInitiateSipCall = ::initiateSipCall,
                onInitiateSimCall = { num, name -> initiateSimCall(num, name, null) },
                onOpenSmsComposer = ::openSmsComposer
            )
        } else {
            // Smooth Active / Outgoing Call Overlay
            AnimatedVisibility(
                visible = isCallVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                CallOverlayHost(
                    viewModel = viewModel,
                    onInitiateSipCall = ::initiateSipCall,
                    onInitiateSimCall = { num, name -> initiateSimCall(num, name, null) },
                    onOpenSmsComposer = ::openSmsComposer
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
        AnalyticsSheetHost(
            viewModel = viewModel,
            currencySymbol = primaryCurrency,
            onDismiss = { showAnalyticsSheet = false }
        )
    }

    selectedCallDetail?.let { log ->
        CallDetailSheetHost(
            log = log,
            viewModel = viewModel,
            blockedNumbers = preferences.blockedNumbers,
            spamNumbers = preferences.spamNumbers,
            onDismiss = { selectedCallDetail = null },
            onInitiateSipCall = ::initiateSipCall,
            onInitiateSimCall = { num, name -> initiateSimCall(num, name, null) },
            onOpenSmsComposer = ::openSmsComposer
        )
    }

    selectedContactId?.let { id ->
        ContactDetailSheetHost(
            contactId = id,
            viewModel = viewModel,
            blockedNumbers = preferences.blockedNumbers,
            onDismiss = { selectedContactId = null },
            onInitiateSipCall = ::initiateSipCall,
            onInitiateSimCall = { num, name -> initiateSimCall(num, name, null) },
            onOpenSmsComposer = ::openSmsComposer
        )
    }

    // Invisible Chromium WebView sync runs while provider portal requires JS/AJAX execution (balance + call rate + Recent CDR)
    webFallbackAccount?.let { acc ->
        if (acc.effectivePortalUrl.isNotBlank()) {
            HiddenAmarIpWebSync(
                portalUrl = acc.effectivePortalUrl,
                username = acc.username,
                password = acc.password,
                onBalanceFound = { balance, raw, cdrRows, detectedRate ->
                    viewModel.onWebBalanceFound(acc, balance, raw, cdrRows, detectedRate)
                },
                onNeedsManualVerify = { reason ->
                    viewModel.onWebSyncNeedsVerify(acc, reason)
                }
            )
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

    if (availableUpdate?.isMandatory != true && callPhase == CallPhase.IDLE) {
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
            null -> Unit
        }
    }
}

@Composable
private fun RecentsTabContent(
    viewModel: DialLinkViewModel,
    themeMode: ThemeMode,
    onCallClick: (String, String?) -> Unit,
    onLogClick: (CallLogEntity) -> Unit,
    onOpenAnalytics: () -> Unit
) {
    val recentsItems by viewModel.recentsListItems.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val historySearch by viewModel.historySearch.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()

    RecentsScreen(
        items = recentsItems,
        favorites = favorites,
        searchQuery = historySearch,
        activeFilter = historyFilter,
        themeMode = themeMode,
        onSearchChange = viewModel::setHistorySearch,
        onFilterChange = viewModel::setHistoryFilter,
        onClearAll = viewModel::clearAllCallLogs,
        onDeleteLog = viewModel::deleteCallLog,
        onCallClick = onCallClick,
        onLogClick = onLogClick,
        onOpenAnalytics = onOpenAnalytics,
        onToggleTheme = viewModel::toggleQuickTheme,
        onOpenDialpad = { viewModel.selectTab(MainTab.DIALPAD) },
        onClearMissedAlerts = viewModel::clearMissedCallNotifications
    )
}

@Composable
private fun ContactsTabContent(
    viewModel: DialLinkViewModel,
    hasContactsPermission: Boolean,
    onCallClick: (String, String?) -> Unit,
    onContactClick: (ContactEntity) -> Unit,
    onRequestContactsPermission: () -> Unit
) {
    val listStateModel by viewModel.contactsListState.collectAsStateWithLifecycle()
    val contactsSearch by viewModel.contactsSearch.collectAsStateWithLifecycle()
    val contactsFilter by viewModel.contactsFilter.collectAsStateWithLifecycle()
    val permissionPromptDismissed by viewModel.isContactsPermissionPromptDismissed.collectAsStateWithLifecycle()

    ContactsScreen(
        listStateModel = listStateModel,
        searchQuery = contactsSearch,
        activeFilter = contactsFilter,
        hasContactsPermission = hasContactsPermission,
        showPermissionBanner = !permissionPromptDismissed,
        onSearchChange = viewModel::setContactsSearch,
        onFilterChange = viewModel::setContactsFilter,
        onToggleFavorite = viewModel::toggleFavorite,
        onCallClick = onCallClick,
        onContactClick = onContactClick,
        onRequestContactsPermission = onRequestContactsPermission,
        onSyncContacts = viewModel::syncPhoneContacts,
        onAddContact = viewModel::addOrUpdateContact
    )
}

@Composable
private fun DialpadTabContent(
    viewModel: DialLinkViewModel,
    accounts: List<SipAccountEntity>,
    availableSims: List<com.example.telecom.SimSlotInfo>,
    voicemailNumber: String,
    speedDialMap: Map<Int, String>,
    hapticEnabled: Boolean,
    onSipCall: (String, String?) -> Unit,
    onSimCall: (String, String?, com.example.telecom.SimSlotInfo?) -> Unit,
    onOpenAddAccount: () -> Unit
) {
    val dialedNumber by viewModel.dialedNumber.collectAsStateWithLifecycle()
    val dialpadMatches by viewModel.dialpadMatches.collectAsStateWithLifecycle()

    DialpadScreen(
        dialedNumber = dialedNumber,
        matchingContacts = dialpadMatches,
        accounts = accounts,
        availableSims = availableSims,
        voicemailNumber = voicemailNumber,
        speedDialMap = speedDialMap,
        hapticEnabled = hapticEnabled,
        onDigitPress = viewModel::appendDialDigit,
        onSetNumber = viewModel::setDialedNumber,
        onBackspace = viewModel::backspaceDialDigit,
        onClearNumber = viewModel::clearDialedNumber,
        onSipCall = onSipCall,
        onSimCall = onSimCall,
        onSelectAccount = viewModel::setActiveAccount,
        onOpenAddAccount = onOpenAddAccount,
        onSpeedDialUnassigned = { digit ->
            viewModel.emitMessage("Speed dial #$digit unassigned — set it in Profile → Speed dial")
        }
    )
}

@Composable
private fun BalancesTabContent(
    viewModel: DialLinkViewModel,
    accounts: List<SipAccountEntity>,
    activeAccountUsername: String,
    hasFullScreenIntentPermission: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryUnrestricted: Boolean,
    hasOpenedBatterySettings: Boolean,
    hasConfirmedBackgroundPopup: Boolean,
    isDefaultDialer: Boolean = false,
    onRequestDefaultDialer: () -> Unit = {},
    onBatterySettingsOpened: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onInitiateSipCall: (String, String?) -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onVerifyAmarIp: (SipAccountEntity) -> Unit,
    onNearbyPlacesSearch: (String) -> Unit
) {
    val context = LocalContext.current
    val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val remoteCdrRows by viewModel.remoteCdrRows.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val syncingBalanceIds by viewModel.syncingBalanceIds.collectAsStateWithLifecycle()
    val balanceSyncNotes by viewModel.balanceSyncNotes.collectAsStateWithLifecycle()
    val balanceNeedsVerifyIds by viewModel.balanceNeedsVerifyIds.collectAsStateWithLifecycle()
    val serviceStatus by viewModel.serviceStatus.collectAsStateWithLifecycle()
    val sipTraceLog by viewModel.sipTraceLog.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()

    BalancesScreen(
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
        isDefaultDialer = isDefaultDialer,
        onRequestDefaultDialer = onRequestDefaultDialer,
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
            onBatterySettingsOpened()
            BackgroundPermissionHelper.openBatteryOptimizationSettings(context)
        },
        onRequestNotificationPermission = onRequestNotificationPermission,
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
            val numberToCall = if (rec.caller == activeAccountUsername && rec.callee != "—") {
                rec.callee
            } else {
                rec.caller
            }
            if (numberToCall.isNotBlank() && numberToCall != "—") {
                onInitiateSipCall(numberToCall, null)
            }
        },
        onAddAccount = onAddAccount,
        onEditAccount = onEditAccount,
        onSetActive = viewModel::setActiveAccount,
        onRegister = viewModel::registerAccount,
        onSyncBalance = { viewModel.syncBalanceFromAmarIp(it, silent = false) },
        onVerifyAmarIp = onVerifyAmarIp,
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
        onNearbyPlacesSearch = onNearbyPlacesSearch,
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

@Composable
private fun CallOverlayHost(
    viewModel: DialLinkViewModel,
    onInitiateSipCall: (String, String?) -> Unit,
    onInitiateSimCall: (String, String?) -> Unit,
    onOpenSmsComposer: (String, String) -> Unit
) {
    val context = LocalContext.current
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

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
                onOpenSmsComposer(number, reply)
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
                onInitiateSipCall(number, name.takeIf { it != number })
            },
            onFallbackSimCall = {
                val number = activeCall.phoneNumber
                val name = activeCall.displayName
                viewModel.endActiveCall()
                onInitiateSimCall(number, name.takeIf { it != number })
            },
            onDeclineWaiting = viewModel::declineWaitingCall,
            onAnswerWaiting = {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                viewModel.endCurrentAndAnswerWaiting(hasMicPermission = hasMic)
            },
            onEndCall = viewModel::endActiveCall
        )
    }
}

@Composable
private fun AnalyticsSheetHost(
    viewModel: DialLinkViewModel,
    currencySymbol: String,
    onDismiss: () -> Unit
) {
    val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val analytics = remember(allCallLogs) { viewModel.computeAnalytics(allCallLogs) }
    CallStatsSheet(
        analytics = analytics,
        currencySymbol = currencySymbol,
        onDismiss = onDismiss
    )
}

@Composable
private fun CallDetailSheetHost(
    log: CallLogEntity,
    viewModel: DialLinkViewModel,
    blockedNumbers: Set<String>,
    spamNumbers: Set<String>,
    onDismiss: () -> Unit,
    onInitiateSipCall: (String, String?) -> Unit,
    onInitiateSimCall: (String, String?) -> Unit,
    onOpenSmsComposer: (String, String) -> Unit
) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val isFav = remember(favorites, log.phoneNumber) {
        favorites.any { it.phoneNumber == log.phoneNumber }
    }
    val isBlocked = remember(blockedNumbers, log.phoneNumber) {
        PreferencesRepository.matchesNumber(log.phoneNumber, blockedNumbers)
    }
    val isSpam = remember(spamNumbers, log.phoneNumber) {
        PreferencesRepository.matchesNumber(log.phoneNumber, spamNumbers)
    }
    CallDetailSheet(
        log = log,
        isFavorite = isFav,
        isBlocked = isBlocked,
        isSpam = isSpam,
        onDismiss = onDismiss,
        onSipCall = {
            onDismiss()
            onInitiateSipCall(log.phoneNumber, log.displayName)
        },
        onSimCall = {
            onDismiss()
            onInitiateSimCall(log.phoneNumber, log.displayName)
        },
        onMessage = {
            onDismiss()
            onOpenSmsComposer(log.phoneNumber, "")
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
            onDismiss()
        }
    )
}

@Composable
private fun ContactDetailSheetHost(
    contactId: Long,
    viewModel: DialLinkViewModel,
    blockedNumbers: Set<String>,
    onDismiss: () -> Unit,
    onInitiateSipCall: (String, String?) -> Unit,
    onInitiateSimCall: (String, String?) -> Unit,
    onOpenSmsComposer: (String, String) -> Unit
) {
    val allContacts by viewModel.contacts.collectAsStateWithLifecycle()
    val contact = remember(contactId, allContacts) {
        allContacts.firstOrNull { it.id == contactId }
    } ?: return
    val isBlocked = remember(blockedNumbers, contact.phoneNumber) {
        PreferencesRepository.matchesNumber(contact.phoneNumber, blockedNumbers)
    }
    ContactDetailSheet(
        contact = contact,
        isBlocked = isBlocked,
        onDismiss = onDismiss,
        onSipCall = {
            onDismiss()
            onInitiateSipCall(contact.phoneNumber, contact.name)
        },
        onSimCall = {
            onDismiss()
            onInitiateSimCall(contact.phoneNumber, contact.name)
        },
        onMessage = {
            onDismiss()
            onOpenSmsComposer(contact.phoneNumber, "")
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
            onDismiss()
        }
    )
}
