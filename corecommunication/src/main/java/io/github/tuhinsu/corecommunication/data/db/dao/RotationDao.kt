package io.github.tuhinsu.corecommunication.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RotationDao {
    @Query("SELECT * FROM rotations WHERE peerId = :peerId ORDER BY requestedAt DESC")
    fun observeForPeer(peerId: String): Flow<List<RotationEntity>>

    @Query("SELECT * FROM rotations WHERE approvalStatus = 'PENDING_USER_APPROVAL' ORDER BY requestedAt DESC")
    fun observePendingApprovals(): Flow<List<RotationEntity>>

    @Query("SELECT * FROM rotations WHERE approvalStatus = 'PENDING_OUTBOUND' ORDER BY requestedAt DESC")
    fun observePendingOutbound(): Flow<List<RotationEntity>>

    @Query("SELECT * FROM rotations WHERE peerId = :peerId AND approvalStatus = 'PENDING_OUTBOUND' ORDER BY requestedAt ASC")
    suspend fun getPendingOutboundForPeer(peerId: String): List<RotationEntity>

    @Query("SELECT * FROM rotations WHERE rotationId = :rotationId LIMIT 1")
    suspend fun getById(rotationId: String): RotationEntity?

    @Query("SELECT * FROM rotations WHERE peerId = :peerId AND newServiceVersion = :newVersion LIMIT 1")
    suspend fun getByPeerAndVersion(peerId: String, newVersion: Int): RotationEntity?

    @Query("SELECT MAX(newServiceVersion) FROM rotations WHERE peerId = :peerId")
    suspend fun getMaxVersionForPeer(peerId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rotation: RotationEntity)

    @Query("UPDATE rotations SET approvalStatus = :status, approvedAt = :approvedAt WHERE rotationId = :rotationId")
    suspend fun updateApproval(rotationId: String, status: ApprovalStatus, approvedAt: Long?)
}
