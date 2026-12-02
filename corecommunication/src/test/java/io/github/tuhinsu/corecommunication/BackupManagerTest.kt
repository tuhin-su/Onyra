package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.BackupManager
import io.github.tuhinsu.corecommunication.domain.IdentityManager
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    @Test
    fun encryptedBackupRoundTripsAndRejectsWrongPassword() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val localId = LocalDeviceIdentity(
            deviceId = deviceId,
            publicKeyBase64 = IdentityCrypto.encodeBase64(kp.publicKey),
            publicKeyBytes = kp.publicKey,
            fingerprint = IdentityCrypto.formatFingerprint(kp.publicKey)
        )
        val peer = PeerEntity(
            peerId = "peer-1",
            displayName = "Bob",
            identityPublicKey = "pub",
            identityFingerprint = "fp",
            currentOnionAddress = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion",
            serviceKeyVersion = 1,
            createdAt = 100L,
            lastSeen = 100L,
            trustedStatus = TrustedStatus.TRUSTED
        )

        val ks = mockk<KeystoreManager>(relaxed = true)
        val idMgr = mockk<IdentityManager>(relaxed = true)
        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val keyRepo = mockk<KeyRepository>(relaxed = true)
        val rotRepo = mockk<RotationRepository>(relaxed = true)

        every { idMgr.getOrCreateIdentity() } returns localId
        every { ks.loadWrappedSecret("device_identity_ed25519_priv") } returns kp.privateKey.copyOf()
        every { peerRepo.observeAllPeers() } returns flowOf(listOf(peer))
        every { peerRepo.observeOnionServices("peer-1") } returns flowOf(emptyList())
        every { keyRepo.observeForPeer("peer-1") } returns flowOf(emptyList())
        every { rotRepo.observeForPeer("peer-1") } returns flowOf(emptyList())

        val mgr = BackupManager(mockk(relaxed = true), ks, idMgr, peerRepo, keyRepo, rotRepo)
        val encrypted = mgr.createEncryptedBackupBytes("StrongPass123!")
        val encryptedText = String(encrypted)
        assertTrue(encryptedText.contains("ONYRA-BKP-V1"))
        assertTrue(!encryptedText.contains("Bob"))

        // Wrong password must fail
        var failed = false
        try {
            mgr.restoreFromEncryptedBytes(encrypted, "WrongPass999!")
        } catch (_: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)

        // Correct password restores peer
        mgr.restoreFromEncryptedBytes(encrypted, "StrongPass123!")
        coVerify { peerRepo.upsertPeer(match { it.peerId == "peer-1" && it.displayName == "Bob" }) }
    }
}
