# BiliCast Overlay（B 站投屏悬浮窗助手）— 系统架构设计与任务分解

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 日期 | 2026-12-25 |
| 作者 | 高见远（架构师） |
| 输入 | [`docs/PRD.md`](PRD.md) v1.1；[`design/index.html`](../design/index.html)、[`design/DESIGN.md`](../design/DESIGN.md)、[`design/README.md`](../design/README.md) |
| 目标平台 | Android 8.0+（minSdk 26），targetSdk 35，独立 APK |
| 产品定位 | 个人自用 / 学习研究的辅助投屏工具（非商业发行） |
| 交付形态 | 可编译可运行的 Android 工程 + debug APK + 单元测试 |

---

## 1. 架构目标与约束

### 1.1 目标

1. **端到端闭环**：B 站详情/播放页 → 悬浮球 → 识别当前视频 → 选清晰度 → 选 DLNA 电视 → 起播 → **完整控制（进度条拖动 / 快退快进 10s / 播放暂停 / 音量 / 停止）**。
2. **清晰度还原**：用大会员账号的网页 Cookie 调 Web 端 `playurl` 拿 1080P / 1080P60 DASH 流，手机本地转封装为中转流推给 DLNA 电视。
3. **零外部服务**：所有逻辑在手机本地完成，不上传 Cookie / 观看数据。
4. **可维护**：模块边界清晰，核心算法（WBI、DASH 解析、TS 封装、状态机）可单测；UI 严格对齐设计令牌。

### 1.2 硬约束

| 约束 | 说明 | 架构对策 |
|---|---|---|
| 不改官方 App、不 Hook | 只使用自己的账号 Cookie 调 Web 公开接口 | 纯独立 APK，不依赖 `tv.danmaku.bili` 内部组件 |
| 无 ffmpeg-kit 可用 | `com.arthenica:ffmpeg-kit-*` 已从 Maven Central 下架（实测 404） | 自研纯 Kotlin `DASH(fMP4) → MPEG-TS → HLS` 转封装器（仅 AVC + AAC，copy 不转码） |
| Android 10+ 剪贴板限制 | 仅前台 App 可读剪贴板 | 透明 `ClipboardBridgeActivity` 拉前台读取后立即返回；无障碍识别留 P1 |
| Android 12+ 后台启动限制 | 前台服务内不能随意弹 Activity | 悬浮球点击 → `PendingIntent`/`startActivity` 由用户交互触发，合规 |
| Android 14+ 前台服务类型 | 必须声明 `foregroundServiceType` 与对应权限 | `mediaPlayback\|connectedDevice` + 对应 `FOREGROUND_SERVICE_*` 权限 |
| 局域网明文 HTTP | DLNA 设备描述 / 控制接口是 HTTP；本机 relay 也是 HTTP | `usesCleartextTraffic=true` + 仅监听局域网接口 |
| 版权 / 风控 | 服务端拒绝即失败，不做规避 | `ErrorCatalog` 统一映射，无「未知错误」 |
| UI 稿已冻结 | 46 画板 + 双表面令牌 + 48dp 触控区 | Compose 主题令牌与 `DESIGN.md` 1:1 映射，组件命名沿用 `Bc*` |

---

## 2. 架构总览

### 2.1 分层图

```mermaid
flowchart TB
    subgraph UI["UI 层（Compose）"]
        PAGES["全屏页 .pg<br/>P1 免责 / P2 权限 / P3 首页 / P9 扫码 / P10-P14 设置·关于·诊断·历史·统计"]
        OVERLAY["覆盖层 .ov（WindowManager）<br/>悬浮球 / P5 识别面板 / P6 进度 / P7 控制面板 / 小条 / 停止确认"]
        NOTIF["通知栏媒体通知"]
    end

    subgraph APP["应用层"]
        VM["AppStateHolder / CastUiState (StateFlow)"]
        SVC["CastService（前台服务）"]
        OVM["OverlayController（窗口生命周期/拖拽/吸边）"]
    end

    subgraph DOMAIN["领域层"]
        AUTH["AuthRepository"]
        VIDEO["VideoRepository"]
        QUALITY["QualitySelector"]
        SESSION["CastSessionController（状态机）"]
        RELAY["RelayManager + RelayServer"]
        DLNA["DlnaController"]
        ERR["ErrorCatalog"]
    end

    subgraph DATA["数据与平台层"]
        API["BiliApi（OkHttp + WBI）"]
        STORE["SettingsStore / SecureCookieStore / HistoryStore / StatsStore"]
        SSDP["SsdpDiscovery"]
        SOAP["DlnaSoapClient"]
        REMUX["Remuxer：Mp4BoxParser / SidxParser / H264AnnexB / AdtsBuilder / TsMuxer / HlsPlaylist"]
        MON["ForegroundAppMonitor / ClipboardBridge"]
    end

    subgraph EXT["外部"]
        BILI["api.bilibili.com / passport.bilibili.com / CDN"]
        TV["DLNA 电视（SSDP + AVTransport + RenderingControl）"]
    end

    PAGES --> VM
    OVERLAY --> VM
    NOTIF --> SVC
    VM --> SESSION
    VM --> AUTH
    VM --> VIDEO
    VM --> QUALITY
    SVC --> OVM
    SVC --> SESSION
    SVC --> NOTIF
    SESSION --> DLNA
    SESSION --> RELAY
    SESSION --> ERR
    AUTH --> API
    AUTH --> STORE
    VIDEO --> API
    VIDEO --> STORE
    DLNA --> SSDP
    DLNA --> SOAP
    RELAY --> REMUX
    RELAY --> API
    API --> BILI
    SSDP --> TV
    SOAP --> TV
    TV -. "HTTP GET http://手机IP:port/s/{token}/index.m3u8" .-> RELAY
    OVM --> MON
```

### 2.2 模块职责一览

| 模块 | 职责 | 关键类 |
|---|---|---|
| `core.net` | B 站 Web API 封装、WBI 签名、通用响应解析 | `BiliApi`、`WbiSigner`、`BiliModels` |
| `core.auth` | 扫码登录、Cookie 持久化与加密、登录态/会员态 | `AuthRepository`、`QrLoginManager`、`SecureCookieStore` |
| `core.media` | 链接解析（b23/BV/ep）、视频元信息、清晰度可用性判定 | `LinkParser`、`VideoRepository`、`QualitySelector` |
| `core.cast` | SSDP 发现、设备描述解析、AVTransport/RenderingControl 控制 | `SsdpDiscovery`、`DlnaController`、`CastSessionController` |
| `core.relay` | 本机 HTTP 中转服务、HLS 播放列表与分片输出、进度式 MP4 兜底 | `RelayServer`、`RelaySession`、`ProgressiveProxy` |
| `core.remux` | fMP4(DASH) 解析 → MPEG-TS 分片 → HLS | `Mp4BoxParser`、`SidxParser`、`TsMuxer`、`H264AnnexBConverter`、`AdtsFrameBuilder`、`HlsPlaylist` |
| `core.overlay` | 悬浮球/面板窗口、前台 App 检测、剪贴板桥 | `OverlayController`、`OverlayWindowHost`、`FloatingBallView`、`ForegroundAppMonitor`、`ClipboardBridgeActivity` |
| `core.error` | 错误码 → 文案 → 动作 统一映射 | `AppError`、`ErrorCatalog` |
| `data` | 设置、历史、统计（本地 DataStore） | `SettingsStore`、`HistoryStore`、`StatsStore` |
| `service` | 前台服务生命周期、通知栏媒体控制 | `CastService`、`PlaybackNotification` |
| `ui` | 设计令牌、组件、全屏页、覆盖层页面 | `BcTokens`、`BcComponents`、`pages/*`、`overlay/*` |

---

## 3. 技术选型

| 领域 | 选型 | 版本（建议） | 理由 / 备选 |
|---|---|---|---|
| 语言 | Kotlin | 2.1.x（Compose 编译器插件） | 协程 + Flow 原生支持；工程统一 |
| 构建 | Gradle + AGP | Gradle 8.14.2（本机已有）/ AGP 8.11.x | 与 Gradle 兼容；Android SDK 35 已装 |
| UI | Jetpack Compose + Material3（仅用基础原语）+ 自研 `Bc*` 组件 | Compose BOM 2025.06.x | UI 稿为高度定制设计系统，Material3 仅作 Scaffold/Text 底座 |
| 导航 | `navigation-compose`（全屏页）；覆盖层不参与 Nav | 2.9.x | 覆盖层由 `OverlayController` 独立驱动 |
| 状态 | `StateFlow` + 单一 `AppStateHolder` | coroutines 1.10.x | 页面/悬浮球/通知共享同一状态源 |
| 网络 | OkHttp + kotlinx.serialization-json | OkHttp 4.12.0；serialization 1.8.x | 拦截器统一加 Cookie/UA/Referer；WBI 需要手写 query 签名 |
| 图片 | Coil Compose（封面） | 2.7.0 | 仅加载 B 站封面；失败显示占位 |
| 二维码 | ZXing core（生成）+ `zxing-android-embedded`（扫码，可选） | 3.5.3 / 4.3.0 | 扫码页展示二维码；手机扫码登录也可直接用系统相机/相册，MVP 可不做相机扫描 |
| 本机 HTTP | NanoHTTPD | 2.3.1 | 轻量、支持 chunked；也可用 `ServerSocket` 自写，接口封装在 `RelayServer` 后面 |
| 加密存储 | Android Keystore AES-GCM + 普通 SharedPreferences 存密文 | 系统 API | 避免 `security-crypto` alpha 依赖；Cookie 单独加密 |
| 普通存储 | DataStore Preferences | 1.1.x | 设置、悬浮球位置、历史（JSON 字符串）、统计 |
| DLNA | 自研 SSDP + SOAP（XmlPullParser） | — | 只需 MediaRenderer 的 AVTransport/RenderingControl 4 个 action |
| DASH 转封装 | **自研纯 Kotlin**：fMP4 → MPEG-TS → HLS | — | ffmpeg-kit 已下架；仅 AVC/AAC copy，代码量可控、可单测 |
| 测试 | JUnit4 + MockWebServer + coroutines-test | — | WBI/链接解析/DLNA XML/Sidx/TS 封装/状态机全部可离线单测 |

**明确不用**：Retrofit（WBI 动态参数多，OkHttp 直调更直观）、Hilt/Dagger（手写 `AppGraph` 服务定位器，减少 KAPT/KSP 构建风险）、Room（MVP 数据量小，DataStore 足够）、ExoPlayer/Media3（手机端不播放，只中转）。

---

## 4. 工程结构

```text
app/                                       # Android 工程根目录（实际落地结构见 app/README.md）
├─ settings.gradle.kts
├─ build.gradle.kts
├─ gradle.properties
├─ gradle/libs.versions.toml
└─ app/
   ├─ build.gradle.kts
   ├─ proguard-rules.pro
   └─ src/
      ├─ main/
      │  ├─ AndroidManifest.xml
      │  ├─ res/
      │  │  ├─ values/strings.xml, themes.xml, colors.xml
      │  │  ├─ xml/network_security_config.xml
      │  │  └─ drawable/ic_notification.xml, ic_launcher_*.xml
      │  └─ java/com/bilicast/overlay/
      │     ├─ App.kt
      │     ├─ AppGraph.kt
      │     ├─ core/
      │     │  ├─ net/   BiliApi.kt  WbiSigner.kt  BiliModels.kt  ApiResult.kt  HttpFactory.kt
      │     │  ├─ auth/  AuthRepository.kt  QrLoginManager.kt  SecureCookieStore.kt  CookieJarStore.kt
      │     │  ├─ media/ LinkParser.kt  VideoRepository.kt  QualitySelector.kt  VideoModels.kt
      │     │  ├─ cast/  SsdpDiscovery.kt  DlnaDeviceParser.kt  DlnaSoapClient.kt  DlnaController.kt
      │     │  │         CastSessionController.kt  CastModels.kt  PlaybackPoller.kt
      │     │  ├─ relay/ RelayServer.kt  RelaySession.kt  RelayUrlBuilder.kt  ProgressiveProxy.kt
      │     │  ├─ remux/ Mp4BoxParser.kt  SidxParser.kt  Fmp4SegmentParser.kt
      │     │  │         H264AnnexBConverter.kt  AdtsFrameBuilder.kt  TsMuxer.kt  HlsPlaylist.kt  ByteRangeSource.kt
      │     │  ├─ overlay/ OverlayController.kt  OverlayWindowHost.kt  FloatingBallView.kt
      │     │  │           ForegroundAppMonitor.kt  ClipboardBridgeActivity.kt  OverlayModels.kt
      │     │  └─ error/ AppError.kt  ErrorCatalog.kt
      │     ├─ data/ SettingsStore.kt  HistoryStore.kt  StatsStore.kt
      │     ├─ service/ CastService.kt  PlaybackNotification.kt
      │     ├─ ui/
      │     │  ├─ theme/ Tokens.kt  BcTheme.kt  BcType.kt  BcShapes.kt
      │     │  ├─ components/ BcButton.kt BcCard.kt BcRow.kt BcPill.kt BcSheet.kt BcToast.kt
      │     │  │              BcErrorBar.kt BcProgressBar.kt BcSlider.kt BcSwitch.kt BcRadio.kt
      │     │  │              BcMiniBar.kt BcNotif.kt BcIcon.kt BcBall.kt BcReason.kt
      │     │  ├─ pages/ SplashScreen.kt DisclaimerScreen.kt PermissionsScreen.kt HomeScreen.kt
      │     │  │          QrLoginScreen.kt SettingsScreen.kt AboutScreen.kt DiagnosticsScreen.kt
      │     │  │          HistoryScreen.kt StatsScreen.kt
      │     │  ├─ overlay/ ResolvePanel.kt ProgressPanel.kt ControlPanel.kt MiniBar.kt StopConfirmSheet.kt
      │     │  └─ AppNav.kt  MainActivity.kt  AppViewModel.kt
      │     └─ util/ TimeFormat.kt  Logx.kt  NetUtils.kt  Ids.kt
      └─ test/java/com/bilicast/overlay/
         ├─ WbiSignerTest.kt  LinkParserTest.kt  QualitySelectorTest.kt
         ├─ SidxParserTest.kt  TsMuxerTest.kt  H264AnnexBConverterTest.kt
         ├─ DlnaDeviceParserTest.kt  DlnaSoapClientTest.kt  CastStateMachineTest.kt
         └─ ErrorCatalogTest.kt  RelayServerTest.kt
```

> 包名 `com.bilicast.overlay`，applicationId 同名；工程位于仓库根目录 `app/`。
>
> **实现对照说明**：以上为设计阶段的规划结构；实际落地的类名与目录以 [`app/README.md`](../app/README.md) 为准（例如 `AppGraph` 内联在 `App.kt`，无独立 `HistoryStore`/`StatsStore`/`ProgressiveProxy` 文件，存储使用 `SharedPreferences` 而非 DataStore，无 `navigation-compose`）。

---

## 5. 核心模块设计

### 5.1 网络层与 WBI 签名（`core.net`）

- `HttpFactory`：单一 `OkHttpClient`（超时 connect 8s / read 15s / write 15s），两个拦截器：
  1. `CommonHeadersInterceptor`：`User-Agent`（桌面 Chrome）、`Referer: https://www.bilibili.com/`、`Origin`（仅 POST）、`Accept: application/json`；
  2. `CookieInterceptor`：从 `SecureCookieStore` 读 Cookie 字符串注入 `Cookie` 头（只对 `*.bilibili.com` 生效）。
- `WbiSigner`：标准 WBI 算法：
  1. `nav` 返回的 `wbi_img.img_url/sub_url` 取文件名（去掉扩展名）得到 `imgKey`、`subKey`；
  2. 按 `MIXIN_KEY_ENC_TAB`（64 项）重排拼接取前 32 位 → `mixinKey`；
  3. 参数加 `wts=秒级时间戳`，按 key 字典序排序，值做 URL 编码过滤 `!'()*`，拼 query + `mixinKey` 后 md5 → `w_rid`；
  4. 输出 `wts` + `w_rid` 附加到 query。
- `BiliApi` 接口（全部 `suspend`，统一返回 `ApiResult<T>`：`Success` / `ApiError(code, message)` / `NetworkError`）：
  - `qrGenerate(): QrGenerateData`
  - `qrPoll(qrcodeKey): QrPollData`（需同时读取 `Set-Cookie`，由 `CookieJarStore` 自动收）
  - `nav(): NavData`（`isLogin`、`uname`、`face`、`mid`、`vipStatus`、`vipType`、`wbiImg`）
  - `view(bvid): VideoViewData`（`aid`、`cid`、`title`、`desc`、`pic`、`duration`、`owner`、`pages[]`、`rights`）
  - `pgcSeason(epId): PgcSeasonData`（`episodes[]`：`epId`、`cid`、`title`、`longTitle`、`badge`、`isPaid`）
  - `playUrl(bvid, cid, qn, fnval=4048, fourk=1): PlayUrlData`（`quality`、`acceptQuality`、`supportFormats[]`、`dash{video[],audio[]}`、`durl[]`）
  - `resolveShortLink(url): String`（`b23.tv` 不跟随跳转读 `Location`）
- **WBI key 缓存**：`nav` 成功即缓存 `imgKey/subKey`（内存 + DataStore，带 6h 过期）；`playUrl` 前若缺失则先调 `nav`。

**API 端点清单**

| 用途 | Method | URL |
|---|---|---|
| 二维码生成 | GET | `https://passport.bilibili.com/x/passport-login/web/qrcode/generate?source=main-fe-header&go_url=https%3A%2F%2Fwww.bilibili.com%2F` |
| 二维码轮询 | GET | `https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key={key}&source=main-fe-header` |
| 登录/会员/WBI key | GET | `https://api.bilibili.com/x/web-interface/nav` |
| 视频信息 | GET | `https://api.bilibili.com/x/web-interface/view?bvid={bvid}` |
| 番剧信息 | GET | `https://api.bilibili.com/pgc/view/web/season?ep_id={epId}` |
| 取流（WBI） | GET | `https://api.bilibili.com/x/player/wbi/playurl?bvid=&cid=&qn=&fnval=4048&fnver=0&fourk=1&w_rid=&wts=` |
| 短链解析 | GET | `https://b23.tv/{code}`（读 302 `Location`） |

### 5.2 登录态与 Cookie 安全（`core.auth`）

- `SecureCookieStore`：
  - Keystore 生成 AES-256-GCM key（alias `bilicast_cookie_key`），Cookie 字符串（`name=value; name2=value2`）加密为 Base64(iv + ciphertext) 存 SharedPreferences（`cookie_enc`）；
  - 提供 `save(cookieHeader)`、`load(): String?`、`clear()`、`isLoggedIn()`；
  - 日志/诊断统一脱敏：`SESSDATA=***`、`bili_jct=***`。
- `CookieJarStore`：实现 OkHttp `CookieJar`，内存维护 `*.bilibili.com` 的 `Cookie` 列表；`saveFromResponse` 时合并更新，写回 `SecureCookieStore`（`SESSDATA`、`bili_jct`、`DedeUserID`、`DedeUserID__ckMd5`、`buvid3`、`b_nut` 等）。
- `QrLoginManager`：状态机 `Idle → Generating → Waiting(86101) → Scanned(86090) → Success(0) / Expired(86038) / Error`；轮询间隔 2s；二维码 180s 倒计时；成功后：
  1. 优先从 `CookieJarStore` 读取已收 Cookie；
  2. 若缺 `SESSDATA`，兜底解析 `poll.data.url` 的 query（`Uri.getQueryParameter`）；
  3. 调 `nav()` 校验 `isLogin` 并缓存昵称/头像/`vipStatus`/`vipType`。
- `AuthRepository`：暴露 `StateFlow<AuthState>`（`Unknown / LoggedOut / LoggedIn(uname, face, isVip, vipLabel, mid)`）；启动时 `refresh()` 调 `nav()`；`-101` 时清空登录态并通知 UI「登录已过期」；`logout()` 清 Cookie + 缓存。

### 5.3 视频解析与清晰度（`core.media`）

- `LinkParser`（纯函数，可单测）：
  - 输入任意文本（分享文案/剪贴板），正则提取 `BV[0-9A-Za-z]{10}`、`av\d+`、`bilibili.com/video/...`、`bilibili.com/bangumi/play/ep\d+`、`b23.tv/xxxx`；
  - 输出 `ParsedLink`：`Bvid` / `Avid` / `EpId` / `ShortLink` / `Unsupported`；
  - 多个合法链接返回候选列表；>1000 字符截取前 500 字符匹配。
- `VideoRepository.resolve(parsed): VideoTarget`：
  - `Bvid/Avid` → `view` → `VideoTarget(kind=UGC, bvid, aid, cid=pages[0].cid, title, ownerName, coverUrl, durationMs, pages=[Page(index, cid, part, durationMs)])`；
  - `EpId` → `pgcSeason` → 找到对应 episode → `VideoTarget(kind=PGC, epId, aid, cid, title, ... , episodes=[Episode(...)])`；
  - 识别直播/专栏/动态 → `Unsupported`；
  - 结果缓存 5 分钟（内存 LRU）。
- `QualitySelector`：
  - 输入 `PlayUrlData` + `isVip`，输出 `List<QualityOption>`：
    - 候选档位固定集合 `[116(1080P60), 112(1080P+), 80(1080P), 64(720P), 32(480P)]`，按服务端 `dash.video[].id` / `acceptQuality` 求交集判定可用性；
    - 不可用原因：`需大会员`（`needVip` 且非会员）、`该视频未提供此清晰度`、`需要登录`；
    - 自动策略：取最高可用且编码为 AVC（`codecid==7`）的档位；若某档位只有 HEVC/AV1 则标注不可选（电视兼容性）；
    - 返回 `SelectedStream`：`qn`、`videoUrl`、`audioUrl`、`backupUrls`、`codec`、`bandwidth`、`durationMs`、`initRange`、`indexRange`。
  - 降级顺序：`116 → 112 → 80 → 64 → 32`（PRD M9 降级策略 1）。

### 5.4 DLNA 发现与控制（`core.cast`）

- `SsdpDiscovery`：
  - `MulticastLock` 持有；UDP 向 `239.255.255.250:1900` 发 M-SEARCH（`ST: urn:schemas-upnp-org:device:MediaRenderer:1`，`MX: 2`），收集 `LOCATION` 去重，3 秒窗口；支持「重新搜索」与「手动输入 IP」（`http://{ip}:{port}/description.xml` 探测，端口 1400/49152/8060 尝试或用户给完整 URL）。
- `DlnaDeviceParser`：`XmlPullParser` 解析 device description：`friendlyName`、`modelName`、`UDN`、`controlURL`（AVTransport）、`RenderingControl` controlURL（相对 LOCATION 解析为绝对 URL）。
- `DlnaSoapClient`：SOAP 1.1 POST，`Content-Type: text/xml; charset="utf-8"`，`SOAPACTION: "urn:schemas-upnp-org:service:AVTransport:1#{Action}"`：
  - `AVTransport`：`SetAVTransportURI(InstanceID=0, CurrentURI, CurrentURIMetaData=DLNA.ORG_OP=01...)`、`Play(Speed=1)`、`Pause`、`Stop`、`Seek(Unit=REL_TIME, Target=HH:MM:SS)`、`GetPositionInfo`（`TrackDuration`/`RelTime`/`AbsTime`）、`GetTransportInfo`（`CurrentTransportState`：PLAYING/PAUSED_PLAYBACK/STOPPED/TRANSITIONING/NO_MEDIA_PRESENT）。
  - `RenderingControl`：`GetVolume`、`SetVolume(DesiredVolume)`、`GetMute`、`SetMute`。
  - 所有调用超时 3s，返回 `Result<T>`；XML 响应解析用 `XmlPullParser` 取指定 tag 文本。
- `DlnaController`：封装「发现设备 / 连接（读 description）/ 下发 URI / 播放控制 / 音量」；`setAvTransportUri(device, url, title)` 构造 DIDL-Lite metadata（`<title>`、`protocolInfo=http-get:*:video/mp2t:*` 或 `application/vnd.apple.mpegurl`）。
- `PlaybackPoller`：会话进入 `Playing/Paused/Seeking` 后每 1.5s 轮询 `GetTransportInfo` + `GetPositionInfo`（可合并两个请求并发），输出 `PlaybackSnapshot(positionMs, durationMs, transportState, volume, muted)`；连续 3 次（≈5s）失败 → 判定 `Disconnected`。

### 5.5 DASH 解析、转封装与本地中转（`core.remux` + `core.relay`）

这是全项目技术风险最高的模块，独立成包、纯 Kotlin、可单测。

#### 5.5.1 输入形态（B 站 DASH）

`playurl.dash.video[i]` 典型字段：`id`(qn)、`baseUrl`/`base_url`、`backupUrl`、`bandwidth`、`codecid`(7=AVC,12=HEVC,13=AV1)、`codecs`、`width`、`height`、`frameRate`、`SegmentBase{Initialization(range), indexRange}`。音频 `dash.audio[i]`：`id`(30216/30232/30280...)、`baseUrl`、`codecid`、`SegmentBase{...}`。

即：单文件 fMP4（`moov` + `sidx` + 若干 `moof+mdat`），通过 HTTP `Range` 拉取。

#### 5.5.2 处理流水线

```mermaid
flowchart LR
    A["Init 段<br/>Range: initRange"] --> B["Mp4BoxParser<br/>moov → 轨道/编码/时长/avcC/esds"]
    B --> C["SidxParser<br/>sidx → 分片列表(offset,size,duration)"]
    C --> D["HlsPlaylist<br/>按目标分片时长(4s)聚合分片"]
    D --> E["RelayServer<br/>/s/{token}/index.m3u8"]
    E --> F["电视请求 /s/{token}/seg/{n}.ts"]
    F --> G["ByteRangeSource<br/>按需 HTTP Range 拉取 moof+mdat"]
    G --> H["Fmp4SegmentParser<br/>trun/tfhd → 样本(offset,size,duration,flags,CTS)"]
    H --> I["H264AnnexBConverter<br/>AVCC→AnnexB + SPS/PPS 前置"]
    H --> J["AdtsFrameBuilder<br/>AAC 原始帧→ADTS"]
    I --> K["TsMuxer<br/>PAT/PMT/PES(音视频交织) → MPEG-TS"]
    J --> K
    K --> L["HLS 分片 .ts 响应<br/>Cache-Control + 内存 LRU(最近 6 片)"]
```

#### 5.5.3 关键类与要点

| 类 | 职责 | 关键点 |
|---|---|---|
| `Mp4BoxParser` | 解析 init 段 `moov` | 取 `mvhd` timescale/duration；`trak`→`tkhd`(trackId)、`mdia/mdhd`(timescale/duration)、`stsd`(avc1→avcC: SPS/PPS/NAL lengthSize；mp4a→esds: AudioSpecificConfig)、`mvex/trex`(默认 sample duration/size/flags) |
| `SidxParser` | 解析 `sidx` | `timescale`、`earliest_presentation_time`、`first_offset`、`reference_count`，每条 `reference_type(0=media)/size/duration`；输出 `List<DashSegment(byteOffset, byteSize, startMs, durationMs, isKeyframe)>` |
| `Fmp4SegmentParser` | 解析 `moof+mdat` | `mfhd` sequence；`traf`→`tfhd`(trackId, default flags/base data offset)、`tfdt`(baseMediaDecodeTime)、`trun`(sampleCount, data_offset, 每样本 duration/size/flags/compositionOffset)；算出样本在 mdat 中的绝对偏移 |
| `H264AnnexBConverter` | AVCC → Annex B | 4 字节（或 `lengthSizeMinusOne+1`）长度前缀 → `00 00 00 01` 起始码；关键帧前插入 SPS/PPS（从 avcC 取，含 AUD 可选）；SEI 原样保留 |
| `AdtsFrameBuilder` | AAC → ADTS | 用 AudioSpecificConfig 取 profile/sampleRateIndex/channelConfig，拼 7 字节 ADTS 头（含帧长） |
| `TsMuxer` | 打包 MPEG-TS | 188 字节包；`PAT`(PID 0) / `PMT`(PID 0x1000：video 0x100 / audio 0x101)；PES 头（PTS/DTS 33bit，按 90kHz）；视频 PES 可一帧一包，音频按帧；连续计数器；每 2s 重复 PAT/PMT；音视频按 DTS 交织输出 |
| `ByteRangeSource` | HTTP Range 拉取 | OkHttp `Range: bytes=start-end`，带 Referer/UA；主 URL 失败切 `backupUrl`；短连接复用；带小 LRU 缓存（按 segment index） |
| `HlsPlaylist` | 生成 m3u8 | `#EXTM3U / #EXT-X-VERSION:3 / #EXT-X-TARGETDURATION:4 / #EXT-X-MEDIA-SEQUENCE:0 / #EXTINF:… / seg/n.ts`；完整 VOD 列表直接列全部分片（已知总时长），电视端可拖动进度条 seek；`#EXT-X-ENDLIST` 视实现（VOD 模式直接带 `#EXT-X-PLAYLIST-TYPE:VOD`） |
| `RelayServer` | 本机 HTTP 服务 | NanoHTTPD 监听 `0.0.0.0:0`（随机端口，取实际端口）；路由 `/s/{token}/index.m3u8`、`/s/{token}/seg/{n}.ts`、`/s/{token}/probe`（HEAD 返回 `video/mp2t`）；token 32 位随机；只允许同一 `/24` 网段访问（可选校验）；请求日志脱敏 |
| `ProgressiveProxy` | 兜底：`durl` 渐进 MP4 代理 | 若服务端返回 `durl`（无 DASH 或 DASH remux 失败），把 `durl[0].url` 通过 relay 代理为 `/s/{token}/video.mp4`，透传 `Range` 头、补 Referer/UA；电视直接播 MP4；此时清晰度通常 ≤1080P30 |

#### 5.5.4 关键设计决策

1. **为什么 HLS(TS) 而不是单文件 TS / DASH**：DLNA 电视对 HLS 支持最广（尤其国产电视/盒子），且 HLS 天然分片，电视端拖动进度条时只需按时间映射到分片序号重新请求，无需服务端持续推流；`#EXT-X-PLAYLIST-TYPE:VOD` + 完整分片表让电视知道总时长、支持 seek。
2. **为什么 AVC + AAC**：H.264 High@L4.2 + AAC-LC 是电视兼容性上限最高的组合；1080P60 的 AVC 流码率约 6–8 Mbps，remux 是纯内存拷贝，手机 CPU 无压力；HEVC/AV1 列为 P2。
3. **分片聚合**：B 站 `sidx` 分片粒度可能 2–4s，按 `targetDuration = 4s` 聚合相邻 DASH 分片为一个 TS 分片，避免 HLS 分片过碎导致请求风暴。
4. **按需 + 预取**：电视请求 `seg/n.ts` 时同步生成（首次约 100–300ms/4s 片段）；后台预取 `n+1`；内存 LRU 保留最近 6 片；请求失败返回 502 并记录，电视重试时切 backupUrl。
5. **降级链**：`DASH(AVC) → DASH 降清晰度 → Progressive MP4 代理 → 明确失败`（对应 PRD M9-03/M9-11）。

#### 5.5.5 中转 URL 与会话

- `RelayManager.createSession(stream, headers): RelaySession`：分配 `token`，注册到 `RelayServer`，返回 `http://{手机WiFiIP}:{port}/s/{token}/index.m3u8`；
- 手机 IP 通过 `NetUtils.localIpv4()` 取 `wlan0` 地址；无 Wi-Fi 时直接报「请连接与电视相同的 Wi-Fi」；
- 会话结束（停止/失败/切清晰度）时销毁 session、清 LRU、停止预取。

### 5.6 投屏会话状态机与控制指令（`core.cast.CastSessionController`）

#### 5.6.1 状态定义（对齐 UI 稿演示控制台）

```kotlin
enum class CastState {
    Idle, Resolving, Preparing, Playing, Paused,
    Seeking, Reconnecting, Disconnected, Ended, Error
}
```

#### 5.6.2 状态转换表

| 当前 | 事件 | 动作 | 下一状态 |
|---|---|---|---|
| Idle | `startCast(target, quality, device)` | 取流 → relay 起服 → SetAVTransportURI → Play | Preparing |
| Preparing | 4 阶段全部完成 | 启动轮询、通知栏 | Playing |
| Preparing | 任一步失败 | ErrorCatalog 映射 | Error |
| Preparing | 用户取消 | 停止 relay/释放 | Idle |
| Playing | `pause()` | SOAP Pause + 乐观态 | Paused |
| Paused | `resume()` | SOAP Play | Playing |
| Playing/Paused | `seekTo(ms)` | 记录 `seekFrom`、显示气泡 → 松手发 Seek(REL_TIME) | Seeking |
| Seeking | 轮询确认 `|position - target| ≤ 2s` | Toast「已跳转到 mm:ss」 | 原播放态（Playing/Paused） |
| Seeking | 超时 2s / 指令失败 | 回滚到 `seekFrom`，失败计数 +1；≥2 次 → `seekLocked=true` | 原播放态 + ErrorBar |
| Playing/Paused | `setVolume(v)` | RenderingControl SetVolume（乐观更新） | 不变 |
| Playing/Paused | 轮询连续 3 次失败 | 置断连 | Disconnected |
| Disconnected | `reconnect()` | 重新建 relay 会话（保留 position/quality/device）→ 重设 URI + Seek 到原位置 | Reconnecting → Playing |
| Playing | 位置 ≥ 时长-1s / TransportState=STOPPED | 通知栏/面板播完态 | Ended |
| 任意 | `stop()` | SOAP Stop + relay 关闭 + 通知取消 + 球回 Idle | Idle |
| 任意 | 不可恢复错误 | ErrorCatalog 文案 | Error |

> 说明：`Seeking` 期间进度条 UI 锁定在目标位置（不随轮询回弹），`Paused` 保持暂停态；`Seeking` 失败回滚到 `seekFrom` 并在 ErrorBar 显示「电视无响应，已恢复到 mm:ss」。

#### 5.6.3 控制指令模型

```kotlin
sealed interface CastCommand {
    data object Pause : CastCommand
    data object Resume : CastCommand
    data class SeekTo(val targetMs: Long) : CastCommand
    data class Skip(val deltaMs: Long) : CastCommand     // ±10s
    data class SetVolume(val volume: Int) : CastCommand  // 0..100
    data class SetMute(val muted: Boolean) : CastCommand
    data object Stop : CastCommand
    data class SwitchEpisode(val cid: Long) : CastCommand
    data class SwitchQuality(val qn: Int) : CastCommand
    data class SwitchDevice(val deviceId: String) : CastCommand
}
```

`CastSessionController` 串行化指令（`Channel<CastCommand>` 单消费者），每个指令带 `commandId` 与超时；UI 通过 `StateFlow<CastUiState>` 观察；失败统一 `emitError(AppError)`。

#### 5.6.4 状态数据

```kotlin
data class CastUiState(
    val state: CastState = CastState.Idle,
    val target: VideoTarget? = null,
    val quality: QualityOption? = null,
    val qualities: List<QualityOption> = emptyList(),
    val device: CastDevice? = null,
    val devices: List<CastDevice> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val muted: Boolean = false,
    val seekable: Boolean = true,
    val seekLocked: Boolean = false,
    val dragging: Boolean = false,
    val dragTargetMs: Long? = null,
    val preparingStage: PrepStage? = null,
    val error: AppError? = null,
    val toast: String? = null,
    val isPanelOpen: Boolean = false,
    val panelMode: PanelMode = PanelMode.None, // None/Resolve/Progress/Control/Mini
    val ballState: BallState = BallState.Idle, // Hidden/Idle/Loading/Casting/Error
)
```

### 5.7 悬浮窗、前台检测与剪贴板桥（`core.overlay`）

- **窗口布局**（`OverlayWindowHost`）：
  - 悬浮球：`TYPE_APPLICATION_OVERLAY`，`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN`，`PixelFormat.TRANSLUCENT`，`gravity=START|TOP`，56dp 圆；自定义 `FloatingBallView`（Canvas 绘制 + 四态角标 + 1.5dp 青环 casting 态）；拖拽用 `OnTouchListener` + 速度阈值；松手吸附最近边（left/right），位置存 DataStore；默认右侧中部 y=45%。
  - 面板（P5/P6/P7/小条/停止确认）：独立窗口，宽度 `MATCH_PARENT`（或固定 412dp 适配），`gravity=BOTTOM`；带 `FLAG_DIM_BEHIND`（`dimAmount=0.62`）仅在面板打开时；需要输入（手动粘贴）时临时加 `FLAG_NOT_FOCUSABLE` 移除；返回键优先收起面板（通过 `OnBackPressedCallback` 或 window key listener）。
  - 所有覆盖层 UI 用 `ComposeView`，`OverlayWindowHost` 提供 `LifecycleOwner`/`ViewModelStoreOwner`/`SavedStateRegistryOwner`（一个内部 `OverlayOwner` 类），并把 `ViewTreeLifecycleOwner` 等设到 `ComposeView` 上；`FloatingBallView` 独立为 View，不进 Compose（性能/省电）。
- **前台 App 检测（`ForegroundAppMonitor`）**：
  - 策略 A（首选，P1 可选授权）：`AccessibilityService` 监听 `TYPE_WINDOW_STATE_CHANGED` → 包名；
  - 策略 B（P0，需 `PACKAGE_USAGE_STATS` 特殊权限）：`UsageStatsManager.queryEvents(now-3000, now)` 取 `ACTIVITY_RESUMED` 包名，每 800ms 轮询（仅在亮屏且球服务运行时）；
  - 策略 C（兜底）：无法检测 → 常驻悬浮球模式（设置里明示）。
  - `isBiliForeground: StateFlow<Boolean>`：策略 A/B 判断 `pkg == "tv.danmaku.bili"`；切到桌面/微信 1s 内隐藏，回 B 站 1s 内显示。
- **剪贴板桥（`ClipboardBridgeActivity`）**：
  - 透明、无动画、`excludeFromRecents`、`noHistory`、`taskAffinity` 独立；点击悬浮球（Idle）时 `startActivity(Intent(ACTION_MAIN).setClass(...).addFlags(NEW_TASK|NO_ANIMATION))`；
  - `onResume` 读 `ClipboardManager.primaryClip` → 交给 `LinkParser` → 通过 `AppGraph.sessionController.onClipboardText(text)` 写状态 → `finish()`；若剪贴板无有效链接 → 面板进入「未识别 + 手动粘贴」态（P5 失败态）；
  - 返回 B 站后悬浮球自动展开 P5 面板（overlay 窗口不抢焦点，不打断 B 站生命周期；若 B 站因桥接 Activity 暂停，面板顶部提示「已暂停，投屏后可继续」）。
  - 权限提示：Android 12+ 读剪贴板系统会弹 Toast，属正常。
- **P1 扩展位**：`AccessibilityTextReader` 接口预留，不阻塞 P0。

### 5.8 前台服务与通知栏（`service`）

- `CastService`：`startForeground`（channel「投屏控制」），`foregroundServiceType="mediaPlayback|connectedDevice"`；持有 `CastSessionController` 的轮询与通知更新；服务存活期间悬浮球与面板才可显示。
- `PlaybackNotification`：`NotificationCompat.Builder` + `MediaStyle`（`androidx.media:media` 或 `androidx.media3:media3-session` 二选一；推荐 `androidx.media:media:1.7.0` 的 `MediaSessionCompat`，体积小）：
  - 小视图：标题、播放/暂停、停止、进度（`setProgress` 每 1.5s 更新）；
  - 大视图/展开：设备名 + 音量（只读或点击进面板）；
  - 点击通知 → 打开控制面板（overlay 或 MainActivity）；通知动作通过 `PendingIntent.getService` 发 `CastCommand`；
  - 停止/播完后 `stopForeground(STOP_FOREGROUND_REMOVE)` + 取消通知。
- 电池优化引导：`PermissionsScreen` 第 4 项跳 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（需 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限）或 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`。

### 5.9 UI 层与设计系统映射（`ui`）

- `BcTokens`：把 `DESIGN.md` §2–§6 的 CSS 变量 1:1 映射为 Kotlin 常量对象（`OvS0..`, `PgBg`, `Accent`, `Radius*`, `Spacing*`, `Dur1..3`, `FontSans`, `FontNum`）；`BcTheme` 用 `CompositionLocalProvider` 提供 `OvColors` / `PgColors` 两套语义色；组件只读语义 token，禁止硬编码 HEX。
- 全屏页 `.pg`（浅色）：`MainActivity` + `NavHost`：`Splash(P0) → Disclaimer(P1) → Permissions(P2) → Home(P3) ⇄ QrLogin(P9) / Settings(P10) / About(P11) / Diagnostics(P12) / History(P13) / Stats(P14)`。
- 覆盖层 `.ov`（强制深色）：`OverlayController` 根据 `CastUiState.panelMode` 渲染 `ResolvePanel(P5) / ProgressPanel(P6) / ControlPanel(P7) / MiniBar / StopConfirmSheet`；面板外区域点击收起；背景由 B 站真实画面（悬浮窗是透明覆盖）自然充当，不需要 mock。
- 关键组件（对应 UI 稿组件墙）：
  - `BcProgressBar`：7 态（`normal/dragging/seeking/success/rollback/locked/offline`），拖动用 `pointerInput` 自定义（按下 → dragging，气泡 `→ mm:ss` 跟手，松手触发 `onSeek(target)`，不在拖动中发指令）；`locked` 无 thumb 无热区；`offline` 降透明度；`rollback` 300ms 回弹动画。
  - `BcBall`：56dp，四态；`BcMiniBar`：44dp 高圆角 22dp，暂停/停止可点；`BcErrorBar`：原因 + `[重试][知道了]`；`BcToast`：底部/面板内轻提示（「已跳转到 12:34」）。
  - 触控目标 ≥ 48dp；动效 ≤ 220ms；无 emoji；图标用 `Icons`/自绘 `ImageVector`（线性 1.75 stroke，24 viewBox）。
- 页面状态数据全部来自 `AppViewModel`（`CastUiState` + `AuthState` + `SettingsUiState`），不在 Composable 里直接调网络。

### 5.10 错误目录与降级（`core.error`）

```kotlin
data class AppError(val code: String, val message: String, val actions: List<ErrorAction>)
enum class ErrorAction { Retry, Relogin, Reconnect, Rec..., ChangeWifi, CopyCode, Dismiss, OpenSettings }
```

`ErrorCatalog` 覆盖 PRD M9-01~M9-18：
- 网络错误、搜不到电视、电视不支持格式、URL 过期、版权/地区、付费/未购、未登录、风控(-412/-352)、App 被杀、不同网段、取流超时、电视无响应、存储不足、电视被占用、通用兜底、控制类（seek 失败回滚、连续失败锁定、不可 seek、断连）；
- 文案与动作直接取 PRD §8.3 文案表（「没搜到电视。请确认手机和电视连的是同一个 Wi-Fi，且路由器未开启『AP 隔离』」等）。

---

## 6. 核心时序

### 6.1 扫码登录

```mermaid
sequenceDiagram
    actor U as 用户
    participant UI as QrLoginScreen
    participant A as AuthRepository/QrLoginManager
    participant P as passport.bilibili.com
    participant N as api.bilibili.com
    U->>UI: 点击「去登录」
    UI->>A: startQrLogin()
    A->>P: GET qrcode/generate
    P-->>A: qrcode_key + url
    A-->>UI: 展示二维码 + 180s 倒计时
    loop 每 2s
        A->>P: GET qrcode/poll?qrcode_key
        P-->>A: data.code(86101/86090/86038/0)
    end
    P-->>A: code=0 + Set-Cookie(SESSDATA,bili_jct,...)
    A->>A: CookieJarStore 落库 → SecureCookieStore 加密保存
    A->>N: GET /x/web-interface/nav (带 Cookie)
    N-->>A: isLogin=true, vipStatus, wbi_img
    A-->>UI: LoggedIn(昵称/大会员标识) → 回首页
```

### 6.2 投屏起播（含进度 4 阶段）

```mermaid
sequenceDiagram
    actor U as 用户
    participant B as B站 App
    participant O as 悬浮球/Overlay
    participant C as CastSessionController
    participant A as BiliApi/CDN
    participant R as RelayServer
    participant T as DLNA 电视
    U->>B: 分享 → 复制链接
    U->>O: 点悬浮球(Idle)
    O->>O: ClipboardBridgeActivity 读剪贴板 → LinkParser
    O->>C: resolve(link)
    C->>A: view / pgcSeason → VideoTarget
    C->>A: wbi/playurl (qn=116, fnval=4048) → DASH
    C->>C: QualitySelector → 最高可用 AVC
    C-->>O: P5 识别卡片（标题/UP/清晰度/设备列表）
    U->>O: 点「开始投屏」
    O->>C: startCast(target, quality, device)
    C->>A: 拉 init 段(moov) + sidx
    C->>R: 启动 RelayServer + 生成 HLS 播放列表
    C->>T: SetAVTransportURI(http://手机IP:port/s/{token}/index.m3u8)
    C->>T: Play
    T->>R: GET index.m3u8 → GET seg/0.ts
    R->>A: Range 拉取 moof+mdat（按需）
    R->>R: remux → TS 分片
    R-->>T: 200 video/mp2t
    T-->>C: GetTransportInfo=PLAYING / GetPositionInfo
    C-->>O: state=Playing → P7 控制面板 + 通知栏
```

### 6.3 进度条拖动 seek

```mermaid
sequenceDiagram
    actor U as 用户
    participant P as ControlPanel/BcProgressBar
    participant C as CastSessionController
    participant T as DLNA 电视
    U->>P: 按下并拖动进度条
    P->>P: state=dragging，气泡显示「→ 18:20」（不发送指令）
    U->>P: 松手
    P->>C: SeekTo(1100_000)
    C->>C: state=Seeking（锁定进度显示在目标位）
    C->>T: AVTransport.Seek(REL_TIME=00:18:20)
    loop 每 1.5s 轮询
        C->>T: GetPositionInfo
        T-->>C: RelTime=00:18:21
    end
    alt 误差 ≤ 2s
        C-->>P: 成功 → Toast「已跳转到 18:21」→ 回 Playing/Paused
    else 超时/失败
        C->>C: 失败计数+1，回滚 position=seekFrom
        C-->>P: ErrorBar「电视无响应，已恢复到 12:30」[重试][知道了]
        Note over C: 连续 2 次失败 → seekLocked=true（进度条 locked）
    end
```

---

## 7. 权限与 Manifest

| 权限 / 组件 | 用途 | 必需 |
|---|---|---|
| `INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE` | 网络请求、判断 Wi-Fi / 本机 IP | 是 |
| `CHANGE_WIFI_MULTICAST_STATE` | SSDP 组播发现（`MulticastLock`） | 是 |
| `SYSTEM_ALERT_WINDOW` | 悬浮球 / 面板（特殊权限，设置页引导） | 是 |
| `POST_NOTIFICATIONS`（Android 13+） | 前台服务通知 / 媒体控制通知 | 是 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` + `FOREGROUND_SERVICE_CONNECTED_DEVICE` | `CastService` 前台服务 | 是 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 电池优化白名单引导 | 建议 |
| `PACKAGE_USAGE_STATS` | 前台 App 检测（特殊权限） | 建议（否则常驻球） |
| `CAMERA` | （P1）App 内扫码；MVP 可不申请 | 可选 |
| `android:usesCleartextTraffic="true"` / `network_security_config` | DLNA HTTP 与局域网 relay | 是 |
| `CastService`（exported=false, foregroundServiceType） | 悬浮球 + 投屏会话宿主 | 是 |
| `ClipboardBridgeActivity`（exported=false, translucent, noHistory） | 读剪贴板桥 | 是 |
| `MainActivity`（launcher, singleTask） | 全屏页宿主 | 是 |
| `AccessibilityService`（P1，exported=false? 需 BIND_ACCESSIBILITY_SERVICE） | 页面文本识别 | 可选 |

---

## 8. 依赖清单（`gradle/libs.versions.toml` 建议）

```toml
[versions]
agp = "8.11.1"
kotlin = "2.1.21"
composeBom = "2025.06.01"
activityCompose = "1.10.1"
lifecycle = "2.9.1"
navigation = "2.9.0"
okhttp = "4.12.0"
serialization = "1.8.1"
coroutines = "1.10.2"
datastore = "1.1.7"
zxing = "3.5.3"
zxingEmbedded = "4.3.0"
nanohttpd = "2.3.1"
coil = "2.7.0"
media = "1.7.0"
junit = "4.13.2"
mockwebserver = "4.12.0"
```

依赖项：`androidx.core:core-ktx`、`androidx.activity:activity-compose`、`androidx.lifecycle:lifecycle-runtime-compose`、`androidx.lifecycle:lifecycle-viewmodel-compose`、`androidx.navigation:navigation-compose`、`androidx.compose:compose-bom`（ui / foundation / material3 / ui-tooling-preview）、`androidx.datastore:datastore-preferences`、`com.squareup.okhttp3:okhttp`、`com.squareup.okhttp3:logging-interceptor`（debug only）、`org.jetbrains.kotlinx:kotlinx-serialization-json`、`org.jetbrains.kotlinx:kotlinx-coroutines-android`、`com.google.zxing:core`、`com.journeyapps:zxing-android-embedded`（可选）、`org.nanohttpd:nanohttpd`、`io.coil-kt:coil-compose`、`androidx.media:media`；测试：`junit:junit`、`com.squareup.okhttp3:mockwebserver`、`org.jetbrains.kotlinx:kotlinx-coroutines-test`。

> 版本以实际构建时能解析到的最新稳定版为准（本机 Gradle 8.14.2 / JDK 21 / Android SDK 35 已就绪；Google Maven 与 Maven Central 可达）。

---

## 9. 共享约定（跨文件）

1. **包名 / applicationId**：`com.bilicast.overlay`；`namespace` 同。
2. **线程模型**：所有网络/IO 在 `Dispatchers.IO`；`CastSessionController` 单协程 `Channel` 串行消费指令；UI 只收 `StateFlow`；`RelayServer` 用独立线程池（NanoHTTPD 默认即可）。
3. **状态唯一源**：`AppGraph.castController.uiState`（`StateFlow<CastUiState>`）；页面与覆盖层不各自持有会话状态。
4. **错误处理**：业务层只抛 `AppError` 或返回 `ApiResult`；UI 不拼错误文案，统一 `ErrorCatalog.message(code)`。
5. **日志脱敏**：`Logx` 统一封装；Cookie / `SESSDATA` / `bili_jct` / 播放 URL 的 query 签名一律打码；诊断页只展示脱敏日志。
6. **命名**：UI 组件 `Bc*`；设计令牌 `BcTokens`；Composable 页面 `XxxScreen`；覆盖层 `XxxPanel`；测试 `XxxTest`。
7. **时间格式**：`TimeFormat.mmss(ms)` / `hhmmss(ms)`；进度条时间码等宽字体（`FontNum`）。
8. **字符串**：全部进 `strings.xml`（中文为默认），不硬编码在 Composable 中；文案取自 PRD §8.3 与 UI 稿。
9. **构建**：`./gradlew :app:assembleDebug` 必须产出 `app/build/outputs/apk/debug/app-debug.apk`；`./gradlew :app:testDebugUnitTest` 全绿；不引入需要 KSP/KAPT 的依赖。
10. **不提交**：`local.properties`、`*.jks`、真实 Cookie、`build/`。

---

## 10. 任务分解（按实现顺序，含依赖）

```mermaid
flowchart LR
    T0["T0 工程脚手架"] --> T1["T1 设计令牌与基础组件"]
    T0 --> T2["T2 网络层 + WBI"]
    T2 --> T3["T3 认证与扫码登录"]
    T2 --> T4["T4 链接解析/视频/清晰度"]
    T0 --> T5["T5 DLNA 发现与控制"]
    T4 --> T6["T6 DASH 解析/remux/Relay"]
    T3 --> T6
    T5 --> T7["T7 会话状态机与控制指令"]
    T6 --> T7
    T7 --> T8["T8 悬浮窗/前台检测/剪贴板桥"]
    T7 --> T9["T9 前台服务与通知栏"]
    T1 --> T10["T10 全屏页 P1-P3/P9-P14"]
    T1 --> T11["T11 覆盖层面板 P5/P6/P7/小条"]
    T3 --> T10
    T4 --> T11
    T5 --> T11
    T8 --> T11
    T9 --> T11
    T10 --> T12["T12 集成/错误目录/降级"]
    T11 --> T12
    T12 --> T13["T13 单测 + QA + 构建 APK"]
```

| 任务 | 内容 | 主要文件 | 依赖 | 验收标准 |
|---|---|---|---|---|
| **T0** 工程脚手架 | Gradle 工程、版本目录、Manifest、`App`/`AppGraph`、主题壳、`MainActivity` 空壳 | `settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、`app/build.gradle.kts`、`AndroidManifest.xml`、`App.kt`、`AppGraph.kt`、`MainActivity.kt` | — | `assembleDebug` 成功；APK 可安装启动 |
| **T1** 设计令牌与基础组件 | `BcTokens`、`BcTheme`（`.ov`/`.pg` 双表面）、`BcType`、`BcIcon`、`BcButton`、`BcCard`、`BcRow`、`BcPill`、`BcSheet`、`BcToast`、`BcErrorBar`、`BcSlider`、`BcSwitch`、`BcRadio`、`BcProgressBar`（7 态） | `ui/theme/*`、`ui/components/*` | T0 | 组件可预览；进度条 7 态可切换；触控 ≥48dp |
| **T2** 网络层 + WBI | `HttpFactory`、拦截器、`WbiSigner`、`BiliApi` 全部端点、`BiliModels`、`ApiResult` | `core/net/*` | T0 | 单测：WBI 已知向量通过；`nav` 未登录返回 `-101` 被正确映射 |
| **T3** 认证与扫码登录 | `SecureCookieStore`、`CookieJarStore`、`QrLoginManager`、`AuthRepository`、`QrLoginScreen` | `core/auth/*`、`ui/pages/QrLoginScreen.kt` | T2, T1 | 扫码五态可走通；Cookie 加密落盘；重启后 `nav` 仍为已登录；退出清空 |
| **T4** 链接解析/视频/清晰度 | `LinkParser`、`VideoRepository`、`QualitySelector`、`VideoModels` | `core/media/*` | T2 | 单测覆盖 BV/av/ep/b23/分享文案/多链接/超长；清晰度可用性与原因正确 |
| **T5** DLNA 发现与控制 | `SsdpDiscovery`、`DlnaDeviceParser`、`DlnaSoapClient`、`DlnaController` | `core/cast/SsdpDiscovery.kt` 等 | T0 | 单测：device XML 解析、SOAP 请求体/响应解析；实机可发现电视并 `GetTransportInfo` |
| **T6** DASH 解析/remux/Relay | `Mp4BoxParser`、`SidxParser`、`Fmp4SegmentParser`、`H264AnnexBConverter`、`AdtsFrameBuilder`、`TsMuxer`、`HlsPlaylist`、`ByteRangeSource`、`RelayServer`、`RelaySession`、`ProgressiveProxy` | `core/remux/*`、`core/relay/*` | T2, T4 | 单测：给定样本 init+sidx+分片 → 输出 TS 可被 `ffprobe` 识别（AVC+AAC）；`curl` 访问 `index.m3u8` 与 `seg/0.ts` 返回 200 |
| **T7** 会话状态机与控制指令 | `CastSessionController`、`PlaybackPoller`、`CastCommand`、状态转换表、seek 回滚/锁定、断连判定、音量、停止、切换 | `core/cast/CastSessionController.kt`、`PlaybackPoller.kt`、`CastModels.kt` | T5, T6 | 单测（MockWebServer + 假 Dlna）：全部状态转换、seek 成功/失败/2 次锁定、断连 3 次判定 |
| **T8** 悬浮窗/前台检测/剪贴板桥 | `OverlayController`、`OverlayWindowHost`、`FloatingBallView`、`ForegroundAppMonitor`、`ClipboardBridgeActivity`、`OverlayModels` | `core/overlay/*` | T7 | 悬浮球在 B 站前台显示、离开隐藏（或常驻模式）；点击读剪贴板进 P5；拖拽吸边记忆位置 |
| **T9** 前台服务与通知栏 | `CastService`、`PlaybackNotification`、`MediaSessionCompat` 或 Notification actions、停止/播完清理 | `service/*` | T7 | 投屏中通知常驻、暂停/停止与面板同步；停止后通知消失 |
| **T10** 全屏页 | `Splash`、`Disclaimer`、`Permissions`、`Home`、`Settings`、`About`、`Diagnostics`、`History`、`Stats`、`AppNav`、`AppViewModel` | `ui/pages/*`、`ui/AppNav.kt`、`AppViewModel.kt` | T1, T3 | 首次引导 → 首页 → 登录 → 设置全流程可点；权限页 4 项状态正确；免责声明同意后持久化 |
| **T11** 覆盖层面板 | `ResolvePanel(P5)`、`ProgressPanel(P6)`、`ControlPanel(P7 8 态)`、`MiniBar`、`StopConfirmSheet`、`OverlayHost` 接线 | `ui/overlay/*` | T1, T4, T5, T8, T9 | 点球 → P5 → P6 四阶段 → P7；进度条拖动气泡/松手 seek/失败回滚/直播置灰/断连重连；小条/收起/再点球直进 P7 |
| **T12** 集成/错误/降级 | `AppError`、`ErrorCatalog`、各模块错误接线、清晰度降级、Progressive 兜底、设置持久化、历史/统计 | `core/error/*`、`data/*`、集成改动 | T10, T11 | 15+ 类错误均有中文文案+动作；降级链路生效；无未捕获异常 |
| **T13** 测试 + QA + 构建 | 全部单测补齐、`assembleDebug`、`lintDebug`、QA 清单核对（PRD 验收点） | `app/app/src/test/**`、[`qa/QA-REPORT.md`](../qa/QA-REPORT.md) | T12 | 单测全绿；APK 构建成功；QA 报告覆盖 P0 验收项与未决项 |

**估算**：约 55 个 Kotlin/资源文件；T0–T2 可先行，T5/T6 可并行，T10/T11 依赖 T1 与对应领域模块。

---

## 11. 技术风险与先行验证（Spike）

| # | 风险 | 影响 | 缓解 / Spike |
|---|---|---|---|
| R1 | **DASH → TS 自研 remux 正确性**（B 站 fMP4 实际 box 布局、sidx 粒度、avcC/esds 差异） | 电视黑屏/无法起播 | 先做 T6 spike：用真实 `playurl` 返回的 init + 首个分片生成 `seg/0.ts`，用 `ffprobe` / 电视实测验证；失败则降级 `ProgressiveProxy`（durl MP4） |
| R2 | **不同品牌电视 HLS/seek 兼容性**（PRD Q-13/Q-16） | 拖动进度失败/精度差 | 已按 M8-05/M8-06 设计回滚与置灰；HLS 使用 `VOD` 完整分片表；`Skip ±10s` 兜底；记录设备能力到 DataStore |
| R3 | **剪贴板桥打断 B 站播放**（PRD Q-02） | 体验瑕疵 | 透明 Activity + `noAnimation` 尽量短；若 B 站暂停，P5 顶部提示「已暂停，投屏后可继续」；P1 用无障碍替代 |
| R4 | **前台 App 检测权限**（`PACKAGE_USAGE_STATS` 需用户去系统设置授权） | 球不显示/常驻 | 检测不到自动降级常驻球（设置可切换）；权限页文案说明 |
| R5 | **WBI / 风控变化**（`-412`/`-352`/Cookie 过期） | 取流失败 | 统一错误目录；`nav` 校验；不重试风暴；`refresh_token` 留 P1 |
| R6 | **Android 14/15 前台服务与后台限制** | 投屏中断 | 声明正确 FGS 类型与权限；电池优化引导；`onTaskRemoved` 处理；断连重连 |
| R7 | **ffmpeg-kit 不可用**（已实测 Maven Central 404） | 无法用现成转封装 | 纯 Kotlin remux；范围限定 AVC+AAC；4K/HEVC 明确不做（PRD N2） |
| R8 | **版权/付费内容被服务端拒绝** | 功能不可用 | `ErrorCatalog` 如实提示（M9-05/M9-06），不绕过 |

---

## 12. 与 PRD / UI 的追踪（抽样）

| PRD 需求 | 架构落点 | UI 画板 |
|---|---|---|
| M1 权限与首次引导 | `DisclaimerScreen`、`PermissionsScreen`、`SettingsStore` | P1/P2 |
| M2 悬浮窗与入口（M2-09 投屏中点球直进控制面板） | `OverlayController` + `CastUiState.panelMode`（state != Idle 时点击 → Control） | D/I 组、P7 |
| M3 当前视频获取 | `ClipboardBridgeActivity` + `LinkParser` + `VideoRepository` | P5（识别中/成功/失败） |
| M4 登录态与大会员 | `QrLoginManager` + `SecureCookieStore` + `nav` | P9、P3 空态 |
| M5 清晰度选择 | `QualitySelector` | P5 清晰度行 |
| M6 设备发现与连接 | `SsdpDiscovery` + `DlnaDeviceParser` | P5 设备行 |
| M7 中转与转封装（可感知） | `CastSessionController` 四阶段 + `RelayServer` | P6（阶段 2/准备超时） |
| M8-01~M8-11 播放控制 | `CastSessionController` + `BcProgressBar` 7 态 + `PlaybackNotification` | P7-1~P7-9、G 组、F 组 |
| M9 异常与降级 | `ErrorCatalog` + 降级链 | 各 ErrorBar 态 |
| M10 设置 | `SettingsScreen` + `SettingsStore` | P10/P11/P12 |
| M11 历史（P1） | `HistoryStore` + `HistoryScreen` | P13/P14 |

---

## 13. 待明确事项（进入编码前需确认）

1. ~~**工程目录**：`deliverables/cast-overlay/app/` 还是工作区根目录 `cast-overlay-android/`？~~（已确定：仓库根目录 `app/`）
2. **T6 兜底优先级**：若自研 remux 在真机首测不通过，是否接受 MVP 先用 `ProgressiveProxy`（durl MP4，清晰度可能 ≤1080P30）交付，DASH 1080P60 作为紧接的 T6.1？
3. **最低 Android 版本**：PRD 写 Android 8.0+（minSdk 26），是否维持？
4. **App 内相机扫码**：MVP 是否需要（否则二维码只能用另一台设备扫，或直接粘贴 Cookie 调试）？
5. **UI 稿细节**：`index.html` 中 P8 通知栏、P12 诊断、P14 统计为演示态，MVP 是否按简化版实现（P13/P14 属 P1，可先占位）？

---

*本文档为架构与任务分解基线；实现细节以本文件与 PRD v1.1、DESIGN.md 为准，冲突时按「PRD 需求编号 → DESIGN.md 令牌 → 本文件接口」优先级处理。*
