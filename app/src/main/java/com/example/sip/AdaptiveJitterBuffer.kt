package com.example.sip

import kotlin.math.abs

data class JitterQualitySnapshot(
    val jitterMs: Int,
    val lossPercent: Int,
    val bufferedFrames: Int,
    val hasPackets: Boolean
)

/**
 * Low-latency adaptive jitter buffer tuned for real-time VoIP on both strong Wi-Fi and weak mobile networks.
 * Starts playing after just 1 frame (20ms), grows smoothly up to 100ms only when real jitter persists,
 * and aggressively trims stale bursts so voice stays tight and never falls behind.
 */
class AdaptiveJitterBuffer(
    @Volatile private var samplesPerFrame: Int = 160,
    private var minTargetFrames: Int = 3,  // 60ms cushion avoids underrun crackling on Wi-Fi/4G jitter
    private var maxTargetFrames: Int = 7,  // 140ms cap on normal connections
    private var maxQueueFrames: Int = 12   // Hard cap (240ms) prevents accumulating voice delay
) {
    private val lock = Any()
    private val buffer = HashMap<Int, ShortArray>(24)

    private var weakNetworkMode = false
    private var initialized = false
    private var expectedSeq = 0
    private var lastSsrc = 0
    private var isBuffering = true
    private var targetFrames = 2
    private var packetsSeen = 0

    // RFC 3550 smoothed jitter estimate (ms)
    private var lastTransitMs = 0.0
    private var hasTransit = false
    private var jitterMs = 0.0

    // RFC 3550 RX sequence-number loss tracking (separate from playout underruns / DTX pauses)
    private var rxLossInitialized = false
    private var rxLastSsrc = 0
    private var rxMaxSeq = 0
    private var rxWindowReceived = 0
    private var rxWindowLost = 0
    private val rxMissingSeqs = HashSet<Int>(32)

    // Packet Loss Concealment state (supports 10ms / 20ms / 30ms / 40ms / bundled packets up to 1280 samples)
    private val lastGoodFrame = ShortArray(320 * 4)
    private val plcScratch = ShortArray(320 * 4)
    private var lastGoodFrameLen = samplesPerFrame
    private var consecutiveLost = 0
    private var consecutiveOverflowTicks = 0

    fun configureFrameSamples(newSamplesPerFrame: Int) {
        synchronized(lock) {
            samplesPerFrame = newSamplesPerFrame.coerceIn(80, 320)
            lastGoodFrameLen = samplesPerFrame
        }
    }

    fun setWeakNetworkMode(enabled: Boolean) {
        synchronized(lock) {
            weakNetworkMode = enabled
            if (enabled) {
                minTargetFrames = 4
                maxTargetFrames = 10
                maxQueueFrames = 16
                if (targetFrames < 4) targetFrames = 4
            } else {
                minTargetFrames = 3
                maxTargetFrames = 7
                maxQueueFrames = 12
                if (targetFrames > 7) targetFrames = 7
            }
        }
    }

    fun reset() {
        synchronized(lock) {
            buffer.clear()
            initialized = false
            expectedSeq = 0
            lastSsrc = 0
            isBuffering = true
            targetFrames = minTargetFrames
            packetsSeen = 0
            lastTransitMs = 0.0
            hasTransit = false
            jitterMs = 0.0
            lastGoodFrame.fill(0)
            lastGoodFrameLen = samplesPerFrame
            consecutiveLost = 0
            consecutiveOverflowTicks = 0
            rxLossInitialized = false
            rxLastSsrc = 0
            rxMaxSeq = 0
            rxWindowReceived = 0
            rxWindowLost = 0
            rxMissingSeqs.clear()
        }
    }

    /**
     * Records non-audio RTP packets (e.g., DTMF PT=101, Comfort Noise PT=13) so their sequence
     * numbers are never counted as lost voice packets.
     */
    fun noteNonAudioPacket(seq: Int, ssrc: Int) {
        synchronized(lock) {
            trackRxSequenceLocked(seq and 0xFFFF, ssrc, countAsVoice = false)
        }
    }

    private fun trackRxSequenceLocked(normSeq: Int, ssrc: Int, countAsVoice: Boolean) {
        if (!rxLossInitialized || ssrc != rxLastSsrc) {
            rxLossInitialized = true
            rxLastSsrc = ssrc
            rxMaxSeq = normSeq
            rxMissingSeqs.clear()
            if (countAsVoice) rxWindowReceived++
            return
        }
        val delta = seqDiff(normSeq, rxMaxSeq)
        when {
            delta == 1 -> {
                rxMaxSeq = normSeq
                if (countAsVoice) rxWindowReceived++
            }
            delta in 2..200 -> {
                // Record actually skipped sequence numbers so out-of-order arrivals can heal them
                var s = (rxMaxSeq + 1) and 0xFFFF
                var added = 0
                while (s != normSeq && added < 64) {
                    if (rxMissingSeqs.add(s)) {
                        rxWindowLost++
                    }
                    s = (s + 1) and 0xFFFF
                    added++
                }
                if (rxMissingSeqs.size > 128) {
                    rxMissingSeqs.clear()
                }
                rxMaxSeq = normSeq
                if (countAsVoice) rxWindowReceived++
            }
            delta > 200 || delta < -250 -> {
                // Sequence jump / stream restart — reset loss window cleanly
                rxMaxSeq = normSeq
                rxMissingSeqs.clear()
                rxWindowReceived = if (countAsVoice) 1 else 0
                rxWindowLost = 0
            }
            delta < 0 -> {
                // Out-of-order packet arrived late — credit back if it was previously marked missing
                if (rxMissingSeqs.remove(normSeq) && rxWindowLost > 0) {
                    rxWindowLost--
                }
                if (countAsVoice) rxWindowReceived++
            }
            // delta == 0: duplicate packet, ignore
        }
    }

    fun qualitySnapshot(): JitterQualitySnapshot {
        synchronized(lock) {
            val total = rxWindowReceived + rxWindowLost
            // Require at least 25 received packets in the window before reporting loss percentage
            // so startup bursts or brief DTX pauses never flash a bogus "Weak • 80% loss" badge.
            val hasEnoughSamples = rxWindowReceived >= 25 && total > 0
            val lossPct = if (hasEnoughSamples) {
                ((rxWindowLost * 100f) / total).toInt().coerceIn(0, 100)
            } else {
                0
            }
            val snap = JitterQualitySnapshot(
                jitterMs = jitterMs.toInt().coerceAtLeast(0),
                lossPercent = lossPct,
                bufferedFrames = buffer.size,
                hasPackets = hasEnoughSamples
            )
            // Keep rolling window responsive (~2-4 seconds per sample)
            if (total >= 60) {
                rxWindowReceived = 0
                rxWindowLost = 0
                rxMissingSeqs.clear()
            }
            return snap
        }
    }

    /**
     * Inserts a decoded PCM16 RTP frame ordered by its 16-bit sequence number.
     */
    fun push(seq: Int, timestamp: Long, ssrc: Int, pcm: ShortArray, sampleCount: Int) {
        val nowMs = System.nanoTime() / 1_000_000.0
        val arrivalTsMs = timestamp / 8.0 // 8kHz -> 8 samples per ms
        val transitMs = nowMs - arrivalTsMs

        synchronized(lock) {
            val normSeq = seq and 0xFFFF
            trackRxSequenceLocked(normSeq, ssrc, countAsVoice = true)
            if (!initialized || ssrc != lastSsrc) {
                buffer.clear()
                initialized = true
                lastSsrc = ssrc
                expectedSeq = normSeq
                isBuffering = true
                hasTransit = false
                jitterMs = 0.0
                targetFrames = minTargetFrames
                packetsSeen = 0
                consecutiveLost = 0
                consecutiveOverflowTicks = 0
            } else {
                val delta = seqDiff(seq, expectedSeq)
                if (delta < -250 || delta > 250) {
                    buffer.clear()
                    expectedSeq = seq and 0xFFFF
                    isBuffering = true
                    hasTransit = false
                    packetsSeen = 0
                } else if (delta < 0) {
                    // Late packet arrived after playout — discard to keep call real-time
                    return
                }
            }

            packetsSeen++
            // Skip initial 2 call-setup packets so startup burst doesn't inflate jitter cushion
            if (packetsSeen > 2 && hasTransit) {
                val d = abs(transitMs - lastTransitMs)
                if (d < 500.0) {
                    jitterMs += (d - jitterMs) / 16.0
                }
            }
            lastTransitMs = transitMs
            hasTransit = true

            val neededFrames = when {
                jitterMs > 90.0 -> maxTargetFrames
                jitterMs > 60.0 -> 4
                jitterMs > 35.0 -> 3
                jitterMs > 18.0 -> 2
                else -> minTargetFrames
            }
            targetFrames = if (neededFrames > targetFrames) {
                // Step up gently by +1 frame to prevent sudden latency jumps
                (targetFrames + 1).coerceAtMost(maxTargetFrames)
            } else {
                (targetFrames - 1).coerceAtLeast(neededFrames)
            }

            val copyLen = sampleCount.coerceIn(1, lastGoodFrame.size)
            val frame = ShortArray(copyLen)
            System.arraycopy(pcm, 0, frame, 0, copyLen)
            buffer[seq and 0xFFFF] = frame

            // Aggressively drop stale oldest frames if burst pushes queue past maxQueueFrames
            if (buffer.size > maxQueueFrames) {
                var drops = buffer.size - targetFrames.coerceAtLeast(minTargetFrames)
                while (drops > 0 && buffer.isNotEmpty()) {
                    buffer.remove(expectedSeq)
                    expectedSeq = (expectedSeq + 1) and 0xFFFF
                    drops--
                }
            }
        }
    }

    /**
     * Pulls the next RTP frame for AudioTrack playback.
     * Self-heals excess buildup by skipping 1 stale frame if the queue stays above target.
     */
    fun pop(): ShortArray? {
        synchronized(lock) {
            if (!initialized) return null

            if (isBuffering) {
                if (buffer.size < targetFrames) {
                    return null
                }
                isBuffering = false
            }

            // Self-heal growing delay: if queue stays bloated past target+2, skip oldest frame once
            if (buffer.size > targetFrames + 2) {
                consecutiveOverflowTicks++
                if (consecutiveOverflowTicks >= 3) {
                    buffer.remove(expectedSeq)
                    expectedSeq = (expectedSeq + 1) and 0xFFFF
                    consecutiveOverflowTicks = 0
                }
            } else {
                consecutiveOverflowTicks = 0
            }

            val frame = buffer.remove(expectedSeq)
            if (frame != null) {
                expectedSeq = (expectedSeq + 1) and 0xFFFF
                val tailLen = frame.size.coerceIn(1, lastGoodFrame.size)
                System.arraycopy(frame, 0, lastGoodFrame, 0, tailLen)
                lastGoodFrameLen = tailLen
                consecutiveLost = 0
                return frame
            }

            // Missing frame at playout (could be DTX/silence or jitter underrun — real loss is tracked in push())
            consecutiveLost++
            if (buffer.isEmpty()) {
                // Only re-enter pre-buffer after a long real outage (240ms+)
                if (consecutiveLost >= 12) {
                    isBuffering = true
                    targetFrames = targetFrames.coerceAtLeast(2)
                }
                return generatePlcFrame()
            }

            // Single dropped packet — jump expectedSeq cleanly and play soft PLC fill
            expectedSeq = (expectedSeq + 1) and 0xFFFF
            return generatePlcFrame()
        }
    }

    private fun generatePlcFrame(): ShortArray {
        val len = lastGoodFrameLen.coerceIn(samplesPerFrame, plcScratch.size)
        val gain = when (consecutiveLost) {
            1 -> 0.45f
            2 -> 0.18f
            else -> 0.0f
        }
        val out = ShortArray(len)
        if (gain > 0f) {
            val edge = minOf(20, len / 4)
            for (i in 0 until len) {
                // Smooth fade-in and fade-out eliminates 50Hz sawtooth discontinuity buzzing
                val env = when {
                    i < edge -> gain * (i / edge.toFloat())
                    i > len - edge -> gain * ((len - i) / edge.toFloat())
                    else -> gain
                }
                val s = (lastGoodFrame[i] * env).toInt().coerceIn(-32768, 32767).toShort()
                out[i] = s
                lastGoodFrame[i] = s
            }
        }
        return out
    }

    private fun seqDiff(a: Int, b: Int): Int {
        var diff = (a and 0xFFFF) - (b and 0xFFFF)
        if (diff > 32768) diff -= 65536
        if (diff < -32768) diff += 65536
        return diff
    }
}
