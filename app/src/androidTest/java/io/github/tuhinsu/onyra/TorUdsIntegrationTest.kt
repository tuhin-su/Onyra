package io.github.tuhinsu.onyra

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.tor.TorControlClient
import io.github.tuhinsu.corecommunication.core.tor.TorManager
import io.github.tuhinsu.corecommunication.core.tor.TorStorageLayout
import io.github.tuhinsu.corecommunication.core.tor.UdsInboundServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TorUdsIntegrationTest {

    @Test
    fun torrcUsesUnixSocketsOnlyWithCookieAuthAndIsolation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val layout = TorStorageLayout(context)
        val torrc = layout.ensureInitialized()
        val text = torrc.readText()

        assertTrue(text.contains("SocksPort unix:"))
        assertTrue(text.contains("IsolateSOCKSAuth"))
        assertTrue(text.contains("ControlPort unix:"))
        assertTrue(text.contains("CookieAuthentication 1"))
        assertFalse(text.contains("0.0.0.0"))
    }

    @Test
    fun inboundListenerBindsLoopbackOnly() {
        val server = UdsInboundServer()
        server.start { it.close() }
        try {
            val target = server.torForwardTarget()
            assertTrue(target.startsWith("127.0.0.1:"))
        } finally {
            server.stop()
        }
    }

    @Ignore("Live Tor network round-trip depends on external relay latency; run manually when verifying live Tor")
    @Test
    fun liveTorOnionRoundTripOverSocks5AndLoopback() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val layout = TorStorageLayout(context)
        val control = TorControlClient()
        val tor = TorManager(context, layout, control)
        val inbound = UdsInboundServer()
        val received = CompletableDeferred<String>()

        inbound.start { transport ->
            val buf = ByteArray(4)
            transport.inputStream.read(buf)
            received.complete(String(buf, Charsets.UTF_8))
            transport.close()
        }

        try {
            tor.start()
            withTimeout(180_000L) {
                tor.bootstrapState.first { it is TorBootstrapState.Ready }
            }
            val onion = control.addOnion(
                privateKeySpec = "NEW:ED25519-V3",
                virtualPort = 9000,
                targetEndpoint = inbound.torForwardTarget()
            )
            // Wait for HSDir descriptor upload
            withTimeout(45_000L) {
                control.events.first {
                    it.contains("HS_DESC") && it.contains("UPLOADED") && it.contains(onion.serviceId)
                }
            }
            val socks = Socks5UdsConnector(layout)
            var sock: android.net.LocalSocket? = null
            var lastErr: Throwable? = null
            for (attempt in 1..3) {
                try {
                    sock = socks.connectOnion(onion.onionAddress, 9000, "test-peer", connectTimeoutMs = 60_000)
                    break
                } catch (t: Throwable) {
                    lastErr = t
                    kotlinx.coroutines.delay(4_000L)
                }
            }
            val connected = sock ?: throw (lastErr ?: IllegalStateException("Failed to connect"))
            connected.outputStream.write("PING".toByteArray(Charsets.UTF_8))
            connected.outputStream.flush()
            connected.close()

            val msg = withTimeout(15_000L) { received.await() }
            assertEquals("PING", msg)
        } finally {
            inbound.stop()
            tor.stop()
        }
    }
}
