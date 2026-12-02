package io.github.tuhinsu.corecommunication.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.tuhinsu.corecommunication.data.db.entity.KeyStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface KeyVersionDao {
    @Query("SELECT * FROM key_versions WHERE peerId = :peerId ORDER BY version DESC")
    fun observeForPeer(peerId: String): Flow<List<KeyVersionEntity>>

    @Query("SELECT * FROM key_versions WHERE status = 'REVOKED' ORDER BY revokedAt DESC")
    fun observeRevoked(): Flow<List<KeyVersionEntity>>

    @Query("SELECT * FROM key_versions WHERE peerId = :peerId AND status = 'ACTIVE' LIMIT 1")
    suspend fun getActiveForPeer(peerId: String): KeyVersionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(keyVersion: KeyVersionEntity)

    @Query("UPDATE key_versions SET status = :status, revokedAt = :revokedAt WHERE peerId = :peerId AND version = :version")
    suspend fun markRevoked(peerId: String, version: Int, status: KeyStatus = KeyStatus.REVOKED, revokedAt: Long)
}
