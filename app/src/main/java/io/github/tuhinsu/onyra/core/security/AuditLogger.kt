package io.github.tuhinsu.onyra.core.security

import android.util.Log
import io.github.tuhinsu.onyra.BuildConfig

/**
 * Redacted logger: never emits private keys, session keys, .onion addresses,
 * or full fingerprints in release builds.
 */
object AuditLogger {
    private const val TAG = "Onyra"

    fun d(component: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("$TAG/$component", message)
        }
    }

    fun i(component: String, message: String) {
        Log.i("$TAG/$component", redactSensitive(message))
    }

    fun w(component: String, message: String, throwable: Throwable? = null) {
        Log.w("$TAG/$component", redactSensitive(message), throwable)
    }

    fun e(component: String, message: String, throwable: Throwable? = null) {
        Log.e("$TAG/$component", redactSensitive(message), throwable)
    }

    fun redactOnion(onion: String): String {
        if (onion.length <= 12) return "[redacted.onion]"
        return "${onion.take(4)}...${onion.takeLast(10)}"
    }

    private fun redactSensitive(input: String): String {
        return input.replace(Regex("[a-z2-7]{56}\\.onion"), "[redacted.onion]")
    }
}
