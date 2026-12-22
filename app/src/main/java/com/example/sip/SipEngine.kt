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
import java.util.concurrent.atomic.AtomicBoolean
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
    val callerUri: String,
    val toUri: String,
    var remoteTargetUri: String,
    val remoteAddress: InetAddress,
    val remotePort: Int,
    val localIp: String,
    val localSipPort: Int,
    val lastCSeq: AtomicInteger = AtomicInteger(1),
    var lastInviteBranch: String = "",
    var remoteSdp: SipSdpEndpoint? = null
)

data class IncomingSipInvite(
    val callerNumber: String,
    val callerName: String,
    val callId: String,
    val fromHeader: String,
    val toHeader: String,
    val viaHeader: String,
    val cseqHeader: String,
    val fromTag: String,
    val toTag: String,
    val contactUri: String,
    val remoteAddress: InetAddress,
    val remotePort: Int,
    val remoteSdp: SipSdpEndpoint?
)

sealed class SipIncomingEvent {
    data class Invite(val invite: IncomingSipInvite) : SipIncomingEvent()
    data class Bye(
        val callId: String,
        val viaHeader: String,
        val fromHeader: String,
        val toHeader: String,
        val cseqHeader: String,
        val remoteAddress: InetAddress,
        val remotePort: Int
    ) : SipIncomingEvent()
    data class Cancel(
        val callId: String,
        val viaHeader: String,
        val fromHeader: String,
        val toHeader: String,
        val cseqHeader: String,
        val remoteAddress: InetAddress,
        val remotePort: Int
    ) : SipIncomingEvent()
    data class Options(
        val callId: String,
        val viaHeader: String,
        val fromHeader: String,
        val toHeader: String,
        val cseqHeader: String,
        val remoteAddress: InetAddress,
        val remotePort: Int
    ) : SipIncomingEvent()
}

/**
 * Pure Kotlin RFC 3261 SIP over UDP client supporting:
 * - REGISTER with RFC 2617 MD5 Digest auth + NAT keepalive
 * - OPTIONS server reachability ping
 * - INVITE with proper From/To/Contact/Via-branch dialog tracking, 180 Ringing, 183 early media SDP
 * - ACK (matching branch for non-2xx, fresh branch for 2xx), BYE, CANCEL, and SIP INFO DTMF relay
 */
class SipEngine {
    private var socket: DatagramSocket? = null
    private var localIpCache: String = "127.0.0.1"
    private var localSipPort: Int = 0
    private var lastRegisteredAccountId: Long? = null
    private var lastRegisteredAtMs: Long = 0L
    private val isTransactionActive = AtomicBoolean(false)

    private fun ensureSocket(): DatagramSocket {
        val current = socket
        if (current != null && !current.isClosed) {
            localIpCache = detectLocalIpv4()
            return current
        }
        val created = DatagramSocket(0).apply {
            soTimeout = 3500
            reuseAddress = true
        }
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

    fun isRecentlyRegistered(accountId: Long, maxAgeMs: Long = 120_000L): Boolean {
        return lastRegisteredAccountId == accountId &&
            (System.currentTimeMillis() - lastRegisteredAtMs) < maxAgeMs &&
            socket != null && socket?.isClosed == false
    }

    suspend fun sendNatKeepAlive(account: SipAccountEntity) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val remote = InetAddress.getByName(account.domain.trim())
            val bytes = "\r\n\r\n".toByteArray(Charsets.UTF_8)
            udp.send(DatagramPacket(bytes, bytes.size, remote, account.port))
        }
    }

    suspend fun pingServer(account: SipAccountEntity): SipRegistrationResult = withContext(Dispatchers.IO) {
        isTransactionActive.set(true)
        try {
            runCatching {
                val udp = ensureSocket()
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = InetAddress.getByName(domain)
                val callId = "${UUID.randomUUID()}@$localIpCache"
                val branch = newBranch()
                val tag = UUID.randomUUID().toString().take(8)
                val request = buildString {
                    append("OPTIONS sip:$domain:${account.port} SIP/2.0\r\n")
                    append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=$branch\r\n")
                    append("Max-Forwards: 70\r\n")
                    append("From: <sip:$user@$domain>;tag=$tag\r\n")
                    append("To: <sip:$domain>\r\n")
                    append("Call-ID: $callId\r\n")
                    append("CSeq: 1 OPTIONS\r\n")
                    append("User-Agent: DialLink/1.1\r\n")
                    append("Content-Length: 0\r\n\r\n")
                }
                val startMs = System.currentTimeMillis()
                sendPacket(udp, request, remote, account.port)
                val resp = receiveResponse(udp, callId)
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (resp == null) {
                    SipRegistrationResult(
                        success = false,
                        message = "No response from $domain:${account.port} (UDP timeout)"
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
        } finally {
            isTransactionActive.set(false)
        }
    }

    suspend fun register(account: SipAccountEntity, expires: Int = 300): SipRegistrationResult =
        withContext(Dispatchers.IO) {
            isTransactionActive.set(true)
            try {
                runCatching {
                    val udp = ensureSocket()
                    val domain = account.domain.trim()
                    val user = account.username.trim()
                    val remote = InetAddress.getByName(domain)
                    val callId = "${UUID.randomUUID()}@$localIpCache"
                    val tag = UUID.randomUUID().toString().take(8)
                    val uri = if (account.port != 5060) "sip:$domain:${account.port}" else "sip:$domain"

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

                    // Check server-reflected address in Via received/rport if present
                    updateLocalHintFromVia(resp)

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
                        code in 200..299 -> {
                            lastRegisteredAccountId = account.id
                            lastRegisteredAtMs = System.currentTimeMillis()
                            SipRegistrationResult(
                                success = true,
                                statusCode = code,
                                message = "Registered • ${account.transport} (${latency} ms)",
                                latencyMs = latency
                            )
                        }
                        code == 401 || code == 403 || code == 407 -> SipRegistrationResult(
                            success = false,
                            authFailed = true,
                            statusCode = code,
                            message = "Auth failed (SIP $code) — check username/password"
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
            } finally {
                isTransactionActive.set(false)
            }
        }

    suspend fun placeInvite(
        account: SipAccountEntity,
        destination: String,
        localRtpPort: Int,
        preferredCodec: SipCodec,
        onDialogCreated: (SipCallDialog) -> Unit = {},
        shouldCancel: () -> Boolean = { false },
        onProgress: (statusText: String, isRinging: Boolean, earlySdp: SipSdpEndpoint?) -> Unit
    ): Result<SipCallDialog> = withContext(Dispatchers.IO) {
        isTransactionActive.set(true)
        try {
            runCatching {
                val udp = ensureSocket()
                val prevTimeout = udp.soTimeout
                udp.soTimeout = 500
                try {
                    val domain = account.domain.trim()
                    val user = account.username.trim()
                    val remote = InetAddress.getByName(domain)

                    // Clean spaces/dashes/parens for numeric dialing (e.g. "01949-260225" -> "01949260225")
                    val rawDest = destination.trim().removePrefix("sip:")
                    val cleanDest = if (rawDest.contains("@")) {
                        rawDest
                    } else {
                        rawDest.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                            .ifEmpty { rawDest }
                    }
                    val portSuffix = if (account.port != 5060) ":${account.port}" else ""
                    val targetUri = if (cleanDest.contains("@")) "sip:$cleanDest" else "sip:$cleanDest@$domain$portSuffix"
                    val callerUri = "sip:$user@$domain"

                    val callId = "${UUID.randomUUID()}@$localIpCache"
                    val fromTag = UUID.randomUUID().toString().take(8)
                    val firstBranch = newBranch()

                    val dialog = SipCallDialog(
                        callId = callId,
                        fromTag = fromTag,
                        callerUri = callerUri,
                        toUri = targetUri,
                        remoteTargetUri = targetUri,
                        remoteAddress = remote,
                        remotePort = account.port,
                        localIp = localIpCache,
                        localSipPort = localSipPort,
                        lastInviteBranch = firstBranch
                    )
                    onDialogCreated(dialog)

                    val sdp = buildSdpOffer(localIpCache, localRtpPort, preferredCodec)
                    val inviteReq = buildInviteRequest(
                        targetUri = targetUri,
                        callerUri = callerUri,
                        user = user,
                        callId = callId,
                        fromTag = fromTag,
                        cseq = 1,
                        branch = firstBranch,
                        sdp = sdp,
                        authHeaderName = null,
                        authHeaderValue = null
                    )
                    sendPacket(udp, inviteReq, remote, account.port)
                    onProgress("Connecting…", false, null)

                    val deadline = System.currentTimeMillis() + 45_000L
                    var authRetried = false
                    while (System.currentTimeMillis() < deadline) {
                        if (shouldCancel()) {
                            sendCancelPacket(udp, dialog)
                            error("Call cancelled")
                        }
                        val raw = receiveRawMessage(udp) ?: continue
                        // Respond immediately to server OPTIONS keepalives even during call setup
                        if (raw.startsWith("OPTIONS ")) {
                            handleOptionsRaw(udp, raw, remote, account.port)
                            continue
                        }
                        if (!matchesCallId(raw, callId)) continue
                        updateLocalHintFromVia(raw)

                        val code = parseStatusCode(raw)
                when {
                    code == 100 -> onProgress("Trying…", false, null)
                    code == 180 || code == 183 -> {
                        val earlySdp = parseSdpEndpoint(raw)
                        if (earlySdp != null) {
                            dialog.remoteSdp = earlySdp
                        }
                        val status = if (code == 180) "Ringing…" else "Ringing (Connecting audio)…"
                        onProgress(status, true, earlySdp)
                    }
                    (code == 401 || code == 407) && !authRetried -> {
                        authRetried = true
                        val toTag = parseTag(parseHeader(raw, "To"))
                        // RFC 3261 §17.1.1.3: ACK for non-2xx uses SAME Via branch as INVITE
                        sendAck(
                            udp = udp,
                            dialog = dialog,
                            cseq = 1,
                            toTag = toTag,
                            branch = dialog.lastInviteBranch
                        )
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
                        val authBranch = newBranch()
                        dialog.lastInviteBranch = authBranch
                        val authInvite = buildInviteRequest(
                            targetUri = targetUri,
                            callerUri = callerUri,
                            user = user,
                            callId = callId,
                            fromTag = fromTag,
                            cseq = cseq,
                            branch = authBranch,
                            sdp = sdp,
                            authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization",
                            authHeaderValue = authVal
                        )
                        sendPacket(udp, authInvite, remote, account.port)
                        onProgress("Authenticating…", false, null)
                    }
                    code in 200..299 -> {
                        val toTag = parseTag(parseHeader(raw, "To"))
                        dialog.toTag = toTag
                        parseContactUri(raw)?.let { dialog.remoteTargetUri = it }
                        dialog.remoteSdp = parseSdpEndpoint(raw) ?: dialog.remoteSdp
                        // RFC 3261: ACK for 2xx gets a NEW Via branch and targets Contact URI
                        sendAck(
                            udp = udp,
                            dialog = dialog,
                            cseq = dialog.lastCSeq.get(),
                            toTag = toTag,
                            branch = newBranch()
                        )
                        // Guard race condition: user tapped Hang Up right as 200 OK arrived!
                        if (shouldCancel()) {
                            sendByePacket(udp, dialog)
                            error("Call cancelled")
                        }
                        return@runCatching dialog
                    }
                    code >= 300 -> {
                        val toTag = parseTag(parseHeader(raw, "To"))
                        sendAck(
                            udp = udp,
                            dialog = dialog,
                            cseq = dialog.lastCSeq.get(),
                            toTag = toTag,
                            branch = dialog.lastInviteBranch
                        )
                        error(friendlySipError(code, parseStatusLine(raw)))
                    }
                }
            }
            sendCancelPacket(udp, dialog)
            error("No answer (timeout)")
                } finally {
                    udp.soTimeout = prevTimeout
                }
            }
        } finally {
            isTransactionActive.set(false)
        }
    }

    suspend fun sendCancel(dialog: SipCallDialog) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            repeat(2) { attempt ->
                sendCancelPacket(udp, dialog)
                if (attempt == 0) kotlinx.coroutines.delay(120L)
            }
        }
    }

    suspend fun sendBye(dialog: SipCallDialog) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            repeat(3) { attempt ->
                sendByePacket(udp, dialog, incrementCSeq = attempt == 0)
                if (attempt < 2) kotlinx.coroutines.delay(150L)
            }
        }
    }

    private fun sendByePacket(udp: DatagramSocket, dialog: SipCallDialog, incrementCSeq: Boolean = true) {
        val cseq = if (incrementCSeq) dialog.lastCSeq.incrementAndGet() else dialog.lastCSeq.get()
        val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
        val target = dialog.remoteTargetUri.ifBlank { dialog.toUri }
        val req = buildString {
            append("BYE $target SIP/2.0\r\n")
            append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=${newBranch()}\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>$toTagPart\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: $cseq BYE\r\n")
            append("User-Agent: DialLink/1.2\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendPacket(udp, req, dialog.remoteAddress, dialog.remotePort) }
    }

    suspend fun sendDtmfInfo(dialog: SipCallDialog, digit: Char) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val cseq = dialog.lastCSeq.incrementAndGet()
            val body = "Signal=$digit\r\nDuration=160\r\n"
            val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
            val req = buildString {
                append("INFO ${dialog.remoteTargetUri} SIP/2.0\r\n")
                append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=${newBranch()}\r\n")
                append("Max-Forwards: 70\r\n")
                append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
                append("To: <${dialog.toUri}>$toTagPart\r\n")
                append("Call-ID: ${dialog.callId}\r\n")
                append("CSeq: $cseq INFO\r\n")
                append("Content-Type: application/dtmf-relay\r\n")
                append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
                append(body)
            }
            sendPacket(udp, req, dialog.remoteAddress, dialog.remotePort)
        }
    }

    private fun sendAck(
        udp: DatagramSocket,
        dialog: SipCallDialog,
        cseq: Int,
        toTag: String,
        branch: String
    ) {
        val toTagPart = if (toTag.isNotEmpty()) ";tag=$toTag" else ""
        val reqUri = if (branch == dialog.lastInviteBranch) dialog.toUri else dialog.remoteTargetUri
        val ack = buildString {
            append("ACK $reqUri SIP/2.0\r\n")
            append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>$toTagPart\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: $cseq ACK\r\n")
            append("User-Agent: DialLink/1.1\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        sendPacket(udp, ack, dialog.remoteAddress, dialog.remotePort)
    }

    private fun sendCancelPacket(udp: DatagramSocket, dialog: SipCallDialog) {
        val req = buildString {
            append("CANCEL ${dialog.toUri} SIP/2.0\r\n")
            append("Via: SIP/2.0/UDP ${dialog.localIp}:${dialog.localSipPort};rport;branch=${dialog.lastInviteBranch}\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: ${dialog.lastCSeq.get()} CANCEL\r\n")
            append("User-Agent: DialLink/1.2\r\n")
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
        append("REGISTER $uri SIP/2.0\r\n")
        append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=${newBranch()}\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <sip:$user@$domain>;tag=$tag\r\n")
        append("To: <sip:$user@$domain>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq REGISTER\r\n")
        append("Contact: <sip:$user@$localIpCache:$localSipPort;transport=udp>\r\n")
        append("Expires: $expires\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("User-Agent: DialLink/1.1\r\n")
        if (authHeaderName != null && authHeaderValue != null) {
            append("$authHeaderName: $authHeaderValue\r\n")
        }
        append("Content-Length: 0\r\n\r\n")
    }

    private fun buildInviteRequest(
        targetUri: String,
        callerUri: String,
        user: String,
        callId: String,
        fromTag: String,
        cseq: Int,
        branch: String,
        sdp: String,
        authHeaderName: String?,
        authHeaderValue: String?
    ): String = buildString {
        append("INVITE $targetUri SIP/2.0\r\n")
        append("Via: SIP/2.0/UDP $localIpCache:$localSipPort;rport;branch=$branch\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <$callerUri>;tag=$fromTag\r\n")
        append("To: <$targetUri>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq INVITE\r\n")
        append("Contact: <sip:$user@$localIpCache:$localSipPort;transport=udp>\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("Supported: replaces\r\n")
        append("User-Agent: DialLink/1.1\r\n")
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

    private fun parseContactUri(sipMessage: String): String? {
        val contact = parseHeader(sipMessage, "Contact") ?: return null
        val angleMatch = Regex("<(sip:[^>]+)>", RegexOption.IGNORE_CASE).find(contact)
        return angleMatch?.groupValues?.get(1) ?: contact.substringBefore(";").trim().takeIf {
            it.startsWith("sip:", ignoreCase = true)
        }
    }

    private fun updateLocalHintFromVia(sipMessage: String) {
        val via = parseHeader(sipMessage, "Via") ?: return
        val received = Regex("received=([^;\\s]+)", RegexOption.IGNORE_CASE).find(via)?.groupValues?.get(1)
        if (!received.isNullOrBlank()) {
            localIpCache = received
        }
    }

    private fun friendlySipError(code: Int, statusLine: String): String = when (code) {
        401, 407 -> "SIP $code: Authentication failed — check username & password"
        403 -> "SIP 403: Forbidden — check account balance or caller permission"
        404 -> "SIP 404: Number not found — check digits or country code"
        408 -> "SIP 408: Request timeout — server or number didn't respond"
        480 -> "SIP 480: Number unavailable or trunk busy (check balance/number)"
        486 -> "SIP 486: Line busy"
        488 -> "SIP 488: Codec mismatch — try switching PCMU / PCMA"
        503 -> "SIP 503: Provider service temporarily unavailable"
        else -> "Call failed: $statusLine"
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

    private fun newBranch(): String =
        "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private fun sendPacket(socket: DatagramSocket, content: String, address: InetAddress, port: Int) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, port))
    }

    private fun receiveResponse(socket: DatagramSocket, callId: String): String? {
        val deadline = System.currentTimeMillis() + 5000L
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

    suspend fun pollIncomingSipEvent(): SipIncomingEvent? = withContext(Dispatchers.IO) {
        if (isTransactionActive.get()) return@withContext null
        val udp = socket ?: return@withContext null
        if (udp.isClosed) return@withContext null
        val buffer = ByteArray(4096)
        val packet = DatagramPacket(buffer, buffer.size)
        val raw = runCatching {
            val prevTimeout = udp.soTimeout
            udp.soTimeout = 500
            try {
                udp.receive(packet)
                String(packet.data, 0, packet.length, Charsets.UTF_8)
            } finally {
                udp.soTimeout = prevTimeout
            }
        }.getOrNull() ?: return@withContext null

        val firstLine = raw.lineSequence().firstOrNull().orEmpty().trim()
        val callId = parseHeader(raw, "Call-ID") ?: parseHeader(raw, "i") ?: return@withContext null
        val fromHeader = parseHeader(raw, "From") ?: return@withContext null
        val toHeader = parseHeader(raw, "To") ?: return@withContext null
        val viaHeader = parseHeader(raw, "Via") ?: return@withContext null
        val cseqHeader = parseHeader(raw, "CSeq") ?: return@withContext null

        when {
            firstLine.startsWith("OPTIONS ") -> {
                handleOptionsRaw(udp, raw, packet.address, packet.port)
                SipIncomingEvent.Options(
                    callId = callId,
                    viaHeader = viaHeader,
                    fromHeader = fromHeader,
                    toHeader = toHeader,
                    cseqHeader = cseqHeader,
                    remoteAddress = packet.address,
                    remotePort = packet.port
                )
            }
            firstLine.startsWith("BYE ") -> {
                sendSimpleResponse(udp, "200 OK", viaHeader, fromHeader, toHeader, callId, cseqHeader, packet.address, packet.port)
                SipIncomingEvent.Bye(
                    callId = callId,
                    viaHeader = viaHeader,
                    fromHeader = fromHeader,
                    toHeader = toHeader,
                    cseqHeader = cseqHeader,
                    remoteAddress = packet.address,
                    remotePort = packet.port
                )
            }
            firstLine.startsWith("CANCEL ") -> {
                sendSimpleResponse(udp, "200 OK", viaHeader, fromHeader, toHeader, callId, cseqHeader, packet.address, packet.port)
                val inviteCseq = cseqHeader.replace("CANCEL", "INVITE", ignoreCase = true)
                sendSimpleResponse(udp, "487 Request Terminated", viaHeader, fromHeader, toHeader, callId, inviteCseq, packet.address, packet.port)
                SipIncomingEvent.Cancel(
                    callId = callId,
                    viaHeader = viaHeader,
                    fromHeader = fromHeader,
                    toHeader = toHeader,
                    cseqHeader = cseqHeader,
                    remoteAddress = packet.address,
                    remotePort = packet.port
                )
            }
            firstLine.startsWith("INVITE ") -> {
                val fromTag = parseTag(fromHeader)
                val toTag = UUID.randomUUID().toString().take(8)
                val contactUri = parseContactUri(raw) ?: parseHeaderUri(fromHeader) ?: return@withContext null
                val callerUri = parseHeaderUri(fromHeader).orEmpty()
                val callerNumber = callerUri.removePrefix("sip:").substringBefore("@").ifBlank { "Unknown" }
                val displayMatch = Regex("^\"?([^\"<]+)\"?\\s*<").find(fromHeader)
                val callerName = displayMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: callerNumber

                SipIncomingEvent.Invite(
                    IncomingSipInvite(
                        callerNumber = callerNumber,
                        callerName = callerName,
                        callId = callId,
                        fromHeader = fromHeader,
                        toHeader = toHeader,
                        viaHeader = viaHeader,
                        cseqHeader = cseqHeader,
                        fromTag = fromTag,
                        toTag = toTag,
                        contactUri = contactUri,
                        remoteAddress = packet.address,
                        remotePort = packet.port,
                        remoteSdp = parseSdpEndpoint(raw)
                    )
                )
            }
            else -> null
        }
    }

    private fun handleOptionsRaw(udp: DatagramSocket, raw: String, addr: InetAddress, port: Int) {
        val callId = parseHeader(raw, "Call-ID") ?: return
        val fromHeader = parseHeader(raw, "From") ?: return
        val toHeader = parseHeader(raw, "To") ?: return
        val viaHeader = parseHeader(raw, "Via") ?: return
        val cseqHeader = parseHeader(raw, "CSeq") ?: return
        sendSimpleResponse(udp, "200 OK", viaHeader, fromHeader, toHeader, callId, cseqHeader, addr, port)
    }

    private fun sendSimpleResponse(
        udp: DatagramSocket,
        status: String,
        via: String,
        from: String,
        to: String,
        callId: String,
        cseq: String,
        addr: InetAddress,
        port: Int
    ) {
        val resp = buildString {
            append("SIP/2.0 $status\r\n")
            append("Via: $via\r\n")
            append("From: $from\r\n")
            append("To: $to\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq\r\n")
            append("User-Agent: DialLink/1.2\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendPacket(udp, resp, addr, port) }
    }

    suspend fun sendIncomingRinging(invite: IncomingSipInvite) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val toWithTag = if (invite.toHeader.contains("tag=", ignoreCase = true)) {
                invite.toHeader
            } else {
                "${invite.toHeader};tag=${invite.toTag}"
            }
            val resp = buildString {
                append("SIP/2.0 180 Ringing\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("User-Agent: DialLink/1.1\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendPacket(udp, resp, invite.remoteAddress, invite.remotePort)
        }
    }

    suspend fun answerIncomingInvite(
        invite: IncomingSipInvite,
        localRtpPort: Int,
        preferredCodec: SipCodec
    ): SipCallDialog = withContext(Dispatchers.IO) {
        val udp = ensureSocket()
        val chosenCodec = invite.remoteSdp?.codec ?: preferredCodec
        val sdp = buildSdpOffer(localIpCache, localRtpPort, chosenCodec)
        val toWithTag = if (invite.toHeader.contains("tag=", ignoreCase = true)) {
            invite.toHeader
        } else {
            "${invite.toHeader};tag=${invite.toTag}"
        }
        val localUser = parseHeaderUri(invite.toHeader)?.removePrefix("sip:")?.substringBefore("@") ?: "diallink"
        val resp = buildString {
            append("SIP/2.0 200 OK\r\n")
            append("Via: ${invite.viaHeader}\r\n")
            append("From: ${invite.fromHeader}\r\n")
            append("To: $toWithTag\r\n")
            append("Call-ID: ${invite.callId}\r\n")
            append("CSeq: ${invite.cseqHeader}\r\n")
            append("Contact: <sip:$localUser@$localIpCache:$localSipPort;transport=udp>\r\n")
            append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
            append("User-Agent: DialLink/1.1\r\n")
            append("Content-Type: application/sdp\r\n")
            append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
            append(sdp)
        }
        sendPacket(udp, resp, invite.remoteAddress, invite.remotePort)
        SipCallDialog(
            callId = invite.callId,
            fromTag = invite.toTag,
            toTag = invite.fromTag,
            callerUri = parseHeaderUri(invite.toHeader).orEmpty(),
            toUri = parseHeaderUri(invite.fromHeader).orEmpty(),
            remoteTargetUri = invite.contactUri,
            remoteAddress = invite.remoteAddress,
            remotePort = invite.remotePort,
            localIp = localIpCache,
            localSipPort = localSipPort,
            remoteSdp = invite.remoteSdp
        )
    }

    suspend fun declineIncomingInvite(invite: IncomingSipInvite) = withContext(Dispatchers.IO) {
        runCatching {
            val udp = ensureSocket()
            val toWithTag = if (invite.toHeader.contains("tag=", ignoreCase = true)) {
                invite.toHeader
            } else {
                "${invite.toHeader};tag=${invite.toTag}"
            }
            val resp = buildString {
                append("SIP/2.0 486 Busy Here\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("User-Agent: DialLink/1.2\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            repeat(2) { attempt ->
                sendPacket(udp, resp, invite.remoteAddress, invite.remotePort)
                if (attempt == 0) kotlinx.coroutines.delay(120L)
            }
        }
    }

    private fun parseHeaderUri(headerValue: String?): String? {
        if (headerValue == null) return null
        val angleMatch = Regex("<(sip:[^>]+)>", RegexOption.IGNORE_CASE).find(headerValue)
        return angleMatch?.groupValues?.get(1) ?: headerValue.substringBefore(";").trim().takeIf {
            it.startsWith("sip:", ignoreCase = true)
        }
    }

    fun close() {
        lastRegisteredAccountId = null
        runCatching { socket?.close() }
        socket = null
    }
}
