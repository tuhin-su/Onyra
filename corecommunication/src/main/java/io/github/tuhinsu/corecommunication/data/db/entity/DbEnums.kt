package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.TypeConverter

enum class TrustedStatus {
    PENDING_CONFIRMATION,
    TRUSTED,
    REVOKED,
    COMPROMISED
}

enum class OnionServiceStatus {
    ACTIVE,
    ROTATING,
    RETIRED,
    REVOKED
}

enum class KeyType {
    DEVICE_IDENTITY_ED25519,
    ONION_SERVICE_V3,
    WIREGUARD_STATIC
}

enum class KeyStatus {
    ACTIVE,
    RETIRED,
    REVOKED
}

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    MIGRATING,
    ERROR
}

enum class ApprovalStatus {
    PENDING_OUTBOUND,
    PENDING_USER_APPROVAL,
    APPROVED,
    REJECTED,
    FAILED
}

enum class MessageStatus {
    QUEUED,
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

class DbConverters {
    @TypeConverter fun fromTrustedStatus(v: TrustedStatus): String = v.name
    @TypeConverter fun toTrustedStatus(v: String): TrustedStatus = TrustedStatus.valueOf(v)

    @TypeConverter fun fromOnionServiceStatus(v: OnionServiceStatus): String = v.name
    @TypeConverter fun toOnionServiceStatus(v: String): OnionServiceStatus = OnionServiceStatus.valueOf(v)

    @TypeConverter fun fromKeyType(v: KeyType): String = v.name
    @TypeConverter fun toKeyType(v: String): KeyType = KeyType.valueOf(v)

    @TypeConverter fun fromKeyStatus(v: KeyStatus): String = v.name
    @TypeConverter fun toKeyStatus(v: String): KeyStatus = KeyStatus.valueOf(v)

    @TypeConverter fun fromConnectionStatus(v: ConnectionStatus): String = v.name
    @TypeConverter fun toConnectionStatus(v: String): ConnectionStatus = ConnectionStatus.valueOf(v)

    @TypeConverter fun fromApprovalStatus(v: ApprovalStatus): String = v.name
    @TypeConverter fun toApprovalStatus(v: String): ApprovalStatus = ApprovalStatus.valueOf(v)

    @TypeConverter fun fromMessageStatus(v: MessageStatus): String = v.name
    @TypeConverter fun toMessageStatus(v: String): MessageStatus = MessageStatus.valueOf(v)
}
