package io.github.tuhinsu.corecommunication.core.tor

import android.content.Context
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.torproject.jni.TorService
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface TorBootstrapState {
    data object Stopped : TorBootstrapState
    data object Starting : TorBootstrapState
    data class Bootstrapping(val percent: Int, val summary: String) : TorBootstrapState
    data object Ready : TorBootstrapState
    data class Error(val message: String) : TorBootstrapState
}

@Singleton
class TorManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storageLayout: TorStorageLayout,
    private val controlClient: TorControlClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var torProcess: Process? = null
    private var eventJob: Job? = null

    private val _bootstrapState = MutableStateFlow<TorBootstrapState>(TorBootstrapState.Stopped)
    val bootstrapState: StateFlow<TorBootstrapState> = _bootstrapState.asStateFlow()

    @Synchronized
    fun start() {
        if (_bootstrapState.value is TorBootstrapState.Starting ||
            _bootstrapState.value is TorBootstrapState.Ready ||
            _bootstrapState.value is TorBootstrapState.Bootstrapping
        ) return

        _bootstrapState.value = TorBootstrapState.Starting
        scope.launch {
            try {
                val torrc = storageLayout.ensureInitialized()
                val torBin = resolveTorBinary()
                if (torBin != null) {
                    val proc = ProcessBuilder(torBin.absolutePath, "-f", torrc.absolutePath)
                        .directory(storageLayout.rootDir)
                        .redirectErrorStream(true)
                        .start()
                    torProcess = proc
                    // Drain Tor stdout/stderr continuously so the 64KB OS pipe never blocks libtor.so
                    scope.launch {
                        runCatching {
                            proc.inputStream.bufferedReader().use { reader ->
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    if (line.contains("[warn]") || line.contains("[err]")) {
                                        AuditLogger.security("libtor", line)
                                    } else {
                                        AuditLogger.d("libtor", line)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Fallback: trigger TorService intent if native binary is managed by tor-android Service
                    val intent = android.content.Intent(context, TorService::class.java)
                    context.startService(intent)
                }

                // Wait for control.sock and cookie auth file to appear
                var attempts = 0
                while ((!storageLayout.controlSocketFile.exists() || storageLayout.cookieAuthFile.length() < 32L) && attempts < 60) {
                    if (torProcess != null && !torProcess!!.isAlive) {
                        val exit = torProcess!!.exitValue()
                        val err = runCatching { torProcess!!.errorStream.bufferedReader().readText().takeLast(200) }.getOrNull().orEmpty()
                        AuditLogger.security("TorManager", "Tor exited early ($exit): $err")
                        _bootstrapState.value = TorBootstrapState.Error("Tor exited ($exit)")
                        return@launch
                    }
                    delay(250)
                    attempts++
                }
                if (!storageLayout.controlSocketFile.exists()) {
                    _bootstrapState.value = TorBootstrapState.Error("Tor control socket did not initialize")
                    return@launch
                }

                controlClient.connectAndAuthenticate(
                    storageLayout.controlSocketFile.absolutePath,
                    storageLayout.cookieAuthFile
                )
                observeControlEvents()
                val initial = controlClient.getBootstrapStatus()
                if (initial != null) parseBootstrapLine(initial)
            } catch (t: Throwable) {
                AuditLogger.e("TorManager", "Failed to start Tor", t)
                _bootstrapState.value = TorBootstrapState.Error(t.message ?: "Tor start failure")
            }
        }
    }

    private fun observeControlEvents() {
        eventJob?.cancel()
        eventJob = scope.launch {
            controlClient.events.collect { line ->
                if (line.contains("BOOTSTRAP")) {
                    parseBootstrapLine(line)
                }
            }
        }
    }

    private fun parseBootstrapLine(line: String) {
        val progressMatch = Regex("PROGRESS=(\\d+)").find(line)
        val summaryMatch = Regex("SUMMARY=\"([^\"]*)\"").find(line)
        val percent = progressMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val summary = summaryMatch?.groupValues?.get(1) ?: "Connecting to Tor"
        _bootstrapState.value = if (percent >= 100) {
            AuditLogger.tor("TorManager", "Tor bootstrap ready (100%)")
            TorBootstrapState.Ready
        } else {
            AuditLogger.tor("TorManager", "Bootstrap $percent%: $summary")
            TorBootstrapState.Bootstrapping(percent, summary)
        }
    }

    @Synchronized
    fun stop() {
        eventJob?.cancel()
        eventJob = null
        controlClient.disconnect()
        runCatching { torProcess?.destroy() }
        torProcess = null
        _bootstrapState.value = TorBootstrapState.Stopped
    }

    fun restart() {
        stop()
        start()
    }

    private fun resolveTorBinary(): File? {
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val candidate = File(nativeLibDir, "libtor.so")
        return if (candidate.exists() && candidate.canExecute()) candidate else null
    }
}
