package com.example.sip

import com.example.data.local.SipAccountEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import java.io.BufferedInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class SipRegistrationResult(
    val success: Boolean,
    val authFailed: Boolean = false,
    val statusCode: Int = 0,
    val message: String,
    val latencyMs: Long? = null,
    val resolvedTransport: String = ""
)

data class NatProbeResult(
    val reachable: Boolean,
    val natBindingChanged: Boolean = false,
    val statusCode: Int = 0
)

private enum class PumpStatus {
    READ,
    TIMEOUT,
    CONTENDED,
    ERROR
}

enum class SipCallStatusHint {
    NONE,
    RINGING,
    WAITING,
    BUSY,
    SWITCHED_OFF
}

class SipCallException(
    val statusCode: Int,
    val hint: SipCallStatusHint,
    message: String
) : Exception(message)

data class SipSdpEndpoint(
    val host: String,
    val port: Int,
    val codec: SipCodec,
    val ptimeMs: Int? = null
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
    val transport: String = "UDP",
    val lastCSeq: AtomicInteger = AtomicInteger(1),
    @Volatile var lastInviteBranch: String = "",
    @Volatile var lastInviteTargetUri: String = toUri,
    @Volatile var lastInviteAuthHeader: Pair<String, String>? = null,
    @Volatile var routeHeaders: List<String> = emptyList(),
    @Volatile var remoteSdp: SipSdpEndpoint? = null,
    val answered200Ok: AtomicBoolean = AtomicBoolean(false),
    val cancelInFlight: AtomicBoolean = AtomicBoolean(false),
    val terminated: AtomicBoolean = AtomicBoolean(false)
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
    val transport: String,
    val remoteAddress: InetAddress,
    val remotePort: Int,
    val remoteSdp: SipSdpEndpoint?,
    val recordRouteHeaders: List<String> = emptyList()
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
    data class Ack(
        val callId: String,
        val remoteSdp: SipSdpEndpoint?
    ) : SipIncomingEvent()
}

private data class RawSipPacket(
    val message: String,
    val remoteAddress: InetAddress,
    val remotePort: Int
)

/**
 * Pure Kotlin RFC 3261 SIP client supporting BOTH UDP and TCP with race-free demultiplexing:
 * - Single-reader socket pump routes every SIP response strictly by Call-ID queue so background
 *   incoming call listening NEVER steals REGISTER/OPTIONS/INVITE responses.
 * - REGISTER with RFC 2617 MD5 Digest auth + NAT keepalive
 * - OPTIONS server reachability ping (and automatic 200 OK replies to server OPTIONS)
 * - INVITE with proper From/To/Contact/Via-branch dialog tracking, 180 Ringing, 183 early media SDP
 * - Reliable CANCEL (2x) and BYE (3x), incoming CANCEL/BYE handling, and SIP INFO DTMF relay
 */
class SipEngine {
    companion object {
        private const val CANCEL_TX_TTL_MS = 35_000L
        private val REQ_METHOD_REGEX = Regex("^(INVITE|OPTIONS|BYE|CANCEL|ACK)\\s", RegexOption.IGNORE_CASE)
        private val OPTIONS_REGEX = Regex("^OPTIONS\\s", RegexOption.IGNORE_CASE)
        private val BYE_REGEX = Regex("^BYE\\s", RegexOption.IGNORE_CASE)
        private val CANCEL_REGEX = Regex("^CANCEL\\s", RegexOption.IGNORE_CASE)
        private val INVITE_REGEX = Regex("^INVITE\\s", RegexOption.IGNORE_CASE)
        private val ACK_REGEX = Regex("^ACK\\s", RegexOption.IGNORE_CASE)
        private val SCHEME_PREFIX_REGEX = Regex("^(sips?|tel):", RegexOption.IGNORE_CASE)
        private val DISPLAY_NAME_REGEX = Regex("^\"?([^\"<]+)\"?\\s*<")
        private val ANGLE_URI_REGEX = Regex("<((?:sips?|tel):[^>]+)>", RegexOption.IGNORE_CASE)
        private val RECEIVED_PARAM_REGEX = Regex("received=([^;\\s>]+)", RegexOption.IGNORE_CASE)
        private val RPORT_PARAM_REGEX = Regex("rport=(\\d+)", RegexOption.IGNORE_CASE)
        private val TAG_WORD_REGEX = Regex("\\btag=", RegexOption.IGNORE_CASE)
        private val TAG_PARAM_REGEX = Regex("tag=([^;\\s>]+)", RegexOption.IGNORE_CASE)
        private val BRANCH_PARAM_REGEX = Regex("branch=([^;\\s>]+)", RegexOption.IGNORE_CASE)
        private val DIGEST_PARAM_REGEX = Regex("([a-zA-Z]+)=(\"([^\"]*)\"|([^,\\s]+))")
        private val RTPMAP_CODEC_REGEX = Regex("^a=rtpmap:(\\d+)\\s+(PCMU|PCMA)/8000", RegexOption.IGNORE_CASE)

        internal fun resolveAnswerSdpHost(localIp: String, publicIp: String): String {
            val cleanLocal = localIp.trim()
            val cleanPublic = publicIp.trim()
            return when {
                cleanLocal.isNotBlank() && cleanLocal != "127.0.0.1" && cleanLocal != "0.0.0.0" -> cleanLocal
                cleanPublic.isNotBlank() && cleanPublic != "127.0.0.1" && cleanPublic != "0.0.0.0" -> cleanPublic
                else -> cleanLocal.ifBlank { "127.0.0.1" }
            }
        }

        internal fun buildSdpAnswer(
            localIp: String,
            localRtpPort: Int,
            chosenCodec: SipCodec,
            ptimeMs: Int = 20
        ): String {
            val sessionId = (System.currentTimeMillis() / 1000L).toString()
            val ptime = ptimeMs.coerceIn(10, 40)
            return buildString {
                append("v=0\r\n")
                append("o=DialLink $sessionId $sessionId IN IP4 $localIp\r\n")
                append("s=DialLink SIP Call\r\n")
                append("c=IN IP4 $localIp\r\n")
                append("t=0 0\r\n")
                append("m=audio $localRtpPort RTP/AVP ${chosenCodec.payloadType} 101\r\n")
                append("a=rtpmap:${chosenCodec.payloadType} ${chosenCodec.sdpName}/8000\r\n")
                append("a=rtpmap:101 telephone-event/8000\r\n")
                append("a=fmtp:101 0-16\r\n")
                append("a=ptime:$ptime\r\n")
                append("a=sendrecv\r\n")
            }
        }

        internal fun parseSdpEndpointFromMessage(sipMessage: String): SipSdpEndpoint? {
            val sdpStart = sipMessage.indexOf("\r\n\r\n").takeIf { it >= 0 }
                ?: sipMessage.indexOf("\n\n").takeIf { it >= 0 }?.let { it - 2 }
                ?: return null
            val sdp = sipMessage.substring(sdpStart + 4)
            var sessionIp: String? = null
            var audioIp: String? = null
            var port: Int? = null
            var payloadTypes: List<Int> = emptyList()
            val rtpmapCodecs = mutableMapOf<Int, SipCodec>()
            var ptimeMs: Int? = null
            var seenMediaSection = false
            var inAudioSection = false

            sdp.lines().forEach { rawLine ->
                val line = rawLine.trim()
                when {
                    line.startsWith("m=audio ", ignoreCase = true) -> {
                        seenMediaSection = true
                        inAudioSection = true
                        val parts = line.split(Regex("\\s+")).filter { it.isNotBlank() }
                        if (parts.size >= 4) {
                            port = parts[1].toIntOrNull()
                            payloadTypes = parts.drop(3).mapNotNull { it.toIntOrNull() }
                        }
                    }
                    line.startsWith("m=", ignoreCase = true) -> {
                        seenMediaSection = true
                        inAudioSection = false
                    }
                    line.startsWith("c=IN IP4 ", ignoreCase = true) -> {
                        val parsedIp = line.substring(9).trim().substringBefore("/")
                        if (parsedIp.isNotBlank()) {
                            if (!seenMediaSection) {
                                sessionIp = parsedIp
                            } else if (inAudioSection) {
                                audioIp = parsedIp
                            }
                        }
                    }
                    inAudioSection && line.startsWith("a=rtpmap:", ignoreCase = true) -> {
                        RTPMAP_CODEC_REGEX.find(line)?.let { match ->
                            val pt = match.groupValues[1].toIntOrNull()
                            val name = match.groupValues[2].uppercase()
                            if (pt != null) {
                                rtpmapCodecs[pt] = if (name == "PCMU") SipCodec.PCMU else SipCodec.PCMA
                            }
                        }
                    }
                    inAudioSection && line.startsWith("a=ptime:", ignoreCase = true) -> {
                        val parsed = line.substring(8).trim().toIntOrNull()
                        if (parsed != null && parsed in 10..60) {
                            ptimeMs = parsed
                        }
                    }
                }
            }

            val ip = audioIp ?: sessionIp
            val finalPort = port
            if (ip.isNullOrBlank() || finalPort == null || finalPort <= 0) return null

            val codec = payloadTypes.firstNotNullOfOrNull { pt ->
                when (pt) {
                    SipCodec.PCMU.payloadType -> SipCodec.PCMU
                    SipCodec.PCMA.payloadType -> SipCodec.PCMA
                    else -> rtpmapCodecs[pt]
                }
            } ?: SipCodec.PCMA

            return SipSdpEndpoint(host = ip, port = finalPort, codec = codec, ptimeMs = ptimeMs)
        }
    }

    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var tcpSocket: Socket? = null
    @Volatile private var tcpInput: BufferedInputStream? = null
    @Volatile private var activeTransport: String = "UDP"
    @Volatile private var activeDomain: String = ""
    @Volatile private var activePort: Int = 5060
    @Volatile private var localIpCache: String = "127.0.0.1"
    @Volatile private var localSipPort: Int = 0
    @Volatile private var publicIpCache: String = ""
    @Volatile private var publicPortCache: Int = 0
    @Volatile private var lastRegisteredAccountId: Long? = null
    @Volatile private var lastRegisteredAtMs: Long = 0L
    @Volatile private var regCallId: String = ""
    @Volatile private var regTag: String = ""
    @Volatile private var regAccountId: Long = -1L
    private val regCSeq = AtomicInteger(0)
    val needsReconnect = AtomicBoolean(false)
    @Volatile var lowBandwidthMode: Boolean = false
    @Volatile private var cachedRemoteDomain: String = ""
    @Volatile private var cachedRemoteAddress: InetAddress? = null
    private val consecutiveKeepAliveFailures = AtomicInteger(0)
    private val tcpPendingBuffer = java.io.ByteArrayOutputStream()

    private val writeLock = Any()
    private val readerLock = Any()
    private val readInProgress = AtomicBoolean(false)
    @Volatile private var lastReadTimedOut: Boolean = false
    private val readerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var readerJob: Job? = null
    private val incomingSignal = Channel<Unit>(Channel.CONFLATED)
    private val responseQueues = ConcurrentHashMap<String, ConcurrentLinkedQueue<RawSipPacket>>()
    private val responseSignals = ConcurrentHashMap<String, Channel<Unit>>()
    private val incomingRequestQueue = ConcurrentLinkedQueue<RawSipPacket>()
    private val activeIncomingToTags = ConcurrentHashMap<String, String>()
    private val activeIncomingInvites = ConcurrentHashMap<String, IncomingSipInvite>()
    private val activeIncomingBranches = ConcurrentHashMap<String, ConcurrentHashMap<String, IncomingSipInvite>>()
    private val recentIncomingInvites = ConcurrentHashMap<String, Pair<IncomingSipInvite, Long>>()
    private data class CancelledTx(
        val branch: String,
        val fromTag: String,
        val cseqNum: String,
        val atMs: Long
    )

    private val cancelledCallIds = ConcurrentHashMap<String, Long>()
    private val cancelledTxs = ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArrayList<CancelledTx>>()
    private val cancelledOutgoingDialogs = ConcurrentHashMap<String, Pair<SipCallDialog, Long>>()

    private fun parseCseqNumber(cseqHeader: String?): String =
        cseqHeader?.trim()?.substringBefore(' ')?.filter { it.isDigit() }.orEmpty()

    private fun sameInviteTransaction(
        aVia: String,
        aFrom: String,
        aCseq: String,
        bVia: String,
        bFrom: String,
        bCseq: String
    ): Boolean {
        val aBranch = parseViaBranch(aVia).lowercase()
        val bBranch = parseViaBranch(bVia).lowercase()
        val aTag = parseTag(aFrom).lowercase()
        val bTag = parseTag(bFrom).lowercase()
        val aCseqNum = parseCseqNumber(aCseq)
        val bCseqNum = parseCseqNumber(bCseq)
        if (aBranch.isNotEmpty() && bBranch.isNotEmpty()) {
            return aBranch == bBranch && (aCseqNum.isEmpty() || bCseqNum.isEmpty() || aCseqNum == bCseqNum)
        }
        if (aTag.isNotEmpty() && bTag.isNotEmpty()) {
            return aTag == bTag && (aCseqNum.isEmpty() || bCseqNum.isEmpty() || aCseqNum == bCseqNum)
        }
        return aCseqNum.isNotEmpty() && aCseqNum == bCseqNum
    }

    private fun pruneCancelledIds(now: Long = System.currentTimeMillis()) {
        if (cancelledCallIds.size > 64) {
            cancelledCallIds.entries.removeIf { now - it.value > CANCEL_TX_TTL_MS }
        }
        if (cancelledTxs.size > 64) {
            cancelledTxs.entries.removeIf { (_, list) ->
                list.removeIf { now - it.atMs > CANCEL_TX_TTL_MS }
                list.isEmpty()
            }
        }
        if (recentIncomingInvites.size > 48) {
            recentIncomingInvites.entries.removeIf { now - it.value.second > CANCEL_TX_TTL_MS }
        }
        if (cancelledOutgoingDialogs.size > 32) {
            cancelledOutgoingDialogs.entries.removeIf { now - it.value.second > 180_000L }
        }
    }

    fun markCallCancelled(
        callId: String,
        viaHeader: String = "",
        fromHeader: String = "",
        cseqHeader: String = ""
    ) {
        val norm = normalizeCallId(callId)
        if (norm.isEmpty()) return
        val now = System.currentTimeMillis()
        pruneCancelledIds(now)
        cancelledCallIds[norm] = now
        val tx = CancelledTx(
            branch = parseViaBranch(viaHeader).lowercase(),
            fromTag = parseTag(fromHeader).lowercase(),
            cseqNum = parseCseqNumber(cseqHeader),
            atMs = now
        )
        val list = cancelledTxs.getOrPut(norm) { java.util.concurrent.CopyOnWriteArrayList() }
        list.removeIf { now - it.atMs > CANCEL_TX_TTL_MS }
        list.add(tx)
    }

    fun isCallCancelled(callId: String): Boolean {
        val norm = normalizeCallId(callId)
        if (norm.isEmpty()) return false
        val at = cancelledCallIds[norm] ?: return false
        return if (System.currentTimeMillis() - at < CANCEL_TX_TTL_MS) {
            true
        } else {
            cancelledCallIds.remove(norm)
            false
        }
    }

    fun isInviteCancelled(invite: IncomingSipInvite): Boolean =
        isInviteCancelled(invite.callId, invite.viaHeader, invite.fromHeader, invite.cseqHeader)

    fun isInviteCancelled(
        callId: String,
        viaHeader: String,
        fromHeader: String,
        cseqHeader: String
    ): Boolean {
        val norm = normalizeCallId(callId)
        if (norm.isEmpty()) return false
        val now = System.currentTimeMillis()
        val list = cancelledTxs[norm] ?: return false
        list.removeIf { now - it.atMs > CANCEL_TX_TTL_MS }
        if (list.isEmpty()) {
            cancelledTxs.remove(norm)
            return false
        }
        val invBranch = parseViaBranch(viaHeader).lowercase()
        val invTag = parseTag(fromHeader).lowercase()
        val invCseq = parseCseqNumber(cseqHeader)
        return list.any { tx ->
            when {
                // Wildcard cancel (e.g., push cancel with Call-ID only)
                tx.branch.isEmpty() && tx.fromTag.isEmpty() && tx.cseqNum.isEmpty() -> true
                // Exact RFC 3261 Via branch match (retransmit or out-of-order CANCEL-before-INVITE)
                tx.branch.isNotEmpty() && invBranch.isNotEmpty() && tx.branch == invBranch &&
                    (tx.cseqNum.isEmpty() || invCseq.isEmpty() || tx.cseqNum == invCseq) -> true
                // Same From-tag + CSeq (same call leg retry even if proxy rewrote Via branch)
                tx.fromTag.isNotEmpty() && invTag.isNotEmpty() && tx.fromTag == invTag &&
                    tx.cseqNum.isNotEmpty() && invCseq.isNotEmpty() && tx.cseqNum == invCseq -> true
                // BYE-terminated dialog leg match (reject retransmits from same From-tag only)
                tx.branch.isEmpty() && tx.cseqNum.isEmpty() && tx.fromTag.isNotEmpty() &&
                    invTag.isNotEmpty() && tx.fromTag == invTag -> true
                else -> false
            }
        }
    }

    fun clearIncomingInvite(callId: String) {
        val norm = normalizeCallId(callId)
        if (norm.isEmpty()) return
        activeIncomingInvites.remove(norm)?.let { inv ->
            recentIncomingInvites[norm] = inv to System.currentTimeMillis()
        }
        activeIncomingBranches.remove(norm)
        activeIncomingToTags.remove(norm)
    }

    @Volatile var onSipTrace: ((String) -> Unit)? = null
    /** Optional RFC 8599 push parameters (e.g. ;pn-provider=fcm;pn-param=...;pn-prid=...) for REGISTER Contact header. */
    @Volatile var registerContactParamsProvider: ((SipAccountEntity) -> String)? = null
    /** Fired directly from the socket reader thread the millisecond a CANCEL or BYE packet arrives. */
    @Volatile var onInstantCallTermination: ((callId: String, method: String, fromHeader: String, toHeader: String) -> Unit)? = null
    /** Fired when the active transport socket encounters an unexpected drop/EOF so recovery can run immediately. */
    @Volatile var onTransportDisconnected: (() -> Unit)? = null

    private fun trace(msg: String) {
        onSipTrace?.invoke(msg)
    }

    private fun normalizeCallId(raw: String): String = raw.trim().trim('<', '>', '"').lowercase()
    private fun contactHost(): String = publicIpCache.ifBlank { localIpCache }
    private fun contactPort(): Int = if (publicPortCache > 0) publicPortCache else localSipPort
    private fun shortId(callId: String): String = callId.trim().take(8)

    fun hasOpenSocket(): Boolean = if (activeTransport == "TCP") {
        tcpSocket?.let { !it.isClosed && it.isConnected } == true
    } else {
        udpSocket?.let { !it.isClosed } == true
    }

    fun isIncomingQueueEmpty(): Boolean = incomingRequestQueue.isEmpty()

    private fun registerResponseWaiter(normId: String): ConcurrentLinkedQueue<RawSipPacket> {
        responseSignals.putIfAbsent(normId, Channel(Channel.CONFLATED))
        return responseQueues.getOrPut(normId) { ConcurrentLinkedQueue() }
    }

    private fun cleanupResponseWaiter(callId: String) {
        if (callId.isEmpty()) return
        val norm = normalizeCallId(callId)
        responseQueues.remove(norm)
        responseSignals.remove(norm)?.close()
    }

    private fun normalizeTransport(raw: String): String =
        if (raw.equals("TCP", ignoreCase = true)) "TCP" else "UDP"

    fun resolveTransportCandidates(accountTransport: String, preferredCached: String? = null): List<String> {
        val first = when {
            accountTransport.equals("AUTO", ignoreCase = true) || accountTransport.isBlank() ->
                if (preferredCached.equals("TCP", ignoreCase = true)) "TCP" else "UDP"
            accountTransport.equals("TCP", ignoreCase = true) -> "TCP"
            else -> "UDP"
        }
        val second = if (first == "TCP") "UDP" else "TCP"
        return listOf(first, second)
    }

    private suspend fun awaitResponseWithRetransmit(
        callId: String,
        request: String,
        remote: InetAddress,
        port: Int,
        transport: String,
        totalTimeoutMs: Long = 4500L
    ): RawSipPacket? {
        val normId = normalizeCallId(callId)
        val queue = registerResponseWaiter(normId)
        val signal = responseSignals[normId]
        if (hasOpenSocket() && readerJob?.isActive != true) {
            startReaderLoop()
        }
        val start = System.currentTimeMillis()
        val effectiveTimeoutMs = if (lowBandwidthMode) totalTimeoutMs.coerceAtLeast(8500L) else totalTimeoutMs
        val deadline = start + effectiveTimeoutMs
        val retryDelays = when {
            transport != "UDP" -> longArrayOf()
            lowBandwidthMode -> longArrayOf(1000L, 2500L, 5000L)
            else -> longArrayOf(500L, 1200L, 2400L)
        }
        var nextRetryIdx = 0
        while (System.currentTimeMillis() < deadline) {
            queue.poll()?.let { return it }
            val elapsed = System.currentTimeMillis() - start
            if (nextRetryIdx < retryDelays.size && elapsed >= retryDelays[nextRetryIdx]) {
                nextRetryIdx++
                runCatching { sendRaw(request, remote, port, transport) }
            }
            val now = System.currentTimeMillis()
            val remaining = (deadline - now).coerceAtLeast(1L)
            val untilRetry = if (nextRetryIdx < retryDelays.size) {
                (start + retryDelays[nextRetryIdx] - now).coerceAtLeast(1L)
            } else {
                remaining
            }
            val stepMs = minOf(remaining, untilRetry, 200L)
            if (readerJob?.isActive == true && signal != null) {
                withTimeoutOrNull(stepMs) { signal.receive() }
            } else {
                val status = pumpOnceInternal()
                if (status != PumpStatus.READ) {
                    queue.poll()?.let { return it }
                    delay(12L)
                }
            }
        }
        return queue.poll()
    }

    private fun ensureTransport(transport: String, domain: String, port: Int): String {
        val norm = normalizeTransport(transport)
        val cleanDomain = domain.trim()
        val configChanged = activeTransport != norm ||
            (norm == "TCP" && (activeDomain != cleanDomain || activePort != port))
        if (configChanged) {
            closeSocketsOnly()
            activeTransport = norm
            activeDomain = cleanDomain
            activePort = port
            lastRegisteredAccountId = null
        }
        if (norm == "TCP") {
            val current = tcpSocket
            if (current != null && !current.isClosed && current.isConnected && !needsReconnect.get()) {
                startReaderLoop()
                return "TCP"
            }
            closeSocketsOnly()
            val remote = resolveRemoteAddress(cleanDomain)
            val created = Socket()
            created.tcpNoDelay = true
            created.keepAlive = true
            created.soTimeout = if (lowBandwidthMode) 350 else 250
            val connectTimeoutMs = if (lowBandwidthMode) 10_000 else 5000
            created.connect(InetSocketAddress(remote, port), connectTimeoutMs)
            tcpSocket = created
            tcpInput = BufferedInputStream(created.getInputStream(), 8192)
            localSipPort = created.localPort
            localIpCache = created.localAddress?.hostAddress?.takeIf { it != "0.0.0.0" } ?: detectLocalIpv4(remote, port)
            needsReconnect.set(false)
            consecutiveKeepAliveFailures.set(0)
            resetRegistrationIdentity()
            startReaderLoop()
            return "TCP"
        } else {
            val current = udpSocket
            val remoteHint = runCatching { resolveRemoteAddress(cleanDomain) }.getOrNull()
            val detectedIp = detectLocalIpv4(remoteHint, port)
            val networkIpChanged = detectedIp != "127.0.0.1" &&
                localIpCache != "127.0.0.1" &&
                localIpCache.isNotBlank() &&
                detectedIp != localIpCache
            if (current != null && !current.isClosed && !networkIpChanged && !needsReconnect.get()) {
                if (localIpCache == "127.0.0.1" || localIpCache.isBlank()) {
                    localIpCache = detectedIp
                }
                startReaderLoop()
                return "UDP"
            }
            if (networkIpChanged || needsReconnect.get()) {
                trace("NET IP $localIpCache -> $detectedIp (rebind UDP)")
                cachedRemoteAddress = null
                cachedRemoteDomain = ""
                closeSocketsOnly()
                lastRegisteredAccountId = null
                resetRegistrationIdentity()
            }
            val created = DatagramSocket(0).apply {
                soTimeout = 250
                reuseAddress = true
                runCatching { receiveBufferSize = 65_536 }
                runCatching { sendBufferSize = 32_768 }
            }
            udpSocket = created
            localSipPort = created.localPort
            localIpCache = detectedIp
            needsReconnect.set(false)
            consecutiveKeepAliveFailures.set(0)
            startReaderLoop()
            return "UDP"
        }
    }

    private fun startReaderLoop() {
        synchronized(readerLock) {
            if (readerJob?.isActive == true) return
            val targetTransport = activeTransport
            val targetUdp = udpSocket
            val targetTcp = tcpSocket
            val socketValidAtStart = if (targetTransport == "TCP") {
                targetTcp != null && !targetTcp.isClosed && targetTcp.isConnected
            } else {
                targetUdp != null && !targetUdp.isClosed
            }
            if (!socketValidAtStart) return
            readerJob = readerScope.launch {
                while (isActive) {
                    val sameSocket = if (targetTransport == "TCP") {
                        activeTransport == "TCP" &&
                            targetTcp != null &&
                            tcpSocket === targetTcp &&
                            !targetTcp.isClosed &&
                            targetTcp.isConnected
                    } else {
                        activeTransport == "UDP" &&
                            targetUdp != null &&
                            udpSocket === targetUdp &&
                            !targetUdp.isClosed
                    }
                    if (!sameSocket) break
                    val status = runCatching { pumpOnceInternal() }.getOrElse { PumpStatus.ERROR }
                    when (status) {
                        PumpStatus.READ -> Unit
                        PumpStatus.TIMEOUT -> yield()
                        PumpStatus.CONTENDED, PumpStatus.ERROR -> delay(15L)
                    }
                }
            }
        }
    }

    private fun resolveRemoteAddress(domain: String): InetAddress {
        val clean = domain.trim()
        val cached = cachedRemoteAddress
        if (cached != null && cachedRemoteDomain.equals(clean, ignoreCase = true)) {
            return cached
        }
        // Prefer IPv4 on dual-stack / 464XLAT mobile networks so SDP & SIP sockets stay consistent
        val all = InetAddress.getAllByName(clean)
        val resolved = all.firstOrNull { it is Inet4Address } ?: all.first()
        cachedRemoteDomain = clean
        cachedRemoteAddress = resolved
        return resolved
    }

    private fun resetRegistrationIdentity() {
        regCallId = ""
        regTag = ""
        regAccountId = -1L
        regCSeq.set(0)
    }

    private fun detectLocalIpv4(remoteHint: InetAddress? = null, remotePort: Int = 5060): String {
        if (remoteHint != null) {
            runCatching {
                DatagramSocket().use { probe ->
                    probe.connect(remoteHint, remotePort.coerceIn(1, 65535))
                    val addr = probe.localAddress
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.hostAddress != "0.0.0.0") {
                        return@runCatching addr.hostAddress
                    }
                    null
                }
            }.getOrNull()?.let { return it }
        }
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

    fun isRecentlyRegistered(accountId: Long, transport: String? = null, maxAgeMs: Long = 280_000L): Boolean {
        if (transport != null && normalizeTransport(transport) != activeTransport) return false
        val hasSocket = if (activeTransport == "TCP") {
            tcpSocket?.let { !it.isClosed && it.isConnected } == true
        } else {
            udpSocket?.let { !it.isClosed } == true
        }
        return lastRegisteredAccountId == accountId &&
            (System.currentTimeMillis() - lastRegisteredAtMs) < maxAgeMs &&
            hasSocket
    }

    /**
     * Reads at most one message from the active socket (guarded so only 1 coroutine calls receive()
     * at a time) and dispatches it strictly into either [responseQueues] (by Call-ID) or
     * [incomingRequestQueue]. Returns true if a message was read.
     */
    private fun pumpOnce(): Boolean = pumpOnceInternal() == PumpStatus.READ

    private fun pumpOnceInternal(): PumpStatus {
        if (!readInProgress.compareAndSet(false, true)) return PumpStatus.CONTENDED
        try {
            lastReadTimedOut = false
            val packet = if (activeTransport == "TCP") readTcpPacket() else readUdpPacket()
            if (packet == null) {
                return if (lastReadTimedOut) PumpStatus.TIMEOUT else PumpStatus.ERROR
            }
            val msg = packet.message.trimStart('\u0000', '\r', '\n', ' ', '\t')
            if (msg.isBlank()) return PumpStatus.READ

            val firstLine = msg.lineSequence().firstOrNull().orEmpty().trim()
            if (firstLine.startsWith("SIP/2.0 ")) {
                val callId = (parseHeader(msg, "Call-ID") ?: parseHeader(msg, "i"))?.trim().orEmpty()
                val normId = normalizeCallId(callId)
                if (normId.isNotEmpty()) {
                    val queue = responseQueues[normId]
                    if (queue != null) {
                        queue.offer(packet)
                        responseSignals[normId]?.trySend(Unit)
                    } else {
                        // Glare safety: if a late 200 OK to INVITE arrives AFTER sendCancel() exited,
                        // immediately send ACK + BYE so the remote phone NEVER stays connected on dead air!
                        val cancelledEntry = cancelledOutgoingDialogs[normId]
                        if (cancelledEntry != null && (System.currentTimeMillis() - cancelledEntry.second) < 180_000L) {
                            val code = parseStatusCode(msg)
                            val cseq = parseHeader(msg, "CSeq").orEmpty()
                            val dlg = cancelledEntry.first
                            if (cseq.contains("INVITE", ignoreCase = true) && code in 200..299) {
                                val toTag = parseTag(parseHeader(msg, "To"))
                                dlg.toTag = toTag
                                dlg.answered200Ok.set(true)
                                parseContactUri(msg)?.let { dlg.remoteTargetUri = it }
                                val rr = parseAllHeaders(msg, "Record-Route").reversed()
                                if (rr.isNotEmpty()) dlg.routeHeaders = rr
                                sendAck(dlg, cseq = dlg.lastCSeq.get(), toTag = toTag, branch = newBranch())
                                sendByePacket(dlg, incrementCSeq = true)
                                trace("LATE 200 OK -> AUTO ACK+BYE (id=${shortId(callId)})")
                            } else if (cseq.contains("INVITE", ignoreCase = true) && code >= 300) {
                                val toTag = parseTag(parseHeader(msg, "To"))
                                sendAck(dlg, cseq = dlg.lastCSeq.get(), toTag = toTag, branch = dlg.lastInviteBranch)
                                trace("LATE $code INVITE -> AUTO ACK (id=${shortId(callId)})")
                            }
                        }
                    }
                }
            } else if (REQ_METHOD_REGEX.containsMatchIn(firstLine)) {
                handleIncomingRequestInReader(msg, firstLine, packet)
            } else {
                val method = firstLine.substringBefore(' ').take(16)
                val callId = (parseHeader(msg, "Call-ID") ?: parseHeader(msg, "i"))?.trim().orEmpty()
                if (method.isNotBlank() && method.all { it.isLetter() }) {
                    trace("RX $method (id=${shortId(callId)})")
                }
            }
            return PumpStatus.READ
        } finally {
            readInProgress.set(false)
        }
    }

    private fun handleIncomingRequestInReader(msg: String, firstLine: String, packet: RawSipPacket) {
        val callId = (parseHeader(msg, "Call-ID") ?: parseHeader(msg, "i"))?.trim().orEmpty()
        val normCallId = normalizeCallId(callId)
        val fromHeader = (parseHeader(msg, "From") ?: parseHeader(msg, "f")).orEmpty()
        val toHeader = (parseHeader(msg, "To") ?: parseHeader(msg, "t")).orEmpty()
        val viaLines = parseAllHeaders(msg, "Via").ifEmpty { parseAllHeaders(msg, "v") }
        val viaHeader = viaLines.joinToString("\r\nVia: ")
        val cseqHeader = parseHeader(msg, "CSeq").orEmpty()

        when {
            OPTIONS_REGEX.containsMatchIn(firstLine) -> {
                if (viaHeader.isNotBlank() && fromHeader.isNotBlank() && toHeader.isNotBlank() && callId.isNotBlank() && cseqHeader.isNotBlank()) {
                    sendSimpleResponse("200 OK", viaHeader, fromHeader, toHeader, callId, cseqHeader, packet.remoteAddress, packet.remotePort)
                }
                incomingRequestQueue.offer(packet)
                incomingSignal.trySend(Unit)
            }
            BYE_REGEX.containsMatchIn(firstLine) -> {
                if (callId.isNotEmpty()) {
                    markCallCancelled(callId, viaHeader = "", fromHeader = fromHeader, cseqHeader = "")
                    trace("RX BYE (id=${shortId(callId)})")
                    if (viaHeader.isNotBlank() && fromHeader.isNotBlank() && toHeader.isNotBlank() && cseqHeader.isNotBlank()) {
                        sendSimpleResponse("200 OK", viaHeader, fromHeader, toHeader, callId, cseqHeader, packet.remoteAddress, packet.remotePort)
                    }
                    activeIncomingToTags.remove(normCallId)
                    activeIncomingInvites.remove(normCallId)
                    activeIncomingBranches.remove(normCallId)
                    onInstantCallTermination?.invoke(callId, "BYE", fromHeader, toHeader)
                }
                incomingRequestQueue.offer(packet)
                incomingSignal.trySend(Unit)
            }
            CANCEL_REGEX.containsMatchIn(firstLine) -> {
                if (callId.isNotEmpty()) {
                    markCallCancelled(callId, viaHeader = viaHeader, fromHeader = fromHeader, cseqHeader = cseqHeader)
                    trace("RX CANCEL (id=${shortId(callId)})")
                    val origForBurst = replyCancelImmediately(
                        callId, normCallId, viaHeader, fromHeader, toHeader, cseqHeader, packet.remoteAddress, packet.remotePort
                    )
                    runCatching { onInstantCallTermination?.invoke(callId, "CANCEL", fromHeader, toHeader) }
                    if (!activeTransport.equals("TCP", ignoreCase = true) && origForBurst != null) {
                        readerScope.launch {
                            delay(80L)
                            if (isInviteCancelled(origForBurst)) {
                                send487ForInvite(origForBurst)
                            }
                        }
                    }
                }
                incomingRequestQueue.offer(packet)
                incomingSignal.trySend(Unit)
            }
            INVITE_REGEX.containsMatchIn(firstLine) -> {
                if (callId.isNotEmpty() && isInviteCancelled(callId, viaHeader, fromHeader, cseqHeader)) {
                    val savedTag = activeIncomingToTags[normCallId]
                        ?: recentIncomingInvites[normCallId]?.first?.toTag
                        ?: UUID.randomUUID().toString().take(8)
                    val invTo = ensureToTag(toHeader, savedTag)
                    if (viaHeader.isNotBlank() && cseqHeader.isNotBlank()) {
                        sendSimpleResponse("487 Request Terminated", viaHeader, fromHeader, invTo, callId, cseqHeader, packet.remoteAddress, packet.remotePort)
                    }
                    trace("RX INVITE cancelled -> TX 487 (id=${shortId(callId)})")
                    return
                }
                if (callId.isNotEmpty() && viaHeader.isNotBlank() && cseqHeader.isNotBlank()) {
                    sendSimpleResponse("100 Trying", viaHeader, fromHeader, toHeader, callId, cseqHeader, packet.remoteAddress, packet.remotePort)
                    parseIncomingInviteOrNull(msg, packet, callId, fromHeader, toHeader, viaHeader, cseqHeader)?.let { inv ->
                        activeIncomingInvites[normCallId] = inv
                        val invBranch = parseViaBranch(viaHeader).ifBlank { "default" }
                        activeIncomingBranches.getOrPut(normCallId) { ConcurrentHashMap() }[invBranch] = inv
                    }
                }
                incomingRequestQueue.offer(packet)
                incomingSignal.trySend(Unit)
            }
            else -> {
                incomingRequestQueue.offer(packet)
                incomingSignal.trySend(Unit)
            }
        }
    }

    private fun replyCancelImmediately(
        callId: String,
        normCallId: String,
        viaHeader: String,
        fromHeader: String,
        toHeader: String,
        cseqHeader: String,
        remoteAddress: InetAddress,
        remotePort: Int
    ): IncomingSipInvite? {
        if (viaHeader.isBlank() || cseqHeader.isBlank()) return null
        val cancelBranch = parseViaBranch(viaHeader)
        val branchMap = activeIncomingBranches.remove(normCallId)
        val activeInv = activeIncomingInvites.remove(normCallId)
        val cachedInv = recentIncomingInvites[normCallId]?.first
        val matchingBranchInv = if (cancelBranch.isNotEmpty()) branchMap?.get(cancelBranch) else null
        val origInvite = matchingBranchInv ?: activeInv ?: cachedInv
        if (origInvite != null) {
            recentIncomingInvites[normCallId] = origInvite to System.currentTimeMillis()
        }
        val savedTag = activeIncomingToTags.remove(normCallId) ?: origInvite?.toTag
        val cancelTo = ensureToTag(toHeader, savedTag)

        sendSimpleResponse("200 OK", viaHeader, fromHeader, cancelTo, callId, cseqHeader, remoteAddress, remotePort)
        if (branchMap != null && branchMap.isNotEmpty()) {
            branchMap.values.forEach { send487ForInvite(it) }
        } else if (origInvite != null) {
            send487ForInvite(origInvite)
        } else {
            val inviteCseq = cseqHeader.replace("CANCEL", "INVITE", ignoreCase = true)
            val fallbackTo = ensureToTag(toHeader, savedTag ?: UUID.randomUUID().toString().take(8))
            sendSimpleResponse("487 Request Terminated", viaHeader, fromHeader, fallbackTo, callId, inviteCseq, remoteAddress, remotePort)
        }
        return origInvite
    }

    private fun parseIncomingInviteOrNull(
        raw: String,
        packet: RawSipPacket,
        callId: String,
        fromHeader: String,
        toHeader: String,
        viaHeader: String,
        cseqHeader: String
    ): IncomingSipInvite? {
        val normCallId = normalizeCallId(callId)
        val fromTag = parseTag(fromHeader)
        val toTag = activeIncomingToTags[normCallId] ?: UUID.randomUUID().toString().take(8).also {
            activeIncomingToTags[normCallId] = it
        }
        val contactUri = parseContactUri(raw) ?: parseHeaderUri(fromHeader) ?: return null
        val callerUri = parseHeaderUri(fromHeader).orEmpty()
        val callerNumber = callerUri
            .replace(SCHEME_PREFIX_REGEX, "")
            .substringBefore("@")
            .substringBefore(";")
            .ifBlank { "Unknown" }
        val displayMatch = DISPLAY_NAME_REGEX.find(fromHeader)
        val callerName = displayMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: callerNumber
        return IncomingSipInvite(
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
            transport = activeTransport,
            remoteAddress = packet.remoteAddress,
            remotePort = packet.remotePort,
            remoteSdp = parseSdpEndpoint(raw),
            recordRouteHeaders = parseAllHeaders(raw, "Record-Route")
        )
    }

    private fun readUdpPacket(): RawSipPacket? {
        val udp = udpSocket ?: return null
        if (udp.isClosed) {
            if (needsReconnect.compareAndSet(false, true)) {
                onTransportDisconnected?.invoke()
            }
            return null
        }
        val buffer = ByteArray(16_384)
        val packet = DatagramPacket(buffer, buffer.size)
        return try {
            udp.receive(packet)
            val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
            RawSipPacket(msg, packet.address, packet.port)
        } catch (_: SocketTimeoutException) {
            lastReadTimedOut = true
            null
        } catch (_: java.net.SocketException) {
            if (!udp.isClosed && needsReconnect.compareAndSet(false, true)) {
                onTransportDisconnected?.invoke()
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Buffered TCP SIP frame reader: preserves partial bytes across SocketTimeoutException so
     * INVITE / CANCEL packets split across TCP segments are NEVER discarded or corrupt the stream.
     */
    private fun readTcpPacket(): RawSipPacket? {
        val sock = tcpSocket ?: return null
        val input = tcpInput ?: return null
        if (sock.isClosed || !sock.isConnected) {
            if (needsReconnect.compareAndSet(false, true)) {
                onTransportDisconnected?.invoke()
            }
            return null
        }
        return try {
            extractBufferedTcpPacket(sock)?.let { return it }
            val chunk = ByteArray(4096)
            val n = input.read(chunk)
            if (n == -1) {
                needsReconnect.set(true)
                closeSocketsOnly()
                onTransportDisconnected?.invoke()
                return null
            }
            if (n > 0) {
                synchronized(tcpPendingBuffer) {
                    tcpPendingBuffer.write(chunk, 0, n)
                    if (tcpPendingBuffer.size() > 65_536) {
                        tcpPendingBuffer.reset()
                        needsReconnect.set(true)
                        closeSocketsOnly()
                        onTransportDisconnected?.invoke()
                        return null
                    }
                }
            }
            extractBufferedTcpPacket(sock)
        } catch (_: SocketTimeoutException) {
            lastReadTimedOut = true
            null
        } catch (_: java.io.IOException) {
            val wasOpen = !sock.isClosed
            needsReconnect.set(true)
            closeSocketsOnly()
            if (wasOpen) onTransportDisconnected?.invoke()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractBufferedTcpPacket(sock: Socket): RawSipPacket? {
        synchronized(tcpPendingBuffer) {
            while (true) {
                val all = tcpPendingBuffer.toByteArray()
                if (all.isEmpty()) return null
                // Skip leading CRLF keepalive pings
                var start = 0
                while (start < all.size && (all[start] == '\r'.code.toByte() || all[start] == '\n'.code.toByte() || all[start] == 0.toByte())) {
                    start++
                }
                if (start > 0) {
                    tcpPendingBuffer.reset()
                    if (start < all.size) tcpPendingBuffer.write(all, start, all.size - start)
                    continue
                }
                // Find end of SIP headers (\r\n\r\n)
                var headerEnd = -1
                var i = 0
                while (i + 3 < all.size) {
                    if (all[i] == '\r'.code.toByte() &&
                        all[i + 1] == '\n'.code.toByte() &&
                        all[i + 2] == '\r'.code.toByte() &&
                        all[i + 3] == '\n'.code.toByte()
                    ) {
                        headerEnd = i + 4
                        break
                    }
                    i++
                }
                if (headerEnd == -1) return null
                val headerText = String(all, 0, headerEnd, Charsets.UTF_8)
                val contentLength = (parseHeader(headerText, "Content-Length") ?: parseHeader(headerText, "l"))
                    ?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val totalNeeded = headerEnd + contentLength
                if (all.size < totalNeeded) return null
                val full = String(all, 0, totalNeeded, Charsets.UTF_8)
                tcpPendingBuffer.reset()
                if (totalNeeded < all.size) {
                    tcpPendingBuffer.write(all, totalNeeded, all.size - totalNeeded)
                }
                return RawSipPacket(full, sock.inetAddress, sock.port)
            }
        }
    }

    private fun sendRaw(content: String, address: InetAddress, port: Int, transport: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        synchronized(writeLock) {
            if (normalizeTransport(transport) == "TCP") {
                val sock = tcpSocket ?: error("TCP socket not connected")
                val out = sock.getOutputStream()
                out.write(bytes)
                out.flush()
            } else {
                val udp = udpSocket ?: error("UDP socket not open")
                udp.send(DatagramPacket(bytes, bytes.size, address, port))
            }
        }
    }

    private suspend fun awaitResponse(callId: String, timeoutMs: Long): RawSipPacket? {
        val normId = normalizeCallId(callId)
        val queue = registerResponseWaiter(normId)
        val signal = responseSignals[normId]
        if (hasOpenSocket() && readerJob?.isActive != true) {
            startReaderLoop()
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            queue.poll()?.let { return it }
            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            if (readerJob?.isActive == true && signal != null) {
                withTimeoutOrNull(minOf(remaining, 150L)) { signal.receive() }
            } else {
                val status = pumpOnceInternal()
                if (status != PumpStatus.READ) {
                    queue.poll()?.let { return it }
                    delay(12L)
                }
            }
        }
        return queue.poll()
    }

    suspend fun sendNatKeepAlive(account: SipAccountEntity): Boolean = withContext(Dispatchers.IO) {
        val tr = if (account.transport.equals("AUTO", ignoreCase = true) || account.transport.isBlank()) {
            activeTransport
        } else {
            normalizeTransport(account.transport)
        }
        val hasOpenSocket = if (tr == "TCP") {
            tcpSocket?.let { !it.isClosed && it.isConnected } == true && !needsReconnect.get()
        } else {
            udpSocket?.let { !it.isClosed } == true && !needsReconnect.get()
        }
        if (!hasOpenSocket) {
            needsReconnect.set(true)
            return@withContext false
        }
        runCatching {
            val remote = resolveRemoteAddress(account.domain)
            sendRaw("\r\n\r\n", remote, account.port, tr)
            consecutiveKeepAliveFailures.set(0)
            true
        }.getOrElse {
            val fails = consecutiveKeepAliveFailures.incrementAndGet()
            if (fails >= 3) {
                needsReconnect.set(true)
                false
            } else {
                // Keep socket alive across a brief DNS/radio hiccup so ringing CANCEL isn't dropped
                true
            }
        }
    }

    /**
     * Lightweight bidirectional SIP OPTIONS probe on the existing socket to verify live path
     * reachability and detect silent CGNAT external IP/rport remapping immediately.
     */
    suspend fun probeNatBinding(account: SipAccountEntity): NatProbeResult = withContext(Dispatchers.IO) {
        val tr = if (account.transport.equals("AUTO", ignoreCase = true) || account.transport.isBlank()) {
            activeTransport
        } else {
            normalizeTransport(account.transport)
        }
        if (!hasOpenSocket() || needsReconnect.get()) {
            return@withContext NatProbeResult(reachable = false)
        }
        var callId = ""
        val beforeContact = "${contactHost()}:${contactPort()}"
        try {
            runCatching {
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = resolveRemoteAddress(domain)
                callId = "${UUID.randomUUID()}@$localIpCache"
                registerResponseWaiter(normalizeCallId(callId))
                val branch = newBranch()
                val tag = UUID.randomUUID().toString().take(8)
                val request = buildString {
                    append("OPTIONS sip:$domain:${account.port} SIP/2.0\r\n")
                    append("Via: SIP/2.0/$tr $localIpCache:$localSipPort;rport;branch=$branch\r\n")
                    append("Max-Forwards: 70\r\n")
                    append("From: <sip:$user@$domain>;tag=$tag\r\n")
                    append("To: <sip:$domain>\r\n")
                    append("Call-ID: $callId\r\n")
                    append("CSeq: 1 OPTIONS\r\n")
                    append("User-Agent: DialLink/1.3\r\n")
                    append("Content-Length: 0\r\n\r\n")
                }
                sendRaw(request, remote, account.port, tr)
                val resp = awaitResponseWithRetransmit(callId, request, remote, account.port, tr, 2500L)?.message
                    ?: return@withContext NatProbeResult(reachable = false)
                updateLocalHintFromVia(resp)
                val afterContact = "${contactHost()}:${contactPort()}"
                val natChanged = (afterContact != beforeContact) && (publicIpCache.isNotBlank() || publicPortCache > 0)
                val code = parseStatusCode(resp)
                NatProbeResult(
                    reachable = code in 100..599,
                    natBindingChanged = natChanged,
                    statusCode = code
                )
            }.getOrElse {
                NatProbeResult(reachable = false)
            }
        } finally {
            cleanupResponseWaiter(callId)
        }
    }

    /** Keeps the NAT pinhole open directly to the active signaling proxy IP/port while ringing. */
    suspend fun sendNatKeepAliveTo(remoteAddress: InetAddress, remotePort: Int, transport: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                if (normalizeTransport(transport) == "UDP" && udpSocket?.isClosed == false) {
                    sendRaw("\r\n\r\n", remoteAddress, remotePort, "UDP")
                }
            }
        }

    /** Forces full re-registration + socket refresh (e.g. on Wi-Fi <-> Mobile Data handover). */
    fun markNeedsReconnect() {
        needsReconnect.set(true)
        cachedRemoteDomain = ""
        cachedRemoteAddress = null
        consecutiveKeepAliveFailures.set(0)
        lastRegisteredAccountId = null
        resetRegistrationIdentity()
    }

    suspend fun pingServer(account: SipAccountEntity): SipRegistrationResult = withContext(Dispatchers.IO) {
        val tr = normalizeTransport(account.transport)
        var callId = ""
        try {
            runCatching {
                ensureTransport(tr, account.domain, account.port)
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = resolveRemoteAddress(domain)
                callId = "${UUID.randomUUID()}@$localIpCache"
                registerResponseWaiter(normalizeCallId(callId))
                val branch = newBranch()
                val tag = UUID.randomUUID().toString().take(8)
                val request = buildString {
                    append("OPTIONS sip:$domain:${account.port} SIP/2.0\r\n")
                    append("Via: SIP/2.0/$tr $localIpCache:$localSipPort;rport;branch=$branch\r\n")
                    append("Max-Forwards: 70\r\n")
                    append("From: <sip:$user@$domain>;tag=$tag\r\n")
                    append("To: <sip:$domain>\r\n")
                    append("Call-ID: $callId\r\n")
                    append("CSeq: 1 OPTIONS\r\n")
                    append("User-Agent: DialLink/1.3\r\n")
                    append("Content-Length: 0\r\n\r\n")
                }
                val startMs = System.currentTimeMillis()
                sendRaw(request, remote, account.port, tr)
                val resp = awaitResponseWithRetransmit(callId, request, remote, account.port, tr, 4500L)?.message
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (resp == null) {
                    SipRegistrationResult(
                        success = false,
                        message = "No response from $domain:${account.port} ($tr timeout)",
                        resolvedTransport = tr
                    )
                } else {
                    updateLocalHintFromVia(resp)
                    val code = parseStatusCode(resp)
                    SipRegistrationResult(
                        success = code in 200..499,
                        statusCode = code,
                        message = "SIP $code • $tr (${latency} ms)",
                        latencyMs = latency,
                        resolvedTransport = tr
                    )
                }
            }.getOrElse { e ->
                cachedRemoteAddress = null
                SipRegistrationResult(
                    success = false,
                    message = e.localizedMessage ?: "Network error reaching SIP server ($tr)",
                    resolvedTransport = tr
                )
            }
        } finally {
            cleanupResponseWaiter(callId)
        }
    }

    suspend fun register(account: SipAccountEntity, expires: Int = 120): SipRegistrationResult =
        withContext(Dispatchers.IO) {
            val tr = normalizeTransport(account.transport)
            var callId = ""
            try {
                runCatching {
                    ensureTransport(tr, account.domain, account.port)
                    val domain = account.domain.trim()
                    val user = account.username.trim()
                    val remote = resolveRemoteAddress(domain)
                    // RFC 3261 §10.2: Reuse Call-ID + increment CSeq across registration refreshes
                    // so the registrar updates the single binding immediately with zero ghost bindings.
                    if (regAccountId != account.id || regCallId.isBlank()) {
                        regAccountId = account.id
                        regCallId = "${UUID.randomUUID()}@$localIpCache"
                        regTag = UUID.randomUUID().toString().take(8)
                        regCSeq.set(0)
                    }
                    callId = regCallId
                    val tag = regTag
                    registerResponseWaiter(normalizeCallId(callId))
                    val uri = if (account.port != 5060) "sip:$domain:${account.port}" else "sip:$domain"

                    val startMs = System.currentTimeMillis()
                    val firstCSeq = regCSeq.incrementAndGet()
                    val pushContactParams = runCatching { registerContactParamsProvider?.invoke(account).orEmpty() }.getOrDefault("")
                    var lastSentContact = "${contactHost()}:${contactPort()}"
                    var lastAuthHeader: Pair<String, String>? = null
                    val firstReq = buildRegisterRequest(
                        uri = uri,
                        user = user,
                        domain = domain,
                        callId = callId,
                        tag = tag,
                        cseq = firstCSeq,
                        expires = expires,
                        transport = tr,
                        authHeaderName = null,
                        authHeaderValue = null,
                        contactParams = pushContactParams
                    )
                    sendRaw(firstReq, remote, account.port, tr)
                    var resp = awaitResponseWithRetransmit(callId, firstReq, remote, account.port, tr, 4000L)?.message
                        ?: return@withContext SipRegistrationResult(
                            success = false,
                            message = if (tr == "TCP") {
                                "TCP timeout from $domain:${account.port}"
                            } else {
                                "Timeout contacting $domain:${account.port}"
                            },
                            resolvedTransport = tr
                        )

                    updateLocalHintFromVia(resp)

                    var code = parseStatusCode(resp)
                    if (code == 401 || code == 407) {
                        val isProxy = code == 407
                        val challenge = parseHeader(resp, if (isProxy) "Proxy-Authenticate" else "WWW-Authenticate")
                            ?: return@withContext SipRegistrationResult(
                                success = false,
                                authFailed = true,
                                statusCode = code,
                                message = "Server requested authentication without challenge",
                                resolvedTransport = tr
                            )
                        val authVal = buildDigestHeader(
                            challenge = challenge,
                            username = user,
                            password = account.password,
                            method = "REGISTER",
                            uri = uri
                        )
                        val authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization"
                        lastAuthHeader = authHeaderName to authVal
                        val authCSeq = regCSeq.incrementAndGet()
                        lastSentContact = "${contactHost()}:${contactPort()}"
                        val authReq = buildRegisterRequest(
                            uri = uri,
                            user = user,
                            domain = domain,
                            callId = callId,
                            tag = tag,
                            cseq = authCSeq,
                            expires = expires,
                            transport = tr,
                            authHeaderName = authHeaderName,
                            authHeaderValue = authVal,
                            contactParams = pushContactParams
                        )
                        sendRaw(authReq, remote, account.port, tr)
                        resp = awaitResponseWithRetransmit(callId, authReq, remote, account.port, tr, 4000L)?.message
                            ?: return@withContext SipRegistrationResult(
                                success = false,
                                statusCode = 408,
                                message = "Timeout during digest authentication ($tr)",
                                resolvedTransport = tr
                            )
                        updateLocalHintFromVia(resp)
                        code = parseStatusCode(resp)
                    }

                    // If the response's Via received/rport discovered or updated our public NAT IP:port
                    // after we built the REGISTER Contact header, immediately re-REGISTER once with the
                    // verified public Contact so the PBX registrar can reach us on the very first call.
                    val verifiedContact = "${contactHost()}:${contactPort()}"
                    if (code in 200..299 &&
                        verifiedContact != lastSentContact &&
                        (publicIpCache.isNotBlank() || publicPortCache > 0)
                    ) {
                        val fixCSeq = regCSeq.incrementAndGet()
                        val fixReq = buildRegisterRequest(
                            uri = uri,
                            user = user,
                            domain = domain,
                            callId = callId,
                            tag = tag,
                            cseq = fixCSeq,
                            expires = expires,
                            transport = tr,
                            authHeaderName = lastAuthHeader?.first,
                            authHeaderValue = lastAuthHeader?.second,
                            contactParams = pushContactParams
                        )
                        sendRaw(fixReq, remote, account.port, tr)
                        val fixResp = awaitResponseWithRetransmit(callId, fixReq, remote, account.port, tr, 3500L)?.message
                        if (fixResp != null) {
                            updateLocalHintFromVia(fixResp)
                            val fixCode = parseStatusCode(fixResp)
                            if (fixCode == 401 || fixCode == 407) {
                                val isProxyFix = fixCode == 407
                                val fixChallenge = parseHeader(fixResp, if (isProxyFix) "Proxy-Authenticate" else "WWW-Authenticate")
                                if (fixChallenge != null) {
                                    val fixAuthVal = buildDigestHeader(
                                        challenge = fixChallenge,
                                        username = user,
                                        password = account.password,
                                        method = "REGISTER",
                                        uri = uri
                                    )
                                    val fixAuthReq = buildRegisterRequest(
                                        uri = uri,
                                        user = user,
                                        domain = domain,
                                        callId = callId,
                                        tag = tag,
                                        cseq = regCSeq.incrementAndGet(),
                                        expires = expires,
                                        transport = tr,
                                        authHeaderName = if (isProxyFix) "Proxy-Authorization" else "Authorization",
                                        authHeaderValue = fixAuthVal,
                                        contactParams = pushContactParams
                                    )
                                    sendRaw(fixAuthReq, remote, account.port, tr)
                                    awaitResponseWithRetransmit(callId, fixAuthReq, remote, account.port, tr, 3500L)?.message?.let {
                                        resp = it
                                        updateLocalHintFromVia(it)
                                        code = parseStatusCode(it)
                                    }
                                }
                            } else if (fixCode in 200..299) {
                                resp = fixResp
                                code = fixCode
                            }
                        }
                    }

                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    when {
                        code in 200..299 -> {
                            lastRegisteredAccountId = account.id
                            lastRegisteredAtMs = System.currentTimeMillis()
                            SipRegistrationResult(
                                success = true,
                                statusCode = code,
                                message = "Registered • $tr (${latency} ms)",
                                latencyMs = latency,
                                resolvedTransport = tr
                            )
                        }
                        code == 401 || code == 403 || code == 407 -> SipRegistrationResult(
                            success = false,
                            authFailed = true,
                            statusCode = code,
                            message = "Auth failed (SIP $code) — check username/password",
                            resolvedTransport = tr
                        )
                        else -> SipRegistrationResult(
                            success = false,
                            statusCode = code,
                            message = "SIP ${parseStatusLine(resp)}",
                            resolvedTransport = tr
                        )
                    }
                }.getOrElse { e ->
                    cachedRemoteAddress = null
                    SipRegistrationResult(
                        success = false,
                        message = if (tr == "TCP") {
                            "TCP connection failed (${e.localizedMessage ?: "refused"})"
                        } else {
                            e.localizedMessage ?: "Registration failed"
                        },
                        resolvedTransport = tr
                    )
                }
            } finally {
                cleanupResponseWaiter(callId)
            }
        }

    /**
     * Unregisters the active SIP contact (REGISTER Expires: 0) so incoming calls immediately get
     * routed as offline / switched off by the registrar without waiting for registration expiry.
     */
    suspend fun unregister(account: SipAccountEntity): SipRegistrationResult = withContext(Dispatchers.IO) {
        val tr = normalizeTransport(account.transport)
        var callId = ""
        try {
            runCatching {
                ensureTransport(tr, account.domain, account.port)
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = resolveRemoteAddress(domain)
                if (regAccountId != account.id || regCallId.isBlank()) {
                    regAccountId = account.id
                    regCallId = "${UUID.randomUUID()}@$localIpCache"
                    regTag = UUID.randomUUID().toString().take(8)
                    regCSeq.set(0)
                }
                callId = regCallId
                val tag = regTag
                registerResponseWaiter(normalizeCallId(callId))
                val uri = if (account.port != 5060) "sip:$domain:${account.port}" else "sip:$domain"

                var req = buildRegisterRequest(
                    uri = uri,
                    user = user,
                    domain = domain,
                    callId = callId,
                    tag = tag,
                    cseq = regCSeq.incrementAndGet(),
                    expires = 0,
                    transport = tr,
                    authHeaderName = null,
                    authHeaderValue = null,
                    wildcardContact = true
                )
                sendRaw(req, remote, account.port, tr)
                var resp = awaitResponseWithRetransmit(callId, req, remote, account.port, tr, 2500L)?.message
                var code = resp?.let { parseStatusCode(it) } ?: 0
                if (code == 401 || code == 407) {
                    val isProxy = code == 407
                    val challenge = parseHeader(resp!!, if (isProxy) "Proxy-Authenticate" else "WWW-Authenticate")
                    if (challenge != null) {
                        val authVal = buildDigestHeader(challenge, user, account.password, "REGISTER", uri)
                        req = buildRegisterRequest(
                            uri = uri,
                            user = user,
                            domain = domain,
                            callId = callId,
                            tag = tag,
                            cseq = regCSeq.incrementAndGet(),
                            expires = 0,
                            transport = tr,
                            authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization",
                            authHeaderValue = authVal,
                            wildcardContact = true
                        )
                        sendRaw(req, remote, account.port, tr)
                        resp = awaitResponseWithRetransmit(callId, req, remote, account.port, tr, 2500L)?.message
                        code = resp?.let { parseStatusCode(it) } ?: 0
                    }
                }
                lastRegisteredAccountId = null
                lastRegisteredAtMs = 0L
                trace("UNREGISTER Expires:0 -> $code ($tr)")
                SipRegistrationResult(
                    success = code in 200..299 || code == 0,
                    statusCode = code,
                    message = "Switched off",
                    resolvedTransport = tr
                )
            }.getOrElse {
                lastRegisteredAccountId = null
                SipRegistrationResult(success = true, message = "Switched off", resolvedTransport = tr)
            }
        } finally {
            cleanupResponseWaiter(callId)
        }
    }

    suspend fun placeInvite(
        account: SipAccountEntity,
        destination: String,
        localRtpPort: Int,
        preferredCodec: SipCodec,
        sdpOrderOverride: String? = null,
        ptimeMs: Int? = null,
        onDialogCreated: (SipCallDialog) -> Unit = {},
        shouldCancel: () -> Boolean = { false },
        onStatusHint: (SipCallStatusHint) -> Unit = {},
        onProgress: (statusText: String, isRinging: Boolean, earlySdp: SipSdpEndpoint?) -> Unit
    ): Result<SipCallDialog> = withContext(Dispatchers.IO) {
        val tr = normalizeTransport(account.transport)
        var callId = ""
        try {
            runCatching {
                ensureTransport(tr, account.domain, account.port)
                val domain = account.domain.trim()
                val user = account.username.trim()
                val remote = resolveRemoteAddress(domain)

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

                callId = "${UUID.randomUUID()}@$localIpCache"
                registerResponseWaiter(normalizeCallId(callId))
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
                    transport = tr,
                    lastInviteBranch = firstBranch,
                    lastInviteTargetUri = targetUri
                )
                onDialogCreated(dialog)

                val sdp = buildSdpOffer(localIpCache, localRtpPort, preferredCodec, sdpOrderOverride, ptimeMs)
                val inviteReq = buildInviteRequest(
                    targetUri = targetUri,
                    callerUri = callerUri,
                    user = user,
                    callId = callId,
                    fromTag = fromTag,
                    cseq = 1,
                    branch = firstBranch,
                    transport = tr,
                    sdp = sdp,
                    authHeaderName = null,
                    authHeaderValue = null
                )
                if (shouldCancel() || dialog.terminated.get()) {
                    error("Call cancelled")
                }
                sendRaw(inviteReq, remote, account.port, tr)
                trace("TX INVITE $cleanDest (id=${shortId(callId)}, $tr${if (lowBandwidthMode) ", 2G" else ""})")
                onProgress("Connecting…", false, null)

                val inviteTimeoutMs = if (lowBandwidthMode) 65_000L else 45_000L
                val deadline = System.currentTimeMillis() + inviteTimeoutMs
                val inviteRetryDelays = when {
                    tr != "UDP" -> longArrayOf()
                    lowBandwidthMode -> longArrayOf(900L, 2400L, 5000L)
                    else -> longArrayOf(500L, 1500L, 3500L)
                }
                var activeInvitePacket = inviteReq
                var activeInviteSentAt = System.currentTimeMillis()
                var activeInviteRetryIdx = 0
                var gotResponseForCurrentInvite = false
                var authRetried = false
                while (System.currentTimeMillis() < deadline) {
                    if (shouldCancel() || dialog.terminated.get()) {
                        sendCancel(dialog)
                        error("Call cancelled")
                    }
                    if (!gotResponseForCurrentInvite && activeInviteRetryIdx < inviteRetryDelays.size) {
                        val elapsedSinceTx = System.currentTimeMillis() - activeInviteSentAt
                        if (elapsedSinceTx >= inviteRetryDelays[activeInviteRetryIdx]) {
                            activeInviteRetryIdx++
                            runCatching { sendRaw(activeInvitePacket, remote, account.port, tr) }
                            trace("TX INVITE retry #$activeInviteRetryIdx (id=${shortId(callId)})")
                        }
                    }
                    val raw = awaitResponse(callId, 180L)?.message ?: continue
                    updateLocalHintFromVia(raw)

                    val code = parseStatusCode(raw)
                    val respCSeq = parseHeader(raw, "CSeq").orEmpty()
                    if (respCSeq.contains("CANCEL", ignoreCase = true)) continue
                    gotResponseForCurrentInvite = true

                    when {
                        code == 100 -> onProgress("Calling…", false, null)
                        code == 180 || code == 182 || code == 183 -> {
                            val earlySdp = parseSdpEndpoint(raw)
                            if (earlySdp != null) dialog.remoteSdp = earlySdp
                            val rr = parseAllHeaders(raw, "Record-Route").reversed()
                            if (rr.isNotEmpty()) dialog.routeHeaders = rr
                            val toTag = parseTag(parseHeader(raw, "To"))
                            if (toTag.isNotEmpty() && dialog.toTag.isEmpty()) dialog.toTag = toTag
                            if (shouldCancel() || dialog.terminated.get()) {
                                sendCancel(dialog)
                                error("Call cancelled")
                            }
                            val alertInfo = parseHeader(raw, "Alert-Info").orEmpty()
                            val dialSipStatus = parseHeader(raw, "DialSip-Call-Status").orEmpty()
                            val statusLine = parseStatusLine(raw)
                            val isWaiting = code == 182 ||
                                alertInfo.contains("call-waiting", ignoreCase = true) ||
                                dialSipStatus.equals("waiting", ignoreCase = true) ||
                                statusLine.contains("queued", ignoreCase = true) ||
                                statusLine.contains("waiting", ignoreCase = true)
                            if (isWaiting) {
                                onStatusHint(SipCallStatusHint.WAITING)
                                onProgress("On another call (Waiting…)", true, earlySdp)
                            } else {
                                onStatusHint(SipCallStatusHint.RINGING)
                                onProgress("Ringing…", true, earlySdp)
                            }
                        }
                        (code == 401 || code == 407) && !authRetried -> {
                            authRetried = true
                            val toTag = parseTag(parseHeader(raw, "To"))
                            sendAck(dialog, cseq = dialog.lastCSeq.get(), toTag = toTag, branch = dialog.lastInviteBranch)
                            if (shouldCancel() || dialog.terminated.get()) {
                                error("Call cancelled")
                            }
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
                            dialog.lastInviteTargetUri = targetUri
                            val authHeaderName = if (isProxy) "Proxy-Authorization" else "Authorization"
                            dialog.lastInviteAuthHeader = authHeaderName to authVal
                            val authInvite = buildInviteRequest(
                                targetUri = targetUri,
                                callerUri = callerUri,
                                user = user,
                                callId = callId,
                                fromTag = fromTag,
                                cseq = cseq,
                                branch = authBranch,
                                transport = tr,
                                sdp = sdp,
                                authHeaderName = authHeaderName,
                                authHeaderValue = authVal
                            )
                            if (shouldCancel() || dialog.terminated.get()) {
                                error("Call cancelled")
                            }
                            sendRaw(authInvite, remote, account.port, tr)
                            activeInvitePacket = authInvite
                            activeInviteSentAt = System.currentTimeMillis()
                            activeInviteRetryIdx = 0
                            gotResponseForCurrentInvite = false
                            trace("TX INVITE auth cseq=$cseq (id=${shortId(callId)})")
                            onProgress("Calling…", false, null)
                        }
                        code in 200..299 -> {
                            val toTag = parseTag(parseHeader(raw, "To"))
                            dialog.toTag = toTag
                            dialog.answered200Ok.set(true)
                            parseContactUri(raw)?.let { dialog.remoteTargetUri = it }
                            val rr = parseAllHeaders(raw, "Record-Route").reversed()
                            if (rr.isNotEmpty()) dialog.routeHeaders = rr
                            dialog.remoteSdp = parseSdpEndpoint(raw) ?: dialog.remoteSdp
                            sendAck(dialog, cseq = dialog.lastCSeq.get(), toTag = toTag, branch = newBranch())
                            if (shouldCancel() || dialog.terminated.get()) {
                                sendBye(dialog)
                                error("Call cancelled")
                            }
                            return@runCatching dialog
                        }
                        code >= 300 -> {
                            val toTag = parseTag(parseHeader(raw, "To"))
                            sendAck(dialog, cseq = dialog.lastCSeq.get(), toTag = toTag, branch = dialog.lastInviteBranch)
                            val statusLine = parseStatusLine(raw)
                            val hint = classifyFailureHint(code, raw, statusLine)
                            throw SipCallException(code, hint, friendlySipError(code, statusLine, hint))
                        }
                    }
                }
                sendCancel(dialog)
                error("No answer (timeout)")
            }
        } finally {
            // Keep responseQueue briefly if cancelInFlight is waiting for 200 CANCEL / 487 INVITE
            if (callId.isNotEmpty()) {
                val norm = normalizeCallId(callId)
                // Only remove when no active cancel coroutine owns it (sendCancel cleans up on completion)
                if (!cancelledCallIds.containsKey(norm)) {
                    cleanupResponseWaiter(norm)
                }
            }
        }
    }

    /**
     * Reliable RFC 3261 outgoing call cancellation:
     * - If the INVITE already received 200 OK (glare race), sends reliable BYE instead.
     * - Otherwise retransmits CANCEL matching the exact INVITE branch/CSeq/Request-URI until
     *   200 OK (CANCEL) and/or 487 (INVITE) arrive, ACKing 487 so the proxy immediately stops
     *   ringing Phone 2. If 200 OK to INVITE arrives during CANCEL, ACKs it and sends BYE.
     */
    suspend fun sendCancel(dialog: SipCallDialog) = withContext(Dispatchers.IO) {
        val normId = normalizeCallId(dialog.callId)
        dialog.terminated.set(true)
        markCallCancelled(dialog.callId)
        cancelledOutgoingDialogs[normId] = dialog to System.currentTimeMillis()

        if (dialog.answered200Ok.get()) {
            sendBye(dialog)
            responseQueues.remove(normId)
            return@withContext
        }
        if (!dialog.cancelInFlight.compareAndSet(false, true)) return@withContext

        try {
            val queue = registerResponseWaiter(normId)
            val signal = responseSignals[normId]
            var gotCancelOk = false
            var gotInviteFinal = false
            val start = System.currentTimeMillis()
            val maxWaitMs = if (dialog.transport == "TCP") 1500L else 3200L
            val retryDelays = if (dialog.transport == "TCP") longArrayOf(0L) else longArrayOf(0L, 200L, 500L, 1000L, 1800L)
            var nextRetryIdx = 0

            while (System.currentTimeMillis() - start < maxWaitMs) {
                var handledAny = false
                // Drain queued responses FIRST so an already-arrived 200 OK sends ACK+BYE immediately
                while (true) {
                    val pkt = queue.poll() ?: break
                    handledAny = true
                    val raw = pkt.message
                    val code = parseStatusCode(raw)
                    val cseq = parseHeader(raw, "CSeq").orEmpty()
                    when {
                        cseq.contains("CANCEL", ignoreCase = true) && code >= 200 -> {
                            gotCancelOk = true
                            trace("RX $code CANCEL (id=${shortId(dialog.callId)})")
                            if (code == 481) {
                                // Server already terminated or never found transaction; check if 200 OK raced
                                gotInviteFinal = true
                            }
                        }
                        cseq.contains("INVITE", ignoreCase = true) && code in 200..299 -> {
                            // Glare race: callee answered just as we cancelled -> ACK + BYE immediately!
                            val toTag = parseTag(parseHeader(raw, "To"))
                            dialog.toTag = toTag
                            dialog.answered200Ok.set(true)
                            parseContactUri(raw)?.let { dialog.remoteTargetUri = it }
                            val rr = parseAllHeaders(raw, "Record-Route").reversed()
                            if (rr.isNotEmpty()) dialog.routeHeaders = rr
                            sendAck(dialog, cseq = dialog.lastCSeq.get(), toTag = toTag, branch = newBranch())
                            trace("RACE 200 OK during CANCEL -> TX BYE (id=${shortId(dialog.callId)})")
                            sendBye(dialog)
                            return@withContext
                        }
                        cseq.contains("INVITE", ignoreCase = true) && code >= 300 -> {
                            gotInviteFinal = true
                            val toTag = parseTag(parseHeader(raw, "To"))
                            sendAck(dialog, cseq = dialog.lastCSeq.get(), toTag = toTag, branch = dialog.lastInviteBranch)
                            trace("RX $code INVITE -> TX ACK (id=${shortId(dialog.callId)})")
                        }
                    }
                }
                if (gotCancelOk && gotInviteFinal) break
                val elapsed = System.currentTimeMillis() - start
                if (!gotCancelOk && nextRetryIdx < retryDelays.size && elapsed >= retryDelays[nextRetryIdx]) {
                    nextRetryIdx++
                    if (dialog.answered200Ok.get()) {
                        sendBye(dialog)
                        return@withContext
                    }
                    sendCancelPacket(dialog)
                    trace("TX CANCEL #$nextRetryIdx cseq=${dialog.lastCSeq.get()} (id=${shortId(dialog.callId)})")
                }
                if (!handledAny) {
                    if (readerJob?.isActive == true && signal != null) {
                        withTimeoutOrNull(120L) { signal.receive() }
                    } else if (!pumpOnce()) {
                        delay(15L)
                    }
                }
            }
        } finally {
            dialog.cancelInFlight.set(false)
            cleanupResponseWaiter(normId)
        }
    }

    suspend fun sendBye(dialog: SipCallDialog): Unit = withContext(Dispatchers.IO) {
        runCatching {
            dialog.terminated.set(true)
            val normId = normalizeCallId(dialog.callId)
            val queue = registerResponseWaiter(normId)
            val signal = responseSignals[normId]
            val maxAttempts = if (dialog.transport == "TCP") 1 else 4
            val delays = longArrayOf(180L, 400L, 750L)
            var byeCSeq = 0
            for (attempt in 0 until maxAttempts) {
                val inc = attempt == 0
                byeCSeq = sendByePacket(dialog, incrementCSeq = inc)
                if (attempt == 0) trace("TX BYE cseq=$byeCSeq (id=${shortId(dialog.callId)})")
                if (dialog.transport == "TCP") break
                val waitMs = delays.getOrNull(attempt) ?: 300L
                val waitUntil = System.currentTimeMillis() + waitMs
                var gotByeOk = false
                while (System.currentTimeMillis() < waitUntil) {
                    val pkt = queue.poll()
                    if (pkt != null) {
                        val code = parseStatusCode(pkt.message)
                        val cseq = parseHeader(pkt.message, "CSeq").orEmpty()
                        if (cseq.contains("BYE", ignoreCase = true) && code >= 200) {
                            gotByeOk = true
                            trace("RX $code BYE (id=${shortId(dialog.callId)})")
                            break
                        }
                    } else if (readerJob?.isActive == true && signal != null) {
                        val rem = (waitUntil - System.currentTimeMillis()).coerceAtLeast(1L)
                        withTimeoutOrNull(minOf(rem, 120L)) { signal.receive() }
                    } else if (!pumpOnce()) {
                        delay(15L)
                    }
                }
                if (gotByeOk) break
            }
            cleanupResponseWaiter(normId)
        }
        Unit
    }

    private fun sendByePacket(dialog: SipCallDialog, incrementCSeq: Boolean = true): Int {
        val cseq = if (incrementCSeq) dialog.lastCSeq.incrementAndGet() else dialog.lastCSeq.get()
        val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
        val target = dialog.remoteTargetUri.ifBlank { dialog.toUri }
        val req = buildString {
            append("BYE $target SIP/2.0\r\n")
            append("Via: SIP/2.0/${dialog.transport} ${dialog.localIp}:${dialog.localSipPort};rport;branch=${newBranch()}\r\n")
            append("Max-Forwards: 70\r\n")
            dialog.routeHeaders.forEach { append("Route: $it\r\n") }
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>$toTagPart\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: $cseq BYE\r\n")
            append("User-Agent: DialSip/3.12\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendRaw(req, dialog.remoteAddress, dialog.remotePort, dialog.transport) }
        return cseq
    }

    suspend fun sendDtmfInfo(dialog: SipCallDialog, digit: Char) = withContext(Dispatchers.IO) {
        runCatching {
            val cseq = dialog.lastCSeq.incrementAndGet()
            val body = "Signal=$digit\r\nDuration=160\r\n"
            val toTagPart = if (dialog.toTag.isNotEmpty()) ";tag=${dialog.toTag}" else ""
            val req = buildString {
                append("INFO ${dialog.remoteTargetUri} SIP/2.0\r\n")
                append("Via: SIP/2.0/${dialog.transport} ${dialog.localIp}:${dialog.localSipPort};rport;branch=${newBranch()}\r\n")
                append("Max-Forwards: 70\r\n")
                dialog.routeHeaders.forEach { append("Route: $it\r\n") }
                append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
                append("To: <${dialog.toUri}>$toTagPart\r\n")
                append("Call-ID: ${dialog.callId}\r\n")
                append("CSeq: $cseq INFO\r\n")
                append("Content-Type: application/dtmf-relay\r\n")
                append("Content-Length: ${body.toByteArray().size}\r\n\r\n")
                append(body)
            }
            sendRaw(req, dialog.remoteAddress, dialog.remotePort, dialog.transport)
        }
    }

    private fun sendAck(dialog: SipCallDialog, cseq: Int, toTag: String, branch: String) {
        val toTagPart = if (toTag.isNotEmpty()) ";tag=$toTag" else ""
        val isNon2xxAck = branch == dialog.lastInviteBranch
        val reqUri = if (isNon2xxAck) dialog.lastInviteTargetUri.ifBlank { dialog.toUri } else dialog.remoteTargetUri.ifBlank { dialog.toUri }
        val ack = buildString {
            append("ACK $reqUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${dialog.transport} ${dialog.localIp}:${dialog.localSipPort};rport;branch=$branch\r\n")
            append("Max-Forwards: 70\r\n")
            if (!isNon2xxAck) {
                dialog.routeHeaders.forEach { append("Route: $it\r\n") }
            }
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>$toTagPart\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: $cseq ACK\r\n")
            append("User-Agent: DialSip/3.12\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendRaw(ack, dialog.remoteAddress, dialog.remotePort, dialog.transport) }
    }

    private fun sendCancelPacket(dialog: SipCallDialog) {
        val reqUri = dialog.lastInviteTargetUri.ifBlank { dialog.toUri }
        val req = buildString {
            append("CANCEL $reqUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${dialog.transport} ${dialog.localIp}:${dialog.localSipPort};rport;branch=${dialog.lastInviteBranch}\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <${dialog.callerUri}>;tag=${dialog.fromTag}\r\n")
            append("To: <${dialog.toUri}>\r\n")
            append("Call-ID: ${dialog.callId}\r\n")
            append("CSeq: ${dialog.lastCSeq.get()} CANCEL\r\n")
            dialog.lastInviteAuthHeader?.let { (name, value) ->
                append("$name: $value\r\n")
            }
            append("User-Agent: DialSip/3.22\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendRaw(req, dialog.remoteAddress, dialog.remotePort, dialog.transport) }
    }

    suspend fun pollIncomingSipEvent(): SipIncomingEvent? = withContext(Dispatchers.IO) {
        var queued = incomingRequestQueue.poll()
        if (queued == null) {
            if (hasOpenSocket() && readerJob?.isActive != true) {
                startReaderLoop()
            }
            if (readerJob?.isActive != true) {
                pumpOnce()
                queued = incomingRequestQueue.poll()
            }
            if (queued == null) {
                withTimeoutOrNull(250L) { incomingSignal.receive() }
                queued = incomingRequestQueue.poll()
            }
        }
        queued ?: return@withContext null

        val raw = queued.message.trimStart('\u0000', '\r', '\n', ' ', '\t')
        val firstLine = raw.lineSequence().firstOrNull().orEmpty().trim()
        val callId = (parseHeader(raw, "Call-ID") ?: parseHeader(raw, "i"))?.trim()?.takeIf { it.isNotEmpty() }
            ?: run {
                trace("DROP ${firstLine.take(24)} (no Call-ID)")
                return@withContext null
            }
        val normCallId = normalizeCallId(callId)
        val fromHeader = parseHeader(raw, "From") ?: parseHeader(raw, "f") ?: run {
            trace("DROP ${firstLine.take(24)} (no From)")
            return@withContext null
        }
        val toHeader = parseHeader(raw, "To") ?: parseHeader(raw, "t") ?: run {
            trace("DROP ${firstLine.take(24)} (no To)")
            return@withContext null
        }
        val viaLines = parseAllHeaders(raw, "Via").ifEmpty { parseAllHeaders(raw, "v") }
        val viaHeader = viaLines.joinToString("\r\nVia: ").ifBlank {
            trace("DROP ${firstLine.take(24)} (no Via)")
            return@withContext null
        }
        val cseqHeader = parseHeader(raw, "CSeq") ?: run {
            trace("DROP ${firstLine.take(24)} (no CSeq)")
            return@withContext null
        }

        when {
            OPTIONS_REGEX.containsMatchIn(firstLine) -> {
                SipIncomingEvent.Options(callId, viaHeader, fromHeader, toHeader, cseqHeader, queued.remoteAddress, queued.remotePort)
            }
            BYE_REGEX.containsMatchIn(firstLine) -> {
                SipIncomingEvent.Bye(callId, viaHeader, fromHeader, toHeader, cseqHeader, queued.remoteAddress, queued.remotePort)
            }
            CANCEL_REGEX.containsMatchIn(firstLine) -> {
                val savedTag = activeIncomingToTags[normCallId] ?: recentIncomingInvites[normCallId]?.first?.toTag
                val cancelTo = ensureToTag(toHeader, savedTag)
                SipIncomingEvent.Cancel(callId, viaHeader, fromHeader, cancelTo, cseqHeader, queued.remoteAddress, queued.remotePort)
            }
            INVITE_REGEX.containsMatchIn(firstLine) -> {
                if (isInviteCancelled(callId, viaHeader, fromHeader, cseqHeader)) {
                    // Caller already hung up while INVITE was sitting in queue — ensure 487 was sent and NEVER ring!
                    val savedTag = activeIncomingToTags[normCallId]
                        ?: recentIncomingInvites[normCallId]?.first?.toTag
                        ?: UUID.randomUUID().toString().take(8)
                    val invTo = ensureToTag(toHeader, savedTag)
                    sendSimpleResponse("487 Request Terminated", viaHeader, fromHeader, invTo, callId, cseqHeader, queued.remoteAddress, queued.remotePort)
                    return@withContext null
                }
                val existingInv = activeIncomingInvites[normCallId]
                val inviteObj = if (existingInv != null &&
                    sameInviteTransaction(existingInv.viaHeader, existingInv.fromHeader, existingInv.cseqHeader, viaHeader, fromHeader, cseqHeader)
                ) {
                    existingInv
                } else {
                    parseIncomingInviteOrNull(raw, queued, callId, fromHeader, toHeader, viaHeader, cseqHeader)
                } ?: run {
                    trace("DROP INVITE (no URI, from=${fromHeader.take(32)})")
                    return@withContext null
                }
                activeIncomingInvites[normCallId] = inviteObj
                val invBranch = parseViaBranch(viaHeader).ifBlank { "default" }
                activeIncomingBranches.getOrPut(normCallId) { ConcurrentHashMap() }[invBranch] = inviteObj
                trace("RX INVITE ${inviteObj.callerNumber} (id=${shortId(callId)}, $activeTransport)")
                SipIncomingEvent.Invite(inviteObj)
            }
            ACK_REGEX.containsMatchIn(firstLine) -> {
                val lateSdp = parseSdpEndpoint(raw)
                if (lateSdp != null) {
                    trace("RX ACK late-SDP ${lateSdp.host}:${lateSdp.port} (id=${shortId(callId)})")
                }
                SipIncomingEvent.Ack(callId, lateSdp)
            }
            else -> null
        }
    }

    private fun sendSimpleResponse(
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
            append("User-Agent: DialLink/1.3\r\n")
            append("Content-Length: 0\r\n\r\n")
        }
        runCatching { sendRaw(resp, addr, port, activeTransport) }
    }

    fun send487ForInvite(invite: IncomingSipInvite) {
        val invTo = ensureToTag(invite.toHeader, invite.toTag)
        sendSimpleResponse(
            "487 Request Terminated",
            invite.viaHeader,
            invite.fromHeader,
            invTo,
            invite.callId,
            invite.cseqHeader,
            invite.remoteAddress,
            invite.remotePort
        )
    }

    suspend fun retransmit487IfUdp(invite: IncomingSipInvite) = withContext(Dispatchers.IO) {
        if (invite.transport.equals("TCP", ignoreCase = true)) return@withContext
        if (!isInviteCancelled(invite)) return@withContext
        delay(120L)
        if (!isInviteCancelled(invite)) return@withContext
        send487ForInvite(invite)
        delay(330L)
        if (!isInviteCancelled(invite)) return@withContext
        send487ForInvite(invite)
    }

    suspend fun sendIncomingRinging(invite: IncomingSipInvite) = withContext(Dispatchers.IO) {
        if (isInviteCancelled(invite)) {
            trace("SKIP 180 (already cancelled id=${shortId(invite.callId)})")
            return@withContext
        }
        runCatching {
            val trying = buildString {
                append("SIP/2.0 100 Trying\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                append("From: ${invite.fromHeader}\r\n")
                append("To: ${invite.toHeader}\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("User-Agent: DialSip/3.3\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendRaw(trying, invite.remoteAddress, invite.remotePort, invite.transport)

            if (isInviteCancelled(invite)) {
                trace("SKIP 180 after 100 (cancelled id=${shortId(invite.callId)})")
                send487ForInvite(invite)
                return@withContext
            }

            val toWithTag = ensureToTag(invite.toHeader, invite.toTag)
            val localUser = parseHeaderUri(invite.toHeader)
                ?.replace(Regex("^(sips?|tel):", RegexOption.IGNORE_CASE), "")
                ?.substringBefore("@")
                ?.substringBefore(";")
                ?.ifBlank { null } ?: "diallink"
            val trLower = invite.transport.lowercase()
            val cHost = contactHost()
            val cPort = contactPort()
            val resp = buildString {
                append("SIP/2.0 180 Ringing\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                invite.recordRouteHeaders.forEach { append("Record-Route: $it\r\n") }
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("Contact: <sip:$localUser@$cHost:$cPort;transport=$trLower>\r\n")
                append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
                append("User-Agent: DialSip/3.13\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendRaw(resp, invite.remoteAddress, invite.remotePort, invite.transport)
            trace("TX 180 (id=${shortId(invite.callId)} c=$cHost:$cPort)")
        }.onFailure { err ->
            trace("TX 180 ERR (${err.message?.take(40) ?: "unknown"})")
        }
    }

    suspend fun sendIncomingWaiting(invite: IncomingSipInvite) = withContext(Dispatchers.IO) {
        if (isCallCancelled(invite.callId)) {
            trace("SKIP 182 (already cancelled id=${shortId(invite.callId)})")
            return@withContext
        }
        runCatching {
            val toWithTag = ensureToTag(invite.toHeader, invite.toTag)
            val localUser = parseHeaderUri(invite.toHeader)
                ?.replace(Regex("^(sips?|tel):", RegexOption.IGNORE_CASE), "")
                ?.substringBefore("@")
                ?.substringBefore(";")
                ?.ifBlank { null } ?: "diallink"
            val trLower = invite.transport.lowercase()
            val cHost = contactHost()
            val cPort = contactPort()

            val queued182 = buildString {
                append("SIP/2.0 182 Queued\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                invite.recordRouteHeaders.forEach { append("Record-Route: $it\r\n") }
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("Contact: <sip:$localUser@$cHost:$cPort;transport=$trLower>\r\n")
                append("Alert-Info: <urn:alert:service:call-waiting>\r\n")
                append("Reason: SIP;cause=182;text=\"Call Waiting\"\r\n")
                append("DialSip-Call-Status: waiting\r\n")
                append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
                append("User-Agent: DialSip/3.13\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendRaw(queued182, invite.remoteAddress, invite.remotePort, invite.transport)
            if (isCallCancelled(invite.callId)) return@withContext

            val ringing180 = buildString {
                append("SIP/2.0 180 Ringing\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                invite.recordRouteHeaders.forEach { append("Record-Route: $it\r\n") }
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                append("Contact: <sip:$localUser@$cHost:$cPort;transport=$trLower>\r\n")
                append("Alert-Info: <urn:alert:service:call-waiting>\r\n")
                append("DialSip-Call-Status: waiting\r\n")
                append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
                append("User-Agent: DialSip/3.13\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            sendRaw(ringing180, invite.remoteAddress, invite.remotePort, invite.transport)
            trace("TX 182+180 WAITING (id=${shortId(invite.callId)})")
        }.onFailure { err ->
            trace("TX 182 ERR (${err.message?.take(40) ?: "unknown"})")
        }
    }

    suspend fun answerIncomingInvite(
        invite: IncomingSipInvite,
        localRtpPort: Int,
        preferredCodec: SipCodec,
        sdpOrderOverride: String? = null,
        ptimeMs: Int? = null
    ): SipCallDialog = withContext(Dispatchers.IO) {
        val chosenCodec = invite.remoteSdp?.codec ?: preferredCodec
        val answerIp = resolveAnswerSdpHost(localIpCache, publicIpCache)
        val answerPtime = (invite.remoteSdp?.ptimeMs ?: ptimeMs ?: 20).coerceIn(10, 40)
        // RFC 3264: answer strictly with the negotiated codec so PSTN/mobile gateways never mismatch PT
        val sdp = buildSdpAnswer(answerIp, localRtpPort, chosenCodec, answerPtime)
        val toWithTag = ensureToTag(invite.toHeader, invite.toTag)
        val localUser = parseHeaderUri(invite.toHeader)
            ?.replace(Regex("^(sips?|tel):", RegexOption.IGNORE_CASE), "")
            ?.substringBefore("@")
            ?.substringBefore(";")
            ?.ifBlank { null } ?: "diallink"
        val trLower = invite.transport.lowercase()
        val resp = buildString {
            append("SIP/2.0 200 OK\r\n")
            append("Via: ${invite.viaHeader}\r\n")
            invite.recordRouteHeaders.forEach { append("Record-Route: $it\r\n") }
            append("From: ${invite.fromHeader}\r\n")
            append("To: $toWithTag\r\n")
            append("Call-ID: ${invite.callId}\r\n")
            append("CSeq: ${invite.cseqHeader}\r\n")
            append("Contact: <sip:$localUser@${contactHost()}:${contactPort()};transport=$trLower>\r\n")
            append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
            append("User-Agent: DialSip/3.3\r\n")
            append("Content-Type: application/sdp\r\n")
            append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
            append(sdp)
        }
        sendRaw(resp, invite.remoteAddress, invite.remotePort, invite.transport)
        trace("TX 200 OK sdp=$answerIp:$localRtpPort ${chosenCodec.sdpName}/${chosenCodec.payloadType} ptime=$answerPtime")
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
            transport = invite.transport,
            routeHeaders = invite.recordRouteHeaders.reversed(),
            remoteSdp = invite.remoteSdp
        )
    }

    suspend fun declineIncomingInvite(
        invite: IncomingSipInvite,
        statusCode: Int = 486,
        reasonPhrase: String = "Busy Here",
        retransmit: Boolean = true
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val toWithTag = ensureToTag(invite.toHeader, invite.toTag)
            val resp = buildString {
                append("SIP/2.0 $statusCode $reasonPhrase\r\n")
                append("Via: ${invite.viaHeader}\r\n")
                append("From: ${invite.fromHeader}\r\n")
                append("To: $toWithTag\r\n")
                append("Call-ID: ${invite.callId}\r\n")
                append("CSeq: ${invite.cseqHeader}\r\n")
                when (statusCode) {
                    486, 600, 603 -> {
                        // RFC 3326 / Q.850 cause=17 tells PSTN & mobile carriers "User Busy"
                        append("Reason: Q.850;cause=17;text=\"User busy\"\r\n")
                        append("DialSip-Call-Status: busy\r\n")
                    }
                    480 -> {
                        // Q.850 cause=20 tells carriers "Subscriber absent / switched off"
                        append("Reason: Q.850;cause=20;text=\"Subscriber absent\"\r\n")
                        append("DialSip-Call-Status: switched_off\r\n")
                    }
                }
                append("User-Agent: DialSip/1.0.4\r\n")
                append("Content-Length: 0\r\n\r\n")
            }
            val attempts = if (!retransmit || invite.transport == "TCP") 1 else 3
            repeat(attempts) { attempt ->
                sendRaw(resp, invite.remoteAddress, invite.remotePort, invite.transport)
                if (attempt + 1 < attempts) delay(if (attempt == 0) 60L else 180L)
            }
            trace("TX $statusCode $reasonPhrase (id=${shortId(invite.callId)})")
        }
    }

    private fun buildRegisterRequest(
        uri: String,
        user: String,
        domain: String,
        callId: String,
        tag: String,
        cseq: Int,
        expires: Int,
        transport: String,
        authHeaderName: String?,
        authHeaderValue: String?,
        wildcardContact: Boolean = false,
        contactParams: String = ""
    ): String = buildString {
        val trLower = transport.lowercase()
        append("REGISTER $uri SIP/2.0\r\n")
        append("Via: SIP/2.0/$transport $localIpCache:$localSipPort;rport;branch=${newBranch()}\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <sip:$user@$domain>;tag=$tag\r\n")
        append("To: <sip:$user@$domain>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq REGISTER\r\n")
        if (wildcardContact) {
            append("Contact: *\r\n")
        } else {
            append("Contact: <sip:$user@${contactHost()}:${contactPort()};transport=$trLower$contactParams>\r\n")
        }
        append("Expires: $expires\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("User-Agent: DialSip/3.3\r\n")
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
        transport: String,
        sdp: String,
        authHeaderName: String?,
        authHeaderValue: String?
    ): String = buildString {
        val trLower = transport.lowercase()
        append("INVITE $targetUri SIP/2.0\r\n")
        append("Via: SIP/2.0/$transport $localIpCache:$localSipPort;rport;branch=$branch\r\n")
        append("Max-Forwards: 70\r\n")
        append("From: <$callerUri>;tag=$fromTag\r\n")
        append("To: <$targetUri>\r\n")
        append("Call-ID: $callId\r\n")
        append("CSeq: $cseq INVITE\r\n")
        append("Contact: <sip:$user@${contactHost()}:${contactPort()};transport=$trLower>\r\n")
        append("Allow: INVITE, ACK, CANCEL, OPTIONS, BYE, INFO\r\n")
        append("Supported: replaces\r\n")
        append("User-Agent: DialSip/3.12\r\n")
        if (authHeaderName != null && authHeaderValue != null) {
            append("$authHeaderName: $authHeaderValue\r\n")
        }
        append("Content-Type: application/sdp\r\n")
        append("Content-Length: ${sdp.toByteArray().size}\r\n\r\n")
        append(sdp)
    }

    private fun buildSdpOffer(
        localIp: String,
        localRtpPort: Int,
        preferred: SipCodec,
        sdpOrderOverride: String? = null,
        ptimeMs: Int? = null
    ): String {
        val sessionId = (System.currentTimeMillis() / 1000L).toString()
        val payloadOrder = sdpOrderOverride?.takeIf { it.isNotBlank() } ?: SipCodec.sdpOfferOrder(preferred.sdpName)
        val ptime = ptimeMs?.coerceIn(10, 40) ?: if (lowBandwidthMode) 40 else 20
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
            append("a=ptime:$ptime\r\n")
            append("a=sendrecv\r\n")
        }
    }

    private fun parseSdpEndpoint(sipMessage: String): SipSdpEndpoint? =
        parseSdpEndpointFromMessage(sipMessage)

    private fun parseContactUri(sipMessage: String): String? {
        val contact = parseHeader(sipMessage, "Contact") ?: parseHeader(sipMessage, "m") ?: return null
        val angleMatch = ANGLE_URI_REGEX.find(contact)
        return angleMatch?.groupValues?.get(1) ?: contact.substringBefore(";").trim().takeIf {
            it.startsWith("sip:", ignoreCase = true) ||
                it.startsWith("sips:", ignoreCase = true) ||
                it.startsWith("tel:", ignoreCase = true)
        }
    }

    private fun updateLocalHintFromVia(sipMessage: String) {
        val via = parseHeader(sipMessage, "Via") ?: parseHeader(sipMessage, "v") ?: return
        val received = RECEIVED_PARAM_REGEX.find(via)?.groupValues?.get(1)
        val rport = RPORT_PARAM_REGEX.find(via)?.groupValues?.get(1)?.toIntOrNull()
        val prev = "$publicIpCache:$publicPortCache"
        if (!received.isNullOrBlank() && received != "0.0.0.0" && received != "127.0.0.1") {
            publicIpCache = received
        }
        if (rport != null && rport in 1..65535) {
            publicPortCache = rport
        }
        val curr = "$publicIpCache:$publicPortCache"
        if (curr != prev && (publicIpCache.isNotBlank() || publicPortCache > 0)) {
            trace("NAT $curr ($activeTransport)")
        }
    }

    private fun classifyFailureHint(code: Int, rawMsg: String, statusLine: String): SipCallStatusHint {
        val dialSipStatus = parseHeader(rawMsg, "DialSip-Call-Status").orEmpty().lowercase()
        val reasonHeader = parseHeader(rawMsg, "Reason").orEmpty().lowercase()
        val combined = "$statusLine $reasonHeader".lowercase()
        return when {
            dialSipStatus == "switched_off" ||
                code == 480 || code == 410 ||
                reasonHeader.contains("cause=20") ||
                combined.contains("switched off") ||
                combined.contains("absent") ||
                combined.contains("offline") ||
                combined.contains("unreachable") -> SipCallStatusHint.SWITCHED_OFF
            dialSipStatus == "busy" ||
                code == 486 || code == 600 || code == 603 ||
                reasonHeader.contains("cause=17") ||
                combined.contains("busy") -> SipCallStatusHint.BUSY
            code == 404 -> SipCallStatusHint.SWITCHED_OFF
            else -> SipCallStatusHint.NONE
        }
    }

    private fun friendlySipError(code: Int, statusLine: String, hint: SipCallStatusHint = SipCallStatusHint.NONE): String = when {
        hint == SipCallStatusHint.BUSY -> "SIP $code: Busy now"
        hint == SipCallStatusHint.SWITCHED_OFF -> "SIP $code: Currently switched off"
        code == 401 || code == 407 -> "SIP $code: Authentication failed — check username & password"
        code == 403 -> "SIP 403: Forbidden — check account balance or caller permission"
        code == 404 -> "SIP 404: Number not found or switched off"
        code == 408 -> "SIP 408: Request timeout — server or number didn't respond"
        code == 480 -> "SIP 480: Currently switched off / unavailable"
        code == 486 -> "SIP 486: Busy now"
        code == 488 -> "SIP 488: Codec mismatch — try switching PCMU / PCMA"
        code == 503 -> "SIP 503: Provider service temporarily unavailable"
        code == 603 -> "SIP 603: Busy now"
        else -> "Call failed: $statusLine"
    }

    internal fun ensureToTag(toHeader: String, tag: String?): String {
        val trimmed = toHeader.trim()
        if (tag.isNullOrBlank() || TAG_WORD_REGEX.containsMatchIn(trimmed)) {
            return trimmed
        }
        val wrapped = if (trimmed.contains("<")) {
            trimmed
        } else {
            val semiIdx = trimmed.indexOf(';')
            if (semiIdx >= 0) {
                "<${trimmed.substring(0, semiIdx).trim()}>${trimmed.substring(semiIdx)}"
            } else {
                "<$trimmed>"
            }
        }
        return "$wrapped;tag=$tag"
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
            if (qop == "auth") append(", qop=auth, nc=$nc, cnonce=\"$cnonce\"")
            if (!opaque.isNullOrEmpty()) append(", opaque=\"$opaque\"")
        }
    }

    private fun parseDigestParams(challenge: String): Map<String, String> {
        val clean = challenge.removePrefix("Digest ").trim()
        return DIGEST_PARAM_REGEX.findAll(clean).associate { match ->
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

    private fun extractHeaderValueIfMatches(line: String, name: String): String? {
        val start = line.indexOfFirst { !it.isWhitespace() }
        if (start < 0) return null
        val nameLen = name.length
        if (start + nameLen >= line.length) return null
        if (!line.regionMatches(start, name, 0, nameLen, ignoreCase = true)) return null
        var idx = start + nameLen
        while (idx < line.length && line[idx].isWhitespace()) idx++
        if (idx >= line.length || line[idx] != ':') return null
        return line.substring(idx + 1).trim()
    }

    private fun parseHeader(msg: String, name: String): String? {
        for (line in msg.lineSequence()) {
            if (line.isEmpty()) break
            extractHeaderValueIfMatches(line, name)?.let { return it }
        }
        return null
    }

    private fun parseAllHeaders(msg: String, name: String): List<String> {
        var result: MutableList<String>? = null
        for (line in msg.lineSequence()) {
            if (line.isEmpty()) break
            val value = extractHeaderValueIfMatches(line, name)
            if (!value.isNullOrEmpty()) {
                if (result == null) result = ArrayList(2)
                result.add(value)
            }
        }
        return result ?: emptyList()
    }

    private fun parseTag(headerValue: String?): String {
        if (headerValue == null) return ""
        return TAG_PARAM_REGEX.find(headerValue)?.groupValues?.get(1).orEmpty()
    }

    private fun parseViaBranch(viaHeader: String?): String {
        if (viaHeader == null) return ""
        val topLine = viaHeader.lineSequence().firstOrNull().orEmpty()
        return BRANCH_PARAM_REGEX.find(topLine)?.groupValues?.get(1).orEmpty().trim().lowercase()
    }

    private fun parseStatusCode(msg: String): Int {
        val firstLine = msg.lineSequence().firstOrNull().orEmpty()
        val firstSpace = firstLine.indexOf(' ')
        if (firstSpace < 0) return 0
        val secondSpace = firstLine.indexOf(' ', firstSpace + 1)
        val token = if (secondSpace >= 0) firstLine.substring(firstSpace + 1, secondSpace) else firstLine.substring(firstSpace + 1)
        return token.toIntOrNull() ?: 0
    }

    private fun parseStatusLine(msg: String): String {
        return msg.lineSequence().firstOrNull().orEmpty().removePrefix("SIP/2.0 ").trim()
    }

    private fun parseHeaderUri(headerValue: String?): String? {
        if (headerValue == null) return null
        val angleMatch = ANGLE_URI_REGEX.find(headerValue)
        return angleMatch?.groupValues?.get(1) ?: headerValue.substringBefore(";").trim().takeIf {
            it.startsWith("sip:", ignoreCase = true) ||
                it.startsWith("sips:", ignoreCase = true) ||
                it.startsWith("tel:", ignoreCase = true)
        }
    }

    private fun closeSocketsOnly() {
        readerJob?.cancel()
        readerJob = null
        publicIpCache = ""
        publicPortCache = 0
        synchronized(tcpPendingBuffer) { tcpPendingBuffer.reset() }
        runCatching { udpSocket?.close() }
        udpSocket = null
        runCatching { tcpInput?.close() }
        tcpInput = null
        runCatching { tcpSocket?.close() }
        tcpSocket = null
    }

    fun close() {
        lastRegisteredAccountId = null
        needsReconnect.set(false)
        resetRegistrationIdentity()
        responseQueues.clear()
        responseSignals.values.forEach { runCatching { it.close() } }
        responseSignals.clear()
        incomingRequestQueue.clear()
        activeIncomingToTags.clear()
        activeIncomingInvites.clear()
        activeIncomingBranches.clear()
        recentIncomingInvites.clear()
        cancelledCallIds.clear()
        cancelledTxs.clear()
        cancelledOutgoingDialogs.clear()
        closeSocketsOnly()
    }
}
