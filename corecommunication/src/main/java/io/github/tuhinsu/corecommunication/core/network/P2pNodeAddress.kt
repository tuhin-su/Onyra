package io.github.tuhinsu.corecommunication.core.network

/**
 * Parses and validates user-configured P2P server / libp2p-style multiaddr endpoints.
 *
 * Supported formats:
 * - `host:port` (e.g. `203.0.113.10:4001`)
 * - `/ip4/<ip>/tcp/<port>(/p2p/<peerId>)?`
 * - `/ip6/<ip>/tcp/<port>(/p2p/<peerId>)?`
 * - `/dns4/<host>/tcp/<port>(/p2p/<peerId>)?`
 * - `/dnsaddr/<host>(/p2p/<peerId>)?`
 */
data class ParsedP2pNode(
    val raw: String,
    val host: String?,
    val port: Int?,
    val peerId: String?,
    val isDnsAddr: Boolean
) {
    val tcpEndpoint: String?
        get() = if (!host.isNullOrBlank() && port != null) "$host:$port" else null
}

object P2pNodeAddress {
    fun parse(input: String): ParsedP2pNode {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "P2P address cannot be empty" }
        require(!trimmed.any { it.isWhitespace() }) { "P2P address cannot contain spaces" }

        if (trimmed.startsWith("/")) {
            return parseMultiaddr(trimmed)
        }

        val colonIdx = trimmed.lastIndexOf(':')
        require(colonIdx > 0 && colonIdx < trimmed.length - 1) {
            "Use host:port or multiaddr (/ip4/.../tcp/.../p2p/... or /dnsaddr/.../p2p/...)"
        }
        val host = trimmed.substring(0, colonIdx).trim()
        val portStr = trimmed.substring(colonIdx + 1).trim()
        val port = portStr.toIntOrNull()?.takeIf { it in 1..65535 }
            ?: throw IllegalArgumentException("Invalid port in P2P address: $portStr")
        require(host.isNotEmpty()) { "Invalid host in P2P address" }

        return ParsedP2pNode(
            raw = trimmed,
            host = host,
            port = port,
            peerId = null,
            isDnsAddr = false
        )
    }

    private fun parseMultiaddr(raw: String): ParsedP2pNode {
        val parts = raw.split('/').filter { it.isNotEmpty() }
        require(parts.size >= 2) { "Invalid multiaddr format" }

        var host: String? = null
        var port: Int? = null
        var peerId: String? = null
        var isDnsAddr = false

        var i = 0
        while (i < parts.size) {
            when (val proto = parts[i].lowercase()) {
                "ip4", "ip6", "dns4", "dns6", "dns" -> {
                    require(i + 1 < parts.size) { "Missing host after /$proto" }
                    host = parts[i + 1]
                    i += 2
                }
                "dnsaddr" -> {
                    require(i + 1 < parts.size) { "Missing domain after /dnsaddr" }
                    host = parts[i + 1]
                    isDnsAddr = true
                    i += 2
                }
                "tcp" -> {
                    require(i + 1 < parts.size) { "Missing port after /tcp" }
                    val parsedPort = parts[i + 1].toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw IllegalArgumentException("Invalid /tcp port: ${parts[i + 1]}")
                    port = parsedPort
                    i += 2
                }
                "p2p", "ipfs" -> {
                    require(i + 1 < parts.size) { "Missing peer ID after /$proto" }
                    peerId = parts[i + 1]
                    i += 2
                }
                else -> {
                    throw IllegalArgumentException("Unsupported multiaddr protocol: /$proto")
                }
            }
        }

        require(!host.isNullOrBlank()) { "Multiaddr must specify a host (/ip4, /ip6, /dns4, or /dnsaddr)" }
        if (!isDnsAddr) {
            require(port != null) { "Multiaddr must include /tcp/<port>" }
        }

        return ParsedP2pNode(
            raw = raw,
            host = host,
            port = port,
            peerId = peerId,
            isDnsAddr = isDnsAddr
        )
    }
}
