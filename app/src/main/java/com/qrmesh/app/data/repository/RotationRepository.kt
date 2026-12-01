package com.qrmesh.app.data.repository

import com.qrmesh.app.data.db.dao.RotationDao
import com.qrmesh.app.data.db.entity.ApprovalStatus
import com.qrmesh.app.data.db.entity.RotationEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RotationRepository @Inject constructor(
    private val rotationDao: RotationDao
) {
    fun observeForPeer(peerId: String): Flow<List<RotationEntity>> = rotationDao.observeForPeer(peerId)
    fun observePendingApprovals(): Flow<List<RotationEntity>> = rotationDao.observePendingApprovals()
    suspend fun getById(rotationId: String): RotationEntity? = rotationDao.getById(rotationId)
    suspend fun getByPeerAndVersion(peerId: String, newVersion: Int): RotationEntity? =
        rotationDao.getByPeerAndVersion(peerId, newVersion)
    suspend fun upsert(rotation: RotationEntity) = rotationDao.upsert(rotation)
    suspend fun updateApproval(rotationId: String, status: ApprovalStatus, approvedAt: Long?) =
        rotationDao.updateApproval(rotationId, status, approvedAt)
}
