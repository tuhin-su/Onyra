package io.github.tuhinsu.corecommunication.data.repository

import io.github.tuhinsu.corecommunication.data.db.dao.MessageDao
import io.github.tuhinsu.corecommunication.data.db.entity.MessageEntity
import io.github.tuhinsu.corecommunication.data.db.entity.MessageStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepository @Inject constructor(
    private val dao: MessageDao
) {
    fun observeAll(): Flow<List<MessageEntity>> = dao.observeAll()

    fun observeForPeer(peerId: String): Flow<List<MessageEntity>> = dao.observeForPeer(peerId)

    suspend fun getById(id: String): MessageEntity? = dao.getById(id)

    suspend fun getPendingForPeer(peerId: String): List<MessageEntity> =
        dao.getPendingForPeer(peerId)

    suspend fun getPeersWithPendingMessages(): List<String> =
        dao.getPeersWithPendingMessages()

    fun observeQueuedCount(): Flow<Int> = dao.observeQueuedCount()

    suspend fun recoverStuckSending() = dao.recoverStuckSending()

    suspend fun insertIfAbsent(message: MessageEntity): Boolean =
        dao.insertIgnore(message) != -1L

    suspend fun upsert(message: MessageEntity) = dao.upsert(message)

    suspend fun updateStatus(id: String, status: MessageStatus) =
        dao.updateStatus(id, status)

    suspend fun deleteForPeer(peerId: String) = dao.deleteForPeer(peerId)
}
