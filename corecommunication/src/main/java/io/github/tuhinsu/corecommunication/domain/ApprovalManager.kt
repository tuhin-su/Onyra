package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyType
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.model.IdentityUpdatePayload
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
            ?: peerRepository.getPeerByPublicKey(update.identityPublicKey)
            ?: throw SecurityException("Identity update from unknown peer")
        require(peer.trustedStatus == TrustedStatus.TRUSTED) {
            "Peer is not in TRUSTED state"
        }
        require(update.identityPublicKey == peer.identityPublicKey) {
            "Current identity key mismatch"
        }
        val onionChanged = update.newOnionAddress.endsWith(".onion") && update.newOnionAddress != update.oldOnionAddress
        val keyChanged = !update.newIdentityPublicKey.isNullOrBlank() && update.newIdentityPublicKey != peer.identityPublicKey
        require(onionChanged || keyChanged) {
            "Rotation must change either .onion address or Ed25519 key"
        }
        if (keyChanged) {
            val newPubBytes = IdentityCrypto.decodeBase64(update.newIdentityPublicKey!!)
            require(newPubBytes.size == 32) { "Invalid new Ed25519 key length" }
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
            newOnionAddress = update.newOnionAddress.ifBlank { peer.currentOnionAddress },
            transitionSignature = update.transitionSignature,
            approvalStatus = ApprovalStatus.PENDING_USER_APPROVAL,
            requestedAt = update.timestamp,
            newIdentityPublicKey = update.newIdentityPublicKey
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
            targetOnion = rotation.newOnionAddress,
            targetPublicKeyBase64 = rotation.newIdentityPublicKey
        )

        val now = System.currentTimeMillis()
        // Step 3: Confirm over the new authenticated session
        replacementSession.send(FrameType.ROTATION_APPROVAL, rotation.rotationId.toByteArray(Charsets.UTF_8))

        // Step 4: Persist new trusted identity/onion & revoke old service fingerprint
        val newPub = rotation.newIdentityPublicKey
        if (!newPub.isNullOrBlank()) {
            val newPubBytes = IdentityCrypto.decodeBase64(newPub)
            peerRepository.updateIdentityAndOnion(
                peerId = rotation.peerId,
                publicKey = newPub,
                fingerprint = IdentityCrypto.formatFingerprint(newPubBytes),
                onionAddress = rotation.newOnionAddress,
                version = rotation.newServiceVersion,
                timestamp = now
            )
        } else {
            peerRepository.updatePeerOnion(
                peerId = rotation.peerId,
                newOnion = rotation.newOnionAddress,
                newVersion = rotation.newServiceVersion,
                timestamp = now
            )
        }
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
