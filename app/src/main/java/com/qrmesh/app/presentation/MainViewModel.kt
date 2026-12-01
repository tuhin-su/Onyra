package com.qrmesh.app.presentation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.qrmesh.app.core.network.WireGuardMeshManager
import com.qrmesh.app.core.protocol.FrameType
import com.qrmesh.app.core.tor.TorBootstrapState
import com.qrmesh.app.core.tor.TorManager
import com.qrmesh.app.data.db.entity.KeyVersionEntity
import com.qrmesh.app.data.db.entity.PeerEntity
import com.qrmesh.app.data.db.entity.RotationEntity
import com.qrmesh.app.data.repository.KeyRepository
import com.qrmesh.app.data.repository.PeerRepository
import com.qrmesh.app.data.repository.RotationRepository
import com.qrmesh.app.domain.ApprovalManager
import com.qrmesh.app.domain.ConnectionManager
import com.qrmesh.app.domain.IdentityManager
import com.qrmesh.app.domain.LocalDeviceIdentity
import com.qrmesh.app.domain.PairingManager
import com.qrmesh.app.domain.RotationManager
import com.qrmesh.app.domain.VerifiedPairingCandidate
import com.qrmesh.app.service.ConnectionForegroundService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityManager: IdentityManager,
    private val torManager: TorManager,
    private val peerRepository: PeerRepository,
    private val keyRepository: KeyRepository,
    private val rotationRepository: RotationRepository,
    private val pairingManager: PairingManager,
    private val connectionManager: ConnectionManager,
    private val rotationManager: RotationManager,
    private val approvalManager: ApprovalManager,
    private val wireGuardMeshManager: WireGuardMeshManager
) : ViewModel() {

    val torState: StateFlow<TorBootstrapState> = torManager.bootstrapState
    val connectedPeerIds: StateFlow<Set<String>> = connectionManager.connectedPeerIds

    val trustedPeers: StateFlow<List<PeerEntity>> = peerRepository.observeTrustedPeers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingApprovals: StateFlow<List<RotationEntity>> = rotationRepository.observePendingApprovals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val revokedKeys: StateFlow<List<KeyVersionEntity>> = keyRepository.observeRevoked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _localIdentity = MutableStateFlow<LocalDeviceIdentity?>(null)
    val localIdentity: StateFlow<LocalDeviceIdentity?> = _localIdentity.asStateFlow()

    private val _qrPayload = MutableStateFlow<String?>(null)
    val qrPayload: StateFlow<String?> = _qrPayload.asStateFlow()

    private val _scannedCandidate = MutableStateFlow<VerifiedPairingCandidate?>(null)
    val scannedCandidate: StateFlow<VerifiedPairingCandidate?> = _scannedCandidate.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            _localIdentity.value = identityManager.getOrCreateIdentity()
        }
    }

    fun startService() = ConnectionForegroundService.start(context)
    fun stopService() = ConnectionForegroundService.stop(context)

    fun generateQrInvitation() {
        viewModelScope.launch {
            runCatching { pairingManager.createPairingInvitation() }
                .onSuccess { _qrPayload.value = it }
                .onFailure { _statusBanner.value = "QR generation failed: ${it.message}" }
        }
    }

    fun onQrScanned(rawJson: String) {
        runCatching { pairingManager.validateScannedInvitation(rawJson) }
            .onSuccess { _scannedCandidate.value = it }
            .onFailure { _statusBanner.value = "Invalid QR: ${it.message}" }
    }

    fun confirmPairing(displayName: String) {
        val candidate = _scannedCandidate.value ?: return
        viewModelScope.launch {
            runCatching { pairingManager.confirmAndTrustPeer(candidate, displayName) }
                .onSuccess {
                    _scannedCandidate.value = null
                    _statusBanner.value = "Paired with ${it.displayName}"
                }
                .onFailure { _statusBanner.value = "Pairing failed: ${it.message}" }
        }
    }

    fun clearScannedCandidate() {
        _scannedCandidate.value = null
    }

    fun rotateForContact(peerId: String) {
        viewModelScope.launch {
            runCatching { rotationManager.rotateForContact(peerId) }
                .onSuccess { _statusBanner.value = "Rotation v${it.newServiceVersion} sent to contact" }
                .onFailure { _statusBanner.value = "Rotation failed: ${it.message}" }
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

    fun sendMessage(peerId: String, text: String) {
        viewModelScope.launch {
            val sent = connectionManager.sendData(peerId, text.toByteArray(Charsets.UTF_8), FrameType.DATA)
            _statusBanner.value = if (sent) "Encrypted message queued" else "Peer offline"
        }
    }

    fun toggleWireGuardOptIn(peer: PeerEntity, enabled: Boolean) {
        viewModelScope.launch {
            wireGuardMeshManager.setPeerWireGuardOptIn(peer, enabled)
            _statusBanner.value = if (enabled) {
                "WireGuard USB/local IP enabled: ${wireGuardMeshManager.deriveVirtualMeshIp(peer.peerId)}"
            } else {
                "WireGuard disabled; Tor-only mode active"
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }
}
