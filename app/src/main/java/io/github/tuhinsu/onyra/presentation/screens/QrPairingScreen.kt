package io.github.tuhinsu.onyra.presentation.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.domain.P2pScanCheckResult
import io.github.tuhinsu.corecommunication.domain.VerifiedPairingCandidate
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientEnd
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientStart
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun FlagSecureEffect() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
fun QrPairingScreen(
    torState: TorBootstrapState,
    enabledModes: Set<TransportMode> = setOf(TransportMode.TOR),
    p2pNodes: List<String> = emptyList(),
    p2pScanCheck: P2pScanCheckResult? = null,
    descriptorStatus: String,
    qrPayload: String?,
    qrExpiresAt: Long,
    isGeneratingQr: Boolean,
    pairingProgress: String?,
    pairingError: String?,
    scannedCandidate: VerifiedPairingCandidate?,
    onToggleMode: (TransportMode) -> Unit = {},
    onStartMesh: () -> Unit,
    onGenerateQr: () -> Unit,
    onQrScanned: (String) -> Unit,
    onApproveP2pNodes: (List<String>) -> Unit = {},
    onSkipP2pPrompt: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onConfirmPairing: (String) -> Unit,
    onDismissCandidate: () -> Unit,
    onClearPairingError: () -> Unit
) {
    FlagSecureEffect()
    val context = LocalContext.current
    var showScanner by remember { mutableStateOf(false) }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
        if (granted) showScanner = true
    }

    val isTorReady = torState is TorBootstrapState.Ready
    val hasAnyMode = enabledModes.isNotEmpty()
    val requiresTor = TransportMode.TOR in enabledModes
    val canOperate = hasAnyMode && (isTorReady || !requiresTor)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Auto-generate QR once ready for the selected modes (never show QR before ready to connect)
    LaunchedEffect(canOperate, enabledModes, showScanner, qrPayload) {
        if (canOperate && !showScanner && qrPayload == null && !isGeneratingQr && pairingError == null) {
            onGenerateQr()
        }
    }

    LaunchedEffect(qrExpiresAt) {
        while (qrExpiresAt > System.currentTimeMillis()) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
        nowMillis = System.currentTimeMillis()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Pair New Contact", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "One-way QR scan • Manual approval required",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Segmented Pill Switcher
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!showScanner) {
                    Button(
                        onClick = { showScanner = false; if (canOperate) onGenerateQr() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Show My QR") }
                } else {
                    FilledTonalButton(
                        onClick = { showScanner = false; if (canOperate) onGenerateQr() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Show My QR") }
                }

                if (showScanner) {
                    Button(
                        onClick = {
                            if (hasCameraPerm) showScanner = true else permLauncher.launch(Manifest.permission.CAMERA)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Scan Peer QR") }
                } else {
                    FilledTonalButton(
                        onClick = {
                            if (hasCameraPerm) showScanner = true else permLauncher.launch(Manifest.permission.CAMERA)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Scan Peer QR") }
                }
            }
        }

        // Multi-mode selector (Tor / LAN / P2P) — QR updates dynamically for selected modes
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportMode.entries.forEach { mode ->
                    val selected = mode in enabledModes
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleMode(mode) },
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
            if (TransportMode.LAN in enabledModes || TransportMode.P2P in enabledModes) {
                Text(
                    buildString {
                        if (TransportMode.LAN in enabledModes) append("LAN reveals your local IP. ")
                        if (TransportMode.P2P in enabledModes) append("P2P shares your ${p2pNodes.size} configured P2P node(s).")
                    }.trim(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (TransportMode.P2P in enabledModes && p2pNodes.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "P2P Node Address Required",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        "Add at least one P2P server / multiaddr in Settings → Communication Modes → Add Node to generate a P2P QR.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    OutlinedButton(onClick = onOpenSettings, shape = RoundedCornerShape(12.dp)) {
                        Text("Open Settings")
                    }
                }
            }
        }

        if (pairingProgress != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Connecting to Peer…",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        pairingProgress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (pairingError != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Pairing Failed",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        pairingError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    OutlinedButton(onClick = onClearPairingError) { Text("Dismiss") }
                }
            }
        }

        if (!hasAnyMode) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "All Communication Modes Off",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "By default Tor v3, LAN, and P2P Nodes are disabled. Tap a mode above or enable them in Settings to generate or scan a QR.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (!canOperate) {
            // Do NOT show or allow QR pairing until Tor is fully ready to connect
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Waiting for Tor Connection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    when (torState) {
                        TorBootstrapState.Stopped -> {
                            Text("Tor is stopped. Start Tor mesh so your device can host a reachable .onion pairing code.", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onStartMesh) { Text("Start Tor Mesh") }
                        }
                        TorBootstrapState.Starting -> {
                            Text("Starting embedded Tor over private UDS…", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is TorBootstrapState.Bootstrapping -> {
                            Text("Bootstrapping Tor (${torState.percent}%) — QR will appear once ready to connect.", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(progress = { torState.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        is TorBootstrapState.Error -> {
                            Text("Tor error: ${torState.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            Button(onClick = onStartMesh) { Text("Retry Tor Mesh") }
                        }
                        TorBootstrapState.Ready -> Unit
                    }
                }
            }
        } else if (!showScanner) {
            if (isGeneratingQr) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator()
                    Text("Creating Tor v3 onion pairing service…", style = MaterialTheme.typography.bodySmall)
                }
            } else if (qrPayload != null) {
                val remainingSec = ((qrExpiresAt - nowMillis) / 1000L).coerceAtLeast(0L)
                val isExpired = qrExpiresAt > 0L && remainingSec == 0L

                if (isExpired) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("QR Code Expired", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Button(onClick = onGenerateQr) { Text("Generate Fresh QR") }
                        }
                    }
                } else {
                    val matrix by produceState<BitMatrix?>(initialValue = null, qrPayload) {
                        value = withContext(Dispatchers.Default) {
                            encodeTelegramQrMatrix(qrPayload)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color.White,
                        shadowElevation = 6.dp,
                        modifier = Modifier.border(
                            width = 2.dp,
                            brush = Brush.linearGradient(listOf(OnyraGradientStart, OnyraGradientEnd)),
                            shape = RoundedCornerShape(28.dp)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .sizeIn(maxWidth = 260.dp, maxHeight = 260.dp)
                                    .aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                val readyMatrix = matrix
                                if (readyMatrix == null) {
                                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                                } else {
                                    TelegramStyledQrCanvas(
                                        matrix = readyMatrix,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0F172A)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.onyra_logo_full),
                                            contentDescription = "Onyra",
                                            modifier = Modifier.size(24.dp).clip(CircleShape)
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = OnyraGradientStart.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    "ONYRA • ${enabledModes.joinToString(" + ") { it.label.uppercase() }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = OnyraGradientStart,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    val mins = remainingSec / 60
                    val secs = remainingSec % 60
                    Text(
                        "Expires in %02d:%02d".format(mins, secs),
                        style = MaterialTheme.typography.labelLarge,
                        color = OnyraOnlineGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                    FilledTonalButton(
                        onClick = onGenerateQr,
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp).padding(end = 4.dp)
                        )
                        Text("New QR Code")
                    }
                    Text(
                        "Keep this screen open until your contact scans.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (showScanner && hasCameraPerm && canOperate) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        2.dp,
                        Brush.linearGradient(listOf(OnyraGradientStart, OnyraGradientEnd)),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                QrCameraScanner(
                    modifier = Modifier.fillMaxSize(),
                    onBarcode = { raw ->
                        showScanner = false
                        onQrScanned(raw)
                    }
                )
            }
        }

    }

    if (scannedCandidate != null && p2pScanCheck?.requiresUserPrompt == true) {
        AlertDialog(
            onDismissRequest = onDismissCandidate,
            title = { Text("Peer Uses P2P Nodes") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        buildString {
                            append("This peer's QR includes ${p2pScanCheck.peerP2pNodes.size} P2P node address(es)")
                            if (!p2pScanCheck.hasMatchingNode) {
                                append(" that you don't have configured yet")
                            }
                            if (p2pScanCheck.needsP2pEnable) {
                                append(" (and P2P mode is currently off on your device)")
                            }
                            append(".")
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    p2pScanCheck.peerP2pNodes.forEach { node ->
                        Text(
                            "• $node",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        "Adding these nodes and enabling P2P lets your device connect via those P2P servers (note: external P2P nodes can see your IP unlike Tor).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onApproveP2pNodes(p2pScanCheck.missingNodes) }) {
                    Text("Add Nodes & Enable P2P")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p2pScanCheck.hasFallbackTransport) {
                        OutlinedButton(onClick = onSkipP2pPrompt) {
                            Text("Use Tor/LAN Only")
                        }
                    }
                    OutlinedButton(onClick = onDismissCandidate) {
                        Text("Cancel")
                    }
                }
            }
        )
    } else if (scannedCandidate != null) {
        var alias by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissCandidate,
            title = { Text("Confirm New Contact") },
            text = {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Device ID: ${scannedCandidate.invitation.deviceId}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Fingerprint: ${scannedCandidate.fingerprint}", style = MaterialTheme.typography.bodySmall)
                    if (scannedCandidate.invitation.onionAddress.isNotBlank()) {
                        Text("Onion: ${scannedCandidate.invitation.onionAddress}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (scannedCandidate.invitation.p2pNodes.isNotEmpty()) {
                        Text("P2P Nodes: ${scannedCandidate.invitation.p2pNodes.size} included", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("Contact Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmPairing(alias) }) { Text("Trust & Connect") }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissCandidate) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun QrCameraScanner(modifier: Modifier, onBarcode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val provider = future.get()
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(img)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull()?.rawValue
                                if (raw != null) onBarcode(raw)
                            }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

private fun encodeTelegramQrMatrix(content: String): BitMatrix {
    val hints = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
        EncodeHintType.MARGIN to 3
    )
    return QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
}

@Composable
private fun TelegramStyledQrCanvas(
    matrix: BitMatrix,
    modifier: Modifier = Modifier
) {
    // High-contrast deep navy/slate gradient on white ensures reliable camera & ML Kit scanning
    val brush = remember {
        Brush.linearGradient(colors = listOf(Color(0xFF0B132B), Color(0xFF1D3557)))
    }
    Canvas(modifier = modifier) {
        val count = matrix.width
        if (count <= 0) return@Canvas
        val cell = size.width / count
        val centerMargin = count * 0.085f
        val mid = count / 2f

        // Find actual start of the first black module (accounts for quiet-zone margin)
        var quietZone = 0
        while (quietZone < count / 2 && !matrix.get(quietZone, quietZone)) {
            quietZone++
        }
        val finderSize = 7
        val leftStart = quietZone
        val rightStart = count - quietZone - finderSize

        fun isInFinderZone(x: Int, y: Int): Boolean {
            val topLeft = x in leftStart until (leftStart + finderSize) && y in leftStart until (leftStart + finderSize)
            val topRight = x in rightStart until (rightStart + finderSize) && y in leftStart until (leftStart + finderSize)
            val bottomLeft = x in leftStart until (leftStart + finderSize) && y in rightStart until (rightStart + finderSize)
            return topLeft || topRight || bottomLeft
        }

        fun isInCenterLogoZone(x: Int, y: Int): Boolean {
            val dx = (x + 0.5f) - mid
            val dy = (y + 0.5f) - mid
            return (dx * dx + dy * dy) < (centerMargin * centerMargin)
        }

        val moduleSize = cell * 0.88f
        val moduleOffset = (cell - moduleSize) * 0.5f
        val moduleRadius = CornerRadius(cell * 0.28f, cell * 0.28f)

        for (y in 0 until count) {
            for (x in 0 until count) {
                if (!matrix.get(x, y)) continue
                if (isInFinderZone(x, y) || isInCenterLogoZone(x, y)) continue
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(x * cell + moduleOffset, y * cell + moduleOffset),
                    size = Size(moduleSize, moduleSize),
                    cornerRadius = moduleRadius
                )
            }
        }

        val finderOffsets = listOf(
            leftStart to leftStart,
            rightStart to leftStart,
            leftStart to rightStart
        )
        finderOffsets.forEach { (fx, fy) ->
            val left = fx * cell
            val top = fy * cell
            val boxSize = finderSize * cell
            drawRoundRect(
                brush = brush,
                topLeft = Offset(left + cell * 0.5f, top + cell * 0.5f),
                size = Size(boxSize - cell, boxSize - cell),
                cornerRadius = CornerRadius(cell * 1.8f, cell * 1.8f),
                style = Stroke(width = cell)
            )
            drawRoundRect(
                brush = brush,
                topLeft = Offset(left + cell * 2f, top + cell * 2f),
                size = Size(cell * 3f, cell * 3f),
                cornerRadius = CornerRadius(cell * 0.9f, cell * 0.9f)
            )
        }
    }
}
