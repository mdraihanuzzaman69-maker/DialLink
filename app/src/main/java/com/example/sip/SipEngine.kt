package com.example.sip

import com.example.data.local.SipAccountEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

data class SipRegistrationResult(
    val success: Boolean,
    val authFailed: Boolean = false,
    val statusCode: Int = 0,
    val message: String,
    val latencyMs: Long? = null
)

data class SipSdpEndpoint(
    val host: String,
    val port: Int,
    val codec: SipCodec
)

data class SipCallDialog(
    val callId: String,
    val fromTag: String,
    var toTag: String = "",
    val targetUri: String,
    val remoteAddress: InetAddress,
    val remotePort: Int,
    val localIp: String,
    val localSipPort: Int,
    val lastCSeq: AtomicInteger = AtomicInteger(1),
    var remoteSdp: SipSdpEndpoint? = null
)

/**
 * Pure Kotlin RFC 3261 SIP over UDP client supporting REGISTER with MD5 Digest auth,
 * OPTIONS latency ping, INVITE/ACK/BYE/CANCEL call control, and SIP INFO DTMF relay.
 */
class SipEngine {
    private var socket: DatagramSocket? = null
    private var localIpCache: String = "127.0.0.1"
    private var localSipPort: Int = 0

    private fun ensureSocket(): DatagramSocket {
        val current = socket
        if (current != null && !current.isClosed) return current
        val created = DatagramSocket(0).apply { soTimeout = 3500 }
        socket = created
        localSipPort = created.localPort
        localIpCache = detectLocalIpv4()
        return created
    }

    private fun detectLocalIpv4(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return@runCatching addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    suspend fun pingServer(account: SipAccountEntity): SipRegistrationResult = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val remote = InetAddress.getByName(account.domain.trim())
            val callId = "${UUID.randomUUID()}@${localIpCache}"
            val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val tag = UUID.randomUUID().toString().take(8)
            val request = buildString {
                append("OPTIONS sip:${account.domain.trim()}:${account.port} SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=$branch\r\n")
                append("Max-Forwards: 70\r\n")
                append("From: <sip:${account.username.trim()}@${account.domain.trim()}>;tag=$tag\r\n")
                append("To: <sip:${account.domain.trim()}>\r\n")
                append("Call-ID: $callId\r\n")
                append("CSeq: 1 OPTIONS\r\n")
                append("User-Agent: DialLink/1.0\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            val startMs = System.currentTimeMillis()
            sendPacket(udp, request, remote, account.port)
            val resp = receiveResponse(udp, callId)
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            if (resp == null) {
                SipRegistrationResult(
                    success = false,
                    message = "No response from ${account.domain}:${account.port} (UDP timeout)"
                )
            } else {
                val code = parseStatusCode(resp)
                SipRegistrationResult(
                    success = code in 200..499,
                    statusCode = code,
                    message = "SIP $code (${latency} ms)",
                    latencyMs = latency
                )
            }
        }.getOrElse { e ->
            SipRegistrationResult(
                success = false,
                message = e.localizedMessage ?: "Network error reaching SIP server"
            )
        }
    }

    suspend fun register(account: SipAccountEntity, expires: Int = 300): SipRegistrationResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val udp = ensureSocket()
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = InetAddress.getByName(domain)
                val callId = "${UUID.randomUUID()}@$localIpCache"
                val tag = UUID.randomUUID().toString().take(8)
                val uri = "sip:$domain"

                val startMs = System.currentTimeMillis()
                val firstReq = buildRegisterRequest(
                    uri = uri,
                    user = user,
                    domain = domain,
                    callId = callId,
                    tag = tag,
                    cseq = 1,
                    expires = expires,
                    authHeaderName = null,
                    authHeaderValue = null
                )
                sendPacket(udp, firstReq, remote, account.port)
                var resp = receiveResponse(udp, callId)
                    ?: return@withContext SipRegistrationResult(
                        success = false,
                        message = "Timeout contacting $domain:${account.port}"
                    )

                var code = parseStatusCode(resp)
                if (code == 401 || code == 407) {
                    val isProxy = code == 407
                    val challenge = parseHeader(resp, if (isProxy) "Proxy-Authenticate" else "WWW-Authenticate")
                        ?: return@withContext SipRegistrationResult(
                            success = false,
                            authFailed = true,
                            statusCode = code,
                            message = "Server requested authentication without challenge"
                        )
                    val authVal = buildDigestHeader(
                        challenge = challenge,
                        username = user,
                        password = account.password,
                        method = "REGISTER",
                        uri = uri
                    )
                    val authReq = buildRegisterRequest(
                        uri = uri,
                        user = user,
                        domain = domain,
                        callId = callId,
                        tag = tag,
                        cseq = 2,
                        expires = expires,
                        authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization",
                        authHeaderValue = authVal
                    )
                    sendPacket(udp, authReq, remote, account.port)
                    resp = receiveResponse(udp, callId)
                        ?: return@withContext SipRegistrationResult(
                            success = false,
                            statusCode = 408,
                            message = "Timeout during digest authentication"
                        )
                    code = parseStatusCode(resp)
                }

                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                when {
                    code in 200..299 -> SipRegistrationResult(
                        success = true,
                        statusCode = code,
                        message = "Registered • ${account.transport} (${latency} ms)",
                        latencyMs = latency
                    )
                    code == 401 || code == 403 || code == 407 -> SipRegistrationResult(
                        success = false,
                        authFailed = true,
                        statusCode = code,
                        message = "Auth failed (SIP $code)"
                    )
                    else -> SipRegistrationResult(
                        success = false,
                        statusCode = code,
                        message = "SIP ${parseStatusLine(resp)}"
                    )
                }
            }.getOrElse { e ->
                SipRegistrationResult(
                    success = false,
                    message = e.localizedMessage ?: "Registration failed"
                )
            }
        }

    suspend fun placeInvite(
        account: SipAccountEntity,
        destination: String,
        localRtpPort: Int,
        preferredCodec: SipCodec,
        onProgress: (String) -> Unit
    ): Result<SipCallDialog> = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val domain = account.domain.trim()
            val user = account.username.trim()
            val remote = InetAddress.getByName(domain)
            val cleanDest = destination.trim().removePrefix("sip:")
            val targetUri = if (cleanDest.contains("@")) "sip:$cleanDest" else "sip:$cleanDest@$domain"
            val callId = "${UUID.randomUUID()}@$localIpCache"
            val fromTag = UUID.randomUUID().toString().take(8)
            val dialog = SipCallDialog(
                callId = callId,
                fromTag = fromTag,
                targetUri = targetUri,
                remoteAddress = remote,
                remotePort = account.port,
                localIp = localIpCache,
                localSipPort = localSipPort
            )

            val sdp = buildSdpOffer(localIpCache, localRtpPort, preferredCodec)
            val inviteReq = buildInviteRequest(
                targetUri = targetUri,
                user = user,
                domain = domain,
                callId = callId,
                fromTag = fromTag,
                cseq = 1,
                sdp = sdp,
                authHeaderName = null,
                authHeaderValue = null
            )
            sendPacket(udp, inviteReq, remote, account.port)
            onProgress("Connecting…")

            val deadline = System.currentTimeMillis() + 30_000L
            var authRetried = false
            while (System.currentTimeMillis() < deadline) {
                val raw = receiveRawMessage(udp) ?: continue
                if (!matchesCallId(raw, callId)) continue
                val code = parseStatusCode(raw)
                when {
                    code == 100 -> onProgress("Trying…")
                    code == 180 || code == 183 -> {
                        onProgress("Ringing…")
                        parseSdpEndpoint(raw)?.let { dialog.remoteSdp = it }
                    }
                    (code == 401 || code == 407) && !authRetried -> {
                        authRetried = true
                        val toTag = parseTag(parseHeader(raw, "To"))
                        sendAck(udp, dialog, 1, toTag)
                        val isProxy = code == 407
                        val challenge = parseHeader(raw, if (isProxy) "Proxy-Authenticate" else "WWW-Authenticate")
                            ?: error("SIP $code authentication challenge missing")
                        val authVal = buildDigestHeader(
                            challenge = challenge,
                            username = user,
                            password = account.password,
                            method = "INVITE",
                            uri = targetUri
                        )
                        val cseq = dialog.lastCSeq.incrementAndGet()
                        val authInvite = buildInviteRequest(
                            targetUri = targetUri,
                            user = user,
                            domain = domain,
                            callId = callId,
                            fromTag = fromTag,
                            cseq = cseq,
                            sdp = sdp,
                            authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization",
                            authHeaderValue = authVal
                        )
                        sendPacket(udp, authInvite, remote, account.port)
                        onProgress("Authenticating…")
                    }
                    code in 200..299 -> {
                        val toTag = parseTag(parseHeader(raw, "To"))
                        dialog.toTag = toTag
                        dialog.remoteSdp = parseSdpEndpoint(raw) ?: dialog.remoteSdp
                        sendAck(udp, dialog, dialog.lastCSeq.get(), toTag)
                        return@runCatching dialog
                    }
                    code >= 300 -> {
                        val toTag = parseTag(parseHeader(raw, "To"))
                        sendAck(udp, dialog, dialog.lastCSeq.get(), toTag)
                        error("Call failed: ${parseStatusLine(raw)}")
                    }
                }
            }
            sendCancel(udp, dialog)
            error("No answer (SIP INVITE timeout)")
        }
    }

    suspend fun sendBye(dialog: SipCallDialog) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val cseq = dialog.lastCSeq.incrementAndGet()
            val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
            val req = buildString {
                append("BYE ${dialog.targetUri} SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
                append("Max-Forwards: 70\r\n")
                append("From: <${dialog.targetUri}>;tag=${dialog.fromTag}\r\n")
                append("To: <${dialog.targetUri}>$toTagPart\r\n")
                append("Call-ID: ${dialog.callId}\r\n")
                append("CSeq: $cseq BYE\r\n")
                append("User-Agent: DialLink/1.0\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendPacket(udp, req, dialog.remoteAddress, dialog.remotePort)
        }
    }

    suspend fun sendDtmfInfo(dialog: SipCallDialog, digit: Char) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val cseq = dialog.lastCSeq.incrementAndGet()
            val body = "Signal=$digit\r\nDuration=160\r\n"
            val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
            val req = buildString {
                append("INFO ${dialog.targetUri} SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
                append("Max-Forwards: 70\r\n")
                append("From: <${dialog.targetUri}>;tag=${dialog.fromTag}\r\n")
                append("To: <${dialog.targetUri}>$toTagPart\r\n")
                append("Call-ID: ${dialog.callId}\r\n")
                append("CSeq: $cseq INFO\r\n")
                append("Content-Type: application/dtmf-relay\r\n")
                append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
                append(body)
            }
            sendPacket(udp, req, dialog.remoteAddress, dialog.remotePort)
        }
    }

    private fun sendAck(udp: DatagramSocket, dialog: SipCallDialog, cseq: Int, toTag: String) {
        val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val toTagPart = if (toTag.isNotEmpty()) ";tag=$toTag" else ""
        val ack = buildString {
            append("ACK ${dialog.targetUri} SIP/2.0\r\n")
            append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.targetUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.targetUri}>$toTagPart\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: $cseq ACK\r\n")
            append("User-Agent: DialLink/1.0\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        sendPacket(udp, ack, dialog.remoteAddress, dialog.remotePort)
    }

    private fun sendCancel(udp: DatagramSocket, dialog: SipCallDialog) {
        val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val req = buildString {
            append("CANCEL ${dialog.targetUri} SIP/2.0\r\n")
            append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.targetUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.targetUri}>\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: ${dialog.lastCSeq.get()} CANCEL\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendPacket(udp, req, dialog.remoteAddress, dialog.remotePort) }
    }

    private fun buildRegisterRequest(
        uri: String,
        user: String,
        domain: String,
        callId: String,
        tag: String,
        cseq: Int,
        expires: Int,
        authHeaderName: String?,
        authHeaderValue: String?
    ): String = buildString {
        val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
        append("REGISTER $uri SIP/2.0\r\n")
        append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=$branch\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <sip:$user@$domain>;tag=$tag\r\n")
        append("To: <sip:$user@$domain>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq REGISTER\r\n")
        append("Contact: <sip:$user@$localIpCache:$localSipPort>\r\n")
        append("Expires: $expires\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("User-Agent: DialLink/1.0\r\n")
        if (authHeaderName != null && authHeaderValue != null) {
            append("$authHeaderName: $authHeaderValue\r\n")
        }
        append("Content-Length: 0\r\n\r\n")
    }

    private fun buildInviteRequest(
        targetUri: String,
        user: String,
        domain: String,
        callId: String,
        fromTag: String,
        cseq: Int,
        sdp: String,
        authHeaderName: String?,
        authHeaderValue: String?
    ): String = buildString {
        val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"
        append("INVITE $targetUri SIP/2.0\r\n")
        append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=$branch\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <sip:$user@$domain>;tag=$fromTag\r\n")
        append("To: <$targetUri>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq INVITE\r\n")
        append("Contact: <sip:$user@$localIpCache:$localSipPort>\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("User-Agent: DialLink/1.0\r\n")
        if (authHeaderName != null && authHeaderValue != null) {
            append("$authHeaderName: $authHeaderValue\r\n")
        }
        append("Content-Type: application/sdp\r\n")
        append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
        append(sdp)
    }

    private fun buildSdpOffer(localIp: String, localRtpPort: Int, preferred: SipCodec): String {
        val sessionId = (System.currentTimeMillis() / 1000L).toString()
        val payloadOrder = if (preferred == SipCodec.PCMA) "8 0 101" else "0 8 101"
        return buildString {
            append("v=0\r\n")
            append("o=DialLink $sessionId $sessionId IN IP4 $localIp\r\n")
            append("s=DialLink SIP Call\r\n")
            append("c=IN IP4 $localIp\r\n")
            append("t=0 0\r\n")
            append("m=audio $localRtpPort RTP/AVP $payloadOrder\r\n")
            append("a=rtpmap:0 PCMU/8000\r\n")
            append("a=rtpmap:8 PCMA/8000\r\n")
            append("a=rtpmap:101 telephone-event/8000\r\n")
            append("a=fmtp:101 0-16\r\n")
            append("a=ptime:20\r\n")
            append("a=sendrecv\r\n")
        }
    }

    private fun parseSdpEndpoint(sipMessage: String): SipSdpEndpoint? {
        val sdpStart = sipMessage.indexOf("\r\n\r\n")
        if (sdpStart == -1) return null
        val sdp = sipMessage.substring(sdpStart + 4)
        var ip: String? = null
        var port: Int? = null
        var codec = SipCodec.PCMU
        sdp.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("c=IN IP4 ")) {
                ip = line.removePrefix("c=IN IP4 ").trim()
            } else if (line.startsWith("m=audio ")) {
                val parts = line.split(" ")
                if (parts.size >= 4) {
                    port = parts[1].toIntOrNull()
                    val firstPayload = parts[3].toIntOrNull()
                    codec = if (firstPayload == SipCodec.PCMA.payloadType) SipCodec.PCMA else SipCodec.PCMU
                }
            }
        }
        return if (ip != null && port != null && port!! > 0) {
            SipSdpEndpoint(ip!!, port!!, codec)
        } else {
            null
        }
    }

    private fun buildDigestHeader(
        challenge: String,
        username: String,
        password: String,
        method: String,
        uri: String
    ): String {
        val params = parseDigestParams(challenge)
        val realm = params["realm"].orEmpty()
        val nonce = params["nonce"].orEmpty()
        val qop = params["qop"]?.split(",")?.firstOrNull()?.trim()
        val opaque = params["opaque"]
        val ha1 = md5("$username:$realm:$password")
        val ha2 = md5("$method:$uri")
        val cnonce = UUID.randomUUID().toString().replace("-", "").take(12)
        val nc = "00000001"
        val response = if (qop == "auth") {
            md5("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
        } else {
            md5("$ha1:$nonce:$ha2")
        }
        return buildString {
            append("Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", ")
            append("uri=\"$uri\", response=\"$response\", algorithm=MD5")
            if (qop == "auth") {
                append(", qop=auth, nc=$nc, cnonce=\"$cnonce\"")
            }
            if (!opaque.isNullOrEmpty()) {
                append(", opaque=\"$opaque\"")
            }
        }
    }

    private fun parseDigestParams(challenge: String): Map<String, String> {
        val clean = challenge.removePrefix("Digest ").trim()
        val regex = Regex("([a-zA-Z]+)=(\"([^\"]*)\"|([^,\\s]+))")
        return regex.findAll(clean).associate { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[3].ifEmpty { match.groupValues[4] }
            key to value
        }
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun sendPacket(socket: DatagramSocket, content: String, address: InetAddress, port: Int) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, port))
    }

    private fun receiveResponse(socket: DatagramSocket, callId: String): String? {
        val deadline = System.currentTimeMillis() + 4500L
        while (System.currentTimeMillis() < deadline) {
            val raw = receiveRawMessage(socket) ?: return null
            if (matchesCallId(raw, callId)) return raw
        }
        return null
    }

    private fun receiveRawMessage(socket: DatagramSocket): String? {
        val buffer = ByteArray(4096)
        val packet = DatagramPacket(buffer, buffer.size)
        return runCatching {
            socket.receive(packet)
            String(packet.data, 0, packet.length, Charsets.UTF_8)
        }.getOrNull()
    }

    private fun matchesCallId(msg: String, expectedCallId: String): Boolean {
        val callId = parseHeader(msg, "Call-ID") ?: parseHeader(msg, "i")
        return callId?.trim() == expectedCallId.trim()
    }

    private fun parseHeader(msg: String, name: String): String? {
        val prefix = "$name:"
        return msg.lines()
            .firstOrNull { it.startsWith(prefix, ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
    }

    private fun parseTag(headerValue: String?): String {
        if (headerValue == null) return ""
        val match = Regex("tag=([^;\\s>]+)", RegexOption.IGNORE_CASE).find(headerValue)
        return match?.groupValues?.get(1).orEmpty()
    }

    private fun parseStatusCode(msg: String): Int {
        val firstLine = msg.lineSequence().firstOrNull().orEmpty()
        val parts = firstLine.split(" ")
        return if (parts.size >= 2) parts[1].toIntOrNull() ?: 0 else 0
    }

    private fun parseStatusLine(msg: String): String {
        return msg.lineSequence().firstOrNull().orEmpty().removePrefix("SIP/2.0 ").trim()
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }
}
