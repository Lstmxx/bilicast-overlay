package com.bilicast.overlay.util

object TimeFormat {
    fun mmss(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val m = totalSec / 60L
        val s = totalSec % 60L
        return "%02d:%02d".format(m, s)
    }

    fun hhmmss(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    /** DLNA REL_TIME target: HH:MM:SS */
    fun dlnaTime(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return "%02d:%02d:%02d".format(h, m, s)
    }

    fun parseDlnaTime(v: String?): Long {
        if (v.isNullOrBlank()) return 0L
        val parts = v.trim().split(":")
        return try {
            when (parts.size) {
                3 -> (parts[0].toLong() * 3600L + parts[1].toLong() * 60L + parts[2].toLong()) * 1000L
                2 -> (parts[0].toLong() * 60L + parts[1].toLong()) * 1000L
                1 -> parts[0].toLong() * 1000L
                else -> 0L
            }
        } catch (_: Exception) {
            0L
        }
    }
}
