# 参与贡献

感谢你愿意改进 BiliCast Overlay！这是一个个人自用 / 学习研究性质的小项目，欢迎提交 Issue 与 PR，但请先确认改动符合项目边界。

## 项目边界（重要）

**接受**：兼容性改进（电视/ROM 适配）、转封装健壮性、UI/交互优化、文档修正、单测补充、性能与稳定性修复。

**不接受**：

- 绕过付费内容、大会员权益、版权/地区限制、DRM 的功能
- 修改、注入、Hook 或重打包 B 站官方客户端（含 Xposed / LSPosed 模块）
- 伪造设备身份、批量刷接口、账号池、验证码破解
- 上传任何真实 Cookie、`SESSDATA`、签名 URL、账号信息、抓包中的个人数据或未脱敏截图/日志

贡献代码即表示你同意以 [MIT License](LICENSE) 授权。

## 开发环境

- JDK 17+
- Android SDK Platform 35、Build-Tools、Platform-Tools
- 设置 `ANDROID_HOME`，或在 `app/local.properties` 写入 `sdk.dir`（该文件被忽略，不要提交）

```bash
cd app
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

更详细的工程结构、单测说明与模拟器联调步骤见 [`app/README.md`](app/README.md)。

## 提 Issue

- 请写明：设备型号 / Android 版本 / 电视品牌与型号、复现步骤、预期与实际结果；涉及转封装时附上 `ffprobe` 输出与脱敏后的诊断日志
- **不要**贴出 `SESSDATA`、`bili_jct`、`DedeUserID`、`refresh_token` 等 Cookie 字段或完整的带签名流地址；截图前请打码昵称/头像等个人信息
- 提交前先搜索是否已有同类 Issue

## 提 PR

1. 从 `main` 拉出分支：`fix/xxx`、`feat/xxx`、`docs/xxx`
2. 保持改动聚焦，一个 PR 只做一件事；UI 改动请附修改前后截图
3. 遵循现有代码风格与设计令牌：
   - Kotlin 4 空格缩进，沿用 `BcTokens` / `Bc*` 组件与 `ErrorCatalog` 文案约定
   - 新错误路径必须有中文原因与下一步动作，不返回堆栈或内部细节
   - 不引入不必要的重型依赖；新依赖需说明用途与许可证
4. 补齐或更新对应单测，确保 `./gradlew :app:assembleDebug :app:testDebugUnitTest` 通过
5. 如果改动涉及交互/产品行为，同步更新 `docs/PRD.md`、`design/DESIGN.md` 或 `CHANGELOG.md` 中受影响的部分
6. PR 描述中说明动机、实现要点与验证方式（真机/模拟器/单测）

## 提交信息

推荐使用 Conventional Commits 风格：

```text
feat(cast): 支持 DLNA 设备名称显示
fix(remux): 修正 sidx 解析偏移
docs(readme): 补充模拟器联调步骤
```

## 行为准则

保持友善、就事论事；不讨论与项目无关的敏感话题；尊重不同电视厂商、ROM 与使用场景的差异。
