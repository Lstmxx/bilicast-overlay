# Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 与 [语义化版本](https://semver.org/lang/zh-CN/)。

## [1.1.0] - 2026-12-25

首个公开版本：完成「悬浮球 → 识别视频 → 登录/清晰度 → DLNA 投屏 → 完整控制」端到端闭环。

### Added

- **首次引导**：免责声明、权限引导（悬浮窗 / 通知 / 电池优化 / 使用情况访问）
- **悬浮球**：56dp 四态（空闲 / 加载 / 投屏中 / 异常）、拖拽吸边、不透明度设置、前台 App 检测自动隐藏（可选常驻）
- **视频识别**：透明 `ClipboardBridgeActivity` 读取剪贴板 + 手动粘贴 BV / av / ep / 链接 / 分享文案；支持普通稿件多 P 与番剧分集
- **登录态**：网页扫码登录（`qrcode/generate` + `poll`，180s 倒计时，过期可刷新）与手动粘贴 Cookie；Android Keystore AES-GCM 加密存储；`nav` 校验大会员
- **清晰度选择**：`/x/player/wbi/playurl`（WBI 签名、`fnval=4048`）；1080P60 / 1080P+ / 1080P / 720P / 480P / 360P 的可用性与原因展示；自动选最高可用 AVC
- **纯 Kotlin 本地转封装**：DASH fMP4 → MPEG-TS → HLS（AVC + AAC copy，无 ffmpeg）；`durl` 渐进 MP4 代理兜底；CDN 主备 URL 自动切换
- **DLNA 投屏**：SSDP 发现 + 手动 `IP:端口`；AVTransport / RenderingControl SOAP
- **控制面板**：进度条实时刷新、点按/拖动 seek（松手提交 + 时间气泡）、±10s、暂停/恢复、音量/静音、最小化小条、停止确认；seek 失败回滚、连续 2 次失败锁定、断连重连
- **通知栏**：前台服务常驻媒体通知（播放/暂停、停止、进度）
- **设置 / 关于 / 诊断**：默认清晰度、悬浮球常驻与透明度、退出登录、脱敏日志复制
- **工程化**：Gradle Wrapper、16 个 JVM 单测、GitHub Actions CI、完整设计/架构/PRD/QA 文档与模拟 DLNA 电视 `qa/mock_tv.py`

### Fixed

- 网络请求改为主线程外执行（`suspend` + `Dispatchers.IO`），修复 `NetworkOnMainThreadException`
- 悬浮面板 `SavedStateRegistry` 初始化顺序导致的启动崩溃
- `stsd` 样本表解析偏移错误导致的 `parse video init failed`
- `sidx` 引用解析漏读 `reference_ID` 导致的 `empty sidx`
- PMT `section_length` 多算 4 字节导致的 ffprobe 幽灵流
- CDN 主地址超时拖慢分片拉取；`ByteRangeSource` 缩短连接/读取超时并记忆上次可用源
- `SESSDATA` 被提前 URL 解码导致 Cookie 头非法、`nav` 返回未登录的问题

### Verified

- 16 / 16 单元测试通过
- API 35 模拟器 + `mock_tv.py` 完成 25 项端到端用例
- 年度大会员真实扫码登录后 1080P60 档位可选，转封装分片经 `ffprobe` / `ffmpeg` 校验为 H.264 High 1920×1080@59.94fps + AAC-LC 44.1kHz 立体声，解码 0 错误

### Known Limitations

- 真实电视仅通过模拟渲染器验证；Android 8–14 真机与厂商 ROM 兼容性未覆盖
- 无障碍自动识别、分享接收、历史/统计页、换清晰度/换设备保留进度等 P1/P2 能力未实现

## [1.0.0] - 2026-12-24

- 完成 PRD v1.1、设计稿（46 画板）与架构设计基线
- 搭建 Android 工程，打通取流、转封装与 DLNA 投屏主链路
