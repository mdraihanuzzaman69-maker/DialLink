package com.example.sip

import kotlin.math.abs

/**
 * Low-latency adaptive jitter buffer tuned for real-time VoIP on both strong Wi-Fi and weak mobile networks.
 * Starts playing after just 1 frame (20ms), grows smoothly up to 100ms only when real jitter persists,
 * and aggressively trims stale bursts so voice stays tight and never falls behind.
 */
class AdaptiveJitterBuffer(
    private val samplesPerFrame: Int = 160,
    private val minTargetFrames: Int = 1,  // 20ms ultra-low latency on good connections
    private val maxTargetFrames: Int = 5,  // 100ms cap even on weak networks
    private val maxQueueFrames: Int = 8    // Hard cap (160ms) prevents accumulating voice delay
) {
    private val lock = Any()
    private val buffer = HashMap<Int, ShortArray>(16)

    private var initialized = false
    private var expectedSeq = 0
    private var lastSsrc = 0
    private var isBuffering = true
    private var targetFrames = 1
    private var packetsSeen = 0

    // RFC 3550 smoothed jitter estimate (ms)
    private var lastTransitMs = 0.0
    private var hasTransit = false
    private var jitterMs = 0.0

    // Packet Loss Concealment state
    private val lastGoodFrame = ShortArray(samplesPerFrame)
    private val plcScratch = ShortArray(samplesPerFrame)
    private var consecutiveLost = 0
    private var consecutiveOverflowTicks = 0

    fun reset() {
        synchronized(lock) {
            buffer.clear()
            initialized = false
            expectedSeq = 0
            lastSsrc = 0
            isBuffering = true
            targetFrames = 1
            packetsSeen = 0
            lastTransitMs = 0.0
            hasTransit = false
            jitterMs = 0.0
            lastGoodFrame.fill(0)
            consecutiveLost = 0
            consecutiveOverflowTicks = 0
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
            if (!initialized || ssrc != lastSsrc) {
                buffer.clear()
                initialized = true
                lastSsrc = ssrc
                expectedSeq = seq and 0xFFFF
                isBuffering = true
                hasTransit = false
                jitterMs = 0.0
                targetFrames = 1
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

            val copyLen = sampleCount.coerceIn(1, samplesPerFrame * 4)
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
                val tailLen = frame.size.coerceAtMost(samplesPerFrame)
                System.arraycopy(frame, frame.size - tailLen, lastGoodFrame, 0, tailLen)
                if (tailLen < samplesPerFrame) {
                    lastGoodFrame.fill(0, tailLen, samplesPerFrame)
                }
                consecutiveLost = 0
                return frame
            }

            // Missing frame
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
        val gain = when (consecutiveLost) {
            1 -> 0.65f
            2 -> 0.35f
            3 -> 0.12f
            else -> 0.0f
        }
        if (gain <= 0f) {
            plcScratch.fill(0)
        } else {
            for (i in 0 until samplesPerFrame) {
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
