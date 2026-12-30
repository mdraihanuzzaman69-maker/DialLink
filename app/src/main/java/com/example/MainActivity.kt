package com.example

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.screens.CallingCardSheet
import com.example.ui.screens.CallStatsSheet
import com.example.ui.screens.ContactDetailSheet
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.DialpadScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.NewContactSheet
import com.example.ui.screens.RecentsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SettingsSubRoute
import com.example.ui.screens.SipSignInScreen
import com.example.data.local.CallingCard
import com.example.data.local.CallingCardCodec
import com.example.ui.theme.DialLinkTheme
import com.example.viewmodel.CallLogRowUi
import com.example.viewmodel.CallPhase
import com.example.viewmodel.DialLinkViewModel
import com.example.viewmodel.MainTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class SpecialPermStep {
    DISPLAY_OVER_APPS,
    FULL_SCREEN
}

private fun MainTab.navIndex(): Int = when (this) {
    MainTab.RECENTS -> 0
    MainTab.DIALPAD -> 1
    MainTab.CONTACTS -> 2
    MainTab.BALANCES -> 3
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
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_recents"
    ),
    NavDestination(
        tab = MainTab.DIALPAD,
        labelRes = R.string.nav_dialpad,
        selectedIcon = Icons.Filled.Dialpad,
        unselectedIcon = Icons.Outlined.Dialpad,
        testTag = "nav_dialpad"
    ),
    NavDestination(
        tab = MainTab.CONTACTS,
        labelRes = R.string.nav_contacts,
        selectedIcon = Icons.Filled.Contacts,
        unselectedIcon = Icons.Outlined.Contacts,
        testTag = "nav_contacts"
    ),
    NavDestination(
        tab = MainTab.BALANCES,
        labelRes = R.string.nav_balances,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_settings"
    )
)

class MainActivity : ComponentActivity() {
    private var pendingNotificationAction = mutableStateOf<String?>(null)
    private var pendingCallBackTarget = mutableStateOf<Pair<String, String?>?>(null)
    private var launchedForIncomingCall = mutableStateOf(false)
    private var returnToBackgroundAfterCall = mutableStateOf(false)
    private var pendingDialNumber = mutableStateOf<String?>(null)
    private var openedFromLauncher = false
    private var callHappenedWhileLocked = mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.example.data.local.LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isCallLaunch = isCallIntentOrActive(intent)
        applyLockscreenWindowFlags(isCallLaunch)
        enableEdgeToEdge()
        requestHighRefreshRate()
        captureNotificationIntent(intent)
        setContent {
            val viewModel: DialLinkViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val notifAction by pendingNotificationAction
            val dialPrefill by pendingDialNumber
            val isIncomingLaunch by launchedForIncomingCall
            val shouldReturnBg by returnToBackgroundAfterCall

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

            LaunchedEffect(Unit) {
                viewModel.exitToBackgroundEvents.collect {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        returnUiToBackground()
                    }
                }
            }

            DialLinkTheme(themeMode = preferences.themeMode) {
                DialLinkApp(
                    viewModel = viewModel,
                    launchedForIncoming = isIncomingLaunch,
                    returnToBackgroundAfterCall = shouldReturnBg,
                    onConsumeIncomingLaunch = {
                        launchedForIncomingCall.value = false
                    },
                    onCallActiveOnLockscreen = {
                        if (isDeviceLocked()) {
                            callHappenedWhileLocked.value = true
                            returnToBackgroundAfterCall.value = true
                        }
                    },
                    onReturnToBackgroundAfterCall = {
                        returnUiToBackground()
                    }
                )
            }
        }
    }

    private fun isCallIntentOrActive(intent: Intent?): Boolean {
        val isIncoming = intent?.getBooleanExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, false) == true
        val isCallWake = intent?.getBooleanExtra(CallNotificationHelper.EXTRA_LAUNCHED_FOR_CALL, false) == true
        if (isIncoming || isCallWake) return true
        return runCatching {
            com.example.sip.SipCallManager.getInstance(applicationContext).isCallInProgress()
        }.getOrDefault(false)
    }

    private fun applyLockscreenWindowFlags(enable: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enable)
            setTurnScreenOn(enable)
        }
        @Suppress("DEPRECATION")
        val callFlags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        if (enable) {
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF222423.toInt()))
            window.addFlags(callFlags)
        } else {
            window.clearFlags(callFlags)
        }
    }

    private fun returnUiToBackground() {
        val shouldRemoveTask = callHappenedWhileLocked.value || !openedFromLauncher || isDeviceLocked()
        returnToBackgroundAfterCall.value = false
        launchedForIncomingCall.value = false
        callHappenedWhileLocked.value = false
        intent?.removeExtra(CallNotificationHelper.EXTRA_INCOMING_CALL)
        intent?.removeExtra(CallNotificationHelper.EXTRA_LAUNCHED_FOR_CALL)
        applyLockscreenWindowFlags(false)
        if (shouldRemoveTask) {
            openedFromLauncher = false
            moveTaskToBack(true)
            runCatching { finishAndRemoveTask() }.onFailure { finish() }
        } else {
            moveTaskToBack(true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isCallIntentOrActive(intent)) {
            applyLockscreenWindowFlags(true)
        }
        captureNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (isCallIntentOrActive(intent)) {
            applyLockscreenWindowFlags(true)
        }
        requestHighRefreshRate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            requestHighRefreshRate()
        }
    }

    private fun requestHighRefreshRate() {
        runCatching {
            val dm = getSystemService(DisplayManager::class.java) ?: return
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val currentMode = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            val pool = sameResModes.ifEmpty { display.supportedModes.toList() }
            val bestMode = pool.firstOrNull { it.refreshRate in 143f..145f }
                ?: pool.maxByOrNull { it.refreshRate }
                ?: return
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != bestMode.modeId ||
                attrs.preferredRefreshRate != bestMode.refreshRate
            ) {
                attrs.preferredDisplayModeId = bestMode.modeId
                attrs.preferredRefreshRate = bestMode.refreshRate
                window.attributes = attrs
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.decorView.requestedFrameRate =
                    android.view.View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            }
        }
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked
    }

    private fun captureNotificationIntent(intent: Intent?) {
        val isIncoming = intent?.getBooleanExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, false) == true
        val isCallWake = intent?.getBooleanExtra(CallNotificationHelper.EXTRA_LAUNCHED_FOR_CALL, false) == true
        val isLauncherOpen = intent?.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !isIncoming && !isCallWake

        if (isLauncherOpen) {
            // User explicitly tapped the app icon — keep app open normally
            openedFromLauncher = true
            callHappenedWhileLocked.value = false
            returnToBackgroundAfterCall.value = false
            launchedForIncomingCall.value = false
        } else if (isIncoming || isCallWake) {
            if (isIncoming) {
                launchedForIncomingCall.value = true
            }
            if (isDeviceLocked()) {
                callHappenedWhileLocked.value = true
                returnToBackgroundAfterCall.value = true
            } else if (isCallWake || !openedFromLauncher) {
                returnToBackgroundAfterCall.value = true
            }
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
    returnToBackgroundAfterCall: Boolean = false,
    onConsumeIncomingLaunch: () -> Unit = {},
    onCallActiveOnLockscreen: () -> Unit = {},
    onReturnToBackgroundAfterCall: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val recentsListState = rememberLazyListState()
    val contactsListState = rememberLazyListState()

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val accountsLoaded by viewModel.accountsLoaded.collectAsStateWithLifecycle()
    val recentsLoaded by viewModel.recentsLoaded.collectAsStateWithLifecycle()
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

    var settingsOpen by remember { mutableStateOf(false) }
    var settingsInitialRoute by remember { mutableStateOf(SettingsSubRoute.MAIN) }
    var showAddEditAccountSheet by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccountEntity?>(null) }
    var showAnalyticsSheet by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showHelpFeedbackDialog by remember { mutableStateOf(false) }
    var selectedCallDetail by remember { mutableStateOf<CallLogRowUi?>(null) }
    var selectedContactId by remember { mutableStateOf<Long?>(null) }
    var newContactPrefill by remember { mutableStateOf<Pair<String, String>?>(null) } // phone to name
    var callingCardTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // key, title, defaultName

    var pendingCallTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var pendingAccountPickerCall by remember { mutableStateOf<Pair<String, String?>?>(null) }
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

    fun openExternalUrl(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            viewModel.emitMessage(context.getString(R.string.error_no_browser_or_telegram))
        }
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasDisplayOverAppsPermission by remember {
        mutableStateOf(BackgroundPermissionHelper.canDisplayOverOtherApps(context))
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
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var hasPhonePermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isDefaultDialer by remember {
        mutableStateOf(BackgroundPermissionHelper.isDefaultDialer(context))
    }
    val availableSims = remember {
        emptyList<com.example.telecom.SimSlotInfo>()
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
        hasPhonePermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        hasDisplayOverAppsPermission = BackgroundPermissionHelper.canDisplayOverOtherApps(context)
        hasFullScreenIntentPermission = BackgroundPermissionHelper.canUseFullScreenCalls(context)
        isBatteryUnrestricted = BackgroundPermissionHelper.isBatteryUnrestricted(context)
        hasOpenedBatterySettings = BackgroundPermissionHelper.isBatterySettingsOpened(context)
        isDefaultDialer = BackgroundPermissionHelper.isDefaultDialer(context)
        if (hasDisplayOverAppsPermission) {
            BackgroundPermissionHelper.markDisplayOverAppsPromptHandled(context)
        }
        if (hasFullScreenIntentPermission) {
            BackgroundPermissionHelper.markFullScreenPromptHandled(context)
        }
        if (isBatteryUnrestricted) {
            BackgroundPermissionHelper.markBatteryAutoPromptHandled(context)
        }
    }

    fun showNextSpecialPermissionStep() {
        refreshAllPermissions()
        if (!accountsLoaded || accounts.isEmpty() || callPhase != CallPhase.IDLE || launchedForIncoming) {
            activeSpecialPermStep = null
            return
        }
        val overlayHandled = dismissedSpecialSteps.contains(SpecialPermStep.DISPLAY_OVER_APPS) ||
            BackgroundPermissionHelper.isDisplayOverAppsPromptHandled(context)
        val fullScreenHandled = dismissedSpecialSteps.contains(SpecialPermStep.FULL_SCREEN) ||
            BackgroundPermissionHelper.isFullScreenPromptHandled(context)
        val batteryHandled = BackgroundPermissionHelper.isBatteryAutoPromptHandled(context)
        when {
            !hasDisplayOverAppsPermission && !overlayHandled -> {
                activeSpecialPermStep = SpecialPermStep.DISPLAY_OVER_APPS
            }
            !hasFullScreenIntentPermission && !fullScreenHandled -> {
                activeSpecialPermStep = SpecialPermStep.FULL_SCREEN
            }
            !isBatteryUnrestricted && !batteryHandled -> {
                activeSpecialPermStep = null
                BackgroundPermissionHelper.markBatteryAutoPromptHandled(context)
                BackgroundPermissionHelper.requestDirectUnrestrictedBattery(context)
            }
            else -> {
                activeSpecialPermStep = null
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var lastAutoUpdateCheckMs by remember { mutableStateOf(0L) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setAppInForeground(true)
                    val now = System.currentTimeMillis()
                    if (now - lastAutoUpdateCheckMs >= 30_000L) {
                        lastAutoUpdateCheckMs = now
                        viewModel.checkForAppUpdate(manual = false)
                    }
                    refreshAllPermissions()
                    if (startupRuntimeFinished && accountsLoaded && accounts.isNotEmpty()) {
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
    val keepOnLockscreen = isCallVisible || launchedForIncoming
    LaunchedEffect(keepOnLockscreen) {
        val activity = context as? Activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(keepOnLockscreen)
            activity.setTurnScreenOn(keepOnLockscreen)
        }
        @Suppress("DEPRECATION")
        val callFlags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        if (keepOnLockscreen) {
            activity.window.addFlags(callFlags)
        } else {
            activity.window.clearFlags(callFlags)
        }
    }

    var sawActiveCall by remember { mutableStateOf(false) }
    val currentReturnToBg by rememberUpdatedState(returnToBackgroundAfterCall)
    val currentLaunchedForIncoming by rememberUpdatedState(launchedForIncoming)
    LaunchedEffect(callPhase, returnToBackgroundAfterCall, launchedForIncoming) {
        val activity = context as? Activity
        activity?.volumeControlStream = when (callPhase) {
            CallPhase.INCOMING -> AudioManager.STREAM_RING
            CallPhase.CONNECTING, CallPhase.RINGING, CallPhase.CONNECTED -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.USE_DEFAULT_STREAM_TYPE
        }
        if (callPhase != CallPhase.IDLE) {
            sawActiveCall = true
            onCallActiveOnLockscreen()
        }
        if (callPhase == CallPhase.IDLE) {
            if (currentReturnToBg && sawActiveCall) {
                sawActiveCall = false
                onReturnToBackgroundAfterCall()
            } else if (currentReturnToBg || currentLaunchedForIncoming) {
                // Grace window so a cold-start / push-wake launch does not kill the Activity
                // before activeCall finishes transitioning from IDLE to INCOMING.
                delay(1_200L)
                if (viewModel.activeCall.value.phase == CallPhase.IDLE) {
                    if (currentReturnToBg && sawActiveCall) {
                        sawActiveCall = false
                        onReturnToBackgroundAfterCall()
                    } else if (currentLaunchedForIncoming) {
                        onConsumeIncomingLaunch()
                    }
                }
            }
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

    val standaloneMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        refreshAllPermissions()
    }

    val standalonePhoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPhonePermission = granted
        refreshAllPermissions()
    }

    val standaloneNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        refreshAllPermissions()
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        pendingCallTarget?.let { (number, name) ->
            pendingCallTarget = null
            if (accounts.size > 1 && preferences.askCallingAccountEveryTime) {
                pendingAccountPickerCall = number to name
            } else {
                viewModel.placeSipCall(number, name, hasMicPermission = granted)
            }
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
        if (!granted) {
            pendingCallTarget = number to name
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (accounts.size > 1 && preferences.askCallingAccountEveryTime) {
            pendingAccountPickerCall = number to name
        } else {
            viewModel.placeSipCall(number, name, hasMicPermission = true)
        }
    }

    var postSignInPermissionsStarted by remember { mutableStateOf(false) }

    val startupCallPhoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPhonePermission = granted
        startupRuntimeFinished = true
        showNextSpecialPermissionStep()
    }

    val startupContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) {
            viewModel.syncPhoneContacts(silent = true)
        } else {
            viewModel.dismissContactsPermissionPrompt()
        }
        val needPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        if (needPhone) {
            startupCallPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
        } else {
            startupRuntimeFinished = true
            showNextSpecialPermissionStep()
        }
    }

    val startupMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        val needContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        val needPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        when {
            needContacts -> startupContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            else -> {
                viewModel.syncPhoneContacts(silent = true)
                if (needPhone) {
                    startupCallPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                } else {
                    startupRuntimeFinished = true
                    showNextSpecialPermissionStep()
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        val needMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        val needContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        val needPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        when {
            needMic -> startupMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            needContacts -> startupContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            else -> {
                viewModel.syncPhoneContacts(silent = true)
                if (needPhone) {
                    startupCallPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                } else {
                    startupRuntimeFinished = true
                    showNextSpecialPermissionStep()
                }
            }
        }
    }

    // Request ALL permissions strictly AFTER the user has signed in with a SIP account,
    // then auto-sync contacts, balance, call rate, and CDR.
    LaunchedEffect(accountsLoaded, accounts.isNotEmpty()) {
        if (!accountsLoaded) return@LaunchedEffect
        com.example.sip.SipKeepAliveReceiver.scheduleNextUpdateCheck(context)
        if (accounts.isEmpty()) {
            postSignInPermissionsStarted = false
            startupRuntimeFinished = false
            activeSpecialPermStep = null
            viewModel.ensureBackgroundServiceRunning(false)
            return@LaunchedEffect
        }

        viewModel.ensureBackgroundServiceRunning(true)

        if (!postSignInPermissionsStarted) {
            postSignInPermissionsStarted = true
            val justUpdated = com.example.data.remote.AppUpdateChecker.consumeJustUpdatedMessage(context)
            if (justUpdated != null) {
                BackgroundPermissionHelper.markAllSpecialPromptsHandled(context)
            }
            val needNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            val needMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            val needContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
                PackageManager.PERMISSION_GRANTED
            val needPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) !=
                PackageManager.PERMISSION_GRANTED

            when {
                needNotif -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                needMic -> startupMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                needContacts -> startupContactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                else -> {
                    viewModel.syncPhoneContacts(silent = true)
                    if (needPhone) {
                        startupCallPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                    } else {
                        startupRuntimeFinished = true
                        showNextSpecialPermissionStep()
                    }
                }
            }
        }

        delay(2500L)
        viewModel.syncActiveAccountBalanceOnLaunch()
    }

    // Drain non-critical status messages silently, while showing a compact bottom popup for update checks.
    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { }
    }
    LaunchedEffect(Unit) {
        viewModel.updateCheckPopupEvent.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = androidx.compose.material3.SnackbarDuration.Short
            )
        }
    }

    // Back gesture closes an open navigation drawer first, then returns secondary tabs to Recents
    BackHandler(enabled = drawerState.isOpen && !isCallVisible && !settingsOpen) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = selectedTab != MainTab.RECENTS && !isCallVisible && !settingsOpen && !drawerState.isOpen) {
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
    val exitingToBackground = callPhase == CallPhase.IDLE && returnToBackgroundAfterCall && sawActiveCall

    // SplashActivity already showed and dismissed the wave + logo together as one unit;
    // render a clean neutral surface (never a bare wave background) if Room takes an extra frame.
    val initialDataReady = accountsLoaded && (accounts.isEmpty() || recentsLoaded)
    if (!initialDataReady && !isCallVisible && !launchedForIncoming) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }

    // First-run gate: require SIP account sign-in before entering the app or requesting permissions
    if (accountsLoaded && accounts.isEmpty() && !isCallVisible && !launchedForIncoming) {
        SipSignInScreen(
            defaultCurrency = preferences.currencySymbol,
            onSignIn = { label, username, domain, port, password, transport, codec, currency, portalUrl ->
                viewModel.saveSipAccount(
                    existingId = 0L,
                    label = label,
                    username = username,
                    domain = domain,
                    port = port,
                    password = password,
                    transport = transport,
                    codec = codec,
                    balance = 0.0,
                    ratePerMinute = 0.0,
                    currencySymbol = currency,
                    setActive = true,
                    portalUrl = portalUrl,
                    autoRegister = true
                )
            }
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) &&
            !isCallVisible && !showIncomingInstant && !exitingToBackground,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                drawerContentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_nxtsip_icon),
                        contentDescription = stringResource(R.string.cd_brand_logo),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "NxtSip",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Settings") },
                    selected = settingsOpen,
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        settingsInitialRoute = SettingsSubRoute.MAIN
                        settingsOpen = true
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Profile & SIP Account") },
                    selected = !settingsOpen && selectedTab == MainTab.BALANCES,
                    icon = { Icon(Icons.Filled.Person, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        settingsOpen = false
                        viewModel.selectTab(MainTab.BALANCES)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text("My Calling Card") },
                    selected = false,
                    icon = { Icon(Icons.Filled.Style, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        callingCardTarget = Triple(
                            CallingCardCodec.MY_CARD_KEY,
                            "My Calling Card",
                            activeAccount?.label?.ifBlank { "My Card" } ?: "My Card"
                        )
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text(if (isDefaultDialer) "Default phone app (Active)" else "Set as default phone app") },
                    selected = false,
                    icon = { Icon(Icons.Filled.PhoneInTalk, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        BackgroundPermissionHelper.createDefaultDialerIntent(context)?.let { intent ->
                            runCatching { defaultDialerLauncher.launch(intent) }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Call analytics") },
                    selected = false,
                    icon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        showAnalyticsSheet = true
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text(if (preferences.themeMode == ThemeMode.DARK) "Light theme" else "Dark theme") },
                    selected = false,
                    icon = {
                        Icon(
                            if (preferences.themeMode == ThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        scope.launch { drawerState.close() }
                        viewModel.toggleQuickTheme()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Clear call history") },
                    selected = false,
                    icon = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        showClearHistoryDialog = true
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.help_feedback_title)) },
                    selected = false,
                    icon = { Icon(Icons.Outlined.HelpOutline, contentDescription = null) },
                    onClick = {
                        scope.launch { drawerState.close() }
                        showHelpFeedbackDialog = true
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .testTag("drawer_help_feedback_item")
                )
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            if (!showIncomingInstant && !exitingToBackground) {
                AnimatedContent(
                    targetState = settingsOpen && !isCallVisible,
                    transitionSpec = {
                        if (targetState) {
                            (fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                                fadeOut(tween(130, easing = FastOutSlowInEasing))
                        } else {
                            fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                (fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 8 })
                        } using SizeTransform(clip = false)
                    },
                    label = "settings_screen_transition"
                ) { isSettingsActive ->
                    if (isSettingsActive) {
                        val allContacts by viewModel.contacts.collectAsStateWithLifecycle()
                        val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
                        val remoteCdrRows by viewModel.remoteCdrRows.collectAsStateWithLifecycle()
                        val syncingBalanceIds by viewModel.syncingBalanceIds.collectAsStateWithLifecycle()
                        val serviceStatus by viewModel.serviceStatus.collectAsStateWithLifecycle()
                        val sipTraceLog by viewModel.sipTraceLog.collectAsStateWithLifecycle()
                        val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
                        val updateCheckStatusText by viewModel.updateCheckStatusText.collectAsStateWithLifecycle()
                        val playingStatusPrompt by viewModel.playingStatusPrompt.collectAsStateWithLifecycle()

                        SettingsScreen(
                            preferences = preferences,
                            accounts = accounts,
                            contacts = allContacts,
                            callLogs = allCallLogs,
                            remoteCdrRows = remoteCdrRows,
                            snackbarHostState = snackbarHostState,
                            initialSubRoute = settingsInitialRoute,
                            hasDisplayOverAppsPermission = hasDisplayOverAppsPermission,
                            hasFullScreenIntentPermission = hasFullScreenIntentPermission,
                            hasNotificationPermission = hasNotificationPermission,
                            hasContactsPermission = hasContactsPermission,
                            hasMicPermission = hasMicPermission,
                            hasPhonePermission = hasPhonePermission,
                            isBatteryUnrestricted = isBatteryUnrestricted,
                            hasOpenedBatterySettings = hasOpenedBatterySettings,
                            isDefaultDialer = isDefaultDialer,
                            serviceStatus = serviceStatus,
                            sipTraceLog = sipTraceLog,
                            isCheckingUpdate = isCheckingUpdate,
                            updateCheckStatusText = updateCheckStatusText,
                            syncingBalanceIds = syncingBalanceIds,
                            playingStatusPrompt = playingStatusPrompt,
                            onNavigateBack = { settingsOpen = false },
                            onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
                            onRequestDefaultDialer = {
                                BackgroundPermissionHelper.createDefaultDialerIntent(context)?.let { intent ->
                                    runCatching { defaultDialerLauncher.launch(intent) }
                                }
                            },
                            onRequestDisplayOverAppsPermission = {
                                BackgroundPermissionHelper.openDisplayOverAppsSettings(context)
                            },
                            onRequestFullScreenIntentPermission = {
                                BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                            },
                            onOpenBatterySettings = {
                                BackgroundPermissionHelper.markBatterySettingsOpened(context)
                                hasOpenedBatterySettings = true
                                BackgroundPermissionHelper.openBatteryOptimizationSettings(context)
                            },
                            onRequestNotificationPermission = {
                                if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    standaloneNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    BackgroundPermissionHelper.openAppNotificationSettings(context)
                                }
                            },
                            onRequestContactsPermission = {
                                if (hasContactsPermission) {
                                    BackgroundPermissionHelper.openAppDetailsSettings(context)
                                } else {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            },
                            onRequestMicPermission = {
                                if (hasMicPermission) {
                                    BackgroundPermissionHelper.openAppDetailsSettings(context)
                                } else {
                                    standaloneMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onRequestPhonePermission = {
                                if (hasPhonePermission) {
                                    BackgroundPermissionHelper.openAppDetailsSettings(context)
                                } else {
                                    standalonePhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                                }
                            },
                            onReconnectSip = viewModel::forceReconnectSip,
                            onSyncCdr = { viewModel.syncCdrFromAmarIp() },
                            onCdrRowClick = { rec ->
                                val user = activeAccount?.username.orEmpty()
                                val numToCall = if (rec.caller == user && rec.callee != "—") rec.callee else rec.caller
                                if (numToCall.isNotBlank() && numToCall != "—") {
                                    initiateSipCall(numToCall, null)
                                }
                            },
                            onCurrencyChange = viewModel::setCurrency,
                            onCodecChange = viewModel::setDefaultCodec,
                            onDtmfToggle = viewModel::setDtmfTonesEnabled,
                            onAutoRecordToggle = viewModel::setAutoRecordCalls,
                            onLowData2gToggle = viewModel::setLowData2gMode,
                            onThemeModeChange = viewModel::setThemeMode,
                            onCallerIdToggle = viewModel::setCallerIdEnabled,
                            onSpamProtectionToggle = viewModel::setSpamProtectionEnabled,
                            onVibrateOnRingToggle = viewModel::setVibrateOnRing,
                            onVibrateOnNotificationsToggle = viewModel::setVibrateOnNotifications,
                            onHapticDialpadToggle = viewModel::setHapticDialpad,
                            onAssistedDialingToggle = viewModel::setAssistedDialingEnabled,
                            onCountryCodeChange = viewModel::setDefaultCountryCode,
                            onVoicemailNumberChange = viewModel::setVoicemailNumber,
                            onLastNameFirstToggle = viewModel::setLastNameFirst,
                            onSortByLastNameToggle = viewModel::setSortByLastName,
                            onIncomingCallGestureChange = viewModel::setIncomingCallGesture,
                            onCustomRingtoneChange = viewModel::setCustomRingtone,
                            onNotificationSoundChange = viewModel::setNotificationSound,
                            onTtyModeChange = viewModel::setTtyMode,
                            onHearingAidsToggle = viewModel::setHearingAidsEnabled,
                            onRttToggle = viewModel::setRttEnabled,
                            onNoiseReductionToggle = viewModel::setNoiseReductionEnabled,
                            onFlipToSilenceToggle = viewModel::setFlipToSilenceEnabled,
                            onContactRingtoneChange = viewModel::setContactRingtone,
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
                            onSwitchedOffModeToggle = viewModel::setSwitchedOffMode,
                            onCallWaitingToggle = viewModel::setCallWaitingEnabled,
                            onCallStatusVoicePromptsToggle = viewModel::setCallStatusVoicePromptsEnabled,
                            onToggleStatusPromptPreview = viewModel::toggleStatusPromptPreview,
                            onOpenCallingCardSheet = { key, title, defName ->
                                callingCardTarget = Triple(key, title, defName)
                            },
                            onSaveCallingCard = viewModel::saveCallingCard,
                            onDeleteCallingCard = viewModel::deleteCallingCard,
                            onAskCallingAccountEveryTimeChange = viewModel::setAskCallingAccountEveryTime,
                            onLanguageSelected = { code ->
                                viewModel.setAppLanguage(code)
                                com.example.data.local.LocaleHelper.applyLanguage(context as? Activity, code)
                            },
                            onCodecPriorityModeChange = viewModel::setCodecPriorityMode,
                            onCodecOrderChange = viewModel::setCodecOrder,
                            onEchoCancellationToggle = viewModel::setEchoCancellationEnabled,
                            onAutoGainControlToggle = viewModel::setAutoGainControlEnabled,
                            onPacketCycleChange = viewModel::setPacketCycleMs,
                            onDtmfModeChange = viewModel::setDtmfMode,
                            onSetDefaultAccount = viewModel::setActiveAccount,
                            onConnectAccount = viewModel::connectAccount,
                            onDisconnectAccount = viewModel::disconnectAccount,
                            onPingAccount = viewModel::pingAccount,
                            onSyncBalance = { viewModel.syncBalanceFromAmarIp(it, silent = false) },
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
                            onDeleteAccount = viewModel::deleteAccount,
                            onLogout = {
                                viewModel.logoutActiveAccount()
                                settingsOpen = false
                            },
                            onOpenExternalUrl = ::openExternalUrl,
                            onNotify = viewModel::emitMessage
                        )
                    } else {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail && !isCallVisible) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp,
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
                                        selectedIconColor = if (MaterialTheme.colorScheme.background.red > 0.5f) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        indicatorColor = if (MaterialTheme.colorScheme.background.red > 0.5f) com.example.ui.theme.LightCharcoalAccent else MaterialTheme.colorScheme.primaryContainer,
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                                        selectedIconColor = if (MaterialTheme.colorScheme.background.red > 0.5f) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        indicatorColor = if (MaterialTheme.colorScheme.background.red > 0.5f) com.example.ui.theme.LightCharcoalAccent else MaterialTheme.colorScheme.primaryContainer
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
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    val forward = targetState.navIndex() >= initialState.navIndex()
                                    val enterOffset = { fullWidth: Int -> if (forward) fullWidth / 12 else -fullWidth / 12 }
                                    val exitOffset = { fullWidth: Int -> if (forward) -fullWidth / 16 else fullWidth / 16 }
                                    (fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)) +
                                        slideInHorizontally(
                                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                            initialOffsetX = enterOffset
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing)) +
                                            slideOutHorizontally(
                                                animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
                                                targetOffsetX = exitOffset
                                            )) using SizeTransform(clip = false)
                                },
                                label = "main_tab_transition"
                            ) { tab ->
                                when (tab) {
                                    MainTab.RECENTS -> RecentsTabContent(
                                        viewModel = viewModel,
                                        themeMode = preferences.themeMode,
                                        listState = recentsListState,
                                        onCallClick = ::initiateSipCall,
                                        onLogClick = { selectedCallDetail = it },
                                        onAvatarClick = { row ->
                                            val matched = viewModel.contacts.value.firstOrNull { c ->
                                                PreferencesRepository.matchesNumber(row.log.phoneNumber, setOf(c.phoneNumber))
                                            }
                                            if (matched != null) {
                                                selectedContactId = matched.id
                                            } else {
                                                selectedCallDetail = row
                                            }
                                        },
                                        onContactClick = { contact -> selectedContactId = contact.id },
                                        onCopyNumber = { num ->
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Phone number", num))
                                            viewModel.emitMessage("Copied $num")
                                        },
                                        onEditNumberBeforeCall = { num ->
                                            viewModel.editNumberBeforeCall(num)
                                        },
                                        onOpenAnalytics = { showAnalyticsSheet = true },
                                        onOpenDrawer = { scope.launch { drawerState.open() } },
                                        onAddContactClick = { phone, name -> newContactPrefill = phone to name },
                                        onBlockOrReportClick = { phone ->
                                            viewModel.markSpam(phone, true)
                                            viewModel.blockNumber(phone)
                                        }
                                    )

                                    MainTab.CONTACTS -> ContactsTabContent(
                                        viewModel = viewModel,
                                        hasContactsPermission = hasContactsPermission,
                                        listState = contactsListState,
                                        onCallClick = ::initiateSipCall,
                                        onContactClick = { contact -> selectedContactId = contact.id },
                                        onRequestContactsPermission = {
                                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        },
                                        onOpenDrawer = { scope.launch { drawerState.open() } },
                                        onOpenNewContact = { newContactPrefill = "" to "" }
                                    )

                                    MainTab.DIALPAD -> DialpadTabContent(
                                        viewModel = viewModel,
                                        accounts = accounts,
                                        availableSims = availableSims,
                                        voicemailNumber = preferences.voicemailNumber,
                                        speedDialMap = preferences.speedDialMap,
                                        hapticEnabled = preferences.hapticDialpad,
                                        onSipCall = { number, name ->
                                            if (number.isBlank()) {
                                                val lastNumber = viewModel.callLogs.value.firstOrNull()?.phoneNumber.orEmpty()
                                                if (lastNumber.isNotBlank()) {
                                                    viewModel.setDialedNumber(lastNumber)
                                                } else {
                                                    viewModel.emitMessage("Enter a number to call")
                                                }
                                            } else if (accounts.isEmpty()) {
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
                                        missedCallReminderMinutes = preferences.missedCallReminderMinutes,
                                        onCdrRowClick = { rec ->
                                            val user = activeAccount?.username.orEmpty()
                                            val numToCall = if (rec.caller == user && rec.callee != "—") rec.callee else rec.caller
                                            if (numToCall.isNotBlank() && numToCall != "—") {
                                                initiateSipCall(numToCall, null)
                                            }
                                        },
                                        onOpenExternalUrl = ::openExternalUrl,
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
                                        onOpenSettings = {
                                            settingsInitialRoute = SettingsSubRoute.MAIN
                                            settingsOpen = true
                                        }
                                    )
                                }
                            }
                        }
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
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear call history?") },
            text = { Text("This will remove all saved call records from NxtSip.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        viewModel.clearAllCallLogs()
                    }
                ) {
                    Text(stringResource(R.string.action_clear_all), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showHelpFeedbackDialog) {
        HelpFeedbackDialog(
            onDismiss = { showHelpFeedbackDialog = false },
            onOpenHelpInbox = {
                showHelpFeedbackDialog = false
                openExternalUrl("https://t.me/mdraihan_1490")
            },
            onOpenFeedbackGroup = {
                showHelpFeedbackDialog = false
                openExternalUrl("https://t.me/dailsipapp")
            }
        )
    }

    newContactPrefill?.let { (prefillPhone, prefillName) ->
        NewContactSheet(
            prefillPhone = prefillPhone,
            prefillName = prefillName,
            onDismiss = { newContactPrefill = null },
            onSave = { name, phone, isFav, card, savedToLabel ->
                viewModel.addOrUpdateContact(name, phone, isFav)
                if (card != null) {
                    viewModel.saveCallingCard(card)
                }
                viewModel.emitMessage("Saved $name to $savedToLabel")
            },
            onNotify = viewModel::emitMessage
        )
    }

    callingCardTarget?.let { (key, title, defaultName) ->
        val existing = preferences.callingCards[CallingCardCodec.normalizeCardKey(key)]
        CallingCardSheet(
            cardKey = key,
            title = title,
            defaultDisplayName = defaultName,
            existingCard = existing,
            onDismiss = { callingCardTarget = null },
            onSave = { card -> viewModel.saveCallingCard(card) },
            onDelete = { viewModel.deleteCallingCard(key) }
        )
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

    selectedCallDetail?.let { row ->
        CallDetailSheetHost(
            log = row.log,
            groupedIds = row.groupedIds,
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
            onOpenSmsComposer = ::openSmsComposer,
            onEditCallingCard = { contact ->
                selectedContactId = null
                callingCardTarget = Triple(contact.phoneNumber, "Calling Card", contact.name)
            }
        )
    }

    // Invisible Chromium WebView sync runs while provider portal requires JS/AJAX execution (balance + call rate + Recent CDR)
    webFallbackAccount?.let { acc ->
        if (acc.effectivePortalUrl.isNotBlank()) {
            HiddenAmarIpWebSync(
                portalUrl = acc.effectivePortalUrl,
                username = acc.username,
                password = acc.password,
                onBalanceFound = { balance, raw, cdrRows, detectedRate, detectedCurrency ->
                    viewModel.onWebBalanceFound(acc, balance, raw, cdrRows, detectedRate, detectedCurrency)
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
                com.example.data.remote.AppUpdateChecker.openUpdateDownloadInBrowser(
                    context = context,
                    url = update.downloadUrl
                )
            },
            onLater = { viewModel.dismissOptionalUpdate() },
            onExitApp = {
                (context as? Activity)?.finishAffinity()
            }
        )
    }

    pendingAccountPickerCall?.let { (number, name) ->
        AlertDialog(
            onDismissRequest = { pendingAccountPickerCall = null },
            title = { Text(stringResource(R.string.settings_calling_account)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { acc ->
                        Surface(
                            onClick = {
                                pendingAccountPickerCall = null
                                viewModel.placeSipCallWithAccount(
                                    account = acc,
                                    phoneNumber = number,
                                    displayName = name,
                                    hasMicPermission = true
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    text = acc.username.ifBlank { acc.label },
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Ext ${acc.username.ifBlank { acc.label }} · ${acc.domain}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingAccountPickerCall = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (availableUpdate?.isMandatory != true && callPhase == CallPhase.IDLE) {
        when (activeSpecialPermStep) {
            SpecialPermStep.DISPLAY_OVER_APPS -> SinglePermissionPromptDialog(
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.perm_display_over_apps_prompt_title),
                subtitle = stringResource(R.string.perm_display_over_apps_prompt_sub),
                onAllow = {
                    activeSpecialPermStep = null
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.DISPLAY_OVER_APPS
                    BackgroundPermissionHelper.markDisplayOverAppsPromptHandled(context)
                    BackgroundPermissionHelper.openDisplayOverAppsSettings(context)
                },
                onDeny = {
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.DISPLAY_OVER_APPS
                    BackgroundPermissionHelper.markDisplayOverAppsPromptHandled(context)
                    showNextSpecialPermissionStep()
                }
            )
            SpecialPermStep.FULL_SCREEN -> SinglePermissionPromptDialog(
                icon = Icons.Filled.Fullscreen,
                title = "Allow full-screen call alerts?",
                subtitle = "Lets incoming calls wake your lock screen with Answer & Decline.",
                onAllow = {
                    activeSpecialPermStep = null
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.FULL_SCREEN
                    BackgroundPermissionHelper.markFullScreenPromptHandled(context)
                    BackgroundPermissionHelper.openFullScreenIntentSettings(context)
                },
                onDeny = {
                    dismissedSpecialSteps = dismissedSpecialSteps + SpecialPermStep.FULL_SCREEN
                    BackgroundPermissionHelper.markFullScreenPromptHandled(context)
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
    listState: LazyListState,
    onCallClick: (String, String?) -> Unit,
    onLogClick: (CallLogRowUi) -> Unit,
    onAvatarClick: (CallLogRowUi) -> Unit,
    onContactClick: (ContactEntity) -> Unit,
    onCopyNumber: (String) -> Unit,
    onEditNumberBeforeCall: (String) -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenDrawer: () -> Unit,
    onAddContactClick: (String, String) -> Unit,
    onBlockOrReportClick: (String) -> Unit
) {
    val recentsItems by viewModel.recentsListItems.collectAsStateWithLifecycle()
    val recentsLoaded by viewModel.recentsLoaded.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val historySearch by viewModel.historySearch.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()

    RecentsScreen(
        items = recentsItems,
        favorites = favorites,
        searchQuery = historySearch,
        activeFilter = historyFilter,
        themeMode = themeMode,
        isLoading = !recentsLoaded,
        listState = listState,
        onSearchChange = viewModel::setHistorySearch,
        onFilterChange = viewModel::setHistoryFilter,
        onClearAll = viewModel::clearAllCallLogs,
        onDeleteLogs = viewModel::deleteCallLogs,
        onCallClick = onCallClick,
        onLogClick = onLogClick,
        onAvatarClick = onAvatarClick,
        onContactClick = onContactClick,
        onCopyNumber = onCopyNumber,
        onEditNumberBeforeCall = onEditNumberBeforeCall,
        onOpenAnalytics = onOpenAnalytics,
        onToggleTheme = viewModel::toggleQuickTheme,
        onOpenDialpad = { viewModel.selectTab(MainTab.DIALPAD) },
        onOpenDrawer = onOpenDrawer,
        onAddContactClick = onAddContactClick,
        onBlockOrReportClick = onBlockOrReportClick,
        onClearMissedAlerts = viewModel::clearMissedCallNotifications
    )
}

@Composable
private fun ContactsTabContent(
    viewModel: DialLinkViewModel,
    hasContactsPermission: Boolean,
    listState: LazyListState,
    onCallClick: (String, String?) -> Unit,
    onContactClick: (ContactEntity) -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenNewContact: () -> Unit
) {
    val listStateModel by viewModel.contactsListState.collectAsStateWithLifecycle()
    val contactsSearch by viewModel.contactsSearch.collectAsStateWithLifecycle()
    val permissionPromptDismissed by viewModel.isContactsPermissionPromptDismissed.collectAsStateWithLifecycle()

    ContactsScreen(
        listStateModel = listStateModel,
        searchQuery = contactsSearch,
        hasContactsPermission = hasContactsPermission,
        showPermissionBanner = !permissionPromptDismissed,
        listState = listState,
        onSearchChange = viewModel::setContactsSearch,
        onCallClick = onCallClick,
        onContactClick = onContactClick,
        onRequestContactsPermission = onRequestContactsPermission,
        onSyncContacts = viewModel::syncPhoneContacts,
        onOpenDrawer = onOpenDrawer,
        onOpenNewContact = onOpenNewContact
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
            viewModel.emitMessage("Speed dial #$digit unassigned")
        }
    )
}

@Composable
private fun BalancesTabContent(
    viewModel: DialLinkViewModel,
    accounts: List<SipAccountEntity>,
    missedCallReminderMinutes: Int,
    onCdrRowClick: (com.example.ui.components.CdrRecord) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (SipAccountEntity) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val syncingBalanceIds by viewModel.syncingBalanceIds.collectAsStateWithLifecycle()
    val balanceSyncNotes by viewModel.balanceSyncNotes.collectAsStateWithLifecycle()
    val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val remoteCdrRows by viewModel.remoteCdrRows.collectAsStateWithLifecycle()

    BalancesScreen(
        accounts = accounts,
        syncingBalanceIds = syncingBalanceIds,
        balanceSyncNotes = balanceSyncNotes,
        callLogs = allCallLogs,
        remoteCdrRows = remoteCdrRows,
        missedCallReminderMinutes = missedCallReminderMinutes,
        onSyncCdr = { viewModel.syncCdrFromAmarIp() },
        onCdrRowClick = onCdrRowClick,
        onMissedReminderMinutesChange = viewModel::setMissedCallReminderMinutes,
        onOpenExternalUrl = onOpenExternalUrl,
        onRecharge = { acc ->
            val url = acc.rechargeUrl
            if (url.isNotBlank()) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        },
        onAddAccount = onAddAccount,
        onEditAccount = onEditAccount,
        onSetActive = viewModel::setActiveAccount,
        onRegister = viewModel::registerAccount,
        onSyncBalance = { viewModel.syncBalanceFromAmarIp(it, silent = false) },
        onPing = viewModel::pingAccount,
        onTopUp = viewModel::topUpAccount,
        onDeleteAccount = viewModel::deleteAccount,
        onOpenSettings = onOpenSettings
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
        val matchedCard = remember(activeCall.phoneNumber, preferences.callingCards) {
            preferences.callingCards[CallingCardCodec.normalizeCardKey(activeCall.phoneNumber)]
        }
        val isDarkTheme = when (preferences.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        IncomingCallScreen(
            callState = activeCall,
            quickResponses = preferences.quickResponses,
            callingCard = matchedCard,
            incomingCallGesture = preferences.incomingCallGesture,
            isDarkTheme = isDarkTheme,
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
            rttEnabled = preferences.rttEnabled,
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
    groupedIds: List<Long>,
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
            viewModel.deleteCallLogs(groupedIds.ifEmpty { listOf(log.id) })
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
    onOpenSmsComposer: (String, String) -> Unit,
    onEditCallingCard: (ContactEntity) -> Unit
) {
    val allContacts by viewModel.contacts.collectAsStateWithLifecycle()
    val allCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val contact = remember(contactId, allContacts) {
        allContacts.firstOrNull { it.id == contactId }
    } ?: return
    val isBlocked = remember(blockedNumbers, contact.phoneNumber) {
        PreferencesRepository.matchesNumber(contact.phoneNumber, blockedNumbers)
    }
    val recentLogs = remember(allCallLogs, contact.phoneNumber) {
        allCallLogs.filter { PreferencesRepository.matchesNumber(it.phoneNumber, setOf(contact.phoneNumber)) }
    }
    ContactDetailSheet(
        contact = contact,
        isBlocked = isBlocked,
        recentLogs = recentLogs,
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
        },
        onEditCallingCard = { onEditCallingCard(contact) }
    )
}

@Composable
private fun HelpFeedbackDialog(
    onDismiss: () -> Unit,
    onOpenHelpInbox: () -> Unit,
    onOpenFeedbackGroup: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.help_feedback_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.help_feedback_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TelegramLinkOptionCard(
                    title = stringResource(R.string.help_telegram_title),
                    subtitle = stringResource(R.string.help_telegram_subtitle),
                    icon = Icons.AutoMirrored.Filled.Send,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    testTag = "help_telegram_inbox_button",
                    onClick = onOpenHelpInbox
                )
                TelegramLinkOptionCard(
                    title = stringResource(R.string.feedback_telegram_title),
                    subtitle = stringResource(R.string.feedback_telegram_subtitle),
                    icon = Icons.Filled.Forum,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    testTag = "feedback_telegram_group_button",
                    onClick = onOpenFeedbackGroup
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("help_feedback_close_button")
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun TelegramLinkOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(containerColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

