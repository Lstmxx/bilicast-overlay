package com.bilicast.overlay.core.remux

import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.util.Logx
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ByteRangeSource {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val preferred = ConcurrentHashMap<String, String>()

    private val cache = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 12
    }

    @Synchronized
    fun fetch(urls: List<String>, start: Long, end: Long): ByteArray {
        val key = "${urls.firstOrNull()?.take(80)}:$start-$end"
        cache[key]?.let { return it }
        val groupKey = urls.joinToString("|").hashCode().toString()
        val pref = preferred[groupKey]
        val ordered = ArrayList<String>()
        if (pref != null && urls.contains(pref)) ordered.add(pref)
        for (u in urls) if (!ordered.contains(u)) ordered.add(u)
        var lastErr: Exception? = null
        for (url in ordered) {
            try {
                val bytes = fetchOne(url, start, end)
                cache[key] = bytes
                preferred[groupKey] = url
                return bytes
            } catch (e: Exception) {
                lastErr = e
                Logx.e("ByteRange", "fetch fail ${url.take(60)} [$start-$end]", e)
            }
        }
        throw IOException("all urls failed", lastErr)
    }

    private fun fetchOne(url: String, start: Long, end: Long): ByteArray {
        val req = Request.Builder().url(url)
            .header("User-Agent", BiliApi.UA)
            .header("Referer", "https://www.bilibili.com/")
            .header("Range", "bytes=$start-$end")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("empty body")
            val bytes = body.bytes()
            val expected = (end - start + 1).toInt()
            if (resp.code == 206) {
                if (bytes.size > expected) return bytes.copyOf(expected)
                return bytes
            }
            if (start == 0L && bytes.size >= expected) return bytes.copyOf(expected)
            throw IOException("range not supported code=${resp.code}")
        }
    }

    fun http(): OkHttpClient = client
}
