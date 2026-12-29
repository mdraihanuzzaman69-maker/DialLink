package com.example.sip

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Weak-network-resilient UDP RTP audio session streaming 8kHz mono G.711 (PCMU/PCMA) packets with:
 * - Adaptive jitter buffer + out-of-order packet reordering + smooth Packet Loss Concealment (PLC)
 * - VoIP DSCP Expedited Forwarding (EF / 0xB8) QoS & enlarged UDP buffers
 * - Hardware AcousticEchoCanceler, NoiseSuppressor & AutomaticGainControl on AudioRecord
 * - URGENT_AUDIO thread priority on TX, RX, and Playout loops
 * - Strict RTP payload type filtering (ignores DTMF/CN packets so they never sound like static)
 * - Modern Android 12+ AudioManager.setCommunicationDevice loudspeaker/earpiece routing
 */
class RtpAudioSession(private val context: Context) {
    private val sampleRate = 8000
    @Volatile private var packetCycleMs = 20
    @Volatile private var samplesPerFrame = 160 // packetCycleMs * 8 at 8kHz
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val jitterBuffer = AdaptiveJitterBuffer(samplesPerFrame = 160)

    private var rtpSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null
    private var txJob: Job? = null
    private var rxJob: Job? = null
    private var playoutJob: Job? = null
enum class AudioRoute(val label: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth")
}

    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var callAudioFocusRequest: AudioFocusRequest? = null
    private var speakerPreferred: Boolean = false
    private var bluetoothPreferred: Boolean = false
    private var autoRouteBluetooth: Boolean = true

    private val isMuted = AtomicBoolean(false)
    private val isOnHold = AtomicBoolean(false)
    private val isRunning = AtomicBoolean(false)
    private val isRecording = AtomicBoolean(false)
    private val receivedFirstAudio = AtomicBoolean(false)
    @Volatile private var weakNetworkMode: Boolean = false
    @Volatile private var activeTxCodec: SipCodec = SipCodec.PCMA
    @Volatile private var currentRemoteAddress: InetAddress? = null
    @Volatile private var currentRemotePort: Int = 0
    @Volatile private var remoteHostToResolve: String = ""
    @Volatile private var txSsrc: Int = Random.nextInt()
    @Volatile private var txSeq: Int = Random.nextInt(0, 65535)
    @Volatile private var txTimestamp: Int = Random.nextInt()
    private val inBandDtmfSamples = java.util.concurrent.ConcurrentLinkedQueue<Short>()

    private var recordingFile: File? = null
    private var recordingStream: RandomAccessFile? = null
    private var recordedBytes: Long = 0L
    private val recordingLock = Any()

    fun isSessionRunning(): Boolean = isRunning.get()

    fun sendDtmfRfc2833(digit: Char) {
        if (!isRunning.get()) return
        val eventCode = when (digit.uppercaseChar()) {
            in '0'..'9' -> digit - '0'
            '*' -> 10
            '#' -> 11
            'A' -> 12
            'B' -> 13
            'C' -> 14
            'D' -> 15
            else -> return
        }
        val sock = rtpSocket ?: return
        if (sock.isClosed) return
        val addr = currentRemoteAddress ?: return
        val port = currentRemotePort
        if (port !in 1..65535) return

        val ssrc = txSsrc
        val eventTs = txTimestamp
        val buf = ByteArray(16)
        buf[0] = 0x80.toByte()
        buf[8] = ((ssrc shr 24) and 0xFF).toByte()
        buf[9] = ((ssrc shr 16) and 0xFF).toByte()
        buf[10] = ((ssrc shr 8) and 0xFF).toByte()
        buf[11] = (ssrc and 0xFF).toByte()
        buf[4] = ((eventTs shr 24) and 0xFF).toByte()
        buf[5] = ((eventTs shr 16) and 0xFF).toByte()
        buf[6] = ((eventTs shr 8) and 0xFF).toByte()
        buf[7] = (eventTs and 0xFF).toByte()

        val durations = intArrayOf(160, 320, 480, 640, 800, 960, 960, 960)
        for (idx in durations.indices) {
            val isFirst = idx == 0
            val isEnd = idx >= durations.size - 3
            val seq = txSeq
            txSeq = (txSeq + 1) and 0xFFFF
            buf[1] = (if (isFirst) 0x80 or 101 else 101).toByte()
            buf[2] = ((seq shr 8) and 0xFF).toByte()
            buf[3] = (seq and 0xFF).toByte()
            buf[12] = eventCode.toByte()
            buf[13] = ((if (isEnd) 0x80 else 0x00) or 10).toByte() // Volume 10 (-10 dBm0)
            val dur = durations[idx]
            buf[14] = ((dur shr 8) and 0xFF).toByte()
            buf[15] = (dur and 0xFF).toByte()
            runCatching {
                sock.send(DatagramPacket(buf, buf.size, addr, port))
            }
            if (!isEnd) {
                runCatching { Thread.sleep(20L) }
            }
        }
    }

    fun queueInBandDtmf(digit: Char) {
        val (lowHz, highHz) = when (digit.uppercaseChar()) {
            '1' -> 697.0 to 1209.0
            '2' -> 697.0 to 1336.0
            '3' -> 697.0 to 1477.0
            'A' -> 697.0 to 1633.0
            '4' -> 770.0 to 1209.0
            '5' -> 770.0 to 1336.0
            '6' -> 770.0 to 1477.0
            'B' -> 770.0 to 1633.0
            '7' -> 852.0 to 1209.0
            '8' -> 852.0 to 1336.0
            '9' -> 852.0 to 1477.0
            'C' -> 852.0 to 1633.0
            '*' -> 941.0 to 1209.0
            '0' -> 941.0 to 1336.0
            '#' -> 941.0 to 1477.0
            'D' -> 941.0 to 1633.0
            else -> return
        }
        val totalSamples = 1120 // 140ms at 8kHz
        val twoPiOverRate = (2.0 * Math.PI) / sampleRate
        for (n in 0 until totalSamples) {
            val env = when {
                n < 40 -> n / 40.0
                n > totalSamples - 40 -> (totalSamples - n) / 40.0
                else -> 1.0
            }
            val wave = 0.45 * (kotlin.math.sin(twoPiOverRate * lowHz * n) + kotlin.math.sin(twoPiOverRate * highHz * n))
            val sample = (wave * env * 12000.0).toInt().coerceIn(-32768, 32767).toShort()
            inBandDtmfSamples.offer(sample)
        }
    }

    fun setWeakNetworkMode(enabled: Boolean) {
        weakNetworkMode = enabled
        jitterBuffer.setWeakNetworkMode(enabled)
    }

    fun qualitySnapshot(): JitterQualitySnapshot = jitterBuffer.qualitySnapshot()

    /** Sends a tiny silent RTP burst on mid-call network handover so carrier NAT re-latches right away. */
    fun kickNatPunch(codec: SipCodec = SipCodec.PCMA) {
        if (!isRunning.get()) return
        val sock = rtpSocket ?: return
        if (sock.isClosed) return
        val addr = currentRemoteAddress ?: return
        val port = currentRemotePort
        if (port !in 1..65535) return
        runCatching {
            val buf = ByteArray(12 + 16)
            buf[0] = 0x80.toByte()
            buf[1] = codec.payloadType.toByte()
            val silence = G711Codec.encode(0, codec)
            for (i in 0 until 16) buf[12 + i] = silence
            repeat(2) {
                sock.send(DatagramPacket(buf, buf.size, addr, port))
            }
        }
    }

    fun allocateLocalPort(): Int {
        val current = rtpSocket
        if (current != null && !current.isClosed) return current.localPort
        val socket = DatagramSocket(0).apply {
            reuseAddress = true
            configureVoipSocket(this)
        }
        rtpSocket = socket
        return socket.localPort
    }

    private fun configureVoipSocket(socket: DatagramSocket) {
        runCatching { socket.trafficClass = 0xB8 } // DSCP EF (Expedited Forwarding) for VoIP priority
        runCatching { socket.receiveBufferSize = 65_536 }
        runCatching { socket.sendBufferSize = 32_768 }
        runCatching { socket.soTimeout = 1000 }
    }

    /**
     * Prepare audio communication mode & loudspeaker/Bluetooth routing immediately (even during ringing).
     */
    fun prepareCommunicationMode(useSpeaker: Boolean, autoBluetooth: Boolean = true) {
        speakerPreferred = useSpeaker
        autoRouteBluetooth = autoBluetooth
        val btAvailable = isBluetoothConnected()
        bluetoothPreferred = autoBluetooth && btAvailable && !useSpeaker
        requestCallAudioFocus()
        runCatching {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                previousAudioMode = audioManager.mode
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            if (!isMuted.get()) {
                audioManager.isMicrophoneMute = false
            }
        }
        applyCurrentRoute()
    }

    private fun requestCallAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (callAudioFocusRequest != null) return
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .build()
                audioManager.requestAudioFocus(req)
                callAudioFocusRequest = req
            }
        }
    }

    private fun abandonCallAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = callAudioFocusRequest ?: return
            callAudioFocusRequest = null
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
    }

    fun isBluetoothConnected(): Boolean {
        return runCatching {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
        }.getOrDefault(false)
    }

    fun currentAudioRoute(): AudioRoute = when {
        bluetoothPreferred && isBluetoothConnected() -> AudioRoute.BLUETOOTH
        speakerPreferred -> AudioRoute.SPEAKER
        else -> AudioRoute.EARPIECE
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        remoteHost: String,
        remotePort: Int,
        codec: SipCodec,
        hasMicPermission: Boolean,
        noiseReductionEnabled: Boolean = true,
        echoCancellationEnabled: Boolean = true,
        autoGainControlEnabled: Boolean = true,
        packetCycleMs: Int = 20,
        hearingAidsEnabled: Boolean = false,
        onFirstAudioPacket: (() -> Unit)? = null,
        onDiagnostic: ((String) -> Unit)? = null
    ) {
        if (isRunning.getAndSet(true)) return
        activeTxCodec = codec
        val cycleMs = if (packetCycleMs in setOf(10, 20, 30, 40)) packetCycleMs else 20
        this.packetCycleMs = cycleMs
        val frameSamples = cycleMs * 8 // 8 samples per ms at 8kHz (80..320)
        this.samplesPerFrame = frameSamples
        inBandDtmfSamples.clear()
        receivedFirstAudio.set(false)
        jitterBuffer.configureFrameSamples(frameSamples)
        jitterBuffer.reset()

        val socket = rtpSocket ?: DatagramSocket(0).also { rtpSocket = it }
        configureVoipSocket(socket)

        prepareCommunicationMode(speakerPreferred, autoRouteBluetooth)
        runCatching {
            audioManager.setParameters(if (hearingAidsEnabled) "HACSetting=ON" else "HACSetting=OFF")
        }

        // Tight low-latency AudioTrack buffer (40ms–60ms) + hardware low-latency path avoids deep-buffer voice delay
        val minBufTrack = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 2 * 2)

        val trackBuilder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBufTrack)
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        val track = trackBuilder.build()
        audioTrack = track
        runCatching { track.play() }

        if (hasMicPermission) {
            runCatching {
                if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                }
                audioManager.isMicrophoneMute = isMuted.get()
            }
            audioRecord = startAudioRecorder(
                frameSamples = frameSamples,
                echoCancellationEnabled = echoCancellationEnabled,
                noiseReductionEnabled = noiseReductionEnabled,
                autoGainControlEnabled = autoGainControlEnabled,
                preferMicFallback = false
            )
            onDiagnostic?.invoke(
                "RTP START $remoteHost:$remotePort tx=${activeTxCodec.sdpName}/${activeTxCodec.payloadType} ptime=${cycleMs}ms mic=${if (audioRecord != null) "OK" else "NULL"}"
            )
        } else {
            onDiagnostic?.invoke(
                "RTP START $remoteHost:$remotePort tx=${activeTxCodec.sdpName}/${activeTxCodec.payloadType} ptime=${cycleMs}ms mic=NO_PERM"
            )
        }

        remoteHostToResolve = remoteHost
        currentRemotePort = remotePort
        currentRemoteAddress = null

        // RX loop starts FIRST so incoming audio & symmetric RTP latching happen on millisecond 0
        rxJob = scope.launch(Dispatchers.IO) {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val rxBuf = ByteArray(1500)
            val rxPacket = DatagramPacket(rxBuf, rxBuf.size)
            val pcmDecoded = ShortArray(320 * 4)
            var mismatchCodecCount = 0
            while (isActive && isRunning.get()) {
                rxPacket.length = rxBuf.size
                val received = runCatching {
                    socket.receive(rxPacket)
                    true
                }.getOrDefault(false)
                val packet = rxPacket
                if (!received || packet.length <= 12) continue

                val version = (rxBuf[0].toInt() ushr 6) and 0x03
                if (version != 2) continue

                val csrcCount = rxBuf[0].toInt() and 0x0F
                val hasExtension = (rxBuf[0].toInt() and 0x10) != 0
                var headerSize = 12 + csrcCount * 4
                if (packet.length <= headerSize) continue
                if (hasExtension) {
                    if (packet.length < headerSize + 4) continue
                    val extWords = ((rxBuf[headerSize + 2].toInt() and 0xFF) shl 8) or
                        (rxBuf[headerSize + 3].toInt() and 0xFF)
                    headerSize += 4 + extWords * 4
                    if (packet.length <= headerSize) continue
                }

                val seq = ((rxBuf[2].toInt() and 0xFF) shl 8) or (rxBuf[3].toInt() and 0xFF)
                val rtpTs = ((rxBuf[4].toLong() and 0xFF) shl 24) or
                    ((rxBuf[5].toLong() and 0xFF) shl 16) or
                    ((rxBuf[6].toLong() and 0xFF) shl 8) or
                    (rxBuf[7].toLong() and 0xFF)
                val ssrc = ((rxBuf[8].toInt() and 0xFF) shl 24) or
                    ((rxBuf[9].toInt() and 0xFF) shl 16) or
                    ((rxBuf[10].toInt() and 0xFF) shl 8) or
                    (rxBuf[11].toInt() and 0xFF)

                // Filter strictly to G.711 audio payloads so RTCP/DTMF (101)/CN (13) never
                // burst as static OR steal the symmetric RTP remote IP:port latch!
                val pt = rxBuf[1].toInt() and 0x7F
                val rxCodec = when (pt) {
                    SipCodec.PCMU.payloadType -> SipCodec.PCMU
                    SipCodec.PCMA.payloadType -> SipCodec.PCMA
                    else -> {
                        jitterBuffer.noteNonAudioPacket(seq, ssrc)
                        continue
                    }
                }

                // Symmetric RTP latch strictly on validated G.711 audio packets
                val srcAddr = packet.address
                if (srcAddr != null && !srcAddr.isLoopbackAddress && packet.port in 1..65535) {
                    if (currentRemoteAddress != srcAddr || currentRemotePort != packet.port) {
                        val wasDiff = currentRemoteAddress != null
                        currentRemoteAddress = srcAddr
                        currentRemotePort = packet.port
                        if (wasDiff) {
                            onDiagnostic?.invoke("RTP LATCH ${srcAddr.hostAddress}:${packet.port} rx=${rxCodec.sdpName}/$pt")
                        }
                    }
                }

                // Auto-sync TX G.711 codec if the operator/gateway consistently streams the other G.711 PT
                if (rxCodec != activeTxCodec) {
                    mismatchCodecCount++
                    if (mismatchCodecCount == 5) {
                        val prev = activeTxCodec
                        activeTxCodec = rxCodec
                        onDiagnostic?.invoke("RTP TX SYNC ${prev.sdpName} -> ${rxCodec.sdpName}")
                    }
                } else {
                    mismatchCodecCount = 0
                }

                if (receivedFirstAudio.compareAndSet(false, true)) {
                    onDiagnostic?.invoke("RTP RX FIRST ${packet.address?.hostAddress}:${packet.port} ${rxCodec.sdpName}/$pt")
                    onFirstAudioPacket?.invoke()
                }

                var payloadLen = packet.length - headerSize
                // Respect RTP padding bit if set
                val hasPadding = (rxBuf[0].toInt() and 0x20) != 0
                if (hasPadding && payloadLen > 0) {
                    val padCount = rxBuf[packet.length - 1].toInt() and 0xFF
                    if (padCount in 1..payloadLen) payloadLen -= padCount
                }
                val safeLen = payloadLen.coerceAtMost(pcmDecoded.size)
                if (safeLen <= 0) continue

                for (i in 0 until safeLen) {
                    pcmDecoded[i] = G711Codec.decode(rxBuf[headerSize + i], rxCodec)
                }

                jitterBuffer.push(seq, rtpTs, ssrc, pcmDecoded, safeLen)
            }
        }

        // TX loop: resolves DNS on IO thread (never Main thread!), sends NAT punch packets, then hardware-clock-paced mic TX
        txJob = scope.launch(Dispatchers.IO) {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val resolvedInitial = runCatching { InetAddress.getByName(remoteHostToResolve) }.getOrNull()
            if (currentRemoteAddress == null && resolvedInitial != null) {
                currentRemoteAddress = resolvedInitial
            }
            val frameLen = samplesPerFrame
            val cycleNs = packetCycleMs * 1_000_000L
            val pcmBuf = ShortArray(frameLen)
            val txPayloadBuf = ByteArray(12 + frameLen * 2)
            val ssrc = Random.nextInt()
            txSsrc = ssrc
            txSeq = Random.nextInt(0, 65535)
            txTimestamp = Random.nextInt()
            var prevIn = 0f
            var prevOut = 0f
            var fallbackDeadlineNs = System.nanoTime()
            var bundledSamples = 0
            var bundledFrames = 0
            var hangoverFrames = 12
            var silentPacketsSkipped = 0

            // Immediate 3-packet silent NAT pinhole punch so bidirectional RTP starts right away
            val punchAddr = currentRemoteAddress
            val punchPort = currentRemotePort
            if (punchAddr != null && punchPort in 1..65535) {
                val punchCodec = activeTxCodec
                val punchBuf = ByteArray(12 + frameLen)
                val silenceByte = G711Codec.encode(0, punchCodec)
                repeat(3) {
                    val s = txSeq
                    val t = txTimestamp
                    punchBuf[0] = 0x80.toByte()
                    punchBuf[1] = punchCodec.payloadType.toByte()
                    punchBuf[2] = ((s shr 8) and 0xFF).toByte()
                    punchBuf[3] = (s and 0xFF).toByte()
                    punchBuf[4] = ((t shr 24) and 0xFF).toByte()
                    punchBuf[5] = ((t shr 16) and 0xFF).toByte()
                    punchBuf[6] = ((t shr 8) and 0xFF).toByte()
                    punchBuf[7] = (t and 0xFF).toByte()
                    punchBuf[8] = ((ssrc shr 24) and 0xFF).toByte()
                    punchBuf[9] = ((ssrc shr 16) and 0xFF).toByte()
                    punchBuf[10] = ((ssrc shr 8) and 0xFF).toByte()
                    punchBuf[11] = (ssrc and 0xFF).toByte()
                    for (i in 0 until frameLen) punchBuf[12 + i] = silenceByte
                    runCatching {
                        socket.send(DatagramPacket(punchBuf, punchBuf.size, punchAddr, punchPort))
                    }
                    txSeq = (s + 1) and 0xFFFF
                    txTimestamp = t + frameLen
                }
            }

            val txPacket = DatagramPacket(txPayloadBuf, txPayloadBuf.size)
            var consecutiveMicErrors = 0
            var consecutiveZeroFrames = 0
            var micRecoveryStage = 0
            var sentFirstTx = false
            while (isActive && isRunning.get()) {
                val rec = audioRecord
                val readCount = if (rec != null) {
                    // Always drain hardware mic buffer even when muted so delay never accumulates on unmute
                    val n = runCatching { rec.read(pcmBuf, 0, frameLen) }.getOrDefault(-1)
                    if (n > 0) {
                        consecutiveMicErrors = 0
                        if (isMuted.get() || isOnHold.get()) {
                            pcmBuf.fill(0)
                            consecutiveZeroFrames = 0
                        } else if (hasMicPermission && micRecoveryStage < 2) {
                            var hasNonZero = false
                            for (i in 0 until n) {
                                if (pcmBuf[i] != 0.toShort()) {
                                    hasNonZero = true
                                    break
                                }
                            }
                            if (!hasNonZero) {
                                consecutiveZeroFrames++
                                if (consecutiveZeroFrames >= 40) {
                                    // Android 14+ OEM HALs can return pure digital zeros after ringtone->call switch.
                                    // Recover via MIC (no effects), then VOICE_RECOGNITION if still strictly zeros.
                                    consecutiveZeroFrames = 0
                                    micRecoveryStage++
                                    runCatching {
                                        if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                                            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                                        }
                                        audioManager.isMicrophoneMute = false
                                    }
                                    runCatching {
                                        rec.stop()
                                        rec.release()
                                    }
                                    val overrideSrc = if (micRecoveryStage >= 2) {
                                        MediaRecorder.AudioSource.VOICE_RECOGNITION
                                    } else {
                                        null
                                    }
                                    audioRecord = startAudioRecorder(
                                        frameSamples = frameLen,
                                        echoCancellationEnabled = echoCancellationEnabled,
                                        noiseReductionEnabled = noiseReductionEnabled,
                                        autoGainControlEnabled = autoGainControlEnabled,
                                        preferMicFallback = true,
                                        overrideSource = overrideSrc
                                    )
                                    onDiagnostic?.invoke(
                                        "MIC ZERO RECOVERY stage=$micRecoveryStage src=${overrideSrc ?: MediaRecorder.AudioSource.MIC} ok=${audioRecord != null}"
                                    )
                                }
                            } else {
                                consecutiveZeroFrames = 0
                            }
                        }
                        n
                    } else {
                        consecutiveMicErrors++
                        if (hasMicPermission && consecutiveMicErrors == 10 && micRecoveryStage < 2) {
                            // Recover dead/blocked AudioRecord after ringtone transition on Android 14+ HALs
                            micRecoveryStage++
                            consecutiveMicErrors = 0
                            runCatching {
                                if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                                }
                                audioManager.isMicrophoneMute = false
                            }
                            runCatching {
                                rec.stop()
                                rec.release()
                            }
                            val overrideSrc = if (micRecoveryStage >= 2) {
                                MediaRecorder.AudioSource.VOICE_RECOGNITION
                            } else {
                                null
                            }
                            audioRecord = startAudioRecorder(
                                frameSamples = frameLen,
                                echoCancellationEnabled = echoCancellationEnabled,
                                noiseReductionEnabled = noiseReductionEnabled,
                                autoGainControlEnabled = autoGainControlEnabled,
                                preferMicFallback = true,
                                overrideSource = overrideSrc
                            )
                            onDiagnostic?.invoke(
                                "MIC ERR RECOVERY stage=$micRecoveryStage ok=${audioRecord != null}"
                            )
                        }
                        // Pace silent keepalive frames so carrier symmetric RTP never stalls
                        pcmBuf.fill(0)
                        fallbackDeadlineNs += cycleNs
                        val sleepMs = (fallbackDeadlineNs - System.nanoTime()) / 1_000_000L
                        if (sleepMs > 0) runCatching { Thread.sleep(sleepMs) }
                        frameLen
                    }
                } else {
                    pcmBuf.fill(0)
                    fallbackDeadlineNs += cycleNs
                    val sleepMs = (fallbackDeadlineNs - System.nanoTime()) / 1_000_000L
                    if (sleepMs > 0) runCatching { Thread.sleep(sleepMs) }
                    frameLen
                }
                if (readCount > 0) {
                    val txCodec = activeTxCodec
                    var energySum = 0L
                    var hasDtmf = false
                    for (i in 0 until frameLen) {
                        val dtmfSample = inBandDtmfSamples.poll()
                        val sample = if (dtmfSample != null) {
                            hasDtmf = true
                            dtmfSample
                        } else {
                            val raw = if (i < readCount) pcmBuf[i].toFloat() else 0f
                            val hp = 0.93f * (prevOut + raw - prevIn)
                            prevIn = raw
                            prevOut = hp
                            hp.toInt().coerceIn(-32768, 32767).toShort()
                        }
                        energySum += kotlin.math.abs(sample.toInt())
                        txPayloadBuf[12 + bundledSamples + i] = G711Codec.encode(sample, txCodec)
                    }
                    bundledSamples += frameLen
                    bundledFrames++

                    val avgAmp = energySum / frameLen
                    if (hasDtmf || avgAmp > 80L) {
                        hangoverFrames = 18 // Keep full TX for ~360ms after speech to avoid clipped words
                    } else if (hangoverFrames > 0) {
                        hangoverFrames--
                    }

                    val targetFramesPerPacket = if (weakNetworkMode && packetCycleMs <= 20) 2 else 1
                    if (bundledFrames >= targetFramesPerPacket) {
                        val isQuiet = weakNetworkMode && !hasDtmf && (isMuted.get() || isOnHold.get() || hangoverFrames == 0)
                        // On slow 2G silence, send 1 NAT-keepalive packet every 4th packet to cut uplink load
                        val shouldSend = !isQuiet || silentPacketsSkipped >= 3
                        if (shouldSend) {
                            silentPacketsSkipped = 0
                            val destAddr = currentRemoteAddress
                            val destPort = currentRemotePort
                            if (destAddr != null && destPort in 1..65535) {
                                val s = txSeq
                                val t = txTimestamp
                                txPayloadBuf[0] = 0x80.toByte()
                                txPayloadBuf[1] = txCodec.payloadType.toByte()
                                txPayloadBuf[2] = ((s shr 8) and 0xFF).toByte()
                                txPayloadBuf[3] = (s and 0xFF).toByte()
                                txPayloadBuf[4] = ((t shr 24) and 0xFF).toByte()
                                txPayloadBuf[5] = ((t shr 16) and 0xFF).toByte()
                                txPayloadBuf[6] = ((t shr 8) and 0xFF).toByte()
                                txPayloadBuf[7] = (t and 0xFF).toByte()
                                txPayloadBuf[8] = ((ssrc shr 24) and 0xFF).toByte()
                                txPayloadBuf[9] = ((ssrc shr 16) and 0xFF).toByte()
                                txPayloadBuf[10] = ((ssrc shr 8) and 0xFF).toByte()
                                txPayloadBuf[11] = (ssrc and 0xFF).toByte()
                                runCatching {
                                    txPacket.address = destAddr
                                    txPacket.port = destPort
                                    txPacket.length = 12 + bundledSamples
                                    socket.send(txPacket)
                                    if (!sentFirstTx) {
                                        sentFirstTx = true
                                        onDiagnostic?.invoke("RTP TX FIRST ${destAddr.hostAddress}:$destPort ${txCodec.sdpName}/${txCodec.payloadType}")
                                    }
                                }
                            }
                            txSeq = (txSeq + 1) and 0xFFFF
                        } else {
                            silentPacketsSkipped++
                        }
                        txTimestamp += bundledSamples
                        bundledSamples = 0
                        bundledFrames = 0
                    }
                }
            }
        }

        // Playout loop: steadily feeds AudioTrack paced to actual frame duration (20ms/40ms/60ms) using jitter-smoothed or PLC frames
        playoutJob = scope.launch(Dispatchers.IO) {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            var nextDeadlineNs = System.nanoTime()
            while (isActive && isRunning.get()) {
                val frame = jitterBuffer.pop()
                val stepMs = if (frame != null) {
                    if (!isOnHold.get()) {
                        audioTrack?.write(frame, 0, frame.size)
                        if (isRecording.get()) {
                            appendRecordingSamples(frame, frame.size)
                        }
                    }
                    (frame.size / 8L).coerceIn(10L, 60L)
                } else {
                    20L
                }
                nextDeadlineNs += stepMs * 1_000_000L
                val sleepMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                if (sleepMs > 0) {
                    runCatching { Thread.sleep(sleepMs) }
                } else if (sleepMs < -120L) {
                    // Resync deadline after prolonged OS stall
                    nextDeadlineNs = System.nanoTime()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecorder(
        frameSamples: Int,
        echoCancellationEnabled: Boolean,
        noiseReductionEnabled: Boolean,
        autoGainControlEnabled: Boolean,
        preferMicFallback: Boolean,
        overrideSource: Int? = null
    ): AudioRecord? {
        val minBufRec = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(frameSamples * 2 * 2)
        val sources = when {
            overrideSource != null -> intArrayOf(overrideSource, MediaRecorder.AudioSource.MIC)
            preferMicFallback -> intArrayOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            else -> intArrayOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)
        }
        for ((idx, source) in sources.withIndex()) {
            val rec = runCatching {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufRec
                )
            }.getOrNull() ?: continue
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { rec.release() }
                continue
            }
            if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                attachVoiceEffects(
                    audioSessionId = rec.audioSessionId,
                    echoCancellationEnabled = echoCancellationEnabled,
                    noiseReductionEnabled = noiseReductionEnabled,
                    autoGainControlEnabled = autoGainControlEnabled
                )
            } else {
                releaseVoiceEffects()
            }
            runCatching { rec.startRecording() }
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                return rec
            }
            runCatching {
                rec.stop()
                rec.release()
            }
            if (idx == 0) {
                runCatching { Thread.sleep(60L) }
            }
        }
        return null
    }

    private fun attachVoiceEffects(
        audioSessionId: Int,
        echoCancellationEnabled: Boolean,
        noiseReductionEnabled: Boolean,
        autoGainControlEnabled: Boolean
    ) {
        releaseVoiceEffects()
        if (echoCancellationEnabled) {
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply {
                        enabled = true
                    }
                }
            }
        }
        if (noiseReductionEnabled) {
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply {
                        enabled = true
                    }
                }
            }
        }
        if (autoGainControlEnabled) {
            runCatching {
                if (AutomaticGainControl.isAvailable()) {
                    gainControl = AutomaticGainControl.create(audioSessionId)?.apply {
                        enabled = true
                    }
                }
            }
        }
    }

    private fun releaseVoiceEffects() {
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { gainControl?.release() }
        gainControl = null
    }

    fun setMuted(muted: Boolean) {
        isMuted.set(muted)
        runCatching { audioManager.isMicrophoneMute = muted }
    }

    fun setOnHold(hold: Boolean) {
        isOnHold.set(hold)
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        speakerPreferred = enabled
        if (enabled) bluetoothPreferred = false
        applyCurrentRoute()
    }

    fun setBluetoothEnabled(enabled: Boolean) {
        bluetoothPreferred = enabled && isBluetoothConnected()
        if (bluetoothPreferred) speakerPreferred = false
        applyCurrentRoute()
    }

    @Suppress("DEPRECATION")
    private fun applyCurrentRoute() {
        runCatching {
            val route = currentAudioRoute()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val target = when (route) {
                    AudioRoute.BLUETOOTH -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    AudioRoute.SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    AudioRoute.EARPIECE -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (target != null) {
                    audioManager.setCommunicationDevice(target)
                } else if (route == AudioRoute.EARPIECE) {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                when (route) {
                    AudioRoute.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                    AudioRoute.SPEAKER -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                    AudioRoute.EARPIECE -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                }
            }
        }
    }

    fun startRecording(callTag: String): String? {
        synchronized(recordingLock) {
            if (isRecording.get()) return recordingFile?.absolutePath
            return runCatching {
                val dir = File(context.filesDir, "recordings").apply { mkdirs() }
                val safeTag = callTag.replace(Regex("[^a-zA-Z0-9_]"), "_")
                val file = File(dir, "call_${safeTag}_${System.currentTimeMillis()}.wav")
                val raf = RandomAccessFile(file, "rw")
                raf.write(ByteArray(44))
                recordingFile = file
                recordingStream = raf
                recordedBytes = 0L
                isRecording.set(true)
                file.absolutePath
            }.getOrNull()
        }
    }

    fun stopRecording(): String? {
        synchronized(recordingLock) {
            if (!isRecording.getAndSet(false)) return null
            val file = recordingFile
            val raf = recordingStream
            recordingStream = null
            if (raf != null) {
                runCatching {
                    writeWavHeader(raf, recordedBytes, sampleRate, 1, 16)
                    raf.close()
                }
            }
            return file?.takeIf { it.exists() && recordedBytes > 0L }?.absolutePath
        }
    }

    private fun appendRecordingSamples(samples: ShortArray, count: Int) {
        synchronized(recordingLock) {
            val raf = recordingStream ?: return
            val byteBuf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                byteBuf.putShort(samples[i])
            }
            runCatching {
                raf.write(byteBuf.array())
                recordedBytes += count * 2L
            }
        }
    }

    private fun writeWavHeader(
        raf: RandomAccessFile,
        dataLength: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = dataLength + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray())
        header.putInt(dataLength.toInt())
        raf.seek(0)
        raf.write(header.array())
    }

    @Suppress("DEPRECATION")
    fun stop() {
        isRunning.set(false)
        receivedFirstAudio.set(false)
        currentRemoteAddress = null
        currentRemotePort = 0
        remoteHostToResolve = ""
        speakerPreferred = false
        bluetoothPreferred = false
        isMuted.set(false)
        isOnHold.set(false)
        stopRecording()
        txJob?.cancel()
        rxJob?.cancel()
        playoutJob?.cancel()
        txJob = null
        rxJob = null
        playoutJob = null
        jitterBuffer.reset()
        releaseVoiceEffects()
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
        runCatching {
            rtpSocket?.close()
        }
        rtpSocket = null
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.isMicrophoneMute = false
            audioManager.mode = previousAudioMode
        }
        abandonCallAudioFocus()
    }
}
