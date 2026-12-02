package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.onyra.domain.LocalDeviceIdentity

@Composable
fun SecuritySettingsScreen(
    localIdentity: LocalDeviceIdentity?,
    revokedKeys: List<KeyVersionEntity>
) {
    FlagSecureEffect()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Security & Cryptography", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Cryptographic Suite", style = MaterialTheme.typography.titleMedium)
                Text("• Device Identity: Ed25519 (Keystore-wrapped)")
                Text("• Key Agreement: Ephemeral X25519 + HKDF-SHA256")
                Text("• Session Cipher: ChaCha20-Poly1305 AEAD")
                Text("• Tor IPC: Private FILESYSTEM UDS (0700) + CookieAuth")
                Text("• Backup / Cleartext: Disabled (allowBackup=false)")
                localIdentity?.let {
                    Text("• Device ID: ${it.deviceId}", style = MaterialTheme.typography.bodySmall)
                    Text("• Fingerprint: ${it.fingerprint}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Text("Revoked Service Fingerprints (${revokedKeys.size})", style = MaterialTheme.typography.titleMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(revokedKeys, key = { it.keyId }) { key ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Peer ${key.peerId.take(12)} • v${key.version}", style = MaterialTheme.typography.labelLarge)
                        Text("Fingerprint: ${key.fingerprint}", style = MaterialTheme.typography.bodySmall)
                        Text("Onion: ${key.publicKey}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
