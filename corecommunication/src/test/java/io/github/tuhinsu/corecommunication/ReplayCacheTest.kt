package io.github.tuhinsu.corecommunication

import io.github.tuhinsu.corecommunication.core.security.ReplayCache
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayCacheTest {
    @Test
    fun rejectsReplayedAndExpiredNonces() {
        val cache = ReplayCache()
        val now = 1_000_000L
        assertTrue(cache.acceptIfFresh("nonce-1", now + 60_000L, now))
        assertFalse(cache.acceptIfFresh("nonce-1", now + 60_000L, now + 100))
        assertFalse(cache.acceptIfFresh("nonce-2", now - 1, now))
    }
}
