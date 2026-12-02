package io.github.tuhinsu.onyra.core.tor

import android.content.Context
import android.system.Os
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages private 0700 directories and torrc configuration inside filesDir/tor/.
 * Never binds SocksPort or ControlPort to TCP/0.0.0.0.
 */
@Singleton
class TorStorageLayout @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val rootDir: File by lazy { secureDir(File(context.filesDir, "tor")) }
    val dataDir: File by lazy { secureDir(File(rootDir, "tor-data")) }
    val onionServicesDir: File by lazy { secureDir(File(rootDir, "onion-services")) }
    val controlDir: File by lazy { secureDir(File(rootDir, "control")) }
    val socketsDir: File by lazy { secureDir(File(rootDir, "sockets")) }

    val controlSocketFile: File get() = File(socketsDir, "tor-control.sock")
    val socksSocketFile: File get() = File(socketsDir, "tor-socks.sock")
    val inboundSocketFile: File get() = File(socketsDir, "inbound-mesh.sock")
    val cookieAuthFile: File get() = File(controlDir, "control_auth_cookie")
    val torrcFile: File get() = File(rootDir, "torrc")

    fun ensureInitialized(): File {
        rootDir
        dataDir
        onionServicesDir
        controlDir
        socketsDir

        // Remove stale socket files from previous crashes before Tor binds.
        listOf(controlSocketFile, socksSocketFile, inboundSocketFile).forEach { sock ->
            if (sock.exists()) sock.delete()
        }

        val torrcContent = buildString {
            appendLine("DataDirectory ${dataDir.absolutePath}")
            appendLine("SocksPort unix:${socksSocketFile.absolutePath} IsolateSOCKSAuth")
            appendLine("ControlPort unix:${controlSocketFile.absolutePath}")
            appendLine("CookieAuthentication 1")
            appendLine("CookieAuthFile ${cookieAuthFile.absolutePath}")
            appendLine("CookieAuthFileGroupReadable 0")
            appendLine("ClientOnly 1")
            appendLine("AvoidDiskWrites 1")
            appendLine("SafeLogging 1")
            appendLine("Log notice stderr")
        }
        torrcFile.writeText(torrcContent)
        chmod0700(torrcFile)
        return torrcFile
    }

    private fun secureDir(dir: File): File {
        if (!dir.exists()) dir.mkdirs()
        chmod0700(dir)
        return dir
    }

    private fun chmod0700(file: File) {
        try {
            Os.chmod(file.absolutePath, 448) // 0700 octal
        } catch (_: Throwable) {
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setExecutable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
            file.setExecutable(true, true)
        }
    }
}
