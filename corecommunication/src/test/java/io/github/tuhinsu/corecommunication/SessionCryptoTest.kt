package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.SessionCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException

class SessionCryptoTest {
    @Test
    fun x25519DirectionalKeysMatchAcrossPeers() {
        val alice = SessionCrypto.generateEphemeralX25519()
        val bob = SessionCrypto.generateEphemeralX25519()
        val salt = "shared-salt".toByteArray()

        val aliceKeys = SessionCrypto.deriveSessionKeys(alice.privateKey, bob.publicKey, salt, isInitiator = true)
        val bobKeys = SessionCrypto.deriveSessionKeys(bob.privateKey, alice.publicKey, salt, isInitiator = false)

        assertArrayEquals(aliceKeys.sessionId, bobKeys.sessionId)
        assertArrayEquals(aliceKeys.txKey, bobKeys.rxKey)
        assertArrayEquals(aliceKeys.rxKey, bobKeys.txKey)

        val aad = "header-aad".toByteArray()
        val plaintext = "secret-mesh-payload".toByteArray()
        val ct = SessionCrypto.encryptFramePayload(aliceKeys.txKey, plaintext, aad)
        val pt = SessionCrypto.decryptFramePayload(bobKeys.rxKey, ct, aad)
        assertArrayEquals(plaintext, pt)

        assertThrows(GeneralSecurityException::class.java) {
            SessionCrypto.decryptFramePayload(bobKeys.rxKey, ct, "wrong-aad".toByteArray())
        }
    }
}
