package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.tor.TorManager
import io.github.tuhinsu.corecommunication.domain.CommQueueStatus
import io.github.tuhinsu.corecommunication.domain.CommunicationQueue
import io.github.tuhinsu.corecommunication.domain.ConnectionManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunicationQueueTest {

    @Test
    fun `exponential backoff caps at 60 seconds`() {
        assertEquals(5_000L, CommunicationQueue.backoffDelayMs(1))
        assertEquals(10_000L, CommunicationQueue.backoffDelayMs(2))
        assertEquals(20_000L, CommunicationQueue.backoffDelayMs(3))
        assertEquals(40_000L, CommunicationQueue.backoffDelayMs(4))
        assertEquals(60_000L, CommunicationQueue.backoffDelayMs(5))
        assertEquals(60_000L, CommunicationQueue.backoffDelayMs(10))
    }

    @Test
    fun `enqueue deduplicates peer and waits for Tor when bootstrapping`() {
        val bootstrapFlow = MutableStateFlow<TorBootstrapState>(TorBootstrapState.Bootstrapping(50, "Loading"))
        val torManager = mockk<TorManager> {
            every { bootstrapState } returns bootstrapFlow
        }
        val connectionManager = mockk<ConnectionManager> {
            every { isPeerConnected(any()) } returns false
            every { connectedPeerIds } returns MutableStateFlow(emptySet())
        }

        val queue = CommunicationQueue(torManager, connectionManager)
        queue.enqueue("peer-1", reason = "outbound_message")
        queue.enqueue("peer-1", reason = "manual_connect")

        val items = queue.items.value
        assertEquals(1, items.size)
        assertEquals("peer-1", items.first().peerId)
        assertEquals(CommQueueStatus.WAITING_FOR_TOR, items.first().status)

        queue.remove("peer-1")
        assertTrue(queue.items.value.isEmpty())
    }
}
