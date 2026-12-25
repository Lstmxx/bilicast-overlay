package com.bilicast.overlay.data

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("bilicast_settings", Context.MODE_PRIVATE)

    var disclaimerAgreed: Boolean
        get() = prefs.getBoolean("disclaimer_agreed", false)
        set(v) = prefs.edit().putBoolean("disclaimer_agreed", v).apply()

    var alwaysShowBall: Boolean
        get() = prefs.getBoolean("always_show_ball", false)
        set(v) = prefs.edit().putBoolean("always_show_ball", v).apply()

    var ballOpacity: Float
        get() = prefs.getFloat("ball_opacity", 0.6f)
        set(v) = prefs.edit().putFloat("ball_opacity", v.coerceIn(0.3f, 1f)).apply()

    var ballYPercent: Float
        get() = prefs.getFloat("ball_y_percent", 0.45f)
        set(v) = prefs.edit().putFloat("ball_y_percent", v.coerceIn(0.1f, 0.9f)).apply()

    var ballOnLeft: Boolean
        get() = prefs.getBoolean("ball_on_left", false)
        set(v) = prefs.edit().putBoolean("ball_on_left", v).apply()

    var defaultQuality: Int
        get() = prefs.getInt("default_quality", 0)
        set(v) = prefs.edit().putInt("default_quality", v).apply()

    var lastDeviceLocation: String?
        get() = prefs.getString("last_device_location", null)
        set(v) = prefs.edit().putString("last_device_location", v).apply()

    var lastDeviceName: String?
        get() = prefs.getString("last_device_name", null)
        set(v) = prefs.edit().putString("last_device_name", v).apply()

    var lastQuality: Int
        get() = prefs.getInt("last_quality", 116)
        set(v) = prefs.edit().putInt("last_quality", v).apply()

    fun addHistory(title: String, bvid: String, at: Long = System.currentTimeMillis()) {
        val old = prefs.getString("history", "") ?: ""
        val lines = old.split("\n").filter { it.isNotBlank() }.toMutableList()
        lines.removeAll { it.contains("\t$bvid\t") }
        lines.add(0, "$at\t$bvid\t${title.replace("\t", " ").replace("\n", " ")}")
        while (lines.size > 20) lines.removeAt(lines.size - 1)
        prefs.edit().putString("history", lines.joinToString("\n")).apply()
    }

    fun history(): List<Triple<Long, String, String>> {
        val old = prefs.getString("history", "") ?: ""
        return old.split("\n").filter { it.isNotBlank() }.mapNotNull {
            val p = it.split("\t")
            if (p.size >= 3) Triple(p[0].toLongOrNull() ?: 0L, p[1], p[2]) else null
        }
    }

    fun bumpStat(name: String) {
        prefs.edit().putInt("stat_$name", prefs.getInt("stat_$name", 0) + 1).apply()
    }

    fun stat(name: String): Int = prefs.getInt("stat_$name", 0)
}
