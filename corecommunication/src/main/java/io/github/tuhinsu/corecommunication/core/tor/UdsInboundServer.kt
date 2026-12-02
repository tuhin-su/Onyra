package io.github.tuhinsu.corecommunication.core.tor

import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Accepts incoming Tor onion-service streams on a strictly loopback-only (127.0.0.1)
 * ephemeral port (never 0.0.0.0 or LAN), avoiding Android hidden-API restrictions
 * on FILESYSTEM Unix domain server sockets while Tor control & SOCKS5 remain UDS-only.
 */
@Singleton
class UdsInboundServer @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopbackServer: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var activeTarget: String? = null

    fun torForwardTarget(): String =
        activeTarget ?: error("Inbound server not started")

    @Synchronized
    fun start(onIncomingConnection: suspend (StreamTransport) -> Unit) {
        if (acceptJob?.isActive == true) return

        // Explicitly bind IPv4 127.0.0.1 (InetAddress.getLoopbackAddress() can return IPv6 ::1 on Android,
        // which does not accept Tor's IPv4 127.0.0.1 forward connections).
        val ipv4Loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        val server = ServerSocket(0, 64, ipv4Loopback)
        loopbackServer = server
        activeTarget = "127.0.0.1:${server.localPort}"

        acceptJob = scope.launch {
            AuditLogger.i("UdsInbound", "Listening on loopback-only endpoint")
            while (isActive) {
                try {
                    val client = server.accept()
                    launch { onIncomingConnection(TcpSocketTransport(client)) }
                } catch (t: Throwable) {
                    if (isActive) AuditLogger.w("UdsInbound", "Loopback accept error", t)
                    break
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        activeTarget = null
        runCatching { loopbackServer?.close() }
        loopbackServer = null
    }
}

private class TcpSocketTransport(private val socket: Socket) : StreamTransport {
    override val inputStream: InputStream = socket.getInputStream()
    override val outputStream: OutputStream = socket.getOutputStream()
    override fun close() = socket.close()
}
