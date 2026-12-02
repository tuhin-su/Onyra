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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity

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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(id = R.drawable.onyra_logo_full),
                    contentDescription = "Onyra Logo",
                    modifier = Modifier.size(52.dp)
                )
                Column {
                    Text("Onyra Mesh", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Private by design. Connected by choice.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TorStatusPill(torState)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Embedded Tor Engine", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                when (torState) {
                    TorBootstrapState.Stopped -> Text("Tor is offline. Tap Start Mesh to connect via private UDS.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TorBootstrapState.Starting -> {
                        Text("Initializing Tor & private FILESYSTEM UDS…")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is TorBootstrapState.Bootstrapping -> {
                        Text("Bootstrapping ${torState.percent}% — ${torState.summary}")
                        LinearProgressIndicator(progress = { torState.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    TorBootstrapState.Ready -> Text("Tor v3 Onion Mesh Ready • 0 Exposed Ports")
                    is TorBootstrapState.Error -> Text("Error: ${torState.message}", color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onStartService, shape = RoundedCornerShape(12.dp)) { Text("Start Mesh") }
                    OutlinedButton(onClick = onStopService, shape = RoundedCornerShape(12.dp)) { Text("Stop") }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(title = "Trusted Peers", value = "$trustedPeerCount", modifier = Modifier.weight(1f))
            StatCard(title = "Live Channels", value = "$connectedPeerCount", modifier = Modifier.weight(1f))
            StatCard(title = "Open Ports", value = "0", modifier = Modifier.weight(1f))
        }

        if (pendingApprovals.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${pendingApprovals.size} Pending Identity Rotation(s)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text("Manual approval is required before trusting any new .onion address.")
                    Button(onClick = onOpenRotations) { Text("Review Approvals") }
                }
            }
        }

        localIdentity?.let { id ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Permanent Ed25519 Identity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Device ID: ${id.deviceId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Fingerprint: ${id.fingerprint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
