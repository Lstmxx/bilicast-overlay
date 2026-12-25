package com.bilicast.overlay.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.bilicast.overlay.App
import com.bilicast.overlay.AppGraph
import com.bilicast.overlay.core.auth.AuthState
import com.bilicast.overlay.core.auth.QrStatus
import com.bilicast.overlay.core.cast.CastState
import com.bilicast.overlay.core.cast.CastUiState
import com.bilicast.overlay.core.cast.PanelMode
import com.bilicast.overlay.core.overlay.ForegroundAppMonitor
import com.bilicast.overlay.service.CastService
import com.bilicast.overlay.ui.components.BcButton
import com.bilicast.overlay.ui.components.BcCard
import com.bilicast.overlay.ui.components.BcIcon
import com.bilicast.overlay.ui.components.BcIconType
import com.bilicast.overlay.ui.components.BcPill
import com.bilicast.overlay.ui.components.BcRowItem
import com.bilicast.overlay.ui.components.BcSectionTitle
import com.bilicast.overlay.ui.components.BcSlider
import com.bilicast.overlay.ui.components.BcSwitch
import com.bilicast.overlay.ui.components.BcTimeText
import com.bilicast.overlay.ui.overlay.OverlayRoot
import com.bilicast.overlay.ui.theme.BcTokens
import com.bilicast.overlay.util.Logx
import com.bilicast.overlay.util.TimeFormat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val pendingScreen = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingScreen.value = intent?.getStringExtra("screen")
        val graph = App.graph
        setContent { MainApp(graph, pendingScreen) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingScreen.value = intent.getStringExtra("screen")
    }
}

private fun hasOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)
private fun hasNotif(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
private fun ignoringBattery(ctx: Context): Boolean = (ctx.getSystemService(PowerManager::class.java)).isIgnoringBatteryOptimizations(ctx.packageName)

private fun dirSize(f: File?): Long {
    if (f == null || !f.exists()) return 0L
    return try {
        f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    } catch (_: Exception) {
        0L
    }
}

private fun clearDir(f: File?) {
    try {
        f?.listFiles()?.forEach { it.deleteRecursively() }
    } catch (_: Exception) {
    }
}

private fun castStateLabel(s: CastState): String = when (s) {
    CastState.Idle -> "空闲"
    CastState.Resolving -> "识别中"
    CastState.Preparing -> "准备中"
    CastState.Playing -> "投屏中"
    CastState.Paused -> "已暂停"
    CastState.Seeking -> "跳转中"
    CastState.Reconnecting -> "重连中"
    CastState.Disconnected -> "已断开"
    CastState.Ended -> "播放结束"
    CastState.Error -> "异常"
}

@Composable
private fun MainApp(graph: AppGraph, pendingScreen: MutableState<String?>) {
    val ctx = LocalContext.current
    val auth by graph.auth.state.collectAsState()
    val qr by graph.auth.qr.collectAsState()
    val cast by graph.cast.ui.collectAsState()
    var screen by remember { mutableStateOf("splash") }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        delay(450)
        if (screen == "splash") {
            screen = when {
                !graph.settings.disclaimerAgreed -> "disclaimer"
                !hasOverlay(ctx) -> "permissions"
                else -> "home"
            }
        }
    }
    LaunchedEffect(pendingScreen.value) {
        val s = pendingScreen.value
        if (!s.isNullOrBlank()) {
            screen = s
            pendingScreen.value = null
        }
    }
    LaunchedEffect(screen) {
        if (screen == "home") {
            graph.auth.refresh()
            if (hasOverlay(ctx)) CastService.start(ctx)
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(900)
            tick++
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(BcTokens.PgBg)
            .statusBarsPadding()
    ) {
        when (screen) {
            "splash" -> SplashPage()
            "disclaimer" -> DisclaimerPage(onAgree = {
                graph.settings.disclaimerAgreed = true
                screen = "permissions"
            }, onExit = { (ctx as? ComponentActivity)?.finishAffinity() })
            "permissions" -> PermissionsPage(graph, tick, onContinue = {
                if (hasOverlay(ctx)) CastService.start(ctx)
                screen = "home"
            })
            "qr" -> QrLoginPage(graph, qr, onBack = { screen = "home" }, onDone = { screen = "home" })
            "settings" -> SettingsPage(
                graph, auth, tick,
                onBack = { screen = "home" },
                onAbout = { screen = "about" },
                onDiag = { screen = "diag" },
                onLogin = { screen = "qr" },
                onLogout = { graph.auth.logout() }
            )
            "about" -> AboutPage(onBack = { screen = "settings" })
            "diag" -> DiagnosticsPage(graph, cast, onBack = { screen = "settings" })
            "cast" -> NoOverlayCastPage(graph, cast, onBack = { screen = "home" })
            else -> HomePage(graph, auth, cast, tick, onLogin = { screen = "qr" }, onSettings = { screen = "settings" }, onPermissions = { screen = "permissions" }, onNoOverlayCast = { screen = "cast" })
        }
    }
}

@Composable
private fun NoOverlayCastPage(graph: AppGraph, cast: CastUiState, onBack: () -> Unit) {
    LaunchedEffect(cast.panelMode) {
        if (cast.panelMode == PanelMode.None) onBack()
    }
    Box(Modifier.fillMaxSize().background(BcTokens.OvS0)) {
        OverlayRoot(graph)
        if (cast.panelMode != PanelMode.None) {
            Box(
                Modifier
                    .padding(12.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(BcTokens.OvS2)
                    .clickable {
                        graph.cast.closePanel()
                        onBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                BcIcon(BcIconType.Close, tint = BcTokens.OvText2, size = 16.dp)
            }
        }
    }
}

@Composable
private fun TopIconButton(icon: BcIconType, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        BcIcon(icon, tint = BcTokens.PgText1, size = 22.dp)
    }
}

@Composable
private fun PageHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 10.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                BcIcon(BcIconType.ChevronLeft, tint = BcTokens.PgText1, size = 20.dp)
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(title, color = BcTokens.PgText1, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun PrivacyNote(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x1A0F766E))
            .border(1.dp, Color(0x380F766E), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        BcIcon(BcIconType.Lock, tint = BcTokens.AccentInk, size = 14.dp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = BcTokens.PgText2, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SplashPage() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(BcTokens.AccentInk), contentAlignment = Alignment.Center) {
            BcIcon(BcIconType.Cast, tint = Color.White, size = 36.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text("投屏悬浮球", color = BcTokens.PgText1, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("BiliCast Overlay · 个人自用辅助投屏工具", color = BcTokens.PgText3, fontSize = 12.sp)
    }
}

@Composable
private fun DisclaimerPage(onAgree: () -> Unit, onExit: () -> Unit) {
    var checked by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(22.dp))
        Text("使用前请了解", color = BcTokens.PgText1, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("本工具为个人自用 / 学习研究的辅助投屏工具", color = BcTokens.PgText3, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        // risk tip bar
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x1AF2B33D))
                .border(1.dp, Color(0x4DF2B33D), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            BcIcon(BcIconType.Warn, tint = BcTokens.WarningInk, size = 18.dp, modifier = Modifier.padding(top = 1.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "本应用不是 B 站官方产品；不修改官方 App、不绕过付费内容或版权限制；登录 Cookie 仅保存在本机加密存储。",
                color = BcTokens.WarningInk, fontSize = 12.sp, lineHeight = 18.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        BcCard(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                val paragraphs = listOf(
                    "1. 本应用是个人自用 / 学习研究性质的辅助投屏工具，不是 B 站官方产品，也不代表 B 站。",
                    "2. 本应用不会修改、Hook 或重打包 B 站官方 App，仅使用你自己账号的登录态访问 Web 端公开接口，并在手机本地完成转封装与 DLNA 推屏。",
                    "3. 本应用不会绕过付费内容、大会员专享内容、版权受限内容或地区限制；服务端拒绝时会如实提示失败。",
                    "4. 登录 Cookie 仅保存在本机并通过系统密钥库加密，不会上传到任何服务器；请勿在公共设备上保存登录态。",
                    "5. 使用本应用可能受 B 站用户协议及当地法律法规约束，请自行评估风险；因使用本应用产生的任何问题由使用者自行承担。",
                    "6. 本应用不提供任何内容下载、缓存或分发功能。"
                )
                for (p in paragraphs) {
                    Text(p, color = BcTokens.PgText2, fontSize = 14.sp, lineHeight = 22.sp)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { checked = !checked }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(20.dp).clip(RoundedCornerShape(5.dp))
                    .background(if (checked) BcTokens.AccentInk else Color.Transparent)
                    .border(1.5.dp, if (checked) BcTokens.AccentInk else BcTokens.PgBorderStrong, RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (checked) BcIcon(BcIconType.Check, tint = Color.White, size = 13.dp)
            }
            Spacer(Modifier.width(10.dp))
            Text("我已阅读并了解以上内容", color = BcTokens.PgText1, fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BcButton("退出", onClick = onExit, primary = false, modifier = Modifier.weight(1f))
            BcButton("我已了解并同意", onClick = onAgree, enabled = checked, modifier = Modifier.weight(1.6f))
        }
    }
}

@Composable
private fun PermissionsPage(graph: AppGraph, tick: Int, onContinue: () -> Unit) {
    val ctx = LocalContext.current
    val monitor = remember { ForegroundAppMonitor(ctx) }
    val overlayOk = hasOverlay(ctx)
    val notifOk = hasNotif(ctx)
    val batteryOk = ignoringBattery(ctx)
    val usageOk = monitor.hasPermission()
    @Suppress("UNUSED_VARIABLE") val t = tick
    val count = listOf(overlayOk, notifOk, batteryOk, usageOk).count { it }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("开始前需要几项权限", color = BcTokens.PgText1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("悬浮球需要以下权限才能正常工作；除悬浮窗外均可在之后按需开启", color = BcTokens.PgText3, fontSize = 13.sp)
            }
            BcPill("$count/4 已开启", if (count == 4) Color(0x1A15803D) else BcTokens.PgSunken, if (count == 4) BcTokens.SuccessInk else BcTokens.PgText2)
        }
        Spacer(Modifier.height(14.dp))
        BcCard(Modifier.fillMaxWidth()) {
            Column {
                PermissionRow(BcIconType.Shield, "显示在其他应用上层", "用于在 B 站页面显示悬浮球与投屏控制面板（必需）", overlayOk, "去开启") {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
                PermissionRow(BcIconType.Bell, "通知", "用于显示投屏控制通知与状态（Android 13+ 需授权）", notifOk, "去开启") {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else try {
                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
                PermissionRow(BcIconType.Battery, "忽略电池优化", "避免投屏过程中被系统清理后台（建议）", batteryOk, "去开启") {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {}
                    }
                }
                PermissionRow(BcIconType.Usage, "使用情况访问（替代无障碍的降级方案）", "仅用于判断 B 站是否在前台以自动显隐悬浮球（未开启则常驻显示）", usageOk, "去开启") {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "提示：模拟器/部分 ROM 上若无「忽略电池优化」弹窗，可跳过，不影响基本使用。",
            color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BcButton("稍后设置", onClick = onContinue, primary = false, modifier = Modifier.weight(1f))
            BcButton("继续", onClick = onContinue, enabled = overlayOk, modifier = Modifier.weight(1.4f))
        }
    }
}

@Composable
private fun PermissionRow(icon: BcIconType, title: String, desc: String, granted: Boolean, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(BcTokens.PgSunken), contentAlignment = Alignment.Center) {
            BcIcon(icon, tint = BcTokens.PgText2, size = 18.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = BcTokens.PgText1, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(desc, color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(8.dp))
        if (granted) {
            BcPill("已开启", Color(0x1A15803D), BcTokens.SuccessInk)
        } else {
            BcButton(action, onClick = onAction, compact = true)
        }
    }
}

@Composable
private fun HomePage(
    graph: AppGraph,
    auth: AuthState,
    cast: CastUiState,
    tick: Int,
    onLogin: () -> Unit,
    onSettings: () -> Unit,
    onPermissions: () -> Unit,
    onNoOverlayCast: () -> Unit
) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val t = tick
    val overlayOk = hasOverlay(ctx)
    val scope = rememberCoroutineScope()
    var pasteText by remember { mutableStateOf("") }
    var manualDevice by remember { mutableStateOf("") }
    val history = remember(tick) { graph.settings.history().take(3) }

    fun startFromHome(text: String) {
        graph.cast.openResolvePanel()
        graph.cast.resolveFromText(text)
        if (!overlayOk) onNoOverlayCast()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        PageHeader("投屏悬浮球", trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TopIconButton(BcIconType.Shield, onPermissions)
                TopIconButton(BcIconType.Gear, onSettings)
            }
        })

        // Account card
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                when (auth) {
                    is AuthState.LoggedIn -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(BcTokens.AccentInk), contentAlignment = Alignment.Center) {
                                Text(auth.uname.take(1).ifBlank { "B" }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(auth.uname, color = BcTokens.PgText1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                                BcPill(auth.vipLabel, if (auth.isVip) Color(0x29FB7299) else BcTokens.PgSunken, if (auth.isVip) BcTokens.BiliPinkInk else BcTokens.PgText3)
                            }
                            BcButton("退出", onClick = { graph.auth.logout() }, primary = false, compact = true)
                        }
                    }
                    AuthState.LoggedOut -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("未登录", color = BcTokens.PgText1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("扫码登录 B 站账号后可使用大会员清晰度", color = BcTokens.PgText3, fontSize = 12.sp)
                            }
                            BcButton("扫码登录", onClick = onLogin, compact = true)
                        }
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("正在检查登录态…", color = BcTokens.PgText1, fontSize = 15.sp)
                            }
                            BcButton("扫码登录", onClick = onLogin, compact = true)
                        }
                    }
                }
            }
        }

        // Active cast
        if (cast.state != CastState.Idle) {
            Spacer(Modifier.height(10.dp))
            BcCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(BcTokens.AccentInk))
                        Spacer(Modifier.width(8.dp))
                        Text(castStateLabel(cast.state), color = BcTokens.PgText2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        BcTimeText("${TimeFormat.mmss(cast.positionMs)} / ${TimeFormat.mmss(cast.durationMs)}", dark = false, size = 12)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cast.target?.title ?: "投屏会话", color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        BcButton("打开控制面板", onClick = { graph.cast.openControlPanel() }, compact = true)
                    }
                }
            }
        }

        // Device card
        BcSectionTitle("电视设备")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                if (cast.devices.isEmpty()) {
                    Text(
                        if (cast.discovering) "正在搜索同一 Wi-Fi 下的 DLNA 电视…" else "还没有发现电视。点击「刷新」搜索，或在下方手动输入设备地址。",
                        color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        cast.devices.forEach { dev ->
                            val sel = cast.selectedDevice?.id == dev.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) Color(0x140F766E) else BcTokens.PgSunken)
                                    .clickable { graph.cast.selectDevice(dev) }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(dev.name, color = BcTokens.PgText1, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dev.host}${if (dev.model.isNotBlank()) " · ${dev.model}" else ""}", color = BcTokens.PgText3, fontSize = 11.sp, maxLines = 1)
                                }
                                if (sel) BcPill("已选择", Color(0x1F0F766E), BcTokens.AccentInk)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BcTokens.PgSunken)
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        if (manualDevice.isEmpty()) Text("手动输入设备地址，如 10.0.2.2:8765", color = BcTokens.PgTextDis, fontSize = 12.sp, maxLines = 1)
                        BasicTextField(
                            value = manualDevice,
                            onValueChange = { manualDevice = it },
                            textStyle = TextStyle(color = BcTokens.PgText1, fontSize = 12.sp),
                            cursorBrush = SolidColor(BcTokens.AccentInk),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    BcButton(if (cast.discovering) "搜索中…" else "刷新", onClick = { graph.cast.refreshDevices() }, primary = false, compact = true, enabled = !cast.discovering)
                    BcButton("添加", onClick = {
                        if (manualDevice.isNotBlank()) {
                            graph.cast.addManualDevice(manualDevice.trim())
                        }
                    }, compact = true, enabled = manualDevice.isNotBlank())
                }
            }
        }

        // Manual paste card
        BcSectionTitle("手动投屏")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    if (overlayOk) "没复制链接？直接粘贴 B 站链接 / BV 号，解析后进入投屏面板。" else "未开启悬浮窗权限：可用无悬浮窗模式手动粘贴链接投屏。",
                    color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BcTokens.PgSunken)
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        if (pasteText.isEmpty()) Text("粘贴 B 站链接 / BV 号 / 分享文案", color = BcTokens.PgTextDis, fontSize = 12.sp, maxLines = 1)
                        BasicTextField(
                            value = pasteText,
                            onValueChange = { pasteText = it },
                            textStyle = TextStyle(color = BcTokens.PgText1, fontSize = 12.sp),
                            cursorBrush = SolidColor(BcTokens.AccentInk),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    BcButton("解析并投屏", onClick = {
                        if (pasteText.isNotBlank()) startFromHome(pasteText.trim())
                    }, compact = true, enabled = pasteText.isNotBlank())
                }
                if (!overlayOk) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "也可点此进入无悬浮窗模式 →",
                        color = BcTokens.AccentInk, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            graph.cast.openResolvePanel()
                            graph.cast.dismissError()
                            onNoOverlayCast()
                        }.padding(vertical = 4.dp)
                    )
                }
            }
        }

        // Recent casts
        BcSectionTitle("最近投屏")
        BcCard(Modifier.fillMaxWidth()) {
            Column {
                if (history.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("暂无最近投屏记录", color = BcTokens.PgText3, fontSize = 12.sp)
                    }
                } else {
                    history.forEachIndexed { idx, (ts, bvid, title) ->
                        BcRowItem(
                            title = title,
                            subtitle = "${TimeFormat.hhmmss(System.currentTimeMillis() - ts).let { if (ts > 0) "最近投屏 · $bvid" else bvid }}",
                            onClick = {
                                val link = if (bvid.startsWith("ep")) "https://www.bilibili.com/bangumi/play/$bvid" else bvid
                                startFromHome(link)
                            }
                        )
                        if (idx != history.lastIndex) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(BcTokens.PgBorder))
                        }
                    }
                }
            }
        }

        // Guide
        Spacer(Modifier.height(12.dp))
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("怎么用", color = BcTokens.PgText1, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val steps = listOf(
                    "1. 在 B 站 App 打开视频详情/播放页，点「分享 → 复制链接」",
                    "2. 点击悬浮球（或回到本页粘贴链接），自动识别当前视频",
                    "3. 选择清晰度与电视，点「开始投屏」；投屏中点球可拖进度条、暂停、调音量"
                )
                steps.forEach { Text(it, color = BcTokens.PgText2, fontSize = 12.sp, lineHeight = 19.sp) }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BcButton(
                "启动悬浮球",
                onClick = { if (!overlayOk) onPermissions() else CastService.start(ctx) },
                modifier = Modifier.weight(1f)
            )
            BcButton(
                "去 B 站 试试",
                onClick = {
                    if (!overlayOk) { onPermissions(); return@BcButton }
                    CastService.start(ctx)
                    val launch = ctx.packageManager.getLaunchIntentForPackage("tv.danmaku.bili")
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(launch)
                    } else {
                        android.widget.Toast.makeText(ctx, "未安装 B 站 App", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                primary = false,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        if (!overlayOk) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x1AF2B33D)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BcIcon(BcIconType.Warn, tint = BcTokens.WarningInk, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("尚未授予悬浮窗权限，可先用「手动投屏」；完整功能请到右上角权限页开启。", color = BcTokens.WarningInk, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            "个人自用 / 学习研究工具 · 不修改官方 App · 不上传 Cookie",
            color = BcTokens.PgText3, fontSize = 11.sp, modifier = Modifier.padding(bottom = 20.dp).navigationBarsPadding()
        )
    }
}

private fun makeQrBitmap(text: String, sizePx: Int): Bitmap? {
    return try {
        val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
        bmp
    } catch (e: Exception) {
        Logx.e("QR", "encode failed", e)
        null
    }
}

@Composable
private fun QrLoginPage(graph: AppGraph, qr: com.bilicast.overlay.core.auth.QrUiState, onBack: () -> Unit, onDone: () -> Unit) {
    val auth by graph.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    var cookieText by remember { mutableStateOf("") }
    var showCookie by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    BackHandler { onBack() }
    LaunchedEffect(Unit) { graph.auth.startQr() }
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(qr.status, qr.qrKey) {
        if (qr.status == QrStatus.WAITING || qr.status == QrStatus.SCANNED) {
            while (isActive) {
                delay(2000)
                graph.auth.pollQr()
            }
        }
    }
    LaunchedEffect(qr.status) {
        if (qr.status == QrStatus.SUCCESS) {
            delay(900)
            onDone()
        }
    }
    val remainMs = (qr.deadlineMs - now).coerceAtLeast(0L)
    val remainSec = (remainMs / 1000L).toInt()
    val progress = (remainMs / 180000f).coerceIn(0f, 1f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        PageHeader("扫码登录", onBack = onBack)
        if (qr.status == QrStatus.SUCCESS) {
            // 登录成功卡片（对齐设计稿 ok 态）
            BcCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0x1A0F766E)), contentAlignment = Alignment.Center) {
                        BcIcon(BcIconType.Check, tint = BcTokens.AccentInk, size = 32.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("登录成功", color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    val a = auth
                    if (a is AuthState.LoggedIn) {
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(BcTokens.AccentInk), contentAlignment = Alignment.Center) {
                                Text(a.uname.take(1).ifBlank { "B" }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(a.uname, color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.width(8.dp))
                                    BcPill(a.vipLabel, if (a.isVip) Color(0x29FB7299) else BcTokens.PgSunken, if (a.isVip) BcTokens.BiliPinkInk else BcTokens.PgText3)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(if (a.isVip) "大会员权益已生效" else "未开通大会员", color = BcTokens.PgText3, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("正在返回首页…", color = BcTokens.PgText3, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            PrivacyNote("登录态已在本机加密保存，Cookie 不写入日志、不随备份导出。")
        } else {
            // 二维码卡片：QR 196dp + 下方提示（对齐设计稿 qr-card）
            BcCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(196.dp).clip(RoundedCornerShape(12.dp)).background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = remember(qr.qrUrl) { if (qr.qrUrl.isNotBlank()) makeQrBitmap(qr.qrUrl, 560) else null }
                        when (qr.status) {
                            QrStatus.GENERATING, QrStatus.IDLE -> QrSkeleton()
                            QrStatus.EXPIRED -> {
                                if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = "登录二维码", modifier = Modifier.size(176.dp), alpha = 0.28f)
                                Box(
                                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color(0xB80E1514)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        BcIcon(BcIconType.Refresh, tint = Color.White, size = 24.dp)
                                        Spacer(Modifier.height(10.dp))
                                        Text("二维码已过期", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            QrStatus.ERROR -> Text("二维码生成失败", color = BcTokens.DangerInk, fontSize = 13.sp)
                            else -> {
                                if (bmp != null) {
                                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "登录二维码", modifier = Modifier.size(176.dp))
                                } else {
                                    Text("二维码生成失败", color = BcTokens.DangerInk, fontSize = 13.sp)
                                }
                                if (qr.status == QrStatus.SCANNED) {
                                    Box(
                                        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color(0xB80E1514)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Canvas(Modifier.size(22.dp)) {
                                                val stroke = 2.5.dp.toPx()
                                                drawArc(Color.White, -90f, 250f, false, androidx.compose.ui.geometry.Offset(stroke, stroke), androidx.compose.ui.geometry.Size(size.width - stroke * 2, size.height - stroke * 2), style = Stroke(stroke, cap = StrokeCap.Round))
                                            }
                                            Spacer(Modifier.height(10.dp))
                                            Text("已扫描，请在手机上确认", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val hint = when (qr.status) {
                        QrStatus.EXPIRED -> "二维码已过期，刷新后重新扫码"
                        QrStatus.SCANNED -> "已扫码，请在 B 站 App 中确认登录"
                        QrStatus.GENERATING, QrStatus.IDLE -> "正在生成二维码…"
                        QrStatus.ERROR -> "二维码生成失败，请刷新重试"
                        else -> "用 B 站 App 扫一扫"
                    }
                    Text(hint, color = BcTokens.PgText2, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            // 有效期行：36dp 倒计时环 + 文案 + ghost 刷新
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(36.dp)) {
                    val stroke = 3.dp.toPx()
                    val r = 15.dp.toPx()
                    val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                    drawCircle(BcTokens.PgTrack, radius = r, center = c, style = Stroke(stroke))
                    drawArc(
                        color = if (qr.status == QrStatus.EXPIRED) BcTokens.DangerInk else BcTokens.AccentInk,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = androidx.compose.ui.geometry.Offset(c.x - r, c.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("二维码有效期", color = BcTokens.PgText2, fontSize = 13.sp)
                    Spacer(Modifier.height(2.dp))
                    if (qr.status == QrStatus.EXPIRED) {
                        Text("已过期，点下方按钮刷新", color = BcTokens.PgText3, fontSize = 12.sp)
                    } else {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("$remainSec", color = BcTokens.PgText3, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                            Text(" 后失效，过期可一键刷新", color = BcTokens.PgText3, fontSize = 12.sp)
                        }
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = qr.status != QrStatus.GENERATING) { scope.launch { graph.auth.startQr() } }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("刷新二维码", color = BcTokens.AccentInk, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(16.dp))
            when (qr.status) {
                QrStatus.EXPIRED, QrStatus.ERROR -> BcButton("刷新二维码", onClick = { scope.launch { graph.auth.startQr() } }, modifier = Modifier.fillMaxWidth())
                QrStatus.SCANNED -> BcButton("已扫码，等待确认", onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
                QrStatus.WAITING -> BcButton("等待扫码中…", onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
                else -> BcButton("生成中…", onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(16.dp))
            PrivacyNote("登录后仅在本机加密保存 Cookie，不写入日志、不随备份导出、不上传。")
        }
        // 次级入口：手动粘贴 Cookie（保留自用调试能力，不占主视觉）
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                if (showCookie) "收起手动粘贴 Cookie" else "无法扫码？手动粘贴 Cookie",
                color = BcTokens.PgText3, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showCookie = !showCookie }.padding(6.dp)
            )
        }
        if (showCookie) {
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BcTokens.PgCard)
                    .border(1.dp, BcTokens.PgBorder, RoundedCornerShape(10.dp)).padding(10.dp)
            ) {
                if (cookieText.isEmpty()) Text("SESSDATA=...; bili_jct=...; DedeUserID=...", color = BcTokens.PgTextDis, fontSize = 12.sp)
                BasicTextField(
                    value = cookieText,
                    onValueChange = { cookieText = it },
                    textStyle = TextStyle(color = BcTokens.PgText1, fontSize = 12.sp),
                    cursorBrush = SolidColor(BcTokens.AccentInk),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
            BcButton("使用 Cookie 登录", onClick = {
                scope.launch {
                    val ok = graph.auth.loginWithCookie(cookieText)
                    if (ok) onDone() else Logx.i("Login", "cookie invalid")
                }
            }, enabled = cookieText.isNotBlank(), compact = true)
        }
        Spacer(Modifier.height(24.dp).navigationBarsPadding())
    }
}

@Composable
private fun QrSkeleton() {
    Box(Modifier.size(176.dp).clip(RoundedCornerShape(8.dp)).background(BcTokens.PgSunken)) {
        // three finder blocks + bar, echoing design skeleton
        Box(Modifier.padding(8.dp).size(42.dp).clip(RoundedCornerShape(4.dp)).background(BcTokens.PgBorderStrong))
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(42.dp).clip(RoundedCornerShape(4.dp)).background(BcTokens.PgBorderStrong))
        Box(Modifier.align(Alignment.BottomStart).padding(8.dp).size(42.dp).clip(RoundedCornerShape(4.dp)).background(BcTokens.PgBorderStrong))
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).width(92.dp).height(42.dp).clip(RoundedCornerShape(4.dp)).background(BcTokens.PgBorderStrong))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsPage(
    graph: AppGraph,
    auth: AuthState,
    tick: Int,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onDiag: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSize by remember { mutableStateOf(0L) }
    LaunchedEffect(tick) {
        cacheSize = dirSize(ctx.cacheDir) + dirSize(ctx.externalCacheDir) + dirSize(ctx.codeCacheDir)
    }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        PageHeader("设置", onBack = onBack)

        BcSectionTitle("账号")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                when (auth) {
                    is AuthState.LoggedIn -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(BcTokens.AccentInk), contentAlignment = Alignment.Center) {
                                Text(auth.uname.take(1).ifBlank { "B" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(auth.uname, color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(3.dp))
                                BcPill(auth.vipLabel, if (auth.isVip) Color(0x29FB7299) else BcTokens.PgSunken, if (auth.isVip) BcTokens.BiliPinkInk else BcTokens.PgText3)
                            }
                            BcButton("退出登录", onClick = onLogout, primary = false, compact = true)
                        }
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("未登录", color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text("登录后可解锁大会员清晰度", color = BcTokens.PgText3, fontSize = 12.sp)
                            }
                            BcButton("去扫码登录", onClick = onLogin, compact = true)
                        }
                    }
                }
            }
        }

        BcSectionTitle("悬浮球")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("仅在 B 站前台显示", color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("开启后只在 B 站 App 前台显示悬浮球；需授予使用情况访问权限，未授权时自动常驻", color = BcTokens.PgText3, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    BcSwitch(checked = !graph.settings.alwaysShowBall, onChange = { graph.settings.alwaysShowBall = !it })
                }
                Spacer(Modifier.height(12.dp))
                Text("悬浮球不透明度 ${(graph.settings.ballOpacity * 100).toInt()}%", color = BcTokens.PgText2, fontSize = 13.sp)
                BcSlider(
                    value = graph.settings.ballOpacity,
                    onChange = { graph.settings.ballOpacity = it; graph.overlay.refreshStyle() },
                    dark = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        BcSectionTitle("默认清晰度")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                val options = listOf(0 to "自动", 116 to "1080P60", 112 to "1080P+", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (qn, label) ->
                        val sel = graph.settings.defaultQuality == qn
                        Box(
                            Modifier.clip(RoundedCornerShape(9.dp))
                                .background(if (sel) BcTokens.AccentInk else BcTokens.PgSunken)
                                .clickable { graph.settings.defaultQuality = qn }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(label, color = if (sel) Color.White else BcTokens.PgText2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("「自动」= 选择当前账号权益下最高可用档位；实际可用档位取决于账号权益与视频本身。", color = BcTokens.PgText3, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }

        BcSectionTitle("缓存")
        BcCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("缓存占用", color = BcTokens.PgText1, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("${"%.1f".format(cacheSize / 1024.0 / 1024.0)} MB · 清理临时缓存，不会退出登录", color = BcTokens.PgText3, fontSize = 12.sp)
                }
                BcButton("清理缓存", onClick = {
                    scope.launch {
                        clearDir(ctx.cacheDir); clearDir(ctx.externalCacheDir); clearDir(ctx.codeCacheDir)
                        cacheSize = dirSize(ctx.cacheDir) + dirSize(ctx.externalCacheDir) + dirSize(ctx.codeCacheDir)
                        android.widget.Toast.makeText(ctx, "已清理缓存", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }, primary = false, compact = true)
            }
        }

        BcSectionTitle("其他")
        BcCard(Modifier.fillMaxWidth()) {
            Column {
                BcRowItem(title = "诊断信息", subtitle = "当前编码/清晰度 + 最近脱敏日志", onClick = onDiag)
                BcRowItem(title = "关于与免责声明", subtitle = "版本 1.1.0 · 隐私说明 · 开源声明", onClick = onAbout)
            }
        }
        Spacer(Modifier.height(20.dp).navigationBarsPadding())
    }
}

@Composable
private fun AboutPage(onBack: () -> Unit) {
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        PageHeader("关于与免责声明", onBack = onBack)
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(BcTokens.AccentInk), contentAlignment = Alignment.Center) {
                        BcIcon(BcIconType.Cast, tint = Color.White, size = 22.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("投屏悬浮球（BiliCast Overlay）", color = BcTokens.PgText1, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("版本 1.1.0 · 个人自用 / 学习研究辅助投屏工具", color = BcTokens.PgText3, fontSize = 12.sp)
                    }
                }
            }
        }
        BcSectionTitle("免责声明")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                val paras = listOf(
                    "本应用是个人自用 / 学习研究性质的辅助投屏工具，不是 B 站官方产品，也不代表 B 站。",
                    "本应用不会修改、Hook 或重打包 B 站官方 App，仅使用你自己账号的登录态访问 Web 端公开接口，并在手机本地完成转封装与 DLNA 推屏。",
                    "本应用不会绕过付费内容、大会员专享内容、版权受限内容或地区限制；服务端拒绝时会如实提示失败。",
                    "使用本应用可能受 B 站用户协议及当地法律法规约束，请自行评估风险；因使用本应用产生的任何问题由使用者自行承担。",
                    "本应用不提供任何内容下载、缓存或分发功能。"
                )
                paras.forEach {
                    Text(it, color = BcTokens.PgText2, fontSize = 13.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        BcSectionTitle("隐私说明")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "登录 Cookie 仅保存在本机，使用 Android Keystore AES-GCM 加密存储；本应用不包含任何统计/上报 SDK，不上传 Cookie、观看记录或设备信息。诊断日志仅在本地内存保留最近 240 条并自动脱敏（SESSDATA 等以 *** 显示）。",
                    color = BcTokens.PgText2, fontSize = 13.sp, lineHeight = 20.sp
                )
            }
        }
        BcSectionTitle("开源声明")
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Kotlin · Jetpack Compose · OkHttp · NanoHTTPD · ZXing Core · Coil\n以上组件遵循各自开源许可证（Apache-2.0 / BSD / MIT 等）。",
                    color = BcTokens.PgText2, fontSize = 13.sp, lineHeight = 20.sp
                )
            }
        }
        Spacer(Modifier.height(20.dp).navigationBarsPadding())
    }
}

@Composable
private fun DiagnosticsPage(graph: AppGraph, cast: CastUiState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var log by remember { mutableStateOf(Logx.snapshot()) }
    val scroll = rememberScrollState()
    LaunchedEffect(log) { scroll.animateScrollTo(scroll.maxValue) }
    BackHandler { onBack() }
    val qLabel = cast.qualities.firstOrNull { it.qn == (if (cast.activeQn > 0) cast.activeQn else cast.selectedQn) }?.label ?: "—"
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PageHeader("诊断信息", onBack = onBack, trailing = {
            BcButton("复制", onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("bilicast-log", log))
                android.widget.Toast.makeText(ctx, "已复制（不含 Cookie）", android.widget.Toast.LENGTH_SHORT).show()
            }, compact = true)
        })
        BcCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("当前编码", color = BcTokens.PgText3, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "AVC · ${qLabel} · ${castStateLabel(cast.state)} · 设备：${cast.selectedDevice?.name ?: "—"}",
                    color = BcTokens.PgText1, fontSize = 13.sp, fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BcCard(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.padding(12.dp).verticalScroll(scroll)) {
                BcTimeText(log.ifBlank { "暂无日志" }, dark = false, size = 11)
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BcButton("刷新", onClick = { log = Logx.snapshot() }, primary = false, compact = true, modifier = Modifier.weight(1f))
        }
    }
}
