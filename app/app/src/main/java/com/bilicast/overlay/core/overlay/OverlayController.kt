package com.bilicast.overlay.core.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bilicast.overlay.core.cast.CastSessionController
import com.bilicast.overlay.core.cast.CastState
import com.bilicast.overlay.core.cast.PanelMode
import com.bilicast.overlay.data.SettingsStore
import com.bilicast.overlay.util.Logx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class OverlayOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = store
    private val controller = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun onCreate() {
        controller.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() { registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
    fun onResume() { registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

class OverlayController(
    private val context: Context,
    private val cast: CastSessionController,
    private val settings: SettingsStore
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private val monitor = ForegroundAppMonitor(context)
    private var scope: CoroutineScope? = null

    private var ballView: FloatingBallView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var ballAttached = false

    private var panelView: ComposeView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelOwner: OverlayOwner? = null
    private var lastFlags = -1
    private var lastDim = -1f

    private var miniView: ComposeView? = null
    private var miniParams: WindowManager.LayoutParams? = null
    private var miniOwner: OverlayOwner? = null

    var content: (@Composable () -> Unit)? = null
    var miniContent: (@Composable () -> Unit)? = null

    fun start() {
        if (scope != null) return
        Logx.i("Overlay", "start")
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        ensureBall()
        s.launch {
            cast.ui.collectLatest { st ->
                ballView?.setBallState(st.ballState)
                updatePanel(st.panelMode)
            }
        }
        s.launch {
            while (isActive) {
                delay(500)
                val mode = cast.ui.value.panelMode
                val panelOpen = mode == PanelMode.Resolve || mode == PanelMode.Progress || mode == PanelMode.Control
                val show = !panelOpen && (settings.alwaysShowBall || monitor.isBiliForeground())
                setBallVisible(show)
            }
        }
    }

    private fun screenWidth(): Int {
        return if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.width() else context.resources.displayMetrics.widthPixels
    }

    private fun screenHeight(): Int {
        return if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.height() else context.resources.displayMetrics.heightPixels
    }

    private fun ensureBall() {
        if (ballView != null) return
        val size = (56 * density).toInt()
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.ballOnLeft) 0 else screenWidth() - size
            y = (screenHeight() * settings.ballYPercent).toInt().coerceIn(0, (screenHeight() - size).coerceAtLeast(0))
        }
        val v = FloatingBallView(context).apply {
            alpha = settings.ballOpacity
            setBallState(cast.ui.value.ballState)
        }
        v.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false
            private val slop = 8 * density

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; downY = event.rawY
                        startX = lp.x; startY = lp.y; moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > slop || abs(dy) > slop) moved = true
                        if (moved) {
                            lp.x = (startX + dx.toInt()).coerceIn(0, (screenWidth() - size).coerceAtLeast(0))
                            lp.y = (startY + dy.toInt()).coerceIn(0, (screenHeight() - size).coerceAtLeast(0))
                            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!moved) {
                            onBallTap()
                        } else {
                            val left = lp.x + size / 2 < screenWidth() / 2
                            lp.x = if (left) 0 else (screenWidth() - size).coerceAtLeast(0)
                            settings.ballOnLeft = left
                            settings.ballYPercent = (lp.y.toFloat() / screenHeight().coerceAtLeast(1)).coerceIn(0.1f, 0.9f)
                            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                        }
                        return true
                    }
                }
                return false
            }
        })
        try {
            wm.addView(v, lp)
            ballView = v
            ballParams = lp
            ballAttached = true
        } catch (e: Exception) {
            Logx.e("Overlay", "add ball failed", e)
        }
    }

    private fun setBallVisible(show: Boolean) {
        val v = ballView ?: return
        val lp = ballParams ?: return
        if (show && !ballAttached) {
            try { wm.addView(v, lp); ballAttached = true } catch (_: Exception) {}
        } else if (!show && ballAttached) {
            try { wm.removeView(v); ballAttached = false } catch (_: Exception) {}
        }
    }

    private fun onBallTap() {
        val st = cast.ui.value
        Logx.i("Overlay", "ball tap state=${st.state} panel=${st.panelMode}")
        if (st.state != CastState.Idle) {
            if (st.panelMode == PanelMode.Control) cast.closePanel() else cast.openControlPanel()
            return
        }
        if (st.panelMode != PanelMode.None) {
            cast.closePanel()
            return
        }
        cast.openResolvePanel()
        try {
            val intent = Intent(context, ClipboardBridgeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            context.startActivity(intent)
        } catch (e: Exception) {
            Logx.e("Overlay", "start bridge failed", e)
        }
    }

    private fun makeComposeView(owner: OverlayOwner, c: @Composable () -> Unit, onBack: (() -> Boolean)?): ComposeView {
        return ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { c() }
            if (onBack != null) {
                setOnKeyListener { _, keyCode, event ->
                    if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) onBack() else false
                }
            }
        }
    }

    private fun ensurePanel() {
        if (panelView != null) return
        val c = content ?: return
        val owner = OverlayOwner().also { it.onCreate(); it.onStart(); it.onResume() }
        val cv = makeComposeView(owner, c) {
            cast.closePanel()
            true
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            dimAmount = 0.62f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        try {
            wm.addView(cv, lp)
            panelView = cv
            panelParams = lp
            panelOwner = owner
            lastFlags = lp.flags
            lastDim = lp.dimAmount
        } catch (e: Exception) {
            Logx.e("Overlay", "add panel failed", e)
            owner.onDestroy()
        }
    }

    private fun detachPanel() {
        panelView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panelOwner?.onDestroy()
        panelOwner = null
        panelView = null
        panelParams = null
        lastFlags = -1
        lastDim = -1f
    }

    private fun ensureMini() {
        if (miniView != null) return
        val c = miniContent ?: return
        val owner = OverlayOwner().also { it.onCreate(); it.onStart(); it.onResume() }
        val cv = makeComposeView(owner, c, null)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        try {
            wm.addView(cv, lp)
            miniView = cv
            miniParams = lp
            miniOwner = owner
        } catch (e: Exception) {
            Logx.e("Overlay", "add mini failed", e)
            owner.onDestroy()
        }
    }

    private fun detachMini() {
        miniView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        miniOwner?.onDestroy()
        miniOwner = null
        miniView = null
        miniParams = null
    }

    private fun updatePanel(mode: PanelMode) {
        if (mode == PanelMode.Mini) {
            detachPanel()
            ensureMini()
            return
        }
        detachMini()
        if (mode == PanelMode.None) {
            detachPanel()
            return
        }
        ensurePanel()
        val v = panelView ?: return
        val lp = panelParams ?: return
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_DIM_BEHIND
        val dim = 0.62f
        if (flags != lastFlags || dim != lastDim) {
            lp.flags = flags
            lp.dimAmount = dim
            try { wm.updateViewLayout(v, lp) } catch (e: Exception) { Logx.e("Overlay", "update panel failed", e) }
            lastFlags = flags
            lastDim = dim
        }
    }

    fun refreshStyle() {
        ballView?.alpha = settings.ballOpacity
    }

    fun stop() {
        scope?.cancel()
        scope = null
        try { ballView?.let { if (ballAttached) wm.removeView(it) } } catch (_: Exception) {}
        ballAttached = false
        detachPanel()
        detachMini()
    }
}
