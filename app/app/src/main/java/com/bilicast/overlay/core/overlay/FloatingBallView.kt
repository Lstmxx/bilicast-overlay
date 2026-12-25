package com.bilicast.overlay.core.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.bilicast.overlay.core.cast.BallState

class FloatingBallView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(226, 13, 18, 19) }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.parseColor("#2DD4BF")
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2F5F5")
        style = Paint.Style.STROKE
        strokeWidth = 1.75f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F2F5F5") }
    private val accentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2DD4BF")
        style = Paint.Style.STROKE
        strokeWidth = 1.75f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val accentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2DD4BF") }
    private val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0D1213") }
    private val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F2B33D") }
    private val warnText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A1200")
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private var state: BallState = BallState.Idle

    fun setBallState(s: BallState) {
        if (state != s) {
            state = s
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 2f - 2f * density
        canvas.drawCircle(cx, cy, r, bgPaint)
        if (state == BallState.Casting) {
            canvas.drawCircle(cx, cy, r, ringPaint)
        }
        val casting = state == BallState.Casting
        val stroke = if (casting) accentStrokePaint else iconPaint
        val fill = if (casting) accentFillPaint else iconFillPaint
        if (state == BallState.Loading) {
            val rect = RectF(cx - r * 0.42f, cy - r * 0.42f, cx + r * 0.42f, cy + r * 0.42f)
            canvas.drawArc(rect, -90f, 240f, false, ringPaint)
        } else {
            // cast icon: screen + bottom-left dot & arcs
            val left = cx - r * 0.50f
            val top = cy - r * 0.46f
            val sw = r * 0.86f
            val sh = r * 0.64f
            val rect = RectF(left, top, left + sw, top + sh)
            canvas.drawRoundRect(rect, r * 0.14f, r * 0.14f, stroke)
            val dotX = left + r * 0.04f
            val dotY = top + sh - r * 0.02f
            canvas.drawCircle(dotX, dotY, r * 0.075f, fill)
            val arc1 = RectF(dotX - r * 0.30f, dotY - r * 0.30f, dotX + r * 0.30f, dotY + r * 0.30f)
            canvas.drawArc(arc1, 270f, 90f, false, stroke)
            val arc2 = RectF(dotX - r * 0.52f, dotY - r * 0.52f, dotX + r * 0.52f, dotY + r * 0.52f)
            canvas.drawArc(arc2, 270f, 90f, false, stroke)
            if (casting) {
                // 10dp corner dot with 2dp dark ring
                val bx = cx + r * 0.62f
                val by = cy - r * 0.62f
                canvas.drawCircle(bx, by, 7.2f * density, badgeBg)
                canvas.drawCircle(bx, by, 5f * density, accentFillPaint)
            }
            if (state == BallState.Error) {
                val bx = cx + r * 0.62f
                val by = cy - r * 0.62f
                canvas.drawCircle(bx, by, 8.4f * density, badgeBg)
                canvas.drawCircle(bx, by, 6.6f * density, warnPaint)
                warnText.textSize = 9.5f * density
                val baseline = by - (warnText.descent() + warnText.ascent()) / 2f
                canvas.drawText("!", bx, baseline, warnText)
            }
        }
    }
}
