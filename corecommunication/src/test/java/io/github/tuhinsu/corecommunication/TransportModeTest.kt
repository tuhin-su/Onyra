package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.network.LocalNetworkResolver
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import io.github.tuhinsu.corecommunication.core.tor.OnionCreationResult
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.Socks5UdsConnector
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.IdentityManager
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity
import io.github.tuhinsu.corecommunication.domain.PairingManager
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportModeTest {

    @Test
    fun `empty mode selection throws descriptive exception`() = runTest {
        val manager = PairingManager(
            identityManager = mockk(relaxed = true),
            onionServiceManager = mockk(relaxed = true),
            socksConnector = mockk(relaxed = true),
            replayCache = ReplayCache(),
            peerRepository = mockk(relaxed = true),
            keyRepository = mockk(relaxed = true)
        )
        var thrown: Throwable? = null
        try {
            manager.createPairingInvitation(enabledModes = emptySet())
        } catch (t: Throwable) {
            thrown = t
        }
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test
    fun `Base64 onyra1 QR round-trips and verifies Ed25519 signature`() = runTest {
        val kp = IdentityCrypto.generateEd25519KeyPair()
        val devId = IdentityCrypto.deriveDeviceId(kp.publicKey)
        val identity = LocalDeviceIdentity(
            deviceId = devId,
            publicKeyBytes = kp.publicKey,
            publicKeyBase64 = IdentityCrypto.encodeBase64(kp.publicKey),
            fingerprint = IdentityCrypto.formatFingerprint(kp.publicKey)
        )
        val idMgr = mockk<IdentityManager>(relaxed = true)
        coEvery { idMgr.getOrCreateIdentity() } returns identity
        coEvery { idMgr.signWithDeviceIdentity(any()) } answers {
            IdentityCrypto.sign(kp.privateKey, firstArg())
        }
        val onionMgr = mockk<OnionServiceManager>(relaxed = true)
        val testOnion = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.onion"
        coEvery { onionMgr.createEphemeralPairingService() } returns OnionCreationResult(
            serviceId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            onionAddress = testOnion,
            privateKeyBlob = null
        )

        val manager = PairingManager(
            identityManager = idMgr,
            onionServiceManager = onionMgr,
            socksConnector = mockk<Socks5UdsConnector>(relaxed = true),
            replayCache = ReplayCache(),
            peerRepository = mockk<PeerRepository>(relaxed = true),
            keyRepository = mockk<KeyRepository>(relaxed = true)
        )

        val qr = manager.createPairingInvitation(enabledModes = setOf(TransportMode.TOR))
        assertTrue(qr.rawJson.startsWith("onyra1:"))

        val verified = manager.validateScannedInvitation(qr.rawJson)
        assertEquals(devId, verified.invitation.deviceId)
        assertEquals(testOnion, verified.invitation.onionAddress)
        assertEquals(listOf("TOR"), verified.invitation.modes)
    }

    @Test
    fun `connectDirectTcp validates host port range`() {
        assertThrows(IllegalArgumentException::class.java) {
            LocalNetworkResolver.connectDirectTcp("invalid-no-port")
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalNetworkResolver.connectDirectTcp("127.0.0.1:99999")
        }
    }
}
