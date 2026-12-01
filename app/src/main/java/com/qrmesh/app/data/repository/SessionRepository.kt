package com.qrmesh.app.data.repository

import com.qrmesh.app.data.db.dao.SessionDao
import com.qrmesh.app.data.db.entity.ConnectionStatus
import com.qrmesh.app.data.db.entity.SessionEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRepository @Inject constructor(
    private val sessionDao: SessionDao
) {
    fun observeAll(): Flow<List<SessionEntity>> = sessionDao.observeAll()
    suspend fun getLatestForPeer(peerId: String): SessionEntity? = sessionDao.getLatestForPeer(peerId)
    suspend fun upsert(session: SessionEntity) = sessionDao.upsert(session)
    suspend fun updateStatus(sessionId: String, status: ConnectionStatus, lastActivity: Long) =
        sessionDao.updateStatus(sessionId, status, lastActivity)
    suspend fun pruneExpired(now: Long) = sessionDao.deleteExpired(now)
}
