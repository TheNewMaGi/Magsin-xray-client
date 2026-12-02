package com.magsin.vpn.ui.util

import java.util.Locale

/** Formatting helpers: traffic sizes, durations and digit localisation. */
object Formats {

    private const val KB = 1024.0
    private const val MB = KB * 1024
    private const val GB = MB * 1024
    private const val TB = GB * 1024

    /** 18.4 GB / 512 MB - never "unlimited", the caller localises that. */
    fun bytes(value: Long?): String {
        if (value == null) return "—"
        if (value <= 0L) return "0 MB"
        val v = value.toDouble()
        return when {
            v >= TB -> String.format(Locale.US, "%.1f TB", v / TB)
            v >= GB -> String.format(Locale.US, "%.1f GB", v / GB)
            v >= MB -> String.format(Locale.US, "%.0f MB", v / MB)
            else -> String.format(Locale.US, "%.0f KB", v / KB)
        }
    }

    /** 00:24:18 */
    fun duration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    /** Mbps with one decimal, from bytes/second. */
    fun speed(bytesPerSecond: Long): String {
        val mbps = (bytesPerSecond * 8.0) / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f", mbps)
    }

    /** 1.2 MB/s, 84 KB/s - used by the ongoing notification. */
    fun speedCompact(bytesPerSecond: Long): String {
        val bps = bytesPerSecond.coerceAtLeast(0).toDouble()
        return when {
            bps >= MB -> String.format(Locale.US, "%.1f MB/s", bps / MB)
            bps >= KB -> String.format(Locale.US, "%.0f KB/s", bps / KB)
            else -> String.format(Locale.US, "%.0f B/s", bps)
        }
    }

    private val PERSIAN_DIGITS = charArrayOf(
        '۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹',
    )

    /** Converts ASCII digits in a string to Persian digits. */
    fun persianDigits(input: String): String {
        var needsWork = false
        for (ch in input) {
            if (ch in '0'..'9') {
                needsWork = true
                break
            }
        }
        if (!needsWork) return input

        val builder = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                builder.append(PERSIAN_DIGITS[ch - '0'])
            } else {
                builder.append(ch)
            }
        }
        return builder.toString()
    }

    /** Whole-number percentage, capped at 100. */
    fun percent(fraction: Float?): Int =
        ((fraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
}
