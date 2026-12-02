package io.github.tuhinsu.corecommunication.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PairingInvitation(
    val protocol: String = "qrmesh",
    val version: Int = 1,
    @SerialName("device_id") val deviceId: String,
    @SerialName("identity_public_key") val identityPublicKey: String,
    @SerialName("onion_address") val onionAddress: String = "",
    @SerialName("service_key_version") val serviceKeyVersion: Int,
    val nonce: String,
    @SerialName("expires_at") val expiresAt: Long,
    val signature: String,
    val modes: List<String> = listOf("TOR"),
    @SerialName("lan_endpoint") val lanEndpoint: String? = null,
    @SerialName("p2p_endpoint") val p2pEndpoint: String? = null,
    @SerialName("p2p_nodes") val p2pNodes: List<String> = emptyList()
) {
    fun canonicalSigningBytes(): ByteArray {
        val base = "$protocol|$version|$deviceId|$identityPublicKey|$onionAddress|$serviceKeyVersion|$nonce|$expiresAt"
        val full = if (modes == listOf("TOR") && lanEndpoint == null && p2pEndpoint == null && p2pNodes.isEmpty()) {
            base
        } else {
            val suffix = if (p2pNodes.isEmpty()) "" else "|${p2pNodes.joinToString(",")}"
            "$base|${modes.joinToString(",")}|${lanEndpoint.orEmpty()}|${p2pEndpoint.orEmpty()}$suffix"
        }
        return full.toByteArray(Charsets.UTF_8)
    }
}
