package io.github.tuhinsu.corecommunication.core.network

import io.github.tuhinsu.corecommunication.core.crypto.IdentityCrypto
import io.github.tuhinsu.corecommunication.core.crypto.KeystoreManager
import io.github.tuhinsu.corecommunication.core.protocol.FrameType
import io.github.tuhinsu.corecommunication.core.security.AuditLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

enum class LanShareInterface(val label: String, val prefixes: List<String>) {
    USB("USB / RNDIS", listOf("rndis", "usb")),
    WIFI("Wi-Fi / LAN", listOf("wlan", "eth")),
    HOTSPOT("Hotspot / AP", listOf("ap", "swlan")),
    ANY("All Local", listOf("rndis", "usb", "wlan", "eth", "ap", "swlan", "p2p"))
}

@Serializable
data class LanSharePeerConfig(
    val peerId: String,
    val enabled: Boolean = false,
    val interfaceType: LanShareInterface = LanShareInterface.USB,
    val sharedTargetsRaw: String = "",
    val useVirtualIp: Boolean = true,
    val virtualIp: String
)

@Serializable
data class LanShareOffer(
    val virtualIp: String,
    val useVirtualIp: Boolean,
    val targets: List<String>,
    val enabled: Boolean,
    val aesKeyBase64: String? = null
)

@Serializable
data class LanShareControlMsg(
    val action: String, // "OFFER", "OPEN", "OPEN_OK", "OPEN_ERR", "CLOSE"
    val streamId: String = "",
    val targetHost: String = "",
    val targetPort: Int = 0,
    val offer: LanShareOffer? = null,
    val error: String? = null
)

data class ActiveLanForward(
    val peerId: String,
    val virtualIp: String,
    val remoteTarget: String,
    val localBindEndpoint: String,
    val isSocksProxy: Boolean = false
)

private class StreamEntry(
    val peerId: String,
    val socket: Socket,
    val writeChannel: Channel<ByteArray> = Channel(capacity = 32),
    var writerJob: Job? = null
)

/**
 * Tailscale-style per-peer LAN / USB service sharing over Onyra's authenticated DuplexSession.
 *
 * - Strictly opt-in per peer (`LanSharePeerConfig.enabled`).
 * - Assigns deterministic CGNAT virtual IPs (`100.64.x.y`) without any central coordination server.
 * - Enforces explicit IP / CIDR / port allowlists on the host before dialing any local LAN/USB target.
 * - Uses per-stream ordered write channels, `TCP_NODELAY`, and bounded stream limits for low CPU/battery load.
 */
@Singleton
class LanShareManager @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _configs = MutableStateFlow<Map<String, LanSharePeerConfig>>(emptyMap())
    val configs: StateFlow<Map<String, LanSharePeerConfig>> = _configs.asStateFlow()

    private val _remoteOffers = MutableStateFlow<Map<String, LanShareOffer>>(emptyMap())
    val remoteOffers: StateFlow<Map<String, LanShareOffer>> = _remoteOffers.asStateFlow()

    private val _activeForwards = MutableStateFlow<List<ActiveLanForward>>(emptyList())
    val activeForwards: StateFlow<List<ActiveLanForward>> = _activeForwards.asStateFlow()

    private val streams = ConcurrentHashMap<String, StreamEntry>()
    private val pendingOpenResponses = ConcurrentHashMap<String, CompletableDeferred<Result<Unit>>>()
    private val forwardServers = ConcurrentHashMap<String, Pair<ServerSocket, Job>>()
    private val outboundAesKeys = ConcurrentHashMap<String, ByteArray>()
    private val inboundAesKeys = ConcurrentHashMap<String, ByteArray>()
    private val secureRandom = SecureRandom()

    @Volatile
    private var frameSender: (suspend (peerId: String, type: FrameType, payload: ByteArray) -> Boolean)? = null

    fun attachSender(sender: suspend (peerId: String, type: FrameType, payload: ByteArray) -> Boolean) {
        frameSender = sender
    }

    fun loadConfigs(initial: List<LanSharePeerConfig>) {
        _configs.value = initial.associateBy { it.peerId }
    }

    fun getOrCreateConfig(peerId: String): LanSharePeerConfig {
        return _configs.value[peerId] ?: LanSharePeerConfig(
            peerId = peerId,
            virtualIp = assignVirtualIp(peerId)
        )
    }

    fun updatePeerConfig(config: LanSharePeerConfig): LanSharePeerConfig {
        val normalized = config.copy(
            virtualIp = config.virtualIp.ifBlank { assignVirtualIp(config.peerId) }
        )
        _configs.value = _configs.value + (normalized.peerId to normalized)
        if (!normalized.enabled) {
            outboundAesKeys.remove(normalized.peerId)?.let { KeystoreManager.zeroize(it) }
        } else {
            outboundAesKeys.computeIfAbsent(normalized.peerId) {
                ByteArray(32).also { secureRandom.nextBytes(it) }
            }
        }
        scope.launch {
            sendOfferToPeer(normalized.peerId)
        }
        return normalized
    }

    fun isEnabledForPeer(peerId: String): Boolean = _configs.value[peerId]?.enabled == true

    suspend fun sendOfferToPeer(peerId: String) {
        val cfg = _configs.value[peerId] ?: return
        val targets = parseTargetTokens(cfg.sharedTargetsRaw)
        val tempKey = if (cfg.enabled) {
            outboundAesKeys.computeIfAbsent(peerId) {
                ByteArray(32).also { secureRandom.nextBytes(it) }
            }
        } else null
        val msg = LanShareControlMsg(
            action = "OFFER",
            offer = LanShareOffer(
                virtualIp = cfg.virtualIp,
                useVirtualIp = cfg.useVirtualIp,
                targets = targets,
                enabled = cfg.enabled,
                aesKeyBase64 = tempKey?.let { IdentityCrypto.encodeBase64(it) }
            )
        )
        val jsonBytes = json.encodeToString(msg).toByteArray(Charsets.UTF_8)
        val bytes = CONTROL_PREFIX + jsonBytes
        frameSender?.invoke(peerId, FrameType.DATA, bytes)
    }

    fun onPeerDisconnected(peerId: String) {
        _remoteOffers.value = _remoteOffers.value - peerId
        inboundAesKeys.remove(peerId)?.let { KeystoreManager.zeroize(it) }
        stopForwardsForPeer(peerId)
        streams.entries.filter { it.value.peerId == peerId }.forEach { (streamId, _) ->
            pendingOpenResponses.remove(streamId)?.complete(Result.failure(IllegalStateException("Peer disconnected")))
            disposeStream(streamId)
        }
    }

    fun stopAll() {
        _remoteOffers.value = emptyMap()
        outboundAesKeys.values.forEach { KeystoreManager.zeroize(it) }
        outboundAesKeys.clear()
        inboundAesKeys.values.forEach { KeystoreManager.zeroize(it) }
        inboundAesKeys.clear()
        forwardServers.keys.toList().forEach { key ->
            forwardServers.remove(key)?.let { (server, job) ->
                job.cancel()
                runCatching { server.close() }
            }
        }
        _activeForwards.value = emptyList()
        streams.keys.toList().forEach { disposeStream(it) }
        pendingOpenResponses.values.forEach { it.cancel() }
        pendingOpenResponses.clear()
    }

    fun handleInboundFrame(peerId: String, type: FrameType, payload: ByteArray) {
        when {
            type == FrameType.LAN_SHARE_CONTROL -> {
                val msg = runCatching {
                    json.decodeFromString<LanShareControlMsg>(String(payload, Charsets.UTF_8))
                }.getOrNull() ?: return
                handleControl(peerId, msg)
            }
            type == FrameType.DATA && hasPrefix(payload, CONTROL_PREFIX) -> {
                val jsonBody = payload.copyOfRange(CONTROL_PREFIX.size, payload.size)
                val msg = runCatching {
                    json.decodeFromString<LanShareControlMsg>(String(jsonBody, Charsets.UTF_8))
                }.getOrNull() ?: return
                handleControl(peerId, msg)
            }
            type == FrameType.LAN_SHARE_DATA -> {
                handleInboundData(peerId, payload)
            }
            type == FrameType.DATA && hasPrefix(payload, DATA_PREFIX) -> {
                handleInboundData(peerId, payload.copyOfRange(DATA_PREFIX.size, payload.size))
            }
            else -> Unit
        }
    }

    private fun handleInboundData(peerId: String, payload: ByteArray) {
        if (payload.size <= 36) return
        val streamIdBytes = payload.copyOfRange(0, 36)
        val streamId = String(streamIdBytes, Charsets.US_ASCII)
        val entry = streams[streamId] ?: return
        val rawBody = payload.copyOfRange(36, payload.size)
        val aesKey = inboundAesKeys[peerId] ?: outboundAesKeys[peerId]
        val data = if (aesKey != null) {
            runCatching { decryptAesGcm(aesKey, rawBody, streamIdBytes) }.getOrNull() ?: return
        } else {
            rawBody
        }
        if (entry.writeChannel.trySend(data).isFailure) {
            // Apply backpressure on IO scope if channel buffer is full
            scope.launch {
                runCatching { entry.writeChannel.send(data) }
                    .onFailure { closeStream(peerId, streamId) }
            }
        }
    }

    private fun handleControl(peerId: String, msg: LanShareControlMsg) {
        when (msg.action) {
            "OFFER" -> {
                val offer = msg.offer ?: return
                if (!offer.enabled || offer.targets.isEmpty()) {
                    _remoteOffers.value = _remoteOffers.value - peerId
                    inboundAesKeys.remove(peerId)?.let { KeystoreManager.zeroize(it) }
                    stopForwardsForPeer(peerId)
                } else {
                    offer.aesKeyBase64?.let { b64 ->
                        runCatching { IdentityCrypto.decodeBase64(b64) }
                            .getOrNull()
                            ?.takeIf { it.size == 32 }
                            ?.let { keyBytes ->
                                inboundAesKeys.put(peerId, keyBytes)?.let { old -> KeystoreManager.zeroize(old) }
                            }
                    }
                    _remoteOffers.value = _remoteOffers.value + (peerId to offer)
                    startForwardsForPeer(peerId, offer)
                }
            }
            "OPEN" -> {
                val cfg = _configs.value[peerId]
                if (cfg == null || !cfg.enabled) {
                    sendControl(peerId, LanShareControlMsg(action = "OPEN_ERR", streamId = msg.streamId, error = "LAN Share not enabled for peer"))
                    return
                }
                if (streams.size >= MAX_CONCURRENT_STREAMS) {
                    sendControl(peerId, LanShareControlMsg(action = "OPEN_ERR", streamId = msg.streamId, error = "Too many active LAN Share streams"))
                    return
                }
                if (!isTargetAllowed(cfg.sharedTargetsRaw, msg.targetHost, msg.targetPort)) {
                    AuditLogger.security("LanShareGuard", "Blocked unauthorized LAN target for ${peerId.take(8)}")
                    sendControl(peerId, LanShareControlMsg(action = "OPEN_ERR", streamId = msg.streamId, error = "Target not in shared allowlist"))
                    return
                }
                scope.launch {
                    runCatching {
                        val sock = Socket()
                        sock.tcpNoDelay = true
                        sock.connect(InetSocketAddress(msg.targetHost, msg.targetPort), 4_500)
                        registerStream(peerId, msg.streamId, sock)
                        sendControl(peerId, LanShareControlMsg(action = "OPEN_OK", streamId = msg.streamId))
                        pumpSocketToPeer(peerId, msg.streamId, sock)
                    }.onFailure { err ->
                        sendControl(peerId, LanShareControlMsg(action = "OPEN_ERR", streamId = msg.streamId, error = err.message))
                    }
                }
            }
            "OPEN_OK" -> {
                pendingOpenResponses.remove(msg.streamId)?.complete(Result.success(Unit))
            }
            "OPEN_ERR" -> {
                pendingOpenResponses.remove(msg.streamId)?.complete(
                    Result.failure(IllegalStateException(msg.error ?: "Remote target refused"))
                )
            }
            "CLOSE" -> {
                pendingOpenResponses.remove(msg.streamId)?.complete(
                    Result.failure(IllegalStateException("Stream closed"))
                )
                disposeStream(msg.streamId)
            }
        }
    }

    private fun registerStream(peerId: String, streamId: String, sock: Socket): StreamEntry {
        val entry = StreamEntry(peerId = peerId, socket = sock)
        entry.writerJob = scope.launch {
            try {
                val out = sock.getOutputStream()
                for (chunk in entry.writeChannel) {
                    out.write(chunk)
                    out.flush()
                }
            } catch (_: Throwable) {
                closeStream(peerId, streamId)
            }
        }
        streams[streamId] = entry
        return entry
    }

    private fun disposeStream(streamId: String) {
        streams.remove(streamId)?.let { entry ->
            entry.writeChannel.close()
            entry.writerJob?.cancel()
            runCatching { entry.socket.close() }
        }
    }

    private fun startForwardsForPeer(peerId: String, offer: LanShareOffer) {
        stopForwardsForPeer(peerId)
        val created = mutableListOf<ActiveLanForward>()

        // 1. Direct 127.0.0.1:<localPort> forwards for explicit host:port rules
        offer.targets.forEach { token ->
            val hostPort = token.split(":")
            if (hostPort.size == 2) {
                val host = hostPort[0].trim()
                val port = hostPort[1].trim().toIntOrNull() ?: return@forEach
                runCatching {
                    val server = ServerSocket(0, 16, Inet4Address.getByName("127.0.0.1"))
                    val localPort = server.localPort
                    val key = "$peerId|$token"
                    val job = scope.launch {
                        while (isActive && !server.isClosed) {
                            val client = runCatching { server.accept() }.getOrNull() ?: break
                            client.tcpNoDelay = true
                            launch {
                                openTunneledStream(peerId, host, port, client)
                            }
                        }
                    }
                    forwardServers[key] = server to job
                    created += ActiveLanForward(
                        peerId = peerId,
                        virtualIp = offer.virtualIp,
                        remoteTarget = token,
                        localBindEndpoint = "127.0.0.1:$localPort",
                        isSocksProxy = false
                    )
                }
            }
        }

        // 2. Per-peer local SOCKS5 proxy for CIDR ranges, bare IPs, or multi-port access
        runCatching {
            val socksServer = ServerSocket(0, 16, Inet4Address.getByName("127.0.0.1"))
            val socksPort = socksServer.localPort
            val key = "$peerId|__SOCKS5__"
            val job = scope.launch {
                while (isActive && !socksServer.isClosed) {
                    val client = runCatching { socksServer.accept() }.getOrNull() ?: break
                    client.tcpNoDelay = true
                    launch { handleLocalSocks5Client(peerId, client) }
                }
            }
            forwardServers[key] = socksServer to job
            created += ActiveLanForward(
                peerId = peerId,
                virtualIp = offer.virtualIp,
                remoteTarget = offer.targets.joinToString(", "),
                localBindEndpoint = "127.0.0.1:$socksPort",
                isSocksProxy = true
            )
        }

        _activeForwards.value = _activeForwards.value.filterNot { it.peerId == peerId } + created
    }

    private suspend fun openTunneledStream(
        peerId: String,
        targetHost: String,
        targetPort: Int,
        client: Socket
    ) {
        if (streams.size >= MAX_CONCURRENT_STREAMS) {
            runCatching { client.close() }
            return
        }
        val streamId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Result<Unit>>()
        pendingOpenResponses[streamId] = deferred
        registerStream(peerId, streamId, client)

        sendControl(
            peerId,
            LanShareControlMsg(
                action = "OPEN",
                streamId = streamId,
                targetHost = targetHost,
                targetPort = targetPort
            )
        )

        val openResult = withTimeoutOrNull(6_000L) { deferred.await() }
            ?: Result.failure(IllegalStateException("Timed out waiting for peer"))
        pendingOpenResponses.remove(streamId)

        if (openResult.isFailure) {
            closeStream(peerId, streamId)
            return
        }
        pumpSocketToPeer(peerId, streamId, client)
    }

    private suspend fun handleLocalSocks5Client(peerId: String, client: Socket) {
        if (streams.size >= MAX_CONCURRENT_STREAMS) {
            runCatching { client.close() }
            return
        }
        runCatching {
            val dis = DataInputStream(client.getInputStream())
            val out = client.getOutputStream()

            val ver = dis.readUnsignedByte()
            val nMethods = dis.readUnsignedByte()
            if (ver != 5) {
                client.close()
                return
            }
            val methods = ByteArray(nMethods)
            dis.readFully(methods)
            out.write(byteArrayOf(0x05, 0x00)) // NO AUTH
            out.flush()

            val reqVer = dis.readUnsignedByte()
            val cmd = dis.readUnsignedByte()
            dis.readUnsignedByte() // rsv
            val atyp = dis.readUnsignedByte()
            if (reqVer != 5 || cmd != 1) {
                out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                client.close()
                return
            }

            val host = when (atyp) {
                1 -> {
                    val ip = ByteArray(4)
                    dis.readFully(ip)
                    InetAddress.getByAddress(ip).hostAddress ?: ""
                }
                3 -> {
                    val len = dis.readUnsignedByte()
                    val nameBytes = ByteArray(len)
                    dis.readFully(nameBytes)
                    String(nameBytes, Charsets.UTF_8)
                }
                else -> {
                    out.write(byteArrayOf(0x05, 0x08, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    client.close()
                    return
                }
            }
            val port = dis.readUnsignedShort()

            val streamId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<Result<Unit>>()
            pendingOpenResponses[streamId] = deferred
            registerStream(peerId, streamId, client)

            sendControl(
                peerId,
                LanShareControlMsg(
                    action = "OPEN",
                    streamId = streamId,
                    targetHost = host,
                    targetPort = port
                )
            )
            val openResult = withTimeoutOrNull(6_000L) { deferred.await() }
                ?: Result.failure(IllegalStateException("Timed out"))
            pendingOpenResponses.remove(streamId)

            if (openResult.isFailure) {
                out.write(byteArrayOf(0x05, 0x02, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()
                closeStream(peerId, streamId)
                return
            }

            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()
            pumpSocketToPeer(peerId, streamId, client)
        }.onFailure {
            runCatching { client.close() }
        }
    }

    private fun stopForwardsForPeer(peerId: String) {
        val prefix = "$peerId|"
        forwardServers.keys.filter { it.startsWith(prefix) }.forEach { key ->
            forwardServers.remove(key)?.let { (server, job) ->
                job.cancel()
                runCatching { server.close() }
            }
        }
        _activeForwards.value = _activeForwards.value.filterNot { it.peerId == peerId }
    }

    private suspend fun pumpSocketToPeer(peerId: String, streamId: String, sock: Socket) {
        val idBytes = streamId.toByteArray(Charsets.US_ASCII)
        val readBuf = ByteArray(CHUNK_SIZE)
        try {
            val ins = sock.getInputStream()
            while (true) {
                val n = ins.read(readBuf, 0, CHUNK_SIZE)
                if (n <= 0) break
                val aesKey = outboundAesKeys[peerId] ?: inboundAesKeys[peerId]
                val body = if (aesKey != null) {
                    encryptAesGcm(aesKey, readBuf.copyOf(n), idBytes, secureRandom)
                } else {
                    readBuf.copyOf(n)
                }
                val packet = ByteArray(DATA_PREFIX.size + 36 + body.size)
                System.arraycopy(DATA_PREFIX, 0, packet, 0, DATA_PREFIX.size)
                System.arraycopy(idBytes, 0, packet, DATA_PREFIX.size, 36)
                System.arraycopy(body, 0, packet, DATA_PREFIX.size + 36, body.size)
                val sender = frameSender ?: break
                if (!sender(peerId, FrameType.DATA, packet)) break
            }
        } catch (_: Throwable) {
        } finally {
            closeStream(peerId, streamId)
        }
    }

    private fun closeStream(peerId: String, streamId: String) {
        disposeStream(streamId)
        sendControl(peerId, LanShareControlMsg(action = "CLOSE", streamId = streamId))
    }

    private fun sendControl(peerId: String, msg: LanShareControlMsg) {
        val jsonBytes = json.encodeToString(msg).toByteArray(Charsets.UTF_8)
        val bytes = CONTROL_PREFIX + jsonBytes
        scope.launch {
            frameSender?.invoke(peerId, FrameType.DATA, bytes)
        }
    }

    companion object {
        private const val CHUNK_SIZE = 16 * 1024
        private const val MAX_CONCURRENT_STREAMS = 32
        val CONTROL_PREFIX = "ONYRA_LSC:".toByteArray(Charsets.US_ASCII)
        val DATA_PREFIX = "ONYRA_LSD:".toByteArray(Charsets.US_ASCII)

        fun isLanSharePayload(payload: ByteArray): Boolean =
            hasPrefix(payload, CONTROL_PREFIX) || hasPrefix(payload, DATA_PREFIX)

        private fun hasPrefix(payload: ByteArray, prefix: ByteArray): Boolean {
            if (payload.size < prefix.size) return false
            for (i in prefix.indices) {
                if (payload[i] != prefix[i]) return false
            }
            return true
        }

        fun encryptAesGcm(
            key: ByteArray,
            plaintext: ByteArray,
            aad: ByteArray,
            rng: SecureRandom = SecureRandom()
        ): ByteArray {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return ByteArray(12 + ct.size).also { out ->
                System.arraycopy(iv, 0, out, 0, 12)
                System.arraycopy(ct, 0, out, 12, ct.size)
            }
        }

        fun decryptAesGcm(
            key: ByteArray,
            ivAndCiphertext: ByteArray,
            aad: ByteArray
        ): ByteArray {
            require(ivAndCiphertext.size > 12) { "Ciphertext too short" }
            val iv = ivAndCiphertext.copyOfRange(0, 12)
            val ct = ivAndCiphertext.copyOfRange(12, ivAndCiphertext.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return cipher.doFinal(ct)
        }

        /**
         * Tailscale-style deterministic CGNAT Virtual IP (`100.64.x.y`) from peerId/deviceId.
         */
        fun assignVirtualIp(seedId: String): String {
            val hash = MessageDigest.getInstance("SHA-256").digest(seedId.toByteArray(Charsets.UTF_8))
            val b1 = (hash[0].toInt() and 0x3F) + 64 // 64..127 (inside 100.64.0.0/10)
            val b2 = (hash[1].toInt() and 0xFF).coerceIn(1, 254)
            val b3 = (hash[2].toInt() and 0xFF).coerceIn(1, 254)
            return "100.$b1.$b2.$b3"
        }

        fun discoverLocalInterfaces(filter: LanShareInterface): List<Pair<String, String>> {
            return runCatching {
                val out = mutableListOf<Pair<String, String>>()
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.lowercase()
                    if (filter.prefixes.none { name.startsWith(it) }) continue
                    for (addr in iface.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            addr.hostAddress?.let { out += iface.name to it }
                        }
                    }
                }
                out
            }.getOrDefault(emptyList())
        }

        fun parseTargetTokens(raw: String): List<String> =
            raw.split(',', '\n', ';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

        fun isTargetAllowed(rawAllowlist: String, targetHost: String, targetPort: Int): Boolean {
            if (targetPort !in 1..65535) return false
            val targetInt = ipv4ToInt(targetHost) ?: return false
            val tokens = parseTargetTokens(rawAllowlist)
            return tokens.any { token ->
                val parts = token.split(":")
                val hostOrCidr = parts[0].trim()
                val allowedPort = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (allowedPort != null && allowedPort != targetPort) return@any false

                if (hostOrCidr.contains("/")) {
                    val cidrParts = hostOrCidr.split("/")
                    val netInt = ipv4ToInt(cidrParts[0].trim()) ?: return@any false
                    val prefix = cidrParts.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it in 0..32 } ?: return@any false
                    val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
                    (targetInt and mask) == (netInt and mask)
                } else {
                    ipv4ToInt(hostOrCidr) == targetInt
                }
            }
        }

        private fun ipv4ToInt(ip: String): Int? {
            val parts = ip.trim().split(".")
            if (parts.size != 4) return null
            var result = 0
            for (p in parts) {
                val b = p.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
                result = (result shl 8) or b
            }
            return result
        }
    }
}
