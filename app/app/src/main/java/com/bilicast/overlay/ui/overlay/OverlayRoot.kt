package com.bilicast.overlay.ui.overlay

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bilicast.overlay.AppGraph
import com.bilicast.overlay.core.cast.CastState
import com.bilicast.overlay.core.cast.CastUiState
import com.bilicast.overlay.core.cast.PanelMode
import com.bilicast.overlay.core.cast.PrepStage
import com.bilicast.overlay.core.error.AppError
import com.bilicast.overlay.core.error.ErrorCatalog
import com.bilicast.overlay.core.media.QualityOption
import com.bilicast.overlay.ui.MainActivity
import com.bilicast.overlay.ui.components.BcButton
import com.bilicast.overlay.ui.components.BcErrorBar
import com.bilicast.overlay.ui.components.BcErrorTone
import com.bilicast.overlay.ui.components.BcIcon
import com.bilicast.overlay.ui.components.BcIconType
import com.bilicast.overlay.ui.components.BcPill
import com.bilicast.overlay.ui.components.BcProgressBar
import com.bilicast.overlay.ui.components.BcSlider
import com.bilicast.overlay.ui.theme.BcTokens
import com.bilicast.overlay.util.TimeFormat
import kotlinx.coroutines.delay

@Composable
fun OverlayRoot(graph: AppGraph) {
    val state by graph.cast.ui.collectAsState()
    Box(Modifier.fillMaxSize()) {
        when (state.panelMode) {
            PanelMode.Resolve -> ResolvePanel(state, graph)
            PanelMode.Progress -> ProgressPanel(state, graph)
            PanelMode.Control -> ControlPanel(state, graph)
            PanelMode.Mini -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { MiniBar(state, graph) }
            PanelMode.None -> {}
        }
        if (state.stopConfirm) {
            StopConfirmSheet(state, graph)
        }
    }
}

@Composable
fun MiniBarOverlay(graph: AppGraph) {
    val state by graph.cast.ui.collectAsState()
    MiniBar(state, graph)
}

@Composable
private fun SheetContainer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xF2141B1C))
                .border(1.dp, BcTokens.OvBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)))
            }
            content()
        }
    }
}

@Composable
private fun PanelHeader(title: String, subtitle: String? = null, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = BcTokens.OvText1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = BcTokens.OvText3, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(BcTokens.OvS2).clickable { onClose() },
            contentAlignment = Alignment.Center
        ) {
            BcIcon(BcIconType.Close, tint = BcTokens.OvText2, size = 16.dp)
        }
    }
}

@Composable
private fun ToastPill(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF232D2E))
                .border(1.dp, BcTokens.OvBorderStrong, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text(text, color = BcTokens.OvText1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun IconCircleButton(
    icon: BcIconType,
    size: Dp,
    bg: Color,
    tint: Color,
    enabled: Boolean = true,
    iconSize: Dp = size * 0.42f,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(bg)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        BcIcon(icon, tint = tint, size = iconSize)
    }
}

@Composable
private fun BcTextField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(BcTokens.RadiusMd))
            .background(BcTokens.OvS2)
            .border(1.dp, BcTokens.OvBorder, RoundedCornerShape(BcTokens.RadiusMd))
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = BcTokens.OvText3, fontSize = 13.sp, maxLines = if (singleLine) 1 else 3)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = TextStyle(color = BcTokens.OvText1, fontSize = 13.sp),
            cursorBrush = SolidColor(BcTokens.Accent),
            singleLine = singleLine,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResolvePanel(state: CastUiState, graph: AppGraph) {
    val ctx = LocalContext.current
    var pasteText by remember { mutableStateOf("") }
    var showPaste by remember { mutableStateOf(false) }
    var manualDevice by remember { mutableStateOf("") }
    val target = state.target
    val scroll = rememberScrollState()
    val subtitle = when {
        state.resolving -> "正在识别当前视频…"
        showPaste -> "粘贴链接或 BV 号"
        target == null -> "读取剪贴板中的 B 站链接"
        else -> "识别成功 · 选择清晰度与设备"
    }
    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2200)
            graph.cast.clearToast()
        }
    }
    fun goLogin() {
        graph.cast.closePanel()
        ctx.startActivity(
            Intent(ctx, MainActivity::class.java)
                .putExtra("screen", "qr")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }
    SheetContainer {
        PanelHeader("投屏到电视", subtitle, onClose = { graph.cast.closePanel() })
        if (state.toast != null) ToastPill(state.toast)
        Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
            if (state.resolving) {
                Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text("正在识别当前视频…", color = BcTokens.OvText2, fontSize = 14.sp)
                }
            }
            if (state.error != null && target == null) {
                val isClipboardEmpty = state.error.code == ErrorCatalog.EMPTY_CLIPBOARD
                BcErrorBar(
                    error = state.error,
                    tone = if (isClipboardEmpty) BcErrorTone.Info else BcErrorTone.Danger,
                    onAction = { a ->
                        when (a) {
                            "手动粘贴链接" -> { showPaste = true; graph.cast.dismissError() }
                            "重试" -> graph.cast.resolveFromText(state.lastClipboardText)
                            "去登录" -> goLogin()
                            else -> graph.cast.dismissError()
                        }
                    },
                    onDismiss = { graph.cast.dismissError() }
                )
            }
            if (target != null) {
                Spacer(Modifier.height(6.dp))
                Text(target.title, color = BcTokens.OvText1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${target.ownerName.ifBlank { "UP 主" }} · ${TimeFormat.hhmmss(target.durationMs)}", color = BcTokens.OvText3, fontSize = 12.sp)
                    if (state.loginRequired) {
                        Spacer(Modifier.width(8.dp))
                        BcPill("未登录 · 仅低清晰度", Color(0x33F2B33D), Color(0xFFF7D08A))
                    }
                }
                if (target.pages.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        target.pages.forEachIndexed { idx, p ->
                            val sel = idx == state.selectedPageIndex
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) BcTokens.Accent.copy(alpha = 0.18f) else BcTokens.OvS2)
                                    .border(1.dp, if (sel) BcTokens.Accent else BcTokens.OvBorder, RoundedCornerShape(8.dp))
                                    .clickable { graph.cast.selectPage(idx) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("P${p.index}", color = if (sel) BcTokens.Accent else BcTokens.OvText2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                if (target.episodes.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        target.episodes.take(30).forEach { ep ->
                            val sel = ep.epId == target.epId
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) BcTokens.Accent.copy(alpha = 0.18f) else BcTokens.OvS2)
                                    .border(1.dp, if (sel) BcTokens.Accent else BcTokens.OvBorder, RoundedCornerShape(8.dp))
                                    .clickable { graph.cast.selectEpisode(ep.epId) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(ep.title.ifBlank { "第${ep.epId}话" }, color = if (sel) BcTokens.Accent else BcTokens.OvText2, fontSize = 12.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("清晰度", color = BcTokens.OvText3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val autoSel = state.selectedQn == 0
                    val autoQn = state.qualities.firstOrNull { it.available }?.qn
                    val autoLabel = state.qualities.firstOrNull { it.available }?.label ?: "无可用档位"
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (autoSel) BcTokens.Accent.copy(alpha = 0.18f) else BcTokens.OvS2)
                            .border(1.dp, if (autoSel) BcTokens.Accent else BcTokens.OvBorder, RoundedCornerShape(10.dp))
                            .clickable(enabled = autoQn != null) { graph.cast.selectQuality(0) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("自动", color = if (autoSel) BcTokens.Accent else BcTokens.OvText1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("最高可用 · $autoLabel", color = if (autoSel) BcTokens.Accent else BcTokens.OvText3, fontSize = 10.sp, maxLines = 1)
                    }
                    state.qualities.forEach { q ->
                        QualityChip(q, selected = state.selectedQn == q.qn, onClick = {
                            if (q.available) graph.cast.selectQuality(q.qn)
                            else graph.cast.showToast(if (q.reason.contains("登录")) "需要先登录" else q.reason)
                        })
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("电视设备", color = BcTokens.OvText3, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        if (state.discovering) "搜索中…" else "刷新",
                        color = BcTokens.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(enabled = !state.discovering) { graph.cast.refreshDevices() }.padding(6.dp)
                    )
                }
                if (state.devices.isEmpty()) {
                    Text(
                        "没搜到电视。请确认手机与电视在同一 Wi-Fi，或在下方手动输入设备地址（如 10.0.2.2:8765）。",
                        color = BcTokens.OvText3, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.devices.forEach { dev ->
                            val sel = state.selectedDevice?.id == dev.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) BcTokens.Accent.copy(alpha = 0.12f) else BcTokens.OvS2)
                                    .border(1.dp, if (sel) BcTokens.Accent else BcTokens.OvBorder, RoundedCornerShape(10.dp))
                                    .clickable { graph.cast.selectDevice(dev) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(dev.name, color = BcTokens.OvText1, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dev.host}${if (dev.model.isNotBlank()) " · ${dev.model}" else ""}", color = BcTokens.OvText3, fontSize = 11.sp, maxLines = 1)
                                }
                                if (sel) BcPill("已选择", BcTokens.Accent.copy(alpha = 0.2f), BcTokens.Accent)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        BcTextField(manualDevice, { manualDevice = it }, "手动输入设备地址，如 10.0.2.2:8765")
                    }
                    BcButton("添加", onClick = { if (manualDevice.isNotBlank()) graph.cast.addManualDevice(manualDevice.trim()) }, primary = false, light = false, compact = true)
                }

                if (state.error != null && state.error.code != ErrorCatalog.NO_TV) {
                    Spacer(Modifier.height(10.dp))
                    BcErrorBar(
                        error = state.error,
                        tone = if (state.error.code == ErrorCatalog.NOT_LOGIN) BcErrorTone.Warn else BcErrorTone.Danger,
                        onAction = { a ->
                            when (a) {
                                "重试" -> graph.cast.retry()
                                "重新搜索" -> graph.cast.refreshDevices()
                                "去登录" -> goLogin()
                                else -> graph.cast.dismissError()
                            }
                        },
                        onDismiss = { graph.cast.dismissError() }
                    )
                }

                Spacer(Modifier.height(14.dp))
                val canCast = target != null && state.selectedDevice != null && !state.resolving
                val qLabel = if (state.selectedQn == 0) {
                    state.qualities.firstOrNull { it.available }?.label ?: ""
                } else {
                    state.qualities.firstOrNull { it.qn == state.selectedQn }?.label ?: ""
                }
                BcButton(
                    text = when {
                        state.selectedDevice == null -> "请先选择电视设备"
                        qLabel.isNotBlank() -> "开始投屏 · $qLabel"
                        else -> "开始投屏"
                    },
                    onClick = { graph.cast.startCast() },
                    enabled = canCast,
                    light = false,
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.error == null) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "识别不对？手动粘贴链接",
                            color = BcTokens.Accent,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { showPaste = true; graph.cast.dismissError() }.padding(6.dp)
                        )
                    }
                }
            }
            if (showPaste || (target == null && !state.resolving && state.error?.code != ErrorCatalog.EMPTY_CLIPBOARD)) {
                if (!showPaste) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "手动粘贴链接",
                            color = BcTokens.Accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { showPaste = true; graph.cast.dismissError() }.padding(6.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    BcTextField(pasteText, { pasteText = it }, "粘贴 B 站链接 / BV 号 / 分享文案", singleLine = false)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BcButton("解析并识别", onClick = {
                            graph.cast.resolveFromText(pasteText)
                            showPaste = false
                        }, enabled = pasteText.isNotBlank(), light = false, compact = true)
                        BcButton("取消", onClick = { showPaste = false }, primary = false, light = false, compact = true)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QualityChip(q: QualityOption, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BcTokens.Accent.copy(alpha = 0.18f) else BcTokens.OvS2)
            .border(1.dp, if (selected) BcTokens.Accent else BcTokens.OvBorder, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            q.label,
            color = if (q.available) (if (selected) BcTokens.Accent else BcTokens.OvText1) else BcTokens.OvTextDis,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
        if (!q.available) {
            Text(q.reason, color = BcTokens.OvTextDis, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ProgressPanel(state: CastUiState, graph: AppGraph) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1200)
        visible = true
    }
    if (!visible) return
    val stages = listOf(
        PrepStage.FETCH to "获取播放地址",
        PrepStage.PREPARE to "准备中转流",
        PrepStage.CONNECT to "连接电视",
        PrepStage.START to "开始播放"
    )
    val curIdx = stages.indexOfFirst { it.first == state.preparingStage }.let { if (it < 0) 0 else it }
    SheetContainer {
        PanelHeader("正在投屏", state.target?.title ?: "", onClose = { graph.cast.closePanel() })
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            stages.forEachIndexed { idx, (_, label) ->
                val done = idx < curIdx || state.state == CastState.Playing
                val active = idx == curIdx && state.state != CastState.Playing
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(if (done) BcTokens.Accent else if (active) BcTokens.Accent.copy(alpha = 0.25f) else BcTokens.OvS2)
                            .border(1.dp, if (done || active) BcTokens.Accent else BcTokens.OvBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (done) BcIcon(BcIconType.Check, tint = BcTokens.AccentOn, size = 12.dp)
                        else Text("${idx + 1}", color = if (active) BcTokens.Accent else BcTokens.OvText3, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(label, color = if (done || active) BcTokens.OvText1 else BcTokens.OvText3, fontSize = 14.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    if (active) {
                        Spacer(Modifier.weight(1f))
                        Text("进行中…", color = BcTokens.Accent, fontSize = 12.sp)
                    }
                }
            }
            if (state.error != null) {
                Spacer(Modifier.height(8.dp))
                BcErrorBar(
                    error = state.error,
                    onAction = { a ->
                        when (a) {
                            "重试" -> graph.cast.retry()
                            "重连" -> graph.cast.reconnect()
                            "去登录" -> graph.cast.closePanel()
                            else -> graph.cast.dismissError()
                        }
                    },
                    onDismiss = { graph.cast.dismissError() }
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BcButton("重试", onClick = { graph.cast.retry() }, light = false, compact = true, modifier = Modifier.weight(1f))
                    BcButton("取消", onClick = { graph.cast.confirmStop() }, primary = false, light = false, compact = true, modifier = Modifier.weight(1f))
                }
            } else {
                Spacer(Modifier.height(12.dp))
                BcButton("取消", onClick = { graph.cast.confirmStop() }, primary = false, light = false, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ControlPanel(state: CastUiState, graph: AppGraph) {
    val disconnected = state.state == CastState.Disconnected
    val ended = state.state == CastState.Ended
    val playing = state.state == CastState.Playing || state.state == CastState.Seeking
    val canControl = !disconnected && !ended
    val qn = if (state.activeQn > 0) state.activeQn else if (state.selectedQn > 0) state.selectedQn else state.qualities.firstOrNull { it.available }?.qn ?: 0
    val qLabel = state.qualities.firstOrNull { it.qn == qn }?.label ?: "$qn"
    LaunchedEffect(state.error?.code, state.error?.message) {
        if (state.error?.code == ErrorCatalog.SEEK_FAILED) {
            delay(4000)
            graph.cast.dismissError()
        }
    }
    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2200)
            graph.cast.clearToast()
        }
    }
    SheetContainer {
        PanelHeader(
            title = "正在投屏 · ${state.selectedDevice?.name ?: "电视"}",
            subtitle = null,
            onClose = { graph.cast.closePanel() }
        )
        if (state.toast != null) ToastPill(state.toast)
        Spacer(Modifier.height(6.dp))
        Text(state.target?.title ?: "", color = BcTokens.OvText1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(end = 16.dp))
        Spacer(Modifier.height(4.dp))
        BcPill("$qLabel · AVC", BcTokens.Accent.copy(alpha = 0.14f), Color(0xFF8FF0E2))
        Spacer(Modifier.height(8.dp))
        BcProgressBar(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            dragging = state.dragging,
            dragTargetMs = state.dragTargetMs,
            seeking = state.seeking,
            seekLocked = state.seekLocked,
            offline = disconnected,
            rollback = state.error?.code == ErrorCatalog.SEEK_FAILED,
            onDragStart = { graph.cast.setDragging(true, it) },
            onDragMove = { graph.cast.setDragging(true, it) },
            onDragEnd = { graph.cast.seekTo(it) }
        )
        if (state.seeking) {
            Text("正在跳转…", color = BcTokens.OvText3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        if (state.seekLocked) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BcIcon(BcIconType.Info, tint = BcTokens.OvText3, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text("该内容暂不支持跳转，可试试快退/快进 10 秒", color = BcTokens.OvText3, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(
                icon = BcIconType.Rewind10,
                size = 56.dp,
                bg = BcTokens.OvS2,
                tint = BcTokens.OvText1,
                enabled = canControl && !state.seekLocked && !state.seeking,
                onClick = { graph.cast.skip(-10_000) }
            )
            IconCircleButton(
                icon = if (playing) BcIconType.Pause else BcIconType.Play,
                size = 72.dp,
                bg = if (canControl) BcTokens.Accent else BcTokens.OvS3,
                tint = if (canControl) BcTokens.AccentOn else BcTokens.OvTextDis,
                enabled = canControl,
                iconSize = 30.dp,
                onClick = { graph.cast.togglePlayPause() }
            )
            IconCircleButton(
                icon = BcIconType.Forward10,
                size = 56.dp,
                bg = BcTokens.OvS2,
                tint = BcTokens.OvText1,
                enabled = canControl && !state.seekLocked && !state.seeking,
                onClick = { graph.cast.skip(10_000) }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(
                icon = if (state.muted) BcIconType.VolumeMute else BcIconType.Volume,
                size = 40.dp,
                bg = BcTokens.OvS2,
                tint = if (state.muted) BcTokens.OvText3 else BcTokens.OvText1,
                enabled = canControl,
                iconSize = 20.dp,
                onClick = { graph.cast.toggleMute() }
            )
            Spacer(Modifier.width(10.dp))
            BcSlider(
                value = state.volume / 100f,
                onChange = { if (canControl) graph.cast.setVolume((it * 100).toInt()) },
                enabled = canControl,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text("${state.volume}%", color = BcTokens.OvText2, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(40.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BcButton("选集", onClick = {}, primary = false, light = false, enabled = false, compact = true, modifier = Modifier.weight(1f))
            BcButton("换清晰度", onClick = {}, primary = false, light = false, enabled = false, compact = true, modifier = Modifier.weight(1f))
            BcButton("换设备", onClick = {}, primary = false, light = false, enabled = false, compact = true, modifier = Modifier.weight(1f))
        }
        Text("选集 / 换清晰度 / 换设备将在后续迭代开放", color = BcTokens.OvTextDis, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        if (state.error != null && state.error.code != ErrorCatalog.SEEK_LOCKED) {
            Spacer(Modifier.height(8.dp))
            BcErrorBar(
                error = state.error,
                tone = if (state.error.code == ErrorCatalog.SEEK_FAILED) BcErrorTone.Warn else BcErrorTone.Danger,
                onAction = { a ->
                    when (a) {
                        "重连" -> graph.cast.reconnect()
                        "重新投屏" -> graph.cast.retry()
                        "重试" -> graph.cast.dismissError()
                        else -> graph.cast.dismissError()
                    }
                },
                onDismiss = { graph.cast.dismissError() }
            )
        }
        if (ended) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BcButton("重新投屏", onClick = { graph.cast.retry() }, light = false, compact = true, modifier = Modifier.weight(1f))
                BcButton("停止", onClick = { graph.cast.requestStop() }, primary = false, light = false, compact = true, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(
                icon = BcIconType.Minimize,
                size = 44.dp,
                bg = BcTokens.OvS2,
                tint = BcTokens.OvText1,
                iconSize = 20.dp,
                onClick = { graph.cast.minimize() }
            )
            BcButton("停止投屏", onClick = { graph.cast.requestStop() }, danger = true, compact = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MiniBar(state: CastUiState, graph: AppGraph) {
    val playing = state.state == CastState.Playing || state.state == CastState.Seeking
    val fraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .widthIn(max = 390.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xEB0D1213))
                .border(1.dp, BcTokens.OvBorderStrong, RoundedCornerShape(22.dp))
                .clickable { graph.cast.expandControl() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(BcTokens.Accent))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.target?.title ?: "正在投屏", color = BcTokens.OvText1, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    Text(state.selectedDevice?.name ?: "", color = BcTokens.OvText3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 76.dp))
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(BcTokens.OvTrack)) {
                    Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(BcTokens.Accent))
                }
                Spacer(Modifier.height(3.dp))
                Text("${TimeFormat.mmss(state.positionMs)} / ${TimeFormat.mmss(state.durationMs)}", color = BcTokens.OvText2, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.width(8.dp))
            IconCircleButton(
                icon = if (playing) BcIconType.Pause else BcIconType.Play,
                size = 32.dp,
                bg = BcTokens.Accent,
                tint = BcTokens.AccentOn,
                iconSize = 15.dp,
                onClick = { graph.cast.togglePlayPause() }
            )
            Spacer(Modifier.width(6.dp))
            IconCircleButton(
                icon = BcIconType.Stop,
                size = 32.dp,
                bg = Color(0x1AFF6B6B),
                tint = Color(0xFFFFB4B4),
                iconSize = 14.dp,
                onClick = { graph.cast.requestStop() }
            )
        }
    }
}

@Composable
private fun StopConfirmSheet(state: CastUiState, graph: AppGraph) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable { graph.cast.cancelStop() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(Color(0xF2141B1C))
                .border(1.dp, BcTokens.OvBorder, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)))
            }
            Text("停止投屏？", color = BcTokens.OvText1, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("电视将停止播放当前视频，手机端回到空闲。", color = BcTokens.OvText2, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BcButton("继续观看", onClick = { graph.cast.cancelStop() }, primary = false, light = false, compact = true, modifier = Modifier.weight(1f))
                BcButton("停止", onClick = { graph.cast.confirmStop() }, danger = true, compact = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
