package com.bilicast.overlay.core.cast

import android.content.Context
import android.net.wifi.WifiManager
import com.bilicast.overlay.util.Logx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

class SsdpDiscovery(private val context: Context) {
    suspend fun discover(timeoutMs: Long = 3000L): List<String> = withContext(Dispatchers.IO) {
        val found = LinkedHashSet<String>()
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("bilicast-ssdp")?.apply { setReferenceCounted(false) }
        try {
            lock?.acquire()
            val socket = DatagramSocket()
            socket.soTimeout = 500
            val msg = buildString {
                append("M-SEARCH * HTTP/1.1\r\n")
                append("HOST: 239.255.255.250:1900\r\n")
                append("MAN: \"ssdp:discover\"\r\n")
                append("MX: 2\r\n")
                append("ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n")
                append("\r\n")
            }
            val data = msg.toByteArray()
            val addr = InetAddress.getByName("239.255.255.250")
            val deadline = System.currentTimeMillis() + timeoutMs
            var attempts = 0
            while (System.currentTimeMillis() < deadline) {
                if (attempts < 3) {
                    try {
                        socket.send(DatagramPacket(data, data.size, addr, 1900))
                        attempts++
                    } catch (e: Exception) {
                        Logx.e("SSDP", "send fail", e)
                    }
                }
                try {
                    val buf = ByteArray(2048)
                    val pkt = DatagramPacket(buf, buf.size)
                    socket.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val loc = text.lineSequence().firstOrNull { it.trim().lowercase().startsWith("location:") }
                        ?.substringAfter(":")?.trim()
                    if (!loc.isNullOrBlank()) found.add(loc)
                } catch (_: SocketTimeoutException) {
                } catch (e: Exception) {
                    Logx.e("SSDP", "recv fail", e)
                }
            }
            socket.close()
        } catch (e: Exception) {
            Logx.e("SSDP", "discover failed", e)
        } finally {
            try { lock?.release() } catch (_: Exception) {}
        }
        Logx.i("SSDP", "found ${found.size} locations")
        found.toList()
    }

    fun manualLocation(hostPort: String): String? {
        val input = hostPort.trim()
        if (input.isEmpty()) return null
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return if (input.endsWith(".xml")) input else input.trimEnd('/') + "/description.xml"
        }
        if (input.contains(":")) return "http://$input/description.xml"
        for (port in listOf(1400, 49152, 8060, 8080)) {
            val url = "http://$input:$port/description.xml"
            try {
                val conn = URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 800
                conn.readTimeout = 800
                if (conn.responseCode == 200) return url
            } catch (_: Exception) {
            }
        }
        return "http://$input:1400/description.xml"
    }
}
