package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.domain.ChatWireCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingCodecTest {

    @Test
    fun `encode and decode preserves message id timestamp and unicode text`() {
        val bytes = ChatWireCodec.encode(
            id = "msg-123",
            timestamp = 1700000000123L,
            text = "Hello Tor v3 🔐\nLine 2"
        )
        val decoded = ChatWireCodec.decode(bytes, fallbackTimestamp = 999L)
        assertEquals("msg-123", decoded.id)
        assertEquals(1700000000123L, decoded.timestamp)
        assertEquals("Hello Tor v3 🔐\nLine 2", decoded.text)
    }

    @Test
    fun `decode falls back cleanly for legacy plain UTF-8 payloads`() {
        val bytes = "Legacy plain message".toByteArray(Charsets.UTF_8)
        val decoded = ChatWireCodec.decode(bytes, fallbackTimestamp = 4242L)
        assertTrue(decoded.id.isNotBlank())
        assertEquals(4242L, decoded.timestamp)
        assertEquals("Legacy plain message", decoded.text)
    }
}
