package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sessions",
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
data class SessionEntity(
    @PrimaryKey val sessionId: String,
    val peerId: String,
    val connectionStatus: ConnectionStatus,
    val createdAt: Long,
    val lastActivity: Long,
    val expiresAt: Long
)
