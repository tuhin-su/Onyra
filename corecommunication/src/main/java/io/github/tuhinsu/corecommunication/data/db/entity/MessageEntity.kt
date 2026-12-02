package io.github.tuhinsu.corecommunication.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["peerId"]),
        Index(value = ["peerId", "timestamp"])
    ]
)
data class MessageEntity(
    @PrimaryKey
    val id: String,
    val peerId: String,
    val text: String,
    val isOutgoing: Boolean,
    val status: MessageStatus,
    val timestamp: Long
)
