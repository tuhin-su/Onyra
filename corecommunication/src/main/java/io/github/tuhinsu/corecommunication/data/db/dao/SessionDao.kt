package io.github.tuhinsu.corecommunication.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.tuhinsu.corecommunication.data.db.entity.ConnectionStatus
import io.github.tuhinsu.corecommunication.data.db.entity.SessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY lastActivity DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE peerId = :peerId ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestForPeer(peerId: String): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Query("UPDATE sessions SET connectionStatus = :status, lastActivity = :lastActivity WHERE sessionId = :sessionId")
    suspend fun updateStatus(sessionId: String, status: ConnectionStatus, lastActivity: Long)

    @Query("DELETE FROM sessions WHERE expiresAt < :now")
    suspend fun deleteExpired(now: Long)
}
