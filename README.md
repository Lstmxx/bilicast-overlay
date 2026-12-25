# BiliCast Overlay · 投屏悬浮球

[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.12.01-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

在 B 站 App 页面上浮一个「投屏球」：点一下，用**自己账号**的大会员网页登录态取流，在手机本地把 DASH（fMP4）转封装成 MPEG-TS / HLS，通过 DLNA 推给电视 —— 让第三方 DLNA 电视也能以 **1080P / 1080P60** 播放，并可用手机完成进度拖动、快进快退、暂停、音量、停止等全套遥控。

> **个人自用 / 学习研究项目**，非 B 站官方产品，与哔哩哔哩（bilibili）无任何关联。不修改、不 Hook 官方 App，不绕过付费内容、版权限制或 DRM；仅使用自己的账号 Cookie 调用 Web 端公开接口。详见 [隐私与免责声明](#隐私与免责声明)。

<table>
  <tr>
    <td align="center"><img src="qa/screens/02-home.png" width="250" alt="首页"/><br/><sub>首页 · 扫码登录 / 启动悬浮球</sub></td>
    <td align="center"><img src="qa/screens/16-resolve-1080p60-vip.png" width="250" alt="选择清晰度与设备"/><br/><sub>识别视频 · 大会员可选 1080P60</sub></td>
    <td align="center"><img src="qa/screens/17-control-1080p60-vip.png" width="250" alt="投屏控制面板"/><br/><sub>控制面板 · 1080P60 投屏中</sub></td>
  </tr>
</table>

截图来自模拟器实测（`qa/screens/`），其中设备为 `qa/mock_tv.py` 模拟的 DLNA 电视。

---

## 为什么做这个

B 站官方 App 的投屏链路（`/x/tv/playurl`）对「非官方设备」做了清晰度限制：设备名不以「我的小电视」开头的第三方 DLNA 设备，选择 ≥1080P 会被客户端强制降为 720P。但同一账号在网页端走普通 `playurl` 链路是可以看 1080P60 的 —— 限制来自**投屏通道**，而不是账号权益。

本项目的做法是「通道替换」：

- 用自己账号的 Web 登录态，调用 Web 端公开的 `view` / `playurl` 等接口拿到账号本身可用的 DASH 流；
- 在手机本地把 fMP4 分片**纯 Kotlin** 转封装为 MPEG-TS / HLS（仅 AVC + AAC 的 copy，不转码、不依赖 ffmpeg）；
- 通过局域网本机 HTTP 中转 + DLNA（SSDP / AVTransport / RenderingControl）推给电视；
- 悬浮球 + 控制面板覆盖在 B 站 App 之上，无需退出当前页面。

整个过程不修改、不注入官方 App，不伪造设备身份或请求签名，不上传任何数据。

## 功能特性

- **悬浮球**：56dp 四态（空闲 / 加载 / 投屏中 / 异常），可拖拽吸边、调节透明度；基于 UsageStats 的前台 App 检测，离开 B 站自动隐藏（未授权时可选常驻）
- **视频识别**：剪贴板桥（透明 Activity，规避 Android 10+ 后台读剪贴板限制）+ 手动粘贴 BV / av / ep / 分享文案；支持普通稿件多 P、番剧分集
- **登录态**：网页扫码登录（`qrcode/generate` + `poll`，180s 倒计时）或手动粘贴 Cookie；Cookie 使用 Android Keystore AES-GCM 加密存储；`nav` 校验登录与大会员状态
- **清晰度还原**：`/x/player/wbi/playurl`（WBI 签名，`fnval=4048`）→ 按账号权益/视频源给出 1080P60 / 1080P+ / 1080P / 720P / 480P / 360P 的可用性与原因，自动选最高可用 AVC 档位
- **纯 Kotlin 本地转封装**：fMP4 init + sidx 解析 → 分片拉取 → H.264 Annex-B / AAC ADTS → MPEG-TS → HLS 播放列表；CDN 主备地址自动切换；`durl` 渐进 MP4 代理兜底
- **DLNA 推屏**：SSDP 发现 + 手动输入 `IP:端口`；AVTransport / RenderingControl SOAP
- **完整控制面板**：进度条实时刷新、点按/拖动 seek（松手提交 + 时间气泡）、−10s / +10s、暂停/恢复、音量与静音、最小化小条、停止确认；seek 失败自动回滚并提示，连续 2 次失败进入锁定态；断连判定与重连
- **通知栏控制**：前台服务常驻媒体通知（播放/暂停、停止、进度）
- **设置 / 关于 / 诊断**：悬浮球常驻与不透明度、默认清晰度、退出登录；诊断日志仅在内存保留最近 240 条并自动脱敏
- **隐私**：无任何统计/上报 SDK，无云端服务；Cookie 与观看数据留在本机

## 工作原理

```mermaid
flowchart LR
    subgraph PHONE["Android 手机（本地闭环）"]
        BALL["悬浮球 Overlay"] --> RESOLVE["剪贴板桥 / 手动粘贴<br/>LinkParser"]
        RESOLVE --> VIDEO["VideoRepository<br/>view / pgc season"]
        AUTH["扫码登录 / Cookie<br/>Keystore AES-GCM"] --> API["BiliApi + WBI 签名"]
        VIDEO --> API
        API --> STREAM["DASH 流<br/>（Web playurl 通道）"]
        STREAM --> RELAY["本地中转 RelayServer :8766<br/>fMP4 → MPEG-TS → HLS"]
        SESSION["CastSessionController<br/>状态机 + 进度轮询"] --> DLNA["DLNA 控制<br/>SSDP / AVTransport / RenderingControl"]
        BALL --> SESSION
        RELAY --> DLNA
    end
    API <--> BILI["api.bilibili.com / passport.bilibili.com / CDN"]
    RELAY --> TV["DLNA 电视"]
    DLNA --> TV
```

1. **取流**：用户在 B 站 App 里复制视频链接（或手动粘贴 BV 号），点悬浮球，App 调 `view` / `pgc/view/web/season` 识别视频，再调 `/x/player/wbi/playurl` 获取 DASH 视频/音频流地址。
2. **转封装**：`RelaySession` 解析 fMP4 的 `moov` 与 `sidx`，按分片 Range 拉取；`Fmp4SegmentParser` 拆出样本 → `H264AnnexBConverter` 加起始码 / `AdtsFrameBuilder` 生成 ADTS 帧 → `TsMuxer` 打 TS 包与 PMT/PAT → `HlsPlaylist` 输出 VOD m3u8。
3. **推送**：`RelayServer` 在手机 `8766` 端口以 `http://<手机IP>:8766/s/<随机token>/index.m3u8` 暴露中转流（token 随机会话生成）；`DlnaController` 向电视发送 `SetAVTransportURI` + `Play`。
4. **控制**：`CastSessionController` 作为唯一状态源驱动悬浮球、面板、小条和通知；进度通过轮询电视端 `GetPositionInfo` 回读，seek 失败按「回滚 → 2 次锁定」降级。

更详细的模块设计、状态机与接口约定见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) 与 [`design/DESIGN.md`](design/DESIGN.md)。

## 技术栈

| 领域 | 选型 |
|---|---|
| 语言 / UI | Kotlin 2.0.21 · Jetpack Compose（BOM 2024.12.01）· Material3 基础组件 + 自研 `Bc*` 组件 |
| 构建 | AGP 8.7.3 · Gradle 8.14.2（含 Wrapper）· minSdk 26（Android 8.0）· targetSdk 35 · JDK 17 |
| 网络 | OkHttp 4.12.0 |
| 本地中转 | NanoHTTPD 2.3.1（端口 `8766`） |
| 二维码 / 图片 | ZXing core 3.5.3 · Coil 2.7.0 |
| 依赖注入 | 手写 `AppGraph` 服务定位器（无 Hilt / KSP） |
| 测试 | JUnit 4 · MockWebServer · kotlinx-coroutines-test（16 个 JVM 单测） |
| 模拟电视 | Python 3 标准库（`qa/mock_tv.py`） |

## 项目结构

```text
bilicast-overlay/
├─ app/                     # Android 工程（Kotlin + Compose），详见 app/README.md
│  ├─ gradlew / gradle/     # Gradle Wrapper 8.14.2
│  └─ app/src/main/java/com/bilicast/overlay/
│     ├─ core/net/          # BiliApi、WbiSigner
│     ├─ core/auth/         # 扫码登录、Cookie 加密存储
│     ├─ core/media/        # 链接解析、视频信息、清晰度选择
│     ├─ core/cast/         # SSDP、DLNA SOAP、投屏会话状态机
│     ├─ core/remux/        # fMP4 → MPEG-TS → HLS 纯 Kotlin 转封装
│     ├─ core/relay/        # 本机 HTTP 中转
│     ├─ core/overlay/      # 悬浮球、前台检测、剪贴板桥
│     ├─ ui/ · service/ · data/ · util/
│     └─ 测试在 app/src/test/
├─ design/                  # 交互原型 index.html（46 画板）+ 设计规范 DESIGN.md
├─ docs/                    # 产品需求 PRD.md、架构设计 ARCHITECTURE.md
├─ qa/                      # QA 报告、mock_tv.py、ffprobe 样本、实测截图
├─ .github/workflows/       # CI：构建 debug APK + 跑单测
├─ CHANGELOG.md / CONTRIBUTING.md / SECURITY.md / LICENSE
```

> 仓库只包含自研源码与文档；**不包含** B 站官方 APK、任何反编译产物、签名密钥或真实账号凭证。

## 构建与运行

前置条件：JDK 17+、Android SDK Platform 35 + Build-Tools + Platform-Tools（可用 Android Studio 安装），并设置 `ANDROID_HOME`（或在 `app/local.properties` 中写 `sdk.dir`）。

```bash
git clone https://github.com/<your-name>/bilicast-overlay.git
cd bilicast-overlay/app

export ANDROID_HOME="$HOME/Library/Android/sdk"   # 按本机路径调整
./gradlew :app:assembleDebug :app:testDebugUnitTest

# 产物：app/build/outputs/apk/debug/app-debug.apk（相对 app/，即仓库根下 app/app/build/...）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

也可以用 Android Studio 直接打开 `app/` 目录同步运行。Windows 下把 `./gradlew` 换成 `gradlew.bat`。

模拟器联调（无真实电视）、权限授权命令、`mock_tv.py` 的 `/mode/seekfail` 与 `/status` 用法，见 [`app/README.md`](app/README.md#模拟器联调无真实电视时)。

## 使用流程

1. 首次启动：阅读并同意免责声明 → 按引导开启权限（悬浮窗、通知、电池优化、使用情况访问）。
2. 登录：首页「扫码登录」（用另一台设备上的 B 站 App 扫码）或粘贴浏览器 Cookie；未登录只能看到 480P/360P。
3. 在 B 站 App 打开视频详情/播放页 → 分享 → 复制链接（或在投屏面板中手动粘贴 BV 号 / 链接）。
4. 点击屏幕边缘的悬浮球 → 自动识别当前视频 → 选择清晰度与电视（SSDP 发现或手动输入 `IP:端口`）→「开始投屏」。
5. 起播后进入控制面板：拖进度条、快退/快进 10 秒、暂停/恢复、调音量、最小化小条、停止投屏；投屏中再点悬浮球可直接回到控制面板。

## 验证与质量

| 项目 | 结果 |
|---|---|
| 单元测试 | 5 个测试类共 **16 个用例全部通过**（WBI 签名、链接解析、清晰度选择、sidx 解析、TS 封装/时间格式） |
| 模拟器端到端 | API 35 模拟器 + `qa/mock_tv.py`，覆盖 25 项用例（`qa/QA-REPORT.md`） |
| 转封装产物校验 | `ffprobe`：H.264 High **1920×1080 @ 59.94fps** + AAC-LC 44.1kHz 立体声；`ffmpeg -f null -` 解码 0 错误（`qa/sample-1080p60-seg0.ts`、`qa/ffprobe-1080p60-seg0.txt`） |
| 真实账号 | 扫码登录年度大会员后，`1080P60` 档位可选并实测投屏成功；`BV1ZfSszkEgj` 自动选中 `1080P+` |

完整用例、证据截图、开发中定位并修复的 7 个关键问题见 [`qa/QA-REPORT.md`](qa/QA-REPORT.md)。

## 已知限制与路线图

**已知限制**（详见 QA 报告第 4 节）：

- 真实电视仅通过模拟渲染器验证；不同品牌电视的 seek 精度、HLS / MPEG-TS 兼容性仍需实机确认
- 仅在 API 35 arm64 模拟器验证，尚未覆盖 Android 8–14 及厂商 ROM 的后台保活差异
- 剪贴板真实链接路径（复制链接 → 点球）未在模拟器注入验证，真机需自行确认；当前可靠路径是手动粘贴
- 服务端拒绝的版权/付费内容不会绕过，会按 `ErrorCatalog` 给出中文原因
- 仅支持 AVC + AAC；不支持 4K / 8K / HDR / 杜比 / HEVC

**路线图（P1 / P2，尚未实现）**：无障碍自动识别当前视频、分享接收、历史与本地统计页、换清晰度/换设备保留进度、倍速、通知栏大图样式、`refresh_token` 自动续期、更多真机机型适配。

## 文档索引

| 文档 | 说明 |
|---|---|
| [`app/README.md`](app/README.md) | Android 工程开发指南：目录、构建、单测、模拟器联调 |
| [`docs/PRD.md`](docs/PRD.md) | 产品需求文档 v1.1：背景、目标、交互、验收标准、文案 |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 架构设计基线：分层、模块职责、核心算法、任务分解（含实现对照说明） |
| [`design/DESIGN.md`](design/DESIGN.md) | 设计规范：双表面令牌、组件、动效、无障碍 |
| [`design/index.html`](design/index.html) | 单文件高保真交互原型（46 画板，浏览器直接打开） |
| [`design/README.md`](design/README.md) | 原型使用说明与演示脚本 |
| [`qa/QA-REPORT.md`](qa/QA-REPORT.md) | 模拟器端到端验证报告与已知限制 |
| [`CHANGELOG.md`](CHANGELOG.md) | 版本变更记录 |
| [`CONTRIBUTING.md`](CONTRIBUTING.md) | 参与贡献指南 |
| [`SECURITY.md`](SECURITY.md) | 安全问题与隐私说明 |

## 隐私与免责声明

- **非官方**：本项目是个人自用 / 学习研究性质的辅助工具，与哔哩哔哩官方无关，未获其授权或认可；请勿将其作为商业产品或官方客户端替代品分发。
- **不越权**：不修改、不注入、不 Hook 官方 App，不做 Xposed / LSPosed 模块，不伪造设备身份；仅使用**你自己账号**的网页 Cookie 调用 Web 端公开接口获取你账号本就有权观看的内容。不提供付费内容、版权受限内容或地区限制的绕过能力。
- **本地优先**：无自建服务器、无统计/上报 SDK；登录 Cookie 使用 Android Keystore AES-GCM 加密后仅存本机，诊断日志在内存中脱敏（`SESSDATA=***`）。但请注意：电视拉流期间，本机 `8766` 端口会在局域网内临时提供中转流（路径带随机 token，停止投屏即注销会话）。
- **合规责任**：使用前请自行确认符合当地法律法规以及 B 站用户协议；视频内容版权归原作者及平台所有。因使用本项目产生的一切后果由使用者自行承担。
- **侵权联系**：若权利方认为本项目内容不当，请通过 Issue 联系，我们会及时处理。

## 贡献与许可

欢迎提交 Issue / PR 改进兼容性与体验，但请先阅读 [`CONTRIBUTING.md`](CONTRIBUTING.md) —— 不接受任何绕过付费内容、破解 DRM、修改官方客户端或上传账号凭证的改动。

本项目基于 [MIT License](LICENSE) 开源，Copyright © 2026 Lstmxx。
