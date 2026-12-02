package io.github.tuhinsu.corecommunication.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared thread-safe timestamp formatting helpers (DRY utility layer).
 */
object TimeFormatter {
    fun formatHourMinute(timestampMillis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMillis))

    fun formatHourMinuteSecond(timestampMillis: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMillis))
}
