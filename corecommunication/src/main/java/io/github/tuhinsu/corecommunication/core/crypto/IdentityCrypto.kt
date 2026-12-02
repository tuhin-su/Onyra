package io.github.tuhinsu.corecommunication.core.crypto

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class Ed25519KeyPairData(
    val publicKey: ByteArray,
    val privateKey: ByteArray
)

object IdentityCrypto {
    private val secureRandom = SecureRandom()

    fun generateEd25519KeyPair(): Ed25519KeyPairData {
        val kp = Ed25519Sign.KeyPair.newKeyPair()
        return Ed25519KeyPairData(
            publicKey = kp.publicKey,
            privateKey = kp.privateKey
        )
    }

    fun sign(privateKey: ByteArray, message: ByteArray): ByteArray {
        return Ed25519Sign(privateKey).sign(message)
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        return try {
            Ed25519Verify(publicKey).verify(signature, message)
            true
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    /**
     * Derives a stable, non-traceable device identifier purely from the public key
     * (never from Android ID, IMEI, MAC, or hardware serials).
     */
    fun deriveDeviceId(publicKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    /**
     * Human-readable SHA-256 fingerprint formatted as 8 colon-separated hex groups.
     */
    fun formatFingerprint(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.take(16).chunked(2).joinToString(":") { pair ->
            pair.joinToString("") { "%02X".format(it) }
        }
    }

    fun randomNonceBase64(numBytes: Int = 24): String {
        val bytes = ByteArray(numBytes)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun encodeBase64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    fun decodeBase64(str: String): ByteArray =
        Base64.getDecoder().decode(str)
}
