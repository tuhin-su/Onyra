package io.github.tuhinsu.onyra.presentation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.tuhinsu.corecommunication.core.network.ActiveLanForward
import io.github.tuhinsu.corecommunication.core.network.LanShareInterface
import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.LanShareOffer
import io.github.tuhinsu.corecommunication.core.network.LanSharePeerConfig
import io.github.tuhinsu.corecommunication.core.network.P2pNodeAddress
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.domain.P2pScanCheckResult
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.MessageStatus
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.data.db.entity.RotationEntity
import io.github.tuhinsu.corecommunication.data.repository.KeyRepository
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.data.repository.RotationRepository
import io.github.tuhinsu.corecommunication.domain.ApprovalManager
import io.github.tuhinsu.corecommunication.domain.BackupManager
import io.github.tuhinsu.corecommunication.domain.CommQueueItem
import io.github.tuhinsu.corecommunication.domain.CommunicationQueue
import io.github.tuhinsu.corecommunication.domain.ConnectionManager
import io.github.tuhinsu.corecommunication.domain.ContactManager
import io.github.tuhinsu.corecommunication.domain.IdentityManager
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity
import io.github.tuhinsu.corecommunication.domain.MessagingManager
import io.github.tuhinsu.corecommunication.domain.PairingManager
import io.github.tuhinsu.corecommunication.domain.RotationManager
import io.github.tuhinsu.corecommunication.domain.RotationScope
import io.github.tuhinsu.corecommunication.domain.VerifiedPairingCandidate
import io.github.tuhinsu.onyra.presentation.theme.ThemeMode
import io.github.tuhinsu.onyra.service.BootCompletedReceiver
import io.github.tuhinsu.onyra.service.ConnectionForegroundService
import io.github.tuhinsu.onyra.service.MessageNotificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val peerId: String,
    val text: String,
    val isOutgoing: Boolean,
    val status: MessageStatus = MessageStatus.SENT,
    val timestamp: Long = System.currentTimeMillis()
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityManager: IdentityManager,
    private val peerRepository: PeerRepository,
    private val keyRepository: KeyRepository,
    private val rotationRepository: RotationRepository,
    private val pairingManager: PairingManager,
    private val connectionManager: ConnectionManager,
    private val contactManager: ContactManager,
    private val communicationQueue: CommunicationQueue,
    private val messagingManager: MessagingManager,
    private val rotationManager: RotationManager,
    private val approvalManager: ApprovalManager,
    private val backupManager: BackupManager,
    private val messageNotificationService: MessageNotificationService,
    private val lanShareManager: LanShareManager
) : ViewModel() {

    val torState: StateFlow<TorBootstrapState> = connectionManager.torState
    val enabledModes: StateFlow<Set<TransportMode>> = connectionManager.enabledModes
    val p2pNodes: StateFlow<List<String>> = connectionManager.p2pNodes
    val lanShareConfigs: StateFlow<Map<String, LanSharePeerConfig>> = lanShareManager.configs
    val remoteLanOffers: StateFlow<Map<String, LanShareOffer>> = lanShareManager.remoteOffers
    val activeLanForwards: StateFlow<List<ActiveLanForward>> = lanShareManager.activeForwards
    private val _p2pScanCheck = MutableStateFlow<P2pScanCheckResult?>(null)
    val p2pScanCheck: StateFlow<P2pScanCheckResult?> = _p2pScanCheck.asStateFlow()
    val connectedPeerIds: StateFlow<Set<String>> = connectionManager.connectedPeerIds
    val communicationQueueItems: StateFlow<List<CommQueueItem>> = communicationQueue.items
    val queuedMessageCount: StateFlow<Int> = messagingManager.observeQueuedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val pendingInboundPairing = pairingManager.pendingInboundPairing
    val pairingDescriptorStatus: StateFlow<String> = connectionManager.pairingDescriptorStatus

    val trustedPeers: StateFlow<List<PeerEntity>> = peerRepository.observeTrustedPeers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingApprovals: StateFlow<List<RotationEntity>> = rotationRepository.observePendingApprovals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingOutboundRotations: StateFlow<List<RotationEntity>> = rotationRepository.observePendingOutbound()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val revokedKeys: StateFlow<List<KeyVersionEntity>> = keyRepository.observeRevoked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _localIdentity = MutableStateFlow<LocalDeviceIdentity?>(null)
    val localIdentity: StateFlow<LocalDeviceIdentity?> = _localIdentity.asStateFlow()

    private val _qrPayload = MutableStateFlow<String?>(null)
    val qrPayload: StateFlow<String?> = _qrPayload.asStateFlow()

    private val _qrExpiresAt = MutableStateFlow(0L)
    val qrExpiresAt: StateFlow<Long> = _qrExpiresAt.asStateFlow()

    private val _isGeneratingQr = MutableStateFlow(false)
    val isGeneratingQr: StateFlow<Boolean> = _isGeneratingQr.asStateFlow()

    private val _pairingProgress = MutableStateFlow<String?>(null)
    val pairingProgress: StateFlow<String?> = _pairingProgress.asStateFlow()

    private val _pairingError = MutableStateFlow<String?>(null)
    val pairingError: StateFlow<String?> = _pairingError.asStateFlow()

    private val _scannedCandidate = MutableStateFlow<VerifiedPairingCandidate?>(null)
    val scannedCandidate: StateFlow<VerifiedPairingCandidate?> = _scannedCandidate.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val prefs = context.getSharedPreferences(BootCompletedReceiver.PREFS_NAME, Context.MODE_PRIVATE)

    val messagesByPeer: StateFlow<Map<String, List<ChatMessage>>> = messagingManager.observeAllMessages()
        .map { list ->
            list.groupBy { it.peerId }.mapValues { (_, msgs) ->
                msgs.map {
                    ChatMessage(
                        id = it.id,
                        peerId = it.peerId,
                        text = it.text,
                        isOutgoing = it.isOutgoing,
                        status = it.status,
                        timestamp = it.timestamp
                    )
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _backgroundMeshEnabled = MutableStateFlow(prefs.getBoolean(BootCompletedReceiver.KEY_BG_MESH, true))
    val backgroundMeshEnabled: StateFlow<Boolean> = _backgroundMeshEnabled.asStateFlow()

    private val _startOnBoot = MutableStateFlow(prefs.getBoolean(BootCompletedReceiver.KEY_START_ON_BOOT, true))
    val startOnBoot: StateFlow<Boolean> = _startOnBoot.asStateFlow()

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name)!!) }
            .getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    init {
        viewModelScope.launch {
            _localIdentity.value = identityManager.getOrCreateIdentity()
        }
        val savedP2pNodes = runCatching {
            val raw = prefs.getString("p2p_nodes", "[]") ?: "[]"
            Json.decodeFromString<List<String>>(raw)
        }.getOrDefault(emptyList())
        connectionManager.setP2pNodes(savedP2pNodes)

        val savedLanShare = runCatching {
            val raw = prefs.getString("lan_share_configs", "[]") ?: "[]"
            Json.decodeFromString<List<LanSharePeerConfig>>(raw)
        }.getOrDefault(emptyList())
        lanShareManager.loadConfigs(savedLanShare)

        val savedModes = BootCompletedReceiver.loadSavedModes(
            prefs.getStringSet(BootCompletedReceiver.KEY_ENABLED_MODES, emptySet()).orEmpty()
        )
        connectionManager.setTransportModes(savedModes)
        // Auto-start background mesh service on startup if enabled and at least one mode is ON
        if (_backgroundMeshEnabled.value && savedModes.isNotEmpty()) {
            ConnectionForegroundService.start(context)
        }
    }

    fun startService() {
        prefs.edit().putBoolean("bg_mesh", true).apply()
        _backgroundMeshEnabled.value = true
        ConnectionForegroundService.start(context)
    }

    fun restartService() {
        prefs.edit().putBoolean("bg_mesh", true).apply()
        _backgroundMeshEnabled.value = true
        ConnectionForegroundService.restart(context)
    }

    fun stopService() {
        prefs.edit().putBoolean("bg_mesh", false).apply()
        _backgroundMeshEnabled.value = false
        ConnectionForegroundService.stop(context)
    }

    fun setBackgroundMeshEnabled(enabled: Boolean) {
        if (enabled) startService() else stopService()
    }

    fun setStartOnBoot(enabled: Boolean) {
        _startOnBoot.value = enabled
        prefs.edit().putBoolean(BootCompletedReceiver.KEY_START_ON_BOOT, enabled).apply()
        _statusBanner.value = if (enabled) "Auto-start on boot enabled" else "Auto-start on boot disabled"
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _themeMode.value = mode
    }

    fun addP2pNode(rawAddress: String): Result<Unit> = runCatching {
        val parsed = P2pNodeAddress.parse(rawAddress)
        val updated = (p2pNodes.value + parsed.raw).distinct()
        saveP2pNodes(updated)
        _statusBanner.value = "Added P2P node"
        if (TransportMode.P2P in enabledModes.value) {
            generateQrInvitation()
        }
    }

    fun removeP2pNode(address: String) {
        val updated = p2pNodes.value.filterNot { it == address }
        saveP2pNodes(updated)
        if (TransportMode.P2P in enabledModes.value) {
            generateQrInvitation()
        }
    }

    fun importP2pNodesAndEnable(nodes: List<String>) {
        val valid = nodes.mapNotNull { runCatching { P2pNodeAddress.parse(it).raw }.getOrNull() }
        val updated = (p2pNodes.value + valid).distinct()
        saveP2pNodes(updated)
        if (TransportMode.P2P !in enabledModes.value) {
            val next = enabledModes.value + TransportMode.P2P
            prefs.edit()
                .putStringSet(BootCompletedReceiver.KEY_ENABLED_MODES, next.map { it.name }.toSet())
                .apply()
            connectionManager.setTransportModes(next)
            if (_backgroundMeshEnabled.value) {
                ConnectionForegroundService.start(context)
            }
        }
        _p2pScanCheck.value = null
        _statusBanner.value = "Added ${valid.size} P2P node(s) & enabled P2P mode"
    }

    fun dismissP2pScanPrompt() {
        _p2pScanCheck.value = null
    }

    fun saveLanShareConfig(config: LanSharePeerConfig) {
        lanShareManager.updatePeerConfig(config)
        val all = lanShareManager.configs.value.values.toList()
        prefs.edit().putString("lan_share_configs", Json.encodeToString(all)).apply()
        _statusBanner.value = if (config.enabled) {
            "LAN Share enabled for peer (${config.virtualIp})"
        } else {
            "LAN Share disabled for peer"
        }
    }

    fun applyLanShareGroup(
        peerIds: Set<String>,
        interfaceType: LanShareInterface,
        targetsRaw: String,
        useVirtualIp: Boolean,
        enabled: Boolean
    ) {
        if (!enabled) {
            lanShareManager.configs.value.values.forEach { existing ->
                if (existing.enabled) {
                    lanShareManager.updatePeerConfig(existing.copy(enabled = false))
                }
            }
        } else {
            peerIds.forEach { id ->
                val existing = lanShareManager.getOrCreateConfig(id)
                lanShareManager.updatePeerConfig(
                    existing.copy(
                        enabled = true,
                        interfaceType = interfaceType,
                        sharedTargetsRaw = targetsRaw,
                        useVirtualIp = useVirtualIp
                    )
                )
            }
        }
        val all = lanShareManager.configs.value.values.toList()
        prefs.edit().putString("lan_share_configs", Json.encodeToString(all)).apply()
        _statusBanner.value = if (enabled) {
            "LAN Share active for ${peerIds.size} profile(s)"
        } else {
            "LAN Share stopped"
        }
    }

    private fun saveP2pNodes(nodes: List<String>) {
        connectionManager.setP2pNodes(nodes)
        prefs.edit().putString("p2p_nodes", Json.encodeToString(nodes)).apply()
    }

    fun toggleTransportMode(mode: TransportMode) {
        val current = enabledModes.value
        val next = if (mode in current) current - mode else current + mode
        prefs.edit()
            .putStringSet(BootCompletedReceiver.KEY_ENABLED_MODES, next.map { it.name }.toSet())
            .apply()
        connectionManager.setTransportModes(next)
        if (_backgroundMeshEnabled.value && next.isNotEmpty()) {
            ConnectionForegroundService.start(context)
        }
        _qrPayload.value = null
        _qrExpiresAt.value = 0L
        _pairingError.value = null
        if (next.isNotEmpty()) {
            generateQrInvitation()
        }
    }

    fun generateQrInvitation() {
        val modes = enabledModes.value
        if (modes.isEmpty()) {
            _qrPayload.value = null
            _qrExpiresAt.value = 0L
            return
        }
        if (TransportMode.TOR in modes && torState.value !is TorBootstrapState.Ready) {
            _qrPayload.value = null
            _qrExpiresAt.value = 0L
            _pairingError.value = "Tor is still connecting. Wait for Tor Ready or switch to LAN / P2P mode."
            return
        }
        _pairingError.value = null
        viewModelScope.launch {
            _isGeneratingQr.value = true
            runCatching { connectionManager.createModeBasedQrInvitation() }
                .onSuccess {
                    _qrPayload.value = it.rawJson
                    _qrExpiresAt.value = it.expiresAt
                }
                .onFailure {
                    _qrPayload.value = null
                    _qrExpiresAt.value = 0L
                    _pairingError.value = it.message ?: "QR generation failed"
                    _statusBanner.value = "QR generation failed: ${it.message}"
                }
            _isGeneratingQr.value = false
        }
    }

    fun onQrScanned(rawJson: String) {
        if (_scannedCandidate.value != null) return
        runCatching { pairingManager.validateScannedInvitation(rawJson) }
            .onSuccess { candidate ->
                val check = pairingManager.analyzeScannedP2pNodes(
                    invite = candidate.invitation,
                    localNodes = p2pNodes.value,
                    enabledModes = enabledModes.value
                )
                _p2pScanCheck.value = if (check.requiresUserPrompt) check else null
                _scannedCandidate.value = candidate
            }
            .onFailure { _statusBanner.value = "Invalid QR: ${it.message}" }
    }

    fun confirmPairing(displayName: String, onSaved: () -> Unit = {}) {
        val candidate = _scannedCandidate.value ?: return
        _scannedCandidate.value = null
        _pairingError.value = null
        _pairingProgress.value = "Starting Tor pairing…"
        viewModelScope.launch {
            runCatching {
                connectionManager.confirmAndTrustWithModes(candidate, displayName) { step ->
                    _pairingProgress.value = step
                }
            }
                .onSuccess { peer ->
                    _pairingProgress.value = null
                    _statusBanner.value = "Paired with ${peer.displayName} — connecting..."
                    onSaved()
                    // Automatically open duplex Tor session so chat goes ONLINE
                    launch { runCatching { connectionManager.connectToPeer(peer.peerId) } }
                }
                .onFailure {
                    _pairingProgress.value = null
                    _pairingError.value = it.message ?: "Pairing failed"
                    _statusBanner.value = "Pairing failed: ${it.message}"
                }
        }
    }

    fun clearPairingError() {
        _pairingError.value = null
    }

    fun clearScannedCandidate() {
        _scannedCandidate.value = null
        _p2pScanCheck.value = null
    }

    fun respondToInboundPairing(accept: Boolean, displayName: String = "") {
        pairingManager.respondToInboundPairing(accept, displayName)
        _statusBanner.value = if (accept) "Pairing accepted — connected both ways" else "Pairing request rejected"
    }

    fun rotateForContact(peerId: String) {
        viewModelScope.launch {
            runCatching { rotationManager.rotateForContact(peerId) }
                .onSuccess { _statusBanner.value = "Rotation v${it.newServiceVersion} sent / queued for contact" }
                .onFailure { _statusBanner.value = "Rotation failed: ${it.message}" }
        }
    }

    fun rotateKeys(scope: RotationScope, targetPeerIds: List<String>?) {
        viewModelScope.launch {
            runCatching { rotationManager.rotateKeys(scope, targetPeerIds) }
                .onSuccess { list ->
                    _localIdentity.value = identityManager.getOrCreateIdentity()
                    val queued = list.count { it.approvalStatus == io.github.tuhinsu.corecommunication.data.db.entity.ApprovalStatus.PENDING_OUTBOUND }
                    val sent = list.size - queued
                    _statusBanner.value = "Key rotated: $sent sent online, $queued queued for offline delivery"
                }
                .onFailure { _statusBanner.value = "Key rotation failed: ${it.message}" }
        }
    }

    fun retryPendingRotation(peerId: String) {
        viewModelScope.launch {
            runCatching {
                rotationManager.flushPendingOutboundForPeer(peerId)
            }.onSuccess { delivered ->
                _statusBanner.value = if (delivered) {
                    "Queued key rotation delivered!"
                } else {
                    "Peer still offline — will retry automatically"
                }
            }.onFailure {
                _statusBanner.value = "Retry failed: ${it.message}"
            }
        }
    }

    fun approveRotation(rotationId: String) {
        viewModelScope.launch {
            approvalManager.approveRotation(rotationId)
                .onSuccess { _statusBanner.value = "New onion identity verified & migrated" }
                .onFailure { _statusBanner.value = "Migration failed (old kept): ${it.message}" }
        }
    }

    fun rejectRotation(rotationId: String) {
        viewModelScope.launch {
            approvalManager.rejectRotation(rotationId)
            _statusBanner.value = "Rotation rejected; existing identity preserved"
        }
    }

    fun setActiveChatPeer(peerId: String?) {
        messageNotificationService.setActiveChatPeer(peerId)
        messagingManager.setActiveChatPeer(peerId)
    }

    fun sendMessage(peerId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            messagingManager.sendMessage(peerId, trimmed)
        }
    }

    fun retryMessage(messageId: String) {
        viewModelScope.launch {
            messagingManager.retryMessage(messageId)
        }
    }

    fun connectPeer(peerId: String) {
        communicationQueue.enqueue(peerId, reason = "manual_connect", immediate = true)
        _statusBanner.value = "Queued Tor v3 connection…"
    }

    fun flushQueues() {
        viewModelScope.launch {
            messagingManager.flushAllQueued()
            _statusBanner.value = "Flushing communication & message queues…"
        }
    }

    fun addManualContact(
        displayName: String,
        onionAddress: String,
        publicKeyBase64: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                contactManager.addManualContact(displayName, onionAddress, publicKeyBase64)
            }.onSuccess { peer ->
                _statusBanner.value = "Added contact ${peer.displayName}"
                onSuccess()
                communicationQueue.enqueue(peer.peerId, reason = "manual_add", immediate = true)
            }.onFailure {
                _statusBanner.value = "Add contact failed: ${it.message}"
            }
        }
    }

    fun parseContactUpdateQr(rawQr: String): Result<VerifiedPairingCandidate> =
        runCatching { pairingManager.validateScannedInvitation(rawQr) }

    fun editContact(
        peerId: String,
        displayName: String,
        onionAddress: String,
        newPublicKeyBase64: String? = null,
        onSuccess: (PeerEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                contactManager.editContact(peerId, displayName, onionAddress, newPublicKeyBase64)
            }.onSuccess { updated ->
                _statusBanner.value = "Updated ${updated.displayName}"
                onSuccess(updated)
            }.onFailure {
                _statusBanner.value = "Update failed: ${it.message}"
            }
        }
    }

    fun deleteContact(peerId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                contactManager.deleteContact(peerId)
            }.onSuccess {
                _statusBanner.value = "Contact deleted"
                onDeleted()
            }.onFailure {
                _statusBanner.value = "Delete failed: ${it.message}"
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun exportBackup(uri: android.net.Uri, password: String) {
        viewModelScope.launch {
            runCatching { backupManager.exportEncryptedBackup(uri, password) }
                .onSuccess { _statusBanner.value = "Encrypted backup exported safely" }
                .onFailure { _statusBanner.value = "Backup failed: ${it.message}" }
        }
    }

    fun restoreBackup(uri: android.net.Uri, password: String) {
        viewModelScope.launch {
            runCatching { backupManager.restoreEncryptedBackup(uri, password) }
                .onSuccess {
                    _localIdentity.value = identityManager.getOrCreateIdentity()
                    _statusBanner.value = "Backup restored! Restarting Tor mesh…"
                    restartService()
                }
                .onFailure { _statusBanner.value = "Restore failed: ${it.message}" }
        }
    }

    fun runTorSelfTest() {
        viewModelScope.launch {
            runCatching { connectionManager.runTorSelfTest() }
                .onSuccess { sec ->
                    AuditLogger.tor("SelfTest", "Tor .onion self-test PASSED in ${"%.1f".format(sec)}s")
                }
                .onFailure {
                    AuditLogger.security("SelfTest", "Tor .onion self-test FAILED", it)
                }
        }
    }
}
