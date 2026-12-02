package io.github.tuhinsu.corecommunication.core.security

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReplayCache @Inject constructor() {
    private val seen = ConcurrentHashMap<String, Long>()

    /**
     * Returns true if the nonce is fresh (not seen before and not expired);
     * false if replayed or expired.
     */
    fun acceptIfFresh(nonce: String, expiresAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (expiresAtMillis > 0 && nowMillis > expiresAtMillis) return false
        pruneExpired(nowMillis)
        val boundedExpiry = if (expiresAtMillis > 0) {
            minOf(expiresAtMillis, nowMillis + MAX_TTL_MS)
        } else {
            nowMillis + DEFAULT_TTL_MS
        }
        val prev = seen.putIfAbsent(nonce, boundedExpiry)
        return prev == null
    }

    private fun pruneExpired(nowMillis: Long) {
        if (seen.size < 256) return
        seen.entries.removeIf { it.value < nowMillis }
        if (seen.size >= MAX_CACHE_SIZE) {
            val toDrop = seen.entries.sortedBy { it.value }.take(seen.size - MAX_CACHE_SIZE + 1)
            toDrop.forEach { seen.remove(it.key, it.value) }
        }
    }

    companion object {
        private const val DEFAULT_TTL_MS = 3_600_000L
        private const val MAX_TTL_MS = 24 * 3_600_000L
        private const val MAX_CACHE_SIZE = 4096
    }
}
