package io.github.tuhinsu.corecommunication.core.crypto

import com.google.crypto.tink.subtle.ChaCha20Poly1305
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import java.nio.ByteBuffer
import java.security.SecureRandom

data class X25519KeyPair(
    val publicKey: ByteArray,
    val privateKey: ByteArray
)

data class DerivedSessionKeys(
    val sessionId: ByteArray,
    val txKey: ByteArray,
    val rxKey: ByteArray
)

object SessionCrypto {
    private val secureRandom = SecureRandom()
    private val HKDF_INFO = "Onyra-QRMesh-Session-v1".toByteArray(Charsets.UTF_8)

    fun generateEphemeralX25519(): X25519KeyPair {
        val priv = X25519.generatePrivateKey()
        val pub = X25519.publicFromPrivate(priv)
        return X25519KeyPair(publicKey = pub, privateKey = priv)
    }

    /**
     * Derives directional tx/rx 32-byte ChaCha20-Poly1305 keys and a 16-byte sessionId
     * using X25519 ECDH + HKDF-SHA256.
     */
    fun deriveSessionKeys(
        localPrivateKey: ByteArray,
        remotePublicKey: ByteArray,
        salt: ByteArray,
        isInitiator: Boolean
    ): DerivedSessionKeys {
        val sharedSecret = X25519.computeSharedSecret(localPrivateKey, remotePublicKey)
        return try {
            val okm = Hkdf.computeHkdf("HMACSHA256", sharedSecret, salt, HKDF_INFO, 80)
            val sessionId = okm.copyOfRange(0, 16)
            val keyA = okm.copyOfRange(16, 48)
            val keyB = okm.copyOfRange(48, 80)
            if (isInitiator) {
                DerivedSessionKeys(sessionId = sessionId, txKey = keyA, rxKey = keyB)
            } else {
                DerivedSessionKeys(sessionId = sessionId, txKey = keyB, rxKey = keyA)
            }
        } finally {
            KeystoreManager.zeroize(sharedSecret)
        }
    }

    fun encryptFramePayload(
        key: ByteArray,
        plaintext: ByteArray,
        associatedData: ByteArray
    ): ByteArray {
        return ChaCha20Poly1305(key).encrypt(plaintext, associatedData)
    }

    fun decryptFramePayload(
        key: ByteArray,
        ciphertextWithNonceAndTag: ByteArray,
        associatedData: ByteArray
    ): ByteArray {
        return ChaCha20Poly1305(key).decrypt(ciphertextWithNonceAndTag, associatedData)
    }

    fun randomBytes(size: Int): ByteArray {
        return ByteArray(size).also { secureRandom.nextBytes(it) }
    }

    fun longToBytes(value: Long): ByteArray =
        ByteBuffer.allocate(8).putLong(value).array()
}
