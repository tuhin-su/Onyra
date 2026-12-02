package io.github.tuhinsu.corecommunication.domain

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyStatus
import io.github.tuhinsu.corecommunication.data.db.entity.KeyType
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceEntity
import io.github.tuhinsu.corecommunication.data.db.entity.OnionServiceStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = "ONYRA-BKP-V1",
    val iterations: Int = 210_000,
    val saltBase64: String,
    val ivBase64: String,
    val ciphertextBase64: String
)

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val createdAt: Long,
    val identityPubBase64: String,
    val identityPrivBase64: String,
    val peers: List<BackupPeer>,
    val onionServices: List<BackupOnionService>,
    val keyVersions: List<BackupKeyVersion>,
    val rotations: List<BackupRotation>
)

@Serializable
data class BackupPeer(
    val peerId: String,
    val displayName: String,
    val identityPublicKey: String,
    val identityFingerprint: String,
    val currentOnionAddress: String,
    val serviceKeyVersion: Int,
    val createdAt: Long,
    val lastSeen: Long,
    val trustedStatus: String,
    val wireGuardPublicKey: String? = null,
    val wireGuardVirtualIp: String? = null,
    val wireGuardOptIn: Boolean = false
)

@Serializable
data class BackupOnionService(
    val serviceId: String,
    val peerId: String,
    val onionAddress: String,
    val serviceKeyVersion: Int,
    val status: String,
    val createdAt: Long,
    val retiredAt: Long? = null,
    val privateKeyBlobBase64: String? = null
)

@Serializable
data class BackupKeyVersion(
    val keyId: String,
    val peerId: String,
    val keyType: String,
    val publicKey: String,
    val fingerprint: String,
    val version: Int,
    val status: String,
    val createdAt: Long,
    val revokedAt: Long? = null
)

@Serializable
data class BackupRotation(
    val rotationId: String,
    val peerId: String,
    val oldServiceVersion: Int,
    val newServiceVersion: Int,
    val oldOnionAddress: String,
    val newOnionAddress: String,
    val transitionSignature: String,
    val approvalStatus: String,
    val requestedAt: Long,
    val approvedAt: Long? = null
)

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystoreManager: KeystoreManager,
    private val identityManager: IdentityManager,
    private val peerRepository: PeerRepository,
    private val keyRepository: KeyRepository,
    private val rotationRepository: RotationRepository
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val secureRandom = SecureRandom()

    suspend fun exportEncryptedBackup(uri: Uri, password: String) = withContext(Dispatchers.IO) {
        val bytes = createEncryptedBackupBytes(password)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: error("Unable to open backup destination")
        AuditLogger.tor("Backup", "Exported password-encrypted backup (${bytes.size}B)")
    }

    suspend fun restoreEncryptedBackup(uri: Uri, password: String) = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read backup file")
        restoreFromEncryptedBytes(bytes, password)
        AuditLogger.tor("Backup", "Restored encrypted backup cleanly")
    }

    suspend fun createEncryptedBackupBytes(password: String): ByteArray {
        require(password.length >= 8) { "Backup password must be at least 8 characters" }
        val id = identityManager.getOrCreateIdentity()
        val privBytes = keystoreManager.loadWrappedSecret("device_identity_ed25519_priv")
            ?: error("Device identity private key missing")

        val allPeers = peerRepository.observeAllPeers().first()
        val onionServices = mutableListOf<BackupOnionService>()
        val keyVersions = mutableListOf<BackupKeyVersion>()
        val rotations = mutableListOf<BackupRotation>()

        for (p in allPeers) {
            for (svc in peerRepository.observeOnionServices(p.peerId).first()) {
                val alias = "onion_v3_${svc.peerId}_v${svc.serviceKeyVersion}"
                val svcKey = keystoreManager.loadWrappedSecret(alias)
                val svcKeyB64 = svcKey?.let {
                    try {
                        IdentityCrypto.encodeBase64(it)
                    } finally {
                        KeystoreManager.zeroize(it)
                    }
                }
                onionServices.add(
                    BackupOnionService(
                        serviceId = svc.serviceId,
                        peerId = svc.peerId,
                        onionAddress = svc.onionAddress,
                        serviceKeyVersion = svc.serviceKeyVersion,
                        status = svc.status.name,
                        createdAt = svc.createdAt,
                        retiredAt = svc.retiredAt,
                        privateKeyBlobBase64 = svcKeyB64
                    )
                )
            }
            for (kv in keyRepository.observeForPeer(p.peerId).first()) {
                keyVersions.add(
                    BackupKeyVersion(
                        keyId = kv.keyId,
                        peerId = kv.peerId,
                        keyType = kv.keyType.name,
                        publicKey = kv.publicKey,
                        fingerprint = kv.fingerprint,
                        version = kv.version,
                        status = kv.status.name,
                        createdAt = kv.createdAt,
                        revokedAt = kv.revokedAt
                    )
                )
            }
            for (rot in rotationRepository.observeForPeer(p.peerId).first()) {
                rotations.add(
                    BackupRotation(
                        rotationId = rot.rotationId,
                        peerId = rot.peerId,
                        oldServiceVersion = rot.oldServiceVersion,
                        newServiceVersion = rot.newServiceVersion,
                        oldOnionAddress = rot.oldOnionAddress,
                        newOnionAddress = rot.newOnionAddress,
                        transitionSignature = rot.transitionSignature,
                        approvalStatus = rot.approvalStatus.name,
                        requestedAt = rot.requestedAt,
                        approvedAt = rot.approvedAt
                    )
                )
            }
        }

        val payload = BackupPayload(
            createdAt = System.currentTimeMillis(),
            identityPubBase64 = id.publicKeyBase64,
            identityPrivBase64 = IdentityCrypto.encodeBase64(privBytes),
            peers = allPeers.map {
                BackupPeer(
                    peerId = it.peerId,
                    displayName = it.displayName,
                    identityPublicKey = it.identityPublicKey,
                    identityFingerprint = it.identityFingerprint,
                    currentOnionAddress = it.currentOnionAddress,
                    serviceKeyVersion = it.serviceKeyVersion,
                    createdAt = it.createdAt,
                    lastSeen = it.lastSeen,
                    trustedStatus = it.trustedStatus.name,
                    wireGuardPublicKey = it.wireGuardPublicKey,
                    wireGuardVirtualIp = it.wireGuardVirtualIp,
                    wireGuardOptIn = it.wireGuardOptIn
                )
            },
            onionServices = onionServices,
            keyVersions = keyVersions,
            rotations = rotations
        )
        KeystoreManager.zeroize(privBytes)

        val plaintext = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val key = deriveAesKey(password, salt, 210_000)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            val ciphertext = cipher.doFinal(plaintext)
            val envelope = EncryptedBackupEnvelope(
                saltBase64 = IdentityCrypto.encodeBase64(salt),
                ivBase64 = IdentityCrypto.encodeBase64(iv),
                ciphertextBase64 = IdentityCrypto.encodeBase64(ciphertext)
            )
            json.encodeToString(envelope).toByteArray(Charsets.UTF_8)
        } finally {
            KeystoreManager.zeroize(key, plaintext)
        }
    }

    suspend fun restoreFromEncryptedBytes(rawBytes: ByteArray, password: String) {
        val envelope = json.decodeFromString<EncryptedBackupEnvelope>(String(rawBytes, Charsets.UTF_8))
        require(envelope.format == "ONYRA-BKP-V1") { "Unsupported backup format" }
        require(envelope.iterations in 100_000..1_000_000) { "Invalid backup KDF iteration count" }

        val salt = IdentityCrypto.decodeBase64(envelope.saltBase64)
        val iv = IdentityCrypto.decodeBase64(envelope.ivBase64)
        require(salt.size == 16 && iv.size == 12) { "Invalid backup salt or IV length" }
        val ciphertext = IdentityCrypto.decodeBase64(envelope.ciphertextBase64)
        val key = deriveAesKey(password, salt, envelope.iterations)

        val plaintext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Throwable) {
            throw IllegalArgumentException("Wrong backup password or corrupted file")
        } finally {
            KeystoreManager.zeroize(key)
        }

        val payload = try {
            json.decodeFromString<BackupPayload>(String(plaintext, Charsets.UTF_8))
        } finally {
            KeystoreManager.zeroize(plaintext)
        }

        val pubBytes = IdentityCrypto.decodeBase64(payload.identityPubBase64)
        val privBytes = IdentityCrypto.decodeBase64(payload.identityPrivBase64)
        try {
            keystoreManager.saveWrappedSecret("device_identity_ed25519_pub", pubBytes)
            keystoreManager.saveWrappedSecret("device_identity_ed25519_priv", privBytes)
        } finally {
            KeystoreManager.zeroize(privBytes)
        }

        for (p in payload.peers) {
            peerRepository.upsertPeer(
                PeerEntity(
                    peerId = p.peerId,
                    displayName = p.displayName,
                    identityPublicKey = p.identityPublicKey,
                    identityFingerprint = p.identityFingerprint,
                    currentOnionAddress = p.currentOnionAddress,
                    serviceKeyVersion = p.serviceKeyVersion,
                    createdAt = p.createdAt,
                    lastSeen = p.lastSeen,
                    trustedStatus = TrustedStatus.valueOf(p.trustedStatus),
                    wireGuardPublicKey = p.wireGuardPublicKey,
                    wireGuardVirtualIp = p.wireGuardVirtualIp,
                    wireGuardOptIn = p.wireGuardOptIn
                )
            )
        }
        for (svc in payload.onionServices) {
            svc.privateKeyBlobBase64?.let { b64 ->
                val svcKey = IdentityCrypto.decodeBase64(b64)
                try {
                    keystoreManager.saveWrappedSecret("onion_v3_${svc.peerId}_v${svc.serviceKeyVersion}", svcKey)
                } finally {
                    KeystoreManager.zeroize(svcKey)
                }
            }
            peerRepository.upsertOnionService(
                OnionServiceEntity(
                    serviceId = svc.serviceId,
                    peerId = svc.peerId,
                    onionAddress = svc.onionAddress,
                    serviceKeyVersion = svc.serviceKeyVersion,
                    status = OnionServiceStatus.valueOf(svc.status),
                    createdAt = svc.createdAt,
                    retiredAt = svc.retiredAt
                )
            )
        }
        for (kv in payload.keyVersions) {
            keyRepository.upsert(
                KeyVersionEntity(
                    keyId = kv.keyId,
                    peerId = kv.peerId,
                    keyType = KeyType.valueOf(kv.keyType),
                    publicKey = kv.publicKey,
                    fingerprint = kv.fingerprint,
                    version = kv.version,
                    status = KeyStatus.valueOf(kv.status),
                    createdAt = kv.createdAt,
                    revokedAt = kv.revokedAt
                )
            )
        }
        for (rot in payload.rotations) {
            rotationRepository.upsert(
                RotationEntity(
                    rotationId = rot.rotationId,
                    peerId = rot.peerId,
                    oldServiceVersion = rot.oldServiceVersion,
                    newServiceVersion = rot.newServiceVersion,
                    oldOnionAddress = rot.oldOnionAddress,
                    newOnionAddress = rot.newOnionAddress,
                    transitionSignature = rot.transitionSignature,
                    approvalStatus = ApprovalStatus.valueOf(rot.approvalStatus),
                    requestedAt = rot.requestedAt,
                    approvedAt = rot.approvedAt
                )
            )
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
