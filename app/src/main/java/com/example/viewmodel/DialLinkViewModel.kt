package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DialLinkRepository
import com.example.data.local.AppPreferences
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.CallTransportType
import com.example.data.local.ContactEntity
import com.example.data.local.DialLinkDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.data.local.ThemeMode
import com.example.data.remote.AmarIpBalanceFetcher
import com.example.data.remote.BalanceSyncResult
import com.example.sip.CallNotificationHelper
import com.example.sip.IncomingSipInvite
import com.example.sip.PhoneTonePlayer
import com.example.sip.RtpAudioSession
import com.example.sip.SipCallDialog
import com.example.sip.SipCodec
import com.example.sip.SipEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class MainTab {
    RECENTS,
    CONTACTS,
    DIALPAD,
    BALANCES
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    SIP("SIP"),
    SIM("SIM")
}

enum class ContactsFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites")
}

enum class CallPhase {
    IDLE,
    INCOMING,
    CONNECTING,
    RINGING,
    CONNECTED,
    ENDING,
    FAILED
}

data class ActiveCallState(
    val phase: CallPhase = CallPhase.IDLE,
    val displayName: String = "",
    val phoneNumber: String = "",
    val transportLabel: String = "UDP",
    val codecLabel: String = "PCMU (G.711u)",
    val statusText: String = "",
    val accountId: Long? = null,
    val accountLabel: String = "",
    val ratePerMinute: Double = 0.0,
    val currencySymbol: String = "৳",
    val durationSeconds: Int = 0,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isOnHold: Boolean = false,
    val isRecording: Boolean = false,
    val showKeypad: Boolean = false,
    val dtmfBuffer: String = "",
    val recordingPath: String? = null
) {
    val isVisible: Boolean get() = phase != CallPhase.IDLE
}

data class CallAnalytics(
    val totalCalls: Int = 0,
    val answeredCalls: Int = 0,
    val missedCalls: Int = 0,
    val sipCalls: Int = 0,
    val simCalls: Int = 0,
    val totalDurationSeconds: Int = 0,
    val totalSpent: Double = 0.0,
    val dailyCounts: List<Pair<String, Int>> = emptyList()
)

class DialLinkViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = DialLinkDatabase.getInstance(application).dialLinkDao()
    private val repository = DialLinkRepository(dao)
    private val prefsRepo = PreferencesRepository(application)
    private val sipEngine = SipEngine()
    private val amarIpFetcher = AmarIpBalanceFetcher()
    private val rtpSession = RtpAudioSession(application)
    private val tonePlayer = PhoneTonePlayer(application)
    private val notificationHelper = CallNotificationHelper(application)

    private var activeDialog: SipCallDialog? = null
    private var pendingIncomingInvite: IncomingSipInvite? = null
    private var callTimerJob: Job? = null
    private var activeInviteJob: Job? = null
    private var keepAliveJob: Job? = null
    private var incomingListenJob: Job? = null
    private var currentCallStartedAt: Long = 0L

    val accounts: StateFlow<List<SipAccountEntity>> = repository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contacts: StateFlow<List<ContactEntity>> = repository.contacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<ContactEntity>> = repository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<AppPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    private val _selectedTab = MutableStateFlow(MainTab.RECENTS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

    private val _historySearch = MutableStateFlow("")
    val historySearch: StateFlow<String> = _historySearch.asStateFlow()

    private val _contactsFilter = MutableStateFlow(ContactsFilter.ALL)
    val contactsFilter: StateFlow<ContactsFilter> = _contactsFilter.asStateFlow()

    private val _contactsSearch = MutableStateFlow("")
    val contactsSearch: StateFlow<String> = _contactsSearch.asStateFlow()

    private val _dialedNumber = MutableStateFlow("")
    val dialedNumber: StateFlow<String> = _dialedNumber.asStateFlow()

    private val _activeCall = MutableStateFlow(ActiveCallState())
    val activeCall: StateFlow<ActiveCallState> = _activeCall.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _isContactsPermissionPromptDismissed = MutableStateFlow(false)
    val isContactsPermissionPromptDismissed: StateFlow<Boolean> =
        _isContactsPermissionPromptDismissed.asStateFlow()

    private val _syncingBalanceIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncingBalanceIds: StateFlow<Set<Long>> = _syncingBalanceIds.asStateFlow()

    private val _balanceSyncNotes = MutableStateFlow<Map<Long, String>>(emptyMap())
    val balanceSyncNotes: StateFlow<Map<Long, String>> = _balanceSyncNotes.asStateFlow()

    val filteredCallLogs: StateFlow<List<CallLogEntity>> = combine(
        callLogs,
        historyFilter,
        historySearch
    ) { logs, filter, query ->
        val trimmed = query.trim().lowercase()
        logs.filter { log ->
            val matchesFilter = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.MISSED -> log.directionEnum == CallDirection.MISSED
                HistoryFilter.SIP -> log.callTypeEnum == CallTransportType.SIP
                HistoryFilter.SIM -> log.callTypeEnum == CallTransportType.SIM
            }
            val matchesQuery = trimmed.isEmpty() ||
                log.displayName.lowercase().contains(trimmed) ||
                log.phoneNumber.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredContacts: StateFlow<List<ContactEntity>> = combine(
        contacts,
        contactsFilter,
        contactsSearch
    ) { list, filter, query ->
        val trimmed = query.trim().lowercase()
        list.filter { c ->
            val matchesFilter = when (filter) {
                ContactsFilter.ALL -> true
                ContactsFilter.FAVORITES -> c.isFavorite
            }
            val matchesQuery = trimmed.isEmpty() ||
                c.name.lowercase().contains(trimmed) ||
                c.phoneNumber.lowercase().contains(trimmed) ||
                c.normalizedNumber.contains(trimmed)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Precomputed T9 index off the main thread so dialpad typing has zero lag
    private val indexedContacts = contacts.map { list ->
        list.map { contact ->
            Triple(contact, contact.normalizedNumber, toT9Digits(contact.name))
        }
    }.flowOn(Dispatchers.Default)

    val dialpadMatches: StateFlow<List<ContactEntity>> = combine(
        indexedContacts,
        dialedNumber
    ) { indexed, digits ->
        val clean = digits.filter { it.isDigit() || it == '+' }
        if (clean.isEmpty()) {
            indexed.map { it.first }
                .sortedWith(
                    compareByDescending<ContactEntity> { it.callCount }
                        .thenByDescending { it.isFavorite }
                        .thenBy { it.name.lowercase() }
                )
                .take(4)
        } else {
            val onlyDigits = clean.filter { it.isDigit() }
            indexed.asSequence()
                .filter { (contact, norm, t9Name) ->
                    norm.contains(clean) ||
                        contact.phoneNumber.contains(clean) ||
                        (onlyDigits.isNotEmpty() && t9Name.contains(onlyDigits))
                }
                .map { it.first }
                .take(5)
                .toList()
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun setHistorySearch(query: String) {
        _historySearch.value = query
    }

    fun setContactsFilter(filter: ContactsFilter) {
        _contactsFilter.value = filter
    }

    fun setContactsSearch(query: String) {
        _contactsSearch.value = query
    }

    fun dismissContactsPermissionPrompt() {
        _isContactsPermissionPromptDismissed.value = true
    }

    fun appendDialDigit(digit: Char) {
        if (_dialedNumber.value.length < 32) {
            _dialedNumber.value += digit
        }
        tonePlayer.playDigit(digit, preferences.value.dtmfTonesEnabled)
    }

    fun setDialedNumber(number: String) {
        _dialedNumber.value = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' || it == '-' || it == ' ' }.take(32)
    }

    fun backspaceDialDigit() {
        val current = _dialedNumber.value
        if (current.isNotEmpty()) {
            _dialedNumber.value = current.dropLast(1)
        }
    }

    fun clearDialedNumber() {
        _dialedNumber.value = ""
    }

    fun saveSipAccount(
        existingId: Long = 0L,
        label: String,
        username: String,
        domain: String,
        port: Int,
        password: String,
        transport: String,
        codec: String,
        balance: Double,
        ratePerMinute: Double,
        currencySymbol: String,
        setActive: Boolean,
        autoRegister: Boolean = true
    ) {
        viewModelScope.launch {
            val existing = if (existingId > 0L) repository.getAccountById(existingId) else null
            val account = SipAccountEntity(
                id = existingId,
                label = label.trim().ifEmpty { "SIP Account" },
                username = username.trim(),
                domain = domain.trim(),
                port = port.coerceIn(1, 65535),
                password = password,
                transport = transport,
                preferredCodec = codec,
                balance = balance.coerceAtLeast(0.0),
                ratePerMinute = ratePerMinute.coerceAtLeast(0.0),
                currencySymbol = currencySymbol,
                isActive = setActive || accounts.value.isEmpty(),
                registrationStatus = existing?.registrationStatus ?: SipRegistrationStatus.UNREGISTERED.name,
                lastStatusMessage = existing?.lastStatusMessage ?: "Ready to register",
                lastLatencyMs = existing?.lastLatencyMs,
                lastRegisteredAt = existing?.lastRegisteredAt,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val savedId = repository.saveAccount(account, setActive || accounts.value.isEmpty())
            val finalAccount = account.copy(id = if (existingId > 0L) existingId else savedId)
            _snackbarMessage.emit("Saved ${finalAccount.label}")
            if (autoRegister) {
                registerAccount(finalAccount)
            }
            // Automatically fetch live balance from amarip.net right after SIP login/save
            syncBalanceFromAmarIp(finalAccount, silent = true)
        }
    }

    fun syncBalanceFromAmarIp(account: SipAccountEntity, silent: Boolean = false) {
        if (_syncingBalanceIds.value.contains(account.id)) return
        viewModelScope.launch {
            _syncingBalanceIds.update { it + account.id }
            _balanceSyncNotes.update { it + (account.id to "Syncing balance from amarip.net…") }
            val result = amarIpFetcher.fetchBalance(account.username, account.password)
            _syncingBalanceIds.update { it - account.id }
            when (result) {
                is BalanceSyncResult.Success -> {
                    repository.setBalance(account.id, result.balance)
                    _balanceSyncNotes.update {
                        it + (account.id to "Synced from amarip.net • ${account.currencySymbol}${String.format("%.2f", result.balance)}")
                    }
                    if (!silent) {
                        _snackbarMessage.emit("Balance updated: ${account.currencySymbol}${String.format("%.2f", result.balance)}")
                    }
                }
                is BalanceSyncResult.Failure -> {
                    _balanceSyncNotes.update { it + (account.id to result.reason) }
                    if (!silent) {
                        _snackbarMessage.emit(result.reason)
                    }
                }
            }
        }
    }

    fun syncActiveAccountBalanceOnLaunch() {
        val active = accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull() ?: return
        syncBalanceFromAmarIp(active, silent = true)
    }

    fun setActiveAccount(accountId: Long) {
        viewModelScope.launch {
            repository.setActiveAccount(accountId)
            _snackbarMessage.emit("Active SIP account updated")
        }
    }

    fun deleteAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            repository.deleteAccount(account)
            _snackbarMessage.emit("Deleted ${account.label}")
        }
    }

    fun topUpAccount(account: SipAccountEntity, amount: Double) {
        viewModelScope.launch {
            repository.topUpBalance(account.id, amount)
            _snackbarMessage.emit("Added ${account.currencySymbol}${String.format("%.2f", amount)} to ${account.label}")
        }
    }

    fun setAccountBalance(accountId: Long, newBalance: Double) {
        viewModelScope.launch {
            repository.setBalance(accountId, newBalance)
            _snackbarMessage.emit("Balance synced from amarip.net")
        }
    }

    fun registerAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            repository.updateRegistrationStatus(
                account.id,
                SipRegistrationStatus.REGISTERING.name,
                "Registering with ${account.domain}:${account.port}…"
            )
            val result = sipEngine.register(account)
            val status = when {
                result.success -> SipRegistrationStatus.REGISTERED
                result.authFailed -> SipRegistrationStatus.AUTH_FAILED
                else -> SipRegistrationStatus.ERROR
            }
            repository.updateRegistrationStatus(
                accountId = account.id,
                status = status.name,
                message = result.message,
                latencyMs = result.latencyMs,
                registeredAt = if (result.success) System.currentTimeMillis() else account.lastRegisteredAt
            )
            if (result.success) {
                startNatKeepAliveLoop(account)
                syncBalanceFromAmarIp(account, silent = true)
            }
            _snackbarMessage.emit("${account.label}: ${result.message}")
        }
    }

    private fun startNatKeepAliveLoop(account: SipAccountEntity) {
        keepAliveJob?.cancel()
        keepAliveJob = viewModelScope.launch {
            while (isActive) {
                delay(25_000L)
                if (_activeCall.value.phase == CallPhase.IDLE) {
                    sipEngine.sendNatKeepAlive(account)
                }
            }
        }
        startIncomingCallListener(account)
    }

    private fun startIncomingCallListener(account: SipAccountEntity) {
        incomingListenJob?.cancel()
        incomingListenJob = viewModelScope.launch {
            while (isActive) {
                if (_activeCall.value.phase == CallPhase.IDLE) {
                    val invite = sipEngine.pollIncomingInvite()
                    if (invite != null) {
                        handleIncomingInvite(account, invite)
                    }
                } else {
                    delay(400L)
                }
            }
        }
    }

    private suspend fun handleIncomingInvite(account: SipAccountEntity, invite: IncomingSipInvite) {
        pendingIncomingInvite = invite
        currentCallStartedAt = System.currentTimeMillis()
        val contact = repository.findContactByNumber(invite.callerNumber)
        val resolvedName = contact?.name?.takeIf { it.isNotBlank() } ?: invite.callerName
        val codec = invite.remoteSdp?.codec ?: SipCodec.fromCode(account.preferredCodec)

        sipEngine.sendIncomingRinging(invite)

        _activeCall.value = ActiveCallState(
            phase = CallPhase.INCOMING,
            displayName = resolvedName,
            phoneNumber = invite.callerNumber,
            transportLabel = account.transport,
            codecLabel = codec.displayName,
            statusText = "Incoming SIP call…",
            accountId = account.id,
            accountLabel = account.label,
            ratePerMinute = account.ratePerMinute,
            currencySymbol = account.currencySymbol
        )

        tonePlayer.startIncomingRingtone()
        notificationHelper.showIncomingCallNotification(resolvedName, invite.callerNumber)
    }

    fun answerIncomingCall(hasMicPermission: Boolean) {
        val invite = pendingIncomingInvite ?: return
        pendingIncomingInvite = null
        tonePlayer.stopIncomingRingtone()
        notificationHelper.cancelIncomingCallNotification()

        viewModelScope.launch {
            val activeAcc = accounts.value.firstOrNull { it.id == _activeCall.value.accountId }
                ?: accounts.value.firstOrNull { it.isActive }
                ?: accounts.value.firstOrNull()
            val codec = invite.remoteSdp?.codec ?: SipCodec.fromCode(activeAcc?.preferredCodec ?: "PCMU")
            val localRtpPort = runCatching { rtpSession.allocateLocalPort() }.getOrDefault(0)
            if (localRtpPort == 0) {
                rtpSession.stop()
                finishCallWithError("Unable to open audio port")
                return@launch
            }
            rtpSession.prepareCommunicationMode(useSpeaker = false)
            val dialog = sipEngine.answerIncomingInvite(invite, localRtpPort, codec)
            activeDialog = dialog

            _activeCall.update {
                it.copy(
                    phase = CallPhase.CONNECTED,
                    codecLabel = codec.displayName,
                    statusText = "Connected",
                    durationSeconds = 0
                )
            }
            notificationHelper.showActiveCallNotification(
                _activeCall.value.displayName,
                "Connected • Incoming SIP Call",
                isOutgoingStart = false
            )
            tonePlayer.playConnectedChime()

            invite.remoteSdp?.let { remoteSdp ->
                rtpSession.start(
                    scope = viewModelScope,
                    remoteHost = remoteSdp.host,
                    remotePort = remoteSdp.port,
                    codec = remoteSdp.codec,
                    hasMicPermission = hasMicPermission
                )
            }
            if (preferences.value.autoRecordCalls) {
                val path = rtpSession.startRecording(invite.callerNumber)
                _activeCall.update { it.copy(isRecording = path != null, recordingPath = path) }
            }
            startDurationTimer()
        }
    }

    fun declineIncomingCall() {
        val invite = pendingIncomingInvite ?: return
        pendingIncomingInvite = null
        tonePlayer.stopAllCallTones()
        notificationHelper.cancelIncomingCallNotification()

        viewModelScope.launch {
            sipEngine.declineIncomingInvite(invite)
            val current = _activeCall.value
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
            _activeCall.value = ActiveCallState()
        }
    }

    fun pingAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            val result = sipEngine.pingServer(account)
            repository.updateRegistrationStatus(
                accountId = account.id,
                status = if (result.success) account.registrationStatus else SipRegistrationStatus.ERROR.name,
                message = result.message,
                latencyMs = result.latencyMs,
                registeredAt = account.lastRegisteredAt
            )
            _snackbarMessage.emit("${account.label}: ${result.message}")
        }
    }

    fun placeSipCall(phoneNumber: String, displayName: String? = null, hasMicPermission: Boolean) {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) {
            _snackbarMessage.tryEmit("Enter a phone number or extension first")
            return
        }
        val activeAcc = accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull()
        if (activeAcc == null) {
            _selectedTab.value = MainTab.BALANCES
            _snackbarMessage.tryEmit("Add a SIP account first to place VoIP calls")
            return
        }

        activeInviteJob?.cancel()
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        currentCallStartedAt = System.currentTimeMillis()

        val codec = SipCodec.fromCode(activeAcc.preferredCodec)
        viewModelScope.launch {
            val contactMatch = repository.findContactByNumber(clean)
            val resolvedName = displayName?.takeIf { it.isNotBlank() }
                ?: contactMatch?.name
                ?: clean

            _activeCall.value = ActiveCallState(
                phase = CallPhase.CONNECTING,
                displayName = resolvedName,
                phoneNumber = clean,
                transportLabel = activeAcc.transport,
                codecLabel = codec.displayName,
                statusText = "Connecting…",
                accountId = activeAcc.id,
                accountLabel = activeAcc.label,
                ratePerMinute = activeAcc.ratePerMinute,
                currencySymbol = activeAcc.currencySymbol
            )

            // Prepare voice communication mode & earpiece/speaker route right away
            rtpSession.prepareCommunicationMode(useSpeaker = false)
            notificationHelper.showActiveCallNotification(resolvedName, "Calling via SIP…", isOutgoingStart = true)

            activeInviteJob = launch {
                // Ensure this socket is freshly registered with the SIP server before INVITE
                if (!sipEngine.isRecentlyRegistered(activeAcc.id)) {
                    _activeCall.update { it.copy(statusText = "Registering SIP…") }
                    val regResult = sipEngine.register(activeAcc)
                    if (regResult.success) {
                        repository.updateRegistrationStatus(
                            accountId = activeAcc.id,
                            status = SipRegistrationStatus.REGISTERED.name,
                            message = regResult.message,
                            latencyMs = regResult.latencyMs,
                            registeredAt = System.currentTimeMillis()
                        )
                        startNatKeepAliveLoop(activeAcc)
                    } else if (regResult.authFailed) {
                        repository.updateRegistrationStatus(
                            accountId = activeAcc.id,
                            status = SipRegistrationStatus.AUTH_FAILED.name,
                            message = regResult.message,
                            latencyMs = regResult.latencyMs,
                            registeredAt = activeAcc.lastRegisteredAt
                        )
                        rtpSession.stop()
                        finishCallWithError(regResult.message)
                        return@launch
                    }
                }

                val localRtpPort = runCatching { rtpSession.allocateLocalPort() }.getOrDefault(0)
                if (localRtpPort == 0) {
                    rtpSession.stop()
                    finishCallWithError("Unable to open local RTP audio port")
                    return@launch
                }

                var earlyMediaStarted = false
                val result = sipEngine.placeInvite(
                    account = activeAcc,
                    destination = clean,
                    localRtpPort = localRtpPort,
                    preferredCodec = codec,
                    onProgress = { progress, isRinging, earlySdp ->
                        _activeCall.update {
                            val nextPhase = if (isRinging) CallPhase.RINGING else CallPhase.CONNECTING
                            it.copy(phase = nextPhase, statusText = progress)
                        }
                        if (isRinging) {
                            notificationHelper.showActiveCallNotification(resolvedName, progress)
                            if (earlySdp != null && !earlyMediaStarted) {
                                earlyMediaStarted = true
                                // Start local ringback until real early-media RTP arrives from carrier
                                tonePlayer.startRingback(viewModelScope)
                                rtpSession.start(
                                    scope = viewModelScope,
                                    remoteHost = earlySdp.host,
                                    remotePort = earlySdp.port,
                                    codec = earlySdp.codec,
                                    hasMicPermission = hasMicPermission,
                                    onFirstAudioPacket = {
                                        tonePlayer.stopRingback()
                                    }
                                )
                            } else if (!earlyMediaStarted) {
                                tonePlayer.startRingback(viewModelScope)
                            }
                        }
                    }
                )

                result.fold(
                    onSuccess = { dialog ->
                        activeDialog = dialog
                        tonePlayer.playConnectedChime()
                        val negotiatedCodec = dialog.remoteSdp?.codec ?: codec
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
                        if (remoteSdp != null && !earlyMediaStarted) {
                            rtpSession.start(
                                scope = viewModelScope,
                                remoteHost = remoteSdp.host,
                                remotePort = remoteSdp.port,
                                codec = negotiatedCodec,
                                hasMicPermission = hasMicPermission
                            )
                        }
                        if (preferences.value.autoRecordCalls) {
                            val path = rtpSession.startRecording(clean)
                            _activeCall.update { it.copy(isRecording = path != null, recordingPath = path) }
                        }
                        startDurationTimer()
                    },
                    onFailure = { error ->
                        tonePlayer.stopRingback()
                        tonePlayer.playBusyTone(viewModelScope)
                        rtpSession.stop()
                        finishCallWithError(error.localizedMessage ?: "SIP server unreachable")
                    }
                )
            }
        }
    }

    private fun startDurationTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (isActive && _activeCall.value.phase == CallPhase.CONNECTED) {
                delay(1000L)
                _activeCall.update { it.copy(durationSeconds = it.durationSeconds + 1) }
            }
        }
    }

    private suspend fun finishCallWithError(message: String) {
        val current = _activeCall.value
        _activeCall.update { it.copy(phase = CallPhase.FAILED, statusText = message) }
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

    fun endActiveCall() {
        val current = _activeCall.value
        if (current.phase == CallPhase.IDLE) return

        activeInviteJob?.cancel()
        callTimerJob?.cancel()
        tonePlayer.stopAllCallTones()
        notificationHelper.cancelActiveCallNotification()

        viewModelScope.launch {
            val savedRecording = rtpSession.stopRecording() ?: current.recordingPath
            rtpSession.stop()
            val dialog = activeDialog
            activeDialog = null
            if (dialog != null && current.phase == CallPhase.CONNECTED) {
                sipEngine.sendBye(dialog)
            }

            if (current.phase == CallPhase.CONNECTED || current.phase == CallPhase.RINGING || current.phase == CallPhase.CONNECTING) {
                val billedCost = if (current.durationSeconds > 0 && current.ratePerMinute > 0.0) {
                    (current.durationSeconds / 60.0) * current.ratePerMinute
                } else {
                    0.0
                }
                if (billedCost > 0.0 && current.accountId != null) {
                    repository.deductBalance(current.accountId, billedCost)
                }
                repository.insertCallLog(
                    CallLogEntity(
                        displayName = current.displayName.ifBlank { current.phoneNumber },
                        phoneNumber = current.phoneNumber,
                        direction = CallDirection.OUTGOING.name,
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
            _activeCall.value = ActiveCallState()
        }
    }

    fun toggleMute() {
        val next = !_activeCall.value.isMuted
        rtpSession.setMuted(next)
        _activeCall.update { it.copy(isMuted = next) }
    }

    fun toggleSpeaker() {
        val next = !_activeCall.value.isSpeakerOn
        rtpSession.setSpeakerEnabled(next)
        _activeCall.update { it.copy(isSpeakerOn = next) }
    }

    fun toggleHold() {
        val next = !_activeCall.value.isOnHold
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
            _activeCall.update { it.copy(isRecording = false, recordingPath = savedPath ?: it.recordingPath) }
            _snackbarMessage.tryEmit("Call recording saved")
        } else {
            val path = rtpSession.startRecording(current.phoneNumber)
            if (path != null) {
                _activeCall.update { it.copy(isRecording = true, recordingPath = path) }
                _snackbarMessage.tryEmit("Recording started")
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
        viewModelScope.launch {
            sipEngine.sendDtmfInfo(dialog, digit)
        }
    }

    fun placeSimCall(phoneNumber: String, displayName: String? = null) {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val contactMatch = repository.findContactByNumber(clean)
            repository.insertCallLog(
                CallLogEntity(
                    displayName = displayName?.takeIf { it.isNotBlank() } ?: contactMatch?.name ?: clean,
                    phoneNumber = clean,
                    direction = CallDirection.OUTGOING.name,
                    callType = CallTransportType.SIM.name,
                    timestamp = System.currentTimeMillis(),
                    durationSeconds = 0,
                    accountLabel = "SIM",
                    codecUsed = "Carrier",
                    cost = 0.0,
                    currencySymbol = preferences.value.currencySymbol
                )
            )
            runCatching {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                app.startActivity(intent)
            }.onFailure {
                _snackbarMessage.emit("No system phone dialer available")
            }
        }
    }

    fun deleteCallLog(id: Long) {
        viewModelScope.launch {
            repository.deleteCallLogById(id)
            _snackbarMessage.emit("Call removed from history")
        }
    }

    fun clearAllCallLogs() {
        viewModelScope.launch {
            repository.clearAllCallLogs()
            _snackbarMessage.emit("Call history cleared")
        }
    }

    fun addOrUpdateContact(name: String, phoneNumber: String, isFavorite: Boolean) {
        if (phoneNumber.isBlank()) return
        viewModelScope.launch {
            repository.addOrUpdateContact(name, phoneNumber, isFavorite)
            _snackbarMessage.emit("Contact saved")
        }
    }

    fun toggleFavorite(contact: ContactEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(contact)
        }
    }

    fun toggleFavoriteByNumber(phoneNumber: String, displayName: String) {
        viewModelScope.launch {
            repository.toggleFavoriteByNumber(phoneNumber, displayName)
        }
    }

    fun deleteContact(contact: ContactEntity) {
        viewModelScope.launch {
            repository.deleteContact(contact)
            _snackbarMessage.emit("Removed ${contact.name}")
        }
    }

    fun syncPhoneContacts() {
        viewModelScope.launch {
            val count = repository.syncDeviceContacts(getApplication())
            _snackbarMessage.emit(
                if (count > 0) "Imported $count phone contacts" else "Contacts are up to date"
            )
        }
    }

    fun setCurrency(symbol: String) {
        viewModelScope.launch { prefsRepo.setCurrencySymbol(symbol) }
    }

    fun setDefaultCodec(codec: String) {
        viewModelScope.launch { prefsRepo.setDefaultCodec(codec) }
    }

    fun setDtmfTonesEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDtmfTonesEnabled(enabled) }
    }

    fun setAutoRecordCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoRecordCalls(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun toggleQuickTheme() {
        viewModelScope.launch {
            val next = if (preferences.value.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
            prefsRepo.setThemeMode(next)
        }
    }

    fun computeAnalytics(logs: List<CallLogEntity>): CallAnalytics {
        val total = logs.size
        val missed = logs.count { it.directionEnum == CallDirection.MISSED }
        val sip = logs.count { it.callTypeEnum == CallTransportType.SIP }
        val sim = logs.count { it.callTypeEnum == CallTransportType.SIM }
        val duration = logs.sumOf { it.durationSeconds }
        val spent = logs.sumOf { it.cost }

        val cal = java.util.Calendar.getInstance()
        val fmt = java.text.SimpleDateFormat("EEE", java.util.Locale.US)
        val dayBuckets = (6 downTo 0).map { offset ->
            val dayCal = (cal.clone() as java.util.Calendar).apply {
                add(java.util.Calendar.DAY_OF_YEAR, -offset)
            }
            val year = dayCal.get(java.util.Calendar.YEAR)
            val doy = dayCal.get(java.util.Calendar.DAY_OF_YEAR)
            val count = logs.count { log ->
                val lCal = java.util.Calendar.getInstance().apply { timeInMillis = log.timestamp }
                lCal.get(java.util.Calendar.YEAR) == year && lCal.get(java.util.Calendar.DAY_OF_YEAR) == doy
            }
            fmt.format(dayCal.time) to count
        }

        return CallAnalytics(
            totalCalls = total,
            answeredCalls = (total - missed).coerceAtLeast(0),
            missedCalls = missed,
            sipCalls = sip,
            simCalls = sim,
            totalDurationSeconds = duration,
            totalSpent = spent,
            dailyCounts = dayBuckets
        )
    }

    private fun toT9Digits(text: String): String {
        val sb = StringBuilder()
        for (ch in text.lowercase()) {
            val d = when (ch) {
                'a', 'b', 'c' -> '2'
                'd', 'e', 'f' -> '3'
                'g', 'h', 'i' -> '4'
                'j', 'k', 'l' -> '5'
                'm', 'n', 'o' -> '6'
                'p', 'q', 'r', 's' -> '7'
                't', 'u', 'v' -> '8'
                'w', 'x', 'y', 'z' -> '9'
                else -> ch
            }
            sb.append(d)
        }
        return sb.toString()
    }

    override fun onCleared() {
        super.onCleared()
        activeInviteJob?.cancel()
        callTimerJob?.cancel()
        keepAliveJob?.cancel()
        incomingListenJob?.cancel()
        tonePlayer.release()
        notificationHelper.cancelActiveCallNotification()
        rtpSession.stop()
        sipEngine.close()
    }
}
