package io.github.tuhinsu.onyra

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tuhinsu.onyra.core.tor.TorStorageLayout
import io.github.tuhinsu.onyra.core.tor.UdsInboundServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
