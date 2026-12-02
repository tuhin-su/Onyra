package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.TrustedStatus
import io.github.tuhinsu.corecommunication.data.repository.MessageRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.CommunicationQueue
import io.github.tuhinsu.corecommunication.domain.ConnectionManager
import io.github.tuhinsu.corecommunication.domain.ContactManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ContactManagerTest {

    private val validOnion = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion"
    private val newOnion = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb.onion"

    private fun createManager(
        peerRepo: PeerRepository = mockk(relaxed = true),
        messageRepo: MessageRepository = mockk(relaxed = true),
        connMgr: ConnectionManager = mockk(relaxed = true),
        commQueue: CommunicationQueue = mockk(relaxed = true),
        onionMgr: OnionServiceManager = mockk(relaxed = true)
    ) = ContactManager(peerRepo, messageRepo, connMgr, commQueue, onionMgr)

    @Test
    fun `normalizeAndValidateOnion accepts 56 char base32 and rejects invalid`() {
        assertEquals(validOnion, ContactManager.normalizeAndValidateOnion("  ${validOnion.uppercase()} "))
        assertThrows(IllegalArgumentException::class.java) {
            ContactManager.normalizeAndValidateOnion("short.onion")
        }
    }

    @Test
    fun `addManualContact validates key and persists trusted peer`() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val peerRepo = mockk<PeerRepository>(relaxed = true)
        coEvery { peerRepo.getPeer(any()) } returns null

        val mgr = createManager(peerRepo = peerRepo)
        val peer = mgr.addManualContact("Alice", validOnion, IdentityCrypto.encodeBase64(kp.publicKey))

        assertEquals("Alice", peer.displayName)
        assertEquals(validOnion, peer.currentOnionAddress)
        assertEquals(TrustedStatus.TRUSTED, peer.trustedStatus)
        coVerify(exactly = 1) { peerRepo.upsertPeer(match { it.peerId == peer.peerId }) }
    }

    @Test
    fun `editContact disconnects session when onion changes`() = runTest {
        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val connMgr = mockk<ConnectionManager>(relaxed = true)
        val commQueue = mockk<CommunicationQueue>(relaxed = true)
        val validPubB64 = IdentityCrypto.encodeBase64(IdentityCrypto.generateEd25519KeyPair().publicKey)
        val existing = PeerEntity(
            peerId = "peer-1",
            displayName = "Old",
            identityPublicKey = validPubB64,
            identityFingerprint = "f",
            currentOnionAddress = validOnion,
            serviceKeyVersion = 1,
            createdAt = 1L,
            lastSeen = 1L,
            trustedStatus = TrustedStatus.TRUSTED
        )
        coEvery { peerRepo.getPeer("peer-1") } returns existing

        val mgr = createManager(peerRepo = peerRepo, connMgr = connMgr, commQueue = commQueue)
        val updated = mgr.editContact("peer-1", "New Name", newOnion)

        assertEquals("New Name", updated.displayName)
        assertEquals(newOnion, updated.currentOnionAddress)
        coVerify { peerRepo.updateFullContact("peer-1", "New Name", newOnion, any(), any(), any(), any()) }
        verify { connMgr.disconnectPeer("peer-1") }
        verify { commQueue.remove("peer-1") }
    }

    @Test
    fun `deleteContact disconnects clears queue deletes messages and deletes peer`() = runTest {
        val peerRepo = mockk<PeerRepository>(relaxed = true)
        val msgRepo = mockk<MessageRepository>(relaxed = true)
        val connMgr = mockk<ConnectionManager>(relaxed = true)
        val commQueue = mockk<CommunicationQueue>(relaxed = true)
        coEvery { peerRepo.getActiveLocalOnionService("peer-1") } returns null

        val mgr = createManager(peerRepo = peerRepo, messageRepo = msgRepo, connMgr = connMgr, commQueue = commQueue)
        mgr.deleteContact("peer-1")

        verify { connMgr.disconnectPeer("peer-1") }
        verify { commQueue.remove("peer-1") }
        coVerify { msgRepo.deleteForPeer("peer-1") }
        coVerify { peerRepo.deletePeer("peer-1") }
    }
}
