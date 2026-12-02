package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.protocol.FileTransferCodec
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.IdentityManager
import io.github.tuhinsu.corecommunication.domain.PairingManager
import io.github.tuhinsu.corecommunication.domain.model.PairingInvitation
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingManagerTest {

    private fun createManager(): PairingManager {
        return PairingManager(
            identityManager = mockk<IdentityManager>(relaxed = true),
            onionServiceManager = mockk<OnionServiceManager>(relaxed = true),
            socksConnector = mockk<Socks5UdsConnector>(relaxed = true),
            replayCache = ReplayCache(),
            peerRepository = mockk<PeerRepository>(relaxed = true),
            keyRepository = mockk<KeyRepository>(relaxed = true)
        )
    }

    @Test
    fun validSignedInvitationPassesAndReplayIsRejected() {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val unsigned = PairingInvitation(
            deviceId = deviceId,
            identityPublicKey = IdentityCrypto.encodeBase64(kp.publicKey),
            onionAddress = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion",
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + 60_000L,
            signature = ""
        )
        val sig = IdentityCrypto.sign(kp.privateKey, unsigned.canonicalSigningBytes())
        val raw = Json.encodeToString(unsigned.copy(signature = IdentityCrypto.encodeBase64(sig)))

        val mgr = createManager()
        val candidate = mgr.validateScannedInvitation(raw)
        assertEquals(deviceId, candidate.invitation.deviceId)

        // Second scan of exact same nonce must be rejected as replay
        assertThrows(IllegalArgumentException::class.java) {
            mgr.validateScannedInvitation(raw)
        }
    }

    @Test
    fun tamperedSignatureIsRejected() {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val unsigned = PairingInvitation(
            deviceId = deviceId,
            identityPublicKey = IdentityCrypto.encodeBase64(kp.publicKey),
            onionAddress = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion",
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() + 60_000L,
            signature = IdentityCrypto.encodeBase64(ByteArray(64))
        )
        val raw = Json.encodeToString(unsigned)
        val mgr = createManager()
        assertThrows(IllegalArgumentException::class.java) {
            mgr.validateScannedInvitation(raw)
        }
    }

    @Test
    fun binaryFileTransferChunksReassembleAccurately() {
        val id = ByteArray(16) { 0x07 }
        val data = ByteArray(700_000) { (it % 251).toByte() }
        val chunks = FileTransferCodec.chunkBinary(id, "payload.bin", data, chunkSize = 200_000)
        assertEquals(4, chunks.size)

        val reassembler = FileTransferCodec.Reassembler()
        var completed: FileTransferCodec.CompletedTransfer? = null
        for (c in chunks) {
            completed = reassembler.acceptChunk(c)
        }
        assertNotNull(completed)
        assertEquals("payload.bin", completed!!.fileName)
        assertArrayEquals(data, completed.data)
    }

    @Test
    fun inboundPairingRequestWhenNoActiveQrReturnsReject() = runTest {
        val mgr = createManager()
        val (type, _) = mgr.handleInboundPairingRequest("{}".toByteArray())
        assertEquals(FrameType.PAIRING_REJECT, type)
    }

    @Test
    fun expiredInvitationIsRejected() {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val deviceId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val unsigned = PairingInvitation(
            deviceId = deviceId,
            identityPublicKey = IdentityCrypto.encodeBase64(kp.publicKey),
            onionAddress = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion",
            serviceKeyVersion = 1,
            nonce = IdentityCrypto.randomNonceBase64(),
            expiresAt = System.currentTimeMillis() - 1_000L,
            signature = ""
        )
        val sig = IdentityCrypto.sign(kp.privateKey, unsigned.canonicalSigningBytes())
        val raw = Json.encodeToString(unsigned.copy(signature = IdentityCrypto.encodeBase64(sig)))
        val mgr = createManager()
        assertThrows(IllegalArgumentException::class.java) {
            mgr.validateScannedInvitation(raw)
        }
    }
}
