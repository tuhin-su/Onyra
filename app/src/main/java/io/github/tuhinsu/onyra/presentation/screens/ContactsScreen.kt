package io.github.tuhinsu.onyra.presentation.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.onyra.core.tor.TorBootstrapState
import io.github.tuhinsu.onyra.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.presentation.ChatMessage
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import kotlin.math.absoluteValue

@Composable
fun ContactsScreen(
    peers: List<PeerEntity>,
    connectedPeerIds: Set<String>,
    torState: TorBootstrapState,
    messagesByPeer: Map<String, List<ChatMessage>>,
    onSelectPeer: (PeerEntity) -> Unit,
    onOpenPairQr: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(peers, query) {
        if (query.isBlank()) peers
        else peers.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.currentOnionAddress.contains(query, ignoreCase = true)
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenPairQr,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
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
            // Modern Telegram/WhatsApp Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.onyra_logo_full),
                        contentDescription = "Onyra",
                        modifier = Modifier.size(32.dp).clip(CircleShape)
                    )
                    Text("Onyra", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                TorStatusPill(torState)
            }

            // Search bar
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search encrypted chats…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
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
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No encrypted chats yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Tap the QR button below to pair a trusted device over Tor v3.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.peerId }) { peer ->
                        val isOnline = connectedPeerIds.contains(peer.peerId)
                        val lastMsg = messagesByPeer[peer.peerId]?.lastOrNull()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (peer.wireGuardOptIn) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                "WG USB",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    lastMsg?.text ?: "Tor v${peer.serviceKeyVersion} • ${peer.currentOnionAddress.take(16)}…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 80.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TorStatusPill(state: TorBootstrapState) {
    val (label, dotColor) = when (state) {
        TorBootstrapState.Ready -> "Tor Ready" to OnyraOnlineGreen
        is TorBootstrapState.Bootstrapping -> "Tor ${state.percent}%" to Color(0xFFF59E0B)
        TorBootstrapState.Starting -> "Starting" to Color(0xFFF59E0B)
        is TorBootstrapState.Error -> "Tor Error" to MaterialTheme.colorScheme.error
        TorBootstrapState.Stopped -> "Offline" to MaterialTheme.colorScheme.outline
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun PeerAvatar(name: String, seed: String, isOnline: Boolean, sizeDp: Int = 48) {
    val palette = listOf(
        Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF059669),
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
