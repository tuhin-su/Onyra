package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.core.crypto.SessionCrypto
import io.github.tuhinsu.corecommunication.core.network.DirectInboundServer
import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrame
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrameCodec
import io.github.tuhinsu.corecommunication.core.protocol.DuplexSession
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.LocalSocketTransport
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.core.tor.StreamTransport
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.tor.TorManager
import io.github.tuhinsu.corecommunication.core.tor.UdsInboundServer
import kotlinx.coroutines.withContext
import io.github.tuhinsu.corecommunication.data.db.entity.ConnectionStatus
import io.github.tuhinsu.corecommunication.data.db.entity.SessionEntity
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class IncomingPeerMessage(
    val peerId: String,
    val frame: BinaryFrame
)

@Singleton
class ConnectionManager @Inject constructor(
    private val identityManager: IdentityManager,
    private val pairingManager: PairingManager,
    private val torManager: TorManager,
    private val onionServiceManager: OnionServiceManager,
    private val socksConnector: Socks5UdsConnector,
    private val inboundServer: UdsInboundServer,
    private val directInboundServer: DirectInboundServer,
    private val peerRepository: PeerRepository,
    private val sessionRepository: SessionRepository,
    private val lanShareManager: LanShareManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeSessions = ConcurrentHashMap<String, DuplexSession>()
    private val dialMutexes = ConcurrentHashMap<String, Mutex>()
    private val sessionObserverJobs = ConcurrentHashMap<DuplexSession, Job>()

    init {
        lanShareManager.attachSender { peerId, type, payload ->
            sendData(peerId, payload, type)
        }
    }

    val torState: StateFlow<TorBootstrapState> = torManager.bootstrapState
    val pairingDescriptorStatus: StateFlow<String> = onionServiceManager.pairingDescriptorStatus

    private val _enabledModes = MutableStateFlow<Set<TransportMode>>(emptySet())
    val enabledModes: StateFlow<Set<TransportMode>> = _enabledModes.asStateFlow()

    private val _p2pNodes = MutableStateFlow<List<String>>(emptyList())
    val p2pNodes: StateFlow<List<String>> = _p2pNodes.asStateFlow()

    fun setP2pNodes(nodes: List<String>) {
        _p2pNodes.value = nodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    fun setTransportModes(modes: Set<TransportMode>) {
        _enabledModes.value = modes
        if (TransportMode.TOR !in modes) {
            torManager.stop()
        } else {
            torManager.start()
        }
        if (TransportMode.LAN in modes) {
            directInboundServer.ensureStarted { transport -> handleInboundTransport(transport) }
        } else {
            directInboundServer.stop()
        }
    }

    suspend fun createModeBasedQrInvitation(): GeneratedQrInvitation {
        val modes = _enabledModes.value
        val directPort = if (TransportMode.LAN in modes) {
            directInboundServer.ensureStarted { transport -> handleInboundTransport(transport) }
        } else null
        return pairingManager.createPairingInvitation(
            enabledModes = modes,
            directPort = directPort,
            p2pNodes = _p2pNodes.value
        )
    }

    suspend fun confirmAndTrustWithModes(
        candidate: VerifiedPairingCandidate,
        displayName: String,
        onProgress: (String) -> Unit
    ) = pairingManager.confirmAndTrustPeer(
        candidate = candidate,
        displayName = displayName,
        enabledModes = _enabledModes.value,
        localDirectPort = if (TransportMode.LAN in _enabledModes.value) {
            directInboundServer.ensureStarted { transport -> handleInboundTransport(transport) }
        } else null,
        localP2pNodes = _p2pNodes.value,
        onProgress = onProgress
    )

    private val _connectedPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedPeerIds: StateFlow<Set<String>> = _connectedPeerIds.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<IncomingPeerMessage>(extraBufferCapacity = 128)
    val incomingMessages: SharedFlow<IncomingPeerMessage> = _incomingMessages.asSharedFlow()

    fun isPeerConnected(peerId: String): Boolean = activeSessions.containsKey(peerId)

    suspend fun runTorSelfTest(): Double = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        AuditLogger.tor("SelfTest", "Starting local Tor .onion self-test…")
        val onion = onionServiceManager.createEphemeralPairingService()
        val sock = socksConnector.connectOnion(
            onionAddress = onion.onionAddress,
            port = OnionServiceManager.VIRTUAL_PORT,
            isolationKey = "selftest",
            connectTimeoutMs = 45_000
        )
        sock.close()
        (System.currentTimeMillis() - t0) / 1000.0
    }

    fun startInboundListener() {
        inboundServer.start { transport ->
            handleInboundTransport(transport)
        }
    }

    fun disconnectPeer(peerId: String) {
        activeSessions.remove(peerId)?.close()
        _connectedPeerIds.value = activeSessions.keys.toSet()
    }

    fun stopAll() {
        inboundServer.stop()
        directInboundServer.stop()
        lanShareManager.stopAll()
        activeSessions.values.forEach { it.close() }
        activeSessions.clear()
        _connectedPeerIds.value = emptySet()
    }

    suspend fun connectToPeer(
        peerId: String,
        targetOnion: String? = null,
        targetPublicKeyBase64: String? = null
    ): DuplexSession {
        val mutex = dialMutexes.computeIfAbsent(peerId) { Mutex() }
        return mutex.withLock {
            activeSessions[peerId]?.takeIf { it.isOpen }?.let { return@withLock it }
            val peer = peerRepository.getPeer(peerId)
                ?: error("Unknown peer: $peerId")
            val onion = targetOnion ?: peer.currentOnionAddress
            val socket = socksConnector.connectOnion(
                onionAddress = onion,
                port = OnionServiceManager.VIRTUAL_PORT,
                isolationKey = peerId
            )
            val transport = LocalSocketTransport(socket)
            performMutualAuthAndOpenSession(
                transport = transport,
                expectedPeerId = peerId,
                expectedPubKeyBase64 = targetPublicKeyBase64 ?: peer.identityPublicKey,
                isInitiator = true,
                replaceExisting = false
            )
        }
    }

    /**
     * Replaces an existing session ONLY after the replacement session is established.
     */
    fun promoteReplacementSession(peerId: String, replacement: DuplexSession) {
        val old = activeSessions.put(peerId, replacement)
        _connectedPeerIds.value = activeSessions.keys.toSet()
        old?.close(sendDisconnect = true)
    }

    suspend fun sendData(peerId: String, payload: ByteArray, type: FrameType = FrameType.DATA): Boolean {
        val session = activeSessions[peerId] ?: return false
        return session.send(type, payload)
    }

    @Volatile
    private var inboundIdentityUpdateHandler: (suspend (ByteArray) -> Unit)? = null

    fun setInboundIdentityUpdateHandler(handler: suspend (ByteArray) -> Unit) {
        inboundIdentityUpdateHandler = handler
    }

    /**
     * Delivers a signed IDENTITY_UPDATE even when no encrypted session exists yet (e.g. after rotating
     * the local Ed25519 key while the peer was offline). The update itself is signed with the old key.
     */
    suspend fun sendSignedIdentityUpdate(peerId: String, payload: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (sendData(peerId, payload, FrameType.IDENTITY_UPDATE)) {
            return@withContext true
        }
        val peer = peerRepository.getPeer(peerId) ?: return@withContext false
        if (!peer.currentOnionAddress.endsWith(".onion")) return@withContext false
        runCatching {
            val socket = socksConnector.connectOnion(
                onionAddress = peer.currentOnionAddress,
                port = OnionServiceManager.VIRTUAL_PORT,
                isolationKey = peerId,
                connectTimeoutMs = 30_000,
                readTimeoutAfterConnectMs = 15_000
            )
            LocalSocketTransport(socket).use { transport ->
                val frame = BinaryFrame(
                    type = FrameType.IDENTITY_UPDATE,
                    sessionId = ByteArray(16),
                    sequenceNumber = 1L,
                    payload = payload
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, frame)
                val ack = BinaryFrameCodec.readFrame(transport.inputStream)
                ack.type == FrameType.ACK
            }
        }.getOrDefault(false)
    }

    fun hasActiveSession(peerId: String): Boolean = activeSessions[peerId]?.isOpen == true

    private suspend fun handleInboundTransport(transport: StreamTransport) {
        try {
            AuditLogger.tor("InboundRx", "Inbound Tor stream accepted")
            val localIdentity = identityManager.getOrCreateIdentity()
            val first = try {
                BinaryFrameCodec.readFrame(transport.inputStream)
            } catch (_: java.io.EOFException) {
                AuditLogger.d("InboundRx", "Inbound stream closed before first frame (probe/self-test)")
                runCatching { transport.close() }
                return
            }
            AuditLogger.traffic("InboundRx", "Received ${first.type.name} (${first.payload.size}B)")

            if (first.type == FrameType.PAIRING_REQUEST) {
                val (respType, respPayload) = pairingManager.handleInboundPairingRequest(first.payload)
                val respFrame = BinaryFrame(
                    type = respType,
                    sessionId = ByteArray(16),
                    sequenceNumber = 1L,
                    payload = respPayload
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, respFrame)
                runCatching { transport.close() }
                return
            }

            if (first.type == FrameType.IDENTITY_UPDATE) {
                val handler = inboundIdentityUpdateHandler
                val ackType = if (handler != null && runCatching { handler(first.payload) }.isSuccess) {
                    FrameType.ACK
                } else {
                    FrameType.ERROR
                }
                val respFrame = BinaryFrame(
                    type = ackType,
                    sessionId = ByteArray(16),
                    sequenceNumber = 1L,
                    payload = ByteArray(0)
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, respFrame)
                runCatching { transport.close() }
                return
            }

            require(first.type == FrameType.HANDSHAKE && first.payload.size >= 64) {
                "Invalid inbound handshake"
            }
            val remoteEphPub = first.payload.copyOfRange(0, 32)
            val remoteIdPub = first.payload.copyOfRange(32, 64)
            val remotePeerId = IdentityCrypto.deriveDeviceId(remoteIdPub)
            val remotePubB64 = IdentityCrypto.encodeBase64(remoteIdPub)
            val peer = peerRepository.getPeer(remotePeerId)
                ?: peerRepository.getPeerByPublicKey(remotePubB64)
                ?: throw SecurityException("Rejected unauthenticated peer")
            val canonicalPeerId = peer.peerId

            val localEph = SessionCrypto.generateEphemeralX25519()
            val sig = identityManager.signWithDeviceIdentity(localEph.publicKey + remoteEphPub)
            val reply = BinaryFrame(
                type = FrameType.AUTHENTICATION,
                sessionId = ByteArray(16),
                sequenceNumber = 1L,
                payload = localEph.publicKey + localIdentity.publicKeyBytes + sig
            )
            BinaryFrameCodec.writeFrame(transport.outputStream, reply)

            val keys = try {
                SessionCrypto.deriveSessionKeys(
                    localPrivateKey = localEph.privateKey,
                    remotePublicKey = remoteEphPub,
                    salt = remoteIdPub + localIdentity.publicKeyBytes,
                    isInitiator = false
                )
            } finally {
                KeystoreManager.zeroize(localEph.privateKey)
            }

            lateinit var session: DuplexSession
            session = DuplexSession(canonicalPeerId, transport, keys) { closedId ->
                if (activeSessions.remove(closedId, session)) {
                    lanShareManager.onPeerDisconnected(closedId)
                }
                sessionObserverJobs.remove(session)?.cancel()
                _connectedPeerIds.value = activeSessions.keys.toSet()
            }
            session.start()
            promoteReplacementSession(canonicalPeerId, session)
            observeSessionFrames(session)
            recordSessionInDb(canonicalPeerId, keys.sessionId)
        } catch (t: Throwable) {
            AuditLogger.w("ConnectionMgr", "Inbound connection rejected", t)
            runCatching { transport.close() }
        }
    }

    private suspend fun performMutualAuthAndOpenSession(
        transport: StreamTransport,
        expectedPeerId: String,
        expectedPubKeyBase64: String,
        isInitiator: Boolean,
        replaceExisting: Boolean
    ): DuplexSession {
        val localIdentity = identityManager.getOrCreateIdentity()
        val localEph = SessionCrypto.generateEphemeralX25519()
        return try {
            val hs = BinaryFrame(
                type = FrameType.HANDSHAKE,
                sessionId = ByteArray(16),
                sequenceNumber = 1L,
                payload = localEph.publicKey + localIdentity.publicKeyBytes
            )
            BinaryFrameCodec.writeFrame(transport.outputStream, hs)

            val reply = BinaryFrameCodec.readFrame(transport.inputStream)
            require(reply.type == FrameType.AUTHENTICATION && reply.payload.size > 64) {
                "Invalid authentication frame"
            }
            val remoteEphPub = reply.payload.copyOfRange(0, 32)
            val remoteIdPub = reply.payload.copyOfRange(32, 64)
            val remoteSig = reply.payload.copyOfRange(64, reply.payload.size)

            val expectedPub = IdentityCrypto.decodeBase64(expectedPubKeyBase64)
            require(remoteIdPub.contentEquals(expectedPub)) { "Peer identity mismatch" }
            require(IdentityCrypto.verify(expectedPub, remoteEphPub + localEph.publicKey, remoteSig)) {
                "Peer authentication signature invalid"
            }

            val keys = SessionCrypto.deriveSessionKeys(
                localPrivateKey = localEph.privateKey,
                remotePublicKey = remoteEphPub,
                salt = localIdentity.publicKeyBytes + remoteIdPub,
                isInitiator = isInitiator
            )

            lateinit var session: DuplexSession
            session = DuplexSession(expectedPeerId, transport, keys) { closedId ->
                if (activeSessions.remove(closedId, session)) {
                    lanShareManager.onPeerDisconnected(closedId)
                }
                sessionObserverJobs.remove(session)?.cancel()
                _connectedPeerIds.value = activeSessions.keys.toSet()
            }
            session.start()
            if (replaceExisting || !activeSessions.containsKey(expectedPeerId)) {
                promoteReplacementSession(expectedPeerId, session)
            }
            observeSessionFrames(session)
            recordSessionInDb(expectedPeerId, keys.sessionId)
            session
        } finally {
            KeystoreManager.zeroize(localEph.privateKey)
        }
    }

    private fun observeSessionFrames(session: DuplexSession) {
        sessionObserverJobs[session]?.cancel()
        sessionObserverJobs[session] = scope.launch {
            session.inboundFrames.collect { frame ->
                val isLanShare = frame.type == FrameType.LAN_SHARE_CONTROL ||
                    frame.type == FrameType.LAN_SHARE_DATA ||
                    (frame.type == FrameType.DATA && LanShareManager.isLanSharePayload(frame.payload))
                if (isLanShare) {
                    runCatching {
                        lanShareManager.handleInboundFrame(session.peerId, frame.type, frame.payload)
                    }
                } else {
                    _incomingMessages.emit(IncomingPeerMessage(session.peerId, frame))
                }
            }
        }
    }

    private suspend fun recordSessionInDb(peerId: String, sessionIdBytes: ByteArray) {
        val now = System.currentTimeMillis()
        sessionRepository.upsert(
            SessionEntity(
                sessionId = IdentityCrypto.encodeBase64(sessionIdBytes),
                peerId = peerId,
                connectionStatus = ConnectionStatus.CONNECTED,
                createdAt = now,
                lastActivity = now,
                expiresAt = now + 24 * 60 * 60_000L
            )
        )
        peerRepository.updateLastSeen(peerId, now)
        if (lanShareManager.isEnabledForPeer(peerId)) {
            lanShareManager.sendOfferToPeer(peerId)
        }
    }
}
