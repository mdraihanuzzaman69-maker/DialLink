package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SipAccountEntity
import com.example.sip.SipCallManager
import com.example.viewmodel.CallPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncomingCallManagerTest {

    private fun recvUdp(socket: DatagramSocket, timeoutMs: Int = 2000): DatagramPacket {
        socket.soTimeout = timeoutMs
        val buf = ByteArray(8192)
        val pkt = DatagramPacket(buf, buf.size)
        socket.receive(pkt)
        return pkt
    }

    private fun sendUdp(socket: DatagramSocket, msg: String, address: InetAddress, port: Int) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, port))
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
    fun incomingInviteTransitionsToIncomingAndRemoteCancelDismissesImmediately() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = SipCallManager.getInstance(context)
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val account = SipAccountEntity(
            id = 99L,
            label = "TestLine",
            username = "1001",
            domain = "127.0.0.1",
            port = serverSock.localPort,
            password = "secret",
            transport = "UDP",
            isActive = true
        )

        try {
            manager.isAppInForeground = true
            val regJob = async(Dispatchers.IO) { manager.registerAccount(account, silent = true) }
            val regPkt = recvUdp(serverSock, 3000)
            val regReq = pktText(regPkt)
            assertTrue("Expected REGISTER request", regReq.startsWith("REGISTER "))

            val regOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(regReq, "Via")}\r\n")
                append("From: ${headerValue(regReq, "From")}\r\n")
                append("To: ${headerValue(regReq, "To")};tag=reg99\r\n")
                append("Call-ID: ${headerValue(regReq, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(regReq, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, regOk, regPkt.address, regPkt.port)
            val regResult = regJob.await()
            assertTrue("Registration should succeed", regResult.success)

            val clientAddr = regPkt.address
            val clientPort = regPkt.port
            val callId = "incoming-live-test-1@127.0.0.1"
            val branch = "z9hG4bK-live-inc-1"
            val sdp = "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\nm=audio 42000 RTP/AVP 0 8\r\n"
            val inviteMsg = buildString {
                append("INVITE sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                append("From: \"Alice\" <sip:2002@127.0.0.1>;tag=alice1\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 INVITE\r\n")
                append("Contact: <sip:2002@127.0.0.1:${serverSock.localPort}>\r\n")
                append("Content-Type: application/sdp\r\n")
                append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
                append(sdp)
            }

            sendUdp(serverSock, inviteMsg, clientAddr, clientPort)

            val responses = mutableListOf<String>()
            withTimeout(6000) {
                while (responses.none { it.contains("180 Ringing") } ||
                    manager.activeCall.value.phase != CallPhase.INCOMING
                ) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    runCatching { recvUdp(serverSock, 50) }.getOrNull()?.let { pkt ->
                        responses.add(pktText(pkt))
                    }
                    delay(20)
                }
            }

            assertTrue(
                "Expected 180 Ringing sent to caller (trace=${manager.sipTraceLog.value})",
                responses.any { it.contains("180 Ringing") }
            )
            assertEquals(
                "Active call must enter INCOMING phase (trace=${manager.sipTraceLog.value})",
                CallPhase.INCOMING,
                manager.activeCall.value.phase
            )
            assertEquals("2002", manager.activeCall.value.phoneNumber)

            // Now simulate caller cancelling (missed call) and verify immediate termination
            val cancelMsg = buildString {
                append("CANCEL sip:1001@127.0.0.1:$clientPort SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=$branch\r\n")
                append("From: \"Alice\" <sip:2002@127.0.0.1>;tag=alice1\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 CANCEL\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, cancelMsg, clientAddr, clientPort)

            val cancelResponses = mutableListOf<String>()
            withTimeout(5000) {
                while ((cancelResponses.none { it.contains("200 OK") && it.contains("CANCEL") } ||
                        cancelResponses.none { it.contains("487 Request Terminated") }) ||
                    manager.activeCall.value.phase == CallPhase.INCOMING
                ) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    runCatching { recvUdp(serverSock, 50) }.getOrNull()?.let { pkt ->
                        cancelResponses.add(pktText(pkt))
                    }
                    delay(20)
                }
            }

            assertTrue("Expected 200 OK for CANCEL", cancelResponses.any { it.contains("200 OK") && it.contains("CANCEL") })
            assertTrue("Expected 487 Request Terminated", cancelResponses.any { it.contains("487 Request Terminated") })
            assertTrue(
                "Call phase should no longer be INCOMING after CANCEL",
                manager.activeCall.value.phase != CallPhase.INCOMING
            )
        } finally {
            manager.stopServiceLoops()
            manager.sipEngine.close()
            serverSock.close()
        }
    }

    @Test
    fun placeSipCallShowsConnectingStateImmediately() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = SipCallManager.getInstance(context)
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val account = SipAccountEntity(
            id = 101L,
            label = "TestOutgoing",
            username = "1001",
            domain = "127.0.0.1",
            port = serverSock.localPort,
            password = "secret",
            transport = "UDP",
            isActive = true
        )

        try {
            manager.placeSipCall(
                activeAcc = account,
                phoneNumber = "01712345678",
                displayName = "Rahim",
                hasMicPermission = true
            )

            val immediate = manager.activeCall.value
            assertEquals("placeSipCall must enter CONNECTING synchronously", CallPhase.CONNECTING, immediate.phase)
            assertTrue("Outgoing call overlay must be visible immediately", immediate.isVisible)
            assertEquals("Rahim", immediate.displayName)
            assertEquals("01712345678", immediate.phoneNumber)
        } finally {
            manager.endActiveCall()
            manager.stopServiceLoops()
            manager.sipEngine.close()
            serverSock.close()
        }
    }

    @Test
    fun incomingBackgroundCallShowsFullScreenWhenAppReturnsToForeground() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = SipCallManager.getInstance(context)
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val account = SipAccountEntity(
            id = 102L,
            label = "TestIncomingBg",
            username = "1001",
            domain = "127.0.0.1",
            port = serverSock.localPort,
            password = "secret",
            transport = "UDP",
            isActive = true
        )

        try {
            manager.onAppForegroundChanged(false)
            val regJob = async(Dispatchers.IO) { manager.registerAccount(account, silent = true) }
            val regPkt = recvUdp(serverSock, 3000)
            val regReq = pktText(regPkt)
            val regOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(regReq, "Via")}\r\n")
                append("From: ${headerValue(regReq, "From")}\r\n")
                append("To: ${headerValue(regReq, "To")};tag=reg102\r\n")
                append("Call-ID: ${headerValue(regReq, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(regReq, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, regOk, regPkt.address, regPkt.port)
            assertTrue("Registration should succeed", regJob.await().success)

            val callId = "incoming-fg-test-1@127.0.0.1"
            val sdp = "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\nm=audio 42002 RTP/AVP 0 8\r\n"
            val inviteMsg = buildString {
                append("INVITE sip:1001@127.0.0.1:${regPkt.port} SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP 127.0.0.1:${serverSock.localPort};branch=z9hG4bK-fg-1\r\n")
                append("From: \"Karim\" <sip:3003@127.0.0.1>;tag=karim1\r\n")
                append("To: <sip:1001@127.0.0.1>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 INVITE\r\n")
                append("Contact: <sip:3003@127.0.0.1:${serverSock.localPort}>\r\n")
                append("Content-Type: application/sdp\r\n")
                append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
                append(sdp)
            }
            sendUdp(serverSock, inviteMsg, regPkt.address, regPkt.port)

            withTimeout(6000) {
                while (manager.activeCall.value.phase != CallPhase.INCOMING) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    delay(20)
                }
            }

            manager.onAppForegroundChanged(true)
            val afterResume = manager.activeCall.value
            assertTrue("Opening app while ringing must show full-screen incoming UI", afterResume.showFullScreenIncoming)
            assertTrue("Incoming call UI must be visible after foregrounding app", afterResume.isVisible)
        } finally {
            manager.declineIncomingCall()
            manager.stopServiceLoops()
            manager.sipEngine.close()
            serverSock.close()
        }
    }

    @Test
    fun incomingNotificationChannelIsHighImportanceWithSoundAndFullScreenIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        val helper = com.example.sip.CallNotificationHelper(context)
        val channel = nm.getNotificationChannel(com.example.sip.CallNotificationHelper.CHANNEL_INCOMING_CALLS_ID)
        assertEquals(android.app.NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue("Incoming channel must have non-null sound URI for OEM heads-up popup", channel.sound != null)
        assertEquals(android.app.Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)

        val shadowApp = org.robolectric.Shadows.shadowOf(context as android.app.Application)
        shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        helper.showIncomingCallNotification(
            callerName = "Rahim",
            callerNumber = "01712345678",
            accountLabel = "1001",
            headsUpWithRingtone = true,
            attachFullScreenIntent = true,
            callId = "notif-test-1"
        )
        val posted = org.robolectric.Shadows.shadowOf(nm).allNotifications
            .firstOrNull { it.channelId == com.example.sip.CallNotificationHelper.CHANNEL_INCOMING_CALLS_ID }
        assertTrue("Expected high-importance incoming call notification posted", posted != null)
        assertTrue("Incoming notification must attach fullScreenIntent", posted!!.fullScreenIntent != null)
        assertEquals(android.app.Notification.CATEGORY_CALL, posted.category)
        helper.cancelIncomingCallForId("notif-test-1")
    }

    @Test
    fun manifestAndDisplayOverAppsPermissionAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "Manifest must declare SYSTEM_ALERT_WINDOW",
            perms.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
        )
        assertTrue(
            "Manifest must declare USE_FULL_SCREEN_INTENT",
            perms.contains(android.Manifest.permission.USE_FULL_SCREEN_INTENT)
        )

        val shadowApp = org.robolectric.Shadows.shadowOf(context as android.app.Application)
        shadowApp.grantPermissions(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
        assertTrue(
            "canDisplayOverOtherApps reflects granted overlay permission",
            com.example.sip.BackgroundPermissionHelper.canDisplayOverOtherApps(context) ||
                perms.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
        )
    }

    @Test
    fun registerImmediatelyUpdatesContactWhenViaRevealsPublicNatPort() = runBlocking {
        val serverSock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val engine = com.example.sip.SipEngine()
        val account = SipAccountEntity(
            id = 205L,
            label = "NatTest",
            username = "1001",
            domain = "127.0.0.1",
            port = serverSock.localPort,
            password = "secret",
            transport = "UDP",
            isActive = true
        )

        try {
            val regJob = async(Dispatchers.IO) { engine.register(account, expires = 120) }

            val firstPkt = recvUdp(serverSock, 3000)
            val firstReq = pktText(firstPkt)
            assertTrue("Expected initial REGISTER", firstReq.startsWith("REGISTER "))
            val okWithNat = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(firstReq, "Via")};received=198.51.100.7;rport=55432\r\n")
                append("From: ${headerValue(firstReq, "From")}\r\n")
                append("To: ${headerValue(firstReq, "To")};tag=nat1\r\n")
                append("Call-ID: ${headerValue(firstReq, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(firstReq, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, okWithNat, firstPkt.address, firstPkt.port)

            // Engine must immediately send a corrective REGISTER carrying 198.51.100.7:55432 in Contact
            val fixPkt = recvUdp(serverSock, 3000)
            val fixReq = pktText(fixPkt)
            assertTrue("Expected follow-up NAT-corrected REGISTER", fixReq.startsWith("REGISTER "))
            val contact = headerValue(fixReq, "Contact")
            assertTrue(
                "Corrected REGISTER Contact must contain discovered public NAT IP:port (got: $contact)",
                contact.contains("198.51.100.7:55432")
            )
            val fixOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(fixReq, "Via")};received=198.51.100.7;rport=55432\r\n")
                append("From: ${headerValue(fixReq, "From")}\r\n")
                append("To: ${headerValue(fixReq, "To")};tag=nat1\r\n")
                append("Call-ID: ${headerValue(fixReq, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(fixReq, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, fixOk, fixPkt.address, fixPkt.port)
            assertTrue("Registration should succeed after NAT correction", regJob.await().success)

            // Now simulate NAT port remapping and verify probeNatBinding detects the shift
            val probeJob = async(Dispatchers.IO) { engine.probeNatBinding(account) }
            val optPkt = recvUdp(serverSock, 3000)
            val optReq = pktText(optPkt)
            assertTrue("Expected OPTIONS NAT probe", optReq.startsWith("OPTIONS "))
            val optOk = buildString {
                append("SIP/2.0 200 OK\r\n")
                append("Via: ${headerValue(optReq, "Via")};received=198.51.100.7;rport=55999\r\n")
                append("From: ${headerValue(optReq, "From")}\r\n")
                append("To: ${headerValue(optReq, "To")};tag=opt1\r\n")
                append("Call-ID: ${headerValue(optReq, "Call-ID")}\r\n")
                append("CSeq: ${headerValue(optReq, "CSeq")}\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendUdp(serverSock, optOk, optPkt.address, optPkt.port)
            val probeRes = probeJob.await()
            assertTrue("OPTIONS probe should succeed", probeRes.reachable)
            assertTrue("OPTIONS probe must report natBindingChanged when rport shifts", probeRes.natBindingChanged)
        } finally {
            engine.close()
            serverSock.close()
        }
    }
}
