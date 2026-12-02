package io.github.tuhinsu.onyra

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SyncLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.LanSharePeerConfig
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.onyra.presentation.MainViewModel
import io.github.tuhinsu.onyra.presentation.components.rememberIsWideScreen
import io.github.tuhinsu.onyra.presentation.screens.ChatScreen
import io.github.tuhinsu.onyra.presentation.screens.ContactDetailsScreen
import io.github.tuhinsu.onyra.presentation.screens.ContactsScreen
import io.github.tuhinsu.onyra.presentation.screens.LogsScreen
import io.github.tuhinsu.onyra.presentation.screens.QrPairingScreen
import io.github.tuhinsu.onyra.presentation.screens.RotationScreen
import io.github.tuhinsu.onyra.presentation.screens.SecuritySettingsScreen
import io.github.tuhinsu.onyra.presentation.theme.QRMeshTheme
import io.github.tuhinsu.onyra.service.MessageNotificationService

private enum class OnyraTab {
    CHATS,
    PAIR,
    ROTATIONS,
    SETTINGS
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val deepLinkPeerIdState = mutableStateOf<String?>(null)

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Foreground notification permission handled */ }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkPeerIdState.value = intent.getStringExtra(MessageNotificationService.EXTRA_OPEN_PEER_ID)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkPeerIdState.value = intent?.getStringExtra(MessageNotificationService.EXTRA_OPEN_PEER_ID)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            val vm: MainViewModel = hiltViewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()

            QRMeshTheme(themeMode = themeMode) {
                val torState by vm.torState.collectAsStateWithLifecycle()
                val enabledModes by vm.enabledModes.collectAsStateWithLifecycle()
                val p2pNodes by vm.p2pNodes.collectAsStateWithLifecycle()
                val p2pScanCheck by vm.p2pScanCheck.collectAsStateWithLifecycle()
                val lanShareConfigs by vm.lanShareConfigs.collectAsStateWithLifecycle()
                val activeLanForwards by vm.activeLanForwards.collectAsStateWithLifecycle()
                val backgroundMeshEnabled by vm.backgroundMeshEnabled.collectAsStateWithLifecycle()
                val startOnBoot by vm.startOnBoot.collectAsStateWithLifecycle()
                val localIdentity by vm.localIdentity.collectAsStateWithLifecycle()
                val peers by vm.trustedPeers.collectAsStateWithLifecycle()
                val connectedIds by vm.connectedPeerIds.collectAsStateWithLifecycle()
                val pendingApprovals by vm.pendingApprovals.collectAsStateWithLifecycle()
                val pendingOutboundRotations by vm.pendingOutboundRotations.collectAsStateWithLifecycle()
                val revokedKeys by vm.revokedKeys.collectAsStateWithLifecycle()
                val qrPayload by vm.qrPayload.collectAsStateWithLifecycle()
                val qrExpiresAt by vm.qrExpiresAt.collectAsStateWithLifecycle()
                val isGeneratingQr by vm.isGeneratingQr.collectAsStateWithLifecycle()
                val descriptorStatus by vm.pairingDescriptorStatus.collectAsStateWithLifecycle()
                val pairingProgress by vm.pairingProgress.collectAsStateWithLifecycle()
                val pairingError by vm.pairingError.collectAsStateWithLifecycle()
                val scannedCandidate by vm.scannedCandidate.collectAsStateWithLifecycle()
                val inboundPairing by vm.pendingInboundPairing.collectAsStateWithLifecycle()
                val messagesByPeer by vm.messagesByPeer.collectAsStateWithLifecycle()
                val commQueueItems by vm.communicationQueueItems.collectAsStateWithLifecycle()
                val banner by vm.statusBanner.collectAsStateWithLifecycle()

                var activeTab by remember { mutableStateOf(OnyraTab.CHATS) }
                var selectedPeer by remember { mutableStateOf<PeerEntity?>(null) }
                var showPeerDetails by remember { mutableStateOf(false) }
                var showLogs by remember { mutableStateOf(false) }
                val snackbarHostState = remember { SnackbarHostState() }
                val isWide = rememberIsWideScreen()
                val deepLinkPeerId by deepLinkPeerIdState

                LaunchedEffect(deepLinkPeerId, peers) {
                    val targetId = deepLinkPeerId ?: return@LaunchedEffect
                    val matched = peers.firstOrNull { it.peerId == targetId } ?: return@LaunchedEffect
                    selectedPeer = matched
                    activeTab = OnyraTab.CHATS
                    showPeerDetails = false
                    showLogs = false
                    deepLinkPeerIdState.value = null
                }

                LaunchedEffect(selectedPeer?.peerId, activeTab, showPeerDetails, showLogs) {
                    val activeId = if (!showLogs && activeTab == OnyraTab.CHATS && !showPeerDetails) {
                        selectedPeer?.peerId
                    } else null
                    vm.setActiveChatPeer(activeId)
                }

                LaunchedEffect(banner) {
                    banner?.let {
                        snackbarHostState.showSnackbar(it)
                        vm.clearBanner()
                    }
                }

                val currentPeer = selectedPeer?.let { sel ->
                    peers.firstOrNull { it.peerId == sel.peerId } ?: sel
                }

                BackHandler(enabled = showLogs || currentPeer != null || activeTab != OnyraTab.CHATS) {
                    when {
                        showLogs -> showLogs = false
                        currentPeer != null && showPeerDetails -> showPeerDetails = false
                        currentPeer != null -> {
                            selectedPeer = null
                            showPeerDetails = false
                        }
                        activeTab != OnyraTab.CHATS -> activeTab = OnyraTab.CHATS
                    }
                }

                val routeKey = when {
                    showLogs -> "logs"
                    !isWide && currentPeer != null && activeTab == OnyraTab.CHATS && showPeerDetails -> "details:${currentPeer.peerId}"
                    !isWide && currentPeer != null && activeTab == OnyraTab.CHATS -> "chat:${currentPeer.peerId}"
                    else -> "main"
                }

                AnimatedContent(
                    targetState = routeKey,
                    transitionSpec = {
                        val goingDeeper = targetState != "main" && (initialState == "main" || targetState.startsWith("details:"))
                        if (goingDeeper) {
                            (slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(240)) { -it / 6 } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally(tween(240)) { -it / 4 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(240)) { it / 3 } + fadeOut(tween(180)))
                        }
                    },
                    label = "screen_transition"
                ) { screen ->
                    when {
                        screen == "logs" -> {
                            LogsScreen(
                                onRunTorSelfTest = vm::runTorSelfTest,
                                onBack = { showLogs = false }
                            )
                        }
                        screen.startsWith("details:") && currentPeer != null -> {
                            ContactDetailsScreen(
                                peer = currentPeer,
                                isOnline = connectedIds.contains(currentPeer.peerId),
                                pendingRotations = (pendingOutboundRotations + pendingApprovals).filter { it.peerId == currentPeer.peerId },
                                lanShareConfig = lanShareConfigs[currentPeer.peerId] ?: LanSharePeerConfig(
                                    peerId = currentPeer.peerId,
                                    virtualIp = LanShareManager.assignVirtualIp(currentPeer.peerId)
                                ),
                                activeForwards = activeLanForwards.filter { it.peerId == currentPeer.peerId },
                                onSaveLanShare = vm::saveLanShareConfig,
                                onRotateOnion = { vm.rotateForContact(currentPeer.peerId) },
                                onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                                onEditContact = { name, onion, pubKey ->
                                    vm.editContact(currentPeer.peerId, name, onion, pubKey) { updated ->
                                        selectedPeer = updated
                                    }
                                },
                                onParseUpdateQr = vm::parseContactUpdateQr,
                                onDeleteContact = {
                                    vm.deleteContact(currentPeer.peerId) {
                                        selectedPeer = null
                                        showPeerDetails = false
                                    }
                                },
                                onBack = { showPeerDetails = false }
                            )
                        }
                        screen.startsWith("chat:") && currentPeer != null -> {
                            ChatScreen(
                                peer = currentPeer,
                                isOnline = connectedIds.contains(currentPeer.peerId),
                                messages = messagesByPeer[currentPeer.peerId].orEmpty(),
                                commQueueItem = commQueueItems.firstOrNull { it.peerId == currentPeer.peerId },
                                showBackButton = true,
                                onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                                onConnectNow = { vm.connectPeer(currentPeer.peerId) },
                                onOpenDetails = { showPeerDetails = true },
                                onBack = { selectedPeer = null; showPeerDetails = false }
                            )
                        }
                        else -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!isWide) {
                                NavigationBar {
                                    NavigationBarItem(
                                        selected = activeTab == OnyraTab.CHATS,
                                        onClick = { selectedPeer = null; activeTab = OnyraTab.CHATS },
                                        icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chats") },
                                        label = { Text("Chats") }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == OnyraTab.PAIR,
                                        onClick = { selectedPeer = null; activeTab = OnyraTab.PAIR },
                                        icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = "Pair") },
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
                                                Icon(Icons.Default.SyncLock, contentDescription = "Rotate")
                                            }
                                        },
                                        label = { Text("Rotate") }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == OnyraTab.SETTINGS,
                                        onClick = { selectedPeer = null; activeTab = OnyraTab.SETTINGS },
                                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                                        label = { Text("Settings") }
                                    )
                                }
                            }
                        }
                    ) { padding ->
                        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                            if (isWide) {
                                NavigationRail {
                                    NavigationRailItem(
                                        selected = activeTab == OnyraTab.CHATS,
                                        onClick = { activeTab = OnyraTab.CHATS },
                                        icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null) },
                                        label = { Text("Chats") }
                                    )
                                    NavigationRailItem(
                                        selected = activeTab == OnyraTab.PAIR,
                                        onClick = { activeTab = OnyraTab.PAIR },
                                        icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = null) },
                                        label = { Text("Pair") }
                                    )
                                    NavigationRailItem(
                                        selected = activeTab == OnyraTab.ROTATIONS,
                                        onClick = { activeTab = OnyraTab.ROTATIONS },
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
                                    NavigationRailItem(
                                        selected = activeTab == OnyraTab.SETTINGS,
                                        onClick = { activeTab = OnyraTab.SETTINGS },
                                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                        label = { Text("Settings") }
                                    )
                                }
                                VerticalDivider(modifier = Modifier.fillMaxHeight())
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                Crossfade(
                                    targetState = activeTab,
                                    animationSpec = tween(180),
                                    label = "tab_transition"
                                ) { tab ->
                                    when (tab) {
                                    OnyraTab.CHATS -> {
                                        if (isWide) {
                                            Row(modifier = Modifier.fillMaxSize()) {
                                                Box(modifier = Modifier.weight(0.4f).fillMaxHeight()) {
                                                    ContactsScreen(
                                                        peers = peers,
                                                        connectedPeerIds = connectedIds,
                                                        torState = torState,
                                                        messagesByPeer = messagesByPeer,
                                                        selectedPeerId = currentPeer?.peerId,
                                                        onSelectPeer = { selectedPeer = it; showPeerDetails = false },
                                                        onOpenPairQr = { activeTab = OnyraTab.PAIR },
                                                        onAddManualContact = { name, onion, pubKey ->
                                                            vm.addManualContact(name, onion, pubKey)
                                                        }
                                                    )
                                                }
                                                VerticalDivider(modifier = Modifier.fillMaxHeight())
                                                Box(modifier = Modifier.weight(0.6f).fillMaxHeight()) {
                                                    if (currentPeer == null) {
                                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                            Text(
                                                                "Select a contact to start encrypted Tor chat",
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    } else if (showPeerDetails) {
                                                        ContactDetailsScreen(
                                                            peer = currentPeer,
                                                            isOnline = connectedIds.contains(currentPeer.peerId),
                                                            pendingRotations = (pendingOutboundRotations + pendingApprovals).filter { it.peerId == currentPeer.peerId },
                                                            lanShareConfig = lanShareConfigs[currentPeer.peerId] ?: LanSharePeerConfig(
                                                                peerId = currentPeer.peerId,
                                                                virtualIp = LanShareManager.assignVirtualIp(currentPeer.peerId)
                                                            ),
                                                            activeForwards = activeLanForwards.filter { it.peerId == currentPeer.peerId },
                                                            onSaveLanShare = vm::saveLanShareConfig,
                                                            onRotateOnion = { vm.rotateForContact(currentPeer.peerId) },
                                                            onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                                                            onEditContact = { name, onion, pubKey ->
                                                                vm.editContact(currentPeer.peerId, name, onion, pubKey) { updated ->
                                                                    selectedPeer = updated
                                                                }
                                                            },
                                                            onParseUpdateQr = vm::parseContactUpdateQr,
                                                            onDeleteContact = {
                                                                vm.deleteContact(currentPeer.peerId) {
                                                                    selectedPeer = null
                                                                    showPeerDetails = false
                                                                }
                                                            },
                                                            onBack = { showPeerDetails = false }
                                                        )
                                                    } else {
                                                        ChatScreen(
                                                            peer = currentPeer,
                                                            isOnline = connectedIds.contains(currentPeer.peerId),
                                                            messages = messagesByPeer[currentPeer.peerId].orEmpty(),
                                                            commQueueItem = commQueueItems.firstOrNull { it.peerId == currentPeer.peerId },
                                                            showBackButton = false,
                                                            onSendMessage = { vm.sendMessage(currentPeer.peerId, it) },
                                                            onConnectNow = { vm.connectPeer(currentPeer.peerId) },
                                                            onOpenDetails = { showPeerDetails = true },
                                                            onBack = { selectedPeer = null }
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            ContactsScreen(
                                                peers = peers,
                                                connectedPeerIds = connectedIds,
                                                torState = torState,
                                                messagesByPeer = messagesByPeer,
                                                onSelectPeer = { selectedPeer = it; showPeerDetails = false },
                                                onOpenPairQr = { activeTab = OnyraTab.PAIR },
                                                onAddManualContact = { name, onion, pubKey ->
                                                    vm.addManualContact(name, onion, pubKey)
                                                }
                                            )
                                        }
                                    }
                                    OnyraTab.PAIR -> QrPairingScreen(
                                        torState = torState,
                                        enabledModes = enabledModes,
                                        p2pNodes = p2pNodes,
                                        p2pScanCheck = p2pScanCheck,
                                        descriptorStatus = descriptorStatus,
                                        qrPayload = qrPayload,
                                        qrExpiresAt = qrExpiresAt,
                                        isGeneratingQr = isGeneratingQr,
                                        pairingProgress = pairingProgress,
                                        pairingError = pairingError,
                                        scannedCandidate = scannedCandidate,
                                        onStartMesh = vm::startService,
                                        onGenerateQr = vm::generateQrInvitation,
                                        onQrScanned = vm::onQrScanned,
                                        onApproveP2pNodes = vm::importP2pNodesAndEnable,
                                        onSkipP2pPrompt = vm::dismissP2pScanPrompt,
                                        onOpenSettings = { activeTab = OnyraTab.SETTINGS },
                                        onConfirmPairing = { alias ->
                                            vm.confirmPairing(alias) { activeTab = OnyraTab.CHATS }
                                        },
                                        onDismissCandidate = vm::clearScannedCandidate,
                                        onClearPairingError = vm::clearPairingError
                                    )
                                    OnyraTab.ROTATIONS -> RotationScreen(
                                        peers = peers,
                                        pendingOutbound = pendingOutboundRotations,
                                        pendingApprovals = pendingApprovals,
                                        onRotateKeys = vm::rotateKeys,
                                        onRetryOutbound = vm::retryPendingRotation,
                                        onApprove = vm::approveRotation,
                                        onReject = vm::rejectRotation
                                    )
                                    OnyraTab.SETTINGS -> SecuritySettingsScreen(
                                        torState = torState,
                                        enabledModes = enabledModes,
                                        p2pNodes = p2pNodes,
                                        peers = peers,
                                        lanShareConfigs = lanShareConfigs,
                                        activeLanForwards = activeLanForwards,
                                        backgroundMeshEnabled = backgroundMeshEnabled,
                                        startOnBoot = startOnBoot,
                                        themeMode = themeMode,
                                        trustedPeerCount = peers.size,
                                        connectedPeerCount = connectedIds.size,
                                        localIdentity = localIdentity,
                                        revokedKeys = revokedKeys,
                                        onToggleTransportMode = vm::toggleTransportMode,
                                        onAddP2pNode = vm::addP2pNode,
                                        onRemoveP2pNode = vm::removeP2pNode,
                                        onApplyLanShareGroup = vm::applyLanShareGroup,
                                        onToggleBackgroundMesh = vm::setBackgroundMeshEnabled,
                                        onToggleStartOnBoot = vm::setStartOnBoot,
                                        onChangeThemeMode = vm::setThemeMode,
                                        onRestartMesh = vm::restartService,
                                        onOpenLogs = { showLogs = true },
                                        onExportBackup = vm::exportBackup,
                                        onRestoreBackup = vm::restoreBackup
                                    )
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                }

                inboundPairing?.let { req ->
                    var alias by remember(req.candidate.invitation.deviceId) { mutableStateOf("") }
                    AlertDialog(
                        onDismissRequest = { vm.respondToInboundPairing(false) },
                        title = { Text("Incoming Connection Request") },
                        text = {
                            Column(modifier = Modifier.imePadding()) {
                                Text("Device ${req.candidate.invitation.deviceId.take(12)} scanned your QR and wants to connect both ways.")
                                Text("Fingerprint: ${req.candidate.fingerprint}")
                                OutlinedTextField(
                                    value = alias,
                                    onValueChange = { alias = it },
                                    label = { Text("Contact Name") },
                                    singleLine = true
                                )
                            }
                        },
                        confirmButton = {
                            Button(onClick = { vm.respondToInboundPairing(true, alias) }) {
                                Text("Accept & Connect")
                            }
                        },
                        dismissButton = {
                            OutlinedButton(onClick = { vm.respondToInboundPairing(false) }) {
                                Text("Reject")
                            }
                        }
                    )
                }
            }
        }
    }
}
