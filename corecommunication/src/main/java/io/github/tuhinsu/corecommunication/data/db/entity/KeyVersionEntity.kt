package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stores public key metadata and revocation history only.
 * Raw private keys or plaintext session secrets are NEVER persisted here.
 */
@Entity(
    tableName = "key_versions",
    foreignKeys = [
        ForeignKey(
            entity = PeerEntity::class,
            parentColumns = ["peerId"],
            childColumns = ["peerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("peerId")]
)
data class KeyVersionEntity(
    @PrimaryKey val keyId: String,
    val peerId: String,
    val keyType: KeyType,
    val publicKey: String,
    val fingerprint: String,
    val version: Int,
    val status: KeyStatus,
    val createdAt: Long,
    val revokedAt: Long? = null
)
