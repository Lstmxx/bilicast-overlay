package com.bilicast.overlay.util

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

object Logx {
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun i(tag: String, msg: String) {
        val line = "${fmt.format(Date())} I/$tag: ${redact(msg)}"
        lines.addLast(line)
        while (lines.size > 240) lines.removeFirst()
        runCatching { android.util.Log.i("BiliCast", "$tag: ${redact(msg)}") }
    }

    @Synchronized
    fun e(tag: String, msg: String, t: Throwable? = null) {
        val line = "${fmt.format(Date())} E/$tag: ${redact(msg)}${t?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: ""}"
        lines.addLast(line)
        while (lines.size > 240) lines.removeFirst()
        runCatching { android.util.Log.e("BiliCast", "$tag: ${redact(msg)}", t) }
    }

    @Synchronized
    fun snapshot(): String = lines.joinToString("\n")

    fun redact(s: String): String {
        var out = s
        out = Regex("(SESSDATA|bili_jct|DedeUserID|DedeUserID__ckMd5|refresh_token|access_key)=([^&;\\s]+)").replace(out, "$1=***")
        out = Regex("(upsig|uparams|sign|deadline|oi)=([^&\\s]+)").replace(out, "$1=***")
        return out
    }
}
