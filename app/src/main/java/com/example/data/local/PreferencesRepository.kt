package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dialLinkPrefs: DataStore<Preferences> by preferencesDataStore(name = "diallink_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Immutable
data class ContactRingtone(
    val phoneKey: String,
    val uri: String,
    val title: String
)

@Immutable
data class AppPreferences(
    val currencySymbol: String = "৳",
    val defaultCodec: String = "PCMU",
    val dtmfTonesEnabled: Boolean = true,
    val autoRecordCalls: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPreset: Int = 0,
    val callerIdEnabled: Boolean = true,
    val spamProtectionEnabled: Boolean = true,
    val vibrateOnRing: Boolean = true,
    val hapticDialpad: Boolean = true,
    val assistedDialingEnabled: Boolean = false,
    val defaultCountryCode: String = "+880",
    val voicemailNumber: String = "*97",
    val lastNameFirst: Boolean = false,
    val sortByLastName: Boolean = false,
    val incomingCallGesture: String = "TAP", // "TAP" or "SWIPE"
    val customRingtoneUri: String = "",
    val customRingtoneTitle: String = "Phone default ringtone",
    val notificationSoundUri: String = "",
    val notificationSoundTitle: String = "Phone default sound",
    val vibrateOnNotifications: Boolean = true,
    val askCallingAccountEveryTime: Boolean = false,
    val appLanguage: String = "SYSTEM", // "SYSTEM", "EN", "BN"
    val codecPriorityMode: String = "AUTO", // "AUTO", "HD_ONLY", "DATA_SAVER", "MANUAL"
    val codecOrder: List<String> = listOf("PCMU", "PCMA"),
    val echoCancellationEnabled: Boolean = true,
    val autoGainControlEnabled: Boolean = true,
    val packetCycleMs: Int = 20, // 10, 20, 30, 40
    val dtmfMode: String = "RFC2833", // "RFC2833", "SIP_INFO", "IN_BAND"
    val ttyMode: String = "OFF", // "OFF", "FULL", "HCO", "VCO"
    val hearingAidsEnabled: Boolean = false,
    val rttEnabled: Boolean = false,
    val noiseReductionEnabled: Boolean = true,
    val flipToSilenceEnabled: Boolean = false,
    val contactRingtones: Map<String, ContactRingtone> = emptyMap(),
    val blockedNumbers: Set<String> = emptySet(),
    val spamNumbers: Set<String> = emptySet(),
    val quickResponses: List<String> = DEFAULT_QUICK_RESPONSES,
    val speedDialMap: Map<Int, String> = emptyMap(),
    val announceCallerMode: String = "OFF",
    val announceRepeat: Boolean = true,
    val announceMissedCalls: Boolean = false,
    val flashOnIncomingCall: Boolean = false,
    val blockUnknownNumbers: Boolean = false,
    val blockPrivateNumbers: Boolean = false,
    val autoAnswerSeconds: Int = 0,
    val autoRedialOnBusy: Boolean = false,
    val callRecordingAnnouncement: Boolean = false,
    val autoRouteBluetooth: Boolean = true,
    val largeCallButtons: Boolean = false,
    val missedCallReminderMinutes: Int = 0,
    val missedBadgeSeenAt: Long = 0L,
    val callingCards: Map<String, CallingCard> = emptyMap(),
    val lowData2gMode: Boolean = false,
    val switchedOffMode: Boolean = false,
    val callWaitingEnabled: Boolean = true,
    val callStatusVoicePromptsEnabled: Boolean = true
)

val DEFAULT_QUICK_RESPONSES = listOf(
    "Can't talk right now. What's up?",
    "I'll call you right back.",
    "I'm in a meeting, text me please.",
    "Can I call you later?"
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val DEFAULT_CODEC = stringPreferencesKey("default_codec")
        val DTMF_TONES = booleanPreferencesKey("dtmf_tones")
        val AUTO_RECORD = booleanPreferencesKey("auto_record")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val CALLER_ID_ENABLED = booleanPreferencesKey("caller_id_enabled")
        val SPAM_PROTECTION_ENABLED = booleanPreferencesKey("spam_protection_enabled")
        val VIBRATE_ON_RING = booleanPreferencesKey("vibrate_on_ring")
        val HAPTIC_DIALPAD = booleanPreferencesKey("haptic_dialpad")
        val ASSISTED_DIALING_ENABLED = booleanPreferencesKey("assisted_dialing_enabled")
        val DEFAULT_COUNTRY_CODE = stringPreferencesKey("default_country_code")
        val VOICEMAIL_NUMBER = stringPreferencesKey("voicemail_number")
        val LAST_NAME_FIRST = booleanPreferencesKey("last_name_first")
        val SORT_BY_LAST_NAME = booleanPreferencesKey("sort_by_last_name")
        val INCOMING_CALL_GESTURE = stringPreferencesKey("incoming_call_gesture")
        val CUSTOM_RINGTONE_URI = stringPreferencesKey("custom_ringtone_uri")
        val CUSTOM_RINGTONE_TITLE = stringPreferencesKey("custom_ringtone_title")
        val NOTIFICATION_SOUND_URI = stringPreferencesKey("notification_sound_uri")
        val NOTIFICATION_SOUND_TITLE = stringPreferencesKey("notification_sound_title")
        val VIBRATE_ON_NOTIFICATIONS = booleanPreferencesKey("vibrate_on_notifications")
        val ASK_CALLING_ACCOUNT = booleanPreferencesKey("ask_calling_account_every_time")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val CODEC_PRIORITY_MODE = stringPreferencesKey("codec_priority_mode")
        val CODEC_ORDER = stringPreferencesKey("codec_order")
        val ECHO_CANCELLATION = booleanPreferencesKey("echo_cancellation_enabled")
        val AUTO_GAIN_CONTROL = booleanPreferencesKey("auto_gain_control_enabled")
        val PACKET_CYCLE_MS = stringPreferencesKey("packet_cycle_ms")
        val DTMF_MODE = stringPreferencesKey("dtmf_mode")
        val TTY_MODE = stringPreferencesKey("tty_mode")
        val HEARING_AIDS_ENABLED = booleanPreferencesKey("hearing_aids_enabled")
        val RTT_ENABLED = booleanPreferencesKey("rtt_enabled")
        val NOISE_REDUCTION_ENABLED = booleanPreferencesKey("noise_reduction_enabled")
        val FLIP_TO_SILENCE_ENABLED = booleanPreferencesKey("flip_to_silence_enabled")
        val CONTACT_RINGTONES = stringPreferencesKey("contact_ringtones_json")
        val BLOCKED_NUMBERS = stringPreferencesKey("blocked_numbers")
        val SPAM_NUMBERS = stringPreferencesKey("spam_numbers")
        val QUICK_RESPONSES = stringPreferencesKey("quick_responses")
        val SPEED_DIAL = stringPreferencesKey("speed_dial")
        val ANNOUNCE_MODE = stringPreferencesKey("announce_caller_mode")
        val ANNOUNCE_REPEAT = booleanPreferencesKey("announce_repeat")
        val ANNOUNCE_MISSED = booleanPreferencesKey("announce_missed_calls")
        val FLASH_ON_CALL = booleanPreferencesKey("flash_on_incoming_call")
        val BLOCK_UNKNOWN = booleanPreferencesKey("block_unknown_numbers")
        val BLOCK_PRIVATE = booleanPreferencesKey("block_private_numbers")
        val AUTO_ANSWER_SEC = stringPreferencesKey("auto_answer_seconds")
        val AUTO_REDIAL_BUSY = booleanPreferencesKey("auto_redial_on_busy")
        val RECORDING_ANNOUNCE = booleanPreferencesKey("recording_announcement")
        val AUTO_ROUTE_BT = booleanPreferencesKey("auto_route_bluetooth")
        val LARGE_CALL_BUTTONS = booleanPreferencesKey("large_call_buttons")
        val MISSED_REMINDER_MIN = stringPreferencesKey("missed_reminder_minutes")
        val MISSED_BADGE_SEEN_AT = stringPreferencesKey("missed_badge_seen_at")
        val CALLING_CARDS = stringPreferencesKey("calling_cards_json")
        val LOW_DATA_2G_MODE = booleanPreferencesKey("low_data_2g_mode")
        val SWITCHED_OFF_MODE = booleanPreferencesKey("switched_off_mode")
        val CALL_WAITING_ENABLED = booleanPreferencesKey("call_waiting_enabled")
        val CALL_STATUS_VOICE_PROMPTS = booleanPreferencesKey("call_status_voice_prompts_enabled")
    }

    val preferences: Flow<AppPreferences> = context.dialLinkPrefs.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val preset = prefs[Keys.ACCENT_PRESET]?.toIntOrNull() ?: 0
        val blocked = decodeSet(prefs[Keys.BLOCKED_NUMBERS])
        val spam = decodeSet(prefs[Keys.SPAM_NUMBERS])
        val quick = prefs[Keys.QUICK_RESPONSES]
            ?.split("\n")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_QUICK_RESPONSES
        val speedDial = decodeSpeedDial(prefs[Keys.SPEED_DIAL])
        AppPreferences(
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "৳",
            defaultCodec = prefs[Keys.DEFAULT_CODEC] ?: "PCMU",
            dtmfTonesEnabled = prefs[Keys.DTMF_TONES] ?: true,
            autoRecordCalls = prefs[Keys.AUTO_RECORD] ?: false,
            themeMode = theme,
            accentPreset = preset,
            callerIdEnabled = prefs[Keys.CALLER_ID_ENABLED] ?: true,
            spamProtectionEnabled = prefs[Keys.SPAM_PROTECTION_ENABLED] ?: true,
            vibrateOnRing = prefs[Keys.VIBRATE_ON_RING] ?: true,
            hapticDialpad = prefs[Keys.HAPTIC_DIALPAD] ?: true,
            assistedDialingEnabled = prefs[Keys.ASSISTED_DIALING_ENABLED] ?: false,
            defaultCountryCode = prefs[Keys.DEFAULT_COUNTRY_CODE] ?: "+880",
            voicemailNumber = prefs[Keys.VOICEMAIL_NUMBER] ?: "*97",
            lastNameFirst = prefs[Keys.LAST_NAME_FIRST] ?: false,
            sortByLastName = prefs[Keys.SORT_BY_LAST_NAME] ?: false,
            incomingCallGesture = prefs[Keys.INCOMING_CALL_GESTURE] ?: "TAP",
            customRingtoneUri = prefs[Keys.CUSTOM_RINGTONE_URI] ?: "",
            customRingtoneTitle = prefs[Keys.CUSTOM_RINGTONE_TITLE] ?: "Phone default ringtone",
            notificationSoundUri = prefs[Keys.NOTIFICATION_SOUND_URI] ?: "",
            notificationSoundTitle = prefs[Keys.NOTIFICATION_SOUND_TITLE] ?: "Phone default sound",
            vibrateOnNotifications = prefs[Keys.VIBRATE_ON_NOTIFICATIONS] ?: true,
            askCallingAccountEveryTime = prefs[Keys.ASK_CALLING_ACCOUNT] ?: false,
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "SYSTEM",
            codecPriorityMode = prefs[Keys.CODEC_PRIORITY_MODE] ?: "AUTO",
            codecOrder = decodeCodecOrder(prefs[Keys.CODEC_ORDER]),
            echoCancellationEnabled = prefs[Keys.ECHO_CANCELLATION] ?: true,
            autoGainControlEnabled = prefs[Keys.AUTO_GAIN_CONTROL] ?: true,
            packetCycleMs = (prefs[Keys.PACKET_CYCLE_MS]?.toIntOrNull() ?: 20).let {
                if (it in setOf(10, 20, 30, 40)) it else 20
            },
            dtmfMode = prefs[Keys.DTMF_MODE] ?: "RFC2833",
            ttyMode = prefs[Keys.TTY_MODE] ?: "OFF",
            hearingAidsEnabled = prefs[Keys.HEARING_AIDS_ENABLED] ?: false,
            rttEnabled = prefs[Keys.RTT_ENABLED] ?: false,
            noiseReductionEnabled = prefs[Keys.NOISE_REDUCTION_ENABLED] ?: true,
            flipToSilenceEnabled = prefs[Keys.FLIP_TO_SILENCE_ENABLED] ?: false,
            contactRingtones = decodeContactRingtones(prefs[Keys.CONTACT_RINGTONES]),
            blockedNumbers = blocked,
            spamNumbers = spam,
            quickResponses = quick,
            speedDialMap = speedDial,
            announceCallerMode = prefs[Keys.ANNOUNCE_MODE] ?: "OFF",
            announceRepeat = prefs[Keys.ANNOUNCE_REPEAT] ?: true,
            announceMissedCalls = prefs[Keys.ANNOUNCE_MISSED] ?: false,
            flashOnIncomingCall = prefs[Keys.FLASH_ON_CALL] ?: false,
            blockUnknownNumbers = prefs[Keys.BLOCK_UNKNOWN] ?: false,
            blockPrivateNumbers = prefs[Keys.BLOCK_PRIVATE] ?: false,
            autoAnswerSeconds = prefs[Keys.AUTO_ANSWER_SEC]?.toIntOrNull() ?: 0,
            autoRedialOnBusy = prefs[Keys.AUTO_REDIAL_BUSY] ?: false,
            callRecordingAnnouncement = prefs[Keys.RECORDING_ANNOUNCE] ?: false,
            autoRouteBluetooth = prefs[Keys.AUTO_ROUTE_BT] ?: true,
            largeCallButtons = prefs[Keys.LARGE_CALL_BUTTONS] ?: false,
            missedCallReminderMinutes = prefs[Keys.MISSED_REMINDER_MIN]?.toIntOrNull() ?: 0,
            missedBadgeSeenAt = prefs[Keys.MISSED_BADGE_SEEN_AT]?.toLongOrNull() ?: 0L,
            callingCards = CallingCardCodec.decode(prefs[Keys.CALLING_CARDS]),
            lowData2gMode = prefs[Keys.LOW_DATA_2G_MODE] ?: false,
            switchedOffMode = prefs[Keys.SWITCHED_OFF_MODE] ?: false,
            callWaitingEnabled = prefs[Keys.CALL_WAITING_ENABLED] ?: true,
            callStatusVoicePromptsEnabled = prefs[Keys.CALL_STATUS_VOICE_PROMPTS] ?: true
        )
    }

    suspend fun setCurrencySymbol(symbol: String) {
        context.dialLinkPrefs.edit { it[Keys.CURRENCY_SYMBOL] = symbol }
    }

    suspend fun setDefaultCodec(codec: String) {
        context.dialLinkPrefs.edit { it[Keys.DEFAULT_CODEC] = codec }
    }

    suspend fun setDtmfTonesEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.DTMF_TONES] = enabled }
    }

    suspend fun setAutoRecordCalls(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_RECORD] = enabled }
    }

    suspend fun setLowData2gMode(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.LOW_DATA_2G_MODE] = enabled }
    }

    suspend fun setSwitchedOffMode(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.SWITCHED_OFF_MODE] = enabled }
    }

    suspend fun setCallWaitingEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.CALL_WAITING_ENABLED] = enabled }
    }

    suspend fun setCallStatusVoicePromptsEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.CALL_STATUS_VOICE_PROMPTS] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dialLinkPrefs.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun cycleAccentPreset(current: Int) {
        context.dialLinkPrefs.edit { it[Keys.ACCENT_PRESET] = ((current + 1) % 3).toString() }
    }

    suspend fun setCallerIdEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.CALLER_ID_ENABLED] = enabled }
    }

    suspend fun setSpamProtectionEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.SPAM_PROTECTION_ENABLED] = enabled }
    }

    suspend fun setVibrateOnRing(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.VIBRATE_ON_RING] = enabled }
    }

    suspend fun setHapticDialpad(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.HAPTIC_DIALPAD] = enabled }
    }

    suspend fun setAssistedDialingEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.ASSISTED_DIALING_ENABLED] = enabled }
    }

    suspend fun setDefaultCountryCode(code: String) {
        val clean = code.trim().let { if (it.startsWith("+") || it.isEmpty()) it else "+$it" }
        context.dialLinkPrefs.edit { it[Keys.DEFAULT_COUNTRY_CODE] = clean }
    }

    suspend fun setVoicemailNumber(number: String) {
        context.dialLinkPrefs.edit { it[Keys.VOICEMAIL_NUMBER] = number.trim() }
    }

    suspend fun setLastNameFirst(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.LAST_NAME_FIRST] = enabled }
    }

    suspend fun setSortByLastName(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.SORT_BY_LAST_NAME] = enabled }
    }

    suspend fun setIncomingCallGesture(gesture: String) {
        context.dialLinkPrefs.edit { it[Keys.INCOMING_CALL_GESTURE] = gesture }
    }

    suspend fun setCustomRingtone(uri: String, title: String) {
        context.dialLinkPrefs.edit {
            it[Keys.CUSTOM_RINGTONE_URI] = uri
            it[Keys.CUSTOM_RINGTONE_TITLE] = title.ifBlank { "Phone default ringtone" }
        }
    }

    suspend fun setNotificationSound(uri: String, title: String) {
        context.dialLinkPrefs.edit {
            it[Keys.NOTIFICATION_SOUND_URI] = uri
            it[Keys.NOTIFICATION_SOUND_TITLE] = title.ifBlank { "Phone default sound" }
        }
    }

    suspend fun setVibrateOnNotifications(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.VIBRATE_ON_NOTIFICATIONS] = enabled }
    }

    suspend fun setAskCallingAccountEveryTime(ask: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.ASK_CALLING_ACCOUNT] = ask }
    }

    suspend fun setAppLanguage(languageCode: String) {
        context.dialLinkPrefs.edit { it[Keys.APP_LANGUAGE] = languageCode.uppercase() }
    }

    suspend fun setCodecPriorityMode(mode: String) {
        context.dialLinkPrefs.edit { it[Keys.CODEC_PRIORITY_MODE] = mode.uppercase() }
    }

    suspend fun setCodecOrder(order: List<String>) {
        val clean = order.map { it.uppercase().trim() }.filter { it == "PCMU" || it == "PCMA" }.distinct()
            .let { if (it.size < 2) listOf("PCMU", "PCMA") else it }
        context.dialLinkPrefs.edit { it[Keys.CODEC_ORDER] = clean.joinToString(",") }
    }

    suspend fun setEchoCancellationEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.ECHO_CANCELLATION] = enabled }
    }

    suspend fun setAutoGainControlEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_GAIN_CONTROL] = enabled }
    }

    suspend fun setPacketCycleMs(ms: Int) {
        val valid = if (ms in setOf(10, 20, 30, 40)) ms else 20
        context.dialLinkPrefs.edit { it[Keys.PACKET_CYCLE_MS] = valid.toString() }
    }

    suspend fun setDtmfMode(mode: String) {
        context.dialLinkPrefs.edit { it[Keys.DTMF_MODE] = mode.uppercase() }
    }

    suspend fun setTtyMode(mode: String) {
        context.dialLinkPrefs.edit { it[Keys.TTY_MODE] = mode }
    }

    suspend fun setHearingAidsEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.HEARING_AIDS_ENABLED] = enabled }
    }

    suspend fun setRttEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.RTT_ENABLED] = enabled }
    }

    suspend fun setNoiseReductionEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.NOISE_REDUCTION_ENABLED] = enabled }
    }

    suspend fun setFlipToSilenceEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.FLIP_TO_SILENCE_ENABLED] = enabled }
    }

    suspend fun setContactRingtone(phoneNumber: String, uri: String, title: String) {
        val key = CallingCardCodec.normalizeCardKey(phoneNumber)
        if (key.isBlank()) return
        context.dialLinkPrefs.edit { prefs ->
            val current = decodeContactRingtones(prefs[Keys.CONTACT_RINGTONES]).toMutableMap()
            if (uri.isBlank()) {
                current.remove(key)
            } else {
                current[key] = ContactRingtone(key, uri, title.ifBlank { "Custom ringtone" })
            }
            prefs[Keys.CONTACT_RINGTONES] = encodeContactRingtones(current)
        }
    }

    suspend fun blockNumber(rawNumber: String) {
        val norm = normalizeKey(rawNumber)
        if (norm.isBlank()) return
        context.dialLinkPrefs.edit { prefs ->
            val current = decodeSet(prefs[Keys.BLOCKED_NUMBERS]).toMutableSet()
            current.add(norm)
            prefs[Keys.BLOCKED_NUMBERS] = encodeSet(current)
        }
    }

    suspend fun unblockNumber(rawNumber: String) {
        val norm = normalizeKey(rawNumber)
        context.dialLinkPrefs.edit { prefs ->
            val current = decodeSet(prefs[Keys.BLOCKED_NUMBERS]).toMutableSet()
            current.removeAll { it == norm || (norm.length >= 7 && it.takeLast(10) == norm.takeLast(10)) }
            prefs[Keys.BLOCKED_NUMBERS] = encodeSet(current)
        }
    }

    suspend fun markSpam(rawNumber: String, isSpam: Boolean) {
        val norm = normalizeKey(rawNumber)
        if (norm.isBlank()) return
        context.dialLinkPrefs.edit { prefs ->
            val current = decodeSet(prefs[Keys.SPAM_NUMBERS]).toMutableSet()
            if (isSpam) {
                current.add(norm)
            } else {
                current.removeAll { it == norm || (norm.length >= 7 && it.takeLast(10) == norm.takeLast(10)) }
            }
            prefs[Keys.SPAM_NUMBERS] = encodeSet(current)
        }
    }

    suspend fun saveQuickResponses(responses: List<String>) {
        val clean = responses.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
        context.dialLinkPrefs.edit { prefs ->
            prefs[Keys.QUICK_RESPONSES] = clean.ifEmpty { DEFAULT_QUICK_RESPONSES }.joinToString("\n")
        }
    }

    suspend fun setSpeedDial(digit: Int, phoneNumber: String) {
        if (digit !in 2..9) return
        val clean = phoneNumber.trim()
        context.dialLinkPrefs.edit { prefs ->
            val current = decodeSpeedDial(prefs[Keys.SPEED_DIAL]).toMutableMap()
            if (clean.isBlank()) {
                current.remove(digit)
            } else {
                current[digit] = clean
            }
            prefs[Keys.SPEED_DIAL] = current.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }
        }
    }

    suspend fun setAnnounceCallerMode(mode: String) {
        context.dialLinkPrefs.edit { it[Keys.ANNOUNCE_MODE] = mode }
    }

    suspend fun setAnnounceRepeat(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.ANNOUNCE_REPEAT] = enabled }
    }

    suspend fun setAnnounceMissedCalls(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.ANNOUNCE_MISSED] = enabled }
    }

    suspend fun setFlashOnIncomingCall(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.FLASH_ON_CALL] = enabled }
    }

    suspend fun setBlockUnknownNumbers(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.BLOCK_UNKNOWN] = enabled }
    }

    suspend fun setBlockPrivateNumbers(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.BLOCK_PRIVATE] = enabled }
    }

    suspend fun setAutoAnswerSeconds(seconds: Int) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_ANSWER_SEC] = seconds.coerceIn(0, 15).toString() }
    }

    suspend fun setAutoRedialOnBusy(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_REDIAL_BUSY] = enabled }
    }

    suspend fun setCallRecordingAnnouncement(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.RECORDING_ANNOUNCE] = enabled }
    }

    suspend fun setAutoRouteBluetooth(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_ROUTE_BT] = enabled }
    }

    suspend fun setLargeCallButtons(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.LARGE_CALL_BUTTONS] = enabled }
    }

    suspend fun setMissedCallReminderMinutes(minutes: Int) {
        context.dialLinkPrefs.edit { it[Keys.MISSED_REMINDER_MIN] = minutes.coerceAtLeast(0).toString() }
    }

    suspend fun setMissedBadgeSeenAt(timestampMs: Long) {
        context.dialLinkPrefs.edit { it[Keys.MISSED_BADGE_SEEN_AT] = timestampMs.toString() }
    }

    suspend fun saveCallingCard(card: CallingCard) {
        val key = CallingCardCodec.normalizeCardKey(card.key)
        if (key.isBlank()) return
        context.dialLinkPrefs.edit { prefs ->
            val current = CallingCardCodec.decode(prefs[Keys.CALLING_CARDS]).toMutableMap()
            current[key] = card.copy(key = key)
            prefs[Keys.CALLING_CARDS] = CallingCardCodec.encode(current)
        }
    }

    suspend fun deleteCallingCard(rawKey: String) {
        val key = CallingCardCodec.normalizeCardKey(rawKey)
        context.dialLinkPrefs.edit { prefs ->
            val current = CallingCardCodec.decode(prefs[Keys.CALLING_CARDS]).toMutableMap()
            current.remove(key)
            prefs[Keys.CALLING_CARDS] = CallingCardCodec.encode(current)
        }
    }

    private fun decodeSet(raw: String?): Set<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    private fun decodeCodecOrder(raw: String?): List<String> {
        val parsed = raw?.split(",")?.map { it.trim().uppercase() }
            ?.filter { it == "PCMU" || it == "PCMA" }
            ?.distinct()
            .orEmpty()
        return when {
            parsed.containsAll(listOf("PCMU", "PCMA")) -> parsed
            parsed.firstOrNull() == "PCMA" -> listOf("PCMA", "PCMU")
            else -> listOf("PCMU", "PCMA")
        }
    }

    private fun encodeSet(set: Set<String>): String =
        set.filter { it.isNotBlank() }.sorted().joinToString(",")

    private fun decodeSpeedDial(raw: String?): Map<Int, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val map = mutableMapOf<Int, String>()
        raw.split(";").forEach { entry ->
            val k = entry.substringBefore("=").toIntOrNull()
            val v = entry.substringAfter("=", "").trim()
            if (k != null && k in 2..9 && v.isNotBlank()) map[k] = v
        }
        return map
    }

    private fun decodeContactRingtones(raw: String?): Map<String, ContactRingtone> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val result = LinkedHashMap<String, ContactRingtone>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("k").trim()
                val uri = obj.optString("u").trim()
                if (key.isNotEmpty() && uri.isNotEmpty()) {
                    result[key] = ContactRingtone(key, uri, obj.optString("t", "Custom"))
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeContactRingtones(map: Map<String, ContactRingtone>): String {
        val arr = org.json.JSONArray()
        map.values.forEach { entry ->
            arr.put(
                org.json.JSONObject()
                    .put("k", entry.phoneKey)
                    .put("u", entry.uri)
                    .put("t", entry.title)
            )
        }
        return arr.toString()
    }

    companion object {
        fun normalizeKey(raw: String): String = raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }

        fun matchesNumber(target: String, set: Set<String>): Boolean {
            val norm = normalizeKey(target)
            if (norm.isBlank()) return false
            val targetTail = norm.filter { it.isDigit() }.takeLast(10)
            return set.any { item ->
                val itemNorm = normalizeKey(item)
                itemNorm == norm || (targetTail.length >= 7 && itemNorm.filter { it.isDigit() }.takeLast(10) == targetTail)
            }
        }

        fun isHeuristicSpam(rawNumber: String): Boolean {
            val digits = rawNumber.filter { it.isDigit() }
            if (digits.length in 1..3 && rawNumber != "999" && rawNumber != "112" && rawNumber != "911") return false
            return digits.length >= 7 && digits.toSet().size == 1 // e.g., 0000000 / 1111111
        }

        fun isPrivateNumber(rawNumber: String): Boolean {
            val clean = rawNumber.trim().lowercase()
            return clean.isEmpty() ||
                clean == "anonymous" ||
                clean == "private" ||
                clean == "unknown" ||
                clean == "restricted" ||
                clean == "withheld" ||
                clean == "unavailable" ||
                clean == "hidden"
        }
    }
}
