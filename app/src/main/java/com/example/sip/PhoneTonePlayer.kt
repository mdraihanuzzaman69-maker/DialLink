package com.example.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Generates DTMF keypad tones, realistic looped outgoing ringback tone,
 * and busy/failed call tones routed through the active voice communication output.
 */
class PhoneTonePlayer(private val context: Context? = null) {
    private var dtmfGenerator: ToneGenerator? = null
    private var callToneGenerator: ToneGenerator? = null
    private var ringbackJob: Job? = null
    private var busyJob: Job? = null

    fun playDigit(digit: Char, enabled: Boolean) {
        if (!enabled) return
        val toneType = when (digit) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        runCatching {
            val gen = dtmfGenerator ?: ToneGenerator(AudioManager.STREAM_DTMF, 65).also {
                dtmfGenerator = it
            }
            gen.startTone(toneType, 100)
        }
    }

    fun startRingback(scope: CoroutineScope) {
        if (ringbackJob?.isActive == true) return
        stopBusyTone()
        ringbackJob = scope.launch(Dispatchers.IO) {
            val gen = runCatching {
                callToneGenerator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, 82).also {
                    callToneGenerator = it
                }
            }.getOrNull() ?: return@launch

            // Standard ITU ringback cadence: ~1.5s tone on, ~2.5s silence
            while (isActive) {
                runCatching { gen.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1500) }
                delay(1500L)
                runCatching { gen.stopTone() }
                delay(2500L)
            }
        }
    }

    fun stopRingback() {
        ringbackJob?.cancel()
        ringbackJob = null
        runCatching { callToneGenerator?.stopTone() }
    }

    fun playBusyTone(scope: CoroutineScope) {
        stopRingback()
        stopBusyTone()
        busyJob = scope.launch(Dispatchers.IO) {
            val gen = runCatching {
                callToneGenerator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, 78).also {
                    callToneGenerator = it
                }
            }.getOrNull() ?: return@launch

            repeat(3) {
                if (!isActive) return@launch
                runCatching { gen.startTone(ToneGenerator.TONE_SUP_BUSY, 320) }
                delay(320L)
                runCatching { gen.stopTone() }
                delay(280L)
            }
        }
    }

    fun stopBusyTone() {
        busyJob?.cancel()
        busyJob = null
        runCatching { callToneGenerator?.stopTone() }
    }

    fun stopAllCallTones() {
        stopRingback()
        stopBusyTone()
    }

    fun release() {
        stopAllCallTones()
        runCatching { dtmfGenerator?.release() }
        dtmfGenerator = null
        runCatching { callToneGenerator?.release() }
        callToneGenerator = null
    }
}
