package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "rotations",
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
data class RotationEntity(
    @PrimaryKey val rotationId: String,
    val peerId: String,
    val oldServiceVersion: Int,
    val newServiceVersion: Int,
    val oldOnionAddress: String,
    val newOnionAddress: String,
    val transitionSignature: String,
    val approvalStatus: ApprovalStatus,
    val requestedAt: Long,
    val approvedAt: Long? = null,
    val newIdentityPublicKey: String? = null,
    val serializedPayload: String? = null
)
