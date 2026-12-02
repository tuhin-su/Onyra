package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.ApprovalManager
import io.github.tuhinsu.corecommunication.domain.ConnectionManager
import io.github.tuhinsu.corecommunication.domain.model.IdentityUpdatePayload
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RotationAndApprovalTest {

    private fun buildPeer(kp: io.github.tuhinsu.corecommunication.core.crypto.Ed25519KeyPairData): PeerEntity {
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        return PeerEntity(
            peerId = deviceId,
            displayName = "Alice",
            identityPublicKey = IdentityCrypto.encodeBase64(kp.publicKey),
            identityFingerprint = IdentityCrypto.formatFingerprint(kp.publicKey),
            currentOnionAddress = "oldaddressaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion",
            serviceKeyVersion = 1,
            createdAt = 1000L,
            lastSeen = 1000L,
            trustedStatus = TrustedStatus.TRUSTED
        )
    }

    @Test
    fun validIdentityUpdateQueuesPendingApprovalWithoutAutoTrusting() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val peer = buildPeer(kp)

        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val keyRepo = mockk<KeyRepository>(relaxed = true)
        val rotRepo = mockk<RotationRepository>(relaxed = true)
        val connMgr = mockk<ConnectionManager>(relaxed = true)
        val onionMgr = mockk<OnionServiceManager>(relaxed = true)

        coEvery { peerRepo.getPeer(peer.peerId) } returns peer
        coEvery { rotRepo.getByPeerAndVersion(peer.peerId, 2) } returns null

        val manager = ApprovalManager(peerRepo, keyRepo, rotRepo, connMgr, onionMgr, ReplayCache())
        val unsigned = IdentityUpdatePayload(
            deviceId = peer.peerId,
            identityPublicKey = peer.identityPublicKey,
            oldOnionAddress = peer.currentOnionAddress,
            newOnionAddress = "newaddressbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion",
            oldServiceKeyVersion = 1,
            newServiceKeyVersion = 2,
            nonce = IdentityCrypto.randomNonceBase64(),
            timestamp = System.currentTimeMillis(),
            transitionSignature = ""
        )
        val sig = IdentityCrypto.sign(kp.privateKey, unsigned.canonicalTransitionBytes())
        val raw = Json.encodeToString(unsigned.copy(transitionSignature = IdentityCrypto.encodeBase64(sig))).toByteArray()

        val result = manager.handleIncomingIdentityUpdate(raw)
        assertEquals(ApprovalStatus.PENDING_USER_APPROVAL, result.approvalStatus)
        coVerify(exactly = 0) { peerRepo.updatePeerOnion(any(), any(), any(), any()) }
    }

    @Test
    fun invalidSignatureTransitionIsRejected() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val attackerKp = IdentityCrypto.generateEd25519KeyPair()
        val peer = buildPeer(kp)

        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val rotRepo = mockk<RotationRepository>(relaxed = true)
        coEvery { peerRepo.getPeer(peer.peerId) } returns peer
        coEvery { rotRepo.getByPeerAndVersion(peer.peerId, 2) } returns null

        val manager = ApprovalManager(
            peerRepo,
            mockk(relaxed = true),
            rotRepo,
            mockk(relaxed = true),
            mockk(relaxed = true),
            ReplayCache()
        )
        val unsigned = IdentityUpdatePayload(
            deviceId = peer.peerId,
            identityPublicKey = peer.identityPublicKey,
            oldOnionAddress = peer.currentOnionAddress,
            newOnionAddress = "newaddressbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion",
            oldServiceKeyVersion = 1,
            newServiceKeyVersion = 2,
            nonce = IdentityCrypto.randomNonceBase64(),
            timestamp = System.currentTimeMillis(),
            transitionSignature = ""
        )
        val badSig = IdentityCrypto.sign(attackerKp.privateKey, unsigned.canonicalTransitionBytes())
        val raw = Json.encodeToString(unsigned.copy(transitionSignature = IdentityCrypto.encodeBase64(badSig))).toByteArray()

        var threw = false
        try {
            manager.handleIncomingIdentityUpdate(raw)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertEquals(true, threw)
    }

    @Test
    fun rejectRotationPreservesExistingPeerIdentity() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val peer = buildPeer(kp)
        val rotation = RotationEntity(
            rotationId = "rot-1",
            peerId = peer.peerId,
            oldServiceVersion = 1,
            newServiceVersion = 2,
            oldOnionAddress = peer.currentOnionAddress,
            newOnionAddress = "newaddressbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion",
            transitionSignature = "sig",
            approvalStatus = ApprovalStatus.PENDING_USER_APPROVAL,
            requestedAt = 1000L
        )
        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val rotRepo = mockk<RotationRepository>(relaxed = true)
        val connMgr = mockk<ConnectionManager>(relaxed = true)
        coEvery { rotRepo.getById("rot-1") } returns rotation

        val manager = ApprovalManager(peerRepo, mockk(relaxed = true), rotRepo, connMgr, mockk(relaxed = true), ReplayCache())
        manager.rejectRotation("rot-1")

        coVerify { rotRepo.updateApproval("rot-1", ApprovalStatus.REJECTED, any()) }
        coVerify { connMgr.sendData(peer.peerId, any(), FrameType.ROTATION_REJECTION) }
        coVerify(exactly = 0) { peerRepo.updatePeerOnion(any(), any(), any(), any()) }
    }
}
