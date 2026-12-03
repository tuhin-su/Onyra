package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.network.LocalNetworkResolver
import io.github.tuhinsu.corecommunication.core.network.P2pNodeAddress
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrame
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrameCodec
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.LocalSocketTransport
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.core.tor.StreamTransport
import io.github.tuhinsu.corecommunication.core.tor.TcpSocketTransport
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

data class P2pScanCheckResult(
    val peerP2pNodes: List<String>,
    val missingNodes: List<String>,
    val hasMatchingNode: Boolean,
    val needsP2pEnable: Boolean,
    val hasFallbackTransport: Boolean
) {
    val requiresUserPrompt: Boolean
        get() = peerP2pNodes.isNotEmpty() && (!hasMatchingNode || needsP2pEnable)
}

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
     * Generates a signed QR pairing invitation for the selected transport modes (TOR, LAN, P2P).
     * Throws a descriptive exception if a selected mode has no active endpoint.
     */
    suspend fun createPairingInvitation(
        enabledModes: Set<TransportMode> = setOf(TransportMode.TOR),
        directPort: Int? = null,
        p2pNodes: List<String> = emptyList(),
        ttlMillis: Long = 15 * 60_000L
    ): GeneratedQrInvitation {
        require(enabledModes.isNotEmpty()) { "Select at least one mode (Tor, LAN, or P2P)" }
        val identity = identityManager.getOrCreateIdentity()

        val onionAddr = if (TransportMode.TOR in enabledModes) {
            onionServiceManager.createEphemeralPairingService().onionAddress
        } else {
            ""
        }

        val lanEndpoint = if (TransportMode.LAN in enabledModes) {
            val port = directPort ?: throw IllegalStateException("Direct LAN listener is not active")
            val ip = LocalNetworkResolver.findIpv4ForMode(TransportMode.LAN)
                ?: throw IllegalStateException("LAN mode failed: no local network IPv4 address found")
            "$ip:$port"
        } else {
            null
        }

        val normalizedP2pNodes = if (TransportMode.P2P in enabledModes) {
            val clean = p2pNodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            require(clean.isNotEmpty()) {
                "P2P mode requires at least one P2P node address configured in Settings"
            }
            clean
        } else {
            emptyList()
        }

        val p2pEndpoint = normalizedP2pNodes.firstNotNullOfOrNull { node ->
            runCatching { P2pNodeAddress.parse(node).tcpEndpoint }.getOrNull()
        }

        val expiresAt = System.currentTimeMillis() + ttlMillis
        activePairingExpiresAt = expiresAt
        val modeNames = enabledModes.map { it.name }.sorted()
        val unsigned = PairingInvitation(
            deviceId = identity.deviceId,
            identityPublicKey = identity.publicKeyBase64,
            onionAddress = onionAddr,
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = expiresAt,
            signature = "",
            modes = modeNames,
            lanEndpoint = lanEndpoint,
            p2pEndpoint = p2pEndpoint,
            p2pNodes = normalizedP2pNodes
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
        require(
            invite.onionAddress.endsWith(".onion") ||
                !invite.lanEndpoint.isNullOrBlank() ||
                !invite.p2pEndpoint.isNullOrBlank() ||
                invite.p2pNodes.isNotEmpty()
        ) { "QR contains no valid Tor, LAN, or P2P endpoint" }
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
    fun analyzeScannedP2pNodes(
        invite: PairingInvitation,
        localNodes: List<String>,
        enabledModes: Set<TransportMode>
    ): P2pScanCheckResult {
        val rawPeerNodes = if (invite.p2pNodes.isNotEmpty()) {
            invite.p2pNodes
        } else {
            listOfNotNull(invite.p2pEndpoint)
        }
        val peerNodes = rawPeerNodes
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val localSet = localNodes.map { it.trim() }.toSet()
        val missing = peerNodes.filter { it !in localSet }
        val hasMatch = peerNodes.any { it in localSet }
        val hasFallback = (invite.onionAddress.endsWith(".onion") && TransportMode.TOR in enabledModes) ||
            (!invite.lanEndpoint.isNullOrBlank() && TransportMode.LAN in enabledModes)
        return P2pScanCheckResult(
            peerP2pNodes = peerNodes,
            missingNodes = missing,
            hasMatchingNode = hasMatch,
            needsP2pEnable = TransportMode.P2P !in enabledModes,
            hasFallbackTransport = hasFallback
        )
    }

    suspend fun confirmAndTrustPeer(
        candidate: VerifiedPairingCandidate,
        displayName: String,
        enabledModes: Set<TransportMode> = setOf(TransportMode.TOR),
        localDirectPort: Int? = null,
        localP2pNodes: List<String> = emptyList(),
        onProgress: (String) -> Unit = {}
    ): PeerEntity {
        val invite = candidate.invitation
        val localIdentity = identityManager.getOrCreateIdentity()
        if (invite.deviceId == localIdentity.deviceId) {
            AuditLogger.security("PairingGuard", "Blocked self-pairing QR attempt")
            throw IllegalArgumentException("Cannot pair with your own device")
        }
        val canUseTor = invite.onionAddress.endsWith(".onion") && TransportMode.TOR in enabledModes
        val canUseLan = !invite.lanEndpoint.isNullOrBlank() && TransportMode.LAN in enabledModes
        val peerP2pTargets = (invite.p2pNodes + listOfNotNull(invite.p2pEndpoint))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val canUseP2p = peerP2pTargets.isNotEmpty() && TransportMode.P2P in enabledModes
        if (!canUseTor && !canUseLan && !canUseP2p) {
            throw IllegalStateException(
                "Mode mismatch: QR supports ${invite.modes.joinToString("/")}, but none of those modes are enabled."
            )
        }

        val myPeerOnion = if (canUseTor) {
            onProgress("Creating your per-contact Tor v3 onion service…")
            onionServiceManager.provisionRawPeerOnion(invite.deviceId, 1)
        } else {
            null
        }
        val myLanEndpoint = if (canUseLan && localDirectPort != null) {
            LocalNetworkResolver.findIpv4ForMode(TransportMode.LAN)?.let { "$it:$localDirectPort" }
        } else null
        val myP2pNodes = if (canUseP2p) localP2pNodes else emptyList()
        val myP2pEndpoint = myP2pNodes.firstNotNullOfOrNull { node ->
            runCatching { P2pNodeAddress.parse(node).tcpEndpoint }.getOrNull()
        }

        val requestUnsigned = PairingInvitation(
            deviceId = localIdentity.deviceId,
            identityPublicKey = localIdentity.publicKeyBase64,
            onionAddress = myPeerOnion?.onionAddress.orEmpty(),
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + 5 * 60_000L,
            signature = "",
            modes = enabledModes.map { it.name }.sorted(),
            lanEndpoint = myLanEndpoint,
            p2pEndpoint = myP2pEndpoint,
            p2pNodes = myP2pNodes
        )
        val reqSig = identityManager.signWithDeviceIdentity(requestUnsigned.canonicalSigningBytes())
        val reqJson = json.encodeToString(
            requestUnsigned.copy(signature = IdentityCrypto.encodeBase64(reqSig))
        ).toByteArray(Charsets.UTF_8)

        val modeErrors = mutableListOf<String>()
        var streamTransport: StreamTransport? = null

        if (canUseLan) {
            onProgress("Connecting over LAN (${invite.lanEndpoint})…")
            runCatching { LocalNetworkResolver.connectDirectTcp(invite.lanEndpoint!!) }
                .onSuccess { streamTransport = TcpSocketTransport(it) }
                .onFailure { modeErrors += "LAN: ${it.message}" }
        }
        if (streamTransport == null && canUseP2p) {
            val tcpTargets = peerP2pTargets.mapNotNull { node ->
                runCatching { P2pNodeAddress.parse(node).tcpEndpoint }.getOrNull()
            }.distinct()
            for (endpoint in tcpTargets) {
                onProgress("Connecting over P2P ($endpoint)…")
                runCatching { LocalNetworkResolver.connectDirectTcp(endpoint) }
                    .onSuccess {
                        streamTransport = TcpSocketTransport(it)
                    }
                    .onFailure { modeErrors += "P2P ($endpoint): ${it.message}" }
                if (streamTransport != null) break
            }
            if (streamTransport == null && tcpTargets.isEmpty()) {
                modeErrors += "P2P: No direct TCP host:port found in peer P2P multiaddrs"
            }
        }
        if (streamTransport == null && canUseTor) {
            for (attempt in 1..2) {
                onProgress("Building Tor circuit (attempt $attempt/2)…")
                try {
                    val sock = socksConnector.connectOnion(
                        onionAddress = invite.onionAddress,
                        port = OnionServiceManager.VIRTUAL_PORT,
                        isolationKey = invite.deviceId,
                        connectTimeoutMs = 60_000,
                        readTimeoutAfterConnectMs = 75_000
                    )
                    streamTransport = LocalSocketTransport(sock)
                    break
                } catch (t: Throwable) {
                    modeErrors += "Tor #$attempt: ${t.message}"
                    AuditLogger.security("PairingSock", "Tor SOCKS attempt $attempt/2 failed", t)
                    if (attempt < 2) {
                        onProgress("Retrying Tor circuit (2/2)…")
                        delay(3_000L)
                    }
                }
            }
        }

        val acceptedPeerOnion = try {
            val activeTransport = streamTransport ?: throw IllegalStateException(
                "All enabled modes failed (${modeErrors.joinToString("; ")})"
            )
            onProgress("Connected! Waiting for peer to tap Accept…")
            activeTransport.use { transport ->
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
                        accepted.invitation.onionAddress.ifBlank { invite.onionAddress }
                    }
                    FrameType.PAIRING_REJECT -> {
                        AuditLogger.security("PairingGuard", "Peer rejected pairing or QR code expired")
                        throw IllegalStateException("Pairing rejected or code expired")
                    }
                    else -> throw IllegalStateException("Invalid pairing response")
                }
            }
        } catch (t: Throwable) {
            if (myPeerOnion != null) {
                runCatching { onionServiceManager.retireOnionService(myPeerOnion.serviceId, invite.deviceId, 1) }
            }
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
        if (myPeerOnion != null) {
            peerRepository.upsertOnionService(myPeerOnion)
        }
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
