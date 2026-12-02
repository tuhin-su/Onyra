package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "onion_services",
    foreignKeys = [
        ForeignKey(
            entity = PeerEntity::class,
            parentColumns = ["peerId"],
            childColumns = ["peerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("peerId"), Index(value = ["onionAddress"], unique = true)]
)
data class OnionServiceEntity(
    @PrimaryKey val serviceId: String,
    val peerId: String,
    val onionAddress: String,
    val serviceKeyVersion: Int,
    val status: OnionServiceStatus,
    val createdAt: Long,
    val retiredAt: Long? = null
)
