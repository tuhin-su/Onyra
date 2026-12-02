package io.github.tuhinsu.onyra.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import io.github.tuhinsu.corecommunication.data.repository.PeerRepository
import io.github.tuhinsu.corecommunication.domain.IncomingChatEvent
import io.github.tuhinsu.corecommunication.domain.MessagingManager
import io.github.tuhinsu.onyra.MainActivity
import io.github.tuhinsu.onyra.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Privacy-aware message notification manager for incoming E2EE Tor messages.
 * Suppresses notifications when the sender's chat is currently active on screen,
 * redacts lock-screen previews via VISIBILITY_PRIVATE + public placeholder, and
 * deep-links directly into the peer's ChatScreen when tapped.
 */
@Singleton
class MessageNotificationService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val messagingManager: MessagingManager,
    private val peerRepository: PeerRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeChatPeerId: String? = null

    init {
        ensureChannel()
        observeIncomingMessages()
    }

    fun setActiveChatPeer(peerId: String?) {
        activeChatPeerId = peerId
        if (peerId != null) {
            clearNotificationForPeer(peerId)
        }
    }

    fun clearNotificationForPeer(peerId: String) {
        NotificationManagerCompat.from(context).cancel(notificationIdFor(peerId))
    }

    private fun observeIncomingMessages() {
        scope.launch {
            messagingManager.incomingChatEvents.collect { event ->
                if (activeChatPeerId == event.peerId) return@collect
                showIncomingNotification(event)
            }
        }
    }

    private suspend fun showIncomingNotification(event: IncomingChatEvent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            AuditLogger.d("MsgNotify", "POST_NOTIFICATIONS not granted; skipping alert")
            return
        }

        val senderName = peerRepository.getPeer(event.peerId)?.displayName ?: "Trusted Contact"
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PEER_ID, event.peerId)
        }
        val pi = PendingIntent.getActivity(
            context,
            event.peerId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion: Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Onyra")
            .setContentText("New encrypted Tor message")
            .setAutoCancel(true)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(senderName)
            .setContentText(event.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.text))
            .setWhen(event.timestamp)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify(notificationIdFor(event.peerId), notification)
        AuditLogger.traffic("MsgNotify", "Posted notification for ${event.peerId.take(8)}…")
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Encrypted Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for incoming end-to-end encrypted Tor v3 messages"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun notificationIdFor(peerId: String): Int =
        BASE_NOTIFICATION_ID + (peerId.hashCode() and 0x0FFF)

    companion object {
        const val CHANNEL_ID = "onyra_messages"
        const val EXTRA_OPEN_PEER_ID = "extra_open_peer_id"
        private const val BASE_NOTIFICATION_ID = 4200
    }
}
