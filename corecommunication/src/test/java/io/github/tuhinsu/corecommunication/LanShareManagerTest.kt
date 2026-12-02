package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.LanSharePeerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanShareManagerTest {

    @Test
    fun `assignVirtualIp generates deterministic CGNAT 100_64_x_y address`() {
        val ip1 = LanShareManager.assignVirtualIp("peer-abc-123")
        val ip2 = LanShareManager.assignVirtualIp("peer-abc-123")
        assertEquals(ip1, ip2)
        val parts = ip1.split(".").map { it.toInt() }
        assertEquals(4, parts.size)
        assertEquals(100, parts[0])
        assertTrue(parts[1] in 64..127)
        assertTrue(parts[2] in 1..254)
        assertTrue(parts[3] in 1..254)
    }

    @Test
    fun `isTargetAllowed enforces single IPs, host_port, and CIDR ranges`() {
        val allowlist = "192.168.42.10:8080, 10.0.0.0/24, 172.16.5.4"
        assertTrue(LanShareManager.isTargetAllowed(allowlist, "192.168.42.10", 8080))
        assertFalse(LanShareManager.isTargetAllowed(allowlist, "192.168.42.10", 9090))
        assertTrue(LanShareManager.isTargetAllowed(allowlist, "10.0.0.55", 22))
        assertFalse(LanShareManager.isTargetAllowed(allowlist, "10.0.1.55", 22))
        assertTrue(LanShareManager.isTargetAllowed(allowlist, "172.16.5.4", 443))
        assertFalse(LanShareManager.isTargetAllowed(allowlist, "8.8.8.8", 53))
    }

    @Test
    fun `onPeerDisconnected clears remote offers and forwards`() {
        val mgr = LanShareManager()
        mgr.loadConfigs(listOf(LanSharePeerConfig(peerId = "p1", enabled = true, sharedTargetsRaw = "127.0.0.1:8080", virtualIp = "100.64.1.2")))
        mgr.onPeerDisconnected("p1")
        assertTrue(mgr.remoteOffers.value.isEmpty())
        assertTrue(mgr.activeForwards.value.isEmpty())
    }

    @Test
    fun `encryptAesGcm and decryptAesGcm round-trip and reject tampered AAD`() {
        val key = ByteArray(32) { (it + 1).toByte() }
        val aad = "stream-123".toByteArray()
        val msg = "GET / HTTP/1.1\r\nHost: 100.64.1.2\r\n\r\n".toByteArray()
        val encrypted = LanShareManager.encryptAesGcm(key, msg, aad)
        val decrypted = LanShareManager.decryptAesGcm(key, encrypted, aad)
        assertTrue(msg.contentEquals(decrypted))

        var tampered = false
        try {
            LanShareManager.decryptAesGcm(key, encrypted, "wrong-stream".toByteArray())
        } catch (_: Throwable) {
            tampered = true
        }
        assertTrue(tampered)
    }
}
