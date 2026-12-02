package io.github.tuhinsu.corecommunication.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps and unwraps sensitive key blobs using a non-exportable AES-256-GCM
 * master key stored in Android Keystore.
 */
@Singleton
class KeystoreManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    private val keysDir: File by lazy {
        File(context.filesDir, "keys").apply {
            if (!exists()) mkdirs()
            setReadable(false, false)
            setWritable(false, false)
            setExecutable(false, false)
            setReadable(true, true)
            setWritable(true, true)
            setExecutable(true, true)
        }
    }

    @Synchronized
    fun getOrCreateMasterKey(): SecretKey {
        val existing = keyStore.getEntry(MASTER_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun wrap(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
        }
    }

    fun unwrap(wrapped: ByteArray): ByteArray {
        require(wrapped.size > 13) { "Invalid wrapped key blob" }
        val ivLen = wrapped[0].toInt() and 0xFF
        require(ivLen in 12..16 && wrapped.size > 1 + ivLen) { "Invalid IV length" }
        val iv = wrapped.copyOfRange(1, 1 + ivLen)
        val ciphertext = wrapped.copyOfRange(1 + ivLen, wrapped.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    fun saveWrappedSecret(name: String, plaintext: ByteArray) {
        val wrapped = wrap(plaintext)
        val file = File(keysDir, "$name.bin")
        file.writeBytes(wrapped)
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
    }

    fun loadWrappedSecret(name: String): ByteArray? {
        val file = File(keysDir, "$name.bin")
        if (!file.exists()) return null
        return unwrap(file.readBytes())
    }

    fun deleteSecret(name: String) {
        val file = File(keysDir, "$name.bin")
        if (file.exists()) {
            val size = file.length().toInt().coerceAtLeast(32)
            file.writeBytes(ByteArray(size))
            file.delete()
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "QRMeshMasterKey"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun zeroize(vararg arrays: ByteArray?) {
            arrays.forEach { arr ->
                if (arr != null) Arrays.fill(arr, 0.toByte())
            }
        }
    }
}
