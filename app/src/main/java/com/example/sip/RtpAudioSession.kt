package com.example.sip

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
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
 * Real UDP RTP audio session streaming 8kHz mono G.711 (PCMU/PCMA) packets with
 * modern Android 12+ AudioManager.setCommunicationDevice loudspeaker/earpiece routing,
 * early media support, mute, hold, and optional app-private WAV recording.
 */
class RtpAudioSession(private val context: Context) {
    private val sampleRate = 8000
    private val samplesPerFrame = 160 // 20ms at 8kHz
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var rtpSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var txJob: Job? = null
    private var rxJob: Job? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var speakerPreferred: Boolean = false

    private val isMuted = AtomicBoolean(false)
    private val isOnHold = AtomicBoolean(false)
    private val isRunning = AtomicBoolean(false)
    private val isRecording = AtomicBoolean(false)
    private val receivedFirstAudio = AtomicBoolean(false)

    private var recordingFile: File? = null
    private var recordingStream: RandomAccessFile? = null
    private var recordedBytes: Long = 0L
    private val recordingLock = Any()

    fun allocateLocalPort(): Int {
        val current = rtpSocket
        if (current != null && !current.isClosed) return current.localPort
        val socket = DatagramSocket(0).apply { reuseAddress = true }
        rtpSocket = socket
        return socket.localPort
    }

    /**
     * Prepare audio communication mode & loudspeaker routing immediately (even during ringing).
     */
    fun prepareCommunicationMode(useSpeaker: Boolean) {
        speakerPreferred = useSpeaker
        runCatching {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                previousAudioMode = audioManager.mode
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }
        }
        applyAudioRoute(useSpeaker)
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        remoteHost: String,
        remotePort: Int,
        codec: SipCodec,
        hasMicPermission: Boolean,
        onFirstAudioPacket: (() -> Unit)? = null
    ) {
        if (isRunning.getAndSet(true)) return
        receivedFirstAudio.set(false)
        val socket = rtpSocket ?: DatagramSocket(0).also { rtpSocket = it }
        socket.soTimeout = 1000

        prepareCommunicationMode(speakerPreferred)

        val minBufTrack = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(samplesPerFrame * 4)

        val track = AudioTrack.Builder()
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
            .build()
        audioTrack = track
        runCatching { track.play() }

        if (hasMicPermission) {
            val minBufRec = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(samplesPerFrame * 4)
            runCatching {
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBufRec
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    audioRecord = rec
                    rec.startRecording()
                } else {
                    rec.release()
                }
            }
        }

        val remoteAddr = runCatching { InetAddress.getByName(remoteHost) }.getOrNull() ?: return

        txJob = scope.launch(Dispatchers.IO) {
            val pcmBuf = ShortArray(samplesPerFrame)
            val packetBuf = ByteArray(12 + samplesPerFrame)
            val ssrc = Random.nextInt()
            var seq = Random.nextInt(0, 65535)
            var ts = Random.nextInt()
            val frameStartNs = System.nanoTime()
            var frameIndex = 0L

            while (isActive && isRunning.get()) {
                val rec = audioRecord
                val readCount = if (rec != null && !isMuted.get() && !isOnHold.get()) {
                    rec.read(pcmBuf, 0, samplesPerFrame)
                } else {
                    pcmBuf.fill(0)
                    samplesPerFrame
                }
                if (readCount > 0) {
                    packetBuf[0] = 0x80.toByte()
                    packetBuf[1] = codec.payloadType.toByte()
                    packetBuf[2] = ((seq shr 8) and 0xFF).toByte()
                    packetBuf[3] = (seq and 0xFF).toByte()
                    packetBuf[4] = ((ts shr 24) and 0xFF).toByte()
                    packetBuf[5] = ((ts shr 16) and 0xFF).toByte()
                    packetBuf[6] = ((ts shr 8) and 0xFF).toByte()
                    packetBuf[7] = (ts and 0xFF).toByte()
                    packetBuf[8] = ((ssrc shr 24) and 0xFF).toByte()
                    packetBuf[9] = ((ssrc shr 16) and 0xFF).toByte()
                    packetBuf[10] = ((ssrc shr 8) and 0xFF).toByte()
                    packetBuf[11] = (ssrc and 0xFF).toByte()

                    for (i in 0 until samplesPerFrame) {
                        val s = if (i < readCount) pcmBuf[i] else 0
                        packetBuf[12 + i] = G711Codec.encode(s, codec)
                    }
                    runCatching {
                        socket.send(DatagramPacket(packetBuf, packetBuf.size, remoteAddr, remotePort))
                    }
                    seq = (seq + 1) and 0xFFFF
                    ts += samplesPerFrame
                }

                frameIndex++
                val nextNs = frameStartNs + frameIndex * 20_000_000L
                val sleepMs = (nextNs - System.nanoTime()) / 1_000_000L
                if (sleepMs > 0) {
                    runCatching { Thread.sleep(sleepMs) }
                }
            }
        }

        rxJob = scope.launch(Dispatchers.IO) {
            val rxBuf = ByteArray(1500)
            val pcmOut = ShortArray(samplesPerFrame * 4)
            while (isActive && isRunning.get()) {
                val packet = DatagramPacket(rxBuf, rxBuf.size)
                val received = runCatching {
                    socket.receive(packet)
                    true
                }.getOrDefault(false)
                if (!received || packet.length <= 12) continue

                val csrcCount = rxBuf[0].toInt() and 0x0F
                val headerSize = 12 + csrcCount * 4
                if (packet.length <= headerSize) continue

                if (receivedFirstAudio.compareAndSet(false, true)) {
                    onFirstAudioPacket?.invoke()
                }

                val pt = rxBuf[1].toInt() and 0x7F
                val rxCodec = if (pt == SipCodec.PCMA.payloadType) SipCodec.PCMA else SipCodec.PCMU
                val payloadLen = (packet.length - headerSize).coerceAtMost(pcmOut.size)

                for (i in 0 until payloadLen) {
                    pcmOut[i] = G711Codec.decode(rxBuf[headerSize + i], rxCodec)
                }

                if (!isOnHold.get()) {
                    audioTrack?.write(pcmOut, 0, payloadLen)
                    if (isRecording.get()) {
                        appendRecordingSamples(pcmOut, payloadLen)
                    }
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted.set(muted)
    }

    fun setOnHold(hold: Boolean) {
        isOnHold.set(hold)
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        speakerPreferred = enabled
        applyAudioRoute(enabled)
    }

    @Suppress("DEPRECATION")
    private fun applyAudioRoute(useSpeaker: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val targetType = if (useSpeaker) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val device = devices.firstOrNull { it.type == targetType }
                if (device != null) {
                    audioManager.setCommunicationDevice(device)
                } else if (!useSpeaker) {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                audioManager.isSpeakerphoneOn = useSpeaker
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
        speakerPreferred = false
        stopRecording()
        txJob?.cancel()
        rxJob?.cancel()
        txJob = null
        rxJob = null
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
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = previousAudioMode
        }
    }
}
