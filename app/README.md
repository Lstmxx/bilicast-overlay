# 投屏悬浮球 · Android 工程（BiliCast Overlay）

个人自用 / 学习研究的辅助投屏工具：在 B 站 App 页面显示悬浮球，读取当前视频，用自己账号的网页登录态调用 Web 接口获取 DASH 流，在手机本地转封装为 MPEG-TS/HLS 并通过 DLNA 推送到电视。

| 文档 | 位置 |
|---|---|
| 项目总览 | [`../README.md`](../README.md) |
| 产品需求（PRD v1.1） | [`../docs/PRD.md`](../docs/PRD.md) |
| 架构设计（设计基线） | [`../docs/ARCHITECTURE.md`](../docs/ARCHITECTURE.md) |
| 设计规范 / 交互稿 | [`../design/DESIGN.md`](../design/DESIGN.md) · [`../design/index.html`](../design/index.html) |
| QA 验证报告 | [`../qa/QA-REPORT.md`](../qa/QA-REPORT.md) |

## 技术栈

- Kotlin 2.0.21 + Jetpack Compose（BOM 2024.12.01）+ Material3 基础组件 + 自研 `Bc*` 组件
- AGP 8.7.3 / Gradle 8.14.2 / minSdk 26 / targetSdk 35 / JDK 17
- OkHttp 4.12.0、NanoHTTPD 2.3.1、ZXing core 3.5.3、Coil 2.7.0
- 手写依赖注入 `AppGraph`（无 Hilt/KSP）
- 单测：JUnit 4 + MockWebServer + kotlinx-coroutines-test

## 目录结构

```text
app/                                   # Android 工程根目录（用 Android Studio 打开此目录）
├─ build.gradle.kts / settings.gradle.kts / gradle.properties
├─ gradlew / gradlew.bat / gradle/wrapper/
└─ app/
   ├─ build.gradle.kts
   └─ src/
      ├─ main/AndroidManifest.xml
      ├─ main/java/com/bilicast/overlay/
      │  ├─ App.kt                         # Application + AppGraph（服务定位器）
      │  ├─ core/net/                      # BiliApi、WbiSigner（WBI 签名）
      │  ├─ core/auth/                     # SecureStore(Keystore AES-GCM)、CookieStore、AuthRepository（扫码登录）
      │  ├─ core/media/                    # LinkParser、VideoModels（VideoRepository / QualitySelector）
      │  ├─ core/cast/                     # SsdpDiscovery、DlnaDeviceParser、DlnaSoapClient、DlnaController、CastSessionController、CastModels
      │  ├─ core/remux/                    # Mp4BoxParser、SidxParser、Fmp4SegmentParser、H264AnnexBConverter、AdtsFrameBuilder、TsMuxer、HlsPlaylist、ByteRangeSource
      │  ├─ core/relay/                    # RelayServer(NanoHTTPD :8766)、RelaySession
      │  ├─ core/overlay/                  # OverlayController、FloatingBallView、ForegroundAppMonitor、ClipboardBridgeActivity
      │  ├─ core/error/                    # AppError / ErrorCatalog（PRD M9 文案）
      │  ├─ data/SettingsStore.kt          # SharedPreferences 设置 / 历史 / 上次设备
      │  ├─ service/CastService.kt         # 前台服务 + 通知栏控制
      │  ├─ ui/                            # MainActivity、theme/Tokens、components/Bc*、overlay/OverlayRoot
      │  └─ util/                          # Logx（脱敏 + 内存日志）、TimeFormat、NetUtils
      ├─ main/res/                         # strings / themes / drawable / network_security_config
      └─ test/java/com/bilicast/overlay/   # WbiSignerTest、LinkParserTest、QualitySelectorTest、SidxParserTest、MiscCoreTest
```

> 设计文档 [`../docs/ARCHITECTURE.md`](../docs/ARCHITECTURE.md) 是编码前的规划基线，个别类名/存储方案与最终落地不同，以本目录实际代码为准。

## 构建

前置条件：

- JDK 17 及以上（`java -version`）
- Android SDK Platform 35、Build-Tools 与 Platform-Tools（Android Studio 或 commandline-tools 安装）
- 设置 `ANDROID_HOME` 环境变量，或在 `app/local.properties` 写入 `sdk.dir=...`（`local.properties` 已被 `.gitignore` 忽略，不要提交）

```bash
cd app
export ANDROID_HOME="$HOME/Library/Android/sdk"   # 按本机 SDK 路径调整
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

- 产物 APK：`app/build/outputs/apk/debug/app-debug.apk`（相对 `app/` 目录；即仓库根下的 `app/app/build/outputs/apk/debug/app-debug.apk`）
- 单测报告：`app/build/reports/tests/testDebugUnitTest/index.html`（仓库根下 `app/app/build/...`）
- Windows 使用 `gradlew.bat`；也可直接用 Android Studio 打开 `app/` 目录同步运行。

## 单元测试

共 5 个测试类、16 个用例，全部为 JVM 本地单测（不依赖设备）：

| 测试类 | 用例数 | 覆盖 |
|---|---|---|
| `WbiSignerTest` | 3 | WBI mixinKey、签名向量、URL 取 key |
| `LinkParserTest` | 6 | 分享文案 / 纯 BV / b23 短链 / 番剧 ep / av 号 / 无关文本 |
| `QualitySelectorTest` | 4 | 大会员默认 1080P60、非大会员置灰原因、HEVC 不可用、AVC+AAC 选流 |
| `SidxParserTest` | 1 | sidx v1 引用解析 |
| `MiscCoreTest` | 2 | 时间格式化、TS 封装与 PMT 校验 |

运行：`cd app && ./gradlew :app:testDebugUnitTest`

## 模拟器联调（无真实电视时）

`../qa/mock_tv.py` 是一个 Python 实现的 DLNA MediaRenderer（SSDP 描述 + AVTransport + RenderingControl），监听 `8765`。

1. 启动 Android 模拟器（API 35）：

   ```bash
   "$ANDROID_HOME/emulator/emulator" -avd <你的AVD名> -no-window -no-audio -gpu swiftshader_indirect -no-snapshot-load &
   ```

2. 安装并授权：

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   adb shell appops set com.bilicast.overlay SYSTEM_ALERT_WINDOW allow
   adb shell appops set com.bilicast.overlay GET_USAGE_STATS allow
   adb shell pm grant com.bilicast.overlay android.permission.POST_NOTIFICATIONS
   ```

3. 在宿主机启动模拟电视并转发中转端口：

   ```bash
   python3 ../qa/mock_tv.py &
   adb forward tcp:8766 tcp:8766
   ```

4. App 内：免责声明 → 权限 → 首页「启动悬浮球」→ 打开 B 站视频页 → 点悬浮球 → 手动粘贴 `BV1ZfSszkEgj` → 手动添加设备 `10.0.2.2:8765` → 开始投屏。

模拟电视还提供：

- `GET /mode/seekfail` / `GET /mode/normal`：模拟 Seek 无响应 / 恢复正常（验证 seek 失败回滚与锁定）
- `GET /status`：查看当前播放状态
- 日志写入 `/tmp/mock_tv.log`，拉取到的首个分片保存到 `/tmp/dlna_seg0.ts`

## 使用真实账号 / 真实电视

- 真实账号：首页 → 扫码登录（用另一台手机上的 B 站 App 扫码），或「手动粘贴 Cookie」填入浏览器登录后的 `SESSDATA=...; bili_jct=...; DedeUserID=...`。Cookie 只保存在本机，使用 Android Keystore AES-GCM 加密。
- 真实电视：手机与电视同一 Wi-Fi，点「刷新」等待 SSDP 发现，或手动输入电视的 DLNA 描述地址（如 `192.168.1.10:1400`）。
- 部分版权/付费视频服务端会拒绝，应用按 PRD M9 文案如实提示，不做任何绕过。

## 核心链路速览

1. **获取视频**：悬浮球点击 → 透明 `ClipboardBridgeActivity` 读剪贴板 → `LinkParser` 识别 BV / av / ep / b23 → `VideoRepository` 调 Web 接口取标题、分 P、清晰度。
2. **登录态**：网页扫码登录（`qrcode/generate` + `poll`）或手动 Cookie → `SecureStore` AES-GCM 加密 → `nav` 校验账号与大会员状态。
3. **取流**：`/x/player/wbi/playurl`（WBI 签名、`fnval=4048`）→ `QualitySelector` 按账号权益与编码筛选 AVC + AAC 档位。
4. **本地中转**：`RelaySession` 解析 fMP4 init + sidx → 按分片拉取 → `H264AnnexBConverter` / `AdtsFrameBuilder` → `TsMuxer` 封装 MPEG-TS → `HlsPlaylist` 生成 m3u8，经 `http://<手机IP>:8766/s/<token>/index.m3u8` 暴露给电视；CDN 主备地址自动切换，`durl` 渐进 MP4 走代理兜底。
5. **推送与控制**：`SsdpDiscovery` 发现设备 → `DlnaController` 发送 AVTransport / RenderingControl SOAP → `CastSessionController` 状态机（Idle / Resolving / Preparing / Playing / Paused / Seeking / Reconnecting / Disconnected / Ended / Error）驱动面板、进度轮询、seek 回滚与锁定、断连重连。

## 已知限制

见 [`../qa/QA-REPORT.md`](../qa/QA-REPORT.md) 第 4 节：未在多种真实电视/Android 8–14 真机验证；剪贴板真实链接路径需真机确认；无障碍自动识别、分享接收、历史/统计页、换清晰度/换设备保留进度等 P1/P2 能力未实现。
