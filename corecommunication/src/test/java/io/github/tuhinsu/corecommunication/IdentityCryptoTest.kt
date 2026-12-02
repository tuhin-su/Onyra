package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityCryptoTest {
    @Test
    fun ed25519SignAndVerifySucceedsAndRejectsTampering() {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val msg = "Onyra-pairing-statement".toByteArray()
        val sig = IdentityCrypto.sign(kp.privateKey, msg)

        assertTrue(IdentityCrypto.verify(kp.publicKey, msg, sig))
        assertFalse(IdentityCrypto.verify(kp.publicKey, "tampered".toByteArray(), sig))
    }

    @Test
    fun deviceIdIsDeterministicFromPublicKey() {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val id1 = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val id2 = IdentityCrypto.deriveDeviceId(kp.publicKey)
        assertEquals(32, id1.length)
        assertEquals(id1, id2)
    }
}
