package com.qrmesh.app.domain

import com.qrmesh.app.core.crypto.IdentityCrypto
import com.qrmesh.app.core.protocol.FrameType
import com.qrmesh.app.core.security.AuditLogger
import com.qrmesh.app.core.security.ReplayCache
import com.qrmesh.app.core.tor.OnionServiceManager
import com.qrmesh.app.data.db.entity.ApprovalStatus
import com.qrmesh.app.data.db.entity.KeyStatus
import com.qrmesh.app.data.db.entity.KeyType
import com.qrmesh.app.data.db.entity.KeyVersionEntity
import com.qrmesh.app.data.db.entity.RotationEntity
import com.qrmesh.app.data.db.entity.TrustedStatus
import com.qrmesh.app.data.repository.KeyRepository
import com.qrmesh.app.data.repository.PeerRepository
import com.qrmesh.app.data.repository.RotationRepository
import com.qrmesh.app.domain.model.IdentityUpdatePayload
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verifies inbound identity transitions and enforces mandatory manual user approval
 * and non-destructive connection migration.
 */
@Singleton
class ApprovalManager @Inject constructor(
    private val peerRepository: PeerRepository,
    private val keyRepository: KeyRepository,
    private val rotationRepository: RotationRepository,
    private val connectionManager: ConnectionManager,
    private val onionServiceManager: OnionServiceManager,
    private val replayCache: ReplayCache
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Validates an incoming IDENTITY_UPDATE payload and queues it for manual user approval.
     * NEVER auto-trusts the new onion identity.
     */
    suspend fun handleIncomingIdentityUpdate(rawPayload: ByteArray): RotationEntity {
        val update = json.decodeFromString<IdentityUpdatePayload>(String(rawPayload, Charsets.UTF_8))

        val peer = peerRepository.getPeer(update.deviceId)
            ?: throw SecurityException("Identity update from unknown peer")
        require(peer.trustedStatus == TrustedStatus.TRUSTED) {
            "Peer is not in TRUSTED state"
        }
        require(update.identityPublicKey == peer.identityPublicKey) {
            "Permanent identity key mismatch"
        }
        require(update.newOnionAddress.endsWith(".onion") && update.newOnionAddress != update.oldOnionAddress) {
            "Invalid new onion address"
        }
        require(update.newServiceKeyVersion > peer.serviceKeyVersion) {
            "Service key version must strictly increase"
        }
        require(rotationRepository.getByPeerAndVersion(peer.peerId, update.newServiceKeyVersion) == null) {
            "Transition already processed"
        }
        require(replayCache.acceptIfFresh(update.nonce, update.timestamp + UPDATE_TTL_MS)) {
            "Identity update expired or replayed"
        }

        val pubBytes = IdentityCrypto.decodeBase64(peer.identityPublicKey)
        val sigBytes = IdentityCrypto.decodeBase64(update.transitionSignature)
        require(IdentityCrypto.verify(pubBytes, update.canonicalTransitionBytes(), sigBytes)) {
            "Invalid Ed25519 transition signature"
        }

        val rotation = RotationEntity(
            rotationId = UUID.randomUUID().toString(),
            peerId = peer.peerId,
            oldServiceVersion = update.oldServiceKeyVersion,
            newServiceVersion = update.newServiceKeyVersion,
            oldOnionAddress = update.oldOnionAddress,
            newOnionAddress = update.newOnionAddress,
            transitionSignature = update.transitionSignature,
            approvalStatus = ApprovalStatus.PENDING_USER_APPROVAL,
            requestedAt = update.timestamp
        )
        rotationRepository.upsert(rotation)
        AuditLogger.i("ApprovalMgr", "Queued manual approval for peer ${peer.peerId.take(8)}")
        return rotation
    }

    /**
     * Explicit user approval:
     * 1. Connect to new .onion via Tor and establish + authenticate replacement session.
     * 2. Only if new session succeeds: send ROTATION_APPROVAL, update trusted onion,
     *    revoke old service fingerprint, retire old service, and close old connection.
     */
    suspend fun approveRotation(rotationId: String): Result<Unit> = runCatching {
        val rotation = rotationRepository.getById(rotationId)
            ?: error("Rotation record not found")
        require(rotation.approvalStatus == ApprovalStatus.PENDING_USER_APPROVAL) {
            "Rotation is not awaiting approval"
        }

        // Step 1 & 2: Establish and authenticate replacement connection BEFORE touching old connection
        val replacementSession = connectionManager.connectToPeer(
            peerId = rotation.peerId,
            targetOnion = rotation.newOnionAddress
        )

        val now = System.currentTimeMillis()
        // Step 3: Confirm over the new authenticated session
        replacementSession.send(FrameType.ROTATION_APPROVAL, rotation.rotationId.toByteArray(Charsets.UTF_8))

        // Step 4: Persist new trusted onion & revoke old service fingerprint
        peerRepository.updatePeerOnion(
            peerId = rotation.peerId,
            newOnion = rotation.newOnionAddress,
            newVersion = rotation.newServiceVersion,
            timestamp = now
        )
        keyRepository.revokeVersion(rotation.peerId, rotation.oldServiceVersion, now)
        keyRepository.upsert(
            KeyVersionEntity(
                keyId = UUID.randomUUID().toString(),
                peerId = rotation.peerId,
                keyType = KeyType.ONION_SERVICE_V3,
                publicKey = rotation.newOnionAddress,
                fingerprint = IdentityCrypto.formatFingerprint(rotation.newOnionAddress.toByteArray()),
                version = rotation.newServiceVersion,
                status = KeyStatus.ACTIVE,
                createdAt = now
            )
        )
        rotationRepository.updateApproval(rotationId, ApprovalStatus.APPROVED, now)

        // Step 5: Promote replacement session (closes old connection only now)
        connectionManager.promoteReplacementSession(rotation.peerId, replacementSession)

        // Retire any old local service if applicable
        peerRepository.getActiveLocalOnionService(rotation.peerId)?.let { localSvc ->
            if (localSvc.serviceKeyVersion < rotation.newServiceVersion) {
                onionServiceManager.retireOnionService(localSvc.serviceId, rotation.peerId, localSvc.serviceKeyVersion)
            }
        }
    }

    /**
     * Explicit user rejection: preserves existing trusted identity and active connection.
     */
    suspend fun rejectRotation(rotationId: String) {
        val rotation = rotationRepository.getById(rotationId) ?: return
        connectionManager.sendData(
            rotation.peerId,
            rotation.rotationId.toByteArray(Charsets.UTF_8),
            FrameType.ROTATION_REJECTION
        )
        rotationRepository.updateApproval(rotationId, ApprovalStatus.REJECTED, System.currentTimeMillis())
    }

    companion object {
        private const val UPDATE_TTL_MS = 24 * 60 * 60_000L
    }
}
