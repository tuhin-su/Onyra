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
        val prev = seen.putIfAbsent(nonce, if (expiresAtMillis > 0) expiresAtMillis else nowMillis + DEFAULT_TTL_MS)
        return prev == null
    }

    private fun pruneExpired(nowMillis: Long) {
        if (seen.size < 256) return
        seen.entries.removeIf { it.value < nowMillis }
    }

    companion object {
        private const val DEFAULT_TTL_MS = 3_600_000L
    }
}
