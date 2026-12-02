package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val identityPublicKey: String,
    val identityFingerprint: String,
    val currentOnionAddress: String,
    val serviceKeyVersion: Int,
    val createdAt: Long,
    val lastSeen: Long,
    val trustedStatus: TrustedStatus,
    val wireGuardPublicKey: String? = null,
    val wireGuardVirtualIp: String? = null,
    val wireGuardOptIn: Boolean = false
)
