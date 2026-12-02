package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity

@Composable
fun ContactDetailsScreen(
    peer: PeerEntity,
    isOnline: Boolean,
    onRotateOnion: () -> Unit,
    onSendMessage: (String) -> Unit,
    onToggleWireGuard: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    var msgText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(peer.displayName, style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Back") }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Identity & Onion Service", style = MaterialTheme.typography.titleMedium)
                Text("Status: ${if (isOnline) "Connected (Tor Duplex)" else "Offline"}")
                Text("Device ID: ${peer.peerId}", style = MaterialTheme.typography.bodySmall)
                Text("Fingerprint: ${peer.identityFingerprint}", style = MaterialTheme.typography.bodySmall)
                Text("Current Onion (v${peer.serviceKeyVersion}): ${peer.currentOnionAddress}", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRotateOnion) {
                    Text("Rotate Onion Identity (Contact-Only)")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Encrypted Duplex Message", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = msgText,
                    onValueChange = { msgText = it },
                    label = { Text("Payload") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (msgText.isNotBlank()) {
                            onSendMessage(msgText)
                            msgText = ""
                        }
                    }
                ) { Text("Send over Tor") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("WireGuard USB/Local Mesh (Opt-In)", style = MaterialTheme.typography.titleMedium)
                    Switch(checked = peer.wireGuardOptIn, onCheckedChange = onToggleWireGuard)
                }
                Text(
                    "Warning: Direct/LAN/USB WireGuard exposes endpoint IPs to this peer, unlike Tor-only mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                peer.wireGuardVirtualIp?.let {
                    Text("Virtual Mesh IP: $it", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
