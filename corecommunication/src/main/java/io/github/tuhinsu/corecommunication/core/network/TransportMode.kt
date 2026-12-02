package io.github.tuhinsu.corecommunication.core.network

import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.StreamTransport
import io.github.tuhinsu.corecommunication.core.tor.TcpSocketTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

enum class TransportMode(val label: String) {
    TOR("Tor v3"),
    LAN("LAN Wi-Fi"),
    P2P("P2P Direct")
}

object LocalNetworkResolver {
    /**
     * Finds the best local IPv4 address for LAN (Wi-Fi/Ethernet) or P2P (p2p0 / Wi-Fi Direct / ap / usb).
     * Returns null cleanly instead of throwing if interfaces cannot be enumerated.
     */
    fun findIpv4ForMode(mode: TransportMode): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase()
                val score = when (mode) {
                    TransportMode.P2P -> when {
                        name.startsWith("p2p") -> 100
                        name.startsWith("ap") || name.startsWith("swlan") -> 80
                        name.startsWith("rndis") || name.startsWith("usb") -> 70
                        name.startsWith("wlan") -> 40
                        else -> 10
                    }
                    TransportMode.LAN -> when {
                        name.startsWith("wlan") -> 100
                        name.startsWith("eth") -> 90
                        name.startsWith("ap") || name.startsWith("swlan") -> 60
                        else -> 20
                    }
                    TransportMode.TOR -> 0
                }
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        candidates.add(score to ip)
                    }
                }
            }
            candidates.maxByOrNull { it.first }?.second
        }.getOrNull()
    }

    fun connectDirectTcp(endpoint: String, timeoutMs: Int = 4_500): Socket {
        val parts = endpoint.trim().split(":")
        require(parts.size == 2) { "Invalid direct endpoint format" }
        val host = parts[0].trim()
        val port = parts[1].toIntOrNull()?.takeIf { it in 1..65535 }
            ?: throw IllegalArgumentException("Invalid direct port")
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        return socket
    }
}

/**
 * Opt-in direct TCP listener used ONLY when LAN or P2P mode is explicitly enabled by the user.
 * Keeps Tor's UdsInboundServer strictly 127.0.0.1-only.
 */
@Singleton
class DirectInboundServer @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var listeningPort: Int? = null
        private set

    @Synchronized
    fun ensureStarted(onIncomingConnection: suspend (StreamTransport) -> Unit): Int {
        val existing = serverSocket
        if (acceptJob?.isActive == true && existing != null && !existing.isClosed) {
            return existing.localPort
        }
        val server = ServerSocket(0, 32)
        serverSocket = server
        listeningPort = server.localPort

        acceptJob = scope.launch {
            AuditLogger.i("DirectInbound", "Direct LAN/P2P listener started on port ${server.localPort}")
            while (isActive && !server.isClosed) {
                try {
                    val client = server.accept()
                    launch { onIncomingConnection(TcpSocketTransport(client)) }
                } catch (t: Throwable) {
                    if (isActive && !server.isClosed) {
                        AuditLogger.w("DirectInbound", "Direct accept error", t)
                    }
                    break
                }
            }
        }
        return server.localPort
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        listeningPort = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
