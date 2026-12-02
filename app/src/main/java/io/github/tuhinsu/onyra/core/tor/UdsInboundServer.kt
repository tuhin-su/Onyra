package io.github.tuhinsu.onyra.core.tor

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.system.Os
import android.system.OsConstants
import io.github.tuhinsu.onyra.core.security.AuditLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileDescriptor
import java.net.InetSocketAddress
import java.net.SocketAddress
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Binds a FILESYSTEM Unix Domain Socket inside filesDir/tor/sockets/ using android.system.Os
 * and wraps the FileDescriptor in LocalServerSocket so C-Tor can forward HiddenServicePort
 * streams directly without opening any TCP listener.
 */
@Singleton
class UdsInboundServer @Inject constructor(
    private val storageLayout: TorStorageLayout
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: LocalServerSocket? = null
    private var acceptJob: Job? = null

    @Synchronized
    fun start(onIncomingConnection: suspend (LocalSocket) -> Unit) {
        if (acceptJob?.isActive == true) return
        val socketFile = storageLayout.inboundSocketFile
        if (socketFile.exists()) socketFile.delete()

        val fd = bindFilesystemUnixSocket(socketFile)
        val server = LocalServerSocket(fd)
        serverSocket = server

        acceptJob = scope.launch {
            AuditLogger.i("UdsInbound", "Listening on private FILESYSTEM UDS")
            while (isActive) {
                try {
                    val client = server.accept()
                    launch { onIncomingConnection(client) }
                } catch (t: Throwable) {
                    if (isActive) AuditLogger.w("UdsInbound", "Accept error", t)
                    break
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        storageLayout.inboundSocketFile.delete()
    }

    private fun bindFilesystemUnixSocket(socketFile: File): FileDescriptor {
        val fd = Os.socket(OsConstants.AF_UNIX, OsConstants.SOCK_STREAM, 0)
        try {
            // Android API 26+ supports UnixSocketAddress via java.net.UnixDomainSocketAddress on API 34+,
            // or android.system.UnixSocketAddress via reflection/hidden API; fallback to Os.bind if available.
            val unixAddrClass = Class.forName("android.system.UnixSocketAddress")
            val createMethod = unixAddrClass.getMethod("createFileSystem", String::class.java)
            val addr = createMethod.invoke(null, socketFile.absolutePath) as SocketAddress
            Os.bind(fd, addr)
            Os.listen(fd, 64)
            Os.chmod(socketFile.absolutePath, 448) // 0700
            return fd
        } catch (t: Throwable) {
            runCatching { Os.close(fd) }
            throw IllegalStateException("Failed to bind FILESYSTEM UDS at ${socketFile.name}", t)
        }
    }
}
