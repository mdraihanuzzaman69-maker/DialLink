package com.example

import com.example.sip.SipCodec
import com.example.sip.SipEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SipAnswerSdpTest {

    @Test
    fun buildSdpAnswer_pcmu_containsOnlyPcmuAndTelephoneEventWithSendRecv() {
        val sdp = SipEngine.buildSdpAnswer(
            localIp = "10.20.30.40",
            localRtpPort = 42000,
            chosenCodec = SipCodec.PCMU,
            ptimeMs = 20
        )
        assertTrue(sdp.contains("m=audio 42000 RTP/AVP 0 101\r\n"))
        assertTrue(sdp.contains("a=rtpmap:0 PCMU/8000\r\n"))
        assertFalse(sdp.contains("a=rtpmap:8 PCMA/8000"))
        assertTrue(sdp.contains("a=ptime:20\r\n"))
        assertTrue(sdp.contains("a=sendrecv\r\n"))
    }

    @Test
    fun buildSdpAnswer_pcma_containsOnlyPcmaAndTelephoneEventWithSendRecv() {
        val sdp = SipEngine.buildSdpAnswer(
            localIp = "100.64.5.6",
            localRtpPort = 39812,
            chosenCodec = SipCodec.PCMA,
            ptimeMs = 20
        )
        assertTrue(sdp.contains("m=audio 39812 RTP/AVP 8 101\r\n"))
        assertTrue(sdp.contains("a=rtpmap:8 PCMA/8000\r\n"))
        assertFalse(sdp.contains("a=rtpmap:0 PCMU/8000"))
        assertTrue(sdp.contains("a=sendrecv\r\n"))
    }

    @Test
    fun parseSdpEndpoint_prefersAudioSectionConnectionIpOverSessionAndIgnoresVideo() {
        val invite = buildString {
            append("INVITE sip:user@example.com SIP/2.0\r\n")
            append("Content-Type: application/sdp\r\n\r\n")
            append("v=0\r\n")
            append("c=IN IP4 1.1.1.1\r\n")
            append("m=audio 25000 RTP/AVP 0 8 101\r\n")
            append("c=IN IP4 203.0.113.10\r\n")
            append("a=ptime:20\r\n")
            append("m=video 26000 RTP/AVP 96\r\n")
            append("c=IN IP4 198.51.100.99\r\n")
        }
        val endpoint = SipEngine.parseSdpEndpointFromMessage(invite)
        assertNotNull(endpoint)
        assertEquals("203.0.113.10", endpoint!!.host)
        assertEquals(25000, endpoint.port)
        assertEquals(SipCodec.PCMU, endpoint.codec)
        assertEquals(20, endpoint.ptimeMs)
    }

    @Test
    fun parseSdpEndpoint_fallsBackToSessionIpAndPicksFirstG711Codec() {
        val invite = buildString {
            append("INVITE sip:user@example.com SIP/2.0\r\n")
            append("Content-Type: application/sdp\r\n\r\n")
            append("v=0\r\n")
            append("c=IN IP4 103.55.10.22\r\n")
            append("m=audio 18444 RTP/AVP 18 8 0 101\r\n")
            append("a=rtpmap:8 PCMA/8000\r\n")
            append("a=rtpmap:0 PCMU/8000\r\n")
        }
        val endpoint = SipEngine.parseSdpEndpointFromMessage(invite)
        assertNotNull(endpoint)
        assertEquals("103.55.10.22", endpoint!!.host)
        assertEquals(18444, endpoint.port)
        assertEquals(SipCodec.PCMA, endpoint.codec)
    }

    @Test
    fun resolveAnswerSdpHost_fallsBackToPublicIpWhenLocalIsLoopback() {
        assertEquals("103.10.20.30", SipEngine.resolveAnswerSdpHost("127.0.0.1", "103.10.20.30"))
        assertEquals("192.168.1.44", SipEngine.resolveAnswerSdpHost("192.168.1.44", "103.10.20.30"))
    }
}
