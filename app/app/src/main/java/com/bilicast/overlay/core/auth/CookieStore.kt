package com.bilicast.overlay.core.auth

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Persistent cookie store for *.bilibili.com, encrypted at rest via [SecureStore]. */
class CookieJarStore(context: Context) : CookieJar {
    private val secure = SecureStore(context)
    private val cookies = LinkedHashMap<String, String>() // name -> value
    private val domain = ".bilibili.com"

    init {
        load()
    }

    @Synchronized
    private fun load() {
        val raw = secure.get("cookie_map") ?: return
        for (part in raw.split("\u001F")) {
            val idx = part.indexOf('=')
            if (idx > 0) cookies[part.substring(0, idx)] = part.substring(idx + 1)
        }
        // repair SESSDATA that was decoded (comma) by older versions
        cookies["SESSDATA"]?.let { v -> if (v.contains(',')) cookies["SESSDATA"] = v.replace(",", "%2C") }
    }

    @Synchronized
    private fun persist() {
        val raw = cookies.entries.joinToString("\u001F") { "${it.key}=${it.value}" }
        secure.put("cookie_map", raw)
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookieList: List<Cookie>) {
        if (!url.host.endsWith("bilibili.com")) return
        var changed = false
        for (c in cookieList) {
            if (c.expiresAt < System.currentTimeMillis()) {
                cookies.remove(c.name)
            } else {
                cookies[c.name] = c.value
            }
            changed = true
        }
        if (changed) persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!url.host.endsWith("bilibili.com")) return emptyList()
        val now = System.currentTimeMillis()
        return cookies.mapNotNull { (k, v) ->
            try {
                Cookie.Builder().name(k).value(v).domain(domain).path("/").expiresAt(now + 30L * 24 * 3600 * 1000).build()
            } catch (_: Exception) {
                null
            }
        }
    }

    @Synchronized
    fun header(): String = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    @Synchronized
    fun hasSessdata(): Boolean = !cookies["SESSDATA"].isNullOrBlank()

    @Synchronized
    fun saveRawCookieString(raw: String) {
        var any = false
        for (part in raw.split(";")) {
            val p = part.trim()
            val idx = p.indexOf('=')
            if (idx <= 0) continue
            val k = p.substring(0, idx).trim()
            val v = p.substring(idx + 1).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                cookies[k] = v
                any = true
            }
        }
        if (any) persist()
    }

    @Synchronized
    fun saveFromQuery(url: String) {
        try {
            // keep raw percent-encoding (e.g. SESSDATA contains %2C); only fill keys missing from Set-Cookie
            val query = url.substringAfter('?', "")
            for (pair in query.split("&")) {
                val idx = pair.indexOf('=')
                if (idx <= 0) continue
                val k = pair.substring(0, idx)
                val v = pair.substring(idx + 1)
                if (k in listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5") && v.isNotEmpty() && cookies[k].isNullOrBlank()) {
                    cookies[k] = v
                }
            }
            persist()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun clear() {
        cookies.clear()
        persist()
    }
}
