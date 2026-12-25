package com.bilicast.overlay.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class BcIconType {
    Play, Pause, Rewind10, Forward10, Volume, VolumeMute, Minimize, Stop, Cast,
    Gear, Shield, Bell, Battery, Usage, Info, Warn, Error, Check, Close, ChevronLeft, Lock, Refresh
}

@Composable
fun BcIcon(
    type: BcIconType,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.085f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun text10(center: Offset) {
            val p = Paint().apply {
                isAntiAlias = true
                color = tint.toArgb()
                textSize = w * 0.30f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            val baseline = center.y + p.textSize * 0.36f
            drawContext.canvas.nativeCanvas.drawText("10", center.x, baseline, p)
        }

        when (type) {
            BcIconType.Play -> {
                val p = Path().apply {
                    moveTo(w * 0.32f, h * 0.20f)
                    lineTo(w * 0.82f, h * 0.50f)
                    lineTo(w * 0.32f, h * 0.80f)
                    close()
                }
                drawPath(p, tint)
            }
            BcIconType.Pause -> {
                drawRoundRect(tint, Offset(w * 0.27f, h * 0.20f), Size(w * 0.16f, h * 0.60f), CornerRadius(w * 0.05f))
                drawRoundRect(tint, Offset(w * 0.57f, h * 0.20f), Size(w * 0.16f, h * 0.60f), CornerRadius(w * 0.05f))
            }
            BcIconType.Rewind10, BcIconType.Forward10 -> {
                val dir = if (type == BcIconType.Rewind10) -1f else 1f
                // circular arrow arc (270 degrees) with arrow head
                val pad = w * 0.16f
                val arcSize = Size(w - pad * 2, h - pad * 2)
                val start = if (dir < 0) -60f else -120f
                drawArc(tint, start, 260f, false, Offset(pad, pad), arcSize, style = stroke)
                // arrow head at arc end
                val cx = w / 2f
                val cy = h / 2f
                val r = (w - pad * 2) / 2f
                val ang = Math.toRadians((if (dir < 0) 200.0 else -20.0))
                val ex = cx + r * Math.cos(ang).toFloat()
                val ey = cy + r * Math.sin(ang).toFloat()
                val head = Path().apply {
                    moveTo(ex, ey - w * 0.11f)
                    lineTo(ex + (if (dir < 0) w * 0.12f else -w * 0.12f), ey + w * 0.01f)
                    lineTo(ex, ey + w * 0.13f)
                }
                drawPath(head, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                text10(Offset(cx, cy))
            }
            BcIconType.Volume, BcIconType.VolumeMute -> {
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.40f)
                    lineTo(w * 0.30f, h * 0.40f)
                    lineTo(w * 0.50f, h * 0.22f)
                    lineTo(w * 0.50f, h * 0.78f)
                    lineTo(w * 0.30f, h * 0.60f)
                    lineTo(w * 0.12f, h * 0.60f)
                    close()
                }
                drawPath(p, tint)
                if (type == BcIconType.Volume) {
                    drawArc(tint, -45f, 90f, false, Offset(w * 0.40f, h * 0.30f), Size(w * 0.34f, h * 0.40f), style = stroke)
                    drawArc(tint, -45f, 90f, false, Offset(w * 0.34f, h * 0.20f), Size(w * 0.56f, h * 0.60f), style = stroke)
                } else {
                    drawLine(tint, Offset(w * 0.66f, h * 0.38f), Offset(w * 0.88f, h * 0.62f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.88f, h * 0.38f), Offset(w * 0.66f, h * 0.62f), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
            BcIconType.Minimize -> {
                drawRoundRect(tint, Offset(w * 0.18f, h * 0.20f), Size(w * 0.64f, h * 0.54f), CornerRadius(w * 0.10f), style = stroke)
                drawLine(tint, Offset(w * 0.30f, h * 0.66f), Offset(w * 0.70f, h * 0.66f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            BcIconType.Stop -> {
                drawRoundRect(tint, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), CornerRadius(w * 0.08f))
            }
            BcIconType.Cast -> {
                // screen
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.20f), Size(w * 0.72f, h * 0.56f), CornerRadius(w * 0.10f), style = stroke)
                // cast dot + arcs bottom-left
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.24f, h * 0.68f))
                drawArc(tint, 270f, 90f, false, Offset(w * 0.24f - w * 0.14f, h * 0.68f - w * 0.14f), Size(w * 0.28f, w * 0.28f), style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round))
                drawArc(tint, 270f, 90f, false, Offset(w * 0.24f - w * 0.24f, h * 0.68f - w * 0.24f), Size(w * 0.48f, w * 0.48f), style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round))
            }
            BcIconType.Gear -> {
                drawCircle(tint, radius = w * 0.20f, center = Offset(w / 2, h / 2), style = stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val r1 = w * 0.30f
                    val r2 = w * 0.42f
                    val cx = w / 2f
                    val cy = h / 2f
                    drawLine(
                        tint,
                        Offset(cx + r1 * Math.cos(a).toFloat(), cy + r1 * Math.sin(a).toFloat()),
                        Offset(cx + r2 * Math.cos(a).toFloat(), cy + r2 * Math.sin(a).toFloat()),
                        strokeWidth = sw * 1.15f, cap = StrokeCap.Round
                    )
                }
            }
            BcIconType.Shield -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.12f)
                    lineTo(w * 0.82f, h * 0.24f)
                    lineTo(w * 0.82f, h * 0.50f)
                    quadraticTo(w * 0.80f, h * 0.74f, w * 0.5f, h * 0.88f)
                    quadraticTo(w * 0.20f, h * 0.74f, w * 0.18f, h * 0.50f)
                    lineTo(w * 0.18f, h * 0.24f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.46f, h * 0.60f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.46f, h * 0.60f), Offset(w * 0.66f, h * 0.40f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            BcIconType.Bell -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.46f)
                    quadraticTo(w * 0.24f, h * 0.18f, w * 0.5f, h * 0.18f)
                    quadraticTo(w * 0.76f, h * 0.18f, w * 0.76f, h * 0.46f)
                    lineTo(w * 0.76f, h * 0.68f)
                    lineTo(w * 0.84f, h * 0.76f)
                    lineTo(w * 0.16f, h * 0.76f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawArc(tint, 0f, 180f, false, Offset(w * 0.38f, h * 0.72f), Size(w * 0.24f, h * 0.16f), style = stroke)
            }
            BcIconType.Battery -> {
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.30f), Size(w * 0.62f, h * 0.40f), CornerRadius(w * 0.07f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.79f, h * 0.42f), Size(w * 0.07f, h * 0.16f), CornerRadius(w * 0.02f))
                drawRoundRect(tint, Offset(w * 0.22f, h * 0.38f), Size(w * 0.28f, h * 0.24f), CornerRadius(w * 0.03f))
            }
            BcIconType.Usage -> {
                drawRoundRect(tint, Offset(w * 0.18f, h * 0.52f), Size(w * 0.14f, h * 0.30f), CornerRadius(w * 0.04f))
                drawRoundRect(tint, Offset(w * 0.43f, h * 0.32f), Size(w * 0.14f, h * 0.50f), CornerRadius(w * 0.04f))
                drawRoundRect(tint, Offset(w * 0.68f, h * 0.18f), Size(w * 0.14f, h * 0.64f), CornerRadius(w * 0.04f))
            }
            BcIconType.Info -> {
                drawCircle(tint, radius = w * 0.40f, center = Offset(w / 2, h / 2), style = stroke)
                drawCircle(tint, radius = w * 0.055f, center = Offset(w / 2, h * 0.32f))
                drawLine(tint, Offset(w / 2, h * 0.46f), Offset(w / 2, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            BcIconType.Warn -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.90f, h * 0.82f)
                    lineTo(w * 0.10f, h * 0.82f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.38f), Offset(w * 0.5f, h * 0.58f), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.5f, h * 0.70f))
            }
            BcIconType.Error -> {
                drawCircle(tint, radius = w * 0.42f, center = Offset(w / 2, h / 2))
                val cut = Color.White
                drawLine(cut, Offset(w * 0.36f, h * 0.36f), Offset(w * 0.64f, h * 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(cut, Offset(w * 0.64f, h * 0.36f), Offset(w * 0.36f, h * 0.64f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            BcIconType.Check -> {
                drawLine(tint, Offset(w * 0.20f, h * 0.52f), Offset(w * 0.42f, h * 0.74f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.74f), Offset(w * 0.82f, h * 0.28f), strokeWidth = sw * 1.2f, cap = StrokeCap.Round)
            }
            BcIconType.Close -> {
                drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), strokeWidth = sw * 1.1f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), strokeWidth = sw * 1.1f, cap = StrokeCap.Round)
            }
            BcIconType.ChevronLeft -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.18f)
                    lineTo(w * 0.32f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.82f)
                }
                drawPath(p, tint, style = stroke)
            }
            BcIconType.Lock -> {
                drawRoundRect(tint, Offset(w * 0.22f, h * 0.46f), Size(w * 0.56f, h * 0.40f), CornerRadius(w * 0.08f), style = stroke)
                drawArc(tint, 180f, 180f, false, Offset(w * 0.31f, h * 0.14f), Size(w * 0.38f, h * 0.44f), style = stroke)
                drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.5f, h * 0.66f))
            }
            BcIconType.Refresh -> {
                val pad = w * 0.18f
                val arcSize = Size(w - pad * 2, h - pad * 2)
                drawArc(tint, -60f, 300f, false, Offset(pad, pad), arcSize, style = stroke)
                val cx = w / 2f
                val cy = h / 2f
                val r = (w - pad * 2) / 2f
                val a = Math.toRadians(-60.0)
                val ex = cx + r * Math.cos(a).toFloat()
                val ey = cy + r * Math.sin(a).toFloat()
                val head = Path().apply {
                    moveTo(ex - w * 0.12f, ey - w * 0.04f)
                    lineTo(ex + w * 0.03f, ey - w * 0.13f)
                    lineTo(ex + w * 0.10f, ey + w * 0.06f)
                }
                drawPath(head, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
