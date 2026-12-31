package com.example.sip

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PowerManager
import com.example.MainActivity
import com.example.data.DialLinkRepository
import com.example.data.local.AppPreferences
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.CallTransportType
import com.example.data.local.CallingCardCodec
import com.example.data.local.DialLinkDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateInfo
import com.example.data.remote.CallerInfoLookup
import com.example.data.remote.UpdateCheckResult
import com.example.viewmodel.ActiveCallState
import com.example.viewmodel.CallPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide singleton managing SIP registration, NAT keepalives, incoming INVITE/BYE/CANCEL/OPTIONS
 * listening, active RTP audio calls, notifications, and waking the screen via full-screen call alerts.
 * Lives outside ViewModel so incoming calls & reliable hangup work even when the app is in background.
 */
class SipCallManager private constructor(private val appContext: Context) {
    companion object {
        @Volatile
        private var INSTANCE: SipCallManager? = null
        private val CALLER_SIP_URI_REGEX = Regex("(?:sip|tel):([^@;>\\s]+)", RegexOption.IGNORE_CASE)
        private val HEADER_TAG_REGEX = Regex("tag=([^;\\s>]+)", RegexOption.IGNORE_CASE)
        private val BRANCH_PARAM_REGEX = Regex("branch=([^;\\s>]+)", RegexOption.IGNORE_CASE)
        private const val FOREGROUND_UPDATE_CHECK_THROTTLE_MS = 30_000L // Immediate check on app open (30s debounce)
        private const val AUTO_UPDATE_CHECK_INTERVAL_MS = 2 * 60_000L   // Background heartbeat check every 2 min
        private const val IDLE_UPDATE_POLL_INTERVAL_MS = 2 * 60_000L    // Idle foreground service poll every 2 min

        fun getInstance(context: Context): SipCallManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SipCallManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao = DialLinkDatabase.getInstance(appContext).dialLinkDao()
    val repository = DialLinkRepository(dao)
    val prefsRepo = PreferencesRepository(appContext)
    val sipEngine = SipEngine()
    val rtpSession = RtpAudioSession(appContext)
    val tonePlayer = PhoneTonePlayer(appContext)
    val notificationHelper = CallNotificationHelper(appContext)
    val callerAnnouncer = CallerAnnouncer(appContext)
    val flashHelper = FlashAlertHelper(appContext)
    private val flipToSilenceDetector = FlipToSilenceDetector(appContext)

    private fun resolveIncomingRingtoneUri(prefs: AppPreferences, callerNumber: String): String? {
        val key = CallingCardCodec.normalizeCardKey(callerNumber)
        val perContact = prefs.contactRingtones[key]?.uri?.takeIf { it.isNotBlank() }
        return perContact ?: prefs.customRingtoneUri.takeIf { it.isNotBlank() }
    }

    private var activeDialog: SipCallDialog? = null
    @Volatile
    private var activeTelecomCall: android.telecom.Call? = null
    @Volatile
    private var activeTelecomService: android.telecom.InCallService? = null
    @Volatile
    private var pendingIncomingInvite: IncomingSipInvite? = null
    @Volatile
    private var waitingIncomingInvite: IncomingSipInvite? = null
    private val recentlyDeclinedIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val recentlyCancelledIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val recordedMissedCallIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile
    private var processingIncomingCallId: String? = null
    private var currentCallIsIncoming: Boolean = false
    private val cancelRequested = AtomicBoolean(false)

    private val CANCEL_TX_TTL_MS = 35_000L

    private fun normalizeCallId(raw: String?): String =
        raw?.trim()?.trim('<', '>', '"')?.lowercase().orEmpty()

    private fun extractViaBranch(viaHeader: String?): String =
        BRANCH_PARAM_REGEX.find(viaHeader.orEmpty())?.groupValues?.get(1)?.trim()?.lowercase().orEmpty()

    private fun extractCseqNumber(cseqHeader: String?): String =
        cseqHeader?.trim()?.substringBefore(' ')?.filter { it.isDigit() }.orEmpty()

    /**
     * Exact RFC 3261 transaction key so retransmits of a declined/cancelled INVITE are suppressed,
     * while a brand-new callback reusing the same Call-ID (new Via branch / From-tag / CSeq) rings!
     */
    private fun inviteTxKey(invite: IncomingSipInvite): String {
        val normId = normalizeCallId(invite.callId)
        val branch = extractViaBranch(invite.viaHeader)
        val fromTag = invite.fromTag.trim().lowercase().ifEmpty { extractTag(invite.fromHeader).lowercase() }
        val cseqNum = extractCseqNumber(invite.cseqHeader)
        return "$normId|$branch|$fromTag|$cseqNum"
    }

    private fun markRecentId(map: java.util.concurrent.ConcurrentHashMap<String, Long>, key: String?) {
        val norm = normalizeCallId(key)
        if (norm.isEmpty()) return
        val now = System.currentTimeMillis()
        if (map.size > 64) {
            map.entries.removeIf { now - it.value > CANCEL_TX_TTL_MS }
        }
        map[norm] = now
    }

    /** Returns true the FIRST time this INVITE transaction is logged as missed, false for duplicates. */
    private fun markMissedLoggedOnce(callId: String?): Boolean {
        val norm = normalizeCallId(callId)
        if (norm.isEmpty()) return true
        val now = System.currentTimeMillis()
        if (recordedMissedCallIds.size > 64) {
            recordedMissedCallIds.entries.removeIf { now - it.value > CANCEL_TX_TTL_MS }
        }
        return recordedMissedCallIds.putIfAbsent(norm, now) == null
    }

    private fun isRecentId(
        map: java.util.concurrent.ConcurrentHashMap<String, Long>,
        key: String?,
        ttlMs: Long = CANCEL_TX_TTL_MS
    ): Boolean {
        val norm = normalizeCallId(key)
        if (norm.isEmpty()) return false
        val at = map[norm] ?: return false
        return if (System.currentTimeMillis() - at < ttlMs) {
            true
        } else {
            map.remove(norm)
            false
        }
    }

    private var callTimerJob: Job? = null
    private var activeInviteJob: Job? = null
    private var incomingTimeoutJob: Job? = null
    private var waitingTimeoutJob: Job? = null
    private var incomingKeepAliveJob: Job? = null
    private var autoAnswerJob: Job? = null
    private var endingAutoCloseJob: Job? = null
    private var missedReminderJob: Job? = null
    private var keepAliveJob: Job? = null
    private var incomingListenJob: Job? = null
    private var updateCheckJob: Job? = null
    private var pushWakeTimeoutJob: Job? = null
    @Volatile
    private var activePushWakeCallId: String? = null
    @Volatile
    private var pushWakeAnswerRequested: Boolean = false
    @Volatile
    private var answeringCallId: String? = null
    @Volatile
    private var ringingCallId: String? = null
    @Volatile
    private var missedStreakCount: Int = 0
    @Volatile
    private var autoRedialAttempted: Boolean = false
    @Volatile
    private var lastSwappedCallId: String? = null
    @Volatile
    private var registeredAccount: SipAccountEntity? = null
    @Volatile
    private var cachedActiveAccount: SipAccountEntity? = null
    private var currentCallStartedAt: Long = 0L
    private val resolvedTransports = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val lastNegotiatedCodecs = java.util.concurrent.ConcurrentHashMap<Long, String>()

    private val _activeCall = MutableStateFlow(ActiveCallState())
    val activeCall: StateFlow<ActiveCallState> = _activeCall.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _updateCheckPopupEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val updateCheckPopupEvent: SharedFlow<String> = _updateCheckPopupEvent.asSharedFlow()

    private val _exitToBackgroundEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val exitToBackgroundEvents: SharedFlow<Unit> = _exitToBackgroundEvents.asSharedFlow()

    @Volatile
    private var incomingStartedInBackground: Boolean = false

    private val _serviceStatus = MutableStateFlow("Ready")
    val serviceStatus: StateFlow<String> = _serviceStatus.asStateFlow()

    private val _sipTraceLog = MutableStateFlow<List<String>>(emptyList())
    val sipTraceLog: StateFlow<List<String>> = _sipTraceLog.asStateFlow()

    val playingStatusPrompt: StateFlow<CallStatusPromptType?> = callerAnnouncer.playingStatusPrompt

    private var networkReconnectJob: Job? = null
    private var lastNetworkHandle: Long = -1L
    @Volatile private var isNetworkAvailable: Boolean = true
    @Volatile private var isCellularActive: Boolean = false
    @Volatile private var isLowBandwidthMode: Boolean = false
    @Volatile private var forceLowData2gMode: Boolean = false
    @Volatile private var isSwitchedOffMode: Boolean = false
    @Volatile private var networkTierLabel: String = ""
    @Volatile private var lastHeartbeatRegisterMs: Long = 0L

    private fun hasActiveOrPendingCall(): Boolean =
        pendingIncomingInvite != null ||
            processingIncomingCallId != null ||
            answeringCallId != null ||
            activeDialog != null ||
            activeTelecomCall != null

    init {
        refreshNetworkQuality()
        registerNetworkCallback()
        scope.launch {
            runCatching {
                val initial = prefsRepo.preferences.first()
                applyLowDataPreference(initial.lowData2gMode)
                isSwitchedOffMode = initial.switchedOffMode
                SipKeepAliveReceiver.setSwitchedOff(appContext, initial.switchedOffMode)
                if (isSwitchedOffMode) {
                    _serviceStatus.value = "Switched off • Offline mode"
                }
            }
        }
        sipEngine.onSipTrace = { line -> appendSipTrace(line) }
        sipEngine.onTransportDisconnected = {
            if (isNetworkAvailable && !isSwitchedOffMode && !hasActiveOrPendingCall()) {
                scheduleNetworkReregister("Socket dropped", delayMs = 300L)
            }
        }
        sipEngine.registerContactParamsProvider = { SipPushManager.buildRfc8599ContactParams(appContext) }
        SipPushManager.ensureLoaded(appContext)
        SipPushManager.refreshToken(appContext) { token -> onFcmTokenUpdated(token) }
        sipEngine.onInstantCallTermination = { rxCallId, method, fromHeader, toHeader ->
            val pending = pendingIncomingInvite
            val waiting = waitingIncomingInvite
            val normRx = normalizeCallId(rxCallId)
            val matchesPending = pending != null && matchesPendingInvite(
                pending, rxCallId, fromHeader, toHeader, isCancel = method == "CANCEL"
            )
            val matchesWaiting = waiting != null && matchesPendingInvite(
                waiting, rxCallId, fromHeader, toHeader, isCancel = method == "CANCEL"
            )
            val matchesProcessing = !processingIncomingCallId.isNullOrBlank() && processingIncomingCallId == normRx
            val matchesAnswering = !answeringCallId.isNullOrBlank() && answeringCallId == normRx
            val matchesRinging = !ringingCallId.isNullOrBlank() && ringingCallId == normRx
            val matchesActive = activeDialog?.let { normalizeCallId(it.callId) == normRx } == true
            if (rxCallId.isNotBlank()) {
                // Record exact CANCEL/BYE transaction so retransmits stop while future callbacks still ring
                if (pending != null && matchesPending) {
                    markRecentId(recentlyCancelledIds, inviteTxKey(pending))
                } else if (waiting != null && matchesWaiting) {
                    markRecentId(recentlyCancelledIds, inviteTxKey(waiting))
                }
                tonePlayer.cancelRingForCall(rxCallId)
                notificationHelper.cancelIncomingCallForId(rxCallId)
            }
            if (matchesPending || matchesProcessing || matchesAnswering || matchesRinging || matchesActive) {
                // Silence ALL ringing/vibration/flash/notification on millisecond 0 directly on arrival!
                if (pending != null && matchesPending) {
                    tonePlayer.cancelRingForCall(pending.callId)
                    notificationHelper.cancelIncomingCallForId(pending.callId)
                }
                tonePlayer.stopAllCallTones()
                flipToSilenceDetector.stop()
                callerAnnouncer.stop()
                flashHelper.stopFlashing()
                notificationHelper.cancelIncomingCallNotification()
                if (matchesActive) {
                    notificationHelper.cancelActiveCallNotification()
                }
                if (matchesPending || matchesProcessing || matchesAnswering || matchesRinging) {
                    if (pending != null && matchesPending) {
                        markRecentId(recentlyCancelledIds, inviteTxKey(pending))
                    }
                    incomingTimeoutJob?.cancel()
                    incomingTimeoutJob = null
                    incomingKeepAliveJob?.cancel()
                    incomingKeepAliveJob = null
                    autoAnswerJob?.cancel()
                    autoAnswerJob = null
                    answeringCallId = null
                    if (matchesRinging) {
                        ringingCallId = null
                    }
                }
                if (matchesPending && pending != null) {
                    scope.launch {
                        handleRemoteCancel(pending, reason = "$method (instant)")
                    }
                } else if (matchesActive) {
                    scope.launch {
                        handleRemoteHangup("Call Ended")
                    }
                } else if (matchesProcessing || matchesAnswering || matchesRinging) {
                    val exitBg = incomingStartedInBackground
                    incomingStartedInBackground = false
                    if (_activeCall.value.phase == CallPhase.INCOMING) {
                        endingAutoCloseJob?.cancel()
                        endingAutoCloseJob = null
                        _activeCall.value = ActiveCallState()
                        downgradeToStandbyOrStopService()
                        if (exitBg) {
                            _exitToBackgroundEvents.tryEmit(Unit)
                        }
                    }
                }
            } else if (matchesWaiting && waiting != null) {
                markRecentId(recentlyCancelledIds, rxCallId)
                notificationHelper.cancelCallWaitingNotification()
                scope.launch {
                    handleWaitingCancel(waiting, reason = "$method (instant)")
                }
            }
        }
    }

    private fun refreshNetworkQuality() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val activeNet = cm.activeNetwork
            val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
            if (activeNet == null || caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                isNetworkAvailable = false
                isCellularActive = false
                networkTierLabel = "Offline"
                return
            }
            isNetworkAvailable = true
            val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            isCellularActive = !isWifi
            val downKbps = caps.linkDownstreamBandwidthKbps
            val upKbps = caps.linkUpstreamBandwidthKbps
            val bandwidthIsSlow = (downKbps in 1..600) || (upKbps in 1..220)
            val autoLowBw = !isWifi && bandwidthIsSlow
            val nextLowBw = forceLowData2gMode || autoLowBw
            val nextLabel = when {
                isWifi && bandwidthIsSlow -> "Wi-Fi • Low"
                isWifi -> "Wi-Fi"
                autoLowBw -> "2G"
                else -> "Mobile"
            }
            val changed = nextLowBw != isLowBandwidthMode
            isLowBandwidthMode = nextLowBw
            networkTierLabel = nextLabel
            sipEngine.lowBandwidthMode = nextLowBw
            rtpSession.setWeakNetworkMode(nextLowBw)
            if (changed) {
                appendSipTrace(
                    "NET MODE -> $nextLabel (lowBw=$nextLowBw, forced=$forceLowData2gMode, ${downKbps}k/${upKbps}k)"
                )
            }
        }
    }

    fun applyLowDataPreference(force2g: Boolean) {
        forceLowData2gMode = force2g
        refreshNetworkQuality()
        if (isSwitchedOffMode) {
            _serviceStatus.value = "Switched off • Offline mode"
            return
        }
        val acc = registeredAccount
        if (acc != null && _serviceStatus.value.startsWith("Online")) {
            val modeTag = if (acc.transport.equals("AUTO", ignoreCase = true)) "Auto: ${acc.transport}" else acc.transport
            _serviceStatus.value = formatOnlineStatus(acc.label, modeTag)
        }
    }

    fun toggleStatusPromptPreview(type: CallStatusPromptType) {
        if (callerAnnouncer.playingStatusPrompt.value == type) {
            callerAnnouncer.stopStatusPrompt()
        } else {
            callerAnnouncer.playStatusPrompt(type, inCall = false)
        }
    }

    fun setSwitchedOffMode(enabled: Boolean) {
        isSwitchedOffMode = enabled
        SipKeepAliveReceiver.setSwitchedOff(appContext, enabled)
        scope.launch {
            prefsRepo.setSwitchedOffMode(enabled)
            if (enabled) {
                SipKeepAliveReceiver.cancelHeartbeat(appContext)
                if (!isCallInProgress()) {
                    stopCallForegroundService()
                }
                val acc = registeredAccount ?: repository.accounts.first().let { list ->
                    list.firstOrNull { it.isActive } ?: list.firstOrNull()
                }
                if (acc != null && !hasActiveOrPendingCall()) {
                    sipEngine.unregister(acc)
                    repository.updateRegistrationStatus(
                        accountId = acc.id,
                        status = SipRegistrationStatus.UNREGISTERED.name,
                        message = "Switched off • Offline mode"
                    )
                }
                _serviceStatus.value = "Switched off • Offline mode"
                _snackbarMessage.tryEmit("Switched off mode ON")
            } else {
                SipKeepAliveReceiver.scheduleNextHeartbeat(appContext)
                startStandbyForegroundService()
                _snackbarMessage.tryEmit("Switched off mode OFF — reconnecting…")
                ensureActiveAccountListening(forceReregister = true)
            }
        }
    }

    fun forceReconnectNow() {
        scope.launch {
            if (isSwitchedOffMode) {
                _serviceStatus.value = "Switched off • Offline mode"
                _snackbarMessage.tryEmit("Switched off mode is active — turn it off in Settings to go online")
                return@launch
            }
            refreshNetworkQuality()
            if (!isNetworkAvailable) {
                _serviceStatus.value = "Offline • Waiting for network…"
                _snackbarMessage.tryEmit("No internet connection — will reconnect automatically when online")
                return@launch
            }
            val phase = _activeCall.value.phase
            val hasLiveCall = hasActiveOrPendingCall()
            if (hasLiveCall && phase != CallPhase.IDLE && phase != CallPhase.ENDING && phase != CallPhase.FAILED) {
                withContext(Dispatchers.IO) { rtpSession.kickNatPunch() }
                _snackbarMessage.tryEmit("Call audio path refreshed")
                return@launch
            }
            appendSipTrace("MANUAL RECONNECT ($networkTierLabel)")
            sipEngine.markNeedsReconnect()
            val accounts = repository.accounts.first()
            val active = accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
            if (active == null) {
                _snackbarMessage.tryEmit("Add a SIP account first")
                return@launch
            }
            registerAccount(active, silent = false)
        }
    }

    private fun formatOnlineStatus(accountLabel: String, modeTag: String): String {
        val netSuffix = when {
            forceLowData2gMode -> " • 2G Saver"
            isLowBandwidthMode && networkTierLabel.isNotBlank() -> " • $networkTierLabel"
            networkTierLabel.isNotBlank() && networkTierLabel != "Offline" -> " • $networkTierLabel"
            else -> ""
        }
        return "Online • $accountLabel ($modeTag$netSuffix)"
    }

    private fun registerNetworkCallback() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = !isNetworkAvailable
                    refreshNetworkQuality()
                    // Seamless mid-call handover: immediately punch NAT on new Wi-Fi/Mobile route
                    if (rtpSession.isSessionRunning()) {
                        scope.launch(Dispatchers.IO) {
                            rtpSession.kickNatPunch(activeDialog?.remoteSdp?.codec ?: SipCodec.PCMA)
                        }
                        appendSipTrace("CALL HANDOVER -> NAT punch ($networkTierLabel)")
                    }
                    val handle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) network.networkHandle else network.hashCode().toLong()
                    if (wasOffline || (lastNetworkHandle != -1L && lastNetworkHandle != handle)) {
                        sipEngine.markNeedsReconnect()
                        scheduleNetworkReregister(
                            reason = if (wasOffline) "Back online" else "Network switched",
                            delayMs = if (wasOffline) 250L else 450L
                        )
                    } else if (lastNetworkHandle == -1L) {
                        lastNetworkHandle = handle
                    }
                    lastNetworkHandle = handle
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val prevCellular = isCellularActive
                    refreshNetworkQuality()
                    if (prevCellular != isCellularActive && isNetworkAvailable && !hasActiveOrPendingCall()) {
                        sipEngine.markNeedsReconnect()
                        scheduleNetworkReregister("Transport changed", delayMs = 450L)
                    }
                }

                override fun onLost(network: Network) {
                    val lostHandle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) network.networkHandle else network.hashCode().toLong()
                    refreshNetworkQuality()
                    if (!isNetworkAvailable) {
                        sipEngine.markNeedsReconnect()
                        _serviceStatus.value = "Offline • Waiting for network…"
                        appendSipTrace("NET LOST (waiting to reconnect)")
                    } else if (lastNetworkHandle == -1L || lostHandle == lastNetworkHandle) {
                        // Only rebind when the actual active network dropped — ignore background/secondary slices!
                        sipEngine.markNeedsReconnect()
                        lastNetworkHandle = -1L
                        scheduleNetworkReregister("Network changed", delayMs = 450L)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
            }
        }
    }

    private fun scheduleNetworkReregister(reason: String, delayMs: Long = 600L) {
        networkReconnectJob?.cancel()
        networkReconnectJob = scope.launch {
            delay(delayMs)
            if (isSwitchedOffMode) return@launch
            refreshNetworkQuality()
            if (!isNetworkAvailable) {
                _serviceStatus.value = "Offline • Waiting for network…"
                return@launch
            }
            val phase = _activeCall.value.phase
            val hasLiveCall = hasActiveOrPendingCall()
            if (!hasLiveCall && (phase == CallPhase.IDLE || phase == CallPhase.ENDING || phase == CallPhase.FAILED)) {
                appendSipTrace("NET REBIND ($reason • $networkTierLabel)")
                sipEngine.markNeedsReconnect()
                ensureActiveAccountListening(forceReregister = true)
            }
        }
    }

    fun isCallInProgress(): Boolean {
        val phase = _activeCall.value.phase
        return hasActiveOrPendingCall() || (phase != CallPhase.IDLE && phase != CallPhase.ENDING && phase != CallPhase.FAILED)
    }

    fun shouldRunBackgroundService(): Boolean =
        !isSwitchedOffMode && SipKeepAliveReceiver.hasSipAccount(appContext)

    /**
     * Called by SipKeepAliveReceiver on Doze-safe AlarmManager ticks so SIP registration & NAT
     * bindings stay fresh even across Doze sleep or aggressive OEM memory savers.
     */
    fun performBackgroundHeartbeat(onComplete: (() -> Unit)? = null) {
        scope.launch(Dispatchers.IO) {
            try {
                refreshNetworkQuality()
                if (isNetworkAvailable && (System.currentTimeMillis() - lastUpdateCheckMs) >= AUTO_UPDATE_CHECK_INTERVAL_MS) {
                    performBackgroundUpdateCheck(forceReleaseApiCheck = false)
                }
                val accounts = repository.accounts.first()
                val active = accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
                if (active == null) {
                    SipKeepAliveReceiver.setHasSipAccount(appContext, false)
                    SipKeepAliveReceiver.cancelHeartbeat(appContext)
                    return@launch
                }
                cachedActiveAccount = active
                SipKeepAliveReceiver.setHasSipAccount(appContext, true)
                val switchedOff = isSwitchedOffMode || prefsRepo.preferences.first().switchedOffMode
                isSwitchedOffMode = switchedOff
                SipKeepAliveReceiver.setSwitchedOff(appContext, switchedOff)
                if (switchedOff) {
                    SipKeepAliveReceiver.cancelHeartbeat(appContext)
                    _serviceStatus.value = "Switched off • Offline mode"
                    return@launch
                }
                if (!isNetworkAvailable) {
                    _serviceStatus.value = "Offline • Waiting for network…"
                    return@launch
                }
                val phase = _activeCall.value.phase
                val hasLiveCall = hasActiveOrPendingCall()
                if (hasLiveCall && phase != CallPhase.IDLE && phase != CallPhase.ENDING && phase != CallPhase.FAILED) {
                    return@launch
                }
                val reg = registeredAccount ?: active
                val now = System.currentTimeMillis()
                val refreshAgeMs = if (isLowBandwidthMode) 55_000L else 35_000L
                val needsFullReg = sipEngine.needsReconnect.get() ||
                    !_serviceStatus.value.startsWith("Online") ||
                    (now - lastHeartbeatRegisterMs) > refreshAgeMs ||
                    !sipEngine.isRecentlyRegistered(reg.id, maxAgeMs = refreshAgeMs)
                if (needsFullReg) {
                    appendSipTrace("HEARTBEAT re-REGISTER ($networkTierLabel)")
                    registerAccount(active, silent = true)
                } else {
                    val probe = sipEngine.probeNatBinding(reg)
                    if (!probe.reachable || probe.natBindingChanged) {
                        appendSipTrace(
                            if (probe.natBindingChanged) "HEARTBEAT NAT shift -> re-REGISTER"
                            else "HEARTBEAT FAIL -> re-REGISTER"
                        )
                        registerAccount(active, silent = true)
                    } else {
                        startBackgroundLoops(reg)
                    }
                }
            } finally {
                onComplete?.invoke()
            }
        }
    }

    private val traceTimeFmt = object : ThreadLocal<java.text.SimpleDateFormat>() {
        override fun initialValue(): java.text.SimpleDateFormat =
            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
    }

    private fun appendSipTrace(line: String) {
        val stamped = "${traceTimeFmt.get()?.format(java.util.Date()).orEmpty()} $line"
        _sipTraceLog.update { prev -> (listOf(stamped) + prev).take(16) }
    }

    private fun extractCallerDigits(header: String): String {
        val sipUri = CALLER_SIP_URI_REGEX.find(header)?.groupValues?.get(1)
        val raw = sipUri ?: header
        return raw.filter { it.isDigit() }.takeLast(10)
    }

    private fun extractTag(header: String): String =
        HEADER_TAG_REGEX.find(header)?.groupValues?.get(1).orEmpty()

    private fun matchesPendingInvite(
        pending: IncomingSipInvite,
        eventCallId: String,
        fromHeader: String,
        toHeader: String,
        isCancel: Boolean
    ): Boolean {
        val normId = normalizeCallId(eventCallId)
        if (normId.isNotEmpty() && normalizeCallId(pending.callId) == normId) return true
        val eventFromTag = extractTag(fromHeader)
        val eventToTag = extractTag(toHeader)
        // Strict dialog fallback when Call-ID header is rewritten by a B2BUA AND both tags match
        if (pending.fromTag.isNotBlank() &&
            eventFromTag.isNotBlank() &&
            pending.fromTag == eventFromTag &&
            eventToTag.isNotBlank() &&
            pending.toTag.isNotBlank() &&
            pending.toTag == eventToTag
        ) {
            return true
        }
        // RFC 3261 §9.1: CANCEL requests normally carry NO To-tag — match by From-tag + caller digits
        if (isCancel &&
            pending.fromTag.isNotBlank() &&
            eventFromTag.isNotBlank() &&
            pending.fromTag == eventFromTag
        ) {
            val pendingDigits = extractCallerDigits(pending.fromHeader.ifBlank { pending.callerNumber })
            val eventDigits = extractCallerDigits(fromHeader)
            if (pendingDigits.isEmpty() || eventDigits.isEmpty() || pendingDigits == eventDigits) {
                return true
            }
        }
        return false
    }

    private fun isInviteNotCancelled(invite: IncomingSipInvite): Boolean {
        val txKey = inviteTxKey(invite)
        return normalizeCallId(pendingIncomingInvite?.callId) == normalizeCallId(invite.callId) &&
            !sipEngine.isInviteCancelled(invite) &&
            !isRecentId(recentlyCancelledIds, txKey) &&
            !isRecentId(recentlyDeclinedIds, txKey)
    }

    private fun isInviteNotCancelled(callId: String): Boolean {
        val pending = pendingIncomingInvite ?: return false
        if (normalizeCallId(pending.callId) != normalizeCallId(callId)) return false
        return isInviteNotCancelled(pending)
    }

    private fun isInviteStillActive(callId: String): Boolean {
        return isInviteNotCancelled(callId) &&
            _activeCall.value.phase == CallPhase.INCOMING
    }

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateCheckStatusText = MutableStateFlow<String?>(null)
    val updateCheckStatusText: StateFlow<String?> = _updateCheckStatusText.asStateFlow()

    private data class ResolvedMediaConfig(
        val codec: SipCodec,
        val sdpOrderOverride: String,
        val ptimeMs: Int,
        val forceWeakNetwork: Boolean
    )

    private fun resolveMediaConfig(prefs: AppPreferences, account: SipAccountEntity?): ResolvedMediaConfig {
        val hint = if (account == null || account.preferredCodec.equals("AUTO", ignoreCase = true)) {
            account?.let { lastNegotiatedCodecs[it.id] } ?: prefs.defaultCodec
        } else {
            account.preferredCodec
        }
        val fallbackCodec = SipCodec.fromCode(hint)
        val ptime = prefs.packetCycleMs.takeIf { it in setOf(10, 20, 30, 40) } ?: 20
        return when (prefs.codecPriorityMode.uppercase()) {
            "HD_ONLY" -> ResolvedMediaConfig(
                codec = SipCodec.PCMU,
                sdpOrderOverride = "0 8 101",
                ptimeMs = ptime,
                forceWeakNetwork = isLowBandwidthMode
            )
            "DATA_SAVER" -> ResolvedMediaConfig(
                codec = SipCodec.PCMA,
                sdpOrderOverride = "8 0 101",
                ptimeMs = 40,
                forceWeakNetwork = true
            )
            "MANUAL" -> {
                val firstCodec = SipCodec.fromCode(prefs.codecOrder.firstOrNull() ?: fallbackCodec.sdpName)
                ResolvedMediaConfig(
                    codec = firstCodec,
                    sdpOrderOverride = SipCodec.sdpOfferOrderFrom(prefs.codecOrder, fallbackCodec),
                    ptimeMs = ptime,
                    forceWeakNetwork = isLowBandwidthMode
                )
            }
            else -> {
                val order = if (fallbackCodec == SipCodec.PCMU) "0 8 101" else "8 0 101"
                ResolvedMediaConfig(
                    codec = fallbackCodec,
                    sdpOrderOverride = order,
                    ptimeMs = ptime,
                    forceWeakNetwork = isLowBandwidthMode
                )
            }
        }
    }

    private var lastUpdateCheckMs: Long = 0L
    private var dismissedOptionalVersionCode: Int = 0

    @Volatile
    var isAppInForeground: Boolean = false

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (inForeground) {
            if (_activeCall.value.phase == CallPhase.INCOMING) {
                showIncomingCallFullScreen()
            }
            checkForAppUpdate(manual = false, forceCheck = true)
        }
    }

    fun performBackgroundUpdateCheck(
        forceReleaseApiCheck: Boolean = false,
        onComplete: (() -> Unit)? = null
    ) {
        scope.launch(Dispatchers.IO) {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val updateWake = runCatching {
                pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "NxtSip:BgUpdateCheck")?.apply {
                    setReferenceCounted(false)
                    acquire(14_000L)
                }
            }.getOrNull()
            try {
                refreshNetworkQuality()
                if (isNetworkAvailable) {
                    withTimeoutOrNull(10_000L) {
                        checkForAppUpdateInternal(
                            manual = false,
                            forceReleaseApiCheck = forceReleaseApiCheck
                        )
                    }
                }
            } finally {
                runCatching { if (updateWake?.isHeld == true) updateWake.release() }
                onComplete?.invoke()
            }
        }
    }

    fun checkForAppUpdate(manual: Boolean = false, forceCheck: Boolean = false) {
        val now = System.currentTimeMillis()
        val throttleMs = if (forceCheck) FOREGROUND_UPDATE_CHECK_THROTTLE_MS else AUTO_UPDATE_CHECK_INTERVAL_MS
        if (!manual && (now - lastUpdateCheckMs) < throttleMs && _availableUpdate.value == null) {
            return
        }
        if (_isCheckingUpdate.value) return
        scope.launch {
            checkForAppUpdateInternal(
                manual = manual,
                forceReleaseApiCheck = manual || forceCheck
            )
        }
    }

    private suspend fun checkForAppUpdateInternal(
        manual: Boolean,
        forceReleaseApiCheck: Boolean = manual
    ) {
        if (_isCheckingUpdate.value) return
        _isCheckingUpdate.value = true
        try {
            if (manual) {
                _updateCheckStatusText.value = "Checking for updates…"
            }
            when (val result = AppUpdateChecker.checkForUpdate(forceReleaseApiCheck = forceReleaseApiCheck)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    lastUpdateCheckMs = System.currentTimeMillis()
                    val info = result.info
                    _updateCheckStatusText.value = "Update available: v${info.latestVersionName}"
                    if (info.isMandatory || info.latestVersionCode != dismissedOptionalVersionCode || manual) {
                        _availableUpdate.value = info
                    }
                    if (manual) {
                        _updateCheckPopupEvent.tryEmit("Update available: v${info.latestVersionName}")
                    }
                    val shouldAlert = AppUpdateChecker.shouldNotifyForUpdate(appContext, info)
                    if (shouldAlert || manual) {
                        val posted = notificationHelper.showUpdateAvailableNotification(
                            versionName = info.latestVersionName,
                            message = info.message,
                            downloadUrl = info.downloadUrl,
                            isMandatory = info.isMandatory,
                            versionCode = info.latestVersionCode,
                            sizeLabel = info.formattedSizeMb
                        )
                        if (posted) {
                            AppUpdateChecker.markUpdateNotified(appContext, info)
                        }
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    lastUpdateCheckMs = System.currentTimeMillis()
                    _availableUpdate.value = null
                    notificationHelper.cancelUpdateNotification()
                    if (manual) {
                        val msg = "You're on the latest version (v${result.currentVersionName})"
                        _updateCheckStatusText.value = msg
                        _updateCheckPopupEvent.tryEmit(msg)
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (manual) {
                        val msg = "Could not check right now (${result.reason})"
                        _updateCheckStatusText.value = msg
                        _updateCheckPopupEvent.tryEmit(msg)
                    }
                }
            }
        } finally {
            _isCheckingUpdate.value = false
        }
    }

    fun dismissOptionalUpdate() {
        val current = _availableUpdate.value ?: return
        if (!current.isMandatory) {
            dismissedOptionalVersionCode = current.latestVersionCode
            _availableUpdate.value = null
        }
    }

    fun emitMessage(message: String) {
        _snackbarMessage.tryEmit(message)
    }

    fun startForegroundServiceIfNeeded(hasAccounts: Boolean) {
        SipKeepAliveReceiver.setHasSipAccount(appContext, hasAccounts)
        if (!hasAccounts) {
            SipKeepAliveReceiver.cancelHeartbeat(appContext)
            stopServiceLoops()
            stopCallForegroundService()
            return
        }
        if (isSwitchedOffMode) {
            SipKeepAliveReceiver.setSwitchedOff(appContext, true)
            SipKeepAliveReceiver.cancelHeartbeat(appContext)
            if (!isCallInProgress()) {
                stopCallForegroundService()
            }
            ensureActiveAccountListening()
            return
        }
        SipKeepAliveReceiver.setSwitchedOff(appContext, false)
        SipKeepAliveReceiver.scheduleNextHeartbeat(appContext)
        // Keep the discreet phoneCall foreground service running in standby whenever an active
        // SIP account is online so Android / OEM cached-app freezers cannot suspend our SIP socket.
        if (!isCallInProgress()) {
            startStandbyForegroundService()
        }
        ensureActiveAccountListening()
    }

    private fun startStandbyForegroundService() {
        if (!shouldRunBackgroundService()) return
        runCatching {
            val intent = Intent(appContext, SipForegroundService::class.java).apply {
                action = SipForegroundService.ACTION_START
            }
            androidx.core.content.ContextCompat.startForegroundService(appContext, intent)
        }
    }

    private fun startCallForegroundService(includeMic: Boolean = false) {
        runCatching {
            val intent = Intent(appContext, SipForegroundService::class.java).apply {
                action = SipForegroundService.ACTION_START_CALL
                putExtra(SipForegroundService.EXTRA_INCLUDE_MIC, includeMic)
            }
            androidx.core.content.ContextCompat.startForegroundService(appContext, intent)
        }
    }

    private fun downgradeToStandbyOrStopService() {
        if (shouldRunBackgroundService()) {
            runCatching {
                val intent = Intent(appContext, SipForegroundService::class.java).apply {
                    action = SipForegroundService.ACTION_STOP_CALL
                }
                androidx.core.content.ContextCompat.startForegroundService(appContext, intent)
            }
        } else {
            stopCallForegroundService()
        }
    }

    private fun stopCallForegroundService() {
        runCatching {
            appContext.stopService(Intent(appContext, SipForegroundService::class.java))
        }
    }

    fun ensureActiveAccountListening(forceReregister: Boolean = false) {
        scope.launch {
            val phase = _activeCall.value.phase
            val hasLiveCall = hasActiveOrPendingCall()
            if (hasLiveCall && phase != CallPhase.IDLE && phase != CallPhase.ENDING && phase != CallPhase.FAILED) {
                return@launch
            }
            val accounts = repository.accounts.first()
            val active = accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
            if (active == null) {
                stopServiceLoops()
                _serviceStatus.value = "No SIP account configured"
                return@launch
            }
            cachedActiveAccount = active
            if (isSwitchedOffMode || prefsRepo.preferences.first().switchedOffMode) {
                isSwitchedOffMode = true
                SipKeepAliveReceiver.setSwitchedOff(appContext, true)
                registeredAccount = active
                _serviceStatus.value = "Switched off • Offline mode"
                startBackgroundLoops(active)
                return@launch
            }
            SipKeepAliveReceiver.setSwitchedOff(appContext, false)
            val currentReg = registeredAccount
            val expectedTransport = resolvedTransports[active.id]
                ?: if (active.transport.equals("AUTO", ignoreCase = true)) null else active.transport
            val transportChanged = !active.transport.equals("AUTO", ignoreCase = true) &&
                currentReg?.transport != active.transport
            if (forceReregister ||
                sipEngine.needsReconnect.get() ||
                currentReg == null || currentReg.id != active.id ||
                currentReg.password != active.password ||
                currentReg.domain != active.domain ||
                currentReg.port != active.port ||
                transportChanged ||
                currentReg.username != active.username ||
                !sipEngine.isRecentlyRegistered(active.id, expectedTransport, maxAgeMs = 45_000L)
            ) {
                registerAccount(active, silent = true)
            } else {
                startBackgroundLoops(currentReg)
            }
        }
    }

    suspend fun pingAccount(account: SipAccountEntity): SipRegistrationResult {
        val candidates = sipEngine.resolveTransportCandidates(account.transport, resolvedTransports[account.id])
        var lastResult: SipRegistrationResult? = null
        for (tr in candidates) {
            val res = sipEngine.pingServer(account.copy(transport = tr))
            lastResult = res
            if (res.success) {
                resolvedTransports[account.id] = tr
                return if (account.transport.equals("AUTO", ignoreCase = true)) {
                    res.copy(message = "SIP ${res.statusCode} • Auto ($tr • ${res.latencyMs ?: 0} ms)")
                } else {
                    res
                }
            }
        }
        return lastResult ?: SipRegistrationResult(success = false, message = "No response from ${account.domain}:${account.port}")
    }

    suspend fun registerAccount(account: SipAccountEntity, silent: Boolean = false): SipRegistrationResult {
        val isAutoTransport = account.transport.equals("AUTO", ignoreCase = true) || account.transport.isBlank()
        repository.updateRegistrationStatus(
            account.id,
            SipRegistrationStatus.REGISTERING.name,
            "Connecting to ${account.domain}:${account.port}…"
        )
        _serviceStatus.value = "Connecting to ${account.label}…"

        refreshNetworkQuality()
        val regExpires = if (isCellularActive) 120 else if (isLowBandwidthMode) 180 else 120
        val candidates = sipEngine.resolveTransportCandidates(account.transport, resolvedTransports[account.id])
        var workingAcc = account.copy(transport = candidates.first())
        var result = sipEngine.register(workingAcc, expires = regExpires)

        if (!result.success && !result.authFailed && candidates.size > 1) {
            val fallbackTransport = candidates[1]
            val fallbackAcc = account.copy(transport = fallbackTransport)
            val fallbackResult = sipEngine.register(fallbackAcc, expires = regExpires)
            if (fallbackResult.success || fallbackResult.authFailed) {
                workingAcc = fallbackAcc
                result = fallbackResult
            }
        }

        val usedTransport = result.resolvedTransport.ifBlank { workingAcc.transport }
        if (result.success) {
            lastHeartbeatRegisterMs = System.currentTimeMillis()
            resolvedTransports[account.id] = usedTransport
            // Only rewrite DB transport when user had pinned UDP/TCP and it only worked on the other transport
            if (!isAutoTransport && !account.transport.equals(usedTransport, ignoreCase = true)) {
                runCatching {
                    repository.saveAccount(account.copy(transport = usedTransport), setActive = account.isActive)
                }
            }
            val pushCfg = SipPushManager.config.value
            if (pushCfg.pushEnabled && pushCfg.isFirebaseConfigured && pushCfg.proxyUrl.isNotBlank()) {
                scope.launch {
                    SipPushManager.syncTokenWithProxy(appContext, account.copy(transport = usedTransport))
                }
            }
        }

        val displayMessage = if (result.success && isAutoTransport) {
            "Registered • Auto ($usedTransport • ${result.latencyMs ?: 1} ms)"
        } else {
            result.message
        }
        val status = when {
            result.success -> SipRegistrationStatus.REGISTERED
            result.authFailed -> SipRegistrationStatus.AUTH_FAILED
            else -> SipRegistrationStatus.ERROR
        }
        repository.updateRegistrationStatus(
            accountId = account.id,
            status = status.name,
            message = displayMessage,
            latencyMs = result.latencyMs,
            registeredAt = if (result.success) System.currentTimeMillis() else account.lastRegisteredAt
        )
        registeredAccount = account.copy(transport = usedTransport)
        cachedActiveAccount = registeredAccount
        if (result.success) {
            val modeTag = if (isAutoTransport) "Auto: $usedTransport" else usedTransport
            _serviceStatus.value = formatOnlineStatus(account.label, modeTag)
            if (isAppInForeground && !isCallInProgress() && shouldRunBackgroundService()) {
                startStandbyForegroundService()
            }
        } else {
            _serviceStatus.value = if (!isNetworkAvailable) {
                "Offline • Waiting for network…"
            } else if (result.authFailed) {
                "Auth failed • $displayMessage"
            } else {
                "Reconnecting… • $displayMessage"
            }
        }
        // Always keep background loop alive so transient timeouts self-heal automatically
        startBackgroundLoops(registeredAccount ?: workingAcc)
        if (!silent && !result.success) {
            _snackbarMessage.emit("${account.label}: $displayMessage")
        }
        return result.copy(message = displayMessage, resolvedTransport = usedTransport)
    }

    suspend fun switchToAccount(newAccount: SipAccountEntity, silent: Boolean = false): Boolean {
        if (_activeCall.value.phase != CallPhase.IDLE) {
            _snackbarMessage.emit("End the current call before switching SIP accounts")
            return false
        }
        stopServiceLoops()
        registeredAccount = null
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            sipEngine.close()
        }
        val all = repository.accounts.first()
        all.filter { it.id != newAccount.id }.forEach { other ->
            repository.updateRegistrationStatus(
                accountId = other.id,
                status = SipRegistrationStatus.UNREGISTERED.name,
                message = "Standby • Tap to switch",
                latencyMs = other.lastLatencyMs,
                registeredAt = other.lastRegisteredAt
            )
        }
        repository.setActiveAccount(newAccount.id)
        startForegroundServiceIfNeeded(true)
        registerAccount(newAccount.copy(isActive = true), silent = silent)
        return true
    }

    suspend fun onAccountDeleted(deletedAccount: SipAccountEntity) {
        val remaining = repository.accounts.first()
        if (registeredAccount?.id == deletedAccount.id || remaining.isEmpty()) {
            stopServiceLoops()
            registeredAccount = null
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { sipEngine.unregister(deletedAccount) }
                sipEngine.close()
            }
        }
        if (remaining.isEmpty()) {
            startForegroundServiceIfNeeded(false)
            _serviceStatus.value = "No SIP account configured"
        } else if (remaining.none { it.isActive } || deletedAccount.isActive) {
            val fallback = remaining.first()
            repository.setActiveAccount(fallback.id)
            registerAccount(fallback.copy(isActive = true), silent = true)
        }
    }

    suspend fun disconnectAccount(account: SipAccountEntity) {
        if (registeredAccount?.id == account.id || account.isActive) {
            stopServiceLoops()
            registeredAccount = null
            withContext(Dispatchers.IO) {
                runCatching { sipEngine.unregister(account) }
                sipEngine.close()
            }
            _serviceStatus.value = "Disconnected"
        }
        repository.updateRegistrationStatus(
            accountId = account.id,
            status = SipRegistrationStatus.UNREGISTERED.name,
            message = "Disconnected • Tap Connect",
            latencyMs = account.lastLatencyMs,
            registeredAt = account.lastRegisteredAt
        )
    }

    suspend fun connectAccount(account: SipAccountEntity) {
        if (isSwitchedOffMode) {
            isSwitchedOffMode = false
            prefsRepo.setSwitchedOffMode(false)
        }
        if (!account.isActive) {
            switchToAccount(account, silent = false)
        } else {
            startForegroundServiceIfNeeded(true)
            registerAccount(account, silent = false)
        }
    }

    fun logoutActiveAccount() {
        scope.launch {
            val all = repository.accounts.first()
            stopServiceLoops()
            SipKeepAliveReceiver.setHasSipAccount(appContext, false)
            SipKeepAliveReceiver.cancelHeartbeat(appContext)
            stopCallForegroundService()
            registeredAccount = null
            cachedActiveAccount = null
            withContext(Dispatchers.IO) {
                all.forEach { runCatching { sipEngine.unregister(it) } }
                sipEngine.close()
            }
            all.forEach { acc ->
                repository.updateRegistrationStatus(
                    accountId = acc.id,
                    status = SipRegistrationStatus.UNREGISTERED.name,
                    message = "Signed out",
                    latencyMs = acc.lastLatencyMs,
                    registeredAt = acc.lastRegisteredAt
                )
            }
            _serviceStatus.value = "Signed out"
        }
    }

    private fun startBackgroundLoops(account: SipAccountEntity) {
        registeredAccount = account
        cachedActiveAccount = account
        if (keepAliveJob?.isActive != true) {
            keepAliveJob = scope.launch {
                var ticks = 0
                var reconnectBackoffSec = 2L
                while (isActive) {
                    val waitMs = if (!isNetworkAvailable) {
                        5_000L
                    } else if (!_serviceStatus.value.startsWith("Online") && !_serviceStatus.value.startsWith("Auth failed")) {
                        (reconnectBackoffSec * 1000L).coerceAtMost(20_000L)
                    } else if (isCellularActive) {
                        // Keep carrier CGNAT UDP pinhole (typically 20-30s) alive reliably on mobile data
                        12_000L
                    } else if (isLowBandwidthMode) {
                        14_000L
                    } else {
                        10_000L
                    }
                    delay(waitMs)
                    ticks++
                    refreshNetworkQuality()
                    val acc = registeredAccount ?: cachedActiveAccount ?: continue
                    val currentPhase = _activeCall.value.phase
                    val hasLiveCall = hasActiveOrPendingCall()
                    if (isSwitchedOffMode) {
                        _serviceStatus.value = "Switched off • Offline mode"
                        continue
                    }
                    if (currentPhase == CallPhase.IDLE ||
                        currentPhase == CallPhase.ENDING ||
                        currentPhase == CallPhase.FAILED ||
                        !hasLiveCall
                    ) {
                        if (!isNetworkAvailable) {
                            _serviceStatus.value = "Offline • Waiting for network…"
                            reconnectBackoffSec = 2L
                            continue
                        }
                        val isOnline = _serviceStatus.value.startsWith("Online") &&
                            !sipEngine.needsReconnect.get() &&
                            sipEngine.hasOpenSocket()
                        if (!isOnline) {
                            val isAuthFail = _serviceStatus.value.startsWith("Auth failed")
                            if (!isAuthFail || ticks % 8 == 0) {
                                val retryRes = registerAccount(acc, silent = true)
                                reconnectBackoffSec = if (retryRes.success) {
                                    2L
                                } else {
                                    (reconnectBackoffSec * 2L).coerceAtMost(20L)
                                }
                            }
                        } else {
                            reconnectBackoffSec = 2L
                            val regPeriod = if (isCellularActive) 3 else 4
                            val probeTick = if (isCellularActive) 1 else 2
                            when {
                                // Every ~36s on Mobile Data / ~40s on Wi-Fi: refresh SIP REGISTER binding
                                ticks % regPeriod == 0 -> {
                                    val regExpires = if (isCellularActive) 120 else if (isLowBandwidthMode) 180 else 120
                                    val r = sipEngine.register(acc, expires = regExpires)
                                    if (!r.success) {
                                        val dbAcc = repository.accounts.first().firstOrNull { it.id == acc.id } ?: acc
                                        registerAccount(dbAcc, silent = true)
                                    } else {
                                        lastHeartbeatRegisterMs = System.currentTimeMillis()
                                        resolvedTransports[acc.id] = r.resolvedTransport.ifBlank { acc.transport }
                                        val dbAcc = repository.accounts.first().firstOrNull { it.id == acc.id }
                                        val isAuto = dbAcc?.transport.equals("AUTO", ignoreCase = true)
                                        val modeTag = if (isAuto) "Auto: ${acc.transport}" else acc.transport
                                        _serviceStatus.value = formatOnlineStatus(acc.label, modeTag)
                                    }
                                }
                                // Bidirectional OPTIONS probe detects dead paths & NAT rport shifts immediately
                                ticks % regPeriod == probeTick -> {
                                    val probe = sipEngine.probeNatBinding(acc)
                                    if (!probe.reachable || probe.natBindingChanged) {
                                        appendSipTrace(
                                            if (probe.natBindingChanged) "NAT rport shifted -> re-REGISTER"
                                            else "PROBE FAIL -> re-REGISTER"
                                        )
                                        registerAccount(acc, silent = true)
                                    }
                                }
                                // Every 10s / 30s: lightweight CRLF NAT pinhole keepalive
                                else -> {
                                    val ok = sipEngine.sendNatKeepAlive(acc)
                                    if (!ok) {
                                        appendSipTrace("KEEPALIVE FAIL -> re-REGISTER")
                                        registerAccount(acc, silent = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (incomingListenJob?.isActive != true) {
            incomingListenJob = scope.launch {
                while (isActive) {
                    try {
                        val acc = registeredAccount ?: cachedActiveAccount
                        if (acc != null && (sipEngine.hasOpenSocket() || !sipEngine.isIncomingQueueEmpty())) {
                            val event = sipEngine.pollIncomingSipEvent()
                            when (event) {
                                is SipIncomingEvent.Invite -> {
                                    val normId = normalizeCallId(event.invite.callId)
                                    val txKey = inviteTxKey(event.invite)
                                    val isRecentlyDeclined = isRecentId(recentlyDeclinedIds, txKey)
                                    val isRecentlyCancelled = isRecentId(recentlyCancelledIds, txKey) ||
                                        sipEngine.isInviteCancelled(event.invite)
                                    val prefsNow = prefsRepo.preferences.first()
                                    val switchedOff = isSwitchedOffMode || prefsNow.switchedOffMode
                                    val currentPhase = _activeCall.value.phase
                                    val hasLiveCall = hasActiveOrPendingCall()
                                    val canAcceptIncoming = currentPhase == CallPhase.IDLE ||
                                        currentPhase == CallPhase.ENDING ||
                                        currentPhase == CallPhase.FAILED ||
                                        !hasLiveCall
                                    val isCallInProgress = activeDialog != null ||
                                        activeTelecomCall != null ||
                                        currentPhase == CallPhase.CONNECTING ||
                                        currentPhase == CallPhase.RINGING ||
                                        currentPhase == CallPhase.CONNECTED
                                    if (switchedOff && canAcceptIncoming) {
                                        appendSipTrace("SWITCHED OFF -> 480 (id=${event.invite.callId.take(8)})")
                                        sipEngine.declineIncomingInvite(
                                            event.invite,
                                            statusCode = 480,
                                            reasonPhrase = "Temporarily Unavailable"
                                        )
                                    } else if (isRecentlyDeclined || isRecentlyCancelled) {
                                        // Server retransmitted the EXACT declined/cancelled INVITE transaction — reply once cleanly!
                                        appendSipTrace(
                                            if (isRecentlyDeclined) "IGNORE DECLINED (id=${event.invite.callId.take(8)})"
                                            else "IGNORE CANCELLED -> 487 (id=${event.invite.callId.take(8)})"
                                        )
                                        if (isRecentlyDeclined) {
                                            sipEngine.declineIncomingInvite(event.invite, retransmit = false)
                                        } else {
                                            sipEngine.send487ForInvite(event.invite)
                                        }
                                    } else if (pendingIncomingInvite?.let { inviteTxKey(it) == txKey } == true) {
                                        // Retransmitted INVITE for the currently ringing call — acknowledge with 100/180 again only if not cancelled
                                        if (!sipEngine.isInviteCancelled(event.invite)) {
                                            sipEngine.sendIncomingRinging(event.invite)
                                        } else {
                                            sipEngine.send487ForInvite(event.invite)
                                        }
                                    } else if (normId == processingIncomingCallId) {
                                        // Duplicate INVITE arrived while first INVITE is already being processed
                                        appendSipTrace("DEDUP INVITE (id=${event.invite.callId.take(8)})")
                                    } else if (normId == normalizeCallId(waitingIncomingInvite?.callId) && waitingIncomingInvite != null) {
                                        // Retransmitted INVITE for the currently waiting call
                                        sipEngine.sendIncomingWaiting(event.invite)
                                    } else if (canAcceptIncoming) {
                                        handleIncomingInvite(acc, event.invite)
                                    } else if (isCallInProgress && prefsNow.callWaitingEnabled && waitingIncomingInvite == null && normId != normalizeCallId(activeDialog?.callId)) {
                                        // Call Waiting for a 2nd concurrent incoming SIP call (while on SIP or SIM call)
                                        handleCallWaitingInvite(acc, event.invite)
                                    } else if (normId != normalizeCallId(activeDialog?.callId)) {
                                        // Busy
                                        appendSipTrace("BUSY 486 (phase=$currentPhase, id=${event.invite.callId.take(8)})")
                                        sipEngine.declineIncomingInvite(event.invite, statusCode = 486, reasonPhrase = "Busy Here")
                                    }
                                }
                                is SipIncomingEvent.Bye -> {
                                    val normId = normalizeCallId(event.callId)
                                    val dialog = activeDialog
                                    val pending = pendingIncomingInvite
                                    val waiting = waitingIncomingInvite
                                    when {
                                        dialog != null && normalizeCallId(dialog.callId) == normId -> {
                                            handleRemoteHangup("Call ended by remote")
                                        }
                                        pending != null && matchesPendingInvite(
                                            pending, event.callId, event.fromHeader, event.toHeader, isCancel = false
                                        ) -> {
                                            handleRemoteCancel(pending, reason = "BYE")
                                        }
                                        waiting != null && matchesPendingInvite(
                                            waiting, event.callId, event.fromHeader, event.toHeader, isCancel = false
                                        ) -> {
                                            handleWaitingCancel(waiting, reason = "BYE")
                                        }
                                    }
                                }
                                is SipIncomingEvent.Cancel -> {
                                    val pending = pendingIncomingInvite
                                    val waiting = waitingIncomingInvite
                                    when {
                                        pending != null && matchesPendingInvite(
                                            pending, event.callId, event.fromHeader, event.toHeader, isCancel = true
                                        ) -> {
                                            handleRemoteCancel(pending, reason = "CANCEL")
                                        }
                                        waiting != null && matchesPendingInvite(
                                            waiting, event.callId, event.fromHeader, event.toHeader, isCancel = true
                                        ) -> {
                                            handleWaitingCancel(waiting, reason = "CANCEL")
                                        }
                                        !isRecentId(recentlyCancelledIds, event.callId) -> {
                                            markRecentId(recentlyCancelledIds, event.callId)
                                            appendSipTrace("UNMATCHED CANCEL (id=${event.callId.take(8)})")
                                        }
                                    }
                                }
                                is SipIncomingEvent.Options -> {
                                    // Already replied 200 OK in SipEngine
                                }
                                is SipIncomingEvent.Ack -> {
                                    val dialog = activeDialog
                                    val lateSdp = event.remoteSdp
                                    if (dialog != null &&
                                        normalizeCallId(dialog.callId) == normalizeCallId(event.callId) &&
                                        lateSdp != null &&
                                        !rtpSession.isSessionRunning()
                                    ) {
                                        dialog.remoteSdp = lateSdp
                                        val prefs = prefsRepo.preferences.first()
                                        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                                            appContext,
                                            android.Manifest.permission.RECORD_AUDIO
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        startCallForegroundService(includeMic = true)
                                        val latePtime = (lateSdp.ptimeMs ?: 20).coerceIn(10, 40)
                                        withContext(Dispatchers.IO) {
                                            rtpSession.prepareCommunicationMode(useSpeaker = false, autoBluetooth = prefs.autoRouteBluetooth)
                                            rtpSession.start(
                                                scope = scope,
                                                remoteHost = lateSdp.host,
                                                remotePort = lateSdp.port,
                                                codec = lateSdp.codec,
                                                hasMicPermission = hasMic,
                                                noiseReductionEnabled = prefs.noiseReductionEnabled,
                                                hearingAidsEnabled = prefs.hearingAidsEnabled,
                                                echoCancellationEnabled = prefs.echoCancellationEnabled,
                                                autoGainControlEnabled = prefs.autoGainControlEnabled,
                                                packetCycleMs = latePtime,
                                                onDiagnostic = { appendSipTrace(it) }
                                            )
                                        }
                                    }
                                }
                                null -> Unit
                            }
                        } else {
                            delay(250L)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        appendSipTrace("RX ERR: ${e.message?.take(48) ?: "unknown"}")
                        delay(150L)
                    }
                }
            }
        }
        if (updateCheckJob?.isActive != true) {
            updateCheckJob = scope.launch {
                while (isActive) {
                    delay(IDLE_UPDATE_POLL_INTERVAL_MS)
                    checkForAppUpdate(manual = false)
                }
            }
        }
    }

    fun stopServiceLoops() {
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = null
        incomingKeepAliveJob?.cancel()
        incomingKeepAliveJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        incomingListenJob?.cancel()
        incomingListenJob = null
        updateCheckJob?.cancel()
        updateCheckJob = null
    }

    private suspend fun handleIncomingInvite(account: SipAccountEntity, invite: IncomingSipInvite) {
        val normInviteId = normalizeCallId(invite.callId)
        processingIncomingCallId = normInviteId
        try {
            handleIncomingInviteInternal(account, invite)
        } finally {
            if (processingIncomingCallId == normInviteId) {
                processingIncomingCallId = null
            }
        }
    }

    private suspend fun handleIncomingInviteInternal(account: SipAccountEntity, invite: IncomingSipInvite) {
        val txKey = inviteTxKey(invite)
        val prefs = prefsRepo.preferences.first()
        if (sipEngine.isInviteCancelled(invite) || isRecentId(recentlyCancelledIds, txKey)) {
            markRecentId(recentlyCancelledIds, txKey)
            sipEngine.send487ForInvite(invite)
            sipEngine.clearIncomingInvite(invite.callId)
            return
        }
        if (isSwitchedOffMode || prefs.switchedOffMode) {
            appendSipTrace("SWITCHED OFF -> 480 (id=${invite.callId.take(8)})")
            sipEngine.declineIncomingInvite(
                invite,
                statusCode = 480,
                reasonPhrase = "Temporarily Unavailable"
            )
            return
        }
        val contact = repository.findContactByNumber(invite.callerNumber)
        val resolvedName = contact?.name?.takeIf { it.isNotBlank() } ?: invite.callerName
        if (sipEngine.isInviteCancelled(invite) || isRecentId(recentlyCancelledIds, txKey)) {
            markRecentId(recentlyCancelledIds, txKey)
            sipEngine.send487ForInvite(invite)
            sipEngine.clearIncomingInvite(invite.callId)
            recordQuickMissedCall(account, invite, resolvedName)
            return
        }

        // Block-list, private/anonymous, and unknown caller auto-reject: send 603 Decline without ringing
        val isBlockedListed = PreferencesRepository.matchesNumber(invite.callerNumber, prefs.blockedNumbers)
        val isBlockedPrivate = prefs.blockPrivateNumbers && PreferencesRepository.isPrivateNumber(invite.callerNumber)
        val isBlockedUnknown = prefs.blockUnknownNumbers && contact == null
        if (isBlockedListed || isBlockedPrivate || isBlockedUnknown) {
            markRecentId(recentlyDeclinedIds, txKey)
            sipEngine.markCallCancelled(invite.callId, invite.viaHeader, invite.fromHeader, invite.cseqHeader)
            sipEngine.declineIncomingInvite(invite)
            val blockReason = when {
                isBlockedListed -> "BLOCKED"
                isBlockedPrivate -> "BLOCKED_PRIVATE"
                else -> "BLOCKED_UNKNOWN"
            }
            appendSipTrace("$blockReason ${invite.callerNumber}")
            notificationHelper.showBlockedCallNotification(invite.callerNumber, resolvedName)
            repository.insertCallLog(
                CallLogEntity(
                    displayName = resolvedName,
                    phoneNumber = invite.callerNumber,
                    direction = CallDirection.BLOCKED.name,
                    callType = CallTransportType.SIP.name,
                    timestamp = System.currentTimeMillis(),
                    durationSeconds = 0,
                    accountId = account.id,
                    accountLabel = account.label,
                    codecUsed = invite.remoteSdp?.codec?.displayName ?: account.preferredCodec,
                    cost = 0.0,
                    currencySymbol = account.currencySymbol
                )
            )
            return
        }

        val isLikelySpam = prefs.spamProtectionEnabled && (
            PreferencesRepository.matchesNumber(invite.callerNumber, prefs.spamNumbers) ||
                PreferencesRepository.isHeuristicSpam(invite.callerNumber)
            )

        if (sipEngine.isInviteCancelled(invite) || isRecentId(recentlyCancelledIds, txKey)) {
            appendSipTrace("CANCELLED PRE-RING (id=${invite.callId.take(8)})")
            markRecentId(recentlyCancelledIds, txKey)
            sipEngine.send487ForInvite(invite)
            sipEngine.clearIncomingInvite(invite.callId)
            recordQuickMissedCall(account, invite, resolvedName)
            return
        }

        // Verified brand-new incoming call transaction: clear any stale Call-ID-only ring/notify suppression
        // so callbacks from gateways reusing Call-ID always ring and display immediately!
        tonePlayer.clearCancelledCall(invite.callId)
        notificationHelper.clearCancelledCall(invite.callId)

        endingAutoCloseJob?.cancel()
        endingAutoCloseJob = null
        val matchedPushAnswer = pushWakeAnswerRequested &&
            (activePushWakeCallId == null ||
                normalizeCallId(activePushWakeCallId) == normalizeCallId(invite.callId) ||
                activePushWakeCallId?.startsWith("fcm_") == true)
        pushWakeTimeoutJob?.cancel()
        pushWakeTimeoutJob = null
        activePushWakeCallId = null
        pushWakeAnswerRequested = false
        activeDialog = null
        cancelRequested.set(false)
        pendingIncomingInvite = invite
        ringingCallId = normalizeCallId(invite.callId)
        currentCallIsIncoming = true
        currentCallStartedAt = System.currentTimeMillis()
        val codec = invite.remoteSdp?.codec ?: SipCodec.fromCode(account.preferredCodec)

        sipEngine.sendIncomingRinging(invite)

        if (sipEngine.isInviteCancelled(invite) || isRecentId(recentlyCancelledIds, txKey)) {
            handleRemoteCancel(invite, reason = "CANCEL (early)")
            return
        }

        val lockedOrScreenOff = isDeviceLockedOrScreenOff()
        val canShowNotification = notificationHelper.canPostNotifications()
        val canHeadsUp = notificationHelper.canPostIncomingHeadsUp()
        val canFullScreen = BackgroundPermissionHelper.canUseFullScreenCalls(appContext)
        val canOverlay = BackgroundPermissionHelper.canDisplayOverOtherApps(appContext)
        val isDefaultDialer = BackgroundPermissionHelper.isDefaultDialer(appContext)
        val showFullScreen = lockedOrScreenOff || isAppInForeground || !canHeadsUp
        val attachFullScreen = !isAppInForeground || lockedOrScreenOff
        incomingStartedInBackground = !isAppInForeground

        if (!isInviteNotCancelled(invite)) {
            handleRemoteCancel(invite, reason = "CANCEL (pre-ui)")
            return
        }

        val btConnected = rtpSession.isBluetoothConnected()
        _activeCall.value = ActiveCallState(
            phase = CallPhase.INCOMING,
            displayName = resolvedName,
            phoneNumber = invite.callerNumber,
            transportLabel = account.transport,
            codecLabel = codec.displayName,
            statusText = if (isLikelySpam) "Suspected spam" else "Incoming SIP call…",
            accountId = account.id,
            accountLabel = account.label,
            ratePerMinute = account.ratePerMinute,
            currencySymbol = account.currencySymbol,
            showFullScreenIncoming = showFullScreen,
            isLikelySpam = isLikelySpam,
            isBluetoothConnected = btConnected,
            isBluetoothOn = prefs.autoRouteBluetooth && btConnected,
            audioRouteLabel = if (prefs.autoRouteBluetooth && btConnected) "Bluetooth" else "Earpiece"
        )

        if (matchedPushAnswer) {
            val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            startCallForegroundService()
            answerIncomingCall(hasMicPermission = hasMic)
            return
        }

        // ALWAYS post the initial CallStyle notification on IMPORTANCE_HIGH (CHANNEL_INCOMING_CALLS_ID)
        // with fullScreenIntent whenever the app is not actively foregrounded on an unlocked screen:
        // - Locked / screen off: Android REQUIRES IMPORTANCE_HIGH + non-silent to fire fullScreenIntent
        //   and display the incoming UI on lockscreen. Once IncomingCallScreen mounts,
        //   onIncomingFullScreenShown() retracts the banner into CHANNEL_INCOMING_FULLSCREEN_ID.
        // - Unlocked in background: Android shows the CallStyle heads-up popup banner with Answer/Decline.
        // - Foreground & unlocked: uses silent CHANNEL_INCOMING_FULLSCREEN_ID with zero banner overlay.
        val postOnHighChannel = (!isAppInForeground || lockedOrScreenOff) && canShowNotification
        lastSwappedCallId = if (postOnHighChannel) null else invite.callId

        startCallForegroundService()
        if (canShowNotification) {
            notificationHelper.showIncomingCallNotification(
                callerName = resolvedName,
                callerNumber = invite.callerNumber,
                accountLabel = account.label.ifBlank { "NxtSip" },
                headsUpWithRingtone = postOnHighChannel,
                isLikelySpam = isLikelySpam,
                attachFullScreenIntent = attachFullScreen,
                callId = invite.callId
            )
        }
        if (showFullScreen && isInviteStillActive(invite.callId)) {
            wakeScreenAndBringUiToFront(
                wakeDisplay = lockedOrScreenOff,
                allowDirectStart = isAppInForeground || canFullScreen || canOverlay || isDefaultDialer || !canHeadsUp
            )
        }
        if (!isInviteStillActive(invite.callId)) {
            handleRemoteCancel(invite, reason = "CANCEL (post-wake)")
            return
        }
        // Always drive looping ringtone & vibration via PhoneTonePlayer (even for unlocked heads-up banner)
        // so incoming CANCEL stops sound & vibration in <5ms with zero stuck SystemUI ringing!
        if (isInviteStillActive(invite.callId)) {
            tonePlayer.startIncomingRingtone(
                vibrateEnabled = prefs.vibrateOnRing,
                callId = invite.callId,
                customRingtoneUri = resolveIncomingRingtoneUri(prefs, invite.callerNumber)
            )
            if (prefs.flipToSilenceEnabled) {
                flipToSilenceDetector.start {
                    tonePlayer.stopIncomingRingtone()
                    flashHelper.stopFlashing()
                }
            }
        } else {
            flipToSilenceDetector.stop()
            tonePlayer.cancelRingForCall(invite.callId)
            notificationHelper.cancelIncomingCallForId(invite.callId)
            return
        }

        // Flash call alert (zero-permission torch pulse)
        if (prefs.flashOnIncomingCall && isInviteStillActive(invite.callId)) {
            flashHelper.startFlashing()
        }

        // Text-to-Speech incoming caller announcement
        val announceMode = runCatching { AnnounceCallerMode.valueOf(prefs.announceCallerMode) }
            .getOrDefault(AnnounceCallerMode.OFF)
        if (announceMode != AnnounceCallerMode.OFF && isInviteStillActive(invite.callId)) {
            callerAnnouncer.startIncomingAnnouncement(
                callerName = resolvedName,
                callerNumber = invite.callerNumber,
                mode = announceMode,
                repeat = prefs.announceRepeat,
                isSpam = isLikelySpam
            )
        }

        // Optional auto-answer for non-spam calls
        autoAnswerJob?.cancel()
        if (prefs.autoAnswerSeconds > 0 && !isLikelySpam) {
            val delayMs = prefs.autoAnswerSeconds * 1000L
            val answerInviteId = normalizeCallId(invite.callId)
            autoAnswerJob = scope.launch {
                delay(delayMs)
                if (normalizeCallId(pendingIncomingInvite?.callId) == answerInviteId &&
                    _activeCall.value.phase == CallPhase.INCOMING
                ) {
                    val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                        appContext,
                        android.Manifest.permission.RECORD_AUDIO
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    answerIncomingCall(hasMicPermission = hasMic)
                }
            }
        }

        // Keep mobile carrier NAT pinhole hot while ringing to BOTH the registrar and the exact proxy
        // IP/port that sent INVITE so server CANCEL/BYE arrives instantaneously even on slow 2G/4G CGNAT.
        incomingKeepAliveJob?.cancel()
        val inviteNormId = normalizeCallId(invite.callId)
        incomingKeepAliveJob = scope.launch {
            delay(400L)
            while (isActive && normalizeCallId(pendingIncomingInvite?.callId) == inviteNormId) {
                val currPending = pendingIncomingInvite
                if (currPending != null) {
                    sipEngine.sendNatKeepAlive(account)
                    sipEngine.sendNatKeepAliveTo(currPending.remoteAddress, currPending.remotePort, currPending.transport)
                }
                delay(2_000L)
            }
        }

        // Safety watchdog: auto-dismiss ringing, send 487, & mark missed after 20s if a UDP CANCEL was dropped by NAT
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = scope.launch {
            delay(20_000L)
            val currentPending = pendingIncomingInvite
            if (currentPending != null && normalizeCallId(currentPending.callId) == inviteNormId) {
                handleRemoteCancel(currentPending, reason = "20s timeout")
            }
        }

        if (prefs.callerIdEnabled) {
            scope.launch {
                val info = CallerInfoLookup.lookupLabel(invite.callerNumber)
                if (!info.isNullOrBlank()) {
                    _activeCall.update { curr ->
                        if (curr.phoneNumber == invite.callerNumber && curr.phase != CallPhase.IDLE) {
                            curr.copy(callerInfoLabel = info)
                        } else {
                            curr
                        }
                    }
                }
            }
        }
    }

    private fun isDeviceLockedOrScreenOff(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenOff = pm?.isInteractive == false
        val keyguardLocked = km?.isKeyguardLocked == true
        return screenOff || keyguardLocked
    }

    fun onFcmTokenUpdated(token: String) {
        if (token.isBlank()) return
        scope.launch {
            val active = registeredAccount ?: repository.accounts.first().let { list ->
                list.firstOrNull { it.isActive } ?: list.firstOrNull()
            } ?: return@launch
            val cfg = SipPushManager.ensureLoaded(appContext)
            if (cfg.pushEnabled && cfg.proxyUrl.isNotBlank()) {
                SipPushManager.syncTokenWithProxy(appContext, active)
            }
            if (cfg.pushEnabled && cfg.rfc8599Enabled && !isSwitchedOffMode && !hasActiveOrPendingCall()) {
                ensureActiveAccountListening(forceReregister = true)
            }
        }
    }

    suspend fun syncPushTokenNow(): Pair<Boolean, String> {
        val active = registeredAccount ?: repository.accounts.first().let { list ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        }
        val res = SipPushManager.syncTokenWithProxy(appContext, active)
        val cfg = SipPushManager.config.value
        if (res.first && cfg.rfc8599Enabled && active != null && !isSwitchedOffMode && !hasActiveOrPendingCall()) {
            ensureActiveAccountListening(forceReregister = true)
        }
        return res
    }

    /**
     * Triggered by DialSipFirebaseMessagingService on a high-priority data-only incoming call push.
     * Immediately wakes screen + posts CallStyle notification + starts call foreground service,
     * then forces an immediate SIP REGISTER so the proxy forwards the queued INVITE right away.
     */
    fun handleIncomingPushWake(
        callId: String,
        callerNumber: String,
        callerName: String,
        accountLabel: String
    ) {
        scope.launch {
            val prefs = prefsRepo.preferences.first()
            if (isSwitchedOffMode || prefs.switchedOffMode) {
                appendSipTrace("FCM WAKE ignored (Switched off mode)")
                return@launch
            }
            if (callId.isNotBlank() && (sipEngine.isCallCancelled(callId) || isRecentId(recentlyCancelledIds, callId) || isRecentId(recentlyDeclinedIds, callId))) {
                appendSipTrace("FCM WAKE ignored (cancelled id=${callId.take(8)})")
                return@launch
            }
            // If real SIP INVITE for a call is already active/ringing, only keep socket fresh
            if (pendingIncomingInvite != null || activeDialog != null) {
                return@launch
            }
            val cleanNumber = callerNumber.ifBlank { "Incoming call" }
            val contact = if (callerNumber.isNotBlank()) repository.findContactByNumber(callerNumber) else null
            val resolvedName = contact?.name?.takeIf { it.isNotBlank() }
                ?: callerName.ifBlank { cleanNumber }
            val viaLabel = accountLabel.ifBlank { registeredAccount?.label?.ifBlank { "NxtSip" } ?: "NxtSip" }

            val wakeCallId = callId.ifBlank { "fcm_${System.currentTimeMillis()}" }
            activePushWakeCallId = wakeCallId
            pushWakeAnswerRequested = false
            appendSipTrace("FCM WAKE -> ringing & re-REGISTER ($cleanNumber)")

            val active = repository.accounts.first().let { list ->
                list.firstOrNull { it.isActive } ?: list.firstOrNull()
            }
            val lockedOrScreenOff = isDeviceLockedOrScreenOff()
            val canShowNotification = notificationHelper.canPostNotifications()
            val canHeadsUp = notificationHelper.canPostIncomingHeadsUp()
            val canFullScreen = BackgroundPermissionHelper.canUseFullScreenCalls(appContext)
            val canOverlay = BackgroundPermissionHelper.canDisplayOverOtherApps(appContext)
            val isDefaultDialer = BackgroundPermissionHelper.isDefaultDialer(appContext)
            val showFullScreen = lockedOrScreenOff || isAppInForeground || !canHeadsUp
            val attachFullScreen = !isAppInForeground || lockedOrScreenOff
            val postOnHighChannel = (!isAppInForeground || lockedOrScreenOff) && canShowNotification

            if (_activeCall.value.phase == CallPhase.IDLE ||
                _activeCall.value.phase == CallPhase.ENDING ||
                _activeCall.value.phase == CallPhase.FAILED
            ) {
                incomingStartedInBackground = !isAppInForeground
                currentCallIsIncoming = true
                currentCallStartedAt = System.currentTimeMillis()
                lastSwappedCallId = if (postOnHighChannel) null else wakeCallId
                _activeCall.value = ActiveCallState(
                    phase = CallPhase.INCOMING,
                    displayName = resolvedName,
                    phoneNumber = cleanNumber,
                    transportLabel = active?.transport ?: "UDP",
                    codecLabel = SipCodec.fromCode(active?.preferredCodec ?: prefs.defaultCodec).displayName,
                    statusText = "Incoming SIP call…",
                    accountId = active?.id,
                    accountLabel = viaLabel,
                    ratePerMinute = active?.ratePerMinute ?: 0.0,
                    currencySymbol = active?.currencySymbol ?: prefs.currencySymbol,
                    showFullScreenIncoming = showFullScreen
                )
            }

            startCallForegroundService()

            if (canShowNotification) {
                notificationHelper.showIncomingCallNotification(
                    callerName = resolvedName,
                    callerNumber = cleanNumber,
                    accountLabel = viaLabel,
                    headsUpWithRingtone = postOnHighChannel,
                    isLikelySpam = false,
                    attachFullScreenIntent = attachFullScreen,
                    callId = wakeCallId
                )
            }
            if (showFullScreen) {
                wakeScreenAndBringUiToFront(
                    wakeDisplay = lockedOrScreenOff,
                    allowDirectStart = isAppInForeground || canFullScreen || canOverlay || isDefaultDialer || !canHeadsUp
                )
            }
            tonePlayer.startIncomingRingtone(
                vibrateEnabled = prefs.vibrateOnRing,
                callId = wakeCallId,
                customRingtoneUri = resolveIncomingRingtoneUri(prefs, cleanNumber)
            )

            // Force immediate SIP re-REGISTER so the proxy flushes the held INVITE to this socket
            sipEngine.markNeedsReconnect()
            if (active != null) {
                scope.launch {
                    registerAccount(active, silent = true)
                }
            }

            // Safety cleanup if no real SIP INVITE arrives within 22 seconds
            pushWakeTimeoutJob?.cancel()
            pushWakeTimeoutJob = scope.launch {
                delay(22_000L)
                if (activePushWakeCallId == wakeCallId && pendingIncomingInvite == null && activeDialog == null) {
                    val exitBg = incomingStartedInBackground
                    incomingStartedInBackground = false
                    activePushWakeCallId = null
                    pushWakeAnswerRequested = false
                    notificationHelper.cancelIncomingCallForId(wakeCallId)
                    tonePlayer.stopAllCallTones()
                    if (_activeCall.value.phase == CallPhase.INCOMING || _activeCall.value.phase == CallPhase.CONNECTING) {
                        _activeCall.value = ActiveCallState()
                    }
                    downgradeToStandbyOrStopService()
                    if (exitBg) {
                        _exitToBackgroundEvents.tryEmit(Unit)
                    }
                    appendSipTrace("FCM WAKE timeout (no INVITE received)")
                }
            }
        }
    }

    fun handleIncomingPushCancel(
        callId: String,
        callerNumber: String,
        callerName: String
    ) {
        scope.launch {
            if (callId.isNotBlank()) {
                markRecentId(recentlyCancelledIds, callId)
                sipEngine.markCallCancelled(callId)
                notificationHelper.cancelIncomingCallForId(callId)
            }
            val pending = pendingIncomingInvite
            val matchesPush = activePushWakeCallId != null &&
                (callId.isBlank() || normalizeCallId(activePushWakeCallId) == normalizeCallId(callId))
            if (matchesPush) {
                pushWakeTimeoutJob?.cancel()
                pushWakeTimeoutJob = null
                val oldWakeId = activePushWakeCallId
                activePushWakeCallId = null
                pushWakeAnswerRequested = false
                notificationHelper.cancelIncomingCallForId(oldWakeId)
                tonePlayer.stopAllCallTones()
                if (pending == null && activeDialog == null) {
                    val exitBg = incomingStartedInBackground
                    incomingStartedInBackground = false
                    if (_activeCall.value.phase == CallPhase.INCOMING || _activeCall.value.phase == CallPhase.CONNECTING) {
                        _activeCall.value = ActiveCallState()
                    }
                    downgradeToStandbyOrStopService()
                    if (exitBg) {
                        _exitToBackgroundEvents.tryEmit(Unit)
                    }
                }
                appendSipTrace("FCM CANCEL -> dismissed wake alert")
            } else if (pending != null && (callId.isBlank() || normalizeCallId(pending.callId) == normalizeCallId(callId))) {
                handleRemoteCancel(pending, reason = "FCM CANCEL")
            }
            if (callerNumber.isNotBlank() && callId.isNotBlank() && markMissedLoggedOnce(callId)) {
                val prefsNow = prefsRepo.preferences.first()
                notificationHelper.showMissedCallNotification(
                    callerName = callerName.ifBlank { callerNumber },
                    callerNumber = callerNumber,
                    soundUri = prefsNow.notificationSoundUri,
                    vibrateEnabled = prefsNow.vibrateOnNotifications
                )
            }
        }
    }

    /**
     * Switches an active incoming call to the full-screen UI cleanly:
     * swaps out the heads-up notification for the non-peeking status channel
     * so no banner floats over IncomingCallScreen while PhoneTonePlayer continues ringing.
     */
    fun showIncomingCallFullScreen() {
        val curr = _activeCall.value
        if (curr.phase != CallPhase.INCOMING) return
        if (!curr.showFullScreenIncoming) {
            _activeCall.update { it.copy(showFullScreenIncoming = true) }
        }
        if (pendingIncomingInvite != null || activePushWakeCallId != null) {
            onIncomingFullScreenShown()
        }
    }

    fun onIncomingFullScreenShown() {
        val pending = pendingIncomingInvite
        val targetCallId = pending?.callId ?: activePushWakeCallId ?: return
        val curr = _activeCall.value
        if (curr.phase != CallPhase.INCOMING) return
        if (pending != null && !isInviteStillActive(pending.callId)) return
        if (normalizeCallId(lastSwappedCallId) == normalizeCallId(targetCallId)) return
        lastSwappedCallId = targetCallId
        if (notificationHelper.canPostNotifications()) {
            notificationHelper.replaceWithSilentFullScreenNotification(
                callerName = curr.displayName.ifBlank { curr.phoneNumber },
                callerNumber = curr.phoneNumber,
                accountLabel = curr.accountLabel.ifBlank { "NxtSip" },
                isLikelySpam = curr.isLikelySpam,
                callId = targetCallId
            )
        }
        scope.launch {
            val prefs = prefsRepo.preferences.first()
            val stillValid = if (pending != null) isInviteStillActive(targetCallId) else _activeCall.value.phase == CallPhase.INCOMING
            if (stillValid) {
                tonePlayer.startIncomingRingtone(
                    vibrateEnabled = prefs.vibrateOnRing,
                    callId = targetCallId,
                    customRingtoneUri = resolveIncomingRingtoneUri(prefs, curr.phoneNumber)
                )
            }
        }
    }

    @SuppressLint("InvalidWakeLockTag")
    private fun wakeScreenAndBringUiToFront(wakeDisplay: Boolean, allowDirectStart: Boolean = true) {
        if (wakeDisplay) {
            // Wake locked/sleeping display briefly so the full-screen incoming call UI appears immediately
            runCatching {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                @Suppress("DEPRECATION")
                val wl = pm?.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "NxtSip:IncomingCallWake"
                )
                wl?.acquire(15_000L)
            }
        }

        // Launch full-screen call UI directly when foregrounded or permitted;
        // IMPORTANCE_HIGH notification fullScreenIntent acts simultaneously as system-guaranteed lockscreen trigger.
        if (allowDirectStart) {
            runCatching {
                val intent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION
                    putExtra(CallNotificationHelper.EXTRA_INCOMING_CALL, true)
                    if (!isAppInForeground) {
                        putExtra(CallNotificationHelper.EXTRA_LAUNCHED_FOR_CALL, true)
                    }
                }
                appContext.startActivity(intent)
            }
        }
    }

    fun bindTelecomService(service: android.telecom.InCallService?) {
        activeTelecomService = service
    }

    fun attachTelecomCall(service: android.telecom.InCallService, call: android.telecom.Call) {
        activeTelecomService = service
        activeTelecomCall = call
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            call.details?.state ?: call.state
        } else {
            @Suppress("DEPRECATION")
            call.state
        }
        updateTelecomCallState(call, state)
    }

    fun updateTelecomCallDetails(call: android.telecom.Call) {
        if (activeTelecomCall !== call) return
        val number = call.details?.handle?.schemeSpecificPart.orEmpty()
        val callerDisplay = call.details?.callerDisplayName.orEmpty()
        if (number.isNotBlank()) {
            scope.launch {
                val contact = repository.findContactByNumber(number)
                val name = contact?.name?.takeIf { it.isNotBlank() }
                    ?: callerDisplay.takeIf { it.isNotBlank() }
                    ?: number
                _activeCall.update { curr ->
                    if (curr.phase != CallPhase.IDLE) curr.copy(displayName = name, phoneNumber = number) else curr
                }
            }
        }
    }

    fun updateTelecomCallState(call: android.telecom.Call, state: Int) {
        if (activeTelecomCall !== call && activeTelecomCall != null) return
        activeTelecomCall = call
        val number = call.details?.handle?.schemeSpecificPart.orEmpty().ifBlank { "Unknown" }
        val callerDisplay = call.details?.callerDisplayName.orEmpty()
        val initialName = callerDisplay.ifBlank { number }

        when (state) {
            android.telecom.Call.STATE_RINGING -> {
                incomingStartedInBackground = !isAppInForeground
                currentCallIsIncoming = true
                currentCallStartedAt = System.currentTimeMillis()
                _activeCall.value = ActiveCallState(
                    phase = CallPhase.INCOMING,
                    displayName = initialName,
                    phoneNumber = number,
                    transportLabel = "SIM",
                    codecLabel = "Carrier Voice",
                    statusText = "Incoming SIM call…",
                    accountLabel = "SIM",
                    showFullScreenIncoming = true
                )
                updateTelecomCallDetails(call)
            }
            android.telecom.Call.STATE_NEW,
            android.telecom.Call.STATE_SELECT_PHONE_ACCOUNT -> {
                currentCallIsIncoming = false
                currentCallStartedAt = System.currentTimeMillis()
                _activeCall.value = ActiveCallState(
                    phase = CallPhase.CONNECTING,
                    displayName = initialName,
                    phoneNumber = number,
                    transportLabel = "SIM",
                    codecLabel = "Carrier Voice",
                    statusText = "Connecting…",
                    accountLabel = "SIM"
                )
                updateTelecomCallDetails(call)
            }
            android.telecom.Call.STATE_DIALING, android.telecom.Call.STATE_CONNECTING -> {
                currentCallIsIncoming = false
                currentCallStartedAt = System.currentTimeMillis()
                _activeCall.value = ActiveCallState(
                    phase = CallPhase.RINGING,
                    displayName = initialName,
                    phoneNumber = number,
                    transportLabel = "SIM",
                    codecLabel = "Carrier Voice",
                    statusText = if (state == android.telecom.Call.STATE_DIALING) "Dialing…" else "Connecting…",
                    accountLabel = "SIM"
                )
                updateTelecomCallDetails(call)
            }
            android.telecom.Call.STATE_ACTIVE -> {
                val alreadyConnected = _activeCall.value.phase == CallPhase.CONNECTED
                _activeCall.update { curr ->
                    curr.copy(
                        phase = CallPhase.CONNECTED,
                        displayName = curr.displayName.ifBlank { initialName },
                        phoneNumber = curr.phoneNumber.ifBlank { number },
                        transportLabel = "SIM",
                        accountLabel = "SIM",
                        statusText = "Connected",
                        isOnHold = false
                    )
                }
                if (!alreadyConnected) startDurationTimer()
            }
            android.telecom.Call.STATE_HOLDING -> {
                _activeCall.update { it.copy(isOnHold = true, statusText = "On hold") }
            }
            android.telecom.Call.STATE_DISCONNECTED, android.telecom.Call.STATE_DISCONNECTING -> {
                callTimerJob?.cancel()
                tonePlayer.stopAllCallTones()
                callerAnnouncer.stop()
                flashHelper.stopFlashing()
                notificationHelper.cancelActiveCallNotification()
                activeTelecomCall = null
                val wasIncoming = _activeCall.value.phase == CallPhase.INCOMING
                showEndingState(if (wasIncoming) "Call Cancelled" else "Call Ended")
            }
        }
    }

    fun updateTelecomAudioState(isMuted: Boolean, isSpeaker: Boolean, isBluetooth: Boolean) {
        if (activeTelecomCall == null) return
        val label = when {
            isBluetooth -> "Bluetooth"
            isSpeaker -> "Speaker"
            else -> "Earpiece"
        }
        _activeCall.update {
            it.copy(
                isMuted = isMuted,
                isSpeakerOn = isSpeaker,
                isBluetoothOn = isBluetooth,
                audioRouteLabel = label
            )
        }
    }

    fun detachTelecomCall(call: android.telecom.Call) {
        if (activeTelecomCall !== call) return
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelActiveCallNotification()
        activeTelecomCall = null
        if (_activeCall.value.transportLabel == "SIM") {
            val wasIncoming = _activeCall.value.phase == CallPhase.INCOMING
            showEndingState(if (wasIncoming) "Call Cancelled" else "Call Ended")
        }
    }

    private suspend fun recordQuickMissedCall(
        account: SipAccountEntity,
        invite: IncomingSipInvite,
        displayName: String
    ) {
        if (!markMissedLoggedOnce(invite.callId)) return
        missedStreakCount = (missedStreakCount + 1).coerceAtLeast(1)
        val prefs = prefsRepo.preferences.first()
        notificationHelper.showMissedCallNotification(
            callerName = displayName,
            callerNumber = invite.callerNumber,
            missedCount = missedStreakCount,
            soundUri = prefs.notificationSoundUri,
            vibrateEnabled = prefs.vibrateOnNotifications
        )
        repository.insertCallLog(
            CallLogEntity(
                displayName = displayName.ifBlank { invite.callerNumber },
                phoneNumber = invite.callerNumber,
                direction = CallDirection.MISSED.name,
                callType = CallTransportType.SIP.name,
                timestamp = System.currentTimeMillis(),
                durationSeconds = 0,
                accountId = account.id,
                accountLabel = account.label,
                codecUsed = invite.remoteSdp?.codec?.displayName ?: account.preferredCodec,
                cost = 0.0,
                currencySymbol = account.currencySymbol
            )
        )
    }

    private fun showEndingState(statusLabel: String, delayMs: Long = 1100L) {
        val current = _activeCall.value
        if (current.phase == CallPhase.IDLE) return
        endingAutoCloseJob?.cancel()
        _activeCall.value = current.copy(
            phase = CallPhase.ENDING,
            statusText = statusLabel,
            showFullScreenIncoming = true,
            showKeypad = false,
            isRecording = false
        )
        endingAutoCloseJob = scope.launch {
            delay(delayMs)
            if (_activeCall.value.phase == CallPhase.ENDING) {
                _activeCall.value = ActiveCallState()
                downgradeToStandbyOrStopService()
            }
        }
    }

    private suspend fun handleRemoteCancel(pending: IncomingSipInvite, reason: String = "CANCEL") {
        val currentPending = pendingIncomingInvite ?: return
        if (normalizeCallId(currentPending.callId) != normalizeCallId(pending.callId)) return
        appendSipTrace("MISSED ($reason, id=${pending.callId.take(8)})")
        markRecentId(recentlyCancelledIds, inviteTxKey(pending))
        sipEngine.markCallCancelled(pending.callId, pending.viaHeader, pending.fromHeader, pending.cseqHeader)
        sipEngine.clearIncomingInvite(pending.callId)
        tonePlayer.cancelRingForCall(pending.callId)
        tonePlayer.stopAllCallTones()
        flipToSilenceDetector.stop()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelIncomingCallForId(pending.callId)
        notificationHelper.cancelIncomingCallNotification()
        notificationHelper.cancelActiveCallNotification()
        if (reason.contains("timeout", ignoreCase = true)) {
            scope.launch { sipEngine.send487ForInvite(pending) }
        }
        scope.launch { sipEngine.retransmit487IfUdp(pending) }
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = null
        incomingKeepAliveJob?.cancel()
        incomingKeepAliveJob = null
        autoAnswerJob?.cancel()
        autoAnswerJob = null
        answeringCallId = null
        lastSwappedCallId = null
        ringingCallId = null
        pendingIncomingInvite = null
        val exitBg = incomingStartedInBackground
        incomingStartedInBackground = false
        val current = _activeCall.value
        val displayName = current.displayName.ifBlank { pending.callerNumber }
        if (exitBg) {
            endingAutoCloseJob?.cancel()
            endingAutoCloseJob = null
            _activeCall.value = ActiveCallState()
            downgradeToStandbyOrStopService()
            _exitToBackgroundEvents.tryEmit(Unit)
        } else {
            showEndingState("Call Cancelled", delayMs = 850L)
        }
        if (!markMissedLoggedOnce(inviteTxKey(pending))) return
        missedStreakCount = (missedStreakCount + 1).coerceAtLeast(1)
        val count = missedStreakCount
        val prefs = prefsRepo.preferences.first()
        notificationHelper.showMissedCallNotification(
            callerName = displayName,
            callerNumber = pending.callerNumber,
            missedCount = count,
            soundUri = prefs.notificationSoundUri,
            vibrateEnabled = prefs.vibrateOnNotifications
        )
        if (prefs.announceMissedCalls) {
            val mode = runCatching { AnnounceCallerMode.valueOf(prefs.announceCallerMode) }
                .getOrDefault(AnnounceCallerMode.OFF)
            callerAnnouncer.announceMissedCall(
                callerName = displayName,
                callerNumber = pending.callerNumber,
                mode = if (mode == AnnounceCallerMode.OFF) AnnounceCallerMode.ALWAYS else mode
            )
        }
        repository.insertCallLog(
            CallLogEntity(
                displayName = displayName,
                phoneNumber = pending.callerNumber,
                direction = CallDirection.MISSED.name,
                callType = CallTransportType.SIP.name,
                timestamp = currentCallStartedAt,
                durationSeconds = 0,
                accountId = current.accountId,
                accountLabel = current.accountLabel,
                codecUsed = current.codecLabel,
                cost = 0.0,
                currencySymbol = current.currencySymbol
            )
        )
    }

    fun clearMissedCallNotifications() {
        missedStreakCount = 0
        missedReminderJob?.cancel()
        missedReminderJob = null
        notificationHelper.cancelMissedCallNotifications()
    }

    private suspend fun handleCallWaitingInvite(account: SipAccountEntity, invite: IncomingSipInvite) {
        val prefs = prefsRepo.preferences.first()
        val contact = repository.findContactByNumber(invite.callerNumber)
        val resolvedName = contact?.name?.takeIf { it.isNotBlank() } ?: invite.callerName

        val isBlockedListed = PreferencesRepository.matchesNumber(invite.callerNumber, prefs.blockedNumbers)
        val isBlockedPrivate = prefs.blockPrivateNumbers && PreferencesRepository.isPrivateNumber(invite.callerNumber)
        val isBlockedUnknown = prefs.blockUnknownNumbers && contact == null
        if (isBlockedListed || isBlockedPrivate || isBlockedUnknown) {
            markRecentId(recentlyDeclinedIds, invite.callId)
            sipEngine.declineIncomingInvite(invite)
            notificationHelper.showBlockedCallNotification(invite.callerNumber, resolvedName)
            return
        }

        val isLikelySpam = prefs.spamProtectionEnabled && (
            PreferencesRepository.matchesNumber(invite.callerNumber, prefs.spamNumbers) ||
                PreferencesRepository.isHeuristicSpam(invite.callerNumber)
            )
        if (sipEngine.isCallCancelled(invite.callId) || isRecentId(recentlyCancelledIds, invite.callId)) {
            sipEngine.clearIncomingInvite(invite.callId)
            recordQuickMissedCall(account, invite, resolvedName)
            return
        }

        waitingIncomingInvite = invite
        sipEngine.sendIncomingWaiting(invite)
        appendSipTrace("CALL WAITING 182 ${invite.callerNumber} (id=${invite.callId.take(8)})")

        _activeCall.update {
            it.copy(
                hasCallWaiting = true,
                waitingCallerName = resolvedName,
                waitingCallerNumber = invite.callerNumber,
                waitingAccountLabel = account.label.ifBlank { "NxtSip" },
                waitingIsLikelySpam = isLikelySpam
            )
        }
        tonePlayer.playCallWaitingBeep()
        notificationHelper.showCallWaitingNotification(resolvedName, invite.callerNumber)

        val waitNormId = normalizeCallId(invite.callId)
        waitingTimeoutJob?.cancel()
        waitingTimeoutJob = scope.launch {
            delay(25_000L)
            val currentWait = waitingIncomingInvite
            if (currentWait != null && normalizeCallId(currentWait.callId) == waitNormId) {
                handleWaitingCancel(currentWait, reason = "25s timeout")
            }
        }
    }

    private suspend fun handleWaitingCancel(waiting: IncomingSipInvite, reason: String = "CANCEL") {
        val currentWait = waitingIncomingInvite ?: return
        if (normalizeCallId(currentWait.callId) != normalizeCallId(waiting.callId)) return
        appendSipTrace("WAIT MISSED ($reason, id=${waiting.callId.take(8)})")
        markRecentId(recentlyCancelledIds, waiting.callId)
        sipEngine.markCallCancelled(waiting.callId)
        sipEngine.clearIncomingInvite(waiting.callId)
        scope.launch { sipEngine.retransmit487IfUdp(waiting) }
        waitingTimeoutJob?.cancel()
        waitingTimeoutJob = null
        val displayName = _activeCall.value.waitingCallerName.ifBlank { waiting.callerNumber }
        waitingIncomingInvite = null
        notificationHelper.cancelCallWaitingNotification()
        _activeCall.update {
            it.copy(
                hasCallWaiting = false,
                waitingCallerName = "",
                waitingCallerNumber = "",
                waitingAccountLabel = "",
                waitingIsLikelySpam = false
            )
        }
        val acc = registeredAccount ?: repository.accounts.first().let { list ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        }
        if (acc != null) {
            recordQuickMissedCall(acc, waiting, displayName)
        }
    }

    private fun clearWaitingStateUi() {
        waitingTimeoutJob?.cancel()
        waitingTimeoutJob = null
        notificationHelper.cancelCallWaitingNotification()
        _activeCall.update {
            it.copy(
                hasCallWaiting = false,
                waitingCallerName = "",
                waitingCallerNumber = "",
                waitingAccountLabel = "",
                waitingIsLikelySpam = false
            )
        }
    }

    fun declineWaitingCall() {
        val waiting = waitingIncomingInvite ?: return
        waitingIncomingInvite = null
        clearWaitingStateUi()
        markRecentId(recentlyDeclinedIds, inviteTxKey(waiting))
        sipEngine.markCallCancelled(waiting.callId, waiting.viaHeader, waiting.fromHeader, waiting.cseqHeader)
        sipEngine.clearIncomingInvite(waiting.callId)
        scope.launch {
            sipEngine.declineIncomingInvite(waiting)
            val acc = registeredAccount ?: repository.accounts.first().let { list ->
                list.firstOrNull { it.isActive } ?: list.firstOrNull()
            }
            if (acc != null) {
                recordQuickMissedCall(acc, waiting, waiting.callerName.ifBlank { waiting.callerNumber })
            }
        }
    }

    fun endCurrentAndAnswerWaiting(hasMicPermission: Boolean) {
        val waiting = waitingIncomingInvite ?: return
        waitingIncomingInvite = null
        clearWaitingStateUi()

        val oldCall = _activeCall.value
        val oldDialog = activeDialog
        activeDialog = null
        oldDialog?.terminated?.set(true)
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelActiveCallNotification()

        scope.launch {
            if (oldDialog != null) {
                if (oldCall.phase == CallPhase.CONNECTED || oldDialog.answered200Ok.get()) {
                    sipEngine.sendBye(oldDialog)
                } else {
                    sipEngine.sendCancel(oldDialog)
                }
            }
            val savedRec = rtpSession.stopRecording() ?: oldCall.recordingPath
            rtpSession.stop()
            saveCompletedCallLog(oldCall, savedRec)

            val acc = registeredAccount ?: repository.accounts.first().let { list ->
                list.firstOrNull { it.isActive } ?: list.firstOrNull()
            }
            if (acc != null) {
                if (sipEngine.isCallCancelled(waiting.callId) || isRecentId(recentlyCancelledIds, waiting.callId)) {
                    recordQuickMissedCall(acc, waiting, waiting.callerName.ifBlank { waiting.callerNumber })
                    showEndingState("Call Cancelled", delayMs = 900L)
                    return@launch
                }
                pendingIncomingInvite = waiting
                currentCallIsIncoming = true
                currentCallStartedAt = System.currentTimeMillis()
                val contact = repository.findContactByNumber(waiting.callerNumber)
                val resolvedName = contact?.name?.takeIf { it.isNotBlank() } ?: waiting.callerName
                _activeCall.value = ActiveCallState(
                    phase = CallPhase.INCOMING,
                    displayName = resolvedName,
                    phoneNumber = waiting.callerNumber,
                    transportLabel = acc.transport,
                    codecLabel = (waiting.remoteSdp?.codec ?: SipCodec.fromCode(acc.preferredCodec)).displayName,
                    statusText = "Connecting…",
                    accountId = acc.id,
                    accountLabel = acc.label,
                    ratePerMinute = acc.ratePerMinute,
                    currencySymbol = acc.currencySymbol,
                    showFullScreenIncoming = true
                )
                answerIncomingCall(hasMicPermission = hasMicPermission)
            }
        }
    }

    private suspend fun promoteWaitingCallIfAny() {
        val waiting = waitingIncomingInvite ?: return
        waitingIncomingInvite = null
        clearWaitingStateUi()
        val acc = registeredAccount ?: repository.accounts.first().let { list ->
            list.firstOrNull { it.isActive } ?: list.firstOrNull()
        } ?: return
        if (sipEngine.isCallCancelled(waiting.callId) || isRecentId(recentlyCancelledIds, waiting.callId)) {
            recordQuickMissedCall(acc, waiting, waiting.callerName.ifBlank { waiting.callerNumber })
            return
        }
        handleIncomingInvite(acc, waiting)
    }

    private suspend fun handleRemoteHangup(statusMsg: String) {
        val current = _activeCall.value
        if (current.phase == CallPhase.IDLE || current.phase == CallPhase.ENDING) return
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        flipToSilenceDetector.stop()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelActiveCallNotification()
        activeDialog?.terminated?.set(true)
        activeDialog = null
        ringingCallId = null
        val savedRecording = rtpSession.stopRecording() ?: current.recordingPath
        rtpSession.stop()
        saveCompletedCallLog(current, savedRecording)
        if (waitingIncomingInvite != null) {
            promoteWaitingCallIfAny()
        } else {
            tonePlayer.playCallEndTone()
            showEndingState(statusMsg.ifBlank { "Call Ended" }, delayMs = 1100L)
        }
    }

    fun answerIncomingCall(hasMicPermission: Boolean) {
        val telecomCall = activeTelecomCall
        if (telecomCall != null && _activeCall.value.transportLabel == "SIM") {
            runCatching { telecomCall.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY) }
            return
        }
        val invite = pendingIncomingInvite
        if (invite == null) {
            val wakeId = activePushWakeCallId
            if (wakeId != null && _activeCall.value.phase == CallPhase.INCOMING) {
                pushWakeAnswerRequested = true
                tonePlayer.stopIncomingRingtone()
                notificationHelper.cancelIncomingCallNotification()
                _activeCall.update { it.copy(phase = CallPhase.CONNECTING, statusText = "Connecting…") }
            }
            return
        }
        val txKey = inviteTxKey(invite)
        if (sipEngine.isInviteCancelled(invite) ||
            isRecentId(recentlyCancelledIds, txKey) ||
            isRecentId(recentlyDeclinedIds, txKey)
        ) {
            scope.launch { handleRemoteCancel(invite, reason = "CANCEL (pre-answer)") }
            return
        }
        val normInviteId = normalizeCallId(invite.callId)
        answeringCallId = normInviteId
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = null
        incomingKeepAliveJob?.cancel()
        incomingKeepAliveJob = null
        autoAnswerJob?.cancel()
        autoAnswerJob = null
        lastSwappedCallId = null
        ringingCallId = null
        pendingIncomingInvite = null
        currentCallIsIncoming = true
        tonePlayer.stopIncomingRingtone()
        flipToSilenceDetector.stop()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelIncomingCallNotification()
        // Upgrade foreground service to PHONE_CALL | MICROPHONE immediately before AudioRecord starts
        startCallForegroundService(includeMic = true)

        scope.launch {
            val prefs = prefsRepo.preferences.first()
            val activeAcc = registeredAccount ?: repository.accounts.first().let { list ->
                list.firstOrNull { it.isActive } ?: list.firstOrNull()
            }
            val mediaCfg = resolveMediaConfig(prefs, activeAcc)
            val codec = invite.remoteSdp?.codec ?: mediaCfg.codec
            val localRtpPort = withContext(Dispatchers.IO) {
                runCatching { rtpSession.allocateLocalPort() }.getOrDefault(0)
            }
            if (localRtpPort == 0) {
                answeringCallId = null
                rtpSession.stop()
                finishCallWithError("Unable to open audio port")
                return@launch
            }
            if (sipEngine.isInviteCancelled(invite) ||
                isRecentId(recentlyCancelledIds, txKey) ||
                answeringCallId != normInviteId
            ) {
                answeringCallId = null
                rtpSession.stop()
                showEndingState("Call Cancelled", delayMs = 1000L)
                return@launch
            }
            withContext(Dispatchers.IO) {
                rtpSession.prepareCommunicationMode(useSpeaker = false, autoBluetooth = prefs.autoRouteBluetooth)
            }
            val route = rtpSession.currentAudioRoute()
            if (sipEngine.isInviteCancelled(invite) ||
                isRecentId(recentlyCancelledIds, txKey) ||
                answeringCallId != normInviteId
            ) {
                answeringCallId = null
                rtpSession.stop()
                showEndingState("Call Cancelled", delayMs = 1000L)
                return@launch
            }
            val incomingPtime = (invite.remoteSdp?.ptimeMs ?: 20).coerceIn(10, 40)
            val dialog = runCatching {
                sipEngine.answerIncomingInvite(
                    invite = invite,
                    localRtpPort = localRtpPort,
                    preferredCodec = codec,
                    sdpOrderOverride = null,
                    ptimeMs = incomingPtime
                )
            }.getOrElse { err ->
                answeringCallId = null
                rtpSession.stop()
                appendSipTrace("ANSWER ERR (${err.message?.take(40) ?: "unknown"})")
                finishCallWithError("Unable to answer SIP call")
                return@launch
            }
            // If CANCEL raced during 200 OK send, immediately send BYE & close cleanly
            if (sipEngine.isInviteCancelled(invite) || isRecentId(recentlyCancelledIds, txKey)) {
                answeringCallId = null
                rtpSession.stop()
                scope.launch { sipEngine.sendBye(dialog) }
                showEndingState("Call Cancelled", delayMs = 900L)
                return@launch
            }
            answeringCallId = null
            activeDialog = dialog

            rtpSession.setMuted(false)
            rtpSession.setOnHold(false)
            _activeCall.update {
                it.copy(
                    phase = CallPhase.CONNECTED,
                    codecLabel = codec.displayName,
                    statusText = "Connected",
                    durationSeconds = 0,
                    isMuted = false,
                    isOnHold = false,
                    isBluetoothConnected = rtpSession.isBluetoothConnected(),
                    isBluetoothOn = route == RtpAudioSession.AudioRoute.BLUETOOTH,
                    isSpeakerOn = route == RtpAudioSession.AudioRoute.SPEAKER,
                    audioRouteLabel = route.label
                )
            }
            // Ensure foreground service notification stays in active-call mode with microphone enabled
            startCallForegroundService(includeMic = true)
            notificationHelper.showActiveCallNotification(
                _activeCall.value.displayName,
                "Connected • Incoming SIP Call",
                isOutgoingStart = false
            )
            tonePlayer.playConnectedChime()

            val effectiveHost = invite.remoteSdp?.host
                ?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
                ?: invite.remoteAddress.hostAddress.orEmpty()
            val effectivePort = invite.remoteSdp?.port ?: 0
            val effectiveCodec = invite.remoteSdp?.codec ?: codec
            if (effectiveHost.isNotBlank() && effectivePort in 1..65535) {
                refreshNetworkQuality()
                rtpSession.setWeakNetworkMode(mediaCfg.forceWeakNetwork)
                withContext(Dispatchers.IO) {
                    rtpSession.start(
                        scope = scope,
                        remoteHost = effectiveHost,
                        remotePort = effectivePort,
                        codec = effectiveCodec,
                        hasMicPermission = hasMicPermission,
                        noiseReductionEnabled = prefs.noiseReductionEnabled,
                        hearingAidsEnabled = prefs.hearingAidsEnabled,
                        echoCancellationEnabled = prefs.echoCancellationEnabled,
                        autoGainControlEnabled = prefs.autoGainControlEnabled,
                        packetCycleMs = incomingPtime,
                        onDiagnostic = { appendSipTrace(it) }
                    )
                }
            }
            if (prefs.autoRecordCalls) {
                val path = rtpSession.startRecording(invite.callerNumber)
                _activeCall.update { it.copy(isRecording = path != null, recordingPath = path) }
                if (path != null) {
                    notificationHelper.showRecordingNotification(_activeCall.value.displayName.ifBlank { invite.callerNumber })
                    if (prefs.callRecordingAnnouncement) {
                        callerAnnouncer.announceRecordingStarted()
                    }
                }
            }
            startDurationTimer()
        }
    }

    fun declineIncomingCall() {
        val exitBg = incomingStartedInBackground
        incomingStartedInBackground = false
        val telecomCall = activeTelecomCall
        if (telecomCall != null && _activeCall.value.transportLabel == "SIM") {
            runCatching { telecomCall.reject(false, null) }
            tonePlayer.stopAllCallTones()
            callerAnnouncer.stop()
            flashHelper.stopFlashing()
            notificationHelper.cancelIncomingCallNotification()
            activeTelecomCall = null
            endingAutoCloseJob?.cancel()
            endingAutoCloseJob = null
            _activeCall.value = ActiveCallState()
            if (exitBg) {
                _exitToBackgroundEvents.tryEmit(Unit)
            } else {
                _snackbarMessage.tryEmit("Call declined")
            }
            return
        }
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = null
        incomingKeepAliveJob?.cancel()
        incomingKeepAliveJob = null
        autoAnswerJob?.cancel()
        autoAnswerJob = null
        answeringCallId = null
        lastSwappedCallId = null
        pushWakeTimeoutJob?.cancel()
        pushWakeTimeoutJob = null
        val wakeId = activePushWakeCallId
        activePushWakeCallId = null
        pushWakeAnswerRequested = false
        if (wakeId != null && !wakeId.startsWith("fcm_")) {
            markRecentId(recentlyDeclinedIds, wakeId)
            sipEngine.markCallCancelled(wakeId)
            tonePlayer.cancelRingForCall(wakeId)
            notificationHelper.cancelIncomingCallForId(wakeId)
        }
        val invite = pendingIncomingInvite
        ringingCallId = null
        pendingIncomingInvite = null
        if (invite != null) {
            markRecentId(recentlyDeclinedIds, inviteTxKey(invite))
            sipEngine.markCallCancelled(invite.callId, invite.viaHeader, invite.fromHeader, invite.cseqHeader)
            sipEngine.clearIncomingInvite(invite.callId)
            tonePlayer.cancelRingForCall(invite.callId)
            notificationHelper.cancelIncomingCallForId(invite.callId)
        }
        tonePlayer.stopAllCallTones()
        flipToSilenceDetector.stop()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelIncomingCallNotification()
        val current = _activeCall.value
        endingAutoCloseJob?.cancel()
        endingAutoCloseJob = null
        _activeCall.value = ActiveCallState()
        if (exitBg) {
            _exitToBackgroundEvents.tryEmit(Unit)
        } else {
            _snackbarMessage.tryEmit("Call declined")
        }

        if (invite == null) {
            downgradeToStandbyOrStopService()
            return
        }
        scope.launch {
            try {
                // Flush 486 Busy Here bursts BEFORE releasing WakeLock/WifiLock via ACTION_STOP_CALL
                sipEngine.declineIncomingInvite(invite)
            } finally {
                downgradeToStandbyOrStopService()
            }
            repository.insertCallLog(
                CallLogEntity(
                    displayName = current.displayName.ifBlank { invite.callerNumber },
                    phoneNumber = invite.callerNumber,
                    direction = CallDirection.MISSED.name,
                    callType = CallTransportType.SIP.name,
                    timestamp = currentCallStartedAt,
                    durationSeconds = 0,
                    accountId = current.accountId,
                    accountLabel = current.accountLabel,
                    codecUsed = current.codecLabel,
                    cost = 0.0,
                    currencySymbol = current.currencySymbol
                )
            )
        }
    }

    fun placeSipCall(
        activeAcc: SipAccountEntity,
        phoneNumber: String,
        displayName: String? = null,
        hasMicPermission: Boolean
    ) {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) {
            _snackbarMessage.tryEmit("Enter a phone number or extension first")
            return
        }

        activeInviteJob?.cancel()
        endingAutoCloseJob?.cancel()
        endingAutoCloseJob = null
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        callerAnnouncer.stopStatusPrompt()
        cancelRequested.set(false)
        activeDialog = null
        currentCallIsIncoming = false
        currentCallStartedAt = System.currentTimeMillis()

        val codecHint = if (activeAcc.preferredCodec.equals("AUTO", ignoreCase = true)) {
            lastNegotiatedCodecs[activeAcc.id] ?: "AUTO"
        } else {
            activeAcc.preferredCodec
        }
        val codec = SipCodec.fromCode(codecHint)
        refreshNetworkQuality()
        sipEngine.lowBandwidthMode = isLowBandwidthMode
        rtpSession.setWeakNetworkMode(isLowBandwidthMode)
        val effectiveTransport = resolvedTransports[activeAcc.id]
            ?: if (activeAcc.transport.equals("TCP", ignoreCase = true)) "TCP" else "UDP"
        val callAccount = activeAcc.copy(transport = effectiveTransport)

        // Publish CONNECTING immediately BEFORE starting SipForegroundService or awaiting I/O so
        // ActiveCallScreen appears on frame 1 and SipForegroundService never self-stops on IDLE.
        val initialDisplayName = displayName?.takeIf { it.isNotBlank() } ?: clean
        _activeCall.value = ActiveCallState(
            phase = CallPhase.CONNECTING,
            displayName = initialDisplayName,
            phoneNumber = clean,
            transportLabel = effectiveTransport,
            codecLabel = codec.displayName,
            statusText = "Calling…",
            accountId = activeAcc.id,
            accountLabel = activeAcc.label,
            ratePerMinute = activeAcc.ratePerMinute,
            currencySymbol = activeAcc.currencySymbol,
            isBluetoothConnected = rtpSession.isBluetoothConnected()
        )
        startCallForegroundService()

        scope.launch {
            val prefs = runCatching { prefsRepo.preferences.first() }
                .getOrDefault(com.example.data.local.AppPreferences())
            val formattedNumber = if (
                prefs.assistedDialingEnabled &&
                prefs.defaultCountryCode.isNotBlank() &&
                clean.startsWith("0") &&
                !clean.startsWith("00") &&
                clean.length >= 9 &&
                clean.all { it.isDigit() }
            ) {
                prefs.defaultCountryCode + clean.drop(1)
            } else {
                clean
            }
            val contactMatch = runCatching {
                repository.findContactByNumber(formattedNumber)
                    ?: repository.findContactByNumber(clean)
            }.getOrNull()
            val resolvedName = displayName?.takeIf { it.isNotBlank() }
                ?: contactMatch?.name
                ?: formattedNumber

            withContext(Dispatchers.IO) {
                runCatching {
                    rtpSession.prepareCommunicationMode(useSpeaker = false, autoBluetooth = prefs.autoRouteBluetooth)
                }
            }
            if (cancelRequested.get() || _activeCall.value.phase == CallPhase.IDLE) {
                return@launch
            }
            val route = runCatching { rtpSession.currentAudioRoute() }
                .getOrDefault(RtpAudioSession.AudioRoute.EARPIECE)
            _activeCall.update { curr ->
                if (curr.phase == CallPhase.IDLE) curr else curr.copy(
                    displayName = resolvedName,
                    phoneNumber = formattedNumber,
                    isBluetoothConnected = rtpSession.isBluetoothConnected(),
                    isBluetoothOn = route == RtpAudioSession.AudioRoute.BLUETOOTH,
                    isSpeakerOn = route == RtpAudioSession.AudioRoute.SPEAKER,
                    audioRouteLabel = route.label
                )
            }

            runCatching {
                notificationHelper.showActiveCallNotification(resolvedName, "Calling…", isOutgoingStart = true)
            }

            activeInviteJob = launch {
                // Note: never run concurrent registerAccount() here because switching UDP/TCP mid-call would kill the socket!
                val localRtpPort = withContext(Dispatchers.IO) {
                    runCatching { rtpSession.allocateLocalPort() }.getOrDefault(0)
                }
                if (localRtpPort == 0) {
                    rtpSession.stop()
                    finishCallWithError("Unable to open local RTP audio port")
                    return@launch
                }

                var earlyMediaStarted = false
                var announcedWaitingHint = false
                val mediaCfg = resolveMediaConfig(prefs, activeAcc)
                sipEngine.lowBandwidthMode = mediaCfg.forceWeakNetwork
                rtpSession.setWeakNetworkMode(mediaCfg.forceWeakNetwork)
                val result = sipEngine.placeInvite(
                    account = callAccount,
                    destination = formattedNumber,
                    localRtpPort = localRtpPort,
                    preferredCodec = mediaCfg.codec,
                    sdpOrderOverride = mediaCfg.sdpOrderOverride,
                    ptimeMs = mediaCfg.ptimeMs,
                    onDialogCreated = { dialog ->
                        // Store IMMEDIATELY so Hang Up can send CANCEL even while still Connecting/Ringing!
                        activeDialog = dialog
                    },
                    shouldCancel = { cancelRequested.get() },
                    onStatusHint = { hint ->
                        if (!cancelRequested.get() &&
                            hint == SipCallStatusHint.WAITING &&
                            !announcedWaitingHint
                        ) {
                            announcedWaitingHint = true
                            tonePlayer.stopRingback()
                        }
                    },
                    onProgress = { progress, isRinging, earlySdp ->
                        if (cancelRequested.get()) return@placeInvite
                        _activeCall.update {
                            val nextPhase = if (isRinging) CallPhase.RINGING else CallPhase.CONNECTING
                            it.copy(phase = nextPhase, statusText = progress)
                        }
                        if (isRinging) {
                            notificationHelper.showActiveCallNotification(resolvedName, progress)
                            if (earlySdp != null && !earlyMediaStarted) {
                                earlyMediaStarted = true
                                if (!announcedWaitingHint) tonePlayer.startRingback(scope)
                                scope.launch(Dispatchers.IO) {
                                    rtpSession.start(
                                        scope = scope,
                                        remoteHost = earlySdp.host,
                                        remotePort = earlySdp.port,
                                        codec = earlySdp.codec,
                                        hasMicPermission = hasMicPermission,
                                        noiseReductionEnabled = prefs.noiseReductionEnabled,
                                        hearingAidsEnabled = prefs.hearingAidsEnabled,
                                        echoCancellationEnabled = prefs.echoCancellationEnabled,
                                        autoGainControlEnabled = prefs.autoGainControlEnabled,
                                        packetCycleMs = mediaCfg.ptimeMs,
                                        onFirstAudioPacket = { tonePlayer.stopRingback() }
                                    )
                                }
                            } else if (!earlyMediaStarted && !announcedWaitingHint) {
                                tonePlayer.startRingback(scope)
                            }
                        }
                    }
                )

                if (cancelRequested.get()) {
                    // User already tapped Hang Up; SipEngine already sent CANCEL/BYE
                    return@launch
                }

                result.fold(
                    onSuccess = { dialog ->
                        callerAnnouncer.stopStatusPrompt()
                        activeDialog = dialog
                        tonePlayer.playConnectedChime()
                        val negotiatedCodec = dialog.remoteSdp?.codec ?: mediaCfg.codec
                        lastNegotiatedCodecs[activeAcc.id] = negotiatedCodec.sdpName
                        _activeCall.update {
                            it.copy(
                                phase = CallPhase.CONNECTED,
                                codecLabel = negotiatedCodec.displayName,
                                statusText = "Connected",
                                durationSeconds = 0
                            )
                        }
                        notificationHelper.showActiveCallNotification(
                            resolvedName,
                            "Connected • SIP Call",
                            isOutgoingStart = false
                        )
                        val remoteSdp = dialog.remoteSdp
                        if (remoteSdp != null) {
                            if (!earlyMediaStarted) {
                                withContext(Dispatchers.IO) {
                                    rtpSession.start(
                                        scope = scope,
                                        remoteHost = remoteSdp.host,
                                        remotePort = remoteSdp.port,
                                        codec = negotiatedCodec,
                                        hasMicPermission = hasMicPermission,
                                        noiseReductionEnabled = prefs.noiseReductionEnabled,
                                        hearingAidsEnabled = prefs.hearingAidsEnabled,
                                        echoCancellationEnabled = prefs.echoCancellationEnabled,
                                        autoGainControlEnabled = prefs.autoGainControlEnabled,
                                        packetCycleMs = mediaCfg.ptimeMs
                                    )
                                }
                            } else {
                                withContext(Dispatchers.IO) {
                                    rtpSession.updateRemoteTarget(
                                        remoteHost = remoteSdp.host,
                                        remotePort = remoteSdp.port,
                                        codec = negotiatedCodec
                                    )
                                }
                            }
                        }
                        if (prefs.autoRecordCalls) {
                            val path = rtpSession.startRecording(formattedNumber)
                            _activeCall.update { it.copy(isRecording = path != null, recordingPath = path) }
                            if (path != null) {
                                notificationHelper.showRecordingNotification(resolvedName)
                                if (prefs.callRecordingAnnouncement) {
                                    callerAnnouncer.announceRecordingStarted()
                                }
                            }
                        }
                        autoRedialAttempted = false
                        startDurationTimer()
                    },
                    onFailure = { error ->
                        tonePlayer.stopRingback()
                        callerAnnouncer.stopStatusPrompt()
                        if (!cancelRequested.get()) {
                            val sipEx = error as? SipCallException
                            val msg = error.localizedMessage ?: "SIP server unreachable"
                            val hint = sipEx?.hint ?: when {
                                msg.contains("486") || msg.contains("600") || msg.contains("603") || msg.contains("busy", ignoreCase = true) ->
                                    SipCallStatusHint.BUSY
                                msg.contains("480") || msg.contains("404") || msg.contains("410") ||
                                    msg.contains("switched off", ignoreCase = true) || msg.contains("unavailable", ignoreCase = true) ->
                                    SipCallStatusHint.SWITCHED_OFF
                                else -> SipCallStatusHint.NONE
                            }
                            if (hint == SipCallStatusHint.BUSY && prefs.autoRedialOnBusy && !autoRedialAttempted) {
                                autoRedialAttempted = true
                                rtpSession.stop()
                                _snackbarMessage.tryEmit("Line busy — auto-redialing in 3 seconds…")
                                _activeCall.update { it.copy(phase = CallPhase.CONNECTING, statusText = "Busy — redialing…") }
                                delay(3_000L)
                                if (!cancelRequested.get()) {
                                    placeSipCall(activeAcc, formattedNumber, resolvedName, hasMicPermission)
                                    return@fold
                                }
                            }
                            autoRedialAttempted = false
                            rtpSession.stop()
                            when (hint) {
                                SipCallStatusHint.BUSY -> {
                                    tonePlayer.playBusyTone(scope)
                                    finishCallWithError(
                                        message = "Busy now",
                                        shortStatusOverride = "Busy now",
                                        endingDelayMs = 1_400L
                                    )
                                }
                                SipCallStatusHint.SWITCHED_OFF -> {
                                    tonePlayer.playBusyTone(scope)
                                    finishCallWithError(
                                        message = "Currently switched off",
                                        shortStatusOverride = "Currently switched off",
                                        endingDelayMs = 1_400L
                                    )
                                }
                                else -> {
                                    tonePlayer.playBusyTone(scope)
                                    finishCallWithError(msg)
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    fun endActiveCall() {
        val current = _activeCall.value
        if (current.phase == CallPhase.IDLE) return
        if (current.phase == CallPhase.ENDING) {
            endingAutoCloseJob?.cancel()
            endingAutoCloseJob = null
            tonePlayer.stopAllCallTones()
            callerAnnouncer.stopStatusPrompt()
            _activeCall.value = ActiveCallState()
            return
        }

        if (current.phase == CallPhase.INCOMING) {
            declineIncomingCall()
            return
        }

        val telecomCall = activeTelecomCall
        if (telecomCall != null && current.transportLabel == "SIM") {
            callTimerJob?.cancel()
            tonePlayer.stopAllCallTones()
            callerAnnouncer.stop()
            flashHelper.stopFlashing()
            runCatching { telecomCall.disconnect() }
            activeTelecomCall = null
            tonePlayer.playCallEndTone()
            showEndingState("Call Ended", delayMs = 900L)
            return
        }

        // Signal cancel IMMEDIATELY so SipEngine sends CANCEL/BYE on millisecond 0!
        cancelRequested.set(true)
        autoRedialAttempted = false
        autoAnswerJob?.cancel()
        autoAnswerJob = null
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        flipToSilenceDetector.stop()
        callerAnnouncer.stop()
        flashHelper.stopFlashing()
        notificationHelper.cancelActiveCallNotification()

        val dialogSnapshot = activeDialog
        activeDialog = null
        ringingCallId = null
        dialogSnapshot?.terminated?.set(true)

        val isConnected = current.phase == CallPhase.CONNECTED
        val isRingingOrConnecting = current.phase == CallPhase.CONNECTING || current.phase == CallPhase.RINGING
        if (isConnected || isRingingOrConnecting) {
            tonePlayer.playCallEndTone()
            showEndingState(if (isRingingOrConnecting) "Call Cancelled" else "Call Ended", delayMs = 950L)
        } else {
            endingAutoCloseJob?.cancel()
            _activeCall.value = ActiveCallState()
        }

        // Send CANCEL/BYE FIRST before stopping recording/RTP so Phone 2 stops ringing with ZERO delay!
        if (dialogSnapshot != null && (isConnected || isRingingOrConnecting)) {
            scope.launch {
                if (isConnected || dialogSnapshot.answered200Ok.get()) {
                    sipEngine.sendBye(dialogSnapshot)
                } else {
                    sipEngine.sendCancel(dialogSnapshot)
                }
            }
        }

        scope.launch {
            val savedRecording = rtpSession.stopRecording() ?: current.recordingPath
            rtpSession.stop()

            if (isConnected || isRingingOrConnecting) {
                saveCompletedCallLog(current, savedRecording)
            }
            if (waitingIncomingInvite != null) {
                promoteWaitingCallIfAny()
            }
        }
    }

    private suspend fun saveCompletedCallLog(current: ActiveCallState, savedRecording: String?) {
        val billedCost = if (!currentCallIsIncoming && current.durationSeconds > 0 && current.ratePerMinute > 0.0) {
            (current.durationSeconds / 60.0) * current.ratePerMinute
        } else {
            0.0
        }
        if (billedCost > 0.0 && current.accountId != null) {
            repository.deductBalance(current.accountId, billedCost)
        }
        val direction = if (currentCallIsIncoming) CallDirection.INCOMING else CallDirection.OUTGOING
        repository.insertCallLog(
            CallLogEntity(
                displayName = current.displayName.ifBlank { current.phoneNumber },
                phoneNumber = current.phoneNumber,
                direction = direction.name,
                callType = CallTransportType.SIP.name,
                timestamp = currentCallStartedAt,
                durationSeconds = current.durationSeconds,
                accountId = current.accountId,
                accountLabel = current.accountLabel,
                codecUsed = current.codecLabel,
                cost = billedCost,
                currencySymbol = current.currencySymbol,
                recordingPath = savedRecording
            )
        )
    }

    private suspend fun finishCallWithError(
        message: String,
        shortStatusOverride: String? = null,
        endingDelayMs: Long = 1150L
    ) {
        val current = _activeCall.value
        activeDialog = null
        notificationHelper.cancelActiveCallNotification()
        val shortStatus = shortStatusOverride ?: when {
            message.contains("486") || message.contains("600") || message.contains("603") || message.contains("busy", ignoreCase = true) -> "Busy now"
            message.contains("480") || message.contains("switched off", ignoreCase = true) || message.contains("unavailable", ignoreCase = true) -> "Currently switched off"
            message.contains("404") || message.contains("not found", ignoreCase = true) -> "Number not found"
            message.contains("403") || message.contains("forbidden", ignoreCase = true) -> "Call rejected"
            message.contains("408") || message.contains("timeout", ignoreCase = true) -> "No response"
            message.contains("487") || message.contains("cancel", ignoreCase = true) -> "Call cancelled"
            else -> "Call ended"
        }
        _snackbarMessage.tryEmit(message)
        showEndingState(shortStatus, delayMs = endingDelayMs)
        notificationHelper.showCallFailedNotification(
            current.displayName.ifBlank { current.phoneNumber },
            message
        )
        repository.insertCallLog(
            CallLogEntity(
                displayName = current.displayName.ifBlank { current.phoneNumber },
                phoneNumber = current.phoneNumber,
                direction = CallDirection.OUTGOING.name,
                callType = CallTransportType.SIP.name,
                timestamp = currentCallStartedAt,
                durationSeconds = 0,
                accountId = current.accountId,
                accountLabel = current.accountLabel,
                codecUsed = current.codecLabel,
                cost = 0.0,
                currencySymbol = current.currencySymbol
            )
        )
    }

    private fun startDurationTimer() {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            var tick = 0
            while (isActive && _activeCall.value.phase == CallPhase.CONNECTED) {
                delay(1000L)
                tick++
                val current = _activeCall.value
                val isSip = current.transportLabel != "SIM"
                if (isSip && tick % 2 == 0) {
                    val snap = rtpSession.qualitySnapshot()
                    val netTag = if (networkTierLabel.isNotBlank() && networkTierLabel != "Offline") " • $networkTierLabel" else ""
                    val (label, weak) = when {
                        !isNetworkAvailable -> "Reconnecting…" to true
                        snap.hasPackets && snap.lossPercent >= 20 -> "Weak • ${snap.lossPercent}% loss$netTag" to true
                        snap.hasPackets && (snap.lossPercent >= 8 || snap.jitterMs >= 65) -> "Fair • ${snap.jitterMs}ms$netTag" to false
                        isLowBandwidthMode -> "2G Saver • Clear$netTag" to false
                        else -> "HD Clear$netTag" to false
                    }
                    _activeCall.update {
                        it.copy(
                            durationSeconds = it.durationSeconds + 1,
                            callQualityLabel = label,
                            isLowDataActive = isLowBandwidthMode,
                            isCallQualityWeak = weak
                        )
                    }
                } else {
                    _activeCall.update { it.copy(durationSeconds = it.durationSeconds + 1) }
                }
            }
        }
    }

    fun toggleMute() {
        val next = !_activeCall.value.isMuted
        val telecomService = activeTelecomService
        if (activeTelecomCall != null && telecomService != null && _activeCall.value.transportLabel == "SIM") {
            runCatching { telecomService.setMuted(next) }
            _activeCall.update { it.copy(isMuted = next) }
            return
        }
        rtpSession.setMuted(next)
        _activeCall.update { it.copy(isMuted = next) }
    }

    fun toggleSpeaker() {
        val next = !_activeCall.value.isSpeakerOn
        val telecomService = activeTelecomService
        if (activeTelecomCall != null && telecomService != null && _activeCall.value.transportLabel == "SIM") {
            @Suppress("DEPRECATION")
            val route = if (next) {
                android.telecom.CallAudioState.ROUTE_SPEAKER
            } else {
                android.telecom.CallAudioState.ROUTE_WIRED_OR_EARPIECE
            }
            @Suppress("DEPRECATION")
            runCatching { telecomService.setAudioRoute(route) }
            _activeCall.update {
                it.copy(
                    isSpeakerOn = next,
                    isBluetoothOn = false,
                    audioRouteLabel = if (next) "Speaker" else "Earpiece"
                )
            }
            return
        }
        rtpSession.setSpeakerEnabled(next)
        val route = rtpSession.currentAudioRoute()
        _activeCall.update {
            it.copy(
                isSpeakerOn = route == RtpAudioSession.AudioRoute.SPEAKER,
                isBluetoothOn = route == RtpAudioSession.AudioRoute.BLUETOOTH,
                audioRouteLabel = route.label
            )
        }
    }

    fun toggleBluetooth() {
        val next = !_activeCall.value.isBluetoothOn
        rtpSession.setBluetoothEnabled(next)
        val route = rtpSession.currentAudioRoute()
        _activeCall.update {
            it.copy(
                isBluetoothConnected = rtpSession.isBluetoothConnected(),
                isBluetoothOn = route == RtpAudioSession.AudioRoute.BLUETOOTH,
                isSpeakerOn = route == RtpAudioSession.AudioRoute.SPEAKER,
                audioRouteLabel = route.label
            )
        }
    }

    fun toggleHold() {
        val next = !_activeCall.value.isOnHold
        val telecomCall = activeTelecomCall
        if (telecomCall != null && _activeCall.value.transportLabel == "SIM") {
            runCatching { if (next) telecomCall.hold() else telecomCall.unhold() }
            _activeCall.update { it.copy(isOnHold = next, statusText = if (next) "On hold" else "Connected") }
            return
        }
        rtpSession.setOnHold(next)
        _activeCall.update {
            it.copy(
                isOnHold = next,
                statusText = if (next) "On hold" else "Connected"
            )
        }
    }

    fun toggleRecording() {
        val current = _activeCall.value
        if (current.isRecording) {
            val savedPath = rtpSession.stopRecording()
            notificationHelper.cancelRecordingNotification()
            _activeCall.update { it.copy(isRecording = false, recordingPath = savedPath ?: it.recordingPath) }
            _snackbarMessage.tryEmit("Call recording saved")
        } else {
            val path = rtpSession.startRecording(current.phoneNumber)
            if (path != null) {
                notificationHelper.showRecordingNotification(current.displayName.ifBlank { current.phoneNumber })
                _activeCall.update { it.copy(isRecording = true, recordingPath = path) }
                _snackbarMessage.tryEmit("Recording started")
                scope.launch {
                    if (prefsRepo.preferences.first().callRecordingAnnouncement) {
                        callerAnnouncer.announceRecordingStarted()
                    }
                }
            } else {
                _snackbarMessage.tryEmit("Recording unavailable on this call")
            }
        }
    }

    fun toggleInCallKeypad() {
        _activeCall.update { it.copy(showKeypad = !it.showKeypad) }
    }

    fun sendInCallDtmf(digit: Char) {
        tonePlayer.playDigit(digit, true)
        _activeCall.update { it.copy(dtmfBuffer = (it.dtmfBuffer + digit).takeLast(18)) }
        val dialog = activeDialog ?: return
        scope.launch {
            when (prefsRepo.preferences.first().dtmfMode.uppercase()) {
                "IN_BAND" -> rtpSession.queueInBandDtmf(digit)
                "SIP_INFO" -> sipEngine.sendDtmfInfo(dialog, digit)
                else -> withContext(Dispatchers.IO) { rtpSession.sendDtmfRfc2833(digit) }
            }
        }
    }
}
