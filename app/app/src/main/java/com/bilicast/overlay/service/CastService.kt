package com.bilicast.overlay.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.bilicast.overlay.App
import com.bilicast.overlay.R
import com.bilicast.overlay.core.cast.CastState
import com.bilicast.overlay.core.cast.CastUiState
import com.bilicast.overlay.ui.MainActivity
import com.bilicast.overlay.util.Logx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CastService : Service() {
    private var scope: CoroutineScope? = null
    private var startedForeground = false

    override fun onCreate() {
        super.onCreate()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            App.graph.cast.ui.collectLatest { st ->
                updateNotification(st)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> App.graph.cast.togglePlayPause()
            ACTION_STOP -> App.graph.cast.confirmStop()
            ACTION_SHOW -> App.graph.cast.openControlPanel()
        }
        if (!startedForeground) {
            val notif = buildNotification(App.graph.cast.ui.value)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            startedForeground = true
            try { App.graph.overlay.start() } catch (e: Exception) { Logx.e("CastService", "overlay start failed", e) }
        }
        return START_STICKY
    }

    private fun updateNotification(st: CastUiState) {
        if (!startedForeground) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(st))
    }

    private fun buildNotification(st: CastUiState): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_cast)
            .setContentTitle(st.target?.title ?: "投屏悬浮球")
            .setContentText(
                when (st.state) {
                    CastState.Idle -> "悬浮球已就绪 · 在 B 站复制链接后点球"
                    CastState.Playing -> "正在投屏到 ${st.selectedDevice?.name ?: "电视"}"
                    CastState.Paused -> "已暂停 · ${st.selectedDevice?.name ?: "电视"}"
                    CastState.Seeking -> "正在跳转…"
                    CastState.Disconnected -> "连接已断开"
                    CastState.Ended -> "播放结束"
                    else -> "正在准备投屏…"
                }
            )
            .setOngoing(st.state != CastState.Idle)
            .setSilent(true)
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
        if (st.state == CastState.Playing || st.state == CastState.Paused || st.state == CastState.Seeking) {
            val playing = st.state != CastState.Paused
            builder.addAction(0, if (playing) "暂停" else "播放", PendingIntent.getService(
                this, 2, Intent(this, CastService::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            builder.addAction(0, "停止", PendingIntent.getService(
                this, 3, Intent(this, CastService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            if (st.durationMs > 0) {
                builder.setProgress(1000, ((st.positionMs.toFloat() / st.durationMs) * 1000).toInt().coerceIn(0, 1000), false)
            }
        }
        return builder.build()
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        try { App.graph.overlay.stop() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 1001
        const val ACTION_TOGGLE = "com.bilicast.overlay.TOGGLE"
        const val ACTION_STOP = "com.bilicast.overlay.STOP"
        const val ACTION_SHOW = "com.bilicast.overlay.SHOW"

        fun start(context: Context) {
            val i = Intent(context, CastService::class.java).setAction(ACTION_SHOW)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }
    }
}
