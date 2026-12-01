package com.qrmesh.app

import com.qrmesh.app.core.crypto.IdentityCrypto
import com.qrmesh.app.core.security.ReplayCache
import com.qrmesh.app.core.tor.OnionServiceManager
import com.qrmesh.app.data.db.entity.ApprovalStatus
import com.qrmesh.app.data.db.entity.PeerEntity
import com.qrmesh.app.data.db.entity.TrustedStatus
import com.qrmesh.app.data.repository.KeyRepository
import com.qrmesh.app.data.repository.PeerRepository
import com.qrmesh.app.data.repository.RotationRepository
import com.qrmesh.app.domain.ApprovalManager
import com.qrmesh.app.domain.ConnectionManager
import com.qrmesh.app.domain.model.IdentityUpdatePayload
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class RotationAndApprovalTest {
    @Test
    fun validIdentityUpdateQueuesPendingApprovalWithoutAutoTrusting() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val pubB64 = IdentityCrypto.encodeBase64(kp.publicKey)

        val peer = PeerEntity(
            peerId = deviceId,
            displayName = "Alice",
            identityPublicKey = pubB64,
            identityFingerprint = IdentityCrypto.formatFingerprint(kp.publicKey),
            currentOnionAddress = "oldaddressaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion",
            serviceKeyVersion = 1,
            createdAt = 1000L,
            lastSeen = 1000L,
            trustedStatus = TrustedStatus.TRUSTED
        )

        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val keyRepo = mockk<KeyRepository>(relaxed = true)
        val rotRepo = mockk<RotationRepository>(relaxed = true)
        val connMgr = mockk<ConnectionManager>(relaxed = true)
        val onionMgr = mockk<OnionServiceManager>(relaxed = true)

        coEvery { peerRepo.getPeer(deviceId) } returns peer
        coEvery { rotRepo.getByPeerAndVersion(deviceId, 2) } returns null

        val manager = ApprovalManager(peerRepo, keyRepo, rotRepo, connMgr, onionMgr, ReplayCache())
        val now = System.currentTimeMillis()
        val unsigned = IdentityUpdatePayload(
            deviceId = deviceId,
            identityPublicKey = pubB64,
            oldOnionAddress = peer.currentOnionAddress,
            newOnionAddress = "newaddressbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion",
            oldServiceKeyVersion = 1,
            newServiceKeyVersion = 2,
            nonce = IdentityCrypto.randomNonceBase64(),
            timestamp = now,
            transitionSignature = ""
        )
        val sig = IdentityCrypto.sign(kp.privateKey, unsigned.canonicalTransitionBytes())
        val signed = unsigned.copy(transitionSignature = IdentityCrypto.encodeBase64(sig))
        val raw = Json.encodeToString(signed).toByteArray()

        val result = manager.handleIncomingIdentityUpdate(raw)
        assertEquals(ApprovalStatus.PENDING_USER_APPROVAL, result.approvalStatus)
        coVerify(exactly = 0) { peerRepo.updatePeerOnion(any(), any(), any(), any()) }
    }
}
