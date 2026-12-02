package io.github.tuhinsu.corecommunication.domain

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import javax.inject.Inject
import javax.inject.Singleton

data class LocalDeviceIdentity(
    val deviceId: String,
    val publicKeyBase64: String,
    val publicKeyBytes: ByteArray,
    val fingerprint: String
)

/**
 * Manages the permanent Ed25519 device identity.
 * This identity NEVER changes when per-contact Tor onion identities rotate.
 */
@Singleton
class IdentityManager @Inject constructor(
    private val keystoreManager: KeystoreManager
) {
    @Synchronized
    fun getOrCreateIdentity(): LocalDeviceIdentity {
        val existingPub = keystoreManager.loadWrappedSecret(PUB_KEY_ALIAS)
        val existingPriv = keystoreManager.loadWrappedSecret(PRIV_KEY_ALIAS)
        if (existingPub != null && existingPriv != null) {
            KeystoreManager.zeroize(existingPriv)
            return buildIdentity(existingPub)
        }

        val generated = IdentityCrypto.generateEd25519KeyPair()
        return try {
            keystoreManager.saveWrappedSecret(PUB_KEY_ALIAS, generated.publicKey)
            keystoreManager.saveWrappedSecret(PRIV_KEY_ALIAS, generated.privateKey)
            buildIdentity(generated.publicKey)
        } finally {
            KeystoreManager.zeroize(generated.privateKey)
        }
    }

    fun signWithDeviceIdentity(payload: ByteArray): ByteArray {
        val priv = keystoreManager.loadWrappedSecret(PRIV_KEY_ALIAS)
            ?: error("Permanent device identity not initialized")
        return try {
            IdentityCrypto.sign(priv, payload)
        } finally {
            KeystoreManager.zeroize(priv)
        }
    }

    private fun buildIdentity(publicKey: ByteArray): LocalDeviceIdentity {
        return LocalDeviceIdentity(
            deviceId = IdentityCrypto.deriveDeviceId(publicKey),
            publicKeyBase64 = IdentityCrypto.encodeBase64(publicKey),
            publicKeyBytes = publicKey,
            fingerprint = IdentityCrypto.formatFingerprint(publicKey)
        )
    }

    companion object {
        private const val PUB_KEY_ALIAS = "device_identity_ed25519_pub"
        private const val PRIV_KEY_ALIAS = "device_identity_ed25519_priv"
    }
}
