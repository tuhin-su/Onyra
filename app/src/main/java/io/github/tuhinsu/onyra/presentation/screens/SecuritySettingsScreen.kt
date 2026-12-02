package io.github.tuhinsu.onyra.presentation.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity
import io.github.tuhinsu.onyra.presentation.components.ColorfulIconBadge
import io.github.tuhinsu.onyra.presentation.components.SectionHeader
import io.github.tuhinsu.onyra.presentation.theme.OnyraAmber
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientEnd
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientStart
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import io.github.tuhinsu.onyra.presentation.theme.OnyraPurple
import io.github.tuhinsu.onyra.presentation.theme.OnyraRose
import io.github.tuhinsu.onyra.presentation.theme.OnyraTeal
import io.github.tuhinsu.onyra.presentation.theme.ThemeMode

@Composable
fun SecuritySettingsScreen(
    torState: TorBootstrapState,
    enabledModes: Set<TransportMode> = emptySet(),
    backgroundMeshEnabled: Boolean,
    startOnBoot: Boolean = true,
    themeMode: ThemeMode,
    trustedPeerCount: Int,
    connectedPeerCount: Int,
    localIdentity: LocalDeviceIdentity?,
    revokedKeys: List<KeyVersionEntity>,
    onToggleTransportMode: (TransportMode) -> Unit = {},
    onToggleBackgroundMesh: (Boolean) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit = {},
    onChangeThemeMode: (ThemeMode) -> Unit,
    onRestartMesh: () -> Unit,
    onOpenLogs: () -> Unit,
    onExportBackup: (Uri, String) -> Unit,
    onRestoreBackup: (Uri, String) -> Unit
) {
    FlagSecureEffect()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var ignoringBattery by remember {
        mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> pendingExportUri = uri }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestoreUri = uri }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(OnyraGradientStart.copy(alpha = 0.16f), OnyraGradientEnd.copy(alpha = 0.12f))
                        )
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.onyra_logo_full),
                        contentDescription = "Onyra",
                        modifier = Modifier.size(44.dp).clip(CircleShape)
                    )
                    Column {
                        Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Mesh, Theme & Security", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TorStatusPill(torState)
            }
        }

        item { SectionHeader("Mesh & Background") }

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
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ColorfulIconBadge(Icons.Default.Hub, OnyraTeal)
                            Column {
                                Text("Background Tor Mesh", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Stay reachable over Tor v3 in background",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(checked = backgroundMeshEnabled, onCheckedChange = onToggleBackgroundMesh)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Start on Boot / Reboot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Auto-start enabled communication modes after phone restart",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = startOnBoot, onCheckedChange = onToggleStartOnBoot)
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
                            color = OnyraOnlineGreen
                        )
                        is TorBootstrapState.Error -> Text(
                            "Error: ${torState.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRestartMesh, shape = RoundedCornerShape(12.dp)) {
                            Text("Reconnect")
                        }
                        OutlinedButton(onClick = onOpenLogs, shape = RoundedCornerShape(12.dp)) {
                            ColorfulIconBadge(Icons.Default.BugReport, OnyraAmber, modifier = Modifier.size(20.dp))
                            Text(" Logs", modifier = Modifier.padding(start = 4.dp))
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
                                Text("Battery Free")
                            }
                        }
                    }
                    if (ignoringBattery) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ColorfulIconBadge(Icons.Default.BatteryChargingFull, OnyraOnlineGreen, modifier = Modifier.size(22.dp))
                            Text("Battery Optimization: Unrestricted", style = MaterialTheme.typography.labelSmall, color = OnyraOnlineGreen)
                        }
                    }
                }
            }
        }

        item { SectionHeader("Communication Modes") }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val modeRows = listOf(
                        Triple(
                            TransportMode.TOR,
                            "Tor v3 (TOR)",
                            "Anonymous Tor v3 .onion circuits over private UDS & loopback"
                        ),
                        Triple(
                            TransportMode.LAN,
                            "LAN Wi-Fi (LAN)",
                            "Direct local-network IPv4 TCP (wlan* / eth* interfaces)"
                        ),
                        Triple(
                            TransportMode.P2P,
                            "P2P Direct (P2P)",
                            "Direct local-link IPv4 TCP (p2p* / ap* / hotspot / USB tethering)"
                        )
                    )
                    modeRows.forEach { (mode, title, desc) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = mode in enabledModes,
                                onCheckedChange = { onToggleTransportMode(mode) }
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("Appearance") }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ColorfulIconBadge(Icons.Default.Palette, OnyraPurple)
                        Text("App Theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onChangeThemeMode(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("Backup & Restore") }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ColorfulIconBadge(Icons.Default.Key, OnyraAmber)
                        Column {
                            Text("Password-Encrypted Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Encrypts identity, contacts, onion keys & history with PBKDF2 + AES-256-GCM",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { exportLauncher.launch("onyra-backup.onyra") },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Export Backup") }
                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Restore Backup") }
                    }
                }
            }
        }

        item { SectionHeader("Identity & Security") }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ColorfulIconBadge(Icons.Default.Shield, OnyraPurple)
                        Text("Cryptographic Identity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    localIdentity?.let {
                        Text("Device ID: ${it.deviceId}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Fingerprint: ${it.fingerprint}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("• Ed25519 Identity (Keystore AES-256-GCM wrapped)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• X25519 + HKDF-SHA256 + ChaCha20-Poly1305 AEAD", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• Tor Control & SOCKS5: Private FILESYSTEM UDS (0700)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• allowBackup=false • usesCleartextTraffic=false", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Text(
                "Revoked Service Fingerprints (${revokedKeys.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = OnyraRose
            )
        }

        if (revokedKeys.isEmpty()) {
            item {
                Text(
                    "No revoked onion identities yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
        } else {
            items(revokedKeys, key = { it.keyId }) { key ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Peer ${key.peerId.take(12)} • v${key.version}", style = MaterialTheme.typography.labelLarge)
                        Text("Fingerprint: ${key.fingerprint}", style = MaterialTheme.typography.bodySmall)
                        Text("Onion: ${key.publicKey}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    pendingExportUri?.let { uri ->
        var pass by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        val valid = pass.length >= 8 && pass == confirm
        AlertDialog(
            onDismissRequest = { pendingExportUri = null },
            title = { Text("Encrypt Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a strong password (min 8 chars). Without it, this backup cannot be decrypted.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text("Confirm Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = valid,
                    onClick = {
                        pendingExportUri = null
                        onExportBackup(uri, pass)
                    }
                ) { Text("Save Encrypted") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingExportUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Decrypt & Restore Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the password used when exporting this backup.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Backup Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pass.isNotEmpty(),
                    onClick = {
                        pendingRestoreUri = null
                        onRestoreBackup(uri, pass)
                    }
                ) { Text("Restore") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") }
            }
        )
    }
}
