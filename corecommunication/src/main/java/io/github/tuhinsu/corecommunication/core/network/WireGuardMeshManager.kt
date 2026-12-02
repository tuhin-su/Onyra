package io.github.tuhinsu.corecommunication.core.network

import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Opt-in serverless WireGuard mesh helper (Phase 14).
 * Derives deterministic private Tailscale-like virtual IPs (10.100.x.y/32)
 * from each peer's permanent device_id for USB tethering / local-link service sharing.
 *
 * SECURITY BOUNDARY: Strictly opt-in per peer. Unlike Tor-only mode, direct/LAN/USB
 * WireGuard reveals endpoint IPs to the directly connected peer.
 */
@Singleton
class WireGuardMeshManager @Inject constructor(
    private val peerRepository: PeerRepository
) {
    fun deriveVirtualMeshIp(deviceId: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(deviceId.toByteArray(Charsets.UTF_8))
        val third = (hash[0].toInt() and 0xFF).coerceIn(1, 254)
        val fourth = (hash[1].toInt() and 0xFF).coerceIn(2, 254)
        return "10.100.$third.$fourth"
    }

    suspend fun setPeerWireGuardOptIn(peer: PeerEntity, enabled: Boolean, wgPublicKey: String? = null) {
        val virtualIp = if (enabled) deriveVirtualMeshIp(peer.peerId) else null
        peerRepository.upsertPeer(
            peer.copy(
                wireGuardOptIn = enabled,
                wireGuardPublicKey = if (enabled) wgPublicKey ?: peer.wireGuardPublicKey else null,
                wireGuardVirtualIp = virtualIp
            )
        )
    }
}
