package com.bilicast.overlay.core.cast

import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.util.Logx
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class DlnaSoapClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private val xmlType = "text/xml; charset=\"utf-8\"".toMediaType()

    private fun call(controlUrl: String, serviceType: String, action: String, args: String): String {
        val envelope = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/" xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
<s:Body><u:$action xmlns:u="$serviceType">$args</u:$action></s:Body></s:Envelope>"""
        val req = Request.Builder()
            .url(controlUrl)
            .header("User-Agent", BiliApi.UA)
            .header("SOAPACTION", "\"$serviceType#$action\"")
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .post(envelope.toRequestBody(xmlType))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                Logx.e("DLNA", "$action HTTP ${resp.code}: ${body.take(160)}")
                throw IllegalStateException("DLNA $action HTTP ${resp.code}")
            }
            return body
        }
    }

    private fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    fun setAvTransportUri(controlUrl: String, uri: String, title: String, mime: String): Boolean {
        val didl = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${esc(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:$mime:*">${esc(uri)}</res></item></DIDL-Lite>"""
        val args = "<InstanceID>0</InstanceID><CurrentURI>${esc(uri)}</CurrentURI><CurrentURIMetaData>${esc(didl)}</CurrentURIMetaData>"
        call(controlUrl, AVT, "SetAVTransportURI", args)
        return true
    }

    fun play(controlUrl: String): Boolean {
        call(controlUrl, AVT, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
        return true
    }

    fun pause(controlUrl: String): Boolean {
        call(controlUrl, AVT, "Pause", "<InstanceID>0</InstanceID>")
        return true
    }

    fun stop(controlUrl: String): Boolean {
        call(controlUrl, AVT, "Stop", "<InstanceID>0</InstanceID>")
        return true
    }

    fun seek(controlUrl: String, targetHms: String): Boolean {
        call(controlUrl, AVT, "Seek", "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$targetHms</Target>")
        return true
    }

    fun transportState(controlUrl: String): String {
        val resp = call(controlUrl, AVT, "GetTransportInfo", "<InstanceID>0</InstanceID>")
        return tag(resp, "CurrentTransportState") ?: ""
    }

    fun positionInfo(controlUrl: String): Triple<Long, Long, String> {
        val resp = call(controlUrl, AVT, "GetPositionInfo", "<InstanceID>0</InstanceID>")
        val rel = tag(resp, "RelTime") ?: "00:00:00"
        val dur = tag(resp, "TrackDuration") ?: "00:00:00"
        val state = tag(resp, "TransportState") ?: ""
        return Triple(com.bilicast.overlay.util.TimeFormat.parseDlnaTime(rel), com.bilicast.overlay.util.TimeFormat.parseDlnaTime(dur), state)
    }

    fun getVolume(controlUrl: String): Int {
        val resp = call(controlUrl, RC, "GetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel>")
        return tag(resp, "CurrentVolume")?.toIntOrNull() ?: 50
    }

    fun setVolume(controlUrl: String, volume: Int): Boolean {
        call(controlUrl, RC, "SetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>${volume.coerceIn(0, 100)}</DesiredVolume>")
        return true
    }

    fun getMute(controlUrl: String): Boolean {
        val resp = call(controlUrl, RC, "GetMute", "<InstanceID>0</InstanceID><Channel>Master</Channel>")
        return tag(resp, "CurrentMute") == "1" || tag(resp, "CurrentMute").equals("true", true)
    }

    fun setMute(controlUrl: String, muted: Boolean): Boolean {
        call(controlUrl, RC, "SetMute", "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>${if (muted) 1 else 0}</DesiredMute>")
        return true
    }

    private fun tag(xml: String, name: String): String? {
        val m = Regex("<(?:[A-Za-z0-9]+:)?$name[^>]*>([\\s\\S]*?)</(?:[A-Za-z0-9]+:)?$name>").find(xml) ?: return null
        return m.groupValues[1].trim()
    }

    companion object {
        const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"
        const val RC = "urn:schemas-upnp-org:service:RenderingControl:1"
    }
}
