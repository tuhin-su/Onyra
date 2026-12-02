package io.github.tuhinsu.onyra

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SyncLock
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.tuhinsu.onyra.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.presentation.MainViewModel
import io.github.tuhinsu.onyra.presentation.screens.ChatScreen
import io.github.tuhinsu.onyra.presentation.screens.ContactDetailsScreen
import io.github.tuhinsu.onyra.presentation.screens.ContactsScreen
import io.github.tuhinsu.onyra.presentation.screens.DashboardScreen
import io.github.tuhinsu.onyra.presentation.screens.QrPairingScreen
import io.github.tuhinsu.onyra.presentation.screens.RotationScreen
import io.github.tuhinsu.onyra.presentation.screens.SecuritySettingsScreen
import io.github.tuhinsu.onyra.presentation.theme.QRMeshTheme

private enum class OnyraTab {
    CHATS,
    MESH,
    PAIR,
    ROTATIONS,
    SECURITY
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QRMeshTheme {
                val vm: MainViewModel = hiltViewModel()
                val torState by vm.torState.collectAsStateWithLifecycle()
                val localIdentity by vm.localIdentity.collectAsStateWithLifecycle()
                val peers by vm.trustedPeers.collectAsStateWithLifecycle()
                val connectedIds by vm.connectedPeerIds.collectAsStateWithLifecycle()
                val pendingApprovals by vm.pendingApprovals.collectAsStateWithLifecycle()
                val revokedKeys by vm.revokedKeys.collectAsStateWithLifecycle()
                val qrPayload by vm.qrPayload.collectAsStateWithLifecycle()
                val scannedCandidate by vm.scannedCandidate.collectAsStateWithLifecycle()
                val messagesByPeer by vm.messagesByPeer.collectAsStateWithLifecycle()
                val banner by vm.statusBanner.collectAsStateWithLifecycle()

                var activeTab by remember { mutableStateOf(OnyraTab.CHATS) }
                var selectedPeer by remember { mutableStateOf<PeerEntity?>(null) }
                var showPeerDetails by remember { mutableStateOf(false) }
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(banner) {
                    banner?.let {
                        snackbarHostState.showSnackbar(it)
                        vm.clearBanner()
                    }
                }

                val currentPeer = selectedPeer?.let { sel ->
                    peers.firstOrNull { it.peerId == sel.peerId } ?: sel
                }

                // Handle Android hardware & gesture back navigation cleanly
                BackHandler(enabled = currentPeer != null || activeTab != OnyraTab.CHATS) {
                    when {
                        currentPeer != null && showPeerDetails -> showPeerDetails = false
                        currentPeer != null -> {
                            selectedPeer = null
                            showPeerDetails = false
                        }
                        activeTab != OnyraTab.CHATS -> activeTab = OnyraTab.CHATS
                    }
                }

                if (currentPeer != null && activeTab == OnyraTab.CHATS) {
                    if (showPeerDetails) {
                        ContactDetailsScreen(
                            peer = currentPeer,
                            isOnline = connectedIds.contains(currentPeer.peerId),
                            onRotateOnion = { vm.rotateForContact(currentPeer.peerId) },
                            onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                            onToggleWireGuard = { vm.toggleWireGuardOptIn(currentPeer, it) },
                            onBack = { showPeerDetails = false }
                        )
                    } else {
                        ChatScreen(
                            peer = currentPeer,
                            isOnline = connectedIds.contains(currentPeer.peerId),
                            messages = messagesByPeer[currentPeer.peerId].orEmpty(),
                            onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                            onConnectNow = { vm.connectPeer(currentPeer.peerId) },
                            onOpenDetails = { showPeerDetails = true },
                            onBack = { selectedPeer = null; showPeerDetails = false }
                        )
                    }
                } else {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = activeTab == OnyraTab.CHATS,
                                    onClick = { selectedPeer = null; activeTab = OnyraTab.CHATS },
                                    icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null) },
                                    label = { Text("Chats") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == OnyraTab.MESH,
                                    onClick = { selectedPeer = null; activeTab = OnyraTab.MESH },
                                    icon = { Icon(Icons.Default.Hub, contentDescription = null) },
                                    label = { Text("Mesh") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == OnyraTab.PAIR,
                                    onClick = { selectedPeer = null; activeTab = OnyraTab.PAIR },
                                    icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = null) },
                                    label = { Text("Pair") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == OnyraTab.ROTATIONS,
                                    onClick = { selectedPeer = null; activeTab = OnyraTab.ROTATIONS },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (pendingApprovals.isNotEmpty()) {
                                                    Badge { Text("${pendingApprovals.size}") }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.SyncLock, contentDescription = null)
                                        }
                                    },
                                    label = { Text("Rotate") }
                                )
                                NavigationBarItem(
                                    selected = activeTab == OnyraTab.SECURITY,
                                    onClick = { selectedPeer = null; activeTab = OnyraTab.SECURITY },
                                    icon = { Icon(Icons.Default.Security, contentDescription = null) },
                                    label = { Text("Security") }
                                )
                            }
                        }
                    ) { padding ->
                        Column(modifier = Modifier.padding(padding)) {
                            when (activeTab) {
                                OnyraTab.CHATS -> ContactsScreen(
                                    peers = peers,
                                    connectedPeerIds = connectedIds,
                                    torState = torState,
                                    messagesByPeer = messagesByPeer,
                                    onSelectPeer = { selectedPeer = it; showPeerDetails = false },
                                    onOpenPairQr = { activeTab = OnyraTab.PAIR }
                                )
                                OnyraTab.MESH -> DashboardScreen(
                                    torState = torState,
                                    localIdentity = localIdentity,
                                    trustedPeerCount = peers.size,
                                    connectedPeerCount = connectedIds.size,
                                    pendingApprovals = pendingApprovals,
                                    onStartService = vm::startService,
                                    onStopService = vm::stopService,
                                    onOpenRotations = { activeTab = OnyraTab.ROTATIONS }
                                )
                                OnyraTab.PAIR -> QrPairingScreen(
                                    qrPayload = qrPayload,
                                    scannedCandidate = scannedCandidate,
                                    onGenerateQr = vm::generateQrInvitation,
                                    onQrScanned = vm::onQrScanned,
                                    onConfirmPairing = { alias ->
                                        vm.confirmPairing(alias) { activeTab = OnyraTab.CHATS }
                                    },
                                    onDismissCandidate = vm::clearScannedCandidate
                                )
                                OnyraTab.ROTATIONS -> RotationScreen(
                                    pendingApprovals = pendingApprovals,
                                    onApprove = vm::approveRotation,
                                    onReject = vm::rejectRotation
                                )
                                OnyraTab.SECURITY -> SecuritySettingsScreen(
                                    localIdentity = localIdentity,
                                    revokedKeys = revokedKeys
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
