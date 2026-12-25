package com.bilicast.overlay.core.net

import java.net.URLEncoder
import java.security.MessageDigest

object WbiSigner {
    private val MIXIN_KEY_ENC_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    )

    fun extractKey(url: String): String {
        val file = url.substringAfterLast('/').substringBefore('.')
        return file
    }

    fun mixinKey(imgKey: String, subKey: String): String {
        val raw = imgKey + subKey
        val sb = StringBuilder()
        for (idx in MIXIN_KEY_ENC_TAB) {
            if (idx < raw.length) sb.append(raw[idx])
        }
        return sb.toString().take(32)
    }

    private fun encode(v: String): String =
        URLEncoder.encode(v, "UTF-8").replace("+", "%20").replace("%21", "!").replace("%27", "'")
            .replace("%28", "(").replace("%29", ")").replace("%2A", "*")

    /** Returns query string with wts & w_rid appended (already encoded). */
    fun sign(params: Map<String, String>, imgKey: String, subKey: String, nowSec: Long = System.currentTimeMillis() / 1000L): String {
        val all = LinkedHashMap<String, String>()
        all.putAll(params)
        all["wts"] = nowSec.toString()
        val sorted = all.entries.sortedBy { it.key }
        val query = sorted.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        val wRid = md5(query + mixinKey(imgKey, subKey))
        return "$query&w_rid=$wRid"
    }

    private fun md5(s: String): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
