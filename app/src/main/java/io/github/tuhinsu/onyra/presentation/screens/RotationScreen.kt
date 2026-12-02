package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.domain.RotationScope

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RotationScreen(
    peers: List<PeerEntity> = emptyList(),
    pendingOutbound: List<RotationEntity> = emptyList(),
    pendingApprovals: List<RotationEntity>,
    onRotateKeys: (RotationScope, List<String>?) -> Unit = { _, _ -> },
    onRetryOutbound: (String) -> Unit = {},
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit
) {
    FlagSecureEffect()

    var selectedScope by remember { mutableStateOf(RotationScope.BOTH) }
    var sendToAll by remember { mutableStateOf(true) }
    var selectedPeerIds by remember(peers) { mutableStateOf(setOf<String>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Key Rotation Manager", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Rotate your Tor .onion URL, Ed25519 keypair, or both. Offline contacts auto-receive the queued key on reconnect — no QR re-scan needed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 1. Rotate My Keys Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("1. Choose What to Rotate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RotationScope.entries.forEach { scope ->
                        FilterChip(
                            selected = selectedScope == scope,
                            onClick = { selectedScope = scope },
                            label = { Text(scope.label) }
                        )
                    }
                }

                Text("2. Choose Recipients", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = sendToAll,
                        onClick = { sendToAll = true },
                        label = { Text("All Trusted (${peers.size})") }
                    )
                    FilterChip(
                        selected = !sendToAll,
                        onClick = { sendToAll = false },
                        label = { Text("Selected Only (${selectedPeerIds.size})") }
                    )
                }

                if (!sendToAll) {
                    if (peers.isEmpty()) {
                        Text(
                            "No trusted contacts yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${selectedPeerIds.size} of ${peers.size} selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        selectedPeerIds = if (selectedPeerIds.size == peers.size) {
                                            emptySet()
                                        } else {
                                            peers.map { it.peerId }.toSet()
                                        }
                                    }
                                ) {
                                    Text(if (selectedPeerIds.size == peers.size) "Clear All" else "Select All")
                                }
                            }
                            peers.forEach { peer ->
                                val selected = peer.peerId in selectedPeerIds
                                val shape = RoundedCornerShape(14.dp)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .clickable {
                                            selectedPeerIds = if (selected) {
                                                selectedPeerIds - peer.peerId
                                            } else {
                                                selectedPeerIds + peer.peerId
                                            }
                                        },
                                    shape = shape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PeerAvatar(
                                            name = peer.displayName,
                                            seed = peer.peerId,
                                            isOnline = false,
                                            sizeDp = 38
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                peer.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                peer.currentOnionAddress.take(18).ifBlank { peer.peerId.take(12) } + "…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = if (selected) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                                            contentDescription = if (selected) "Selected" else "Not selected",
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val canRotate = peers.isNotEmpty() && (sendToAll || selectedPeerIds.isNotEmpty())
                Button(
                    onClick = {
                        onRotateKeys(
                            selectedScope,
                            if (sendToAll) null else selectedPeerIds.toList()
                        )
                    },
                    enabled = canRotate,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Rotate & Send Key Update")
                }
            }
        }

        // 2. Pending Outbound Delivery (Offline Peers)
        if (pendingOutbound.isNotEmpty()) {
            Text(
                "Pending Delivery to Offline Contacts (${pendingOutbound.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            pendingOutbound.forEach { rot ->
                val name = peers.firstOrNull { it.peerId == rot.peerId }?.displayName ?: rot.peerId.take(10)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("$name • Pending Delivery (v${rot.newServiceVersion})", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Queued automatically — will deliver as soon as $name comes online.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = { onRetryOutbound(rot.peerId) }) {
                            Text("Try Deliver Now")
                        }
                    }
                }
            }
        }

        // 3. Inbound Pending Approvals
        Text(
            "Incoming Key Rotation Approvals (${pendingApprovals.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        if (pendingApprovals.isEmpty()) {
            Text(
                "No pending incoming key rotation requests.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            pendingApprovals.forEach { rot ->
                val name = peers.firstOrNull { it.peerId == rot.peerId }?.displayName ?: rot.peerId.take(10)
                val oldFp = IdentityCrypto.formatFingerprint(rot.oldOnionAddress.toByteArray())
                val newFp = IdentityCrypto.formatFingerprint(rot.newOnionAddress.toByteArray())
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("$name rotated their identity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Transition Signature: VERIFIED (Ed25519)", color = MaterialTheme.colorScheme.primary)
                        if (rot.newIdentityPublicKey != null) {
                            Text("Includes new Ed25519 Public Keypair", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Text("Old Onion (v${rot.oldServiceVersion}): ${rot.oldOnionAddress}", style = MaterialTheme.typography.bodySmall)
                        Text("Old Fingerprint: $oldFp", style = MaterialTheme.typography.bodySmall)
                        Text("New Onion (v${rot.newServiceVersion}): ${rot.newOnionAddress}", style = MaterialTheme.typography.bodySmall)
                        Text("New Fingerprint: $newFp", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onApprove(rot.rotationId) }) { Text("Approve") }
                            OutlinedButton(onClick = { onReject(rot.rotationId) }) { Text("Reject") }
                        }
                    }
                }
            }
        }
    }
}
