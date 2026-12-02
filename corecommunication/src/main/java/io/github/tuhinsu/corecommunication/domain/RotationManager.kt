package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.model.IdentityUpdatePayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class RotationScope(val label: String) {
    ONION_ONLY("Tor .onion URL"),
    IDENTITY_KEY_ONLY("Ed25519 Keypair"),
    BOTH("Both Onion & Keypair")
}

/**
 * Handles manual key rotation for Tor .onion URLs and/or Ed25519 keypairs,
 * targeting either ALL trusted contacts or SELECTED contacts only.
 * Queues PENDING_OUTBOUND updates for offline peers and auto-delivers when they reconnect
 * so contacts never need to re-scan QR codes.
 */
@Singleton
class RotationManager @Inject constructor(
    private val identityManager: IdentityManager,
    private val onionServiceManager: OnionServiceManager,
    private val connectionManager: ConnectionManager,
    private val communicationQueue: CommunicationQueue,
    private val peerRepository: PeerRepository,
    private val rotationRepository: RotationRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private var previousConnectedPeers: Set<String> = emptySet()

    init {
        observePeerConnections()
    }

    suspend fun rotateForContact(peerId: String): RotationEntity {
        return rotateKeys(RotationScope.ONION_ONLY, listOf(peerId)).first()
    }

    /**
     * Rotates the chosen key scope (Onion URL, Ed25519 Keypair, or Both) and distributes
     * the signed transition proof to all trusted peers or only [targetPeerIds].
     * Offline peers keep a PENDING_OUTBOUND record and receive the update automatically on reconnect.
     */
    suspend fun rotateKeys(
        rotationScope: RotationScope,
        targetPeerIds: List<String>? = null
    ): List<RotationEntity> {
        val allTrusted = peerRepository.getAllTrusted()
        val targets = if (targetPeerIds == null) {
            allTrusted
        } else {
            val wanted = targetPeerIds.toSet()
            allTrusted.filter { it.peerId in wanted }
        }
        require(targets.isNotEmpty()) { "Select at least one trusted contact to notify" }

        val oldIdentity = identityManager.getOrCreateIdentity()
        val rotateIdentity = rotationScope == RotationScope.IDENTITY_KEY_ONLY || rotationScope == RotationScope.BOTH
        val rotateOnion = rotationScope == RotationScope.ONION_ONLY || rotationScope == RotationScope.BOTH

        // Generate the new keypair bytes via Keystore only AFTER signing all proofs with the old key!
        val generatedNewKeypair = if (rotateIdentity) IdentityCrypto.generateEd25519KeyPair() else null
        val newIdentityPubB64 = generatedNewKeypair?.let { IdentityCrypto.encodeBase64(it.publicKey) }

        val createdRotations = mutableListOf<RotationEntity>()
        val now = System.currentTimeMillis()

        // Sign each transition proof while the OLD key is still active in Keystore
        val prepared = targets.map { peer ->
            val currentLocalSvc = peerRepository.getActiveLocalOnionService(peer.peerId)
            val oldVersion = maxOf(
                currentLocalSvc?.serviceKeyVersion ?: 1,
                rotationRepository.getMaxVersionForPeer(peer.peerId) ?: 1
            )
            val newVersion = oldVersion + 1
            val oldOnion = currentLocalSvc?.onionAddress ?: peer.currentOnionAddress

            val newOnion = if (rotateOnion) {
                onionServiceManager.createPeerOnionService(peer.peerId, newVersion).onionAddress
            } else {
                oldOnion
            }

            val unsigned = IdentityUpdatePayload(
                deviceId = oldIdentity.deviceId,
                identityPublicKey = oldIdentity.publicKeyBase64,
                oldOnionAddress = oldOnion,
                newOnionAddress = newOnion,
                oldServiceKeyVersion = oldVersion,
                newServiceKeyVersion = newVersion,
                nonce = IdentityCrypto.randomNonceBase64(),
                timestamp = now,
                transitionSignature = "",
                newIdentityPublicKey = newIdentityPubB64
            )
            val sig = identityManager.signWithDeviceIdentity(unsigned.canonicalTransitionBytes())
            val signed = unsigned.copy(transitionSignature = IdentityCrypto.encodeBase64(sig))
            val payloadStr = json.encodeToString(signed)
            Triple(peer, signed, payloadStr)
        }

        // Now commit the new Ed25519 identity keypair locally if rotating identity keys
        if (generatedNewKeypair != null) {
            identityManager.saveRotatedIdentityKeypair(generatedNewKeypair)
        }

        for ((peer, signed, payloadStr) in prepared) {
            val sent = connectionManager.sendSignedIdentityUpdate(
                peer.peerId,
                payloadStr.toByteArray(Charsets.UTF_8)
            )
            val status = if (sent) ApprovalStatus.APPROVED else ApprovalStatus.PENDING_OUTBOUND
            val rotation = RotationEntity(
                rotationId = UUID.randomUUID().toString(),
                peerId = peer.peerId,
                oldServiceVersion = signed.oldServiceKeyVersion,
                newServiceVersion = signed.newServiceKeyVersion,
                oldOnionAddress = signed.oldOnionAddress,
                newOnionAddress = signed.newOnionAddress,
                transitionSignature = signed.transitionSignature,
                approvalStatus = status,
                requestedAt = now,
                approvedAt = if (sent) now else null,
                newIdentityPublicKey = newIdentityPubB64,
                serializedPayload = if (sent) null else payloadStr
            )
            rotationRepository.upsert(rotation)
            createdRotations += rotation

            if (!sent) {
                communicationQueue.enqueue(peer.peerId, reason = "pending_key_rotation", immediate = false)
            }
        }
        return createdRotations
    }

    suspend fun flushPendingOutboundForPeer(peerId: String): Boolean {
        val pending = rotationRepository.getPendingOutboundForPeer(peerId)
        if (pending.isEmpty()) return true
        var allDelivered = true
        for (rotation in pending) {
            val payload = rotation.serializedPayload ?: continue
            val sent = connectionManager.sendSignedIdentityUpdate(
                peerId,
                payload.toByteArray(Charsets.UTF_8)
            )
            if (sent) {
                rotationRepository.upsert(
                    rotation.copy(
                        approvalStatus = ApprovalStatus.APPROVED,
                        approvedAt = System.currentTimeMillis(),
                        serializedPayload = null
                    )
                )
                AuditLogger.i("RotationMgr", "Delivered queued key rotation v${rotation.newServiceVersion} to ${peerId.take(8)}…")
            } else {
                allDelivered = false
            }
        }
        return allDelivered
    }

    private fun observePeerConnections() {
        scope.launch {
            connectionManager.connectedPeerIds.collect { current ->
                val newlyConnected = current - previousConnectedPeers
                previousConnectedPeers = current
                newlyConnected.forEach { peerId ->
                    launch { flushPendingOutboundForPeer(peerId) }
                }
            }
        }
    }
}
