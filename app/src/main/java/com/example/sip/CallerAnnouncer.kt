package com.example.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

enum class AnnounceCallerMode(val label: String) {
    OFF("Off"),
    ALWAYS("Always"),
    HEADSET("Headphones"),
    BLUETOOTH("Bluetooth"),
    SPEAKER("Speaker")
}

enum class CallStatusPromptType(
    val title: String,
    val bengaliText: String,
    val englishText: String
) {
    ON_ANOTHER_CALL(
        title = "Currently on another call",
        bengaliText = "দুঃখিত, আপনি যাকে কল করেছেন, তিনি এই মুহূর্তে অন্য একটি কলে কথা বলছেন।",
        englishText = "Sorry, the number you have dialed is currently on another call."
    ),
    BUSY_NOW(
        title = "Busy now",
        bengaliText = "দুঃখিত, আপনি যাকে কল করেছেন, তিনি এই মুহূর্তে ব্যস্ত আছেন।",
        englishText = "Sorry, the number you have dialed is busy now."
    ),
    SWITCHED_OFF(
        title = "Currently switched off",
        bengaliText = "দুঃখিত, আপনি যাকে কল করেছেন, তার ফোনটি এই মুহূর্তে বন্ধ রয়েছে।",
        englishText = "Sorry, the number you are trying to reach is currently switched off."
    )
}

/**
 * Real Android Text-to-Speech caller announcement & bilingual status prompt engine supporting
 * Bluetooth, wired headsets, speaker, repeat reminders, and Busy/Waiting/Switched-Off prompts.
 */
class CallerAnnouncer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var pendingUtterance: String? = null
    private var pendingStatusPrompt: Pair<CallStatusPromptType, Boolean>? = null
    private var repeatJob: Job? = null
    private var activeBnUtteranceId: String? = null
    private var activeEnUtteranceId: String? = null
    private var queuedEnglishAfterBn: CallStatusPromptType? = null

    private val _playingStatusPrompt = MutableStateFlow<CallStatusPromptType?>(null)
    val playingStatusPrompt: StateFlow<CallStatusPromptType?> = _playingStatusPrompt.asStateFlow()

    private fun ensureInitialized(onReady: (() -> Unit)? = null) {
        if (tts != null && isReady) {
            onReady?.invoke()
            return
        }
        if (tts != null) return
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isReady = true
                    tts?.setAudioAttributes(buildAudioAttributes(inCall = false, isMediaPreview = false))
                    tts?.language = Locale.getDefault()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == null) return
                            scope.launch {
                                if (utteranceId == activeBnUtteranceId) {
                                    val followUp = queuedEnglishAfterBn
                                    activeBnUtteranceId = null
                                    queuedEnglishAfterBn = null
                                    if (followUp != null) {
                                        speakEnglishSegment(followUp)
                                    } else {
                                        _playingStatusPrompt.value = null
                                    }
                                } else if (utteranceId == activeEnUtteranceId) {
                                    activeEnUtteranceId = null
                                    _playingStatusPrompt.value = null
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            scope.launch {
                                activeBnUtteranceId = null
                                activeEnUtteranceId = null
                                queuedEnglishAfterBn = null
                                _playingStatusPrompt.value = null
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            scope.launch {
                                activeBnUtteranceId = null
                                activeEnUtteranceId = null
                                queuedEnglishAfterBn = null
                                _playingStatusPrompt.value = null
                            }
                        }
                    })

                    val queuedStatus = pendingStatusPrompt
                    pendingStatusPrompt = null
                    val queued = pendingUtterance
                    pendingUtterance = null
                    if (queuedStatus != null) {
                        playStatusPromptInternal(queuedStatus.first, queuedStatus.second)
                    } else if (!queued.isNullOrBlank()) {
                        speakInternal(queued)
                    }
                    onReady?.invoke()
                } else {
                    scope.launch { _playingStatusPrompt.value = null }
                }
            }
        }
    }

    private fun buildAudioAttributes(inCall: Boolean, isMediaPreview: Boolean): AudioAttributes =
        when {
            inCall -> AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            isMediaPreview -> AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            else -> AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        }

    fun shouldAnnounceForMode(mode: AnnounceCallerMode): Boolean {
        if (mode == AnnounceCallerMode.OFF) return false
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val ringerMode = am.ringerMode
        if (mode == AnnounceCallerMode.SPEAKER && ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return false
        }
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hasBt = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        return when (mode) {
            AnnounceCallerMode.OFF -> false
            AnnounceCallerMode.ALWAYS -> true
            AnnounceCallerMode.BLUETOOTH -> hasBt
            AnnounceCallerMode.HEADSET -> hasBt || hasWired
            AnnounceCallerMode.SPEAKER -> true
        }
    }

    fun startIncomingAnnouncement(
        callerName: String,
        callerNumber: String,
        mode: AnnounceCallerMode,
        repeat: Boolean,
        isSpam: Boolean = false
    ) {
        stop()
        if (!shouldAnnounceForMode(mode)) return
        val spokenCaller = if (callerName.isNotBlank() && callerName != callerNumber) {
            callerName
        } else {
            callerNumber.toCharArray().joinToString(" ")
        }
        val phrase = if (isSpam) {
            "Suspected spam call from $spokenCaller"
        } else {
            "Incoming call from $spokenCaller"
        }
        speakText(phrase)
        if (repeat) {
            repeatJob = scope.launch {
                while (isActive) {
                    delay(7_500L)
                    if (!shouldAnnounceForMode(mode)) break
                    speakText(phrase)
                }
            }
        }
    }

    fun announceMissedCall(callerName: String, callerNumber: String, mode: AnnounceCallerMode) {
        if (!shouldAnnounceForMode(mode)) return
        val label = callerName.takeIf { it.isNotBlank() && it != callerNumber }
            ?: callerNumber.toCharArray().joinToString(" ")
        speakText("Missed call from $label")
    }

    fun announceRecordingStarted() {
        speakText("This call is now being recorded")
    }

    fun playStatusPrompt(type: CallStatusPromptType, inCall: Boolean = false) {
        stop(clearStatusPrompt = false)
        _playingStatusPrompt.value = type
        if (isReady && tts != null) {
            playStatusPromptInternal(type, inCall)
        } else {
            pendingStatusPrompt = type to inCall
            ensureInitialized()
        }
    }

    fun stopStatusPrompt() {
        stop(clearStatusPrompt = true)
    }

    private fun playStatusPromptInternal(type: CallStatusPromptType, inCall: Boolean) {
        val engine = tts ?: run {
            _playingStatusPrompt.value = null
            return
        }
        runCatching {
            engine.setAudioAttributes(buildAudioAttributes(inCall = inCall, isMediaPreview = !inCall))
            val bnLocale = resolveBengaliLocale(engine)
            if (bnLocale != null) {
                engine.language = bnLocale
                val bnId = "status_bn_${type.name}_${System.currentTimeMillis()}"
                activeBnUtteranceId = bnId
                activeEnUtteranceId = null
                queuedEnglishAfterBn = type
                engine.speak(type.bengaliText, TextToSpeech.QUEUE_FLUSH, null, bnId)
            } else {
                speakEnglishSegment(type)
            }
        }.onFailure {
            _playingStatusPrompt.value = null
        }
    }

    private fun speakEnglishSegment(type: CallStatusPromptType) {
        val engine = tts ?: run {
            _playingStatusPrompt.value = null
            return
        }
        runCatching {
            engine.language = Locale.US
            val enId = "status_en_${type.name}_${System.currentTimeMillis()}"
            activeBnUtteranceId = null
            queuedEnglishAfterBn = null
            activeEnUtteranceId = enId
            engine.speak(type.englishText, TextToSpeech.QUEUE_FLUSH, null, enId)
        }.onFailure {
            _playingStatusPrompt.value = null
        }
    }

    private fun resolveBengaliLocale(engine: TextToSpeech): Locale? {
        val bd = Locale("bn", "BD")
        if (runCatching { engine.isLanguageAvailable(bd) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE) {
            return bd
        }
        val bn = Locale("bn")
        if (runCatching { engine.isLanguageAvailable(bn) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE) {
            return bn
        }
        return null
    }

    private fun speakText(text: String) {
        if (isReady && tts != null) {
            speakInternal(text)
        } else {
            pendingUtterance = text
            ensureInitialized()
        }
    }

    private fun speakInternal(text: String) {
        runCatching {
            tts?.setAudioAttributes(buildAudioAttributes(inCall = false, isMediaPreview = false))
            tts?.language = Locale.getDefault()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dial_sip_${System.currentTimeMillis()}")
        }
    }

    fun stop(clearStatusPrompt: Boolean = true) {
        repeatJob?.cancel()
        repeatJob = null
        pendingUtterance = null
        pendingStatusPrompt = null
        activeBnUtteranceId = null
        activeEnUtteranceId = null
        queuedEnglishAfterBn = null
        if (clearStatusPrompt) {
            _playingStatusPrompt.value = null
        }
        runCatching { tts?.stop() }
    }

    fun release() {
        stop(clearStatusPrompt = true)
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }
}
