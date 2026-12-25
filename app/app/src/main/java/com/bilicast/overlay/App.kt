package com.bilicast.overlay

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.bilicast.overlay.core.auth.AuthRepository
import com.bilicast.overlay.core.auth.CookieJarStore
import com.bilicast.overlay.core.cast.CastSessionController
import com.bilicast.overlay.core.cast.DlnaController
import com.bilicast.overlay.core.media.VideoRepository
import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.core.overlay.OverlayController
import com.bilicast.overlay.core.relay.RelayManager
import com.bilicast.overlay.data.SettingsStore
import com.bilicast.overlay.ui.overlay.MiniBarOverlay
import com.bilicast.overlay.ui.overlay.OverlayRoot

class AppGraph(app: Application) {
    val settings = SettingsStore(app)
    val cookieStore = CookieJarStore(app)
    val api = BiliApi(app, cookieStore)
    val auth = AuthRepository(api, cookieStore)
    val videoRepo = VideoRepository(api)
    val dlna = DlnaController(app)
    val relay = RelayManager()
    val cast = CastSessionController(api, auth, videoRepo, dlna, relay, settings)
    val overlay = OverlayController(app, cast, settings)
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        graph.overlay.content = { OverlayRoot(graph) }
        graph.overlay.miniContent = { MiniBarOverlay(graph) }
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(CHANNEL_ID, "投屏控制", NotificationManager.IMPORTANCE_LOW)
            ch.description = "投屏会话与播放控制"
            nm.createNotificationChannel(ch)
        }
    }

    companion object {
        lateinit var graph: AppGraph
        const val CHANNEL_ID = "bilicast_cast"
    }
}
