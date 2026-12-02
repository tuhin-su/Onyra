package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.onyra.core.tor.TorBootstrapState
import io.github.tuhinsu.onyra.data.db.entity.RotationEntity
import io.github.tuhinsu.onyra.domain.LocalDeviceIdentity

@Composable
fun DashboardScreen(
    torState: TorBootstrapState,
    localIdentity: LocalDeviceIdentity?,
    trustedPeerCount: Int,
    connectedPeerCount: Int,
    pendingApprovals: List<RotationEntity>,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onOpenRotations: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                painter = painterResource(id = R.drawable.onyra_logo_full),
                contentDescription = "Onyra Logo",
                modifier = Modifier.size(56.dp)
            )
            Column {
                Text("Onyra", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Serverless Tor v3 Private Mesh", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tor Engine Status", style = MaterialTheme.typography.titleMedium)
                when (torState) {
                    TorBootstrapState.Stopped -> Text("Stopped")
                    TorBootstrapState.Starting -> {
                        Text("Starting embedded Tor over private UDS...")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is TorBootstrapState.Bootstrapping -> {
                        Text("Bootstrapping ${torState.percent}% — ${torState.summary}")
                        LinearProgressIndicator(
                            progress = { torState.percent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TorBootstrapState.Ready -> Text("Ready (100%) — Private FILESYSTEM UDS Active")
                    is TorBootstrapState.Error -> Text("Error: ${torState.message}", color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStartService) { Text("Start Mesh") }
                    OutlinedButton(onClick = onStopService) { Text("Stop") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Network Activity", style = MaterialTheme.typography.titleMedium)
                Text("Trusted Contacts: $trustedPeerCount")
                Text("Active Duplex Channels: $connectedPeerCount")
                Text("Exposed TCP Ports: 0 (UDS-only)")
            }
        }

        if (pendingApprovals.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${pendingApprovals.size} Pending Identity Rotation(s)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text("Manual approval required before trusting new onion addresses.")
                    Button(onClick = onOpenRotations) { Text("Review Approvals") }
                }
            }
        }

        localIdentity?.let { id ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Permanent Device Identity", style = MaterialTheme.typography.titleMedium)
                    Text("Device ID: ${id.deviceId}", style = MaterialTheme.typography.bodySmall)
                    Text("Fingerprint: ${id.fingerprint}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}
