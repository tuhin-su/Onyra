package io.github.tuhinsu.onyra.core.tor

import io.github.tuhinsu.onyra.core.crypto.KeystoreManager
import io.github.tuhinsu.onyra.core.security.AuditLogger
import io.github.tuhinsu.onyra.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.onyra.data.db.entity.OnionServiceStatus
import io.github.tuhinsu.onyra.data.repository.PeerRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provisions and retires Tor v3 onion services using private UDS forwarding.
 * Each contact receives an isolated onion service so contacts cannot correlate one another.
 */
@Singleton
class OnionServiceManager @Inject constructor(
    private val controlClient: TorControlClient,
    private val storageLayout: TorStorageLayout,
    private val keystoreManager: KeystoreManager,
    private val peerRepository: PeerRepository
) {
    /**
     * Creates an ephemeral v3 onion service strictly for QR pairing.
     */
    suspend fun createEphemeralPairingService(): OnionCreationResult {
        val result = controlClient.addOnion(
            privateKeySpec = "NEW:ED25519-V3",
            virtualPort = VIRTUAL_PORT,
            targetUnixSocketPath = storageLayout.inboundSocketFile.absolutePath
        )
        AuditLogger.i("OnionService", "Created ephemeral pairing service: ${AuditLogger.redactOnion(result.onionAddress)}")
        return result
    }

    /**
     * Creates a dedicated, persisted v3 onion service for a specific peerId.
     * The ED25519-V3 private key blob is wrapped with Android Keystore before saving.
     */
    suspend fun createPeerOnionService(peerId: String, version: Int): OnionServiceEntity {
        val result = controlClient.addOnion(
            privateKeySpec = "NEW:ED25519-V3",
            virtualPort = VIRTUAL_PORT,
            targetUnixSocketPath = storageLayout.inboundSocketFile.absolutePath
        )
        val keyAlias = onionKeyAlias(peerId, version)
        result.privateKeyBlob?.let { blob ->
            val bytes = blob.toByteArray(Charsets.UTF_8)
            try {
                keystoreManager.saveWrappedSecret(keyAlias, bytes)
            } finally {
                KeystoreManager.zeroize(bytes)
            }
        }
        val entity = OnionServiceEntity(
            serviceId = result.serviceId,
            peerId = peerId,
            onionAddress = result.onionAddress,
            serviceKeyVersion = version,
            status = OnionServiceStatus.ACTIVE,
            createdAt = System.currentTimeMillis()
        )
        peerRepository.upsertOnionService(entity)
        return entity
    }

    /**
     * Restores all active per-contact onion services after Tor restart.
     */
    suspend fun restoreActiveServices() {
        val active = peerRepository.getAllActiveLocalOnionServices()
        for (svc in active) {
            val keyAlias = onionKeyAlias(svc.peerId, svc.serviceKeyVersion)
            val keyBytes = keystoreManager.loadWrappedSecret(keyAlias) ?: continue
            val keySpec = try {
                String(keyBytes, Charsets.UTF_8)
            } finally {
                KeystoreManager.zeroize(keyBytes)
            }
            runCatching {
                controlClient.addOnion(
                    privateKeySpec = keySpec,
                    virtualPort = VIRTUAL_PORT,
                    targetUnixSocketPath = storageLayout.inboundSocketFile.absolutePath
                )
            }.onFailure {
                AuditLogger.w("OnionService", "Failed to restore onion service for peer", it)
            }
        }
    }

    suspend fun retireOnionService(serviceId: String, peerId: String, version: Int) {
        runCatching { controlClient.delOnion(serviceId) }
        peerRepository.retireOnionService(serviceId, System.currentTimeMillis())
        keystoreManager.deleteSecret(onionKeyAlias(peerId, version))
    }

    private fun onionKeyAlias(peerId: String, version: Int): String = "onion_v3_${peerId}_v$version"

    companion object {
        const val VIRTUAL_PORT = 9000
    }
}
