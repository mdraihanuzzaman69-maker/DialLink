package com.example.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

/**
 * Real Android Text-to-Speech caller announcement engine supporting Bluetooth, wired headsets,
 * speaker, repeat reminders while ringing, missed-call speech alerts, and recording notices.
 */
class CallerAnnouncer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var pendingUtterance: String? = null
    private var repeatJob: Job? = null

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
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.language = Locale.getDefault()
                    val queued = pendingUtterance
                    pendingUtterance = null
                    if (!queued.isNullOrBlank()) {
                        speakInternal(queued)
                    }
                    onReady?.invoke()
                }
            }
        }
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
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dial_sip_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        repeatJob?.cancel()
        repeatJob = null
        pendingUtterance = null
        runCatching { tts?.stop() }
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }
}
