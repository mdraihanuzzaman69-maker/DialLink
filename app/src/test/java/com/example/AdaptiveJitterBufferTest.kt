package com.example

import com.example.sip.AdaptiveJitterBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveJitterBufferTest {

    private fun silenceFrame(size: Int = 160): ShortArray = ShortArray(size)

    @Test
    fun playoutUnderrunsDoNotCauseFalsePacketLoss() {
        val jb = AdaptiveJitterBuffer()
        val ssrc = 1234
        // Push 30 sequential RTP packets with zero network loss
        for (i in 0 until 30) {
            jb.push(seq = i, timestamp = i * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
        }
        // Drain buffer and cause 20 extra empty pops (simulating brief DTX/playout jitter)
        repeat(50) { jb.pop() }

        val snap = jb.qualitySnapshot()
        assertTrue(snap.hasPackets)
        assertEquals(0, snap.lossPercent)
    }

    @Test
    fun nonAudioPacketsDoNotCreateLossGaps() {
        val jb = AdaptiveJitterBuffer()
        val ssrc = 5678
        var seq = 100
        repeat(15) {
            jb.push(seq = seq, timestamp = seq * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
            seq++
        }
        // Interleave 5 DTMF / Comfort Noise packets
        repeat(5) {
            jb.noteNonAudioPacket(seq = seq, ssrc = ssrc)
            seq++
        }
        repeat(15) {
            jb.push(seq = seq, timestamp = seq * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
            seq++
        }

        val snap = jb.qualitySnapshot()
        assertTrue(snap.hasPackets)
        assertEquals(0, snap.lossPercent)
    }

    @Test
    fun warmUpPreventsEarlyLossSpike() {
        val jb = AdaptiveJitterBuffer()
        val ssrc = 999
        // Only 10 packets received with gaps — should NOT report Weak/loss yet
        for (i in 0 until 10) {
            jb.push(seq = i * 2, timestamp = i * 320L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
        }
        val snap = jb.qualitySnapshot()
        assertFalse(snap.hasPackets)
        assertEquals(0, snap.lossPercent)
    }

    @Test
    fun realMissingPacketsAndOutOfOrderHealingAreTrackedAccurately() {
        val jb = AdaptiveJitterBuffer()
        val ssrc = 4321
        // Send 30 packets skipping seq 10 and 20 (2 missing out of 32 expected = ~6%)
        for (i in 0 until 32) {
            if (i == 10 || i == 20) continue
            jb.push(seq = i, timestamp = i * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
        }
        val snapLoss = jb.qualitySnapshot()
        assertTrue(snapLoss.hasPackets)
        assertEquals(6, snapLoss.lossPercent)

        // Now deliver both out-of-order packets before rollover -> loss heals to 0%
        jb.push(seq = 10, timestamp = 10 * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
        jb.push(seq = 20, timestamp = 20 * 160L, ssrc = ssrc, pcm = silenceFrame(), sampleCount = 160)
        val snapHealed = jb.qualitySnapshot()
        assertEquals(0, snapHealed.lossPercent)
    }
}
