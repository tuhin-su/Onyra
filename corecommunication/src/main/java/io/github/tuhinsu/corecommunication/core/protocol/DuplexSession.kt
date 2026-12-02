package io.github.tuhinsu.corecommunication.core.protocol

import io.github.tuhinsu.corecommunication.core.crypto.DerivedSessionKeys
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.StreamTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.EOFException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

/**
 * Bidirectional authenticated & encrypted duplex session over a Tor stream.
 */
class DuplexSession(
    val peerId: String,
    private val transport: StreamTransport,
    private val keys: DerivedSessionKeys,
    private val onClosed: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outboundQueue = Channel<Pair<FrameType, ByteArray>>(capacity = 64)
    private val txSeq = AtomicLong(1L)
    private val lastRxSeq = AtomicLong(0L)
    private val random = SecureRandom()

    private val _inboundFrames = MutableSharedFlow<BinaryFrame>(extraBufferCapacity = 64)
    val inboundFrames: SharedFlow<BinaryFrame> = _inboundFrames.asSharedFlow()

    @Volatile
    var isOpen: Boolean = true
        private set

    private var readerJob: Job? = null
    private var writerJob: Job? = null
    private var heartbeatJob: Job? = null

    fun start() {
        readerJob = scope.launch { readLoop() }
        writerJob = scope.launch { writeLoop() }
        heartbeatJob = scope.launch { heartbeatLoop() }
    }

    suspend fun send(type: FrameType, payload: ByteArray): Boolean {
        if (!isOpen) return false
        outboundQueue.send(type to payload)
        return true
    }

    private suspend fun writeLoop() {
        try {
            for ((type, payload) in outboundQueue) {
                if (!isOpen) break
                val seq = txSeq.getAndIncrement()
                val frame = BinaryFrame(
                    type = type,
                    sessionId = keys.sessionId,
                    sequenceNumber = seq,
                    payload = payload
                )
                BinaryFrameCodec.writeFrame(transport.outputStream, frame, keys.txKey)
                if (type != FrameType.HEARTBEAT) {
                    AuditLogger.traffic("DuplexTx", "Sent ${type.name} (${payload.size}B) to ${peerId.take(8)}")
                }
            }
        } catch (t: Throwable) {
            if (isOpen) AuditLogger.w("DuplexSession", "Write loop error", t)
            close()
        }
    }

    private suspend fun readLoop() {
        try {
            while (isOpen && scope.isActive) {
                val frame = BinaryFrameCodec.readFrame(transport.inputStream, keys.rxKey)
                if (!frame.sessionId.contentEquals(keys.sessionId)) {
                    AuditLogger.security("SessionGuard", "Dropped frame with mismatched sessionId from ${peerId.take(8)}")
                    continue
                }
                val prev = lastRxSeq.get()
                if (frame.sequenceNumber <= prev) {
                    AuditLogger.security("ReplayGuard", "Dropped duplicate/replayed seq ${frame.sequenceNumber} from ${peerId.take(8)}")
                    continue
                }
                lastRxSeq.set(frame.sequenceNumber)
                if (frame.type != FrameType.HEARTBEAT) {
                    AuditLogger.traffic("DuplexRx", "Received ${frame.type.name} (${frame.payload.size}B) from ${peerId.take(8)}")
                }

                when (frame.type) {
                    FrameType.HEARTBEAT -> {
                        // Alive signal
                    }
                    FrameType.DISCONNECT -> {
                        AuditLogger.i("DuplexSession", "Peer requested graceful disconnect")
                        close(sendDisconnect = false)
                        break
                    }
                    else -> {
                        if (frame.type == FrameType.DATA || frame.type == FrameType.IDENTITY_UPDATE) {
                            outboundQueue.trySend(
                                FrameType.ACK to java.nio.ByteBuffer.allocate(8).putLong(frame.sequenceNumber).array()
                            )
                        }
                        _inboundFrames.emit(frame)
                    }
                }
            }
        } catch (_: EOFException) {
            close(sendDisconnect = false)
        } catch (t: Throwable) {
            if (isOpen) AuditLogger.w("DuplexSession", "Read loop error", t)
            close(sendDisconnect = false)
        }
    }

    private suspend fun heartbeatLoop() {
        while (isOpen && scope.isActive) {
            // Jittered heartbeat (20s - 35s) to reduce timing fingerprinting
            val jitterMs = 20_000L + random.nextInt(15_000)
            delay(jitterMs)
            if (isOpen) {
                outboundQueue.trySend(FrameType.HEARTBEAT to ByteArray(0))
            }
        }
    }

    @Synchronized
    fun close(sendDisconnect: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        heartbeatJob?.cancel()
        writerJob?.cancel()
        readerJob?.cancel()
        outboundQueue.close()
        onClosed(peerId)
        if (sendDisconnect) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    withTimeoutOrNull(750L) {
                        val frame = BinaryFrame(
                            type = FrameType.DISCONNECT,
                            sessionId = keys.sessionId,
                            sequenceNumber = txSeq.getAndIncrement(),
                            payload = ByteArray(0)
                        )
                        BinaryFrameCodec.writeFrame(transport.outputStream, frame, keys.txKey)
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { transport.close() }
                    KeystoreManager.zeroize(keys.txKey, keys.rxKey)
                    scope.cancel()
                }
            }
        } else {
            runCatching { transport.close() }
            KeystoreManager.zeroize(keys.txKey, keys.rxKey)
            scope.cancel()
        }
    }
}
