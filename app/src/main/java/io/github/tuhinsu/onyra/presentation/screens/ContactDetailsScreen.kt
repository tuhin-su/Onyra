package io.github.tuhinsu.onyra.presentation.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.domain.VerifiedPairingCandidate

@Composable
fun ContactDetailsScreen(
    peer: PeerEntity,
    isOnline: Boolean,
    pendingRotations: List<RotationEntity> = emptyList(),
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
