package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.tor.TorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class CommQueueStatus {
    WAITING_FOR_TOR,
    QUEUED,
    CONNECTING,
    RETRY_SCHEDULED,
    CONNECTED
}

data class CommQueueItem(
    val peerId: String,
    val reason: String,
    val status: CommQueueStatus,
    val attempts: Int = 0,
    val nextRetryAt: Long = 0L,
    val lastError: String? = null
)

/**
 * Serializes, deduplicates, and retries outbound Tor peer connection requests.
 * Prevents duplicate parallel Tor SOCKS5 rendezvous circuits to the same peer,
 * waits for Tor bootstrap readiness, and schedules exponential backoff retries.
 */
@Singleton
class CommunicationQueue @Inject constructor(
    private val torManager: TorManager,
    private val connectionManager: ConnectionManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val entries = ConcurrentHashMap<String, CommQueueItem>()
    private val activeDialPeers = ConcurrentHashMap.newKeySet<String>()
    private val dialPermits = Semaphore(permits = 2)
    private val kickChannel = Channel<Unit>(Channel.CONFLATED)

    private val _items = MutableStateFlow<List<CommQueueItem>>(emptyList())
    val items: StateFlow<List<CommQueueItem>> = _items.asStateFlow()

    init {
        startWorkerLoop()
        observeConnections()
    }

    fun enqueue(peerId: String, reason: String = "outbound", immediate: Boolean = true) {
        if (connectionManager.isPeerConnected(peerId)) {
            entries.remove(peerId)
            publish()
            return
        }
        val existing = entries[peerId]
        if (existing?.status == CommQueueStatus.CONNECTING) {
            return
        }
        if (!immediate &&
            existing?.status == CommQueueStatus.RETRY_SCHEDULED &&
            existing.nextRetryAt > System.currentTimeMillis()
        ) {
            return
        }
        val isTorReady = torManager.bootstrapState.value is TorBootstrapState.Ready
        val nextStatus = if (!isTorReady) CommQueueStatus.WAITING_FOR_TOR else CommQueueStatus.QUEUED
        entries[peerId] = CommQueueItem(
            peerId = peerId,
            reason = reason,
            status = nextStatus,
            attempts = if (immediate) 0 else (existing?.attempts ?: 0),
            nextRetryAt = 0L,
            lastError = existing?.lastError
        )
        AuditLogger.tor("CommQueue", "Enqueued ${peerId.take(8)}… ($reason, $nextStatus)")
        publish()
        kickChannel.trySend(Unit)
    }

    fun retryAllNow() {
        entries.keys.forEach { peerId ->
            val cur = entries[peerId] ?: return@forEach
            if (cur.status == CommQueueStatus.RETRY_SCHEDULED || cur.status == CommQueueStatus.WAITING_FOR_TOR) {
                entries[peerId] = cur.copy(status = CommQueueStatus.QUEUED, nextRetryAt = 0L)
            }
        }
        publish()
        kickChannel.trySend(Unit)
    }

    fun remove(peerId: String) {
        entries.remove(peerId)
        publish()
    }

    private fun startWorkerLoop() {
        scope.launch {
            while (true) {
                if (torManager.bootstrapState.value !is TorBootstrapState.Ready) {
                    markAllWaitingForTor()
                    torManager.bootstrapState.first { it is TorBootstrapState.Ready }
                    promoteWaitingToQueued()
                }

                val now = System.currentTimeMillis()
                val due = entries.values.filter {
                    (it.status == CommQueueStatus.QUEUED ||
                        it.status == CommQueueStatus.WAITING_FOR_TOR ||
                        it.status == CommQueueStatus.RETRY_SCHEDULED) &&
                        it.nextRetryAt <= now
                }

                due.forEach { item ->
                    launchDial(item.peerId)
                }

                val nextWakeMs = entries.values
                    .filter { it.status == CommQueueStatus.RETRY_SCHEDULED && it.nextRetryAt > System.currentTimeMillis() }
                    .minOfOrNull { (it.nextRetryAt - System.currentTimeMillis()).coerceAtLeast(250L) }

                if (nextWakeMs != null) {
                    withTimeoutOrNull(nextWakeMs) {
                        kickChannel.receive()
                    }
                } else {
                    kickChannel.receive()
                }
            }
        }
    }

    private fun launchDial(peerId: String) {
        val current = entries[peerId] ?: return
        if (current.status == CommQueueStatus.CONNECTING) return
        if (!activeDialPeers.add(peerId)) return
        if (connectionManager.isPeerConnected(peerId)) {
            activeDialPeers.remove(peerId)
            entries.remove(peerId)
            publish()
            return
        }

        scope.launch {
            try {
                dialPermits.withPermit {
                    if (connectionManager.isPeerConnected(peerId)) {
                        entries.remove(peerId)
                        publish()
                        return@withPermit
                    }
                    val latest = entries[peerId] ?: return@withPermit
                    val attempt = latest.attempts + 1
                    entries[peerId] = latest.copy(
                        status = CommQueueStatus.CONNECTING,
                        attempts = attempt
                    )
                    publish()

                    AuditLogger.tor("CommQueue", "Dialing ${peerId.take(8)}… (attempt #$attempt)")
                    val result = runCatching { connectionManager.connectToPeer(peerId) }
                    if (result.isSuccess) {
                        entries.remove(peerId)
                        AuditLogger.tor("CommQueue", "Connected ${peerId.take(8)}… on attempt #$attempt")
                    } else {
                        val delayMs = backoffDelayMs(attempt)
                        val err = result.exceptionOrNull()?.message ?: "Tor connect failed"
                        entries[peerId] = CommQueueItem(
                            peerId = peerId,
                            reason = latest.reason,
                            status = CommQueueStatus.RETRY_SCHEDULED,
                            attempts = attempt,
                            nextRetryAt = System.currentTimeMillis() + delayMs,
                            lastError = err
                        )
                        AuditLogger.w(
                            "CommQueue",
                            "Dial failed for ${peerId.take(8)}… (#$attempt), retry in ${delayMs / 1000}s: $err"
                        )
                    }
                    publish()
                    kickChannel.trySend(Unit)
                }
            } finally {
                activeDialPeers.remove(peerId)
            }
        }
    }

    private fun observeConnections() {
        scope.launch {
            connectionManager.connectedPeerIds.collect { connected ->
                var changed = false
                connected.forEach { peerId ->
                    if (entries.remove(peerId) != null) changed = true
                }
                if (changed) publish()
            }
        }
    }

    private fun markAllWaitingForTor() {
        var changed = false
        entries.forEach { (peerId, item) ->
            if (item.status == CommQueueStatus.QUEUED || item.status == CommQueueStatus.RETRY_SCHEDULED) {
                entries[peerId] = item.copy(status = CommQueueStatus.WAITING_FOR_TOR)
                changed = true
            }
        }
        if (changed) publish()
    }

    private fun promoteWaitingToQueued() {
        var changed = false
        entries.forEach { (peerId, item) ->
            if (item.status == CommQueueStatus.WAITING_FOR_TOR) {
                entries[peerId] = item.copy(status = CommQueueStatus.QUEUED, nextRetryAt = 0L)
                changed = true
            }
        }
        if (changed) publish()
    }

    private fun publish() {
        _items.value = entries.values.sortedBy { it.nextRetryAt }
    }

    companion object {
        fun backoffDelayMs(attempt: Int): Long {
            val safeAttempt = attempt.coerceAtLeast(1)
            val exp = 1L shl (safeAttempt - 1).coerceAtMost(4)
            return (5_000L * exp).coerceAtMost(60_000L)
        }
    }
}
