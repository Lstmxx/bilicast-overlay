# BiliCast Overlay · 模拟器端到端验证报告（QA）

| 项目 | 内容 |
|---|---|
| 被测应用 | `com.bilicast.overlay`（投屏悬浮球）v1.1.0，debug APK 11 MB |
| 代码位置 | `app/` |
| 验证日期 | 2026-12-25 |
| 验证环境 | macOS arm64 + Android Emulator API 35（`Resizable_Experimental_API_35`，arm64-v8a，1080×2400）；已安装 B 站官方 APK `tv.danmaku.bili` 9.24.0（`iBiliPlayer-bili-learn.apk`） |
| 模拟电视 | `qa/mock_tv.py`（Python DLNA MediaRenderer：SSDP 描述 + AVTransport + RenderingControl），宿主 `127.0.0.1:8765`，模拟器通过 `10.0.2.2:8765` 访问；中转端口 `adb forward tcp:8766 tcp:8766` |
| 单元测试 | 16 / 16 通过（WbiSigner 3、LinkParser 6、QualitySelector 4、SidxParser 1、MiscCore 2） |
| 结论 | **通过**：在模拟器中打开 B 站 App + 投屏 App，完成「悬浮球 → 识别当前视频 → 选清晰度/设备 → 起播 → 进度条/暂停/快进/音量/最小化/停止」全链路；转封装产物经 ffprobe/ffmpeg 校验合法 |

---

## 1. 验收路径（实际执行）

1. 启动投屏 App → 免责声明 → 权限引导（4 项全部「已开启」）→ 首页。
2. 点「启动悬浮球」→ 前台服务启动，悬浮球出现在屏幕右侧（56dp，60% 透明度）。
3. 打开 B 站 App（`tv.danmaku.bili`）→ 进入视频详情页 `BV1ZfSszkEgj`（2027春晚小品《心病》- 烂梗篇）。
4. 悬浮球显示在 B 站页面之上；点击悬浮球 → 拉起透明桥读取剪贴板（模拟器剪贴板为空）→ 展开「投屏到电视」面板并给出空态错误 + 手动粘贴入口。
5. 手动粘贴 `BV1ZfSszkEgj` → 解析并识别 → 真实调用 B 站 Web API（`view` + `wbi/playurl`），展示标题/UP 主/时长/清晰度/设备。
6. 清晰度列表：1080P60 / 1080P+ / 1080P / 720P 均显示「需登录」（未登录），480P 可用并默认选中，360P 可用。
7. 手动输入模拟电视地址 `10.0.2.2:8765` → 添加 → 「模拟客厅电视」被选中 → 点「开始投屏」。
8. 4 阶段进度（获取播放地址 → 准备中转流 → 连接电视 → 开始播放）全部完成 → 进入控制面板。
9. 控制面板：进度条实时刷新、−10s / 暂停 / +10s、音量滑杆、最小化、停止投屏。
10. 模拟电视收到 `SetAVTransportURI` / `Play`，拉取 `index.m3u8`（60 个分片，总时长 299.5s）与 `seg/0.ts`（308 KB）；`ffprobe` 识别为 H.264 High + AAC-LC 48kHz 立体声，`ffmpeg -f null -` 解码无错误。
11. 逐项操作控制：暂停/恢复、点击进度条跳转、+10s、音量 50%→96%、最小化小条、恢复控制面板、停止确认、停止后电视停止且面板关闭。
12. 异常验证：模拟电视忽略 Seek 时，App 2.6s 后回滚并提示「电视无响应，已恢复到 00:31」；连续第 2 次失败进入锁定态「该内容暂不支持跳转，可试试快退/快进 10 秒」，不再发送 Seek。
13. 扫码登录页：真实调用 `qrcode/generate` 生成二维码并显示 180s 倒计时；设置页 / 诊断页（脱敏日志）正常。

---

## 2. 用例与结果

| 编号 | 用例 | 结果 | 证据 |
|---|---|---|---|
| TC-01 | 首次启动免责声明、勾选后可同意 | ✅ | `screens/01-disclaimer.png` |
| TC-02 | 权限引导 4 项状态识别与跳转 | ✅ | 模拟器 appops 授权后 4 项显示「已开启」，可继续进入首页 |
| TC-03 | 首页展示登录态/使用说明/启动按钮 | ✅ | `screens/02-home.png` |
| TC-04 | 前台服务启动 + 悬浮球显示 | ✅ | 窗口 `TYPE_APPLICATION_OVERLAY`，input frame `[933,1154][1080,1301]`；日志 `Overlay: start` |
| TC-05 | B 站 App 详情页上方显示悬浮球；离开 B 站/权限弹窗时自动隐藏 | ✅ | `screens/03-bilibili-detail-with-ball.png`；切到权限弹窗时球隐藏，回 B 站后显示 |
| TC-06 | 点击悬浮球 → 透明桥读剪贴板（空）→ 面板空态 | ✅ | `screens/04-resolve-empty-clipboard.png`，日志 `Clipboard: bridge read: null` |
| TC-07 | 手动粘贴 BV 号 → 真实接口解析视频信息 | ✅ | `screens/05-resolve-success.png`（标题/UP 主/05:00/清晰度） |
| TC-08 | 清晰度可用性与原因（未登录） | ✅ | 1080P60/+/1080P/720P 显示「需登录」，480P 可选 |
| TC-09 | 手动添加 DLNA 设备并选中 | ✅ | `screens/06-device-selected.png`；`GET /description.xml` |
| TC-10 | 开始投屏：DASH init/sidx 解析 + 中转 HLS 生成 | ✅ | 日志 `video ready: segs=60 durMs=299500 track=1 ts=16000`、`audio ready: segs=60 ts=48000 aot=2 sri=3 ch=2` |
| TC-11 | DLNA SetAVTransportURI + Play，模拟电视拉流 | ✅ | `mock_tv.log`：`SET_URI .../index.m3u8`、`PLAYER m3u8 status=200 len=1603`、`seg/0.ts 200` |
| TC-12 | 转封装正确性 | ✅ | `ffprobe-seg0.txt`、`sample-seg0.ts`、`sample-index.m3u8`；H.264 High 634×480@30 + AAC-LC 48k stereo，解码 0 错误 |
| TC-13 | 控制面板进度实时刷新 | ✅ | `screens/07-control-panel.png`，进度随电视端位置推进（00:16 → 02:35…） |
| TC-14 | 暂停 / 恢复 | ✅ | 点「暂停」后 mock `playing=false`，UI 变「播放」；再点恢复 `playing=true` |
| TC-15 | 点击进度条跳转（seek） | ✅ | mock 收到 `Seek target=00:02:29`，位置跳到 149s，UI 显示 02:33/02:35；`screens/08-seek-success.png` |
| TC-16 | 快进 +10s | ✅ | 167.6s → 177s（`Seek target=00:02:57`） |
| TC-17 | 音量滑杆 | ✅ | 点滑杆 96% → mock `SetVolume` → `volume=96` |
| TC-18 | 最小化为小条 / 恢复面板 | ✅ | `screens/09-mini-bar.png`；点小条恢复控制面板 |
| TC-19 | 停止确认 → 停止投屏 | ✅ | `screens/10-stop-confirm.png`；mock 收到 `Stop`，`playing=false, pos=0`，面板关闭回 B 站 |
| TC-20 | seek 失败回滚（第 1 次） | ✅ | `screens/14-seek-rollback.png`：ErrorBar「电视无响应，已恢复到 00:31」[重试][知道了] |
| TC-21 | seek 连续 2 次失败锁定 | ✅ | `screens/15-seek-locked.png`：进度条置灰 + 原因行 + ErrorBar「该内容暂不支持跳转，可试试快退/快进 10 秒」 |
| TC-22 | 扫码登录页生成二维码 + 倒计时 | ✅ | `screens/11-qr-login.png`（真实 `qrcode/generate` 返回的 URL 生成二维码） |
| TC-23 | 设置页（常驻球开关/不透明度/默认清晰度/退出登录） | ✅ | `screens/12-settings.png` |
| TC-24 | 诊断页日志脱敏与复制 | ✅ | `screens/13-diagnostics.png`；日志无 Cookie/签名明文 |
| TC-25 | 单元测试 | ✅ | 16 tests / 0 failures |

---

## 3. 开发过程中定位并修复的问题

| # | 问题 | 修复 |
|---|---|---|
| 1 | 网络请求在主线程执行导致 `NetworkOnMainThreadException` | `BiliApi` 全部改为 `suspend` + `withContext(Dispatchers.IO)` |
| 2 | 悬浮面板 `SavedStateRegistry` 崩溃（`consumeRestoredStateForKey only after super.onCreate`） | `OverlayOwner` 改用 `SavedStateRegistryController.performRestore(null)` |
| 3 | `stsd` 样本表解析偏移错误（漏掉 entry_count 4 字节）导致 `parse video init failed` | 改为 `stsd.payloadStart + 8` |
| 4 | `sidx` 解析漏读 `reference_ID` 导致 `empty sidx` | 补齐 4 字节偏移 |
| 5 | PMT `section_length` 多算 4 字节导致 ffprobe 出现幽灵流（PID 0x1BE5） | 改为 `5 + 4 + streams*5 + 4 = 23`，ffprobe 仅剩 2 条合法流 |
| 6 | CDN 主地址（`edge.mountaintoys.cn:4483`）连接/读取超时导致每片等待 15s+ | `ByteRangeSource` 超时缩短为 connect 3s / read 5s，并记忆上次成功 URL（自动切到 `bilivideo.com` 备选源） |
| 7 | `adb reverse` 占用设备 8766 端口导致 relay `EADDRINUSE` | 测试改用 `adb forward tcp:8766 tcp:8766`（应用侧仍监听 8766） |

---

## 4. 已知限制与未覆盖项

1. **真实账号登录与 1080P60 已验证**（见 §6）：通过真实扫码登录（年度大会员）后，1080P60 档位可选并实测输出 1920×1080@59.94fps H.264 + AAC 分片；未登录态仍只下发 480P/360P（符合服务端行为）。
2. **剪贴板真实链接路径未在模拟器注入**：`adb shell cmd clipboard` 在 API 35 不可用，剪贴板桥只验证了「读取空剪贴板 → 空态 → 手动粘贴」；真机「分享→复制链接→点球」路径需实机确认。
3. **DLNA 电视为模拟渲染器**：`mock_tv.py` 实现了标准 AVTransport/RenderingControl 交互；不同品牌真实电视的 seek 精度、HLS/MPEG-TS 兼容性仍需实机验证（PRD Q-13/Q-16）。
4. **P1/P2 未实现**：无障碍自动识别、分享接收、历史记录页、本地统计页、换设备/换清晰度保留进度、倍速、通知栏大图样式、`refresh_token` 自动续期。
5. **seek 拖动**：自动化验证了点击跳转；拖动手势与时间气泡已在代码实现（`BcProgressBar`），未做自动化手势测试。
6. **测试设备**：仅验证 API 35 arm64 模拟器；未验证 Android 8–14 与厂商 ROM 后台保活差异。

---

## 5. 复现步骤

```bash
# 1) 构建
cd app
ANDROID_HOME=~/Library/Android/sdk gradle :app:assembleDebug :app:testDebugUnitTest

# 2) 启动模拟器（本机已有 AVD）
~/Library/Android/sdk/emulator/emulator -avd Resizable_Experimental_API_35 -no-window -no-audio -gpu swiftshader_indirect -no-snapshot-load &

# 3) 安装并授权
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell appops set com.bilicast.overlay SYSTEM_ALERT_WINDOW allow
adb shell appops set com.bilicast.overlay GET_USAGE_STATS allow
adb shell pm grant com.bilicast.overlay android.permission.POST_NOTIFICATIONS

# 4) 启动模拟电视（宿主）+ 端口转发
python3 ../qa/mock_tv.py &
adb forward tcp:8766 tcp:8766

# 5) 启动 App → 启动悬浮球 → 打开 B 站视频页 → 点悬浮球 → 手动粘贴 BV1ZfSszkEgj → 添加设备 10.0.2.2:8765 → 开始投屏
```


---

## 6. 大会员登录与 1080P60 验证（2026-12-25 16:42–16:49）

| 项 | 结果 |
|---|---|
| 扫码登录 | 真实二维码（截图见 `screens/18-qr-login-v2.png`）由用户用 B 站 App 扫码确认；`poll` 返回 `code=0`，`Set-Cookie` + `data.url` 落盘（Keystore AES-GCM 加密） |
| 登录态修复 | 发现 `saveFromQuery` 对 `SESSDATA` 做了 URL 解码导致 Cookie 头非法、`nav` 返回未登录；改为保留原始 percent-encoding（并兼容修复旧值）、`BiliApi` 显式注入 `Cookie` 头；修复后重启 App 仍为已登录 |
| 首页展示 | 用户昵称（已脱敏）+「年度大会员」徽标 + 退出按钮（`screens/16` 同批截图） |
| 1080P60 档位 | 视频 `BV1kJ411d7i6`（1080p 60帧视频测试）：`自动 · 最高可用 1080P60`，1080P60 / 1080P+ / 1080P / 720P / 480P 全部可用（不再显示「需登录/需大会员」），开始按钮「开始投屏 · 1080P60」（`screens/16-resolve-1080p60-vip.png`） |
| 投屏 | 4 阶段完成，控制面板显示 `1080P60 · AVC`（`screens/17-control-1080p60-vip.png`）；relay 生成 32 个分片（总时长 158.6s），音频轨道 track=2 / timescale=44100 / AAC-LC stereo 解析正确 |
| 分片校验 | `sample-1080p60-seg0.ts`（411 KB）：H.264 High **1920×1080 @ 60000/1001 fps** + AAC-LC 44100Hz 立体声；`ffmpeg -f null -` 解码 0 错误（`ffprobe-1080p60-seg0.txt`） |
| 控制 | 1080P60 会话中 seek（`Seek 00:01:19` → 位置 79s→83.6s）、暂停（playing=false）、恢复（playing=true）均生效 |
| 另一视频 | `BV1ZfSszkEgj` 大会员自动选择 `1080P+`（1426×1080@30fps，源视频未提供 1080P60），解码 0 错误，说明自动档位选择正确 |
