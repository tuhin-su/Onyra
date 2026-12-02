package io.github.tuhinsu.onyra.presentation.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.security.LogCategory
import io.github.tuhinsu.corecommunication.core.security.LogEntry
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.domain.VerifiedPairingCandidate
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientEnd
import io.github.tuhinsu.onyra.presentation.theme.OnyraGradientStart
import io.github.tuhinsu.onyra.presentation.theme.OnyraOnlineGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontFamily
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
    descriptorStatus: String,
    qrPayload: String?,
    qrExpiresAt: Long,
    isGeneratingQr: Boolean,
    pairingProgress: String?,
    pairingError: String?,
    scannedCandidate: VerifiedPairingCandidate?,
    onStartMesh: () -> Unit,
    onGenerateQr: () -> Unit,
    onQrScanned: (String) -> Unit,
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
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var liveLogs by remember { mutableStateOf<List<LogEntry>>(emptyList()) }

    // Poll recent pairing/Tor logs off-thread ONLY while Pair screen is open
    LaunchedEffect(Unit) {
        while (true) {
            liveLogs = withContext(Dispatchers.Default) {
                AuditLogger.snapshot().take(8)
            }
            delay(1_500L)
        }
    }

    // Auto-generate QR once Tor becomes Ready (never show QR before ready to connect)
    LaunchedEffect(isTorReady, showScanner, qrPayload) {
        if (isTorReady && !showScanner && qrPayload == null && !isGeneratingQr) {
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
                        onClick = { showScanner = false; if (isTorReady) onGenerateQr() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Show My QR") }
                } else {
                    FilledTonalButton(
                        onClick = { showScanner = false; if (isTorReady) onGenerateQr() },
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
                        "Pairing over Tor…",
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

        if (!isTorReady) {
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
                    val bitmap = remember(qrPayload) { renderQrBitmap(qrPayload, 640) }
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.border(
                            width = 3.dp,
                            brush = Brush.linearGradient(listOf(OnyraGradientStart, OnyraGradientEnd)),
                            shape = RoundedCornerShape(24.dp)
                        )
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Pairing QR",
                            modifier = Modifier
                                .padding(16.dp)
                                .sizeIn(maxWidth = 250.dp, maxHeight = 250.dp)
                                .aspectRatio(1f)
                        )
                    }
                    val mins = remainingSec / 60
                    val secs = remainingSec % 60
                    Text(
                        "Ready to connect • Expires in %02d:%02d".format(mins, secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = OnyraOnlineGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        descriptorStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    OutlinedButton(onClick = onGenerateQr, shape = RoundedCornerShape(12.dp)) {
                        Text("Refresh QR")
                    }
                    Text(
                        "Screen capture disabled (FLAG_SECURE). Keep this screen open until your peer scans.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (showScanner && hasCameraPerm && isTorReady) {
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

        // Live Both-Sides Diagnostic Log Card (Tx/Rx & Tor status)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Live Connection Log (Sending / Receiving)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Receiver status: $descriptorStatus",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                if (liveLogs.isEmpty()) {
                    Text("No events yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    liveLogs.forEach { entry ->
                        val color = when (entry.category) {
                            LogCategory.SECURITY -> MaterialTheme.colorScheme.error
                            LogCategory.TRAFFIC -> MaterialTheme.colorScheme.secondary
                            LogCategory.TOR -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            "[${entry.component}] ${entry.message}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (scannedCandidate != null) {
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
                    Text("Onion: ${scannedCandidate.invitation.onionAddress}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun QrCameraScanner(modifier: Modifier, onBarcode: (String) -> Unit) {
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

private fun renderQrBitmap(content: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bmp.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    return bmp
}
