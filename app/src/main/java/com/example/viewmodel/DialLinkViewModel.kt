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
import com.example.data.local.extractPortalHost
import com.example.data.local.normalizePortalUrl
import com.example.data.remote.AmarIpBalanceFetcher
import com.example.data.remote.AppUpdateInfo
import com.example.data.remote.BalanceSyncResult
import com.example.sip.CallStatusPromptType
import com.example.sip.SipCallManager
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.ui.components.CdrRecord
import com.example.ui.components.avatarColorFor
import com.example.ui.components.avatarInitialFor
import com.example.ui.components.currentDayStartMs
import com.example.ui.components.formatDateGroupLabel
import com.example.ui.components.formatShortDuration
import com.example.ui.components.formatTimeOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class MainTab {
    RECENTS,
    CONTACTS,
    DIALPAD,
    BALANCES
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    CONTACTS("Contacts"),
    NON_SPAM("Non-spam"),
    SPAM("Spam"),
    RECORDINGS("Recordings"),
    SIP("SIP"),
    SIM("SIM"),
    BLOCKED("Blocked")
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

@Immutable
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
    val recordingPath: String? = null,
    val callerInfoLabel: String = "",
    val showFullScreenIncoming: Boolean = false,
    val isLikelySpam: Boolean = false,
    val isBluetoothConnected: Boolean = false,
    val isBluetoothOn: Boolean = false,
    val audioRouteLabel: String = "Earpiece",
    val waitingCallerName: String = "",
    val waitingCallerNumber: String = "",
    val waitingAccountLabel: String = "",
    val waitingIsLikelySpam: Boolean = false,
    val hasCallWaiting: Boolean = false,
    val callQualityLabel: String = "",
    val isLowDataActive: Boolean = false,
    val isCallQualityWeak: Boolean = false
) {
    val isVisible: Boolean
        get() = phase != CallPhase.IDLE && (phase != CallPhase.INCOMING || showFullScreenIncoming)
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

@Immutable
data class CallLogRowUi(
    val log: CallLogEntity,
    val displayTitle: String,
    val titleWithCount: String,
    val direction: CallDirection,
    val directionText: String,
    val metaLine: String,
    val carrierLabel: String,
    val avatarInitial: String,
    val avatarColor: Color,
    val isSavedContact: Boolean = true,
    val showLetterAvatar: Boolean = true,
    val isSpam: Boolean = false,
    val isBlocked: Boolean = false,
    val groupedCount: Int = 1,
    val groupedIds: List<Long> = listOf(log.id),
    val isFirstInGroup: Boolean = true,
    val isLastInGroup: Boolean = true
)

@Immutable
sealed interface RecentsListItem {
    val stableKey: String
    @Immutable
    data class Header(val label: String) : RecentsListItem {
        override val stableKey: String = "hdr_$label"
    }
    @Immutable
    data class ContactMatch(val model: ContactRowUi) : RecentsListItem {
        override val stableKey: String = "search_c_${model.entity.id}"
    }
    @Immutable
    data class Row(val model: CallLogRowUi) : RecentsListItem {
        override val stableKey: String = "log_${model.log.id}"
    }
}

@Immutable
data class ContactRowUi(
    val entity: ContactEntity,
    val displayName: String,
    val avatarInitial: String,
    val avatarColor: Color,
    val startsWithLetter: Boolean = true,
    val isFirstInGroup: Boolean = true,
    val isLastInGroup: Boolean = true
)

@Immutable
sealed interface ContactsListItem {
    val stableKey: String
    @Immutable
    data class Header(val letter: String) : ContactsListItem {
        override val stableKey: String = "sec_$letter"
    }
    @Immutable
    data class Row(val model: ContactRowUi) : ContactsListItem {
        override val stableKey: String = "c_${model.entity.id}"
    }
}

@Immutable
data class ContactsListState(
    val items: List<ContactsListItem> = emptyList(),
    val sectionIndexMap: Map<String, Int> = emptyMap()
)

private val ContactsWhitespaceRegex = Regex("\\s+")
private val AnalyticsDayFmt = object : ThreadLocal<java.text.SimpleDateFormat>() {
    override fun initialValue(): java.text.SimpleDateFormat =
        java.text.SimpleDateFormat("EEE", java.util.Locale.US)
}

private fun formatContactDisplayName(name: String, lastNameFirst: Boolean): String {
    if (!lastNameFirst) return name
    val parts = name.trim().split(ContactsWhitespaceRegex).filter { it.isNotEmpty() }
    return if (parts.size >= 2) "${parts.last()}, ${parts.dropLast(1).joinToString(" ")}" else name
}

private fun contactSortKey(name: String, sortByLastName: Boolean): String {
    val trimmed = name.trim()
    if (!sortByLastName) return trimmed.lowercase()
    val parts = trimmed.split(ContactsWhitespaceRegex).filter { it.isNotEmpty() }
    return if (parts.size >= 2) "${parts.last().lowercase()} ${trimmed.lowercase()}" else trimmed.lowercase()
}

private class FastNumberSet(numbers: Set<String>) {
    private val exact = HashSet<String>(numbers.size * 2)
    private val tail10 = HashSet<String>(numbers.size * 2)

    init {
        for (item in numbers) {
            val norm = com.example.data.local.PreferencesRepository.normalizeKey(item)
            if (norm.isNotEmpty()) {
                exact.add(norm)
                val digits = extractDigits(norm)
                if (digits.length >= 7) {
                    tail10.add(digits.takeLast(10))
                }
            }
        }
    }

    fun matches(norm: String, tail: String): Boolean {
        if (exact.isEmpty() || norm.isEmpty()) return false
        if (exact.contains(norm)) return true
        return tail.length >= 7 && tail10.contains(tail)
    }
}

private fun extractDigits(raw: String): String {
    var hasNonDigit = false
    for (i in 0 until raw.length) {
        if (!raw[i].isDigit()) {
            hasNonDigit = true
            break
        }
    }
    if (!hasNonDigit) return raw
    val sb = StringBuilder(raw.length)
    for (i in 0 until raw.length) {
        val c = raw[i]
        if (c.isDigit()) sb.append(c)
    }
    return sb.toString()
}

private fun matchesSearchQuery(
    displayName: String,
    phoneNumber: String,
    normalizedNumber: String,
    queryLower: String,
    queryDigits: String
): Boolean {
    if (queryLower.isEmpty()) return true
    if (displayName.contains(queryLower, ignoreCase = true)) return true
    if (phoneNumber.contains(queryLower, ignoreCase = true)) return true
    if (normalizedNumber.isNotEmpty() && normalizedNumber.contains(queryLower)) return true
    if (queryDigits.isNotEmpty()) {
        val phoneDigits = extractDigits(phoneNumber)
        if (phoneDigits.contains(queryDigits)) return true
    }
    return false
}

class DialLinkViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        const val MAX_SIP_ACCOUNTS = 3
    }

    private val callManager = SipCallManager.getInstance(application)
    private val repository = callManager.repository
    private val prefsRepo = callManager.prefsRepo
    private val amarIpFetcher = AmarIpBalanceFetcher()

    private val _accountsLoaded = MutableStateFlow(false)
    val accountsLoaded: StateFlow<Boolean> = _accountsLoaded.asStateFlow()

    private val _callLogsLoaded = MutableStateFlow(false)
    private val _recentsLoaded = MutableStateFlow(false)
    val recentsLoaded: StateFlow<Boolean> = _recentsLoaded.asStateFlow()

    val accounts: StateFlow<List<SipAccountEntity>> = repository.accounts
        .onEach { _accountsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogs
        .onEach { _callLogsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val contacts: StateFlow<List<ContactEntity>> = repository.contacts
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val favorites: StateFlow<List<ContactEntity>> = repository.favorites
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val preferences: StateFlow<AppPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val activeCall: StateFlow<ActiveCallState> = callManager.activeCall
    val snackbarMessage: SharedFlow<String> = callManager.snackbarMessage
    val updateCheckPopupEvent: SharedFlow<String> = callManager.updateCheckPopupEvent
    val exitToBackgroundEvents: SharedFlow<Unit> = callManager.exitToBackgroundEvents
    val serviceStatus: StateFlow<String> = callManager.serviceStatus
    val sipTraceLog: StateFlow<List<String>> = callManager.sipTraceLog
    val playingStatusPrompt: StateFlow<CallStatusPromptType?> = callManager.playingStatusPrompt
    val availableUpdate: StateFlow<AppUpdateInfo?> = callManager.availableUpdate
    val isCheckingUpdate: StateFlow<Boolean> = callManager.isCheckingUpdate
    val updateCheckStatusText: StateFlow<String?> = callManager.updateCheckStatusText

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

    @OptIn(FlowPreview::class)
    private val debouncedHistorySearch = historySearch
        .debounce { if (it.isBlank()) 0L else 60L }
        .distinctUntilChanged()

    @OptIn(FlowPreview::class)
    private val debouncedContactsSearch = contactsSearch
        .debounce { if (it.isBlank()) 0L else 60L }
        .distinctUntilChanged()

    val unseenMissedCount: StateFlow<Int> = combine(
        callLogs,
        preferences.map { it.missedBadgeSeenAt }.distinctUntilChanged()
    ) { logs, seenAt ->
        var count = 0
        for (i in 0 until logs.size) {
            val log = logs[i]
            if (log.timestamp > seenAt && log.direction == CallDirection.MISSED.name) {
                count++
            }
        }
        count
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val recentsListItems: StateFlow<List<RecentsListItem>> = combine(
        callLogs,
        contacts,
        debouncedHistorySearch,
        historyFilter,
        preferences.map { Triple(it.spamNumbers, it.blockedNumbers, it.lastNameFirst) }.distinctUntilChanged()
    ) { allLogs, contactList, query, filter, prefTriple ->
        val (spamSet, blockedSet, lastNameFirst) = prefTriple
        val trimmed = query.trim().lowercase()
        val queryDigits = extractDigits(trimmed)
        val savedKeys = HashSet<String>(contactList.size * 2)
        for (i in 0 until contactList.size) {
            val tail = contactList[i].normalizedNumber.takeLast(10)
            if (tail.isNotEmpty()) savedKeys.add(tail)
        }
        val fastSpam = FastNumberSet(spamSet)
        val fastBlocked = FastNumberSet(blockedSet)

        val matchingContacts = if (trimmed.isNotEmpty() && filter != HistoryFilter.SPAM && filter != HistoryFilter.BLOCKED && filter != HistoryFilter.RECORDINGS) {
            contactList.asSequence()
                .filter { c ->
                    matchesSearchQuery(
                        displayName = c.name,
                        phoneNumber = c.phoneNumber,
                        normalizedNumber = c.normalizedNumber,
                        queryLower = trimmed,
                        queryDigits = queryDigits
                    )
                }
                .sortedBy { it.name.lowercase() }
                .take(15)
                .map { c ->
                    val dName = formatContactDisplayName(c.name, lastNameFirst)
                    ContactRowUi(
                        entity = c,
                        displayName = dName,
                        avatarInitial = avatarInitialFor(c.name),
                        avatarColor = avatarColorFor(c.name),
                        startsWithLetter = c.name.trim().firstOrNull()?.isLetter() == true
                    )
                }
                .toList()
        } else {
            emptyList()
        }

        // Single-pass filter + metadata calculation on logs
        val filteredRows = ArrayList<CallLogRowUi>(allLogs.size)
        val todayStart = currentDayStartMs()
        val yesterdayStart = todayStart - 86_400_000L
        val logHeaders = ArrayList<String>(allLogs.size)
        val logKeys = ArrayList<String>(allLogs.size)

        for (i in 0 until allLogs.size) {
            val log = allLogs[i]
            if (trimmed.isNotEmpty() && !matchesSearchQuery(
                    displayName = log.displayName,
                    phoneNumber = log.phoneNumber,
                    normalizedNumber = "",
                    queryLower = trimmed,
                    queryDigits = queryDigits
                )
            ) continue

            val norm = com.example.data.local.PreferencesRepository.normalizeKey(log.phoneNumber)
            val digits = extractDigits(norm)
            val normTail = if (digits.length > 10) digits.substring(digits.length - 10) else digits
            val isSaved = (normTail.isNotEmpty() && savedKeys.contains(normTail)) ||
                (log.displayName.isNotBlank() && log.displayName != log.phoneNumber)
            val isSpam = fastSpam.matches(norm, normTail) ||
                com.example.data.local.PreferencesRepository.isHeuristicSpam(log.phoneNumber)
            val dir = log.directionEnum
            val isBlocked = dir == CallDirection.BLOCKED || fastBlocked.matches(norm, normTail)

            val matchesFilter = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.MISSED -> dir == CallDirection.MISSED
                HistoryFilter.CONTACTS -> isSaved
                HistoryFilter.NON_SPAM -> !isSpam && !isBlocked
                HistoryFilter.SPAM -> isSpam
                HistoryFilter.RECORDINGS -> !log.recordingPath.isNullOrBlank()
                HistoryFilter.BLOCKED -> isBlocked
                HistoryFilter.SIP -> log.callTypeEnum == CallTransportType.SIP
                HistoryFilter.SIM -> log.callTypeEnum == CallTransportType.SIM
            }
            if (!matchesFilter) continue

            val dirText = when (dir) {
                CallDirection.INCOMING -> "Received"
                CallDirection.OUTGOING -> "Outgoing"
                CallDirection.MISSED -> "Missed"
                CallDirection.BLOCKED -> "Blocked"
            }
            val title = log.displayName.ifBlank { log.phoneNumber }
            val durationPart = if (log.durationSeconds > 0 && dir != CallDirection.MISSED && dir != CallDirection.BLOCKED) {
                " • ${formatShortDuration(log.durationSeconds)}"
            } else {
                ""
            }
            val carrier = log.accountLabel.ifBlank {
                if (log.callTypeEnum == CallTransportType.SIM) "SIM" else "NxtSip"
            }
            val locationPrefix = if (isSpam) "Suspected spam" else if (!isSaved) "Mobile" else dirText
            logHeaders.add(formatDateGroupLabel(log.timestamp, todayStart, yesterdayStart))
            logKeys.add(normTail.ifEmpty { log.phoneNumber })
            filteredRows.add(
                CallLogRowUi(
                    log = log,
                    displayTitle = title,
                    titleWithCount = title,
                    direction = dir,
                    directionText = dirText,
                    metaLine = "$locationPrefix • ${formatTimeOnly(log.timestamp)}$durationPart",
                    carrierLabel = carrier,
                    avatarInitial = avatarInitialFor(title),
                    avatarColor = avatarColorFor(title),
                    isSavedContact = isSaved,
                    showLetterAvatar = isSaved && title.trim().firstOrNull()?.isLetter() == true,
                    isSpam = isSpam,
                    isBlocked = isBlocked,
                    groupedCount = 1
                )
            )
        }

        if (filteredRows.isEmpty() && matchingContacts.isEmpty()) return@combine emptyList()

        val out = ArrayList<RecentsListItem>(filteredRows.size + matchingContacts.size + 10)
        if (matchingContacts.isNotEmpty()) {
            out.add(RecentsListItem.Header("Contacts"))
            val lastMatchIdx = matchingContacts.lastIndex
            for (i in 0 until matchingContacts.size) {
                val cRow = matchingContacts[i].copy(
                    isFirstInGroup = i == 0,
                    isLastInGroup = i == lastMatchIdx
                )
                out.add(RecentsListItem.ContactMatch(cRow))
            }
        }

        var lastHeader: String? = null
        var idx = 0
        val total = filteredRows.size
        while (idx < total) {
            val baseRow = filteredRows[idx]
            val header = logHeaders[idx]
            if (header != lastHeader) {
                out.add(RecentsListItem.Header(header))
                lastHeader = header
            }
            var groupCount = 1
            val logKey = logKeys[idx]
            while (idx + groupCount < total) {
                val nextIdx = idx + groupCount
                if (logHeaders[nextIdx] == header && logKeys[nextIdx] == logKey && filteredRows[nextIdx].direction == baseRow.direction) {
                    groupCount++
                } else {
                    break
                }
            }
            val nextStartIdx = idx + groupCount
            val isFirstInGroup = out.lastOrNull() !is RecentsListItem.Row
            val isLastInGroup = nextStartIdx >= total || logHeaders[nextStartIdx] != header
            val titleWithCount = if (groupCount > 1) "${baseRow.displayTitle} ($groupCount)" else baseRow.displayTitle
            val groupedIds = ArrayList<Long>(groupCount)
            for (g in 0 until groupCount) {
                groupedIds.add(filteredRows[idx + g].log.id)
            }
            out.add(
                RecentsListItem.Row(
                    baseRow.copy(
                        groupedCount = groupCount,
                        groupedIds = groupedIds,
                        titleWithCount = titleWithCount,
                        isFirstInGroup = isFirstInGroup,
                        isLastInGroup = isLastInGroup
                    )
                )
            )
            idx = nextStartIdx
        }
        out
    }
        .flowOn(Dispatchers.Default)
        .onEach {
            if (_callLogsLoaded.value) {
                _recentsLoaded.value = true
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val contactsListState: StateFlow<ContactsListState> = combine(
        contacts,
        contactsFilter,
        debouncedContactsSearch,
        preferences.map { it.lastNameFirst to it.sortByLastName }.distinctUntilChanged()
    ) { list, filter, query, namePrefs ->
        val (lastNameFirst, sortByLastName) = namePrefs
        if (list.isEmpty()) return@combine ContactsListState()
        val trimmed = query.trim().lowercase()
        val queryDigits = extractDigits(trimmed)

        val displayRows = ArrayList<ContactRowUi>(list.size)
        for (i in 0 until list.size) {
            val c = list[i]
            if (filter == ContactsFilter.FAVORITES && !c.isFavorite) continue
            if (trimmed.isNotEmpty() && !matchesSearchQuery(
                    displayName = c.name,
                    phoneNumber = c.phoneNumber,
                    normalizedNumber = c.normalizedNumber,
                    queryLower = trimmed,
                    queryDigits = queryDigits
                )
            ) continue
            val dName = formatContactDisplayName(c.name, lastNameFirst)
            displayRows.add(
                ContactRowUi(
                    entity = c,
                    displayName = dName,
                    avatarInitial = avatarInitialFor(c.name),
                    avatarColor = avatarColorFor(c.name),
                    startsWithLetter = dName.trim().firstOrNull()?.isLetter() == true
                )
            )
        }
        if (displayRows.isEmpty()) return@combine ContactsListState()
        displayRows.sortBy { contactSortKey(it.entity.name, sortByLastName) }

        val out = ArrayList<ContactsListItem>(displayRows.size + 26)
        val indexMap = HashMap<String, Int>(28)
        val rowLetters = ArrayList<String>(displayRows.size)
        for (i in 0 until displayRows.size) {
            val row = displayRows[i]
            val keyStr = if (sortByLastName) {
                row.entity.name.trim().split(ContactsWhitespaceRegex).lastOrNull().orEmpty()
            } else {
                row.displayName.trim()
            }
            val first = if (keyStr.isEmpty()) '#' else keyStr[0].uppercaseChar()
            rowLetters.add(if (first.isLetter()) first.toString() else "...")
        }
        var lastLetter: String? = null
        val headerOffset = 2 // Search bar + Create new contact button before grouped sections
        for (i in 0 until displayRows.size) {
            val letter = rowLetters[i]
            val isFirstInGroup = letter != lastLetter
            if (isFirstInGroup) {
                indexMap[letter] = headerOffset + out.size
                out.add(ContactsListItem.Header(letter))
                lastLetter = letter
            }
            val isLastInGroup = i == displayRows.lastIndex || rowLetters[i + 1] != letter
            out.add(
                ContactsListItem.Row(
                    displayRows[i].copy(
                        isFirstInGroup = isFirstInGroup,
                        isLastInGroup = isLastInGroup
                    )
                )
            )
        }
        ContactsListState(items = out, sectionIndexMap = indexMap)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ContactsListState())

    private val indexedContacts = contacts.map { list ->
        list.map { contact ->
            Triple(contact, contact.normalizedNumber, toT9Digits(contact.name))
        }
    }.flowOn(Dispatchers.Default)

    private val suggestedContacts: StateFlow<List<ContactEntity>> = contacts.map { list ->
        if (list.size <= 4) {
            list.sortedWith(
                compareByDescending<ContactEntity> { it.callCount }
                    .thenByDescending { it.isFavorite }
                    .thenBy { it.name.lowercase() }
            )
        } else {
            val top = ArrayList<ContactEntity>(5)
            val comp = compareByDescending<ContactEntity> { it.callCount }
                .thenByDescending { it.isFavorite }
                .thenBy { it.name.lowercase() }
            for (i in 0 until list.size) {
                val c = list[i]
                if (top.size < 4 || comp.compare(c, top.last()) < 0) {
                    top.add(c)
                    top.sortWith(comp)
                    if (top.size > 4) top.removeAt(top.lastIndex)
                }
            }
            top
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dialpadMatches: StateFlow<List<ContactEntity>> = combine(
        indexedContacts,
        suggestedContacts,
        dialedNumber
    ) { indexed, suggested, digits ->
        val clean = digits.filter { it.isDigit() || it == '+' }
        if (clean.isEmpty()) {
            suggested
        } else {
            val onlyDigits = extractDigits(clean)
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
        callManager.onAppForegroundChanged(inForeground)
    }

    fun ensureBackgroundServiceRunning(hasAccounts: Boolean) {
        callManager.startForegroundServiceIfNeeded(hasAccounts)
    }

    fun checkForAppUpdate(manual: Boolean = false) {
        callManager.checkForAppUpdate(manual = manual)
    }

    fun dismissOptionalUpdate() {
        callManager.dismissOptionalUpdate()
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
        if (filter == HistoryFilter.MISSED) {
            markMissedSeen()
        }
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

    fun notifyMaxAccountsReached() {
        callManager.emitMessage("Maximum $MAX_SIP_ACCOUNTS SIP accounts allowed — delete one to add another")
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
        portalUrl: String = "",
        autoRegister: Boolean = true
    ) {
        viewModelScope.launch {
            if (existingId == 0L && accounts.value.size >= MAX_SIP_ACCOUNTS) {
                notifyMaxAccountsReached()
                return@launch
            }
            val existing = if (existingId > 0L) repository.getAccountById(existingId) else null
            val previousActiveId = accounts.value.firstOrNull { it.isActive }?.id
            val parsedUserUri = if (username.contains("@") || username.startsWith("sip:", ignoreCase = true) || username.startsWith("sips:", ignoreCase = true)) {
                com.example.data.local.parseSipUriInput(username)
            } else null
            val parsedDomainUri = com.example.data.local.parseSipUriInput(domain)
            val resolvedUsername = (parsedUserUri?.username ?: parsedDomainUri?.username ?: username).trim()
            val cleanDomain = (parsedDomainUri?.domain ?: parsedUserUri?.domain ?: domain).trim()
            val resolvedPort = (parsedDomainUri?.port ?: parsedUserUri?.port ?: port).coerceIn(1, 65535)
            val normalizedCustomPortal = com.example.data.local.normalizePortalUrl(portalUrl)
            val effectivePortal = normalizedCustomPortal.ifBlank {
                com.example.data.local.derivePortalUrlFromDomain(cleanDomain, label)
            }
            val derivedHost = extractPortalHost(effectivePortal)
            val providerName = com.example.data.local.detectProviderDisplayName(cleanDomain, label, effectivePortal)
            val fallbackLabel = when {
                providerName != null -> providerName
                derivedHost.isNotBlank() -> derivedHost
                cleanDomain.isNotBlank() -> cleanDomain
                else -> "SIP Account"
            }
            val resolvedCurrency = currencySymbol.trim().ifBlank {
                if (providerName == "AmarIP" || providerName == "ICC Talk") "৳" else preferences.value.currencySymbol
            }
            val shouldBeActive = setActive || accounts.value.isEmpty() || existing?.isActive == true
            val account = SipAccountEntity(
                id = existingId,
                label = label.trim().ifEmpty { fallbackLabel },
                username = resolvedUsername,
                domain = cleanDomain,
                port = resolvedPort,
                password = password,
                transport = if (transport.equals("TCP", ignoreCase = true)) "TCP" else if (transport.equals("UDP", ignoreCase = true)) "UDP" else "AUTO",
                preferredCodec = codec,
                balance = balance.coerceAtLeast(0.0),
                ratePerMinute = ratePerMinute.coerceAtLeast(0.0),
                currencySymbol = resolvedCurrency,
                isActive = shouldBeActive,
                registrationStatus = existing?.registrationStatus ?: SipRegistrationStatus.UNREGISTERED.name,
                lastStatusMessage = existing?.lastStatusMessage ?: if (shouldBeActive) "Ready to register" else "Standby • Tap to switch",
                lastLatencyMs = existing?.lastLatencyMs,
                lastRegisteredAt = existing?.lastRegisteredAt,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                portalUrl = normalizedCustomPortal
            )
            val savedId = repository.saveAccount(account, shouldBeActive)
            val finalAccount = account.copy(id = if (existingId > 0L) existingId else savedId)
            callManager.emitMessage("Saved ${finalAccount.label}")
            callManager.startForegroundServiceIfNeeded(true)

            val portalChanged = existing != null && existing.effectivePortalUrl != finalAccount.effectivePortalUrl
            if (shouldBeActive) {
                if (previousActiveId != finalAccount.id || portalChanged) {
                    _remoteCdrRows.value = emptyList()
                }
                if (autoRegister) {
                    if (previousActiveId != null && previousActiveId != finalAccount.id) {
                        callManager.switchToAccount(finalAccount, silent = false)
                    } else {
                        registerAccount(finalAccount)
                    }
                }
                if (finalAccount.effectivePortalUrl.isNotBlank() && finalAccount.password.isNotBlank()) {
                    syncBalanceFromAmarIp(finalAccount, silent = false)
                }
            }
        }
    }

    fun syncBalanceFromAmarIp(account: SipAccountEntity, silent: Boolean = false) {
        if (_syncingBalanceIds.value.contains(account.id)) return
        val portalUrl = account.effectivePortalUrl
        if (portalUrl.isBlank()) {
            val note = "Add your SIP domain & password to auto-sync"
            _balanceSyncNotes.update { it + (account.id to note) }
            if (!silent) callManager.emitMessage(note)
            return
        }
        val host = account.portalHost.ifBlank { "provider" }
        viewModelScope.launch {
            _syncingBalanceIds.update { it + account.id }
            _balanceNeedsVerifyIds.update { it - account.id }
            _balanceSyncNotes.update { it + (account.id to "Auto-syncing from $host…") }

            when (val result = amarIpFetcher.fetchBalance(account.username, account.password, portalUrl)) {
                is BalanceSyncResult.Success -> {
                    _syncingBalanceIds.update { it - account.id }
                    val rate = result.detectedRate
                    val currency = result.detectedCurrency?.takeIf { it.isNotBlank() } ?: account.currencySymbol
                    if (rate != null) {
                        repository.setBalanceRateAndCurrency(account.id, result.balance, rate, currency)
                    } else if (result.detectedCurrency != null) {
                        repository.setBalanceAndCurrency(account.id, result.balance, currency)
                    } else {
                        repository.setBalance(account.id, result.balance)
                    }
                    val formatted = "$currency${String.format("%.2f", result.balance)}"
                    val rateSuffix = if (rate != null) {
                        " • ${com.example.data.local.formatVoipRate(rate, currency, verbose = false)}"
                    } else ""
                    _balanceSyncNotes.update { it + (account.id to "Synced from $host • $formatted$rateSuffix") }
                    if (!silent) {
                        callManager.emitMessage("Synced: $formatted$rateSuffix")
                    }
                }
                is BalanceSyncResult.Failure -> {
                    _syncingBalanceIds.update { it - account.id }
                    _balanceNeedsVerifyIds.update { it - account.id }
                    _balanceSyncNotes.update { it + (account.id to result.reason) }
                    if (!silent) callManager.emitMessage(result.reason)
                }
                is BalanceSyncResult.NeedsWebEngine -> {
                    // Always finish auto-sync silently via hidden Chromium WebView (no manual Verify button)
                    _balanceSyncNotes.update { it + (account.id to "Auto-syncing balance, rate & CDR from $host…") }
                    _webFallbackAccount.value = account
                }
            }
        }
    }

    fun syncCdrFromAmarIp(account: SipAccountEntity? = null) {
        val target = account ?: accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull() ?: return
        if (_syncingBalanceIds.value.contains(target.id)) return
        val portalUrl = target.effectivePortalUrl
        if (portalUrl.isBlank()) {
            val note = "Add your SIP domain & password to auto-sync CDR"
            _balanceSyncNotes.update { it + (target.id to note) }
            callManager.emitMessage(note)
            return
        }
        val host = target.portalHost.ifBlank { "provider" }
        _syncingBalanceIds.update { it + target.id }
        _balanceNeedsVerifyIds.update { it - target.id }
        _balanceSyncNotes.update { it + (target.id to "Auto-syncing balance, rate & CDR from $host…") }
        _webFallbackAccount.value = target
    }

    fun onWebBalanceFound(
        account: SipAccountEntity,
        balance: Double,
        rawText: String,
        cdrRows: List<CdrRecord> = emptyList(),
        detectedRate: Double? = null,
        detectedCurrency: String? = null
    ) {
        _webFallbackAccount.value = null
        _syncingBalanceIds.update { it - account.id }
        _balanceNeedsVerifyIds.update { it - account.id }
        val activeId = accounts.value.firstOrNull { it.isActive }?.id ?: accounts.value.firstOrNull()?.id
        if (cdrRows.isNotEmpty() && activeId == account.id) {
            _remoteCdrRows.value = cdrRows
        }
        val finalRate = detectedRate ?: AmarIpBalanceFetcher.deriveRateFromCdr(cdrRows)
        val currency = detectedCurrency?.takeIf { it.isNotBlank() }
            ?: AmarIpBalanceFetcher.detectCurrencySymbol(rawText)
            ?: account.currencySymbol
        val host = account.portalHost.ifBlank { "provider" }
        viewModelScope.launch {
            if (finalRate != null) {
                repository.setBalanceRateAndCurrency(account.id, balance, finalRate, currency)
            } else if (currency != account.currencySymbol) {
                repository.setBalanceAndCurrency(account.id, balance, currency)
            } else {
                repository.setBalance(account.id, balance)
            }
            val formatted = "$currency${String.format("%.2f", balance)}"
            val rateSuffix = if (finalRate != null) {
                " • ${com.example.data.local.formatVoipRate(finalRate, currency, verbose = false)}"
            } else ""
            val cdrSuffix = if (cdrRows.isNotEmpty()) " • ${cdrRows.size} CDR rows" else ""
            _balanceSyncNotes.update { it + (account.id to "Synced from $host • $formatted$rateSuffix$cdrSuffix") }
            callManager.emitMessage("Synced from $host: $formatted$rateSuffix$cdrSuffix")
        }
    }

    fun onWebSyncNeedsVerify(account: SipAccountEntity, reason: String) {
        _webFallbackAccount.value = null
        _syncingBalanceIds.update { it - account.id }
        _balanceNeedsVerifyIds.update { it - account.id }
        _balanceSyncNotes.update { it + (account.id to reason) }
    }

    fun syncActiveAccountBalanceOnLaunch() {
        val active = accounts.value.firstOrNull { it.isActive } ?: accounts.value.firstOrNull() ?: return
        if (active.effectivePortalUrl.isNotBlank()) {
            syncBalanceFromAmarIp(active, silent = true)
        }
    }

    fun setActiveAccount(accountId: Long) {
        viewModelScope.launch {
            val target = accounts.value.firstOrNull { it.id == accountId } ?: return@launch
            if (target.isActive && target.statusEnum == SipRegistrationStatus.REGISTERED) {
                callManager.emitMessage("${target.label} is already online")
                return@launch
            }
            val switched = callManager.switchToAccount(target, silent = false)
            if (switched) {
                _webFallbackAccount.value = null
                _remoteCdrRows.value = emptyList()
                if (target.effectivePortalUrl.isNotBlank()) {
                    syncBalanceFromAmarIp(target.copy(isActive = true), silent = true)
                }
            }
        }
    }

    fun deleteAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            if (account.isActive) {
                _remoteCdrRows.value = emptyList()
            }
            if (_webFallbackAccount.value?.id == account.id) {
                _webFallbackAccount.value = null
            }
            repository.deleteAccount(account)
            callManager.onAccountDeleted(account)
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
            if (!account.isActive) {
                val switched = callManager.switchToAccount(account, silent = false)
                if (switched) {
                    _webFallbackAccount.value = null
                    _remoteCdrRows.value = emptyList()
                    if (account.effectivePortalUrl.isNotBlank()) {
                        syncBalanceFromAmarIp(account.copy(isActive = true), silent = true)
                    }
                }
                return@launch
            }
            val result = callManager.registerAccount(account, silent = false)
            if (result.success) {
                callManager.startForegroundServiceIfNeeded(true)
                if (account.effectivePortalUrl.isNotBlank()) {
                    syncBalanceFromAmarIp(account, silent = true)
                }
            }
        }
    }

    fun disconnectAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            callManager.disconnectAccount(account)
        }
    }

    fun connectAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            callManager.connectAccount(account)
            if (account.effectivePortalUrl.isNotBlank()) {
                syncBalanceFromAmarIp(account.copy(isActive = true), silent = true)
            }
        }
    }

    fun logoutActiveAccount() {
        _remoteCdrRows.value = emptyList()
        _webFallbackAccount.value = null
        callManager.logoutActiveAccount()
    }

    fun pingAccount(account: SipAccountEntity) {
        viewModelScope.launch {
            val result = callManager.pingAccount(account)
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

    fun openIncomingCallScreen() {
        callManager.showIncomingCallFullScreen()
    }

    fun onIncomingFullScreenShown() {
        callManager.onIncomingFullScreenShown()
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

    fun placeSipCallWithAccount(
        account: SipAccountEntity,
        phoneNumber: String,
        displayName: String? = null,
        hasMicPermission: Boolean
    ) {
        viewModelScope.launch {
            if (!account.isActive) {
                repository.setActiveAccount(account.id)
            }
            callManager.placeSipCall(account, phoneNumber, displayName, hasMicPermission)
        }
    }

    fun endActiveCall() {
        callManager.endActiveCall()
    }

    fun declineWaitingCall() = callManager.declineWaitingCall()

    fun endCurrentAndAnswerWaiting(hasMicPermission: Boolean) =
        callManager.endCurrentAndAnswerWaiting(hasMicPermission)

    fun toggleMute() = callManager.toggleMute()
    fun toggleSpeaker() = callManager.toggleSpeaker()
    fun toggleBluetooth() = callManager.toggleBluetooth()
    fun toggleHold() = callManager.toggleHold()
    fun toggleRecording() = callManager.toggleRecording()
    fun toggleInCallKeypad() = callManager.toggleInCallKeypad()
    fun sendInCallDtmf(digit: Char) = callManager.sendInCallDtmf(digit)

    fun markMissedSeen() {
        viewModelScope.launch {
            prefsRepo.setMissedBadgeSeenAt(System.currentTimeMillis())
        }
    }

    fun clearMissedCallNotifications() {
        callManager.clearMissedCallNotifications()
        markMissedSeen()
        callManager.emitMessage("Missed call alerts cleared")
    }

    fun placeSimCall(
        phoneNumber: String,
        displayName: String? = null,
        simSlot: com.example.telecom.SimSlotInfo? = null
    ) {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) return
        val app = getApplication<Application>()
        val simLabel = if (simSlot != null) {
            if (simSlot.carrierName.isNotBlank() && simSlot.carrierName != simSlot.label) {
                "${simSlot.label} • ${simSlot.carrierName}"
            } else {
                simSlot.label
            }
        } else {
            "SIM"
        }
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
                    accountLabel = simLabel,
                    codecUsed = "Carrier",
                    cost = 0.0,
                    currencySymbol = preferences.value.currencySymbol
                )
            )
            val directPlaced = com.example.telecom.SimCallHelper.placeSimCall(app, clean, simSlot)
            if (!directPlaced) {
                callManager.emitMessage("Allow Phone permission for direct SIM calling")
            }
        }
    }

    fun deleteCallLog(id: Long) {
        viewModelScope.launch {
            repository.deleteCallLogById(id)
            callManager.emitMessage("Call removed from history")
        }
    }

    fun deleteCallLogs(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.deleteCallLogsByIds(ids)
            callManager.emitMessage(
                if (ids.size > 1) "${ids.size} calls removed from history"
                else "Call removed from history"
            )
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

    fun updateContact(contact: ContactEntity, newName: String, newPhoneNumber: String, isFavorite: Boolean) {
        if (newPhoneNumber.isBlank()) return
        viewModelScope.launch {
            repository.updateContact(contact, newName, newPhoneNumber, isFavorite)
            callManager.emitMessage("Contact updated")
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

    fun syncPhoneContacts(silent: Boolean = false) {
        viewModelScope.launch {
            val count = repository.syncDeviceContacts(getApplication())
            if (!silent || count > 0) {
                callManager.emitMessage(
                    if (count > 0) "Imported $count phone contacts" else "Contacts are up to date"
                )
            }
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

    fun setLowData2gMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setLowData2gMode(enabled)
            callManager.applyLowDataPreference(enabled)
            callManager.emitMessage(
                if (enabled) "2G Data Saver Mode enabled (40ms voice framing)"
                else "Auto network quality mode enabled"
            )
        }
    }

    fun forceReconnectSip() {
        callManager.forceReconnectNow()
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

    fun setCallerIdEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCallerIdEnabled(enabled) }
    }

    fun setSpamProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSpamProtectionEnabled(enabled) }
    }

    fun setVibrateOnRing(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVibrateOnRing(enabled) }
    }

    fun setHapticDialpad(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHapticDialpad(enabled) }
    }

    fun setAssistedDialingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAssistedDialingEnabled(enabled) }
    }

    fun setDefaultCountryCode(code: String) {
        viewModelScope.launch { prefsRepo.setDefaultCountryCode(code) }
    }

    fun setVoicemailNumber(number: String) {
        viewModelScope.launch { prefsRepo.setVoicemailNumber(number) }
    }

    fun setLastNameFirst(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLastNameFirst(enabled) }
    }

    fun setSortByLastName(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSortByLastName(enabled) }
    }

    fun setIncomingCallGesture(gesture: String) {
        viewModelScope.launch { prefsRepo.setIncomingCallGesture(gesture) }
    }

    fun setCustomRingtone(uri: String, title: String) {
        viewModelScope.launch { prefsRepo.setCustomRingtone(uri, title) }
    }

    fun setTtyMode(mode: String) {
        viewModelScope.launch { prefsRepo.setTtyMode(mode) }
    }

    fun setHearingAidsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHearingAidsEnabled(enabled) }
    }

    fun setRttEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setRttEnabled(enabled) }
    }

    fun setNoiseReductionEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setNoiseReductionEnabled(enabled) }
    }

    fun setFlipToSilenceEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setFlipToSilenceEnabled(enabled) }
    }

    fun setContactRingtone(phoneNumber: String, uri: String, title: String) {
        viewModelScope.launch {
            prefsRepo.setContactRingtone(phoneNumber, uri, title)
            callManager.emitMessage(if (uri.isBlank()) "Reset contact ringtone" else "Contact ringtone updated")
        }
    }

    fun editNumberBeforeCall(number: String) {
        setDialedNumber(number)
        _selectedTab.value = MainTab.DIALPAD
    }

    fun blockNumber(number: String) {
        viewModelScope.launch {
            prefsRepo.blockNumber(number)
            callManager.emitMessage("Blocked $number")
        }
    }

    fun unblockNumber(number: String) {
        viewModelScope.launch {
            prefsRepo.unblockNumber(number)
            callManager.emitMessage("Unblocked $number")
        }
    }

    fun markSpam(number: String, isSpam: Boolean) {
        viewModelScope.launch {
            prefsRepo.markSpam(number, isSpam)
            callManager.emitMessage(if (isSpam) "Marked $number as spam" else "Removed $number from spam")
        }
    }

    fun saveQuickResponses(responses: List<String>) {
        viewModelScope.launch {
            prefsRepo.saveQuickResponses(responses)
            callManager.emitMessage("Quick responses saved")
        }
    }

    fun setSpeedDial(digit: Int, number: String) {
        viewModelScope.launch {
            prefsRepo.setSpeedDial(digit, number)
            callManager.emitMessage(
                if (number.isBlank()) "Cleared speed dial #$digit" else "Speed dial #$digit set to $number"
            )
        }
    }

    fun setAnnounceCallerMode(mode: String) {
        viewModelScope.launch { prefsRepo.setAnnounceCallerMode(mode) }
    }

    fun setAnnounceRepeat(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAnnounceRepeat(enabled) }
    }

    fun setAnnounceMissedCalls(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAnnounceMissedCalls(enabled) }
    }

    fun setFlashOnIncomingCall(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setFlashOnIncomingCall(enabled) }
    }

    fun setBlockUnknownNumbers(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockUnknownNumbers(enabled) }
    }

    fun setBlockPrivateNumbers(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBlockPrivateNumbers(enabled) }
    }

    fun setAutoAnswerSeconds(seconds: Int) {
        viewModelScope.launch { prefsRepo.setAutoAnswerSeconds(seconds) }
    }

    fun setAutoRedialOnBusy(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoRedialOnBusy(enabled) }
    }

    fun setCallRecordingAnnouncement(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCallRecordingAnnouncement(enabled) }
    }

    fun setAutoRouteBluetooth(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoRouteBluetooth(enabled) }
    }

    fun setLargeCallButtons(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLargeCallButtons(enabled) }
    }

    fun setMissedCallReminderMinutes(minutes: Int) {
        viewModelScope.launch { prefsRepo.setMissedCallReminderMinutes(minutes) }
    }

    fun setSwitchedOffMode(enabled: Boolean) {
        callManager.setSwitchedOffMode(enabled)
    }

    fun setCallWaitingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCallWaitingEnabled(enabled) }
    }

    fun setCallStatusVoicePromptsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCallStatusVoicePromptsEnabled(enabled) }
    }

    fun setAskCallingAccountEveryTime(ask: Boolean) {
        viewModelScope.launch { prefsRepo.setAskCallingAccountEveryTime(ask) }
    }

    fun setAppLanguage(languageCode: String) {
        com.example.data.local.LocaleHelper.persistLanguage(getApplication(), languageCode)
        viewModelScope.launch { prefsRepo.setAppLanguage(languageCode) }
    }

    fun setVibrateOnNotifications(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVibrateOnNotifications(enabled) }
    }

    fun setNotificationSound(uri: String, title: String) {
        viewModelScope.launch { prefsRepo.setNotificationSound(uri, title) }
    }

    fun setCodecPriorityMode(mode: String) {
        viewModelScope.launch { prefsRepo.setCodecPriorityMode(mode) }
    }

    fun setCodecOrder(order: List<String>) {
        viewModelScope.launch { prefsRepo.setCodecOrder(order) }
    }

    fun setEchoCancellationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setEchoCancellationEnabled(enabled) }
    }

    fun setAutoGainControlEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoGainControlEnabled(enabled) }
    }

    fun setPacketCycleMs(cycleMs: Int) {
        viewModelScope.launch { prefsRepo.setPacketCycleMs(cycleMs) }
    }

    fun setDtmfMode(mode: String) {
        viewModelScope.launch { prefsRepo.setDtmfMode(mode) }
    }

    fun toggleStatusPromptPreview(type: CallStatusPromptType) {
        callManager.toggleStatusPromptPreview(type)
    }

    fun saveCallingCard(card: com.example.data.local.CallingCard) {
        viewModelScope.launch {
            prefsRepo.saveCallingCard(card)
            callManager.emitMessage("Calling card saved")
        }
    }

    fun deleteCallingCard(key: String) {
        viewModelScope.launch {
            prefsRepo.deleteCallingCard(key)
            callManager.emitMessage("Calling card removed")
        }
    }

    fun emitMessage(message: String) {
        callManager.emitMessage(message)
    }

    fun computeAnalytics(logs: List<CallLogEntity>): CallAnalytics {
        val total = logs.size
        val missed = logs.count { it.directionEnum == CallDirection.MISSED }
        val sip = logs.count { it.callTypeEnum == CallTransportType.SIP }
        val sim = logs.count { it.callTypeEnum == CallTransportType.SIM }
        val duration = logs.sumOf { it.durationSeconds }
        val spent = logs.sumOf { it.cost }

        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val fmt = AnalyticsDayFmt.get()
        val dayStarts = LongArray(7)
        val dayLabels = Array(7) { "" }
        for (i in 0 until 7) {
            val offset = 6 - i
            val dayCal = (cal.clone() as java.util.Calendar).apply {
                add(java.util.Calendar.DAY_OF_YEAR, -offset)
            }
            dayStarts[i] = dayCal.timeInMillis
            dayLabels[i] = fmt?.format(dayCal.time).orEmpty()
        }
        val counts = IntArray(7)
        for (log in logs) {
            val ts = log.timestamp
            if (ts < dayStarts[0]) continue
            for (i in 6 downTo 0) {
                if (ts >= dayStarts[i]) {
                    counts[i]++
                    break
                }
            }
        }
        val dayBuckets = (0 until 7).map { i -> dayLabels[i] to counts[i] }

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
