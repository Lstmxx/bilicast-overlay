package com.bilicast.overlay.core.overlay

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager

class ForegroundAppMonitor(private val context: Context) {
    private val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    fun hasPermission(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    @Volatile
    private var lastKnown = false

    /** Returns true if Bilibili is in foreground; if permission missing, returns true (always show fallback). */
    fun isBiliForeground(): Boolean {
        if (!hasPermission()) return true
        return try {
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 10_000, now) ?: return lastKnown
            var lastPkg: String? = null
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                val resumed = if (Build.VERSION.SDK_INT >= 29) UsageEvents.Event.ACTIVITY_RESUMED else @Suppress("DEPRECATION") UsageEvents.Event.MOVE_TO_FOREGROUND
                if (e.eventType == resumed) lastPkg = e.packageName
            }
            if (lastPkg != null) lastKnown = (lastPkg == "tv.danmaku.bili")
            lastKnown
        } catch (_: Exception) {
            lastKnown
        }
    }
}
