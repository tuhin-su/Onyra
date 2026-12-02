package io.github.tuhinsu.corecommunication.data.repository

import io.github.tuhinsu.corecommunication.data.db.dao.OnionServiceDao
import io.github.tuhinsu.corecommunication.data.db.dao.PeerDao
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PeerRepository @Inject constructor(
    private val peerDao: PeerDao,
    private val onionServiceDao: OnionServiceDao
) {
    fun observeTrustedPeers(): Flow<List<PeerEntity>> = peerDao.observeByStatus(TrustedStatus.TRUSTED)
    fun observeAllPeers(): Flow<List<PeerEntity>> = peerDao.observeAll()
    fun observePeer(peerId: String): Flow<PeerEntity?> = peerDao.observeById(peerId)
    fun observeOnionServices(peerId: String): Flow<List<OnionServiceEntity>> = onionServiceDao.observeForPeer(peerId)

    suspend fun getPeer(peerId: String): PeerEntity? = peerDao.getById(peerId)
    suspend fun getPeerByPublicKey(publicKeyBase64: String): PeerEntity? = peerDao.getByPublicKey(publicKeyBase64)
    suspend fun updateIdentityAndOnion(
        peerId: String,
        publicKey: String,
        fingerprint: String,
        onionAddress: String,
        version: Int,
        timestamp: Long
    ) = peerDao.updateIdentityAndOnion(peerId, publicKey, fingerprint, onionAddress, version, timestamp)
    suspend fun getAllTrusted(): List<PeerEntity> = peerDao.getAllTrusted()
    suspend fun upsertPeer(peer: PeerEntity) = peerDao.upsert(peer)
    suspend fun updateLastSeen(peerId: String, timestamp: Long) = peerDao.updateLastSeen(peerId, timestamp)

    suspend fun updatePeerOnion(peerId: String, newOnion: String, newVersion: Int, timestamp: Long) {
        peerDao.updateOnionAddress(peerId, newOnion, newVersion, timestamp)
    }

    suspend fun updateTrustedStatus(peerId: String, status: TrustedStatus) = peerDao.updateStatus(peerId, status)

    suspend fun updateContactDetails(peerId: String, displayName: String, onionAddress: String) =
        peerDao.updateContactDetails(peerId, displayName, onionAddress)

    suspend fun updateFullContact(
        peerId: String,
        displayName: String,
        onionAddress: String,
        publicKey: String,
        fingerprint: String,
        version: Int,
        timestamp: Long
    ) = peerDao.updateFullContact(peerId, displayName, onionAddress, publicKey, fingerprint, version, timestamp)

    suspend fun deletePeer(peerId: String) = peerDao.deleteById(peerId)

    suspend fun getActiveLocalOnionService(peerId: String): OnionServiceEntity? =
        onionServiceDao.getActiveForPeer(peerId)

    suspend fun getAllActiveLocalOnionServices(): List<OnionServiceEntity> =
        onionServiceDao.getAllActive()

    suspend fun upsertOnionService(service: OnionServiceEntity) = onionServiceDao.upsert(service)

    suspend fun retireOnionService(serviceId: String, retiredAt: Long) =
        onionServiceDao.updateStatus(serviceId, OnionServiceStatus.RETIRED, retiredAt)
}
