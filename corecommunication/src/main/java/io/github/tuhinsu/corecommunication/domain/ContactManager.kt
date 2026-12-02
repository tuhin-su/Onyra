package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.MessageRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contact management domain orchestrator (ADD, EDIT, REVOKE/TRUST, DELETE)
 * in :corecommunication, enforcing v3 .onion & Ed25519 key validation and
 * cleaning up active Tor sessions, queues, and message history on deletion.
 */
@Singleton
class ContactManager @Inject constructor(
    private val peerRepository: PeerRepository,
    private val messageRepository: MessageRepository,
    private val connectionManager: ConnectionManager,
    private val communicationQueue: CommunicationQueue,
    private val onionServiceManager: OnionServiceManager
) {
    suspend fun addManualContact(
        displayName: String,
        onionAddress: String,
        identityPublicKeyBase64: String
    ): PeerEntity {
        val cleanName = displayName.trim()
        require(cleanName.isNotEmpty()) { "Display name is required" }

        val normalizedOnion = normalizeAndValidateOnion(onionAddress)
        val cleanKeyB64 = identityPublicKeyBase64.trim()
        val pubBytes = runCatching { IdentityCrypto.decodeBase64(cleanKeyB64) }
            .getOrElse { throw IllegalArgumentException("Invalid Base64 public key") }
        require(pubBytes.size == 32) { "Ed25519 public key must be 32 bytes" }

        val peerId = IdentityCrypto.deriveDeviceId(pubBytes)
        val existing = peerRepository.getPeer(peerId)
        require(existing == null) { "Contact already exists (${existing?.displayName})" }

        val now = System.currentTimeMillis()
        val peer = PeerEntity(
            peerId = peerId,
            displayName = cleanName,
            identityPublicKey = cleanKeyB64,
            identityFingerprint = IdentityCrypto.formatFingerprint(pubBytes),
            currentOnionAddress = normalizedOnion,
            serviceKeyVersion = 1,
            createdAt = now,
            lastSeen = now,
            trustedStatus = TrustedStatus.TRUSTED
        )
        peerRepository.upsertPeer(peer)
        AuditLogger.security("ContactMgr", "Added contact ${peerId.take(8)}…")
        return peer
    }

    suspend fun editContact(
        peerId: String,
        displayName: String,
        onionAddress: String,
        newPublicKeyBase64: String? = null
    ): PeerEntity {
        val existing = peerRepository.getPeer(peerId)
            ?: throw IllegalArgumentException("Contact not found")
        val cleanName = displayName.trim()
        require(cleanName.isNotEmpty()) { "Display name cannot be empty" }

        val normalizedOnion = normalizeAndValidateOnion(onionAddress)
        val cleanNewKey = newPublicKeyBase64?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedPubKey = cleanNewKey ?: existing.identityPublicKey
        val pubBytes = runCatching { IdentityCrypto.decodeBase64(resolvedPubKey) }
            .getOrElse { throw IllegalArgumentException("Invalid Base64 Ed25519 public key") }
        require(pubBytes.size == 32) { "Ed25519 public key must be 32 bytes" }

        val fingerprint = IdentityCrypto.formatFingerprint(pubBytes)
        val onionChanged = !normalizedOnion.equals(existing.currentOnionAddress, ignoreCase = true)
        val keyChanged = resolvedPubKey != existing.identityPublicKey
        val newVersion = if (onionChanged || keyChanged) existing.serviceKeyVersion + 1 else existing.serviceKeyVersion
        val now = System.currentTimeMillis()

        peerRepository.updateFullContact(
            peerId = peerId,
            displayName = cleanName,
            onionAddress = normalizedOnion,
            publicKey = resolvedPubKey,
            fingerprint = fingerprint,
            version = newVersion,
            timestamp = now
        )
        if (onionChanged || keyChanged) {
            connectionManager.disconnectPeer(peerId)
            communicationQueue.remove(peerId)
        }
        AuditLogger.security(
            "ContactMgr",
            "Edited contact ${peerId.take(8)}… (onionChanged=$onionChanged, keyChanged=$keyChanged)"
        )
        return existing.copy(
            displayName = cleanName,
            currentOnionAddress = normalizedOnion,
            identityPublicKey = resolvedPubKey,
            identityFingerprint = fingerprint,
            serviceKeyVersion = newVersion,
            lastSeen = now
        )
    }

    suspend fun setTrustStatus(peerId: String, status: TrustedStatus) {
        peerRepository.updateTrustedStatus(peerId, status)
        if (status != TrustedStatus.TRUSTED) {
            connectionManager.disconnectPeer(peerId)
            communicationQueue.remove(peerId)
        }
        AuditLogger.security("ContactMgr", "Updated trust status for ${peerId.take(8)}… -> $status")
    }

    suspend fun deleteContact(peerId: String) {
        connectionManager.disconnectPeer(peerId)
        communicationQueue.remove(peerId)
        runCatching {
            val activeSvc = peerRepository.getActiveLocalOnionService(peerId)
            if (activeSvc != null) {
                onionServiceManager.retireOnionService(
                    serviceId = activeSvc.serviceId,
                    peerId = peerId,
                    version = activeSvc.serviceKeyVersion
                )
            }
        }
        messageRepository.deleteForPeer(peerId)
        peerRepository.deletePeer(peerId)
        AuditLogger.security("ContactMgr", "Deleted contact ${peerId.take(8)}… and cleared history")
    }

    companion object {
        private val V3_ONION_REGEX = Regex("""^[a-z2-7]{56}\.onion$""")

        fun normalizeAndValidateOnion(raw: String): String {
            val trimmed = raw.trim().lowercase().let {
                if (it.endsWith(".onion") || it.length != 56) it else "$it.onion"
            }
            require(V3_ONION_REGEX.matches(trimmed)) {
                "Invalid Tor v3 .onion address (expected 56 base32 chars + .onion)"
            }
            return trimmed
        }
    }
}
