package com.bilicast.overlay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import com.bilicast.overlay.core.error.AppError
import com.bilicast.overlay.ui.theme.BcTokens

@Composable
fun BcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    danger: Boolean = false,
    light: Boolean = true,
    compact: Boolean = false
) {
    val bg = when {
        !enabled -> if (light) BcTokens.PgSunken else BcTokens.OvS2
        danger -> BcTokens.DangerSolid
        primary -> if (light) BcTokens.AccentInk else BcTokens.Accent
        else -> if (light) BcTokens.PgCard else BcTokens.OvS2
    }
    val fg = when {
        !enabled -> if (light) BcTokens.PgTextDis else BcTokens.OvTextDis
        danger -> Color.White
        primary -> if (light) Color.White else BcTokens.AccentOn
        else -> if (light) BcTokens.PgText1 else BcTokens.OvText1
    }
    Box(
        modifier = modifier
            .height(if (compact) 40.dp else 48.dp)
            .clip(RoundedCornerShape(BcTokens.RadiusMd))
            .background(bg)
            .then(if (!primary && enabled) Modifier.border(1.dp, if (light) BcTokens.PgBorderStrong else BcTokens.OvBorderStrong, RoundedCornerShape(BcTokens.RadiusMd)) else Modifier)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = fg, fontSize = if (compact) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun BcCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(BcTokens.RadiusLg))
            .background(BcTokens.PgCard)
            .border(1.dp, BcTokens.PgBorder, RoundedCornerShape(BcTokens.RadiusLg))
    ) {
        content()
    }
}

@Composable
fun BcPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = fg, fontSize = BcTokens.FsCap, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

enum class BcErrorTone { Danger, Warn, Info }

private data class ErrorPalette(val bg: Color, val border: Color, val fg: Color, val icon: Color, val type: BcIconType)

@Composable
fun BcErrorBar(
    error: AppError,
    onAction: (String) -> Unit,
    onDismiss: () -> Unit,
    dark: Boolean = true,
    tone: BcErrorTone = BcErrorTone.Danger,
    modifier: Modifier = Modifier
) {
    val pal = when (tone) {
        BcErrorTone.Danger -> if (dark) ErrorPalette(Color(0x1AFF6B6B), Color(0x47FF6B6B), Color(0xFFFFB4B4), BcTokens.Danger, BcIconType.Error)
            else ErrorPalette(BcTokens.DangerBgLight, Color(0x47C0364D), BcTokens.DangerInk, BcTokens.DangerInk, BcIconType.Error)
        BcErrorTone.Warn -> if (dark) ErrorPalette(Color(0x1AF2B33D), Color(0x4DF2B33D), Color(0xFFF7D08A), BcTokens.Warning, BcIconType.Warn)
            else ErrorPalette(Color(0x1AF2B33D), Color(0x4D7A5300), BcTokens.WarningInk, BcTokens.WarningInk, BcIconType.Warn)
        BcErrorTone.Info -> if (dark) ErrorPalette(Color(0x1A2DD4BF), Color(0x332DD4BF), Color(0xFF8FF0E2), BcTokens.Accent, BcIconType.Info)
            else ErrorPalette(Color(0x1A0F766E), Color(0x330F766E), BcTokens.AccentInk, BcTokens.AccentInk, BcIconType.Info)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(BcTokens.RadiusMd))
            .background(pal.bg)
            .border(1.dp, pal.border, RoundedCornerShape(BcTokens.RadiusMd))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            BcIcon(pal.type, tint = pal.icon, size = 18.dp, modifier = Modifier.padding(top = 1.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                if (error.title.isNotBlank()) {
                    Text(error.title, color = pal.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                }
                Text(error.message, color = pal.fg, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        if (error.actions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (a in error.actions) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (dark) Color(0x1FFFFFFF) else BcTokens.PgSunken)
                            .clickable { onAction(a) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(a, color = if (dark) BcTokens.OvText1 else BcTokens.PgText1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
fun BcSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, dark: Boolean = true, activeColor: Color = if (dark) BcTokens.Accent else BcTokens.AccentInk) {
    var widthPx by remember { mutableStateOf(1f) }
    val density = LocalDensity.current
    val trackColor = if (dark) BcTokens.OvTrack else BcTokens.PgTrack
    Box(
        modifier = modifier
            .height(32.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                detectTapGestures { off: Offset ->
                    onChange((off.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, _ ->
                    onChange((change.position.x / widthPx).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.fillMaxWidth().height(32.dp)) {
            val cy = size.height / 2f
            val r = 3.dp.toPx()
            drawLine(trackColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            val x = size.width * value.coerceIn(0f, 1f)
            drawLine(activeColor, Offset(0f, cy), Offset(x, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(if (dark) Color(0xFFF2F5F5) else Color.White, radius = 9.dp.toPx(), center = Offset(x, cy))
            drawCircle(activeColor, radius = 9.dp.toPx(), center = Offset(x, cy), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

@Composable
fun BcSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(46.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) BcTokens.AccentInk else Color(0xFFC9D2D2))
            .clickable { onChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun BcTimeText(text: String, dark: Boolean = true, size: Int = 13, modifier: Modifier = Modifier, color: Color? = null) {
    Text(
        text = text,
        color = color ?: if (dark) BcTokens.OvText2 else BcTokens.PgText3,
        fontSize = size.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        modifier = modifier,
        maxLines = 1
    )
}

/** 7-state progress bar for overlay control panel. */
@Composable
fun BcProgressBar(
    positionMs: Long,
    durationMs: Long,
    dragging: Boolean,
    dragTargetMs: Long?,
    seeking: Boolean,
    seekLocked: Boolean,
    offline: Boolean,
    rollback: Boolean,
    onDragStart: (Long) -> Unit,
    onDragMove: (Long) -> Unit,
    onDragEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableStateOf(1f) }
    val density = LocalDensity.current
    val bubbleWidthPx = with(density) { 96.dp.toPx() }
    val enabled = !seekLocked && !offline && durationMs > 0
    val shownMs = when {
        dragging && dragTargetMs != null -> dragTargetMs
        seeking && dragTargetMs != null -> dragTargetMs
        else -> positionMs
    }
    val fraction = if (durationMs > 0) (shownMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackColor = when {
        offline -> BcTokens.OvTrack.copy(alpha = 0.55f)
        rollback -> BcTokens.Warning.copy(alpha = 0.75f)
        else -> BcTokens.OvTrack
    }
    val fillColor = when {
        seekLocked -> BcTokens.OvTextDis
        offline -> BcTokens.Accent.copy(alpha = 0.55f)
        else -> BcTokens.Accent
    }

    Column(modifier = modifier) {
        if (dragging && dragTargetMs != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            ) {
                val bx = ((fraction * widthPx) - bubbleWidthPx / 2f).coerceIn(0f, (widthPx - bubbleWidthPx).coerceAtLeast(0f))
                Box(
                    Modifier
                        .offset { IntOffset(bx.toInt(), 0) }
                        .width(96.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF232D2E))
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("→ ${com.bilicast.overlay.util.TimeFormat.hhmmss(dragTargetMs)}", color = BcTokens.Accent, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, durationMs, widthPx) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { off ->
                        val target = (off.x / widthPx * durationMs).toLong().coerceIn(0L, durationMs)
                        onDragStart(target); onDragEnd(target)
                    }
                }
                .pointerInput(enabled, durationMs, widthPx) {
                    if (!enabled) return@pointerInput
                    var lastTarget = 0L
                    detectDragGestures(
                        onDragStart = { off ->
                            val target = (off.x / widthPx * durationMs).toLong().coerceIn(0L, durationMs)
                            lastTarget = target
                            onDragStart(target)
                        },
                        onDrag = { change, _ ->
                            val target = (change.position.x / widthPx * durationMs).toLong().coerceIn(0L, durationMs)
                            lastTarget = target
                            change.consume()
                            onDragMove(target)
                        },
                        onDragEnd = { onDragEnd(lastTarget) },
                        onDragCancel = { onDragEnd(lastTarget) }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(Modifier.fillMaxWidth().height(40.dp)) {
                val cy = size.height / 2f
                drawLine(trackColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                val x = size.width * fraction
                if (fraction > 0f) {
                    drawLine(fillColor, Offset(0f, cy), Offset(x, cy), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                }
                if (!seekLocked && !offline) {
                    drawCircle(Color(0xFFF2F5F5), radius = 8.dp.toPx(), center = Offset(x, cy))
                    drawCircle(fillColor, radius = 8.dp.toPx(), center = Offset(x, cy), style = Stroke(width = 2.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BcTimeText(com.bilicast.overlay.util.TimeFormat.hhmmss(shownMs), dark = true, size = 12)
            BcTimeText(if (durationMs > 0) com.bilicast.overlay.util.TimeFormat.hhmmss(durationMs) else "--:--", dark = true, size = 12)
        }
    }
}

@Composable
fun BcRowItem(title: String, subtitle: String? = null, right: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        if (right != null) {
            Spacer(Modifier.width(8.dp))
            right()
        }
    }
}

@Composable
fun BcSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = BcTokens.PgText3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, modifier = modifier.padding(start = 4.dp, bottom = 6.dp, top = 14.dp))
}
