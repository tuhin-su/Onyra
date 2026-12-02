package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.network.P2pNodeAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pNodeAddressTest {

    @Test
    fun `parses host and port`() {
        val parsed = P2pNodeAddress.parse("203.0.113.10:4001")
        assertEquals("203.0.113.10", parsed.host)
        assertEquals(4001, parsed.port)
        assertNull(parsed.peerId)
        assertFalse(parsed.isDnsAddr)
        assertEquals("203.0.113.10:4001", parsed.tcpEndpoint)
    }

    @Test
    fun `parses ip4 tcp p2p multiaddr`() {
        val raw = "/ip4/203.0.113.10/tcp/4001/p2p/QmNnooDu7bfjPFoTZYxMNLWUQJyrVwtbZg5gBMjTezGAJN"
        val parsed = P2pNodeAddress.parse(raw)
        assertEquals("203.0.113.10", parsed.host)
        assertEquals(4001, parsed.port)
        assertEquals("QmNnooDu7bfjPFoTZYxMNLWUQJyrVwtbZg5gBMjTezGAJN", parsed.peerId)
        assertEquals("203.0.113.10:4001", parsed.tcpEndpoint)
    }

    @Test
    fun `parses dnsaddr p2p multiaddr`() {
        val raw = "/dnsaddr/bootstrap.libp2p.io/p2p/QmNnooDu7bfjPFoTZYxMNLWUQJyrVwtbZg5gBMjTezGAJN"
        val parsed = P2pNodeAddress.parse(raw)
        assertEquals("bootstrap.libp2p.io", parsed.host)
        assertNull(parsed.port)
        assertTrue(parsed.isDnsAddr)
        assertEquals("QmNnooDu7bfjPFoTZYxMNLWUQJyrVwtbZg5gBMjTezGAJN", parsed.peerId)
        assertNull(parsed.tcpEndpoint)
    }

    @Test
    fun `rejects invalid addresses`() {
        assertThrows(IllegalArgumentException::class.java) { P2pNodeAddress.parse("") }
        assertThrows(IllegalArgumentException::class.java) { P2pNodeAddress.parse("invalid-no-port") }
        assertThrows(IllegalArgumentException::class.java) { P2pNodeAddress.parse("/ip4/1.2.3.4/udp/4001") }
        assertThrows(IllegalArgumentException::class.java) { P2pNodeAddress.parse("1.2.3.4:99999") }
    }
}
