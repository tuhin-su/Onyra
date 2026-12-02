package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity

@Composable
fun RotationScreen(
    pendingApprovals: List<RotationEntity>,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit
) {
    FlagSecureEffect()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Identity Rotation Approvals", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Manual approval is mandatory. Old connections remain active until the new onion session is verified.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        if (pendingApprovals.isEmpty()) {
            Text("No pending identity rotation requests.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pendingApprovals, key = { it.rotationId }) { rot ->
                    val oldFp = IdentityCrypto.formatFingerprint(rot.oldOnionAddress.toByteArray())
                    val newFp = IdentityCrypto.formatFingerprint(rot.newOnionAddress.toByteArray())
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Contact wants to change their onion identity", style = MaterialTheme.typography.titleMedium)
                            Text("Peer ID: ${rot.peerId}", style = MaterialTheme.typography.bodySmall)
                            Text("Transition Signature: VERIFIED (Ed25519)", color = MaterialTheme.colorScheme.primary)
                            Text("Old Onion (v${rot.oldServiceVersion}): ${rot.oldOnionAddress}", style = MaterialTheme.typography.bodySmall)
                            Text("Old Service Fingerprint: $oldFp", style = MaterialTheme.typography.bodySmall)
                            Text("New Onion (v${rot.newServiceVersion}): ${rot.newOnionAddress}", style = MaterialTheme.typography.bodySmall)
                            Text("New Service Fingerprint: $newFp", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onApprove(rot.rotationId) }) { Text("Approve New Identity") }
                                OutlinedButton(onClick = { onReject(rot.rotationId) }) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }
    }
}
