package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.net.URI
import java.util.Locale

enum class SipRegistrationStatus {
    UNREGISTERED,
    REGISTERING,
    REGISTERED,
    AUTH_FAILED,
    ERROR
}

@Immutable
@Entity(tableName = "sip_accounts")
data class SipAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val username: String,
    val domain: String,
    val port: Int = 5060,
    val password: String,
    val transport: String = "AUTO",
    val preferredCodec: String = "AUTO",
    val balance: Double = 0.0,
    val ratePerMinute: Double = 0.30,
    val currencySymbol: String = "৳",
    val isActive: Boolean = false,
    val registrationStatus: String = SipRegistrationStatus.UNREGISTERED.name,
    val lastStatusMessage: String = "Not registered yet",
    val lastLatencyMs: Long? = null,
    val lastRegisteredAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val portalUrl: String = ""
) {
    val sipUri: String
        get() = "$username@$domain:$port"

    val estimatedMinutes: Double
        get() = if (ratePerMinute > 0.0 && balance > 0.0) balance / ratePerMinute else 0.0

    val statusEnum: SipRegistrationStatus
        get() = when (registrationStatus) {
            "REGISTERED" -> SipRegistrationStatus.REGISTERED
            "REGISTERING" -> SipRegistrationStatus.REGISTERING
            "AUTH_FAILED" -> SipRegistrationStatus.AUTH_FAILED
            "ERROR" -> SipRegistrationStatus.ERROR
            else -> SipRegistrationStatus.UNREGISTERED
        }

    val effectivePortalUrl: String
        get() = normalizePortalUrl(portalUrl).ifBlank {
            derivePortalUrlFromDomain(domain = domain, label = label)
        }

    val portalHost: String
        get() = extractPortalHost(effectivePortalUrl)

    val rechargeUrl: String
        get() {
            val base = effectivePortalUrl
            if (base.isBlank()) return ""
            return if (portalHost.equals("amarip.net", ignoreCase = true)) {
                "https://amarip.net/#recharge"
            } else {
                base
            }
        }
}

data class ParsedSipUri(
    val username: String?,
    val domain: String,
    val port: Int?
)

/**
 * Parses pasted SIP/SIPS URIs or host:port strings into clean username, domain, and optional port.
 * Examples:
 * - "sip:1001@sip.example.com:5080;transport=tcp" -> ("1001", "sip.example.com", 5080)
 * - "1001@sip.example.com" -> ("1001", "sip.example.com", null)
 * - "103.170.231.10:5060" -> (null, "103.170.231.10", 5060)
 */
fun parseSipUriInput(raw: String): ParsedSipUri? {
    var s = raw.trim().trim('<', '>', '"', '\'')
    if (s.isBlank()) return null

    // Strip leading sip:/sips:/http:///https:// schemes
    s = s.replace(Regex("^(?:https?://|sips?:)", RegexOption.IGNORE_CASE), "")
    // Strip SIP URI params (;transport=...), query (?...), and path (/...)
    s = s.substringBefore(';').substringBefore('?').substringBefore('/').trim()
    if (s.isBlank()) return null

    val atIdx = s.lastIndexOf('@')
    val userPart = if (atIdx > 0) s.substring(0, atIdx).trim().ifBlank { null } else null
    val hostPortPart = if (atIdx >= 0) s.substring(atIdx + 1).trim() else s
    if (hostPortPart.isBlank()) return null

    // Support IPv6 [host]:port as well as host:port
    val domain: String
    val port: Int?
    if (hostPortPart.startsWith("[")) {
        val closeIdx = hostPortPart.indexOf(']')
        if (closeIdx <= 1) return null
        domain = hostPortPart.substring(1, closeIdx)
        val remainder = hostPortPart.substring(closeIdx + 1)
        port = if (remainder.startsWith(":")) remainder.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } else null
    } else {
        val colonIdx = hostPortPart.lastIndexOf(':')
        if (colonIdx > 0 && hostPortPart.indexOf(':') == colonIdx) {
            val maybePort = hostPortPart.substring(colonIdx + 1).toIntOrNull()
            if (maybePort != null && maybePort in 1..65535) {
                domain = hostPortPart.substring(0, colonIdx).trim()
                port = maybePort
            } else {
                domain = hostPortPart.substring(0, colonIdx).trim()
                port = null
            }
        } else {
            domain = hostPortPart
            port = null
        }
    }
    if (domain.isBlank()) return null
    return ParsedSipUri(username = userPart, domain = domain, port = port)
}

fun formatVoipRate(rate: Double, currencySymbol: String, verbose: Boolean = false): String {
    if (rate <= 0.0) return if (verbose) "Auto rate • Tap Sync" else "Auto rate"
    if (currencySymbol == "৳" && rate < 1.0) {
        val poisha = rate * 100.0
        val rounded = kotlin.math.round(poisha)
        val numStr = if (kotlin.math.abs(poisha - rounded) < 0.05) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", poisha).trimEnd('0').trimEnd('.')
        }
        return if (verbose) "$numStr poisha/min" else "${numStr}p/min"
    }
    val rawFormatted = if (rate < 0.1) {
        String.format(Locale.US, "%.4f", rate).trimEnd('0').trimEnd('.')
    } else {
        val fourDec = String.format(Locale.US, "%.4f", rate).trimEnd('0').trimEnd('.')
        val parts = fourDec.split('.')
        if (parts.size == 1) "$fourDec.00" else if (parts[1].length == 1) "${fourDec}0" else fourDec
    }
    return "$currencySymbol$rawFormatted/min"
}

private fun isPrivateOrLoopbackHost(host: String): Boolean {
    val h = host.trim().lowercase(Locale.US)
    if (h.isBlank() || h == "localhost" || h.startsWith("127.") || h.startsWith("0.")) return true
    if (h.startsWith("10.") || h.startsWith("192.168.")) return true
    val parts = h.split(".")
    if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
        val first = parts[0].toInt()
        val second = parts[1].toInt()
        if (first == 172 && second in 16..31) return true
    }
    return false
}

fun derivePortalUrlFromDomain(domain: String, label: String = ""): String {
    val parsedHost = parseSipUriInput(domain)?.domain ?: domain.trim()
    val cleanDomain = parsedHost.trim().lowercase(Locale.US)
    val cleanLabel = label.trim().lowercase(Locale.US)
    if (
        cleanLabel.contains("amarip") ||
        cleanLabel.contains("amar ip") ||
        cleanLabel.contains("bangla call") ||
        cleanDomain == "103.170.231.10" ||
        cleanDomain.contains("amarip")
    ) {
        return "https://amarip.net"
    }
    if (
        cleanLabel.contains("icctalk") ||
        cleanLabel.contains("icc talk") ||
        cleanDomain.contains("icctalk") ||
        cleanDomain.endsWith("icc.com.bd") ||
        cleanDomain.endsWith("iccbd.com")
    ) {
        return "https://icctalk.com/ICC/"
    }
    if (cleanDomain.isBlank()) return ""
    val normalized = normalizePortalUrl(cleanDomain)
    if (normalized.isBlank()) return ""
    val host = extractPortalHost(normalized)
    if (host.isBlank() || isPrivateOrLoopbackHost(host)) return ""
    return "https://$host"
}

fun detectProviderDisplayName(domain: String, label: String = "", portalUrl: String = ""): String? {
    val combined = "${label.trim()} ${domain.trim()} ${portalUrl.trim()}".lowercase(Locale.US)
    return when {
        combined.contains("amarip") || combined.contains("amar ip") || combined.contains("103.170.231.10") -> "AmarIP"
        combined.contains("bangla call") -> "AmarIP"
        combined.contains("icctalk") || combined.contains("icc talk") || combined.contains("icc.com.bd") || combined.contains("iccbd.com") -> "ICC Talk"
        else -> null
    }
}

fun normalizePortalUrl(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isBlank()) return ""
    val withScheme = if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
    return runCatching {
        val uri = URI(withScheme)
        val host = uri.host
        if (host.isNullOrBlank()) "" else withScheme.trimEnd('/')
    }.getOrDefault("")
}

fun extractPortalHost(rawUrl: String): String {
    val normalized = normalizePortalUrl(rawUrl)
    if (normalized.isBlank()) return ""
    return runCatching {
        URI(normalized).host
            ?.removePrefix("www.")
            ?.lowercase(Locale.US)
            .orEmpty()
    }.getOrDefault("")
}

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    BLOCKED
}

enum class CallTransportType {
    SIP,
    SIM
}

@Immutable
@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val phoneNumber: String,
    val direction: String = CallDirection.OUTGOING.name,
    val callType: String = CallTransportType.SIP.name,
    val timestamp: Long = System.currentTimeMillis(),
    val durationSeconds: Int = 0,
    val accountId: Long? = null,
    val accountLabel: String = "",
    val codecUsed: String = "PCMU (G.711u)",
    val cost: Double = 0.0,
    val currencySymbol: String = "৳",
    val recordingPath: String? = null
) {
    val directionEnum: CallDirection
        get() = when (direction) {
            "INCOMING" -> CallDirection.INCOMING
            "MISSED" -> CallDirection.MISSED
            "BLOCKED" -> CallDirection.BLOCKED
            else -> CallDirection.OUTGOING
        }

    val callTypeEnum: CallTransportType
        get() = if (callType == "SIM") CallTransportType.SIM else CallTransportType.SIP
}

@Immutable
@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val phoneNumber: String,
    val normalizedNumber: String,
    val isFavorite: Boolean = false,
    val isFromDevice: Boolean = false,
    val callCount: Int = 0,
    val lastCalledAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)
