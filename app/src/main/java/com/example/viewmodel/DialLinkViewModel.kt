package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppPreferences
import com.example.data.local.CallDirection
import com.example.data.local.CallLogEntity
import com.example.data.local.CallTransportType
import com.example.data.local.ContactEntity
import com.example.data.local.SipAccountEntity
import com.example.data.local.SipRegistrationStatus
import com.example.data.local.ThemeMode
import com.example.data.remote.AmarIpBalanceFetcher
import com.example.data.remote.BalanceSyncResult
import com.example.sip.SipCallManager
import com.example.ui.components.CdrRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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
    private val callManager = SipCallManager.getInstance(application)
    private val repository = callManager.repository
    private val prefsRepo = callManager.prefsRepo
    private val amarIpFetcher = AmarIpBalanceFetcher()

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

    val activeCall: StateFlow<ActiveCallState> = callManager.activeCall
    val snackbarMessage: SharedFlow<String> = callManager.snackbarMessage
    val serviceStatus: StateFlow<String> = callManager.serviceStatus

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

    private val _isContactsPermissionPromptDismissed = MutableStateFlow(false)
    val isContactsPermissionPromptDismissed: StateFlow<Boolean> =
        _isContactsPermissionPromptDismissed.asStateFlow()

    private val _syncingBalanceIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncingBalanceIds: StateFlow<Set<Long>> = _syncingBalanceIds.asStateFlow()

    private val _balanceSyncNotes = MutableStateFlow<Map<Long, String>>(emptyMap())
    val balanceSyncNotes: StateFlow<Map<Long, String>> = _balanceSyncNotes.asStateFlow()

    private val _balanceNeedsVerifyIds = MutableStateFlow<Set<Long>>(emptySet())
    val balanceNeedsVerifyIds: StateFlow<Set<Long>> = _balanceNeedsVerifyIds.asStateFlow()

    // Triggers invisible Chromium WebView balance + CDR sync when OkHttp hits JS/SPA/session portal
    private val _webFallbackAccount = MutableStateFlow<SipAccountEntity?>(null)
    val webFallbackAccount: StateFlow<SipAccountEntity?> = _webFallbackAccount.asStateFlow()

    private val _remoteCdrRows = MutableStateFlow<List<CdrRecord>>(emptyList())
    val remoteCdrRows: StateFlow<List<CdrRecord>> = _remoteCdrRows.asStateFlow()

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

    fun setAppInForeground(inForeground: Boolean) {
        callManager.isAppInForeground = inForeground
    }

    fun ensureBackgroundServiceRunning(hasAccounts: Boolean) {
        callManager.startForegroundServiceIfNeeded(hasAccounts)
    }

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
        callManager.tonePlayer.playDigit(digit, preferences.value.dtmfTonesEnabled)
    }

    fun setDialedNumber(number: String) {
        _dialedNumber.value = number
            .filter { it.isDigit() || it == '+' || it == '*' || it == '#' || it == '-' || it == ' ' }
            .take(32)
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
                transport = if (transport.equals("TCP", ignoreCase = true)) "TCP" else "UDP",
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
            callManager.emitMessage("Saved ${finalAccount.label}")
            callManager.startForegroundServiceIfNeeded(true)
            if (autoRegister) {
                registerAccount(finalAccount)
            }
            syncBalanceFromAmarIp(finalAccount, silent = true)
        }
    }

    fun syncBalanceFromAmarIp(account: SipAccountEntity, silent: Boolean = false) {
        if (_syncingBalanceIds.value.contains(account.id)) return
        viewModelScope.launch {
            _syncingBalanceIds.update { it + account.id }
            _balanceNeedsVerifyIds.update { it - account.id }
            _balanceSyncNotes.update { it + (account.id to "Connecting to amarip.net…") }

            when (val result = amarIpFetcher.fetchBalance(account.username, account.password)) {
                is BalanceSyncResult.Success -> {
                    _syncingBalanceIds.update { it - account.id }
                    repository.setBalance(account.id, result.balance)
                    val formatted = "${account.currencySymbol}${String.format("%.2f", result.balance)}"
                    _balanceSyncNotes.update { it + (account.id to "Synced from amarip.net • $formatted") }
                    if (!silent) {
                        callManager.emitMessage("Balance updated: $formatted")
                    }
                }
                is BalanceSyncResult.Failure -> {
                    _syncingBalanceIds.update { it - account.id }
                    _balanceNeedsVerifyIds.update { it + account.id }
                    _balanceSyncNotes.update { it + (account.id to result.reason) }
                    if (!silent) callManager.emitMessage(result.reason)
                }
                is BalanceSyncResult.NeedsWebEngine -> {
                    // Seamlessly hand off to hidden Chromium WebView so JS/AJAX login succeeds silently!
                    _balanceSyncNotes.update { it + (account.id to result.reason) }
                    _webFallbackAccount.value = account
                }
            }
        }
    }

    fun syncCdrFromAmarIp(account: SipAccountEntity? = null) {
        val target = account ?: accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull() ?: return
        if (_syncingBalanceIds.value.contains(target.id)) return
        _syncingBalanceIds.update { it + target.id }
        _balanceNeedsVerifyIds.update { it - target.id }
        _balanceSyncNotes.update { it + (target.id to "Loading balance & Recent CDR from amarip.net…") }
        _webFallbackAccount.value = target
    }

    fun onWebBalanceFound(
        account: SipAccountEntity,
        balance: Double,
        rawText: String,
        cdrRows: List<CdrRecord> = emptyList()
    ) {
        _webFallbackAccount.value = null
        _syncingBalanceIds.update { it - account.id }
        _balanceNeedsVerifyIds.update { it - account.id }
        if (cdrRows.isNotEmpty()) {
            _remoteCdrRows.value = cdrRows
        }
        viewModelScope.launch {
            repository.setBalance(account.id, balance)
            val formatted = "${account.currencySymbol}${String.format("%.2f", balance)}"
            val cdrSuffix = if (cdrRows.isNotEmpty()) " • ${cdrRows.size} CDR rows" else ""
            _balanceSyncNotes.update { it + (account.id to "Synced from amarip.net • $formatted$cdrSuffix") }
            callManager.emitMessage("Synced from amarip.net: $formatted$cdrSuffix")
        }
    }

    fun onWebSyncNeedsVerify(account: SipAccountEntity, reason: String) {
        _webFallbackAccount.value = null
        _syncingBalanceIds.update { it - account.id }
        _balanceNeedsVerifyIds.update { it + account.id }
        _balanceSyncNotes.update { it + (account.id to reason) }
    }

    fun syncActiveAccountBalanceOnLaunch() {
        val active = accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull() ?: return
        syncBalanceFromAmarIp(active, silent = true)
    }

    fun setActiveAccount(accountId: Long) {
        viewModelScope.launch {
            repository.setActiveAccount(accountId)
            callManager.ensureActiveAccountListening()
            callManager.emitMessage("Active SIP account updated")
        }
    }

    fun deleteAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            repository.deleteAccount(account)
            callManager.emitMessage("Deleted ${account.label}")
        }
    }

    fun topUpAccount(account: SipAccountEntity, amount: Double) {
        viewModelScope.launch {
            repository.topUpBalance(account.id, amount)
            callManager.emitMessage("Added ${account.currencySymbol}${String.format("%.2f", amount)} to ${account.label}")
        }
    }

    fun registerAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            val result = callManager.registerAccount(account, silent = false)
            if (result.success) {
                callManager.startForegroundServiceIfNeeded(true)
                syncBalanceFromAmarIp(account, silent = true)
            }
        }
    }

    fun pingAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            val result = callManager.sipEngine.pingServer(account)
            repository.updateRegistrationStatus(
                accountId = account.id,
                status = if (result.success) account.registrationStatus else SipRegistrationStatus.ERROR.name,
                message = result.message,
                latencyMs = result.latencyMs,
                registeredAt = account.lastRegisteredAt
            )
            callManager.emitMessage("${account.label}: ${result.message}")
        }
    }

    fun answerIncomingCall(hasMicPermission: Boolean) {
        callManager.answerIncomingCall(hasMicPermission)
    }

    fun declineIncomingCall() {
        callManager.declineIncomingCall()
    }

    fun placeSipCall(phoneNumber: String, displayName: String? = null, hasMicPermission: Boolean) {
        val activeAcc = accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull()
        if (activeAcc == null) {
            _selectedTab.value = MainTab.BALANCES
            callManager.emitMessage("Add a SIP account first to place VoIP calls")
            return
        }
        callManager.placeSipCall(activeAcc, phoneNumber, displayName, hasMicPermission)
    }

    fun endActiveCall() {
        callManager.endActiveCall()
    }

    fun toggleMute() = callManager.toggleMute()
    fun toggleSpeaker() = callManager.toggleSpeaker()
    fun toggleHold() = callManager.toggleHold()
    fun toggleRecording() = callManager.toggleRecording()
    fun toggleInCallKeypad() = callManager.toggleInCallKeypad()
    fun sendInCallDtmf(digit: Char) = callManager.sendInCallDtmf(digit)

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
                callManager.emitMessage("No system phone dialer available")
            }
        }
    }

    fun deleteCallLog(id: Long) {
        viewModelScope.launch {
            repository.deleteCallLogById(id)
            callManager.emitMessage("Call removed from history")
        }
    }

    fun clearAllCallLogs() {
        viewModelScope.launch {
            repository.clearAllCallLogs()
            callManager.emitMessage("Call history cleared")
        }
    }

    fun addOrUpdateContact(name: String, phoneNumber: String, isFavorite: Boolean) {
        if (phoneNumber.isBlank()) return
        viewModelScope.launch {
            repository.addOrUpdateContact(name, phoneNumber, isFavorite)
            callManager.emitMessage("Contact saved")
        }
    }

    fun toggleFavorite(contact: ContactEntity) {
        viewModelScope.launch { repository.toggleFavorite(contact) }
    }

    fun toggleFavoriteByNumber(phoneNumber: String, displayName: String) {
        viewModelScope.launch { repository.toggleFavoriteByNumber(phoneNumber, displayName) }
    }

    fun deleteContact(contact: ContactEntity) {
        viewModelScope.launch {
            repository.deleteContact(contact)
            callManager.emitMessage("Removed ${contact.name}")
        }
    }

    fun syncPhoneContacts() {
        viewModelScope.launch {
            val count = repository.syncDeviceContacts(getApplication())
            callManager.emitMessage(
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
}
