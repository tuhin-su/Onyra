package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrame
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrameCodec
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.LocalSocketTransport
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.data.db.entity.KeyStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyType
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.model.PairingInvitation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class VerifiedPairingCandidate(
    val invitation: PairingInvitation,
    val fingerprint: String
)

data class GeneratedQrInvitation(
    val rawJson: String,
    val expiresAt: Long
)

data class InboundPairingRequest(
    val candidate: VerifiedPairingCandidate,
    val decision: CompletableDeferred<Pair<Boolean, String>>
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

    @Volatile
    private var activePairingExpiresAt: Long = 0L

    private val _pendingInboundPairing = MutableStateFlow<InboundPairingRequest?>(null)
    val pendingInboundPairing: StateFlow<InboundPairingRequest?> = _pendingInboundPairing.asStateFlow()

    /**
     * Generates a signed QR pairing invitation using an ephemeral v3 onion service.
     */
    suspend fun createPairingInvitation(ttlMillis: Long = 15 * 60_000L): GeneratedQrInvitation {
        val identity = identityManager.getOrCreateIdentity()
        val onion = onionServiceManager.createEphemeralPairingService()
        val expiresAt = System.currentTimeMillis() + ttlMillis
        activePairingExpiresAt = expiresAt
        val unsigned = PairingInvitation(
            deviceId = identity.deviceId,
            identityPublicKey = identity.publicKeyBase64,
            onionAddress = onion.onionAddress,
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = expiresAt,
            signature = ""
        )
        val sig = identityManager.signWithDeviceIdentity(unsigned.canonicalSigningBytes())
        val signed = unsigned.copy(signature = IdentityCrypto.encodeBase64(sig))
        val jsonBytes = json.encodeToString(signed).toByteArray(Charsets.UTF_8)
        val b64Payload = "onyra1:" + IdentityCrypto.encodeBase64(jsonBytes)
        return GeneratedQrInvitation(b64Payload, expiresAt)
    }

    /**
     * Validates invitation format (Base64-encoded "onyra1:..." or raw JSON), expiry, replay nonce, and Ed25519 signature.
     * Never auto-trusts: returns candidate for explicit user confirmation.
     */
    fun validateScannedInvitation(rawPayload: String): VerifiedPairingCandidate {
        val trimmed = rawPayload.trim()
        val rawJson = when {
            trimmed.startsWith("onyra1:") ->
                String(IdentityCrypto.decodeBase64(trimmed.removePrefix("onyra1:")), Charsets.UTF_8)
            !trimmed.startsWith("{") ->
                String(IdentityCrypto.decodeBase64(trimmed), Charsets.UTF_8)
            else -> trimmed
        }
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
     * One-way QR scan pairing (scanner side):
     * 1. Provisions a dedicated per-contact onion service on this device.
     * 2. Sends a signed PAIRING_REQUEST over Tor to the scanned pairing .onion.
     * 3. Waits for the peer's manual Yes/No approval:
     *    - If accepted (PAIRING_ACCEPT): saves peer with its dedicated .onion (both ways connected!).
     *    - If rejected / expired / unreachable: throws without saving.
     */
    suspend fun confirmAndTrustPeer(
        candidate: VerifiedPairingCandidate,
        displayName: String,
        onProgress: (String) -> Unit = {}
    ): PeerEntity {
        val invite = candidate.invitation
        val localIdentity = identityManager.getOrCreateIdentity()
        if (invite.deviceId == localIdentity.deviceId) {
            AuditLogger.security("PairingGuard", "Blocked self-pairing QR attempt")
            throw IllegalArgumentException("Cannot pair with your own device")
        }
        onProgress("Creating your per-contact Tor v3 onion service…")
        val myPeerOnion = onionServiceManager.provisionRawPeerOnion(invite.deviceId, 1)

        val requestUnsigned = PairingInvitation(
            deviceId = localIdentity.deviceId,
            identityPublicKey = localIdentity.publicKeyBase64,
            onionAddress = myPeerOnion.onionAddress,
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + 5 * 60_000L,
            signature = ""
        )
        val reqSig = identityManager.signWithDeviceIdentity(requestUnsigned.canonicalSigningBytes())
        val reqJson = json.encodeToString(
            requestUnsigned.copy(signature = IdentityCrypto.encodeBase64(reqSig))
        ).toByteArray(Charsets.UTF_8)

        val acceptedPeerOnion = try {
            var lastErr: Throwable? = null
            var connectedSocket: android.net.LocalSocket? = null
            for (attempt in 1..2) {
                onProgress("Building Tor circuit (attempt $attempt/2)…")
                try {
                    connectedSocket = socksConnector.connectOnion(
                        onionAddress = invite.onionAddress,
                        port = OnionServiceManager.VIRTUAL_PORT,
                        isolationKey = invite.deviceId,
                        connectTimeoutMs = 60_000,
                        readTimeoutAfterConnectMs = 75_000
                    )
                    break
                } catch (t: Throwable) {
                    lastErr = t
                    AuditLogger.security("PairingSock", "Tor SOCKS attempt $attempt/2 failed", t)
                    if (attempt < 2) {
                        onProgress("Retrying Tor circuit (2/2)… (${t.message})")
                        delay(3_000L)
                    }
                }
            }
            val socket = connectedSocket ?: throw IllegalStateException(
                "Could not reach peer over Tor (${lastErr?.message ?: "SOCKS error"}). Keep both phones on Tor Ready and QR screen open."
            )
            onProgress("Connected! Waiting for peer to tap Accept…")
            LocalSocketTransport(socket).use { transport ->
                val reqFrame = BinaryFrame(
                    type = FrameType.PAIRING_REQUEST,
                    sessionId = ByteArray(16),
                    sequenceNumber = 1L,
                    payload = reqJson
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, reqFrame)

                val reply = BinaryFrameCodec.readFrame(transport.inputStream)
                when (reply.type) {
                    FrameType.PAIRING_ACCEPT -> {
                        val accepted = validateScannedInvitation(String(reply.payload, Charsets.UTF_8))
                        require(accepted.invitation.deviceId == invite.deviceId) { "Peer identity mismatch" }
                        accepted.invitation.onionAddress
                    }
                    FrameType.PAIRING_REJECT -> {
                        AuditLogger.security("PairingGuard", "Peer rejected pairing or QR code expired")
                        throw IllegalStateException("Pairing rejected or code expired")
                    }
                    else -> throw IllegalStateException("Invalid pairing response")
                }
            }
        } catch (t: Throwable) {
            onionServiceManager.retireOnionService(myPeerOnion.serviceId, invite.deviceId, 1)
            throw t
        }

        val peer = persistTrustedPeer(
            deviceId = invite.deviceId,
            displayName = displayName,
            identityPublicKey = invite.identityPublicKey,
            fingerprint = candidate.fingerprint,
            onionAddress = acceptedPeerOnion,
            serviceKeyVersion = 1
        )
        // Persist OnionServiceEntity AFTER PeerEntity exists to satisfy foreign key
        peerRepository.upsertOnionService(myPeerOnion)
        return peer
    }

    /**
     * QR-displaying device side: handles incoming PAIRING_REQUEST over Tor.
     * Requires an active unexpired QR session and explicit manual user approval.
     */
    suspend fun handleInboundPairingRequest(rawPayload: ByteArray): Pair<FrameType, ByteArray> {
        if (System.currentTimeMillis() > activePairingExpiresAt) {
            AuditLogger.security("PairingGuard", "Rejected pairing request: QR code expired or inactive")
            return FrameType.PAIRING_REJECT to "Code expired".toByteArray(Charsets.UTF_8)
        }

        val candidate = runCatching {
            validateScannedInvitation(String(rawPayload, Charsets.UTF_8))
        }.getOrElse {
            AuditLogger.security("PairingGuard", "Rejected invalid inbound pairing request", it)
            return FrameType.PAIRING_REJECT to "Invalid code".toByteArray(Charsets.UTF_8)
        }

        val deferred = CompletableDeferred<Pair<Boolean, String>>()
        _pendingInboundPairing.value = InboundPairingRequest(candidate, deferred)

        val decision = withTimeoutOrNull(60_000L) { deferred.await() } ?: (false to "")
        _pendingInboundPairing.value = null

        if (!decision.first) {
            AuditLogger.security("PairingGuard", "User rejected inbound pairing request")
            return FrameType.PAIRING_REJECT to "Rejected".toByteArray(Charsets.UTF_8)
        }

        val remote = candidate.invitation
        persistTrustedPeer(
            deviceId = remote.deviceId,
            displayName = decision.second,
            identityPublicKey = remote.identityPublicKey,
            fingerprint = candidate.fingerprint,
            onionAddress = remote.onionAddress,
            serviceKeyVersion = remote.serviceKeyVersion
        )
        val myPeerOnion = onionServiceManager.createPeerOnionService(remote.deviceId, 1)

        val localIdentity = identityManager.getOrCreateIdentity()
        val acceptUnsigned = PairingInvitation(
            deviceId = localIdentity.deviceId,
            identityPublicKey = localIdentity.publicKeyBase64,
            onionAddress = myPeerOnion.onionAddress,
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + 5 * 60_000L,
            signature = ""
        )
        val sig = identityManager.signWithDeviceIdentity(acceptUnsigned.canonicalSigningBytes())
        val acceptJson = json.encodeToString(
            acceptUnsigned.copy(signature = IdentityCrypto.encodeBase64(sig))
        ).toByteArray(Charsets.UTF_8)

        AuditLogger.tor("Pairing", "Accepted inbound pairing for ${remote.deviceId.take(8)}")
        return FrameType.PAIRING_ACCEPT to acceptJson
    }

    fun respondToInboundPairing(accept: Boolean, displayName: String = "") {
        _pendingInboundPairing.value?.decision?.complete(accept to displayName)
    }

    private suspend fun persistTrustedPeer(
        deviceId: String,
        displayName: String,
        identityPublicKey: String,
        fingerprint: String,
        onionAddress: String,
        serviceKeyVersion: Int
    ): PeerEntity {
        val now = System.currentTimeMillis()
        val peer = PeerEntity(
            peerId = deviceId,
            displayName = displayName.ifBlank { "Peer ${deviceId.take(6)}" },
            identityPublicKey = identityPublicKey,
            identityFingerprint = fingerprint,
            currentOnionAddress = onionAddress,
            serviceKeyVersion = serviceKeyVersion,
            createdAt = now,
            lastSeen = now,
            trustedStatus = TrustedStatus.TRUSTED
        )
        peerRepository.upsertPeer(peer)
        keyRepository.upsert(
            KeyVersionEntity(
                keyId = UUID.randomUUID().toString(),
                peerId = deviceId,
                keyType = KeyType.ONION_SERVICE_V3,
                publicKey = onionAddress,
                fingerprint = IdentityCrypto.formatFingerprint(onionAddress.toByteArray()),
                version = serviceKeyVersion,
                status = KeyStatus.ACTIVE,
                createdAt = now
            )
        )
        return peer
    }
}
