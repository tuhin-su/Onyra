package io.github.tuhinsu.corecommunication.data.repository

import io.github.tuhinsu.corecommunication.data.db.dao.KeyVersionDao
import io.github.tuhinsu.corecommunication.data.db.entity.KeyStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KeyRepository @Inject constructor(
    private val keyVersionDao: KeyVersionDao
) {
    fun observeForPeer(peerId: String): Flow<List<KeyVersionEntity>> = keyVersionDao.observeForPeer(peerId)
    fun observeRevoked(): Flow<List<KeyVersionEntity>> = keyVersionDao.observeRevoked()
    suspend fun getActiveForPeer(peerId: String): KeyVersionEntity? = keyVersionDao.getActiveForPeer(peerId)
    suspend fun upsert(keyVersion: KeyVersionEntity) = keyVersionDao.upsert(keyVersion)
    suspend fun revokeVersion(peerId: String, version: Int, revokedAt: Long) =
        keyVersionDao.markRevoked(peerId, version, KeyStatus.REVOKED, revokedAt)
}
