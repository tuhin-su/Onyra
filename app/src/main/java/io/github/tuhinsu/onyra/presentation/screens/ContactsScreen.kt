package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.github.tuhinsu.onyra.data.db.entity.PeerEntity

@Composable
fun ContactsScreen(
    peers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    onSelectPeer: (PeerEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Trusted Contacts", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (peers.isEmpty()) {
            Text(
                "No paired contacts yet. Use Pair QR to exchange signed invitations.",
                modifier = Modifier.padding(top = 16.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(peers, key = { it.peerId }) { peer ->
                    val isOnline = connectedPeerIds.contains(peer.peerId)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPeer(peer) }
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(peer.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (isOnline) "ONLINE" else "OFFLINE",
                                    color = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text("Onion v${peer.serviceKeyVersion}: ${peer.currentOnionAddress}", style = MaterialTheme.typography.bodySmall)
                            Text("Fingerprint: ${peer.identityFingerprint}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
