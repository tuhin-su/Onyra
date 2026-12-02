package io.github.tuhinsu.onyra.presentation.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tuhinsu.corecommunication.core.network.ActiveLanForward
import io.github.tuhinsu.corecommunication.core.network.LanShareInterface
import io.github.tuhinsu.corecommunication.core.network.LanShareManager
import io.github.tuhinsu.corecommunication.core.network.LanSharePeerConfig
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.data.db.entity.KeyVersionEntity
import io.github.tuhinsu.corecommunication.data.db.entity.PeerEntity
import io.github.tuhinsu.corecommunication.domain.LocalDeviceIdentity
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.onyra.presentation.components.ColorfulIconBadge
import io.github.tuhinsu.onyra.presentation.components.SectionHeader
import io.github.tuhinsu.onyra.presentation.components.StatusBadgeChip
import io.github.tuhinsu.onyra.presentation.components.rememberIsWideScreen
import io.github.tuhinsu.onyra.presentation.theme.OnyraAmber
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientEnd
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientStart
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import io.github.tuhinsu.onyra.presentation.theme.OnyraPurple
import io.github.tuhinsu.onyra.presentation.theme.OnyraRose
import io.github.tuhinsu.onyra.presentation.theme.OnyraTeal
import io.github.tuhinsu.onyra.presentation.theme.ThemeMode

@Composable
fun SecuritySettingsScreen(
    torState: TorBootstrapState,
    enabledModes: Set<TransportMode> = emptySet(),
    p2pNodes: List<String> = emptyList(),
    peers: List<PeerEntity> = emptyList(),
    lanShareConfigs: Map<String, LanSharePeerConfig> = emptyMap(),
    activeLanForwards: List<ActiveLanForward> = emptyList(),
    backgroundMeshEnabled: Boolean,
    startOnBoot: Boolean = true,
    themeMode: ThemeMode,
    trustedPeerCount: Int,
    connectedPeerCount: Int,
    localIdentity: LocalDeviceIdentity?,
    revokedKeys: List<KeyVersionEntity>,
    onToggleTransportMode: (TransportMode) -> Unit = {},
    onAddP2pNode: (String) -> Result<Unit> = { Result.success(Unit) },
    onRemoveP2pNode: (String) -> Unit = {},
    onApplyLanShareGroup: (Set<String>, LanShareInterface, String, Boolean, Boolean) -> Unit = { _, _, _, _, _ -> },
    onToggleBackgroundMesh: (Boolean) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit = {},
    onChangeThemeMode: (ThemeMode) -> Unit,
    onRestartMesh: () -> Unit,
    onOpenLogs: () -> Unit,
    onExportBackup: (Uri, String) -> Unit,
    onRestoreBackup: (Uri, String) -> Unit
) {
    FlagSecureEffect()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isWide = rememberIsWideScreen()
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var ignoringBattery by remember {
        mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }
    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showAddP2pNodeDialog by remember { mutableStateOf(false) }
    var revokedExpanded by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> pendingExportUri = uri }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestoreUri = uri }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .then(if (isWide) Modifier.widthIn(max = 720.dp) else Modifier)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsHeroHeader(
                    torState = torState,
                    connectedPeerCount = connectedPeerCount,
                    trustedPeerCount = trustedPeerCount,
                    activeModeCount = enabledModes.size
                )
            }

            item { SectionHeader("Mesh & Background") }

            item {
                SettingsGroupCard {
                    SettingsToggleRow(
                        icon = Icons.Default.Hub,
                        iconTint = OnyraTeal,
                        title = "Background Tor Mesh",
                        subtitle = "Stay reachable over Tor v3 in background",
                        checked = backgroundMeshEnabled,
                        onCheckedChange = onToggleBackgroundMesh
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Default.PowerSettingsNew,
                        iconTint = OnyraPurple,
                        title = "Start on Boot",
                        subtitle = "Auto-start enabled modes after device restart",
                        checked = startOnBoot,
                        onCheckedChange = onToggleStartOnBoot
                    )
                    SettingsDivider()
                    TorEngineStatusBlock(
                        torState = torState,
                        connectedPeerCount = connectedPeerCount,
                        trustedPeerCount = trustedPeerCount,
                        onRestartMesh = onRestartMesh,
                        onOpenLogs = onOpenLogs
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Default.BatteryChargingFull,
                        iconTint = if (ignoringBattery) OnyraOnlineGreen else OnyraAmber,
                        title = "Battery Optimization",
                        subtitle = if (ignoringBattery) {
                            "Unrestricted — background mesh stays alive"
                        } else {
                            "Restricted — tap to allow unrestricted background run"
                        },
                        trailing = {
                            if (ignoringBattery) {
                                StatusBadgeChip("Unrestricted", OnyraOnlineGreen)
                            } else {
                                StatusBadgeChip("Allow", OnyraAmber)
                            }
                        },
                        onClick = {
                            if (!ignoringBattery) {
                                runCatching {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                                ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                            }
                        }
                    )
                }
            }

            item { SectionHeader("Communication Modes") }

            item {
                SettingsGroupCard {
                    val modes = listOf(
                        ModeSpec(
                            mode = TransportMode.TOR,
                            icon = Icons.Default.VpnLock,
                            tint = OnyraPurple,
                            title = "Tor v3 (TOR)",
                            description = "Anonymous .onion circuits over private UDS & loopback"
                        ),
                        ModeSpec(
                            mode = TransportMode.LAN,
                            icon = Icons.Default.Wifi,
                            tint = OnyraTeal,
                            title = "LAN (Local Network)",
                            description = "All local links: Wi-Fi, Ethernet, Hotspot, USB Tethering & Wi-Fi Direct"
                        ),
                        ModeSpec(
                            mode = TransportMode.P2P,
                            icon = Icons.Default.Dns,
                            tint = OnyraAmber,
                            title = "P2P Nodes (External / Multiaddr)",
                            description = "User-configured libp2p / P2P server addresses (opt-in; exposes IP to node)"
                        )
                    )
                    modes.forEachIndexed { index, spec ->
                        if (index > 0) SettingsDivider()
                        SettingsToggleRow(
                            icon = spec.icon,
                            iconTint = spec.tint,
                            title = spec.title,
                            subtitle = spec.description,
                            checked = spec.mode in enabledModes,
                            onCheckedChange = { onToggleTransportMode(spec.mode) }
                        )
                    }
                    SettingsDivider()
                    P2pNodesBlock(
                        p2pNodes = p2pNodes,
                        onAddClick = { showAddP2pNodeDialog = true },
                        onRemove = onRemoveP2pNode
                    )
                }
            }

            item { SectionHeader("LAN Share & Virtual IP Mesh") }

            item {
                SettingsGroupCard {
                    LanShareSettingsBlock(
                        peers = peers,
                        lanShareConfigs = lanShareConfigs,
                        activeForwards = activeLanForwards,
                        onApplyGroup = onApplyLanShareGroup
                    )
                }
            }

            item { SectionHeader("Appearance") }

            item {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ColorfulIconBadge(Icons.Default.Palette, OnyraPurple)
                            Column {
                                Text(
                                    "App Theme",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Choose how Onyra looks on this device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        ThemeSegmentedSelector(
                            selected = themeMode,
                            onSelect = onChangeThemeMode
                        )
                    }
                }
            }

            item { SectionHeader("Backup & Restore") }

            item {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ColorfulIconBadge(Icons.Default.Key, OnyraAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Encrypted Vault Backup",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "PBKDF2 + AES-256-GCM for identity, contacts, onion keys & history",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Default.CloudUpload,
                        iconTint = OnyraTeal,
                        title = "Export Encrypted Backup",
                        subtitle = "Save a password-protected .onyra archive",
                        trailing = {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = { exportLauncher.launch("onyra-backup.onyra") }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Default.CloudDownload,
                        iconTint = OnyraPurple,
                        title = "Restore from Backup",
                        subtitle = "Decrypt and import an existing .onyra archive",
                        trailing = {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = { restoreLauncher.launch(arrayOf("*/*")) }
                    )
                }
            }

            item { SectionHeader("Identity & Security") }

            item {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ColorfulIconBadge(Icons.Default.Shield, OnyraPurple)
                            Column {
                                Text(
                                    "Cryptographic Identity",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Hardware-backed Keystore protection",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        localIdentity?.let { identity ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CryptoDetailRow(
                                        label = "Device ID",
                                        value = identity.deviceId,
                                        singleLine = true
                                    )
                                    CryptoDetailRow(
                                        label = "Fingerprint",
                                        value = identity.fingerprint,
                                        singleLine = false
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SecurityGuaranteeItem("Ed25519 Identity wrapped in Android Keystore (AES-256-GCM)")
                            SecurityGuaranteeItem("X25519 + HKDF-SHA256 + ChaCha20-Poly1305 AEAD")
                            SecurityGuaranteeItem("Tor Control & SOCKS5 via private FILESYSTEM UDS (0700)")
                            SecurityGuaranteeItem("allowBackup=false • usesCleartextTraffic=false • 0 open ports")
                        }
                    }
                }
            }

            item {
                SettingsGroupCard {
                    SettingsActionRow(
                        icon = Icons.Default.Lock,
                        iconTint = OnyraRose,
                        title = "Revoked Service Fingerprints",
                        subtitle = if (revokedKeys.isEmpty()) {
                            "No revoked onion identities"
                        } else {
                            "${revokedKeys.size} revoked key version(s)"
                        },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusBadgeChip(
                                    label = "${revokedKeys.size}",
                                    color = if (revokedKeys.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else OnyraRose
                                )
                                Icon(
                                    imageVector = if (revokedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (revokedExpanded) "Collapse" else "Expand",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = { revokedExpanded = !revokedExpanded }
                    )
                    AnimatedVisibility(visible = revokedExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.padding(bottom = 4.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                            )
                            if (revokedKeys.isEmpty()) {
                                Text(
                                    "No revoked onion identities yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                revokedKeys.forEach { key ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                "Peer ${key.peerId.take(12)} • v${key.version}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                "Fingerprint: ${key.fingerprint}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace
                                            )
                                            Text(
                                                "Onion: ${key.publicKey}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    pendingExportUri?.let { uri ->
        BackupExportDialog(
            onDismiss = { pendingExportUri = null },
            onConfirm = { password ->
                pendingExportUri = null
                onExportBackup(uri, password)
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        BackupRestoreDialog(
            onDismiss = { pendingRestoreUri = null },
            onConfirm = { password ->
                pendingRestoreUri = null
                onRestoreBackup(uri, password)
            }
        )
    }

    if (showAddP2pNodeDialog) {
        AddP2pNodeDialog(
            onDismiss = { showAddP2pNodeDialog = false },
            onAdd = { address ->
                val result = onAddP2pNode(address)
                if (result.isSuccess) {
                    showAddP2pNodeDialog = false
                }
                result
            }
        )
    }
}

private data class ModeSpec(
    val mode: TransportMode,
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    val description: String
)

@Composable
private fun SettingsHeroHeader(
    torState: TorBootstrapState,
    connectedPeerCount: Int,
    trustedPeerCount: Int,
    activeModeCount: Int
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            OnyraGradientStart.copy(alpha = 0.14f),
                            OnyraGradientEnd.copy(alpha = 0.10f)
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.onyra_logo_full),
                        contentDescription = "Onyra",
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                    )
                    Column {
                        Text(
                            "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Mesh, Transports & Security",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TorStatusPill(torState)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeroStatChip(
                    label = "Live Peers",
                    value = "$connectedPeerCount/$trustedPeerCount",
                    modifier = Modifier.weight(1f)
                )
                HeroStatChip(
                    label = "Transports",
                    value = "$activeModeCount active",
                    modifier = Modifier.weight(1f)
                )
                HeroStatChip(
                    label = "Open Ports",
                    value = "0",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HeroStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
    )
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ColorfulIconBadge(icon, iconTint)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ColorfulIconBadge(icon, iconTint)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
private fun TorEngineStatusBlock(
    torState: TorBootstrapState,
    connectedPeerCount: Int,
    trustedPeerCount: Int,
    onRestartMesh: () -> Unit,
    onOpenLogs: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (torState) {
            TorBootstrapState.Stopped -> Text(
                "Mesh is currently offline",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TorBootstrapState.Starting -> {
                Text("Starting embedded Tor…", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                )
            }
            is TorBootstrapState.Bootstrapping -> {
                Text(
                    "Bootstrapping ${torState.percent}% — ${torState.summary}",
                    style = MaterialTheme.typography.bodySmall
                )
                LinearProgressIndicator(
                    progress = { torState.percent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                )
            }
            TorBootstrapState.Ready -> Text(
                "Connected • $connectedPeerCount/$trustedPeerCount peers live • 0 exposed ports",
                style = MaterialTheme.typography.bodySmall,
                color = OnyraOnlineGreen,
                fontWeight = FontWeight.Medium
            )
            is TorBootstrapState.Error -> Text(
                "Error: ${torState.message}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onRestartMesh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text("Reconnect", modifier = Modifier.padding(start = 6.dp))
            }
            OutlinedButton(
                onClick = onOpenLogs,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Default.BugReport,
                    contentDescription = null,
                    tint = OnyraAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text("Logs", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun ThemeSegmentedSelector(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val options = listOf(
                Triple(ThemeMode.SYSTEM, "System", Icons.Default.SettingsBrightness),
                Triple(ThemeMode.DARK, "Dark", Icons.Default.DarkMode),
                Triple(ThemeMode.LIGHT, "Light", Icons.Default.LightMode)
            )
            options.forEach { (mode, label, icon) ->
                val isSelected = selected == mode
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(mode) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Text(
                            text = label,
                            modifier = Modifier.padding(start = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CryptoDetailRow(
    label: String,
    value: String,
    singleLine: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            maxLines = if (singleLine) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SecurityGuaranteeItem(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = OnyraOnlineGreen,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackupExportDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val tooShort = pass.isNotEmpty() && pass.length < 8
    val mismatch = confirm.isNotEmpty() && pass != confirm
    val valid = pass.length >= 8 && pass == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypt Backup") },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Enter a strong password (min 8 characters). Without it, this backup cannot be decrypted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Password") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    isError = tooShort,
                    supportingText = if (tooShort) {
                        { Text("Minimum 8 characters required") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm Password") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    isError = mismatch,
                    supportingText = if (mismatch) {
                        { Text("Passwords do not match") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = { onConfirm(pass) }
            ) { Text("Save Encrypted") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun LanShareSettingsBlock(
    peers: List<PeerEntity>,
    lanShareConfigs: Map<String, LanSharePeerConfig>,
    activeForwards: List<ActiveLanForward>,
    onApplyGroup: (Set<String>, LanShareInterface, String, Boolean, Boolean) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val activePeerIds = remember(lanShareConfigs) {
        lanShareConfigs.values.filter { it.enabled }.map { it.peerId }.toSet()
    }
    var selectedPeerIds by remember(activePeerIds) { mutableStateOf(activePeerIds) }
    val firstActive = lanShareConfigs.values.firstOrNull { it.enabled } ?: lanShareConfigs.values.firstOrNull()
    var ifaceType by remember(firstActive) { mutableStateOf(firstActive?.interfaceType ?: LanShareInterface.USB) }
    var targetsRaw by remember(firstActive) { mutableStateOf(firstActive?.sharedTargetsRaw.orEmpty()) }
    var useVirtualIp by remember(firstActive) { mutableStateOf(firstActive?.useVirtualIp ?: true) }
    val isAnyActive = activePeerIds.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                ColorfulIconBadge(Icons.Default.Usb, OnyraTeal)
                Column {
                    Text(
                        "Tailscale-Style LAN Share",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Select contact profiles to share USB/LAN IPs with virtual IP mapping",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            StatusBadgeChip(
                label = if (isAnyActive) "${activePeerIds.size} Active" else "Off",
                color = if (isAnyActive) OnyraOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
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

        OutlinedTextField(
            value = targetsRaw,
            onValueChange = { targetsRaw = it },
            label = { Text("IPs / CIDR Ranges / Ports") },
            placeholder = { Text("192.168.42.10:8080, 192.168.1.0/24") },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Assign Virtual IP (100.64.x.y)", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = useVirtualIp, onCheckedChange = { useVirtualIp = it })
        }

        Text("Select Target Profiles (${selectedPeerIds.size})", style = MaterialTheme.typography.labelLarge)
        if (peers.isEmpty()) {
            Text(
                "No paired contacts yet. Pair a device first to share LAN services.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            peers.forEach { peer ->
                val checked = peer.peerId in selectedPeerIds
                val vip = lanShareConfigs[peer.peerId]?.virtualIp ?: LanShareManager.assignVirtualIp(peer.peerId)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            selectedPeerIds = if (checked) selectedPeerIds - peer.peerId else selectedPeerIds + peer.peerId
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedPeerIds = if (isChecked) selectedPeerIds + peer.peerId else selectedPeerIds - peer.peerId
                            }
                        )
                        Column {
                            Text(peer.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(vip, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = selectedPeerIds.isNotEmpty() && targetsRaw.isNotBlank(),
                onClick = { onApplyGroup(selectedPeerIds, ifaceType, targetsRaw, useVirtualIp, true) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isAnyActive) "Update Share" else "Start LAN Share")
            }
            if (isAnyActive) {
                OutlinedButton(
                    onClick = { onApplyGroup(emptySet(), ifaceType, targetsRaw, useVirtualIp, false) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop All")
                }
            }
        }

        if (activeForwards.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Incoming Shared Services", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    activeForwards.forEach { fwd ->
                        val senderName = peers.firstOrNull { it.peerId == fwd.peerId }?.displayName ?: fwd.peerId.take(8)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "$senderName (${fwd.virtualIp}) • ${if (fwd.isSocksProxy) "SOCKS5 Proxy" else fwd.remoteTarget}",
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
                            IconButton(onClick = { clipboard.setText(AnnotatedString(fwd.localBindEndpoint)) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy endpoint")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun P2pNodesBlock(
    p2pNodes: List<String>,
    onAddClick: () -> Unit,
    onRemove: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Configured P2P Nodes (${p2pNodes.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Shared in QR when P2P mode is enabled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Add Node", modifier = Modifier.padding(start = 4.dp))
            }
        }

        if (p2pNodes.isEmpty()) {
            Text(
                "No P2P node addresses added yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            p2pNodes.forEach { node ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            node,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = { onRemove(node) }) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Remove P2P node",
                                tint = OnyraRose
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddP2pNodeDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Result<Unit>
) {
    var input by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add P2P Node Address") },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Enter a self-hosted or libp2p-style node address. External P2P nodes can see your IP address unlike Tor-only mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Examples:\n• /ip4/203.0.113.10/tcp/4001/p2p/Qm...\n• /dnsaddr/p2p.example.org/p2p/Qm...\n• 203.0.113.10:4001",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorText = null
                    },
                    label = { Text("P2P Multiaddr or host:port") },
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = input.isNotBlank(),
                onClick = {
                    onAdd(input).onFailure { errorText = it.message ?: "Invalid P2P address" }
                }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BackupRestoreDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pass by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Decrypt & Restore Backup") },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Enter the password used when exporting this backup.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Backup Password") },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = pass.isNotEmpty(),
                onClick = { onConfirm(pass) }
            ) { Text("Restore") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
