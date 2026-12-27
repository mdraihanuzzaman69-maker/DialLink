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
    private var minTargetFrames: Int = 1,  // 20ms ultra-low latency on good connections
    private var maxTargetFrames: Int = 5,  // 100ms cap on good connections
    private var maxQueueFrames: Int = 8    // Hard cap (160ms) prevents accumulating voice delay
) {
    private val lock = Any()
    private val buffer = HashMap<Int, ShortArray>(24)

    private var weakNetworkMode = false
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

    // Packet Loss Concealment state (supports 10ms / 20ms / 30ms / 40ms / bundled packets up to 1280 samples)
    private val lastGoodFrame = ShortArray(320 * 4)
    private val plcScratch = ShortArray(320 * 4)
    private var lastGoodFrameLen = samplesPerFrame
    private var consecutiveLost = 0
    private var consecutiveOverflowTicks = 0
    private var windowGoodPackets = 0
    private var windowLostPackets = 0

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
                minTargetFrames = 2
                maxTargetFrames = 8
                maxQueueFrames = 12
                if (targetFrames < 2) targetFrames = 2
            } else {
                minTargetFrames = 1
                maxTargetFrames = 5
                maxQueueFrames = 8
                if (targetFrames > 5) targetFrames = 5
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
            windowGoodPackets = 0
            windowLostPackets = 0
        }
    }

    fun qualitySnapshot(): JitterQualitySnapshot {
        synchronized(lock) {
            val total = windowGoodPackets + windowLostPackets
            val lossPct = if (total > 0) ((windowLostPackets * 100f) / total).toInt().coerceIn(0, 100) else 0
            val snap = JitterQualitySnapshot(
                jitterMs = jitterMs.toInt().coerceAtLeast(0),
                lossPercent = lossPct,
                bufferedFrames = buffer.size,
                hasPackets = packetsSeen > 0
            )
            // Keep rolling window responsive (~2-4 seconds per sample)
            if (total >= 20) {
                windowGoodPackets = 0
                windowLostPackets = 0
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
                windowGoodPackets++
                return frame
            }

            // Missing frame
            consecutiveLost++
            windowLostPackets++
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
            1 -> 0.65f
            2 -> 0.38f
            3 -> 0.16f
            else -> 0.0f
        }
        val out = ShortArray(len)
        if (gain > 0f) {
            for (i in 0 until len) {
                val fade = if (i > len - 16) {
                    gain * ((len - i) / 16f)
                } else {
                    gain
                }
                val s = (lastGoodFrame[i] * fade).toInt().coerceIn(-32768, 32767).toShort()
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
