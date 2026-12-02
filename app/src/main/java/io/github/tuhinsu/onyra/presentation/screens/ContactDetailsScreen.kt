package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity

@Composable
fun ContactDetailsScreen(
    peer: PeerEntity,
    isOnline: Boolean,
    pendingRotations: List<RotationEntity> = emptyList(),
    onRotateOnion: () -> Unit,
    onSendMessage: (String) -> Unit,
    onEditContact: (displayName: String, onionAddress: String) -> Unit = { _, _ -> },
    onDeleteContact: () -> Unit = {},
    onBack: () -> Unit
) {
    var msgText by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var editName by remember(peer.displayName) { mutableStateOf(peer.displayName) }
    var editOnion by remember(peer.currentOnionAddress) { mutableStateOf(peer.currentOnionAddress) }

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
            title = { Text("Edit Contact") },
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
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditContact(editName, editOnion)
                        showEditDialog = false
                    },
                    enabled = editName.isNotBlank() && editOnion.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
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
