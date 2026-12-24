package com.example.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Generates DTMF keypad tones on a dedicated background thread (0ms UI thread lag!),
 * realistic outgoing ringback tone, connect chime, busy tones, and plays the device's
 * real default calling ringtone + vibration reliably (even from a locked screen).
 */
class PhoneTonePlayer(private val context: Context? = null) {
    private val toneScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var dtmfGenerator: ToneGenerator? = null

    @Volatile
    private var callToneGenerator: ToneGenerator? = null
    private var ringbackJob: Job? = null
    private var busyJob: Job? = null
    private var incomingMediaPlayer: MediaPlayer? = null
    private var incomingRingtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var ringAudioFocusRequest: AudioFocusRequest? = null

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
        toneScope.launch {
            runCatching {
                val gen = dtmfGenerator ?: ToneGenerator(AudioManager.STREAM_DTMF, 60).also {
                    dtmfGenerator = it
                }
                gen.startTone(toneType, 75)
            }
        }
    }

    @Volatile
    private var isIncomingRinging: Boolean = false
    private var fallbackRingJob: Job? = null

    /**
     * Plays the device's actual default ringtone in a continuous loop via MediaPlayer
     * (with Ringtone and synthetic ToneGenerator fallbacks) plus continuous vibration,
     * respecting ringer mode. Avoids forcing AudioManager.MODE_RINGTONE which can mute
     * non-Telecom VoIP ringtones on Android 14+ / Nothing OS.
     */
    fun startIncomingRingtone() {
        if (isIncomingRinging) return
        stopAllCallTones()
        val ctx = context ?: return
        isIncomingRinging = true
        val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            val ringAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            runCatching {
                if (audioManager?.mode == AudioManager.MODE_IN_COMMUNICATION) {
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioManager != null) {
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(ringAttrs)
                        .build()
                    audioManager.requestAudioFocus(req)
                    ringAudioFocusRequest = req
                }
            }

            toneScope.launch {
                if (!isIncomingRinging) return@launch
                val uri = runCatching {
                    RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE)
                }.getOrNull()
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

                val startedWithMediaPlayer = uri != null && runCatching {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(ringAttrs)
                        setDataSource(ctx, uri)
                        isLooping = true
                        setVolume(1f, 1f)
                        setOnErrorListener { failed, _, _ ->
                            runCatching { failed.release() }
                            if (incomingMediaPlayer === failed) incomingMediaPlayer = null
                            if (isIncomingRinging) startFallbackRingTone()
                            true
                        }
                        prepare()
                        if (!isIncomingRinging) {
                            release()
                            return@runCatching false
                        }
                        start()
                    }
                    incomingMediaPlayer = mp
                    true
                }.getOrDefault(false)

                if (!startedWithMediaPlayer && isIncomingRinging) {
                    val startedWithRingtone = uri != null && runCatching {
                        val ringtone = RingtoneManager.getRingtone(ctx, uri)
                        if (ringtone != null) {
                            ringtone.audioAttributes = ringAttrs
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                ringtone.isLooping = true
                            }
                            ringtone.play()
                            incomingRingtone = ringtone
                            true
                        } else {
                            false
                        }
                    }.getOrDefault(false)

                    if (!startedWithRingtone && isIncomingRinging) {
                        startFallbackRingTone()
                    }
                }
            }
        }

        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            runCatching {
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator = vib
                val pattern = longArrayOf(0L, 900L, 700L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(
                        VibrationEffect.createWaveform(pattern, 0),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vib?.vibrate(pattern, 0)
                }
            }
        }
    }

    private fun startFallbackRingTone() {
        if (fallbackRingJob?.isActive == true || !isIncomingRinging) return
        fallbackRingJob = toneScope.launch {
            val gen = runCatching { ToneGenerator(AudioManager.STREAM_RING, 92) }.getOrNull()
                ?: return@launch
            try {
                while (isActive && isIncomingRinging) {
                    runCatching { gen.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1400) }
                    delay(1400L)
                    runCatching { gen.stopTone() }
                    delay(2000L)
                }
            } finally {
                runCatching { gen.release() }
            }
        }
    }

    fun stopIncomingRingtone() {
        isIncomingRinging = false
        fallbackRingJob?.cancel()
        fallbackRingJob = null

        runCatching {
            incomingMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        incomingMediaPlayer = null

        runCatching { incomingRingtone?.stop() }
        incomingRingtone = null

        runCatching { vibrator?.cancel() }
        vibrator = null

        context?.getSystemService(Context.AUDIO_SERVICE)?.let { svc ->
            val audioManager = svc as? AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ringAudioFocusRequest?.let { req ->
                    runCatching { audioManager?.abandonAudioFocusRequest(req) }
                }
            }
            ringAudioFocusRequest = null
            if (audioManager?.mode == AudioManager.MODE_RINGTONE) {
                runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
            }
        }
    }

    fun startRingback(scope: CoroutineScope) {
        if (ringbackJob?.isActive == true) return
        stopBusyTone()
        stopIncomingRingtone()
        ringbackJob = scope.launch(Dispatchers.IO) {
            val gen = runCatching {
                callToneGenerator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, 82).also {
                    callToneGenerator = it
                }
            }.getOrNull() ?: return@launch

            while (isActive) {
                runCatching { gen.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1500) }
                delay(1500L)
                runCatching { gen.stopTone() }
                delay(2500L)
            }
        }
    }

    fun playConnectedChime() {
        stopRingback()
        stopIncomingRingtone()
        toneScope.launch {
            delay(40L)
            vibrateOnce(durationMs = 180L)
            runCatching {
                val gen = callToneGenerator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).also {
                    callToneGenerator = it
                }
                gen.startTone(ToneGenerator.TONE_PROP_ACK, 160)
            }
        }
    }

    private fun vibrateOnce(durationMs: Long) {
        val ctx = context ?: return
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vib?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(
                        VibrationEffect.createOneShot(
                            durationMs,
                            VibrationEffect.DEFAULT_AMPLITUDE
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(durationMs)
                }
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
        stopIncomingRingtone()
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
        stopIncomingRingtone()
        stopRingback()
        stopBusyTone()
    }

    fun release() {
        stopAllCallTones()
        toneScope.cancel()
        runCatching { dtmfGenerator?.release() }
        dtmfGenerator = null
        runCatching { callToneGenerator?.release() }
        callToneGenerator = null
    }
}
