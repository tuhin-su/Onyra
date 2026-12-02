package io.github.tuhinsu.corecommunication.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class IdentityUpdatePayload(
    @SerialName("device_id") val deviceId: String,
    @SerialName("identity_public_key") val identityPublicKey: String,
    @SerialName("old_onion_address") val oldOnionAddress: String,
    @SerialName("new_onion_address") val newOnionAddress: String,
    @SerialName("old_service_key_version") val oldServiceKeyVersion: Int,
    @SerialName("new_service_key_version") val newServiceKeyVersion: Int,
    val nonce: String,
    val timestamp: Long,
    @SerialName("transition_signature") val transitionSignature: String
) {
    fun canonicalTransitionBytes(): ByteArray {
        val canonical = "ROTATE|$deviceId|$identityPublicKey|$oldOnionAddress|$newOnionAddress|$oldServiceKeyVersion|$newServiceKeyVersion|$nonce|$timestamp"
        return canonical.toByteArray(Charsets.UTF_8)
    }
}
