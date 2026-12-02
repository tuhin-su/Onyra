package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.model.IdentityUpdatePayload
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles strictly manual, contact-specific Tor onion identity rotation.
 * NEVER auto-rotates on timers, startup, or session creation.
 */
@Singleton
class RotationManager @Inject constructor(
    private val identityManager: IdentityManager,
    private val onionServiceManager: OnionServiceManager,
    private val connectionManager: ConnectionManager,
    private val peerRepository: PeerRepository,
    private val rotationRepository: RotationRepository
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Manually initiates onion identity rotation for a single selected contact.
     * Unrelated contacts and the permanent device identity remain untouched.
     */
    suspend fun rotateForContact(peerId: String): RotationEntity {
        val peer = peerRepository.getPeer(peerId)
            ?: error("Cannot rotate unknown peer: $peerId")

        val localIdentity = identityManager.getOrCreateIdentity()
        val currentLocalSvc = peerRepository.getActiveLocalOnionService(peerId)
        val oldVersion = currentLocalSvc?.serviceKeyVersion ?: 1
        val newVersion = oldVersion + 1
        val oldOnion = currentLocalSvc?.onionAddress ?: peer.currentOnionAddress

        // Provision a brand-new per-contact Tor v3 onion service
        val newService = onionServiceManager.createPeerOnionService(peerId, newVersion)
        val now = System.currentTimeMillis()
        val unsigned = IdentityUpdatePayload(
            deviceId = localIdentity.deviceId,
            identityPublicKey = localIdentity.publicKeyBase64,
            oldOnionAddress = oldOnion,
            newOnionAddress = newService.onionAddress,
            oldServiceKeyVersion = oldVersion,
            newServiceKeyVersion = newVersion,
            nonce = IdentityCrypto.randomNonceBase64(),
            timestamp = now,
            transitionSignature = ""
        )
        val sig = identityManager.signWithDeviceIdentity(unsigned.canonicalTransitionBytes())
        val signed = unsigned.copy(transitionSignature = IdentityCrypto.encodeBase64(sig))
        val encoded = json.encodeToString(signed).toByteArray(Charsets.UTF_8)

        val rotation = RotationEntity(
            rotationId = UUID.randomUUID().toString(),
            peerId = peerId,
            oldServiceVersion = oldVersion,
            newServiceVersion = newVersion,
            oldOnionAddress = oldOnion,
            newOnionAddress = newService.onionAddress,
            transitionSignature = signed.transitionSignature,
            approvalStatus = ApprovalStatus.PENDING_OUTBOUND,
            requestedAt = now
        )
        rotationRepository.upsert(rotation)

        // Deliver over active authenticated session if connected; otherwise stays queued for reconnect.
        connectionManager.sendData(peerId, encoded, FrameType.IDENTITY_UPDATE)
        return rotation
    }
}
