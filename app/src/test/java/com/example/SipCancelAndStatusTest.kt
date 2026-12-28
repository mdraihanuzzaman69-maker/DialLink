package com.example

import com.example.data.local.SipAccountEntity
import com.example.sip.IncomingSipInvite
import com.example.sip.SipCallException
import com.example.sip.SipCallStatusHint
import com.example.sip.SipCodec
import com.example.sip.SipEngine
import com.example.sip.SipIncomingEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class SipCancelAndStatusTest {

    private fun testAccount(port: Int) = SipAccountEntity(
        id = 1L,
        label = "TestSip",
        username = "1001",
        domain = "127.0.0.1",
        port = port,
        password = "secret",
        transport = "UDP"
    )

    private fun sendUdp(socket: DatagramSocket, msg: String, address: InetAddress, port: Int) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, port))
    }

    private fun recvUdp(socket: DatagramSocket, timeoutMs: Int = 2000): DatagramPacket {
        socket.soTimeout = timeoutMs
        val buf = ByteArray(8192)
        val pkt = DatagramPacket(buf, buf.size)
        socket.receive(pkt)
        return pkt
    }

    private fun pktText(pkt: DatagramPacket): String =
        String(pkt.data, 0, pkt.length, Charsets.UTF_8)

    private fun headerValue(msg: String, name: String): String =
        msg.lineSequence()
            .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            .orEmpty()

    @Test
    fun instantInviteCancelSends200And487AndBlocksRetransmit() = runBlocking {
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val client = SipEngine()
        val terminations = CopyOnWriteArrayList<Pair<String, String>>()
        client.onInstantCallTermination = { callId, method, _, _ ->
            terminations.add(callId to method)
        }

        try {
            // Register once via mock server so client socket & reader loop are open
            val regJob = async(Dispatchers.IO) { client.register(testAccount(serverSock.localPort), expires = 120) }
            val regPkt = recvUdp(serverSock)
            val regText = pktText(regPkt)
            assertTrue(regText.startsWith("REGISTER "))
            val regOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(regText, "Via")}\r\n")
                append("From: ${headerValue(regText, "From")}\r\n")
                append("To: ${headerValue(regText, "To")};tag=srv1\r\n")
                append("Call-ID: ${headerValue(regText, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(regText, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, regOk, regPkt.address, regPkt.port)
            val regResult = regJob.await()
            assertTrue(regResult.success)

            val clientAddr = regPkt.address
            val clientPort = regPkt.port
            val callId = "instant-missed-call-1@127.0.0.1"
            val branch = "z9hG4bK-inst-1"
            val inviteMsg = buildString {
                append("INVITE sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                append("From: \"Caller\" <sip:2002@127.0.0.1>;tag=from1\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 INVITE\r\n")
                append("Contact: <sip:2002@127.0.0.1:${serverSock.localPort}>\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            val cancelMsg = buildString {
                append("CANCEL sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                append("From: \"Caller\" <sip:2002@127.0.0.1>;tag=from1\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 CANCEL\r\n")
                append("Content-Length: 0\r\n\r\n")
            }

            // Send INVITE followed almost immediately by CANCEL (simulating missed call cut immediately)
            sendUdp(serverSock, inviteMsg, clientAddr, clientPort)
            delay(40)
            sendUdp(serverSock, cancelMsg, clientAddr, clientPort)

            val rxResponses = mutableListOf<String>()
            withTimeout(2500) {
                while (rxResponses.none { it.contains("487 Request Terminated") } ||
                    rxResponses.none { it.contains("200 OK") && it.contains("1 CANCEL") }
                ) {
                    val p = runCatching { recvUdp(serverSock, 500) }.getOrNull() ?: continue
                    val txt = pktText(p)
                    rxResponses.add(txt)
                }
            }

            assertTrue("Expected 200 OK for CANCEL", rxResponses.any { it.contains("200 OK") && it.contains("CANCEL") })
            assertTrue("Expected 487 Request Terminated for INVITE", rxResponses.any { it.contains("487 Request Terminated") && it.contains("INVITE") })
            assertTrue("Expected instant termination callback", terminations.any { it.first == callId && it.second == "CANCEL" })
            assertTrue("Expected call marked cancelled", client.isCallCancelled(callId))

            // Drain queue for INVITE then send a retransmitted INVITE — must NOT return SipIncomingEvent.Invite
            delay(100)
            sendUdp(serverSock, inviteMsg, clientAddr, clientPort)
            val retransmitResp = pktText(recvUdp(serverSock, 1500))
            assertTrue("Retransmitted INVITE after CANCEL must get 487", retransmitResp.contains("487 Request Terminated"))

            val pollResult = withTimeout(500) { client.pollIncomingSipEvent() }
            assertNull("Retransmitted cancelled INVITE must not surface as ringing invite", pollResult as? SipIncomingEvent.Invite)
        } finally {
            client.close()
            serverSock.close()
        }
    }

    @Test
    fun outgoingInviteDetectsWaiting182Busy486AndSwitchedOff480() = runBlocking {
        suspend fun runScenario(scenario: String): Triple<SipCallStatusHint?, Result<*>, String> {
            val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
            val engine = SipEngine()
            val hints = CopyOnWriteArrayList<SipCallStatusHint>()
            var cancelFlag = false
            var seenInviteText = ""

            val responder = launch {
                val pkt = recvUdp(serverSock, 2000)
                val req = pktText(pkt)
                seenInviteText = req
                val via = headerValue(req, "Via")
                val from = headerValue(req, "From")
                val to = headerValue(req, "To")
                val cid = headerValue(req, "Call-ID")
                val cseq = headerValue(req, "CSeq")

                when (scenario) {
                    "WAITING" -> {
                        val r182 = buildString {
                            append("SIP/2.0 182 Queued\r\n")
                            append("Via: $via\r\nFrom: $from\r\nTo: $to;tag=b1\r\nCall-ID: $cid\r\nCSeq: $cseq\r\n")
                            append("Alert-Info: <urn:alert:service:call-waiting>\r\n")
                            append("DialSip-Call-Status: waiting\r\n")
                            append("Content-Length: 0\r\n\r\n")
                        }
                        sendUdp(serverSock, r182, pkt.address, pkt.port)
                        // After client receives 182, respond 486 on CANCEL
                        val pkt2 = recvUdp(serverSock, 2000)
                        val req2 = pktText(pkt2)
                        val r486 = "SIP/2.0 486 Busy Here\r\nVia: $via\r\nFrom: $from\r\nTo: $to;tag=b1\r\nCall-ID: $cid\r\nCSeq: $cseq\r\nContent-Length: 0\r\n\r\n"
                        if (req2.startsWith("CANCEL")) {
                            val okC = "SIP/2.0 200 OK\r\nVia: ${headerValue(req2, "Via")}\r\nFrom: $from\r\nTo: $to;tag=b1\r\nCall-ID: $cid\r\nCSeq: ${headerValue(req2, "CSeq")}\r\nContent-Length: 0\r\n\r\n"
                            sendUdp(serverSock, okC, pkt2.address, pkt2.port)
                        }
                        sendUdp(serverSock, r486, pkt.address, pkt.port)
                    }
                    "BUSY" -> {
                        val r486 = buildString {
                            append("SIP/2.0 486 Busy Here\r\n")
                            append("Via: $via\r\nFrom: $from\r\nTo: $to;tag=b2\r\nCall-ID: $cid\r\nCSeq: $cseq\r\n")
                            append("Reason: Q.850;cause=17;text=\"User busy\"\r\n")
                            append("DialSip-Call-Status: busy\r\n")
                            append("Content-Length: 0\r\n\r\n")
                        }
                        sendUdp(serverSock, r486, pkt.address, pkt.port)
                    }
                    "SWITCHED_OFF" -> {
                        val r480 = buildString {
                            append("SIP/2.0 480 Temporarily Unavailable\r\n")
                            append("Via: $via\r\nFrom: $from\r\nTo: $to;tag=b3\r\nCall-ID: $cid\r\nCSeq: $cseq\r\n")
                            append("Reason: Q.850;cause=20;text=\"Subscriber absent\"\r\n")
                            append("DialSip-Call-Status: switched_off\r\n")
                            append("Content-Length: 0\r\n\r\n")
                        }
                        sendUdp(serverSock, r480, pkt.address, pkt.port)
                    }
                }
            }

            try {
                val res = engine.placeInvite(
                    account = testAccount(serverSock.localPort),
                    destination = "2002",
                    localRtpPort = 40000,
                    preferredCodec = SipCodec.PCMU,
                    shouldCancel = { cancelFlag },
                    onStatusHint = { h ->
                        hints.add(h)
                        if (scenario == "WAITING" && h == SipCallStatusHint.WAITING) {
                            cancelFlag = true
                        }
                    },
                    onProgress = { _, _, _ -> }
                )
                responder.join()
                return Triple(hints.firstOrNull(), res, seenInviteText)
            } finally {
                engine.close()
                serverSock.close()
            }
        }

        val (waitingHint, _, _) = runScenario("WAITING")
        assertEquals(SipCallStatusHint.WAITING, waitingHint)

        val (_, busyRes, _) = runScenario("BUSY")
        val busyEx = busyRes.exceptionOrNull() as? SipCallException
        assertNotNull("Expected SipCallException for 486", busyEx)
        assertEquals(SipCallStatusHint.BUSY, busyEx?.hint)

        val (_, offRes, _) = runScenario("SWITCHED_OFF")
        val offEx = offRes.exceptionOrNull() as? SipCallException
        assertNotNull("Expected SipCallException for 480", offEx)
        assertEquals(SipCallStatusHint.SWITCHED_OFF, offEx?.hint)
    }

    @Test
    fun unregisterSendsExpiresZeroAndWildcardContact() = runBlocking {
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val engine = SipEngine()
        try {
            val unregJob = async(Dispatchers.IO) { engine.unregister(testAccount(serverSock.localPort)) }
            val pkt = recvUdp(serverSock, 2000)
            val txt = pktText(pkt)
            assertTrue(txt.startsWith("REGISTER "))
            assertTrue("Expected Contact: *", txt.contains("Contact: *"))
            assertTrue("Expected Expires: 0", txt.contains("Expires: 0"))

            val ok = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(txt, "Via")}\r\n")
                append("From: ${headerValue(txt, "From")}\r\n")
                append("To: ${headerValue(txt, "To")};tag=u1\r\n")
                append("Call-ID: ${headerValue(txt, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(txt, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, ok, pkt.address, pkt.port)
            val res = unregJob.await()
            assertTrue(res.success)
        } finally {
            engine.close()
            serverSock.close()
        }
    }

    @Test
    fun rapidConsecutiveInvitesWithImmediateCancelAllTerminateCleanly() = runBlocking {
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val client = SipEngine()
        val terminations = CopyOnWriteArrayList<Pair<String, String>>()
        client.onInstantCallTermination = { callId, method, _, _ ->
            terminations.add(callId to method)
        }

        try {
            val regJob = async(Dispatchers.IO) { client.register(testAccount(serverSock.localPort), expires = 120) }
            val regPkt = recvUdp(serverSock)
            val regText = pktText(regPkt)
            val regOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(regText, "Via")}\r\n")
                append("From: ${headerValue(regText, "From")}\r\n")
                append("To: ${headerValue(regText, "To")};tag=srvR\r\n")
                append("Call-ID: ${headerValue(regText, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(regText, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, regOk, regPkt.address, regPkt.port)
            assertTrue(regJob.await().success)

            val clientAddr = regPkt.address
            val clientPort = regPkt.port

            for (i in 1..4) {
                val callId = "rapid-call-$i@127.0.0.1"
                val branch = "z9hG4bK-rapid-$i"
                val inviteMsg = buildString {
                    append("INVITE sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                    append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                    append("From: \"Caller\" <sip:2002@127.0.0.1>;tag=rf$i\r\n")
                    append("To: <sip:1001@127.0.0.1>\r\n")
                    append("Call-ID: $callId\r\n")
                    append("CSeq: 1 INVITE\r\n")
                    append("Contact: <sip:2002@127.0.0.1:${serverSock.localPort}>\r\n")
                    append("Content-Length: 0\r\n\r\n")
                }
                val cancelMsg = buildString {
                    append("CANCEL sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                    append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                    append("From: \"Caller\" <sip:2002@127.0.0.1>;tag=rf$i\r\n")
                    append("To: <sip:1001@127.0.0.1>\r\n")
                    append("Call-ID: $callId\r\n")
                    append("CSeq: 1 CANCEL\r\n")
                    append("Content-Length: 0\r\n\r\n")
                }

                sendUdp(serverSock, inviteMsg, clientAddr, clientPort)
                delay(25)
                sendUdp(serverSock, cancelMsg, clientAddr, clientPort)

                var saw200Cancel = false
                var saw487Invite = false
                withTimeout(2000) {
                    while (!saw200Cancel || !saw487Invite) {
                        val p = runCatching { recvUdp(serverSock, 400) }.getOrNull() ?: continue
                        val txt = pktText(p)
                        if (headerValue(txt, "Call-ID") == callId) {
                            if (txt.contains("200 OK") && txt.contains("CANCEL")) saw200Cancel = true
                            if (txt.contains("487 Request Terminated") && txt.contains("INVITE")) saw487Invite = true
                        }
                    }
                }
                assertTrue("Call #$i expected 200 OK for CANCEL", saw200Cancel)
                assertTrue("Call #$i expected 487 for INVITE", saw487Invite)
                assertTrue("Call #$i must be marked cancelled", client.isCallCancelled(callId))
                withTimeout(500) {
                    while (terminations.none { it.first == callId && it.second == "CANCEL" }) {
                        delay(10)
                    }
                }
                assertTrue(
                    "Call #$i must fire instant termination callback",
                    terminations.any { it.first == callId && it.second == "CANCEL" }
                )

                // Retransmit INVITE after CANCEL and ensure 487 is returned
                sendUdp(serverSock, inviteMsg, clientAddr, clientPort)
                var retransmit487 = false
                withTimeout(1200) {
                    while (!retransmit487) {
                        val p = runCatching { recvUdp(serverSock, 350) }.getOrNull() ?: continue
                        val txt = pktText(p)
                        if (headerValue(txt, "Call-ID") == callId && txt.contains("487 Request Terminated")) {
                            retransmit487 = true
                        }
                    }
                }
                assertTrue("Call #$i retransmitted INVITE must get 487", retransmit487)
            }
        } finally {
            client.close()
            serverSock.close()
        }
    }

    @Test
    fun callbackReusingSameCallIdAfterDeclineIsAcceptedWhileRetransmitIsBlocked() = runBlocking {
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val client = SipEngine()
        try {
            val regJob = async(Dispatchers.IO) { client.register(testAccount(serverSock.localPort), expires = 120) }
            val regPkt = recvUdp(serverSock)
            val regText = pktText(regPkt)
            val regOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(regText, "Via")}\r\n")
                append("From: ${headerValue(regText, "From")}\r\n")
                append("To: ${headerValue(regText, "To")};tag=srvCb\r\n")
                append("Call-ID: ${headerValue(regText, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(regText, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, regOk, regPkt.address, regPkt.port)
            assertTrue(regJob.await().success)

            val clientAddr = regPkt.address
            val clientPort = regPkt.port
            val sharedCallId = "reused-callback-id@127.0.0.1"
            val firstVia = "SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=z9hG4bK-first"
            val firstFrom = "\"Caller\" <sip:2002@127.0.0.1>;tag=tFirst"
            val firstCseq = "1 INVITE"

            val firstInvite = buildString {
                append("INVITE sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: $firstVia\r\n")
                append("From: $firstFrom\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $sharedCallId\r\n")
                append("CSeq: $firstCseq\r\n")
                append("Contact: <sip:2002@127.0.0.1:${serverSock.localPort}>\r\n")
                append("Content-Length: 0\r\n\r\n")
            }

            // Simulate user declining Call #1 with transaction-exact metadata
            client.markCallCancelled(sharedCallId, firstVia, firstFrom, firstCseq)

            // Retransmit of Call #1 must be rejected with 487 and never surface
            sendUdp(serverSock, firstInvite, clientAddr, clientPort)
            val retransmitResp = pktText(recvUdp(serverSock, 1500))
            assertTrue("Retransmit of declined INVITE must get 487", retransmitResp.contains("487 Request Terminated"))

            // Brand-new callback reusing SAME Call-ID with new branch + From-tag MUST ring!
            val secondVia = "SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=z9hG4bK-second"
            val secondFrom = "\"Caller\" <sip:2002@127.0.0.1>;tag=tSecond"
            val secondInvite = buildString {
                append("INVITE sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: $secondVia\r\n")
                append("From: $secondFrom\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $sharedCallId\r\n")
                append("CSeq: 1 INVITE\r\n")
                append("Contact: <sip:2002@127.0.0.1:${serverSock.localPort}>\r\n")
                append("Content-Length: 0\r\n\r\n")
            }

            sendUdp(serverSock, secondInvite, clientAddr, clientPort)
            val secondEvent = withTimeout(1500) {
                var found: SipIncomingEvent.Invite? = null
                while (found == null) {
                    val ev = client.pollIncomingSipEvent()
                    if (ev is SipIncomingEvent.Invite) found = ev
                }
                found
            }
            assertEquals(sharedCallId, secondEvent.invite.callId)
            assertEquals("tSecond", secondEvent.invite.fromTag)
        } finally {
            client.close()
            serverSock.close()
        }
    }
}


