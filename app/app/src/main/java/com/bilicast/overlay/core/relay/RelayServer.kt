package com.bilicast.overlay.core.relay

import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.core.remux.ByteRangeSource
import com.bilicast.overlay.util.Logx
import fi.iki.elonen.NanoHTTPD
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class RelayServer : NanoHTTPD("0.0.0.0", 8766) {
    private val sessions = ConcurrentHashMap<String, RelaySession>()
    private val proxyClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun register(session: RelaySession) {
        sessions[session.token] = session
    }

    fun unregister(token: String) {
        sessions.remove(token)?.clear()
    }

    val port: Int get() = listeningPort

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "not found")
        Logx.i("RelayServer", "${session.method} $uri ua=${session.headers["user-agent"] ?: ""}")
        val parts = uri.trim('/').split('/')
        if (parts.size < 3 || parts[0] != "s") return notFound()
        val token = parts[1]
        val s = sessions[token] ?: return notFound()

        return when {
            parts[2] == "index.m3u8" -> {
                if (s.isProgressive) {
                    newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", s.playlist())
                } else {
                    try {
                        if (s.videoSegs.isEmpty()) s.prepare()
                        val body = s.playlist()
                        newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", body)
                    } catch (e: Exception) {
                        Logx.e("RelayServer", "playlist error", e)
                        newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "error: ${e.message}")
                    }
                }
            }
            parts[2] == "seg" && parts.size >= 4 && parts[3].endsWith(".ts") -> {
                val idx = parts[3].removeSuffix(".ts").toIntOrNull() ?: return notFound()
                try {
                    val bytes = s.segment(idx)
                    val resp = newFixedLengthResponse(Response.Status.OK, "video/mp2t", ByteArrayInputStream(bytes), bytes.size.toLong())
                    resp.addHeader("Cache-Control", "no-store")
                    resp
                } catch (e: Exception) {
                    Logx.e("RelayServer", "segment $idx error", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "error: ${e.message}")
                }
            }
            parts[2] == "video.mp4" -> {
                val url = s.progressiveUrl
                if (url.isNullOrBlank()) return notFound()
                proxyProgressive(session, url)
            }
            parts[2] == "probe" -> newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "ok")
            else -> notFound()
        }
    }

    private fun notFound(): Response = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "not found")

    private fun proxyProgressive(session: IHTTPSession, url: String): Response {
        return try {
            val reqBuilder = Request.Builder().url(url)
                .header("User-Agent", BiliApi.UA)
                .header("Referer", "https://www.bilibili.com/")
            session.headers["range"]?.let { reqBuilder.header("Range", it) }
            val upstream = proxyClient.newCall(reqBuilder.build()).execute()
            val body = upstream.body ?: return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "empty")
            val status = if (upstream.code == 206) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val resp = newFixedLengthResponse(status, "video/mp4", body.byteStream(), body.contentLength())
            resp.addHeader("Accept-Ranges", "bytes")
            upstream.header("Content-Range")?.let { resp.addHeader("Content-Range", it) }
            resp
        } catch (e: Exception) {
            Logx.e("RelayServer", "proxy error", e)
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "proxy error")
        }
    }
}

class RelayManager {
    val source = ByteRangeSource()
    private val server = RelayServer()
    @Volatile private var started = false

    fun ensureStarted() {
        if (!started) {
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            started = true
        }
    }

    fun create(bundle: com.bilicast.overlay.core.media.StreamBundle): RelaySession {
        ensureStarted()
        val token = java.util.UUID.randomUUID().toString().replace("-", "").take(24)
        val session = RelaySession(token, bundle, source)
        server.register(session)
        return session
    }

    fun remove(session: RelaySession) {
        server.unregister(session.token)
    }

    val port: Int get() = server.port
}
