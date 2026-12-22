package com.example.sip

import kotlin.math.abs

/**
 * Adaptive jitter buffer with out-of-order packet reordering and smooth Packet Loss Concealment (PLC).
 * Keeps VoIP voice intelligible on weak 3G/4G/Wi-Fi networks where packets arrive late, bursty, or dropped.
 */
class AdaptiveJitterBuffer(
    private val samplesPerFrame: Int = 160,
    private val minTargetFrames: Int = 3,   // 60ms cushion on strong networks
    private val maxTargetFrames: Int = 10,  // 200ms cushion on weak/high-jitter networks
    private val maxQueueFrames: Int = 24    // Hard cap to prevent runaway latency
) {
    private val lock = Any()
    private val buffer = HashMap<Int, ShortArray>(32)

    private var initialized = false
    private var expectedSeq = 0
    private var lastSsrc = 0
    private var isBuffering = true
    private var targetFrames = 4 // Start slightly buffered (80ms) for instant mobile stability

    // RFC 3550 jitter estimation (in milliseconds)
    private var lastTransitMs = 0.0
    private var hasTransit = false
    private var jitterMs = 0.0

    // Packet Loss Concealment state
    private val lastGoodFrame = ShortArray(samplesPerFrame)
    private val plcScratch = ShortArray(samplesPerFrame)
    private var consecutiveLost = 0

    // Rolling packet-loss stats for logging/diagnostics
    private var totalExpected = 0
    private var totalLost = 0

    fun reset() {
        synchronized(lock) {
            buffer.clear()
            initialized = false
            expectedSeq = 0
            lastSsrc = 0
            isBuffering = true
            targetFrames = 4
            lastTransitMs = 0.0
            hasTransit = false
            jitterMs = 0.0
            lastGoodFrame.fill(0)
            consecutiveLost = 0
            totalExpected = 0
            totalLost = 0
        }
    }

    /**
     * Inserts a decoded PCM16 frame ordered strictly by its 16-bit RTP sequence number.
     */
    fun push(seq: Int, timestamp: Long, ssrc: Int, pcm: ShortArray, sampleCount: Int) {
        val nowMs = System.nanoTime() / 1_000_000.0
        val arrivalTsMs = timestamp / 8.0 // 8kHz -> 8 samples per ms
        val transitMs = nowMs - arrivalTsMs

        synchronized(lock) {
            // Reset cleanly on SSRC switch (e.g. early media -> real call audio) or massive jump
            if (!initialized || ssrc != lastSsrc) {
                buffer.clear()
                initialized = true
                lastSsrc = ssrc
                expectedSeq = seq and 0xFFFF
                isBuffering = true
                hasTransit = false
                jitterMs = 0.0
                consecutiveLost = 0
            } else {
                val delta = seqDiff(seq, expectedSeq)
                if (delta < -500 || delta > 500) {
                    buffer.clear()
                    expectedSeq = seq and 0xFFFF
                    isBuffering = true
                    hasTransit = false
                } else if (delta < 0) {
                    // Too late — already played or concealed
                    return
                }
            }

            // Update RFC 3550 smoothed jitter estimate
            if (hasTransit) {
                val d = abs(transitMs - lastTransitMs)
                if (d < 2000.0) {
                    jitterMs += (d - jitterMs) / 16.0
                }
            }
            lastTransitMs = transitMs
            hasTransit = true

            // Adapt target cushion smoothly based on real network jitter
            val neededFrames = when {
                jitterMs > 120.0 -> maxTargetFrames
                jitterMs > 85.0 -> 8
                jitterMs > 55.0 -> 6
                jitterMs > 30.0 -> 4
                else -> minTargetFrames
            }
            // Grow fast on spikes, shrink slowly to avoid audio glitches
            targetFrames = if (neededFrames > targetFrames) {
                neededFrames
            } else {
                (targetFrames - 1).coerceAtLeast(neededFrames)
            }

            val copyLen = sampleCount.coerceIn(1, samplesPerFrame * 4)
            val frame = ShortArray(copyLen)
            System.arraycopy(pcm, 0, frame, 0, copyLen)
            buffer[seq and 0xFFFF] = frame

            // Trim oldest excess frames if a huge burst arrives after a stall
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
     * Pulls the next 20ms frame for AudioTrack playback.
     * Returns null only during the brief initial pre-buffer phase so caller plays nothing yet.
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

            totalExpected++
            val frame = buffer.remove(expectedSeq)
            if (frame != null) {
                expectedSeq = (expectedSeq + 1) and 0xFFFF
                val tailLen = frame.size.coerceAtMost(samplesPerFrame)
                System.arraycopy(frame, frame.size - tailLen, lastGoodFrame, 0, tailLen)
                if (tailLen < samplesPerFrame) {
                    lastGoodFrame.fill(0, tailLen, samplesPerFrame)
                }
                consecutiveLost = 0
                return frame
            }

            // Packet missing — check if buffer completely ran dry
            totalLost++
            if (buffer.isEmpty()) {
                consecutiveLost++
                if (consecutiveLost >= 6) {
                    // Network stalled >120ms — gently re-buffer while emitting comfort fade
                    isBuffering = true
                    targetFrames = (targetFrames + 1).coerceAtMost(maxTargetFrames)
                }
                return generatePlcFrame()
            }

            // Next packet might exist slightly ahead (single dropped packet)
            expectedSeq = (expectedSeq + 1) and 0xFFFF
            consecutiveLost++
            return generatePlcFrame()
        }
    }

    /**
     * Smooth Packet Loss Concealment: repeats the last valid 20ms waveform with decaying gain
     * so weak-network packet drops sound soft and natural instead of harsh clicks/dropouts.
     */
    private fun generatePlcFrame(): ShortArray {
        val gain = when (consecutiveLost) {
            1 -> 0.72f
            2 -> 0.45f
            3 -> 0.22f
            4 -> 0.08f
            else -> 0.0f
        }
        if (gain <= 0f) {
            plcScratch.fill(0)
        } else {
            for (i in 0 until samplesPerFrame) {
                // Slight edge tapering prevents audible pop at frame boundary
                val fade = if (i > samplesPerFrame - 16) {
                    gain * ((samplesPerFrame - i) / 16f)
                } else {
                    gain
                }
                plcScratch[i] = (lastGoodFrame[i] * fade).toInt().coerceIn(-32768, 32767).toShort()
            }
            System.arraycopy(plcScratch, 0, lastGoodFrame, 0, samplesPerFrame)
        }
        return plcScratch
    }

    private fun seqDiff(a: Int, b: Int): Int {
        var diff = (a and 0xFFFF) - (b and 0xFFFF)
        if (diff > 32768) diff -= 65536
        if (diff < -32768) diff += 65536
        return diff
    }
}
