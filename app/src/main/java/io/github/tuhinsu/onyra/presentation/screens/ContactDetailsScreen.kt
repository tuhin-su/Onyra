package io.github.tuhinsu.onyra.presentation.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.tuhinsu.corecommunication.core.network.ActiveLanForward
import io.github.tuhinsu.corecommunication.core.network.LanShareInterface
import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.LanSharePeerConfig
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.domain.VerifiedPairingCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ContactDetailsScreen(
    peer: PeerEntity,
    isOnline: Boolean,
    pendingRotations: List<RotationEntity> = emptyList(),
    lanShareConfig: LanSharePeerConfig = LanSharePeerConfig(
        peerId = peer.peerId,
        virtualIp = LanShareManager.assignVirtualIp(peer.peerId)
    ),
    activeForwards: List<ActiveLanForward> = emptyList(),
    onSaveLanShare: (LanSharePeerConfig) -> Unit = {},
    onRotateOnion: () -> Unit,
    onSendMessage: (String) -> Unit,
    onEditContact: (displayName: String, onionAddress: String, publicKeyBase64: String?) -> Unit = { _, _, _ -> },
    onParseUpdateQr: (String) -> Result<VerifiedPairingCandidate> = { Result.failure(UnsupportedOperationException()) },
    onDeleteContact: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var msgText by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }
    var showQrUpdateScanner by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var editName by remember(peer.displayName) { mutableStateOf(peer.displayName) }
    var editOnion by remember(peer.currentOnionAddress) { mutableStateOf(peer.currentOnionAddress) }
    var editPubKey by remember(peer.identityPublicKey) { mutableStateOf(peer.identityPublicKey) }
    var qrScanError by remember { mutableStateOf<String?>(null) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
        if (granted) showQrUpdateScanner = true
    }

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

        if (pendingRotations.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Pending Key Rotation", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    pendingRotations.forEach { rot ->
                        val msg = if (rot.approvalStatus == ApprovalStatus.PENDING_OUTBOUND) {
                            "Key rotation v${rot.newServiceVersion} queued — will send automatically when peer is online."
                        } else {
                            "Peer sent key rotation v${rot.newServiceVersion} — open Rotations tab to Approve or Reject."
                        }
                        Text(msg, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth().animateContentSize()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Identity & Onion Service", style = MaterialTheme.typography.titleMedium)
                Text("Status: ${if (isOnline) "Connected (Tor Duplex)" else "Offline"}")
                Text("Device ID: ${peer.peerId}", style = MaterialTheme.typography.bodySmall)
                Text("Fingerprint: ${peer.identityFingerprint}", style = MaterialTheme.typography.bodySmall)
                Text("Current Onion (v${peer.serviceKeyVersion}): ${peer.currentOnionAddress}", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRotateOnion) {
                    Text("Rotate Onion Identity (Contact-Only)")
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            editName = peer.displayName
                            editOnion = peer.currentOnionAddress
                            editPubKey = peer.identityPublicKey
                            qrScanError = null
                            showEditDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Edit Contact")
                    }
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delete Contact")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth().animateContentSize()) {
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

        LanShareProfileCard(
            peerName = peer.displayName,
            config = lanShareConfig,
            activeForwards = activeForwards,
            onSave = onSaveLanShare
        )
    }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Contact & Keys") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editOnion,
                        onValueChange = { editOnion = it },
                        label = { Text("Tor v3 .onion Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editPubKey,
                        onValueChange = { editPubKey = it },
                        label = { Text("Ed25519 Public Key (Base64)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            qrScanError = null
                            if (hasCameraPerm) {
                                showQrUpdateScanner = true
                            } else {
                                permLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Scan QR to Update Key & .onion")
                    }
                    qrScanError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditContact(editName, editOnion, editPubKey)
                        showEditDialog = false
                    },
                    enabled = editName.isNotBlank() && editOnion.isNotBlank() && editPubKey.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showQrUpdateScanner && hasCameraPerm) {
        AlertDialog(
            onDismissRequest = { showQrUpdateScanner = false },
            title = { Text("Scan Contact QR") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    QrCameraScanner(
                        modifier = Modifier.fillMaxSize(),
                        onBarcode = { raw ->
                            showQrUpdateScanner = false
                            onParseUpdateQr(raw)
                                .onSuccess { candidate ->
                                    val inv = candidate.invitation
                                    if (inv.onionAddress.isNotBlank()) editOnion = inv.onionAddress
                                    if (inv.identityPublicKey.isNotBlank()) editPubKey = inv.identityPublicKey
                                }
                                .onFailure { qrScanError = "Invalid QR: ${it.message}" }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showQrUpdateScanner = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${peer.displayName}?") },
            text = {
                Text("This permanently removes this contact, disconnects active Tor sessions, clears queued tasks, and deletes all chat messages.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteContact()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LanShareProfileCard(
    peerName: String,
    config: LanSharePeerConfig,
    activeForwards: List<ActiveLanForward>,
    onSave: (LanSharePeerConfig) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedEndpoint by remember { mutableStateOf<String?>(null) }
    var enabled by remember(config.peerId, config.enabled) { mutableStateOf(config.enabled) }
    var ifaceType by remember(config.peerId, config.interfaceType) { mutableStateOf(config.interfaceType) }
    var targetsRaw by remember(config.peerId, config.sharedTargetsRaw) { mutableStateOf(config.sharedTargetsRaw) }
    var useVirtualIp by remember(config.peerId, config.useVirtualIp) { mutableStateOf(config.useVirtualIp) }
    var detectedIfaces by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(ifaceType) {
        detectedIfaces = withContext(Dispatchers.IO) {
            LanShareManager.discoverLocalInterfaces(ifaceType)
        }
    }

    Card(modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Share LAN / Virtual IP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Tailscale-style USB/LAN sharing for this contact only",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { next ->
                        enabled = next
                        onSave(
                            config.copy(
                                enabled = next,
                                interfaceType = ifaceType,
                                sharedTargetsRaw = targetsRaw,
                                useVirtualIp = useVirtualIp
                            )
                        )
                    }
                )
            }

            Text(
                "Opt-in only: unlike Tor-only mode, direct/LAN sharing exposes local service endpoints to this selected peer.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Text("Select Interface", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LanShareInterface.entries.forEach { entry ->
                    FilterChip(
                        selected = ifaceType == entry,
                        onClick = { ifaceType = entry },
                        label = { Text(entry.label) }
                    )
                }
            }

            if (detectedIfaces.isNotEmpty()) {
                Text(
                    "Detected: ${detectedIfaces.joinToString { "${it.first} (${it.second})" }}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = targetsRaw,
                onValueChange = { targetsRaw = it },
                label = { Text("IPs / Ranges / Ports to Share") },
                placeholder = { Text("e.g. 192.168.42.10:8080, 192.168.1.0/24") },
                supportingText = { Text("Comma-separated IPs, host:port, or CIDR ranges") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Assign Virtual IP (100.64.x.y)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Assigned: ${config.virtualIp}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Switch(checked = useVirtualIp, onCheckedChange = { useVirtualIp = it })
            }

            Button(
                onClick = {
                    onSave(
                        config.copy(
                            enabled = enabled,
                            interfaceType = ifaceType,
                            sharedTargetsRaw = targetsRaw,
                            useVirtualIp = useVirtualIp
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (enabled) "Update LAN Share" else "Save LAN Share Rules")
            }

            if (activeForwards.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Shared With You by $peerName (Virtual IP: ${activeForwards.first().virtualIp})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        activeForwards.forEach { fwd ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (fwd.isSocksProxy) "SOCKS5 Proxy (CIDR / All Shared IPs)" else "Direct Forward (${fwd.remoteTarget})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        fwd.localBindEndpoint,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(fwd.localBindEndpoint))
                                    copiedEndpoint = fwd.localBindEndpoint
                                }) {
                                    Icon(
                                        imageVector = if (copiedEndpoint == fwd.localBindEndpoint) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = "Copy endpoint",
                                        tint = if (copiedEndpoint == fwd.localBindEndpoint) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
