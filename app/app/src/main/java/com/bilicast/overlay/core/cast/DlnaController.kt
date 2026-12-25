package com.bilicast.overlay.core.cast

import android.content.Context
import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.util.Logx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class DlnaController(context: Context) {
    private val discovery = SsdpDiscovery(context)
    private val soap = DlnaSoapClient()
    private val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()

    suspend fun discover(): List<CastDevice> = withContext(Dispatchers.IO) {
        val locations = discovery.discover()
        val out = ArrayList<CastDevice>()
        for (loc in locations) {
            fetchDevice(loc)?.let { out.add(it) }
        }
        out
    }

    suspend fun fetchDevice(location: String): CastDevice? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(location).header("User-Agent", BiliApi.UA).build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val xml = resp.body?.string() ?: return@withContext null
                DlnaDeviceParser.parse(location, xml)
            }
        } catch (e: Exception) {
            Logx.e("DLNA", "fetch device failed: $location", e)
            null
        }
    }

    suspend fun manual(hostPort: String): CastDevice? = withContext(Dispatchers.IO) {
        val loc = discovery.manualLocation(hostPort) ?: return@withContext null
        fetchDevice(loc)
    }

    suspend fun setUri(device: CastDevice, url: String, title: String, mime: String): Boolean = withContext(Dispatchers.IO) {
        soap.setAvTransportUri(device.controlUrl, url, title, mime)
    }

    suspend fun play(device: CastDevice): Boolean = withContext(Dispatchers.IO) { soap.play(device.controlUrl) }
    suspend fun pause(device: CastDevice): Boolean = withContext(Dispatchers.IO) { soap.pause(device.controlUrl) }
    suspend fun stop(device: CastDevice): Boolean = withContext(Dispatchers.IO) { soap.stop(device.controlUrl) }
    suspend fun seek(device: CastDevice, targetHms: String): Boolean = withContext(Dispatchers.IO) { soap.seek(device.controlUrl, targetHms) }
    suspend fun transportState(device: CastDevice): String = withContext(Dispatchers.IO) { soap.transportState(device.controlUrl) }
    suspend fun positionInfo(device: CastDevice): Triple<Long, Long, String> = withContext(Dispatchers.IO) { soap.positionInfo(device.controlUrl) }
    suspend fun getVolume(device: CastDevice): Int = withContext(Dispatchers.IO) {
        if (device.renderingControlUrl.isEmpty()) 50 else soap.getVolume(device.renderingControlUrl)
    }
    suspend fun setVolume(device: CastDevice, volume: Int): Boolean = withContext(Dispatchers.IO) {
        if (device.renderingControlUrl.isEmpty()) false else soap.setVolume(device.renderingControlUrl, volume)
    }
    suspend fun setMute(device: CastDevice, muted: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (device.renderingControlUrl.isEmpty()) false else soap.setMute(device.renderingControlUrl, muted)
    }
}
