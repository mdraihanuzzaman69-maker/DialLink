package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SipRegistrationStatus {
    UNREGISTERED,
    REGISTERING,
    REGISTERED,
    AUTH_FAILED,
    ERROR
}

@Entity(tableName = "sip_accounts")
data class SipAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val username: String,
    val domain: String,
    val port: Int = 5060,
    val password: String,
    val transport: String = "UDP",
    val preferredCodec: String = "PCMU",
    val balance: Double = 0.0,
    val ratePerMinute: Double = 0.30,
    val currencySymbol: String = "৳",
    val isActive: Boolean = false,
    val registrationStatus: String = SipRegistrationStatus.UNREGISTERED.name,
    val lastStatusMessage: String = "Not registered yet",
    val lastLatencyMs: Long? = null,
    val lastRegisteredAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val sipUri: String
        get() = "$username@$domain:$port"

    val estimatedMinutes: Double
        get() = if (ratePerMinute > 0.0 && balance > 0.0) balance / ratePerMinute else 0.0

    val statusEnum: SipRegistrationStatus
        get() = runCatching { SipRegistrationStatus.valueOf(registrationStatus) }
            .getOrDefault(SipRegistrationStatus.UNREGISTERED)
}

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED
}

enum class CallTransportType {
    SIP,
    SIM
}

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
        get() = runCatching { CallDirection.valueOf(direction) }.getOrDefault(CallDirection.OUTGOING)

    val callTypeEnum: CallTransportType
        get() = runCatching { CallTransportType.valueOf(callType) }.getOrDefault(CallTransportType.SIP)
}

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
