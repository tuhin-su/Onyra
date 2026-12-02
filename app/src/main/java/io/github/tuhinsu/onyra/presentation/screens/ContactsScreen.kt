package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.util.TimeFormatter
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.presentation.ChatMessage
import io.github.tuhinsu.onyra.presentation.components.StatusBadgeChip
import io.github.tuhinsu.onyra.presentation.theme.OnyraAmber
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientEnd
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientStart
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import io.github.tuhinsu.onyra.presentation.theme.OnyraTeal
import kotlin.math.absoluteValue

private enum class ChatFilter(val label: String) {
    ALL("All"),
    ONLINE("Online")
}

@Composable
fun ContactsScreen(
    peers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    torState: TorBootstrapState,
    messagesByPeer: Map<String, List<ChatMessage>>,
    selectedPeerId: String? = null,
    onSelectPeer: (PeerEntity) -> Unit,
    onOpenPairQr: () -> Unit,
    onAddManualContact: (displayName: String, onion: String, pubKeyB64: String) -> Unit = { _, _, _ -> }
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ChatFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newOnion by remember { mutableStateOf("") }
    var newPubKey by remember { mutableStateOf("") }

    val filtered = remember(peers, query, filter, connectedPeerIds) {
        peers.filter { peer ->
            val matchesQuery = query.isBlank() ||
                peer.displayName.contains(query, ignoreCase = true) ||
                peer.currentOnionAddress.contains(query, ignoreCase = true)
            val matchesFilter = when (filter) {
                ChatFilter.ALL -> true
                ChatFilter.ONLINE -> connectedPeerIds.contains(peer.peerId)
            }
            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenPairQr,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.QrCode2, contentDescription = "Pair New Contact")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
        ) {
            // Colorful Onyra Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                OnyraGradientStart.copy(alpha = 0.14f),
                                OnyraGradientEnd.copy(alpha = 0.10f)
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.onyra_logo_full),
                        contentDescription = "Onyra",
                        modifier = Modifier.size(34.dp).clip(CircleShape)
                    )
                    Column {
                        Text("Onyra", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "${peers.size} trusted • ${connectedPeerIds.size} online",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact Manually")
                    }
                    TorStatusPill(torState)
                }
            }

            // Search bar
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search encrypted chats…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // Smart Quick Filter Chips
            val onlineCount = remember(peers, connectedPeerIds) {
                peers.count { connectedPeerIds.contains(it.peerId) }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatFilter.entries.forEach { item ->
                    val count = if (item == ChatFilter.ALL) peers.size else onlineCount
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text("${item.label} ($count)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Crossfade(
                targetState = filtered.isEmpty(),
                animationSpec = tween(180),
                label = "contacts_empty_toggle",
                modifier = Modifier.weight(1f)
            ) { isEmpty ->
                if (isEmpty) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when {
                                peers.isEmpty() -> "No encrypted chats yet"
                                query.isNotBlank() -> "No contacts match \"$query\""
                                else -> "No contacts online right now"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                peers.isEmpty() -> "Tap the QR button below to pair a trusted device."
                                query.isNotBlank() -> "Try a different name or .onion prefix."
                                else -> "Switch to All to message offline contacts (messages auto-queue)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (query.isNotBlank() || filter != ChatFilter.ALL) {
                            Spacer(modifier = Modifier.height(12.dp))
                            TextButton(onClick = {
                                query = ""
                                filter = ChatFilter.ALL
                            }) {
                                Text("Reset Filters")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(filtered, key = { it.peerId }) { peer ->
                            val isOnline = connectedPeerIds.contains(peer.peerId)
                            val isSelected = selectedPeerId == peer.peerId
                            val rowBg by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else Color.Transparent,
                                label = "contact_row_bg"
                            )
                            val lastMsg = messagesByPeer[peer.peerId]?.lastOrNull()
                            Column(modifier = Modifier.animateItem()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .clickable { onSelectPeer(peer) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PeerAvatar(name = peer.displayName, seed = peer.peerId, isOnline = isOnline, sizeDp = 50)
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                peer.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (lastMsg != null) {
                                                Text(
                                                    TimeFormatter.formatHourMinute(lastMsg.timestamp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            lastMsg?.text ?: "Tor v${peer.serviceKeyVersion} • ${peer.currentOnionAddress.take(16)}…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isOnline) OnyraOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 80.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text("Add Trusted Contact") },
                text = {
                    Column(
                        modifier = Modifier.imePadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = { Text("Display Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newOnion,
                            onValueChange = { newOnion = it },
                            label = { Text("Tor v3 .onion Address") },
                            placeholder = { Text("56chars….onion") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newPubKey,
                            onValueChange = { newPubKey = it },
                            label = { Text("Ed25519 Public Key (Base64)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onAddManualContact(newName, newOnion, newPubKey)
                            newName = ""
                            newOnion = ""
                            newPubKey = ""
                            showAddDialog = false
                        },
                        enabled = newName.isNotBlank() && newOnion.isNotBlank() && newPubKey.isNotBlank()
                    ) { Text("Add") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
fun TorStatusPill(state: TorBootstrapState) {
    val (label, dotColor) = when (state) {
        TorBootstrapState.Ready -> "Tor Ready" to OnyraOnlineGreen
        is TorBootstrapState.Bootstrapping -> "Tor ${state.percent}%" to OnyraAmber
        TorBootstrapState.Starting -> "Starting" to OnyraAmber
        is TorBootstrapState.Error -> "Tor Error" to MaterialTheme.colorScheme.error
        TorBootstrapState.Stopped -> "Offline" to MaterialTheme.colorScheme.outline
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = dotColor.copy(alpha = 0.15f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(label, style = MaterialTheme.typography.labelMedium, color = dotColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun PeerAvatar(name: String, seed: String, isOnline: Boolean, sizeDp: Int = 48) {
    val palette = listOf(
        Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF0D9488),
        Color(0xFFD97706), Color(0xFFDB2777), Color(0xFF0891B2)
    )
    val bg = palette[seed.hashCode().absoluteValue % palette.size]
    val initials = name.trim().split(" ")
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "O" }

    Box(modifier = Modifier.size(sizeDp.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isOnline) Modifier.border(2.dp, OnyraOnlineGreen, CircleShape).padding(2.dp)
                    else Modifier
                )
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                initials,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (isOnline) {
            Box(
                modifier = Modifier
                    .size((sizeDp * 0.28f).dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(OnyraOnlineGreen)
            )
        }
    }
}
