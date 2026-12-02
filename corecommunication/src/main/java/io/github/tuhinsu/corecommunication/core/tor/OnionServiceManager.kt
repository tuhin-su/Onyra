package io.github.tuhinsu.corecommunication.core.tor

import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceStatus
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provisions and retires Tor v3 onion services using private UDS forwarding.
 * Each contact receives an isolated onion service so contacts cannot correlate one another.
 */
@Singleton
class OnionServiceManager @Inject constructor(
    private val controlClient: TorControlClient,
    private val inboundServer: UdsInboundServer,
    private val keystoreManager: KeystoreManager,
    private val peerRepository: PeerRepository
) {
    private val _pairingDescriptorStatus = MutableStateFlow("Idle")
    val pairingDescriptorStatus: StateFlow<String> = _pairingDescriptorStatus.asStateFlow()

    /**
     * Creates an ephemeral v3 onion service strictly for QR pairing.
     */
    suspend fun createEphemeralPairingService(): OnionCreationResult {
        _pairingDescriptorStatus.value = "Creating ephemeral .onion…"
        val result = controlClient.addOnion(
            privateKeySpec = "NEW:ED25519-V3",
            virtualPort = VIRTUAL_PORT,
            targetEndpoint = inboundServer.torForwardTarget()
        )
        AuditLogger.tor("OnionService", "Created ${AuditLogger.redactOnion(result.onionAddress)} -> ${inboundServer.torForwardTarget()}")
        _pairingDescriptorStatus.value = "Uploading v3 descriptor to Tor HSDir…"
        val uploaded = withTimeoutOrNull(30_000L) {
            controlClient.events.firstOrNull { line ->
                line.contains("HS_DESC") &&
                    line.contains("UPLOADED") &&
                    line.contains(result.serviceId)
            }
        }
        if (uploaded != null) {
            _pairingDescriptorStatus.value = "Descriptor UPLOADED ✓ Listening on Tor"
            AuditLogger.tor("OnionService", "HS_DESC UPLOADED for ${AuditLogger.redactOnion(result.onionAddress)}")
        } else {
            _pairingDescriptorStatus.value = "Descriptor upload pending (Tor still propagating)"
            AuditLogger.security("OnionService", "HS_DESC UPLOADED not seen within 30s")
        }
        return result
    }

    /**
     * Provisions a Tor v3 onion service and wraps its private key in Keystore
     * WITHOUT touching the Room database yet (useful before PeerEntity is persisted).
     */
    suspend fun provisionRawPeerOnion(peerId: String, version: Int): OnionServiceEntity {
        val result = controlClient.addOnion(
            privateKeySpec = "NEW:ED25519-V3",
            virtualPort = VIRTUAL_PORT,
            targetEndpoint = inboundServer.torForwardTarget()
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
        return OnionServiceEntity(
            serviceId = result.serviceId,
            peerId = peerId,
            onionAddress = result.onionAddress,
            serviceKeyVersion = version,
            status = OnionServiceStatus.ACTIVE,
            createdAt = System.currentTimeMillis()
        )
    }

    /**
     * Creates a dedicated, persisted v3 onion service for an EXISTING peerId.
     * Requires PeerEntity(peerId) to already exist in Room (foreign key).
     */
    suspend fun createPeerOnionService(peerId: String, version: Int): OnionServiceEntity {
        val entity = provisionRawPeerOnion(peerId, version)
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
                    targetEndpoint = inboundServer.torForwardTarget()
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
