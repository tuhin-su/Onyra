package io.github.tuhinsu.onyra.domain

import io.github.tuhinsu.onyra.core.crypto.IdentityCrypto
import io.github.tuhinsu.onyra.core.crypto.SessionCrypto
import io.github.tuhinsu.onyra.core.protocol.BinaryFrame
import io.github.tuhinsu.onyra.core.protocol.BinaryFrameCodec
import io.github.tuhinsu.onyra.core.protocol.FrameType
import io.github.tuhinsu.onyra.core.security.AuditLogger
import io.github.tuhinsu.onyra.core.security.ReplayCache
import io.github.tuhinsu.onyra.core.tor.LocalSocketTransport
import io.github.tuhinsu.onyra.core.tor.OnionServiceManager
import io.github.tuhinsu.onyra.core.tor.Socks5UdsConnector
import io.github.tuhinsu.onyra.data.db.entity.KeyStatus
import io.github.tuhinsu.onyra.data.db.entity.KeyType
import io.github.tuhinsu.onyra.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.onyra.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.data.db.entity.TrustedStatus
import io.github.tuhinsu.onyra.data.repository.KeyRepository
import io.github.tuhinsu.onyra.data.repository.PeerRepository
import io.github.tuhinsu.onyra.domain.model.PairingInvitation
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class VerifiedPairingCandidate(
    val invitation: PairingInvitation,
    val fingerprint: String
)

@Singleton
class PairingManager @Inject constructor(
    private val identityManager: IdentityManager,
    private val onionServiceManager: OnionServiceManager,
    private val socksConnector: Socks5UdsConnector,
    private val replayCache: ReplayCache,
    private val peerRepository: PeerRepository,
    private val keyRepository: KeyRepository
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Generates a signed QR pairing invitation using an ephemeral v3 onion service.
     */
    suspend fun createPairingInvitation(ttlMillis: Long = 15 * 60_000L): String {
        val identity = identityManager.getOrCreateIdentity()
        val onion = onionServiceManager.createEphemeralPairingService()
        val unsigned = PairingInvitation(
            deviceId = identity.deviceId,
            identityPublicKey = identity.publicKeyBase64,
            onionAddress = onion.onionAddress,
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + ttlMillis,
            signature = ""
        )
        val sig = identityManager.signWithDeviceIdentity(unsigned.canonicalSigningBytes())
        val signed = unsigned.copy(signature = IdentityCrypto.encodeBase64(sig))
        return json.encodeToString(signed)
    }

    /**
     * Validates invitation format, expiry, replay nonce, and Ed25519 signature.
     * Never auto-trusts: returns candidate for explicit user confirmation.
     */
    fun validateScannedInvitation(rawJson: String): VerifiedPairingCandidate {
        val invite = json.decodeFromString<PairingInvitation>(rawJson)
        require(invite.protocol == "qrmesh" && invite.version == 1) { "Unsupported pairing protocol" }
        require(invite.onionAddress.endsWith(".onion")) { "Invalid onion address" }
        if (!replayCache.acceptIfFresh(invite.nonce, invite.expiresAt)) {
            AuditLogger.security("PairingGuard", "Blocked expired or replayed QR invitation")
            throw IllegalArgumentException("Invitation expired or replayed")
        }

        val pubBytes = IdentityCrypto.decodeBase64(invite.identityPublicKey)
        val derivedId = IdentityCrypto.deriveDeviceId(pubBytes)
        if (derivedId != invite.deviceId) {
            AuditLogger.security("PairingGuard", "Blocked QR with mismatched device_id")
            throw IllegalArgumentException("Device ID does not match public key")
        }

        val sigBytes = IdentityCrypto.decodeBase64(invite.signature)
        if (!IdentityCrypto.verify(pubBytes, invite.canonicalSigningBytes(), sigBytes)) {
            AuditLogger.security("PairingGuard", "Blocked QR with invalid Ed25519 signature")
            throw IllegalArgumentException("Invalid pairing invitation signature")
        }

        return VerifiedPairingCandidate(
            invitation = invite,
            fingerprint = IdentityCrypto.formatFingerprint(pubBytes)
        )
    }

    /**
     * Saves the Ed25519-verified peer immediately after explicit user confirmation,
     * then provisions the per-contact onion service and attempts Tor handshake
     * non-blockingly if Tor is ready.
     */
    suspend fun confirmAndTrustPeer(
        candidate: VerifiedPairingCandidate,
        displayName: String
    ): PeerEntity {
        val invite = candidate.invitation
        val localIdentity = identityManager.getOrCreateIdentity()
        val now = System.currentTimeMillis()
        val peer = PeerEntity(
            peerId = invite.deviceId,
            displayName = displayName.ifBlank { "Peer ${invite.deviceId.take(6)}" },
            identityPublicKey = invite.identityPublicKey,
            identityFingerprint = candidate.fingerprint,
            currentOnionAddress = invite.onionAddress,
            serviceKeyVersion = invite.serviceKeyVersion,
            createdAt = now,
            lastSeen = now,
            trustedStatus = TrustedStatus.TRUSTED
        )
        peerRepository.upsertPeer(peer)
        keyRepository.upsert(
            KeyVersionEntity(
                keyId = UUID.randomUUID().toString(),
                peerId = invite.deviceId,
                keyType = KeyType.ONION_SERVICE_V3,
                publicKey = invite.onionAddress,
                fingerprint = IdentityCrypto.formatFingerprint(invite.onionAddress.toByteArray()),
                version = invite.serviceKeyVersion,
                status = KeyStatus.ACTIVE,
                createdAt = now
            )
        )

        // Best-effort local per-contact onion service + initial Tor handshake if Tor is up.
        runCatching {
            onionServiceManager.createPeerOnionService(invite.deviceId, 1)
        }
        runCatching {
            val socket = socksConnector.connectOnion(
                onionAddress = invite.onionAddress,
                port = OnionServiceManager.VIRTUAL_PORT,
                isolationKey = invite.deviceId
            )
            LocalSocketTransport(socket).use { transport ->
                val eph = SessionCrypto.generateEphemeralX25519()
                val handshakeFrame = BinaryFrame(
                    type = FrameType.HANDSHAKE,
                    sessionId = ByteArray(16),
                    sequenceNumber = 1L,
                    payload = eph.publicKey + localIdentity.publicKeyBytes
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, handshakeFrame)
                BinaryFrameCodec.readFrame(transport.inputStream)
            }
        }

        return peer
    }
}
