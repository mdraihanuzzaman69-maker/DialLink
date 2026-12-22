package com.example.sip

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Generates crisp DTMF tones for keypad feedback and in-call DTMF dialing.
 */
class PhoneTonePlayer {
    private var toneGenerator: ToneGenerator? = null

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
            val gen = toneGenerator ?: ToneGenerator(AudioManager.STREAM_DTMF, 65).also {
                toneGenerator = it
            }
            gen.startTone(toneType, 100)
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
