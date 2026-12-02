package io.github.tuhinsu.onyra.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.tuhinsu.onyra.data.db.entity.MessageEntity
import io.github.tuhinsu.onyra.data.db.entity.MessageStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE peerId = :peerId ORDER BY timestamp ASC")
    fun observeForPeer(peerId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE peerId = :peerId AND isOutgoing = 1 AND status IN (:statuses) ORDER BY timestamp ASC")
    suspend fun getPendingForPeer(
        peerId: String,
        statuses: List<MessageStatus> = listOf(MessageStatus.QUEUED, MessageStatus.SENDING)
    ): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: MessageStatus)

    @Query("DELETE FROM messages WHERE peerId = :peerId")
    suspend fun deleteForPeer(peerId: String)
}
