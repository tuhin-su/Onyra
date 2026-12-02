package io.github.tuhinsu.onyra.core.tor

import android.net.LocalSocket
import android.net.LocalSocketAddress
import io.github.tuhinsu.onyra.core.security.AuditLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import javax.inject.Singleton

data class OnionCreationResult(
    val serviceId: String,
    val onionAddress: String,
    val privateKeyBlob: String?
)

/**
 * Authenticated Tor Control Protocol client over a private FILESYSTEM Unix Domain Socket.
 */
@Singleton
class TorControlClient @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cmdMutex = Mutex()
    private val pendingReplies = ConcurrentLinkedQueue<CompletableFuture<List<String>>>()

    private var socket: LocalSocket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null
    private var readerJob: Job? = null

    private val _events = MutableSharedFlow<String>(replay = 16, extraBufferCapacity = 64)
    val events: SharedFlow<String> = _events.asSharedFlow()

    suspend fun connectAndAuthenticate(controlSocketPath: String, cookieFile: File) = withContext(Dispatchers.IO) {
        disconnect()
        val localSocket = LocalSocket()
        localSocket.connect(LocalSocketAddress(controlSocketPath, LocalSocketAddress.Namespace.FILESYSTEM))
        socket = localSocket
        reader = BufferedReader(InputStreamReader(localSocket.inputStream, Charsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(localSocket.outputStream, Charsets.UTF_8))

        readerJob = scope.launch { readLoop() }

        val cookieBytes = cookieFile.readBytes()
        val hexCookie = cookieBytes.joinToString("") { "%02x".format(it) }
        val authResp = sendCommand("AUTHENTICATE $hexCookie")
        require(authResp.lastOrNull()?.startsWith("250") == true) {
            "Tor control cookie authentication failed"
        }
        sendCommand("SETEVENTS STATUS_CLIENT CIRC HS_DESC STREAM")
        AuditLogger.i("TorControl", "Authenticated to Tor control UDS")
    }

    suspend fun addOnion(
        privateKeySpec: String = "NEW:ED25519-V3",
        virtualPort: Int = 9000,
        targetEndpoint: String
    ): OnionCreationResult = withContext(Dispatchers.IO) {
        val cmd = "ADD_ONION $privateKeySpec Flags=Detach Port=$virtualPort,$targetEndpoint"
        val lines = sendCommand(cmd)
        val ok = lines.lastOrNull()?.startsWith("250") == true
        require(ok) { "ADD_ONION failed: ${lines.lastOrNull()}" }

        var serviceId: String? = null
        var privateKey: String? = null
        for (line in lines) {
            when {
                line.startsWith("250-ServiceID=") -> serviceId = line.removePrefix("250-ServiceID=").trim()
                line.startsWith("250-PrivateKey=") -> privateKey = line.removePrefix("250-PrivateKey=").trim()
            }
        }
        val sid = requireNotNull(serviceId) { "Missing ServiceID in ADD_ONION response" }
        OnionCreationResult(
            serviceId = sid,
            onionAddress = "$sid.onion",
            privateKeyBlob = privateKey
        )
    }

    suspend fun delOnion(serviceId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanId = serviceId.removeSuffix(".onion")
        val lines = sendCommand("DEL_ONION $cleanId")
        lines.lastOrNull()?.startsWith("250") == true
    }

    suspend fun getBootstrapStatus(): String? = withContext(Dispatchers.IO) {
        val lines = sendCommand("GETINFO status/bootstrap-phase")
        lines.firstOrNull { it.startsWith("250-status/bootstrap-phase=") }
            ?.removePrefix("250-status/bootstrap-phase=")
    }

    fun isConnected(): Boolean = socket != null && writer != null

    suspend fun sendCommand(command: String): List<String> = cmdMutex.withLock {
        val w = writer ?: error("TorControlClient not connected")
        val future = CompletableFuture<List<String>>()
        pendingReplies.add(future)
        withContext(Dispatchers.IO) {
            w.write(command)
            w.write("\r\n")
            w.flush()
        }
        future.get(15, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun readLoop() {
        val r = reader ?: return
        val currentLines = mutableListOf<String>()
        try {
            while (true) {
                val line = r.readLine() ?: break
                if (line.startsWith("650")) {
                    _events.tryEmit(line)
                    logTorEvent(line)
                    continue
                }
                currentLines.add(line)
                if (line.length >= 4 && line[3] == ' ') {
                    val result = currentLines.toList()
                    currentLines.clear()
                    pendingReplies.poll()?.complete(result)
                }
            }
        } catch (t: Throwable) {
            AuditLogger.w("TorControl", "Control UDS read loop ended", t)
        } finally {
            while (true) {
                val p = pendingReplies.poll() ?: break
                p.completeExceptionally(IllegalStateException("Tor control socket closed"))
            }
        }
    }

    private val onionIdRegex = Regex("""[a-z2-7]{56}(?:\.onion)?""")

    private fun logTorEvent(line: String) {
        // Only log user SOCKS5 stream events and HS_DESC UPLOADED/FAILED; skip noisy internal Tor circuit probes.
        val isUserStream = line.startsWith("650 STREAM ") && line.contains("CLIENT_PROTOCOL=SOCKS5")
        val isImportantHsDesc = line.startsWith("650 HS_DESC ") &&
            (line.contains(" UPLOADED ") || line.contains(" FAILED "))
        if (!isUserStream && !isImportantHsDesc) return
        val redacted = onionIdRegex.replace(line) { m -> "${m.value.take(4)}...redacted" }
        AuditLogger.tor("TorEvent", redacted)
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { socket?.close() }
        writer = null
        reader = null
        socket = null
    }
}
