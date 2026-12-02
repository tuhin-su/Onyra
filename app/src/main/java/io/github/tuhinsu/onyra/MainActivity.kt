package io.github.tuhinsu.onyra

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SyncLock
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
import io.github.tuhinsu.onyra.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.presentation.MainViewModel
import io.github.tuhinsu.onyra.presentation.screens.ContactDetailsScreen
import io.github.tuhinsu.onyra.presentation.screens.ContactsScreen
import io.github.tuhinsu.onyra.presentation.screens.DashboardScreen
import io.github.tuhinsu.onyra.presentation.screens.QrPairingScreen
import io.github.tuhinsu.onyra.presentation.screens.RotationScreen
import io.github.tuhinsu.onyra.presentation.screens.SecuritySettingsScreen
import io.github.tuhinsu.onyra.presentation.theme.QRMeshTheme
import dagger.hilt.android.AndroidEntryPoint

private enum class OnyraTab(val label: String) {
    DASHBOARD("Dashboard"),
    CONTACTS("Contacts"),
    PAIR("Pair QR"),
    ROTATIONS("Rotations"),
    SECURITY("Security")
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
                val banner by vm.statusBanner.collectAsStateWithLifecycle()

                var activeTab by remember { mutableStateOf(OnyraTab.DASHBOARD) }
                var selectedPeer by remember { mutableStateOf<PeerEntity?>(null) }
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(banner) {
                    banner?.let {
                        snackbarHostState.showSnackbar(it)
                        vm.clearBanner()
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = activeTab == OnyraTab.DASHBOARD,
                                onClick = { selectedPeer = null; activeTab = OnyraTab.DASHBOARD },
                                icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                                label = { Text("Mesh") }
                            )
                            NavigationBarItem(
                                selected = activeTab == OnyraTab.CONTACTS,
                                onClick = { selectedPeer = null; activeTab = OnyraTab.CONTACTS },
                                icon = { Icon(Icons.Default.Contacts, contentDescription = null) },
                                label = { Text("Contacts") }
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
                                icon = { Icon(Icons.Default.SyncLock, contentDescription = null) },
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
                        val currentPeer = selectedPeer?.let { sel ->
                            peers.firstOrNull { it.peerId == sel.peerId } ?: sel
                        }
                        if (currentPeer != null && activeTab == OnyraTab.CONTACTS) {
                            ContactDetailsScreen(
                                peer = currentPeer,
                                isOnline = connectedIds.contains(currentPeer.peerId),
                                onRotateOnion = { vm.rotateForContact(currentPeer.peerId) },
                                onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                                onToggleWireGuard = { vm.toggleWireGuardOptIn(currentPeer, it) },
                                onBack = { selectedPeer = null }
                            )
                        } else {
                            when (activeTab) {
                                OnyraTab.DASHBOARD -> DashboardScreen(
                                    torState = torState,
                                    localIdentity = localIdentity,
                                    trustedPeerCount = peers.size,
                                    connectedPeerCount = connectedIds.size,
                                    pendingApprovals = pendingApprovals,
                                    onStartService = vm::startService,
                                    onStopService = vm::stopService,
                                    onOpenRotations = { activeTab = OnyraTab.ROTATIONS }
                                )
                                OnyraTab.CONTACTS -> ContactsScreen(
                                    peers = peers,
                                    connectedPeerIds = connectedIds,
                                    onSelectPeer = { selectedPeer = it }
                                )
                                OnyraTab.PAIR -> QrPairingScreen(
                                    qrPayload = qrPayload,
                                    scannedCandidate = scannedCandidate,
                                    onGenerateQr = vm::generateQrInvitation,
                                    onQrScanned = vm::onQrScanned,
                                    onConfirmPairing = vm::confirmPairing,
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
