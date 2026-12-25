package com.bilicast.overlay.core.overlay

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.bilicast.overlay.App
import com.bilicast.overlay.util.Logx

/** Transparent bridge activity: brings app to foreground briefly so it can read clipboard (Android 10+ restriction). */
class ClipboardBridgeActivity : Activity() {
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        if (done) return
        done = true
        val text = try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
        } catch (e: Exception) {
            Logx.e("Clipboard", "read failed", e)
            null
        }
        Logx.i("Clipboard", "bridge read: ${text?.take(80) ?: "null"}")
        App.graph.cast.resolveFromText(text)
        Handler(Looper.getMainLooper()).postDelayed({
            finish()
            overridePendingTransition(0, 0)
        }, 260)
    }
}
