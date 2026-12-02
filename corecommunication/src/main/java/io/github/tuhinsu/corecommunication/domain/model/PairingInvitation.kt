package io.github.tuhinsu.corecommunication.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PairingInvitation(
    val protocol: String = "qrmesh",
    val version: Int = 1,
    @SerialName("device_id") val deviceId: String,
    @SerialName("identity_public_key") val identityPublicKey: String,
    @SerialName("onion_address") val onionAddress: String,
    @SerialName("service_key_version") val serviceKeyVersion: Int,
    val nonce: String,
    @SerialName("expires_at") val expiresAt: Long,
    val signature: String
) {
    fun canonicalSigningBytes(): ByteArray {
        val canonical = "$protocol|$version|$deviceId|$identityPublicKey|$onionAddress|$serviceKeyVersion|$nonce|$expiresAt"
        return canonical.toByteArray(Charsets.UTF_8)
    }
}
