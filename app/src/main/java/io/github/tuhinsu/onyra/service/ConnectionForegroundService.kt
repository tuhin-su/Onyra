package io.github.tuhinsu.onyra.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.github.tuhinsu.onyra.MainActivity
import io.github.tuhinsu.onyra.R
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.core.tor.OnionServiceManager
import io.github.tuhinsu.corecommunication.core.tor.TorBootstrapState
import io.github.tuhinsu.corecommunication.core.tor.TorManager
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.ApprovalManager
import io.github.tuhinsu.corecommunication.domain.ConnectionManager
import io.github.tuhinsu.corecommunication.domain.MessagingManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class ConnectionForegroundService : Service() {

    @Inject lateinit var torManager: TorManager
    @Inject lateinit var onionServiceManager: OnionServiceManager
    @Inject lateinit var connectionManager: ConnectionManager
    @Inject lateinit var messagingManager: MessagingManager
    @Inject lateinit var messageNotificationService: MessageNotificationService
    @Inject lateinit var approvalManager: ApprovalManager
    @Inject lateinit var peerRepository: PeerRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var bootstrapJob: Job? = null
    private var frameJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerNetworkCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdownSafely()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESTART) {
            connectionManager.stopAll()
            torManager.restart()
        }

        startForeground(NOTIFICATION_ID, buildNotification("Starting Tor & private UDS..."))
        startMeshStack()
        return START_STICKY
    }

    private fun startMeshStack() {
        val prefs = getSharedPreferences(BootCompletedReceiver.PREFS_NAME, Context.MODE_PRIVATE)
        val savedModes = BootCompletedReceiver.loadSavedModes(
            prefs.getStringSet(BootCompletedReceiver.KEY_ENABLED_MODES, emptySet()).orEmpty()
        )
        connectionManager.startInboundListener()
        connectionManager.setTransportModes(savedModes)

        if (savedModes.isEmpty()) {
            updateNotification("All communication modes OFF — enable in Settings")
        } else if (io.github.tuhinsu.corecommunication.core.network.TransportMode.TOR !in savedModes) {
            updateNotification("Direct mode active (${savedModes.joinToString { it.label }})")
        }

        bootstrapJob?.cancel()
        bootstrapJob = scope.launch {
            torManager.bootstrapState.collect { state ->
                when (state) {
                    is TorBootstrapState.Bootstrapping -> {
                        updateNotification("Tor bootstrapping: ${state.percent}%")
                    }
                    TorBootstrapState.Ready -> {
                        updateNotification("Tor Ready — Private UDS Active")
                        onionServiceManager.restoreActiveServices()
                        reconnectTrustedPeers()
                    }
                    is TorBootstrapState.Error -> {
                        updateNotification("Tor error: ${state.message}")
                    }
                    else -> Unit
                }
            }
        }

        frameJob?.cancel()
        frameJob = scope.launch {
            connectionManager.incomingMessages.collect { msg ->
                if (msg.frame.type == FrameType.IDENTITY_UPDATE) {
                    runCatching {
                        val rotation = approvalManager.handleIncomingIdentityUpdate(msg.frame.payload)
                        notifyPendingApproval(rotation.peerId)
                    }.onFailure {
                        AuditLogger.w("Service", "Rejected invalid identity update", it)
                    }
                }
            }
        }
    }

    private fun reconnectTrustedPeers() {
        scope.launch {
            val peers = peerRepository.getAllTrusted()
            for (peer in peers) {
                if (!connectionManager.hasActiveSession(peer.peerId)) {
                    launch {
                        var backoffMs = 2_000L
                        repeat(3) {
                            runCatching { connectionManager.connectToPeer(peer.peerId) }
                                .onSuccess { return@launch }
                            delay(backoffMs)
                            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                        }
                    }
                }
            }
        }
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (torManager.bootstrapState.value is TorBootstrapState.Ready) {
                    reconnectTrustedPeers()
                }
            }
        }
        networkCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    private fun shutdownSafely() {
        connectionManager.stopAll()
        torManager.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        val cm = getSystemService(ConnectivityManager::class.java)
        networkCallback?.let { runCatching { cm?.unregisterNetworkCallback(it) } }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Onyra Tor Mesh",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            nm?.createNotificationChannel(
                NotificationChannel(
                    APPROVAL_CHANNEL_ID,
                    "Identity Rotation Approvals",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, ConnectionForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Onyra Private Mesh")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun notifyPendingApproval(peerId: String) {
        val openIntent = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, APPROVAL_CHANNEL_ID)
            .setContentTitle("Identity Rotation Request")
            .setContentText("Contact ${peerId.take(8)} wants to change their onion identity.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(APPROVAL_NOTIFICATION_ID, notif)
    }

    companion object {
        const val CHANNEL_ID = "onyra_mesh_service"
        const val APPROVAL_CHANNEL_ID = "onyra_rotation_approval"
        const val NOTIFICATION_ID = 1001
        const val APPROVAL_NOTIFICATION_ID = 1002
        const val ACTION_STOP = "io.github.tuhinsu.onyra.STOP_SERVICE"
        const val ACTION_RESTART = "io.github.tuhinsu.onyra.RESTART_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, ConnectionForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun restart(context: Context) {
            val intent = Intent(context, ConnectionForegroundService::class.java).setAction(ACTION_RESTART)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ConnectionForegroundService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
