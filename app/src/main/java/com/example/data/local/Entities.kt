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
        get() = derivePortalUrlFromDomain(domain = domain, label = label)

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
    val cleanDomain = domain.trim()
    if (label.contains("bangla call", ignoreCase = true) || cleanDomain == "103.170.231.10") {
        return "https://amarip.net"
    }
    if (cleanDomain.isBlank()) return ""
    val normalized = normalizePortalUrl(cleanDomain)
    if (normalized.isBlank()) return ""
    val host = extractPortalHost(normalized)
    if (host.isBlank() || isPrivateOrLoopbackHost(host)) return ""
    return "https://$host"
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
