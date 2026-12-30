package com.example.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates DTMF keypad tones on a dedicated background thread (0ms UI thread lag!),
 * realistic outgoing ringback tone, connect chime, busy tones, and plays the device's
 * real default calling ringtone + vibration reliably (even from a locked/sleeping screen).
 */
class PhoneTonePlayer(private val context: Context? = null) {
    private val toneScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var dtmfGenerator: ToneGenerator? = null

    @Volatile
    private var callToneGenerator: ToneGenerator? = null
    private var ringbackJob: Job? = null
    private var busyJob: Job? = null
    @Volatile
    private var lastCallEndToneMs: Long = 0L
    private var callEndMediaPlayer: MediaPlayer? = null
    private var incomingMediaPlayer: MediaPlayer? = null
    private var incomingRingtone: Ringtone? = null
    private var fallbackRingTrack: AudioTrack? = null
    private var vibrator: Vibrator? = null
    private var ringAudioFocusRequest: AudioFocusRequest? = null
    private var ringWakeLock: PowerManager.WakeLock? = null
    private var mediaWatchdog: Runnable? = null
    private var ringtoneWatchdog: Runnable? = null
    private val ringLock = Any()
    @Volatile
    private var ringSessionId: Long = 0L
    @Volatile
    private var activeRingCallId: String = ""
    private val cancelledRingCallIds = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val activeMediaPlayers = java.util.Collections.synchronizedSet(mutableSetOf<MediaPlayer>())
    private val activeRingtones = java.util.Collections.synchronizedSet(mutableSetOf<Ringtone>())

    private fun normalizeRingCallId(raw: String?): String =
        raw?.trim()?.trim('<', '>', '"')?.lowercase().orEmpty()

    private fun isRingCallCancelled(normId: String): Boolean {
        if (normId.isEmpty()) return false
        val at = cancelledRingCallIds[normId] ?: return false
        return if (System.currentTimeMillis() - at < 35_000L) {
            true
        } else {
            cancelledRingCallIds.remove(normId)
            false
        }
    }

    fun clearCancelledCall(callId: String?) {
        val norm = normalizeRingCallId(callId)
        if (norm.isNotEmpty()) {
            synchronized(ringLock) {
                cancelledRingCallIds.remove(norm)
            }
        }
    }

    fun cancelRingForCall(callId: String?) {
        val norm = normalizeRingCallId(callId)
        val shouldStop: Boolean
        synchronized(ringLock) {
            if (norm.isNotEmpty()) {
                val now = System.currentTimeMillis()
                if (cancelledRingCallIds.size > 64) {
                    cancelledRingCallIds.entries.removeIf { now - it.value > 35_000L }
                }
                cancelledRingCallIds[norm] = now
            }
            shouldStop = norm.isEmpty() || activeRingCallId.isEmpty() || activeRingCallId == norm
        }
        if (shouldStop) {
            stopIncomingRingtone()
        }
    }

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

    private fun buildRingAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    private fun candidateRingtoneUris(ctx: Context, customRingtoneUri: String? = null): List<Uri> {
        val out = LinkedHashSet<Uri>()
        if (!customRingtoneUri.isNullOrBlank()) {
            runCatching { Uri.parse(customRingtoneUri) }.getOrNull()?.let { out.add(it) }
        }
        runCatching {
            RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE)
        }.getOrNull()?.let { out.add(it) }
        runCatching {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        }.getOrNull()?.let { out.add(it) }
        runCatching {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        }.getOrNull()?.let { out.add(it) }
        return out.toList()
    }

    /**
     * Plays the device's actual default ringtone (or user-selected custom ringtone) in a continuous
     * loop on the Main thread with Partial WakeLock, AudioFocus, 450ms playback watchdogs,
     * Ringtone fallback, and synthesized AudioTrack classic bell fallback.
     * Strictly respects ringer mode (Silent/Vibrate) and refuses to start for cancelled calls.
     */
    fun startIncomingRingtone(
        vibrateEnabled: Boolean = true,
        callId: String? = null,
        customRingtoneUri: String? = null
    ) {
        val ctx = context ?: return
        val normId = normalizeRingCallId(callId)
        val sessionId: Long
        synchronized(ringLock) {
            if (isRingCallCancelled(normId)) return
            if (isIncomingRinging && (normId.isEmpty() || activeRingCallId == normId)) return
            stopAllCallTones()
            if (isRingCallCancelled(normId)) return
            activeRingCallId = normId
            isIncomingRinging = true
            sessionId = ++ringSessionId
        }
        val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        // Hold a short partial wake lock while ringing so CPU never sleeps mid-ringtone on lockscreen
        synchronized(ringLock) {
            if (!isIncomingRinging || sessionId != ringSessionId || isRingCallCancelled(normId)) return
            runCatching {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ringWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NxtSip:RingtoneWake")?.apply {
                    setReferenceCounted(false)
                    acquire(45_000L)
                }
            }
        }

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            val ringAttrs = buildRingAudioAttributes()

            synchronized(ringLock) {
                if (!isIncomingRinging || sessionId != ringSessionId || isRingCallCancelled(normId)) return
                runCatching {
                    if (audioManager?.mode == AudioManager.MODE_IN_COMMUNICATION ||
                        audioManager?.mode == AudioManager.MODE_RINGTONE
                    ) {
                        audioManager.mode = AudioManager.MODE_NORMAL
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioManager != null) {
                        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(ringAttrs)
                            .setWillPauseWhenDucked(false)
                            .build()
                        audioManager.requestAudioFocus(req)
                        ringAudioFocusRequest = req
                    }
                }
            }

            mainHandler.post {
                val shouldRun = synchronized(ringLock) {
                    isIncomingRinging && sessionId == ringSessionId && !isRingCallCancelled(normId)
                }
                if (!shouldRun) return@post
                val uris = candidateRingtoneUris(ctx, customRingtoneUri)
                tryStartMediaPlayer(ctx, uris, 0, ringAttrs, sessionId)
            }
        }

        if (vibrateEnabled && ringerMode != AudioManager.RINGER_MODE_SILENT) {
            synchronized(ringLock) {
                if (!isIncomingRinging || sessionId != ringSessionId || isRingCallCancelled(normId)) return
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
                            buildRingAudioAttributes()
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vib?.vibrate(pattern, 0)
                    }
                }
            }
        }
    }

    private fun tryStartMediaPlayer(
        ctx: Context,
        uris: List<Uri>,
        index: Int,
        ringAttrs: AudioAttributes,
        sessionId: Long
    ) {
        if (!isIncomingRinging || sessionId != ringSessionId) return
        if (index >= uris.size) {
            tryStartSystemRingtone(ctx, uris, 0, ringAttrs, sessionId)
            return
        }
        val uri = uris[index]
        releaseMediaPlayerOnly()
        var advanced = false
        fun advanceToNext() {
            if (advanced || !isIncomingRinging || sessionId != ringSessionId) return
            advanced = true
            cancelWatchdogs()
            releaseMediaPlayerOnly()
            tryStartMediaPlayer(ctx, uris, index + 1, ringAttrs, sessionId)
        }

        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(ringAttrs)
                setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(ctx, uri)
                isLooping = true
                setVolume(1f, 1f)
                setOnPreparedListener { ready ->
                    val shouldPlay = synchronized(ringLock) {
                        isIncomingRinging && sessionId == ringSessionId
                    }
                    if (!shouldPlay) {
                        runCatching { ready.stop() }
                        runCatching { ready.release() }
                        return@setOnPreparedListener
                    }
                    runCatching { ready.start() }.onFailure { advanceToNext() }
                }
                setOnErrorListener { _, _, _ ->
                    advanceToNext()
                    true
                }
                prepareAsync()
            }
        }.getOrNull()

        if (mp == null) {
            advanceToNext()
            return
        }
        val accepted = synchronized(ringLock) {
            if (!isIncomingRinging || sessionId != ringSessionId) {
                false
            } else {
                activeMediaPlayers.add(mp)
                incomingMediaPlayer = mp
                true
            }
        }
        if (!accepted) {
            runCatching { mp.pause() }
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
            return
        }

        val watchdog = Runnable {
            if (!isIncomingRinging || sessionId != ringSessionId || advanced) return@Runnable
            val playing = runCatching { incomingMediaPlayer?.isPlaying == true }.getOrDefault(false)
            if (!playing) {
                advanceToNext()
            }
        }
        mediaWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 450L)
    }

    private fun tryStartSystemRingtone(
        ctx: Context,
        uris: List<Uri>,
        index: Int,
        ringAttrs: AudioAttributes,
        sessionId: Long
    ) {
        if (!isIncomingRinging || sessionId != ringSessionId) return
        if (index >= uris.size) {
            startFallbackRingTone(sessionId)
            return
        }
        releaseRingtoneOnly()
        val uri = uris[index]
        val ringtone = runCatching {
            RingtoneManager.getRingtone(ctx, uri)?.apply {
                audioAttributes = ringAttrs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                    volume = 1f
                }
            }
        }.getOrNull()

        if (ringtone == null) {
            tryStartSystemRingtone(ctx, uris, index + 1, ringAttrs, sessionId)
            return
        }
        val accepted = synchronized(ringLock) {
            if (!isIncomingRinging || sessionId != ringSessionId) {
                false
            } else {
                activeRingtones.add(ringtone)
                incomingRingtone = ringtone
                true
            }
        }
        if (!accepted) {
            runCatching { ringtone.stop() }
            return
        }
        runCatching { ringtone.play() }.onFailure {
            releaseRingtoneOnly()
            tryStartSystemRingtone(ctx, uris, index + 1, ringAttrs, sessionId)
            return
        }

        val watchdog = Runnable {
            if (!isIncomingRinging || sessionId != ringSessionId) return@Runnable
            val playing = runCatching { incomingRingtone?.isPlaying == true }.getOrDefault(false)
            if (!playing) {
                releaseRingtoneOnly()
                tryStartSystemRingtone(ctx, uris, index + 1, ringAttrs, sessionId)
            }
        }
        ringtoneWatchdog = watchdog
        mainHandler.postDelayed(watchdog, 450L)
    }

    /**
     * Tier-3 guaranteed ringtone: synthesizes a clean classic dual-tone bell ring (440 Hz + 480 Hz)
     * straight into AudioTrack with zero URI, codec, or storage permission dependencies.
     */
    private fun startFallbackRingTone(sessionId: Long) {
        if (fallbackRingJob?.isActive == true || !isIncomingRinging || sessionId != ringSessionId) return
        fallbackRingJob = toneScope.launch {
            val sampleRate = 16000
            val ringMs = 1400
            val ringSamples = (sampleRate * ringMs) / 1000
            val pcm = ShortArray(ringSamples)
            val fadeSamples = (sampleRate * 35) / 1000
            for (i in 0 until ringSamples) {
                val t = i.toDouble() / sampleRate.toDouble()
                val raw = 0.5 * sin(2.0 * PI * 440.0 * t) + 0.5 * sin(2.0 * PI * 480.0 * t)
                val envelope = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > ringSamples - fadeSamples -> (ringSamples - i).toDouble() / fadeSamples
                    else -> 1.0
                }
                pcm[i] = (raw * envelope * 26000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(pcm.size * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(buildRingAudioAttributes())
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
                val accepted = synchronized(ringLock) {
                    if (!isIncomingRinging || sessionId != ringSessionId) {
                        false
                    } else {
                        fallbackRingTrack = track
                        true
                    }
                }
                if (!accepted) {
                    runCatching { track.release() }
                    return@launch
                }
                try {
                    runCatching { track.play() }
                    while (isActive && isIncomingRinging && sessionId == ringSessionId) {
                        var offset = 0
                        while (offset < pcm.size && isActive && isIncomingRinging && sessionId == ringSessionId) {
                            val written = runCatching { track.write(pcm, offset, (pcm.size - offset).coerceAtMost(2048)) }
                                .getOrDefault(-1)
                            if (written <= 0) break
                            offset += written
                        }
                        if (!isIncomingRinging || sessionId != ringSessionId) break
                        delay(2000L)
                    }
                } finally {
                    runCatching { track.pause(); track.flush(); track.stop(); track.release() }
                    if (fallbackRingTrack === track) fallbackRingTrack = null
                }
            } else {
                // Final safety net: ToneGenerator on STREAM_RING
                val gen = runCatching { ToneGenerator(AudioManager.STREAM_RING, 95) }.getOrNull()
                    ?: return@launch
                try {
                    while (isActive && isIncomingRinging && sessionId == ringSessionId) {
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
    }

    private fun cancelWatchdogs() {
        mediaWatchdog?.let { mainHandler.removeCallbacks(it) }
        mediaWatchdog = null
        ringtoneWatchdog?.let { mainHandler.removeCallbacks(it) }
        ringtoneWatchdog = null
    }

    private fun releaseMediaPlayerOnly() {
        val toStop = mutableSetOf<MediaPlayer>()
        synchronized(ringLock) {
            incomingMediaPlayer?.let { toStop.add(it) }
            incomingMediaPlayer = null
            toStop.addAll(activeMediaPlayers)
            activeMediaPlayers.clear()
        }
        toStop.forEach { mp ->
            runCatching { mp.pause() }
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun releaseRingtoneOnly() {
        val toStop = mutableSetOf<Ringtone>()
        synchronized(ringLock) {
            incomingRingtone?.let { toStop.add(it) }
            incomingRingtone = null
            toStop.addAll(activeRingtones)
            activeRingtones.clear()
        }
        toStop.forEach { rt ->
            runCatching { rt.stop() }
        }
    }

    fun stopIncomingRingtone() {
        val track: AudioTrack?
        val vibToCancel: Vibrator?
        val wakeToRelease: PowerManager.WakeLock?
        val focusToAbandon: AudioFocusRequest?
        synchronized(ringLock) {
            isIncomingRinging = false
            activeRingCallId = ""
            ringSessionId++
            cancelWatchdogs()
            fallbackRingJob?.cancel()
            fallbackRingJob = null
            track = fallbackRingTrack
            fallbackRingTrack = null
            vibToCancel = vibrator
            vibrator = null
            wakeToRelease = ringWakeLock
            ringWakeLock = null
            focusToAbandon = ringAudioFocusRequest
            ringAudioFocusRequest = null
        }
        if (track != null) {
            runCatching { track.pause(); track.flush(); track.stop(); track.release() }
        }

        // Stop any active MediaPlayers/Ringtones synchronously when on main thread, and also
        // always schedule a main-thread sweep so prepared players cannot slip through off-thread.
        releaseMediaPlayerOnly()
        releaseRingtoneOnly()
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post {
                releaseMediaPlayerOnly()
                releaseRingtoneOnly()
            }
        }

        runCatching { vibToCancel?.cancel() }
        runCatching {
            val ctx = context
            if (ctx != null) {
                val sysVib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                sysVib?.cancel()
            }
        }

        runCatching {
            if (wakeToRelease?.isHeld == true) wakeToRelease.release()
        }

        context?.getSystemService(Context.AUDIO_SERVICE)?.let { svc ->
            val audioManager = svc as? AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusToAbandon?.let { req ->
                    runCatching { audioManager?.abandonAudioFocusRequest(req) }
                }
            }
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

    fun playCallWaitingBeep() {
        toneScope.launch {
            vibrateOnce(durationMs = 140L)
            runCatching {
                val gen = callToneGenerator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, 72).also {
                    callToneGenerator = it
                }
                gen.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, 180)
                delay(320L)
                gen.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, 180)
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

    /**
     * Plays a crisp, warm two-note descending chime when a call ends (WhatsApp-style hang-up cue).
     */
    fun playCallEndTone() {
        val ctx = context ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastCallEndToneMs < 350L) return
        lastCallEndToneMs = now
        toneScope.launch {
            runCatching {
                callEndMediaPlayer?.let { prev ->
                    runCatching { prev.stop() }
                    runCatching { prev.release() }
                }
                callEndMediaPlayer = null

                val afd = ctx.resources.openRawResourceFd(com.example.R.raw.call_end_chime) ?: return@launch
                val mp = MediaPlayer()
                try {
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    runCatching { afd.close() }
                }
                mp.setVolume(0.9f, 0.9f)
                mp.setOnCompletionListener { player ->
                    if (callEndMediaPlayer === player) callEndMediaPlayer = null
                    runCatching { player.release() }
                }
                mp.setOnErrorListener { player, _, _ ->
                    if (callEndMediaPlayer === player) callEndMediaPlayer = null
                    runCatching { player.release() }
                    true
                }
                mp.prepare()
                callEndMediaPlayer = mp
                mp.start()
            }.onFailure {
                // Fallback soft descending tone if MediaPlayer fails to initialize on rare devices
                runCatching {
                    val gen = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 72)
                    try {
                        gen.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
                    } finally {
                        mainHandler.postDelayed({ runCatching { gen.release() } }, 260L)
                    }
                }
            }
        }
    }

    fun release() {
        stopAllCallTones()
        runCatching {
            callEndMediaPlayer?.let { mp ->
                runCatching { mp.stop() }
                runCatching { mp.release() }
            }
        }
        callEndMediaPlayer = null
        toneScope.cancel()
        runCatching { dtmfGenerator?.release() }
        dtmfGenerator = null
        runCatching { callToneGenerator?.release() }
        callToneGenerator = null
    }
}
