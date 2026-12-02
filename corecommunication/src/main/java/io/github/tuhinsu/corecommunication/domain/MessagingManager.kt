package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.data.db.entity.MessageEntity
import io.github.tuhinsu.corecommunication.data.db.entity.MessageStatus
import io.github.tuhinsu.corecommunication.data.repository.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class IncomingChatEvent(
    val messageId: String,
    val peerId: String,
    val text: String,
    val timestamp: Long
)

data class DecodedChatPayload(
    val id: String,
    val timestamp: Long,
    val text: String
)

@Serializable
private data class WireChatEnvelope(
    val id: String,
    val ts: Long,
    val text: String
)

object ChatWireCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(id: String, timestamp: Long, text: String): ByteArray {
        return json.encodeToString(WireChatEnvelope(id = id, ts = timestamp, text = text))
            .toByteArray(Charsets.UTF_8)
    }

    fun decode(payload: ByteArray, fallbackTimestamp: Long = System.currentTimeMillis()): DecodedChatPayload {
        val raw = String(payload, Charsets.UTF_8)
        if (raw.startsWith("{")) {
            runCatching {
                val env = json.decodeFromString<WireChatEnvelope>(raw)
                if (env.id.isNotBlank()) {
                    return DecodedChatPayload(id = env.id, timestamp = env.ts, text = env.text)
                }
            }
        }
        return DecodedChatPayload(
            id = UUID.randomUUID().toString(),
            timestamp = fallbackTimestamp,
            text = raw
        )
    }
}

@Singleton
class MessagingManager @Inject constructor(
    private val messageRepository: MessageRepository,
    private val connectionManager: ConnectionManager,
    private val communicationQueue: CommunicationQueue,
    private val lanShareManager: LanShareManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peerFlushMutexes = ConcurrentHashMap<String, Mutex>()
    private var previousConnectedPeers: Set<String> = emptySet()

    @Volatile
    private var activeChatPeerId: String? = null

    private val _incomingChatEvents = MutableSharedFlow<IncomingChatEvent>(extraBufferCapacity = 64)
    val incomingChatEvents: SharedFlow<IncomingChatEvent> = _incomingChatEvents.asSharedFlow()

    init {
        recoverAndEnqueuePending()
        observeInboundFrames()
        observePeerConnections()
        startBackgroundQueueSeekLoop()
    }

    fun setActiveChatPeer(peerId: String?) {
        activeChatPeerId = peerId
        if (peerId != null && !connectionManager.isPeerConnected(peerId)) {
            communicationQueue.enqueue(peerId, reason = "chat_open", immediate = true)
        }
    }

    fun observeAllMessages(): Flow<List<MessageEntity>> = messageRepository.observeAll()

    fun observeMessagesForPeer(peerId: String): Flow<List<MessageEntity>> =
        messageRepository.observeForPeer(peerId)

    fun observeQueuedCount(): Flow<Int> = messageRepository.observeQueuedCount()

    suspend fun sendMessage(peerId: String, text: String): MessageEntity? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        val entity = MessageEntity(
            id = UUID.randomUUID().toString(),
            peerId = peerId,
            text = trimmed,
            isOutgoing = true,
            status = MessageStatus.QUEUED,
            timestamp = System.currentTimeMillis()
        )
        messageRepository.upsert(entity)
        AuditLogger.traffic("Messaging", "Queued outbound msg (${trimmed.length}c) for ${peerId.take(8)}…")

        scope.launch {
            flushPendingForPeer(peerId, connectIfOffline = true)
        }
        return entity
    }

    suspend fun retryMessage(messageId: String) {
        val msg = messageRepository.getById(messageId) ?: return
        if (!msg.isOutgoing) return
        messageRepository.updateStatus(msg.id, MessageStatus.QUEUED)
        flushPendingForPeer(msg.peerId, connectIfOffline = true)
    }

    suspend fun flushAllQueued() {
        val peers = messageRepository.getPeersWithPendingMessages()
        peers.forEach { peerId ->
            if (connectionManager.isPeerConnected(peerId)) {
                flushPendingForPeer(peerId, connectIfOffline = false)
            } else {
                communicationQueue.enqueue(peerId, reason = "manual_flush", immediate = true)
            }
        }
        communicationQueue.retryAllNow()
    }

    suspend fun flushPendingForPeer(peerId: String, connectIfOffline: Boolean = false) {
        val mutex = peerFlushMutexes.getOrPut(peerId) { Mutex() }
        mutex.withLock {
            val pending = messageRepository.getPendingForPeer(peerId)
            if (pending.isEmpty()) return@withLock

            if (!connectionManager.isPeerConnected(peerId)) {
                if (connectIfOffline) {
                    communicationQueue.enqueue(peerId, reason = "outbound_message", immediate = true)
                }
                return@withLock
            }

            var allSent = true
            for (msg in pending) {
                messageRepository.updateStatus(msg.id, MessageStatus.SENDING)
                val payload = ChatWireCodec.encode(msg.id, msg.timestamp, msg.text)
                val sent = connectionManager.sendData(peerId, payload, FrameType.DATA)
                if (sent) {
                    messageRepository.updateStatus(msg.id, MessageStatus.SENT)
                    AuditLogger.traffic("Messaging", "Tx msg (${msg.text.length}c) to ${peerId.take(8)}…")
                } else {
                    allSent = false
                    messageRepository.updateStatus(msg.id, MessageStatus.QUEUED)
                    communicationQueue.enqueue(peerId, reason = "tx_retry", immediate = true)
                    AuditLogger.w("Messaging", "Tx failed; re-queued msg for ${peerId.take(8)}…")
                    break
                }
            }

            // Background send-then-disconnect when chat is not open and no LAN Share is active
            val hasLanShare = lanShareManager.isEnabledForPeer(peerId) ||
                lanShareManager.remoteOffers.value.containsKey(peerId)
            if (allSent && activeChatPeerId != peerId && !hasLanShare) {
                delay(1_500L)
                if (activeChatPeerId != peerId &&
                    messageRepository.getPendingForPeer(peerId).isEmpty() &&
                    !lanShareManager.isEnabledForPeer(peerId) &&
                    !lanShareManager.remoteOffers.value.containsKey(peerId)
                ) {
                    connectionManager.disconnectPeer(peerId)
                    AuditLogger.tor("Messaging", "Background flush complete; disconnected ${peerId.take(8)}…")
                }
            }
        }
    }

    private fun startBackgroundQueueSeekLoop() {
        scope.launch {
            while (true) {
                delay(45_000L)
                runCatching {
                    val pendingPeers = messageRepository.getPeersWithPendingMessages()
                    pendingPeers.forEach { peerId ->
                        if (connectionManager.isPeerConnected(peerId)) {
                            flushPendingForPeer(peerId, connectIfOffline = false)
                        } else {
                            communicationQueue.enqueue(peerId, reason = "bg_queue_seek", immediate = false)
                        }
                    }
                }
            }
        }
    }

    private fun recoverAndEnqueuePending() {
        scope.launch {
            runCatching {
                messageRepository.recoverStuckSending()
                val peers = messageRepository.getPeersWithPendingMessages()
                peers.forEach { peerId ->
                    communicationQueue.enqueue(peerId, reason = "startup_recovery", immediate = false)
                }
            }
        }
    }

    private fun observeInboundFrames() {
        scope.launch {
            connectionManager.incomingMessages.collect { incoming ->
                when (incoming.frame.type) {
                    FrameType.DATA -> handleIncomingData(incoming.peerId, incoming.frame.payload)
                    FrameType.ACK -> handleIncomingAck(incoming.peerId, incoming.frame.payload)
                    else -> Unit
                }
            }
        }
    }

    private suspend fun handleIncomingData(peerId: String, payload: ByteArray) {
        if (LanShareManager.isLanSharePayload(payload)) return
        val decoded = ChatWireCodec.decode(payload)
        val inserted = messageRepository.insertIfAbsent(
            MessageEntity(
                id = decoded.id,
                peerId = peerId,
                text = decoded.text,
                isOutgoing = false,
                status = MessageStatus.DELIVERED,
                timestamp = decoded.timestamp
            )
        )
        if (inserted) {
            _incomingChatEvents.tryEmit(
                IncomingChatEvent(
                    messageId = decoded.id,
                    peerId = peerId,
                    text = decoded.text,
                    timestamp = decoded.timestamp
                )
            )
        }
        val ackSent = connectionManager.sendData(
            peerId = peerId,
            payload = decoded.id.toByteArray(Charsets.UTF_8),
            type = FrameType.ACK
        )
        AuditLogger.traffic(
            "Messaging",
            "Rx msg (${decoded.text.length}c, new=$inserted) from ${peerId.take(8)}… (ACK=$ackSent)"
        )
    }

    private suspend fun handleIncomingAck(peerId: String, payload: ByteArray) {
        val msgId = String(payload, Charsets.UTF_8).trim()
        if (msgId.isEmpty()) return
        messageRepository.updateStatus(msgId, MessageStatus.DELIVERED)
        AuditLogger.traffic("Messaging", "Rx delivery ACK from ${peerId.take(8)}…")
    }

    private fun observePeerConnections() {
        scope.launch {
            connectionManager.connectedPeerIds.collect { current ->
                val newlyConnected = current - previousConnectedPeers
                previousConnectedPeers = current
                newlyConnected.forEach { peerId ->
                    launch { flushPendingForPeer(peerId, connectIfOffline = false) }
                }
            }
        }
    }
}
