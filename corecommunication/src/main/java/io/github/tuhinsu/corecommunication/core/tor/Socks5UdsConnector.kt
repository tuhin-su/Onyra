package io.github.tuhinsu.corecommunication.core.tor

import android.net.LocalSocket
import android.net.LocalSocketAddress
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Connects to *.onion targets through Tor's private FILESYSTEM SOCKS5 Unix domain socket.
 * Uses per-peer SOCKS5 username/password credentials so Tor's IsolateSOCKSAuth
 * enforces strict circuit isolation across contacts.
 */
@Singleton
class Socks5UdsConnector @Inject constructor(
    private val storageLayout: TorStorageLayout
) {
    suspend fun connectOnion(
        onionAddress: String,
        port: Int = 9000,
        isolationKey: String,
        connectTimeoutMs: Int = 60_000,
        readTimeoutAfterConnectMs: Int = 0
    ): LocalSocket = withContext(Dispatchers.IO) {
        val cleanHost = onionAddress.trim().lowercase()
        require(cleanHost.endsWith(".onion")) { "Only .onion targets are permitted" }

        val socket = LocalSocket()
        try {
            socket.connect(
                LocalSocketAddress(
                    storageLayout.socksSocketFile.absolutePath,
                    LocalSocketAddress.Namespace.FILESYSTEM
                )
            )
            socket.soTimeout = connectTimeoutMs
            AuditLogger.tor("Socks5Tx", "Connected to tor-socks.sock")
            val out = socket.outputStream
            val input = DataInputStream(socket.inputStream)

            // Greeting: VER=5, NMETHODS=1, METHOD=0x02 (Username/Password for IsolateSOCKSAuth)
            out.write(byteArrayOf(0x05, 0x01, 0x02))
            out.flush()

            val methodResp = ByteArray(2)
            input.readFully(methodResp)
            if (methodResp[0] != 0x05.toByte() || methodResp[1] != 0x02.toByte()) {
                throw IOException("SOCKS5 auth method rejected: ${methodResp[1]}")
            }

            // RFC 1929 Username/Password subnegotiation (unique per-peer isolationKey)
            val userBytes = isolationKey.take(64).toByteArray(Charsets.UTF_8)
            val passBytes = byteArrayOf(0x31)
            out.write(0x01)
            out.write(userBytes.size)
            out.write(userBytes)
            out.write(passBytes.size)
            out.write(passBytes)
            out.flush()

            val authResp = ByteArray(2)
            input.readFully(authResp)
            if (authResp[1] != 0x00.toByte()) {
                throw IOException("SOCKS5 username/password auth failed")
            }

            // CONNECT request: VER=5, CMD=1(CONNECT), RSV=0, ATYP=3(DOMAINNAME)
            val hostBytes = cleanHost.toByteArray(Charsets.UTF_8)
            val req = ByteArray(4 + 1 + hostBytes.size + 2)
            req[0] = 0x05
            req[1] = 0x01
            req[2] = 0x00
            req[3] = 0x03
            req[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
            req[5 + hostBytes.size] = ((port ushr 8) and 0xFF).toByte()
            req[6 + hostBytes.size] = (port and 0xFF).toByte()
            out.write(req)
            out.flush()
            AuditLogger.tor("Socks5Tx", "Sent CONNECT to ${AuditLogger.redactOnion(cleanHost)}:$port")

            val replyHeader = ByteArray(4)
            input.readFully(replyHeader)
            val code = replyHeader[1].toInt() and 0xFF
            if (code != 0) {
                val desc = describeSocksError(code)
                AuditLogger.security("Socks5Tx", "Tor CONNECT failed: $desc (code=$code)")
                throw IOException("Tor SOCKS5 CONNECT failed: $desc (code=$code)")
            }
            AuditLogger.tor("Socks5Tx", "Tor rendezvous circuit connected!")

            // Drain bound address bytes
            when (replyHeader[3].toInt() and 0xFF) {
                0x01 -> input.readFully(ByteArray(4 + 2))
                0x03 -> {
                    val len = input.readUnsignedByte()
                    input.readFully(ByteArray(len + 2))
                }
                0x04 -> input.readFully(ByteArray(16 + 2))
                else -> throw IOException("Unknown SOCKS5 ATYP")
            }
            socket.soTimeout = readTimeoutAfterConnectMs
            socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    private fun describeSocksError(code: Int): String = when (code) {
        0x01 -> "General SOCKS failure"
        0x04 -> "Host unreachable"
        0x05 -> "Connection refused"
        0x06 -> "TTL expired"
        0xF0 -> "Onion descriptor not found"
        0xF1 -> "Onion descriptor invalid"
        0xF2 -> "Onion introduction failed"
        0xF3 -> "Onion rendezvous failed"
        0xF6 -> "Onion service unreachable"
        else -> "SOCKS error"
    }
}

interface StreamTransport : java.io.Closeable {
    val inputStream: InputStream
    val outputStream: OutputStream
}

class LocalSocketTransport(private val socket: LocalSocket) : StreamTransport {
    override val inputStream: InputStream get() = socket.inputStream
    override val outputStream: OutputStream get() = socket.outputStream
    override fun close() = socket.close()
}
