package io.github.tuhinsu.corecommunication.data.repository

import io.github.tuhinsu.corecommunication.data.db.dao.RotationDao
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RotationRepository @Inject constructor(
    private val rotationDao: RotationDao
) {
    fun observeForPeer(peerId: String): Flow<List<RotationEntity>> = rotationDao.observeForPeer(peerId)
    fun observePendingApprovals(): Flow<List<RotationEntity>> = rotationDao.observePendingApprovals()
    fun observePendingOutbound(): Flow<List<RotationEntity>> = rotationDao.observePendingOutbound()
    suspend fun getPendingOutboundForPeer(peerId: String): List<RotationEntity> =
        rotationDao.getPendingOutboundForPeer(peerId)
    suspend fun getById(rotationId: String): RotationEntity? = rotationDao.getById(rotationId)
    suspend fun getByPeerAndVersion(peerId: String, newVersion: Int): RotationEntity? =
        rotationDao.getByPeerAndVersion(peerId, newVersion)
    suspend fun getMaxVersionForPeer(peerId: String): Int? =
        rotationDao.getMaxVersionForPeer(peerId)
    suspend fun upsert(rotation: RotationEntity) = rotationDao.upsert(rotation)
    suspend fun updateApproval(rotationId: String, status: ApprovalStatus, approvedAt: Long?) =
        rotationDao.updateApproval(rotationId, status, approvedAt)
}
