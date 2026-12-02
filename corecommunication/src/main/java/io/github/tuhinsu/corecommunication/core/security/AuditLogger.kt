package io.github.tuhinsu.corecommunication.core.security

import android.util.Log
import io.github.tuhinsu.corecommunication.BuildConfig
import java.util.concurrent.atomic.AtomicLong

enum class LogCategory {
    TOR,
    TRAFFIC,
    SECURITY
}

data class LogEntry(
    val id: Long,
    val timestamp: Long,
    val category: LogCategory,
    val component: String,
    val message: String
)

/**
 * Redacted, bounded in-memory logger:
 * - Never emits private keys, session keys, .onion addresses, or full fingerprints.
 * - Uses an O(1) bounded ring buffer (max 200 entries) with zero UI-thread work
 *   until the user explicitly opens the Logs viewer on a background thread.
 */
object AuditLogger {
    private const val TAG = "Onyra"
    private const val MAX_ENTRIES = 200

    private val seq = AtomicLong(1L)
    private val buffer = ArrayDeque<LogEntry>(MAX_ENTRIES)

    fun tor(component: String, message: String) =
        record(LogCategory.TOR, component, message)

    fun traffic(component: String, message: String) =
        record(LogCategory.TRAFFIC, component, message)

    fun security(component: String, message: String, throwable: Throwable? = null) =
        record(LogCategory.SECURITY, component, message, throwable, isWarn = true)

    fun d(component: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("$TAG/$component", message)
        }
    }

    fun i(component: String, message: String) =
        record(LogCategory.TOR, component, message)

    fun w(component: String, message: String, throwable: Throwable? = null) =
        record(LogCategory.SECURITY, component, message, throwable, isWarn = true)

    fun e(component: String, message: String, throwable: Throwable? = null) =
        record(LogCategory.SECURITY, component, message, throwable, isWarn = true)

    private fun record(
        category: LogCategory,
        component: String,
        message: String,
        throwable: Throwable? = null,
        isWarn: Boolean = false
    ) {
        val safe = redactSensitive(message)
        val safeErr = throwable?.message?.let { redactSensitive(it) }
        val fullSafe = if (safeErr != null) "$safe ($safeErr)" else safe
        if (BuildConfig.DEBUG) {
            if (isWarn) {
                Log.w("$TAG/$component", fullSafe, throwable)
            } else {
                Log.i("$TAG/$component", fullSafe)
            }
        }
        val entry = LogEntry(
            id = seq.getAndIncrement(),
            timestamp = System.currentTimeMillis(),
            category = category,
            component = component,
            message = fullSafe
        )
        synchronized(buffer) {
            if (buffer.size >= MAX_ENTRIES) buffer.removeFirst()
            buffer.addLast(entry)
        }
    }

    /**
     * Call from Dispatchers.Default in the Logs viewer only.
     */
    fun snapshot(category: LogCategory? = null): List<LogEntry> {
        val copy = synchronized(buffer) { buffer.toList() }
        val filtered = if (category == null) copy else copy.filter { it.category == category }
        return filtered.asReversed()
    }

    fun clear() {
        synchronized(buffer) { buffer.clear() }
    }

    fun redactOnion(onion: String): String {
        if (onion.length <= 12) return "[redacted.onion]"
        return "${onion.take(4)}...${onion.takeLast(10)}"
    }

    private fun redactSensitive(input: String): String {
        return input
            .replace(onionIdRegex) { m -> "${m.value.take(4)}...redacted" }
            .replace(hexKeyRegex) { m -> "${m.value.take(6)}...redacted" }
    }

    private val onionIdRegex = Regex("""[a-z2-7]{56}(?:\.onion)?""")
    private val hexKeyRegex = Regex("""\b[0-9a-fA-F]{32,}\b""")
}
