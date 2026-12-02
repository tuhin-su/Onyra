package io.github.tuhinsu.onyra.presentation.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.onyra.core.tor.TorBootstrapState
import io.github.tuhinsu.onyra.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.onyra.domain.LocalDeviceIdentity

@Composable
fun SecuritySettingsScreen(
    torState: TorBootstrapState,
    backgroundMeshEnabled: Boolean,
    trustedPeerCount: Int,
    connectedPeerCount: Int,
    localIdentity: LocalDeviceIdentity?,
    revokedKeys: List<KeyVersionEntity>,
    onToggleBackgroundMesh: (Boolean) -> Unit,
    onRestartMesh: () -> Unit,
    onOpenLogs: () -> Unit
) {
    FlagSecureEffect()
    val context = LocalContext.current
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var ignoringBattery by remember {
        mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.onyra_logo_full),
                        contentDescription = "Onyra",
                        modifier = Modifier.size(44.dp)
                    )
                    Column {
                        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Background Mesh & Security", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TorStatusPill(torState)
            }
        }

        // Background Tor Mesh Card (WhatsApp-style persistent connection)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Background Tor Mesh", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Keep Tor v3 onion service active in background for instant incoming messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = backgroundMeshEnabled,
                            onCheckedChange = onToggleBackgroundMesh
                        )
                    }

                    when (torState) {
                        TorBootstrapState.Stopped -> Text("Mesh stopped", style = MaterialTheme.typography.bodySmall)
                        TorBootstrapState.Starting -> {
                            Text("Starting embedded Tor…", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is TorBootstrapState.Bootstrapping -> {
                            Text("Bootstrapping ${torState.percent}% — ${torState.summary}", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(progress = { torState.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        TorBootstrapState.Ready -> Text(
                            "Connected • $connectedPeerCount/$trustedPeerCount peers live • 0 exposed ports",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        is TorBootstrapState.Error -> Text(
                            "Error: ${torState.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRestartMesh, shape = RoundedCornerShape(12.dp)) {
                            Text("Reconnect Mesh")
                        }
                        OutlinedButton(onClick = onOpenLogs, shape = RoundedCornerShape(12.dp)) {
                            Text("View Logs")
                        }
                        if (!ignoringBattery) {
                            Button(
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        context.startActivity(intent)
                                    }
                                    ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                                }
                            ) {
                                Text("Unrestricted Battery")
                            }
                        }
                    }
                    if (ignoringBattery) {
                        Text("Battery Optimization: Unrestricted (Background-safe)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }

        // Device Identity & Crypto Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Cryptographic Identity & Suite", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    localIdentity?.let {
                        Text("Device ID: ${it.deviceId}", style = MaterialTheme.typography.bodySmall)
                        Text("Fingerprint: ${it.fingerprint}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("• Device Key: Ed25519 (Keystore AES-256-GCM wrapped)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• Session Cipher: X25519 + HKDF-SHA256 + ChaCha20-Poly1305", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• Tor IPC: Private FILESYSTEM UDS (0700) + CookieAuth", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• Device Safety: allowBackup=false • usesCleartextTraffic=false", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Text("Revoked Service Fingerprints (${revokedKeys.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        if (revokedKeys.isEmpty()) {
            item {
                Text("No revoked onion identities yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(revokedKeys, key = { it.keyId }) { key ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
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
