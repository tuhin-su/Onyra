package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.SessionCrypto
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrame
import io.github.tuhinsu.corecommunication.core.protocol.BinaryFrameCodec
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BinaryFrameCodecTest {
    @Test
    fun encryptedFrameRoundTripsCleanly() {
        val alice = SessionCrypto.generateEphemeralX25519()
        val bob = SessionCrypto.generateEphemeralX25519()
        val salt = ByteArray(16) { 0x42 }
        val aliceKeys = SessionCrypto.deriveSessionKeys(alice.privateKey, bob.publicKey, salt, true)
        val bobKeys = SessionCrypto.deriveSessionKeys(bob.privateKey, alice.publicKey, salt, false)

        val frame = BinaryFrame(
            type = FrameType.DATA,
            sessionId = aliceKeys.sessionId,
            sequenceNumber = 7L,
            payload = "hello-onyra-tor".toByteArray()
        )
        val out = ByteArrayOutputStream()
        BinaryFrameCodec.writeFrame(out, frame, aliceKeys.txKey)

        val decoded = BinaryFrameCodec.readFrame(ByteArrayInputStream(out.toByteArray()), bobKeys.rxKey)
        assertEquals(FrameType.DATA, decoded.type)
        assertEquals(7L, decoded.sequenceNumber)
        assertArrayEquals(frame.payload, decoded.payload)
    }
}
