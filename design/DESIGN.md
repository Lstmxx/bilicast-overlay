# DESIGN.md — B 站投屏悬浮窗助手（BiliCast Overlay）

> 版本 v1.0 · 设计系统专家：彩格调（Cai） · 对应 PRD v1.1
> 画板基准：**412 × 915 dp**（1dp = 1px 绘制），简体中文，Android 手机
> 下游消费者：原型构建师（HTML/CSS）、质检评审

---

## 0. 选型结论（Design System Decision）

**最终选定：Linear（深色精密工具语言）为骨架，融合 Vercel 的单色浅色文档面语法；强调色替换为青绿 `#2DD4BF`。**

**评估过的候选（71 套库内）**

| 方案 | 设计系统 | 匹配度 | 特征 | 结论 |
|------|---------|--------|------|------|
| **A** | **Linear** | ★★★★★ | 近黑分层表面、1px 发丝描边、紧凑栅格、单一强调色、无装饰渐变、等宽数字文化 | **选定**。深色层叠 + 发丝边是「悬浮在视频之上」唯一不靠阴影也能分层成功的语法；控制面板一屏不滚动需要的高信息密度；克制到近乎冷淡，天然反 AI 感 |
| B | Raycast | ★★★★☆ | 深色 + 强毛玻璃 + 高饱和强调 + 命令面板 | 不选：为 27 寸近距桌面设计，信息密度与字号对 2m 沙发视距偏小；毛玻璃 + 高饱和在暗客厅里发亮、抢视频画面；它是「桌面启动器」不是「叠加层」 |
| C | Vercel | ★★★★☆ | 纯黑白几何、绝对单色、锐利 | 不选（仅取其浅色文档面语法）：黑白几何过于冷硬、缺状态语义色位；没有悬浮层语言，做不出 60% 不透明贴边球的"存在感克制" |
| — | Supabase | ★★★☆☆ | 深色 + 绿色强调 | 排除：绿色强调与青绿主色抢位，语义混淆 |
| — | Sentry / Cursor / X.AI | ★★☆☆☆ | 紫 / 暖灰 AI 感 | 排除：紫色系直接违反禁令；AI 暖灰与工具属性不符 |
| — | Default (Neutral Modern) | ★★★☆☆ | 中性安全 | 排除：安全但无记忆点，且无暗色控制面语法可借 |

**关于 Linear 的紫色**：Linear 品牌强调是紫 `#5E6AD2`。**只取它的结构语法（表面层叠 / 发丝描边 / 排版 / 间距 / 单强调色策略），明确弃用其紫色**，替换为项目青绿。这是本次定制中最关键的一次替换——保留紫色会直接落入「AI 感紫色渐变」的禁区。

**对分析师提议的表态：采纳双表面 + 青绿主色，但修正三点。**

| 分析师提议 | 我的裁决 | 理由 |
|---|---|---|
| 双表面（覆盖层深 / 配置页浅） | **采纳，但划定唯一判定标准**：「是否与视频画面共存」 | 覆盖层永远深色且**不跟随系统主题**（暗客厅里亮面板就是手电筒）；全屏页浅色，可跟随系统切深色变体 |
| 青绿 `#2DD4BF` 主色 | **采纳，但拆成三档**：`#2DD4BF`（深色表面用）/ `#0F766E`（浅色表面用）/ `#06231F`（青绿填充上的文字） | `#2DD4BF` 在白底上对比度只有 1.9:1，**直接用在浅色页会不可读**。浅色页必须换 `#0F766E`（5.5:1） |
| 配置页浅色 | **采纳但禁止纯白大面积**：页面底 `#F3F5F5`，仅卡片 `#FFFFFF` | 纯白 `#FFFFFF` 在暗环境全屏闪白；`#F3F5F5` 保留「文档感」同时降亮度 |
| B 站粉仅作点缀 | **采纳，并加硬约束**：粉只出现在 2 处（来源徽标 / 会员徽标），面积 < 5%，**不得用于任何可点击控件、进度、选中态** | 粉色一旦进入交互态，用户会误以为是 B 站官方功能 |
| 动效 ≤ 250ms | **采纳，收窄为 ≤ 220ms**（面板进出 180–220ms，反馈 120ms） | 悬浮层在视频之上，慢一帧都是干扰 |

---

## 1. Visual Theme

**Philosophy**: 一个看得见、听得懂、绝不撒谎的遥控器——它浮在画面之上，但从不假装自己是画面的一部分。

**Direction**: `tech-utility`（骨）× `modern-minimal`（配置面）· 深色精密工具 · 零装饰

**Personality**: 克制、诚实、可解释、不喧哗。像一台好用的仪器面板，而不是一个想讨好你的 App。

**Visual coordinates（5 大视觉学派定位）**
- 覆盖层（悬浮球 / 投屏面板 / 控制面板 / 进度浮层 / 小条 / Toast / 通知）：**Tech Utility 偏 Modern Minimal**。深色、发丝描边、等宽数字、信息密度高但留白清楚。**不做**终端霓虹、不做扫描线、不做数据表格堆叠（客厅场景不需要工程师审美）。
- 全屏配置页（免责声明 / 权限 / 首页 / 扫码 / 设置 / 历史 / 诊断 / 统计）：**Modern Minimal**。浅色纸面、单色层级、一个强调色、严格栅格。

**Reference**: Linear 的深色表面分层与发丝描边、Vercel 的浅色单色文档排版、Android 13+ 系统媒体通知的克制信息层级。

**Three physical facts that drive every decision**
1. **暗客厅**：环境光 < 5 lux。深色面板用 `#141B1C` 而非纯黑 `#000000`——纯黑会在 OLED 上产生"贴片感"和边界误判；浅色页禁用纯白大面积。
2. **2 米沙发距离**：关键信息（时间码、标题、主按钮文字）≥ 15sp，时间码 15sp/500 等宽，主按钮 56dp 高。
3. **单手拇指**：所有高频控件落在屏幕下 45%（控制面板的主按钮区在面板最底部）；悬浮球默认在右侧中部（y ≈ 40% 屏高），不遮 B 站底部导航与播放控制区。

---

## 2. Color Palette

### 2.0 使用规则（先读这条）

- 所有组件**只允许引用语义变量**（`--bc-text-1` / `--bc-card` / `--bc-accent-text` …），**禁止在组件里写死 HEX**。
- 语义变量由两个作用域类解析：`.ov`（覆盖层，深色）与 `.pg`（全屏页，浅色）。同一个 `.bc-btn.is-primary` 放进 `.ov` 是青绿底黑字，放进 `.pg` 是深青底白字——**这是双表面唯一正确的实现方式**。
- 对比度标注基准：覆盖层以 `#141B1C`（`--bc-ov-s1`）为底；浅色页以 `#FFFFFF` 卡片 / `#F3F5F5` 页面底为底。

### 2.1 品牌与强调色

| Token | HEX | 用途 | 对比度 |
|-------|-----|------|--------|
| `--bc-accent` | `#2DD4BF` | **仅深色表面**：进度填充、激活描边、链接、悬浮球投屏中描边、主按钮底 | 9.8:1 on `#141B1C` ✓ |
| `--bc-accent-press` | `#14B8A6` | 按下态 / 拖动中 / 选中底 | 7.3:1 on `#141B1C` ✓ |
| `--bc-accent-ink` | `#0F766E` | **仅浅色表面**：强调文字、图标、主按钮底、选中态 | 5.5:1 on `#FFF` ✓ / 4.9:1 on `#F3F5F5` ✓ |
| `--bc-accent-soft` | `rgba(45,212,191,.14)` | 胶囊/提示/选中行底色（深色表面）；浅色表面用 `rgba(15,118,110,.10)` | 非文字 |
| `--bc-accent-on` | `#06231F` | 青绿填充之上的文字 | 8.7:1 on `#2DD4BF` ✓ |
| `--bc-bili-pink` | `#FB7299` | **仅 2 处**：来源徽标、大会员徽标（< 5% 面积） | 6.5:1 on `#141B1C` ✓（浅色底禁用） |
| `--bc-bili-pink-soft` | `rgba(251,114,153,.16)` | 徽标底（深色表面） | — |
| `--bc-bili-pink-ink` | `#A81C48` | 徽标文字（浅色表面，配 `#FCE4EC` 底） | 6.0:1 ✓ |

### 2.2 覆盖层（深色）表面 — `.ov`

| Token | HEX | 用途 | 对比度 |
|-------|-----|------|--------|
| `--bc-ov-s0` | `#0D1213` | 最深：小条底、悬浮球底、通知卡底 | — |
| `--bc-ov-s1` | `#141B1C` | **面板主体**（bottom sheet 底） | 基准 |
| `--bc-ov-s2` | `#1C2526` | 面板内卡片 / 输入框 / 次级按钮 / 气泡 | — |
| `--bc-ov-s3` | `#263131` | 悬停 / 激活 / 选中项底 / 分割 | — |
| `--bc-ov-border` | `rgba(255,255,255,.08)` | 发丝描边（默认） | — |
| `--bc-ov-border-strong` | `rgba(255,255,255,.14)` | 强调描边（输入框、次按钮、卡片激活） | — |
| `--bc-scrim` | `rgba(0,0,0,.62)` | 压暗 B 站底图（全屏覆盖层） | — |
| `--bc-ov-text-1` | `#F2F5F5` | 主文字 / 时间码 / 标题 | 15.6:1 ✓ |
| `--bc-ov-text-2` | `#A9B6B5` | 次文字 / 总时长 / 辅助说明 | 8.2:1 ✓（**≥7:1**） |
| `--bc-ov-text-3` | `#7C8A8A` | 三级文字 / 元信息 / 不可用原因 | 4.8:1 ✓ |
| `--bc-ov-text-dis` | `#5E6B6B` | 置灰文字（仅配合原因文案使用） | 3.1:1（禁用态豁免） |
| `--bc-ov-track` | `rgba(255,255,255,.16)` | 进度/滑杆轨道 | — |
| `--bc-ov-track-off` | `#465152` | 置灰轨道（不可 seek / 断连） | — |

### 2.3 全屏页（浅色）表面 — `.pg`

| Token | HEX | 用途 | 对比度 |
|-------|-----|------|--------|
| `--bc-pg-bg` | `#F3F5F5` | 页面底（**禁止 `#FFFFFF` 铺满**） | — |
| `--bc-pg-card` | `#FFFFFF` | 卡片 / 列表容器 | — |
| `--bc-pg-sunken` | `#EAEFEF` | 凹陷区：日志块、输入框、分组底 | — |
| `--bc-pg-border` | `#E3E9E9` | 卡片描边 / 分割线 | — |
| `--bc-pg-border-strong` | `#CDD8D8` | 输入框 / 次按钮描边 | — |
| `--bc-pg-text-1` | `#0E1514` | 标题 / 正文 | 18.5:1 ✓ |
| `--bc-pg-text-2` | `#4A5858` | 次文字 / 副标题 | 7.4:1 ✓ |
| `--bc-pg-text-3` | `#637373` | 元信息 / 说明 | 5.0:1 ✓ |
| `--bc-pg-text-dis` | `#9AA6A6` | 置灰文字 | 2.6:1（禁用态豁免） |
| `--bc-pg-track` | `#DFE6E6` | 浅色页滑杆轨道 | — |

### 2.4 语义色（双表面）

| 语义 | 深色表面（文字/图标） | 浅色表面（文字/图标） | 填充 | 用途 |
|------|---------------------|---------------------|------|------|
| Success | `#4ADE80` 9.8:1 | `#15803D` 5.0:1 | `rgba(74,222,128,.12)` / `rgba(21,128,61,.10)` | seek 成功、投屏成功、连接正常 |
| Warning | `#F2B33D` 9.2:1 | `#7A5300` 6.4:1 | `rgba(242,179,61,.12)` / `rgba(122,83,0,.10)` | 降级、可继续的异常、会员档位受限 |
| Danger | `#FF6B6B` 6.2:1 | `#C0364D` 5.4:1 | `rgba(255,107,107,.10)` / `rgba(192,54,77,.08)` | 失败、断连、停止 |
| Danger solid | `#C93038` + 白字 5.3:1 | 同 | — | 「停止投屏」确认按钮 |
| Info | `#2DD4BF`（同 accent） | `#0F766E` | `--bc-accent-soft` | 中性提示、原因说明 |

> **注意**：accent 是青（hue≈175），success 是绿（hue≈145）。二者色相接近，**所以成功/失败/警告状态一律「图标 + 文字 + 颜色」三重编码，禁止只靠颜色**。

### 2.5 状态专用色（进度条 7 态）

| 状态 | 轨道 | 填充 | 时间码 | 说明 |
|------|------|------|--------|------|
| normal | `--bc-ov-track` | `--bc-accent` | 左 `text-1` / 右 `text-2` | — |
| dragging | `--bc-ov-track` | `--bc-accent` | 左 `--bc-accent`（目标值） | thumb 放大 + 气泡 |
| seeking | `--bc-ov-track` | `--bc-accent` 80% | 左 `--bc-accent` | 目标位 2dp 脉冲段 |
| success | 同 normal | `--bc-accent` | 200ms 内短暂 `--bc-accent` 后回 `text-1` | + Toast |
| rollback | 轨道描边 `--bc-warning` 300ms | `--bc-accent` 回弹 | 回 `text-1` | + ErrorBar |
| locked | `--bc-ov-track-off` | `#465152` | **保持 `text-2`（8.2:1）** | 只灰轨道与交互，不灰文字 |
| offline | `#2A3232` | `#465152` | **保持 `text-2`** | 整条 `opacity:.55` 仅作用于轨道/填充层，文字层不动 |

---

## 3. Typography

### 3.1 Font Stacks（**零外部依赖，禁止 CDN / @font-face 远程**）

```css
--bc-font-sans: "HarmonyOS Sans SC","PingFang SC","Noto Sans SC",
                "Source Han Sans SC","Roboto",system-ui,-apple-system,sans-serif;
--bc-font-num:  ui-monospace,"SF Mono","Roboto Mono",Menlo,
                "HarmonyOS Sans SC",monospace;
```

- **中文正文**用 `--bc-font-sans`。Android 真机命中 HarmonyOS Sans SC（华为）/ Roboto + Noto（原生）；原型在 macOS 命中 PingFang SC。**不加载任何网络字体**。
- **数字（时间码、百分比、进度、统计、日志）** 一律用 `--bc-font-num`，并强制 `font-variant-numeric: tabular-nums; font-feature-settings:"tnum" 1;`——进度每 1–2 秒刷新时数字不能左右抖。
- 中文与数字混排（如「已跳转到 12:34」）：数字片段单独 `span.bc-num`，不要整句切等宽。

### 3.2 Scale（Android dp/sp 口径，原型 1sp = 1px）

| Token | Size | Weight | Line-height | Letter-spacing | 用途 |
|-------|------|--------|-------------|----------------|------|
| `--bc-fs-display` | 28 | 700 | 1.25 | 0 | 启动页主标、统计大数字（等宽） |
| `--bc-fs-h1` | 22 | 600 | 1.3 | 0 | 页面标题（免责声明、设置大标题、首页问候） |
| `--bc-fs-h2` | 18 | 600 | 1.35 | 0 | 卡片标题、分组标题 |
| `--bc-fs-h3` | 17 | 600 | 1.4 | 0 | 面板标题（bottom sheet header） |
| `--bc-fs-h4` | 16 | 600 | 1.4 | 0 | 列表项标题强调、错误条标题 |
| `--bc-fs-body` | 15 | 400 | 1.55 | 0 | 正文、按钮文字、列表项标题、单选标签 |
| `--bc-fs-sm` | 13 | 400 | 1.5 | 0 | 辅助说明、副标题、气泡、错误条正文 |
| `--bc-fs-label` | 12 | 500 | 1.4 | .02em | 分组标签、状态胶囊、徽标 |
| `--bc-fs-cap` | 11 | 400 | 1.35 | .02em | 角标、通知副行、设备名（小条） |
| `--bc-fs-time` | 15 | 500 | 1.2 | .01em | **控制面板时间码**（mono / tabular） |
| `--bc-fs-time-sm` | 11 | 500 | 1.2 | .01em | 小条 / 通知栏时间（mono） |
| `--bc-fs-stat` | 28 | 700 | 1.1 | 0 | 统计数字（mono） |

### 3.3 排版硬规则

1. 时间码格式：`mm:ss` / `h:mm:ss`，**等宽、不换行、不缩字号**；`white-space:nowrap` + 容器 `min-width:44px`。
2. 视频标题：最多 1 行（控制面板内 `text-overflow:ellipsis`），2 行（投屏面板内 `-webkit-line-clamp:2`）。**禁止因标题长短导致面板高度跳动**——标题区固定 1 行高度（22dp）。
3. 免责声明正文：15sp / 1.75 行高，段间距 12dp，`max-width: 38em`。长文页不做居中，左对齐。
4. 数字不参与中文行高计算：`line-height:1.2` 的数字块垂直居中对齐相邻文字基线。
5. 不设 `font-weight:300`（暗底细体在暗环境糊）；不用 `font-style:italic`（中文斜体是伪斜）。

---

## 4. Component Styles

> 通用：所有可点元素最小触控目标 **48×48dp**（视觉可小于此，用透明 padding / 伪元素扩展）；相邻可点目标间距 ≥ 8dp；所有交互态覆盖 `:active` / `[disabled]` / `.is-loading`。

### 4.1 按钮 Button（`.bc-btn`）

基础：`height:48px; padding:0 20px; border-radius:12px; font:600 15px/1 var(--bc-font-sans); display:inline-flex; align-items:center; justify-content:center; gap:8px;` 全宽按钮用 `.bc-btn.is-block`（在 sheet 内 `width:100%`，控制面板主操作 56px 高）。

| 变体 | 类 | 深色表面 `.ov` | 浅色表面 `.pg` | 状态 |
|------|----|---------------|----------------|------|
| Primary | `.is-primary` | bg `--bc-accent` / 文字 `--bc-accent-on` | bg `--bc-accent-ink` / 文字 `#FFF` | press: bg `--bc-accent-press` + `transform:scale(.985)`；loading: 文字换成 16dp 环形 spinner + 文案保留（`正在跳转…`）；disabled: bg `rgba(255,255,255,.06)` / 文字 `--bc-text-dis` |
| Secondary | `.is-secondary` | bg `rgba(255,255,255,.06)` + 1px `--bc-border-strong` / 文字 `--bc-text-1` | bg `#FFF` + 1px `--bc-pg-border-strong` / 文字 `--bc-text-1` | press: bg `--bc-ov-s3`；disabled 同上 |
| Ghost | `.is-ghost` | 透明 bg / 文字 `--bc-text-2` | 透明 / 文字 `--bc-text-2` | press: bg `rgba(255,255,255,.06)`；用于「稍后再说」「取消」「知道了」 |
| Danger | `.is-danger` | bg `rgba(255,107,107,.10)` + 1px `rgba(255,107,107,.30)` / 文字 `#FF6B6B` | bg `rgba(192,54,77,.08)` + 1px `rgba(192,54,77,.28)` / 文字 `#C0364D` | 用于「停止投屏」入口、面板内破坏性动作 |
| Danger solid | `.is-danger-solid` | bg `#C93038` / 文字 `#FFF` | 同 | 仅用于「停止投屏？」确认面板的确认键 |

**Disabled with reason（强制规范）**：置灰按钮**必须**在同一容器内附带原因文案，二者绑定为 `.bc-btn-reason` 组。

```html
<div class="bc-btn-reason">
  <button class="bc-btn is-primary is-block" disabled aria-describedby="r1">开始投屏</button>
  <p class="bc-reason" id="r1">当前未登录，登录后才能获取清晰度权益</p>
</div>
```
`.bc-reason`：`font:400 12px/1.4; color:var(--bc-text-3); margin-top:8px; text-align:center;` 前置 12dp info 线性图标。**没有原因文案的 disabled 视为缺陷**（见 §7）。

### 4.2 卡片 Card（`.bc-card`）

- 深色：`background:var(--bc-card) #1C2526; border:1px solid var(--bc-border); border-radius:14px; padding:16px; box-shadow:none;`
- 浅色：`background:#FFF; border:1px solid var(--bc-pg-border); border-radius:14px; padding:16px; box-shadow:var(--bc-shadow-card);`
- **禁止**左彩边（`border-left:3px solid`）、禁止渐变底、禁止卡片内再套卡片超过 1 层。
- 卡片内标题 `--bc-fs-h4`，副文 `--bc-fs-sm` / `--bc-text-2`，行距 8dp。

### 4.3 列表项 Row（`.bc-row`）

`min-height:56px; padding:14px 16px; display:flex; align-items:center; gap:12px;`
- 结构：`[20dp 前导图标] [标题 15sp + 副标题 13sp] [尾部：值/箭头/开关]`。
- 标题 `--bc-text-1`，副标题 `--bc-text-2`，尾部值 `--bc-fs-sm` `--bc-text-3`（等宽若为数字）。
- 分割线：`1px solid var(--bc-border)`，**左缩进 52px**（避开图标列），最后一行不画。
- 整行可点：`cursor:pointer` + `:active{background:var(--bc-ov-s3)}`；不可点行禁止 hover 态。
- 权限引导页 4 行：`[图标] [权限名 15sp + 用途说明 13sp] [状态胶囊] [去开启 按钮 40dp 高]`。已授权时状态胶囊 = success「已开启」，按钮变 ghost「已完成」并禁用（带原因："已授权，无需重复操作"→ 可省略，因为状态胶囊已表达，**此处置灰可豁免原因文案**，但胶囊文案必须写「已开启」）。

### 4.4 单选 / 分段选择器 Radio & Segmented

**Radio（`.bc-radio`）**：行高 52dp，左侧 20dp 圆环（1.5px `--bc-border-strong`），选中 = 2px `--bc-accent` 环 + 中心 8dp 实心点；右侧文字 15sp + 可选副标（`--bc-fs-sm` `--bc-text-3`，如「需大会员」用 warning 色 `#F2B33D` 而非粉色）。**单选行右侧放权益徽标（大会员）时使用 `--bc-bili-pink-soft` 底 + `--bc-bili-pink` 字 11sp**。
- 不可用档位（未开通大会员）：整行 `opacity:.5` + 副标写「需大会员」，**点击不弹窗、不跳转**，点击时行下方展开一行 12sp 原因文案「当前账号未开通大会员，已为你选择 1080P」。
- 选中态不得只靠颜色：环+实心点双重变化。

**Segmented（`.bc-seg`）**：容器 `height:36px; padding:3px; border-radius:10px; background:rgba(255,255,255,.05); display:flex;` 每项 `flex:1; border-radius:8px; font:500 13px;` 选中项 `background:var(--bc-card); color:var(--bc-text-1); box-shadow:0 0 0 1px var(--bc-border-strong);` 未选中 `color:var(--bc-text-2)`。用于「显示范围：仅 B 站前台 / 始终显示」「默认清晰度：自动 / 固定」。

### 4.5 滑杆 Slider（`.bc-slider`）— 音量 / 悬浮球不透明度

- 轨道：高 4dp，`background:var(--bc-track)`，圆角 2dp；已填段 `var(--bc-accent)`。
- Thumb：18dp 圆，`background:#F2F5F5; box-shadow:0 0 0 2px var(--bc-accent), 0 2px 6px rgba(0,0,0,.4)`；拖动中 22dp + 外圈 `0 0 0 8px rgba(45,212,191,.18)`。
- **热区**：高度 44dp（透明 padding 上下各 20dp），宽度撑满。
- 右侧数值：`--bc-font-num` 13sp `--bc-text-2`，`min-width:40px`，右对齐（`60%`）。
- 音量滑杆：左 20dp 音量图标（点击 = 静音/恢复，**静音前记住原音量**），右 40dp 静音按钮（`.bc-iconbtn`）；静音时轨道填充变 `--bc-text-3`，数值显示「已静音」。
- 不透明度滑杆：0–100%，实际有效范围 **30%–100%**（低于 30% 视为不可见），步进 5%，拖动时右侧实时显示 `60%`，**悬浮球实时跟随**（`opacity` 直接绑定）。
- 滑杆被置灰（电视不支持音量）：轨道 `--bc-ov-track-off`，填充 `#465152`，无 thumb，下方一行原因「这台电视不支持手机调音量，请用电视遥控器」。

### 4.6 开关 Switch（`.bc-switch`）

`44×24dp`，轨道圆角 12dp；关：`background:rgba(255,255,255,.14)`（浅色 `#C9D2D2`），thumb 20dp 白色居中偏左；开：`background:var(--bc-accent)`（浅色 `var(--bc-accent-ink)`），thumb 偏右。过渡 120ms。整行可点（点击行 = 切换）。**开关不做 loading 态**——若操作需要异步，切换后立即反映并在行副标显示结果。

### 4.7 状态胶囊 Pill（`.bc-pill`）

`height:22px; padding:0 8px; border-radius:999px; font:500 11px/22px; display:inline-flex; align-items:center; gap:6px;` 前置 6dp 圆点。

| 变体 | 深色表面 | 语义 |
|------|---------|------|
| `.is-casting` | bg `rgba(45,212,191,.14)` / 字 `#2DD4BF` / 点 `#2DD4BF` | 正在投屏、已连接 |
| `.is-warn` | bg `rgba(242,179,61,.14)` / 字 `#F2B33D` | 降级中、同步延迟 |
| `.is-danger` | bg `rgba(255,107,107,.14)` / 字 `#FF6B6B` | 已断开、失败 |
| `.is-neutral` | bg `rgba(255,255,255,.08)` / 字 `--bc-text-2` | 空闲、已暂停 |
| `.is-source` | bg `--bc-bili-pink-soft` / 字 `--bc-bili-pink` | **「B 站」来源徽标**（唯一允许用粉的控件级元素，不可点） |
| `.is-member` | bg `--bc-bili-pink-soft` / 字 `--bc-bili-pink` | **「大会员」徽标**（不可点） |

### 4.8 Toast（`.bc-toast`）

- 位置：面板内底部上方 16dp（或屏幕底部 safe-area + 96dp），水平居中。
- 样式：`max-width:320px; padding:10px 14px; border-radius:12px; background:rgba(35,45,46,.96); backdrop-filter:blur(20px) saturate(120%); border:1px solid var(--bc-ov-border); font:400 13px/1.45; color:var(--bc-ov-text-1); box-shadow:var(--bc-shadow-toast);`
- 入场 160ms `translateY(8px)+opacity 0→1`，出场 120ms；成功类 1.5s 自动消失（seek 成功：`已跳转到 12:34`），中性 2.5s。
- **Toast 只承载「成功 / 中性」反馈。任何失败必须走 ErrorBar（含原因 + 动作），禁止用 Toast 报错。**
- 同一时刻最多 1 条，新替旧。

### 4.9 底部面板 Bottom Sheet（`.bc-sheet`）

- 容器：`position:fixed; left:0; right:0; bottom:0; border-radius:20px 20px 0 0; background:var(--bc-ov-s1); border-top:1px solid var(--bc-border); box-shadow:var(--bc-shadow-sheet); padding:8px 16px calc(16px + env(safe-area-inset-bottom)); max-height:88vh; overflow-y:auto;`
- 毛玻璃：`backdrop-filter:blur(20px) saturate(120%)`；**降级**：`@supports not ((backdrop-filter:blur(1px)) or (-webkit-backdrop-filter:blur(1px))){ .bc-sheet{background:rgba(20,27,28,.97)} }`（不支持时用 97% 实色，视觉几乎无差）。
- 抓手：`36×4dp; border-radius:2px; background:rgba(255,255,255,.22); margin:0 auto 8px;`
- Header：`height:48px; display:flex; align-items:center; justify-content:space-between;` 标题 `--bc-fs-h3`；关闭按钮 40dp 图标按钮（`.bc-iconbtn`，20dp × 图标，`--bc-text-2`）。
- 内部分隔：`1px solid var(--bc-border)`，上下各 12dp。
- 高度策略：投屏面板 `auto`（约 560dp）；控制面板 `auto`（约 470dp，**必须一屏可见：不滚动即可拖进度 + 暂停 + 调音量 + 停止**）；确认类面板 `auto`（约 240dp）。
- 动效：入场 `translateY(12px) → 0` + `opacity`，**200ms** `cubic-bezier(.2,.8,.2,1)`；收起 160ms；scrim `rgba(0,0,0,0)` → `--bc-scrim` 180ms。**总时长 ≤ 220ms**。
- 关闭：点 scrim、点 ×、返回手势；**面板打开时返回键优先收面板**（原型在画板上标注）。

### 4.10 悬浮球 Floating Ball（`.bc-ball`）— 56dp / 默认不透明度 60%

```
56×56dp 圆形；position:fixed；默认 right:6dp；top:40%；
background:rgba(13,18,19,.88)；border:1px solid rgba(255,255,255,.14)；
box-shadow:var(--bc-shadow-ball)；
整体 opacity:.60（非交互 3s 后 → .36；拖动中 → .85；面板展开时 → .90）；
内部图标 24dp 线性 SVG，stroke-width 1.75。
```

四态（`data-state`）：

| 态 | data-state | 视觉 | 说明 |
|---|---|---|---|
| 空闲 | `idle` | 中性图标 `#F2F5F5`，无环 | 默认 |
| 加载中 | `loading` | 图标换 20dp 环形 spinner（`--bc-accent`，270° 弧，900ms 线性旋转） | 点击后识别视频中，≤200ms 切换 |
| 投屏中 | `casting` | 1.5dp `--bc-accent` 描边环 + 图标 `--bc-accent` + 右上 10dp 实心圆角标（`--bc-accent`，2dp `#0D1213` 描边） | 高亮 + 小角标；**这是投屏中的唯一视觉标志** |
| 异常 | `error` | 中性图标 + 右上 16dp 角标（`#F2B33D` 底 + `!` 10sp 700 `#1A1200`） | 感叹号角标，点击进面板看原因 |

- 角标定位：`top:-2px; right:-2px`。
- 长按 500ms：展开快捷菜单（`.bc-menu`，radius 14，bg `#1C2526`，3 行：隐藏悬浮球（本次）/ 打开设置 / 结束投屏），菜单出现在球左侧 8dp，宽度 168dp。
- 拖拽：跟手 0 延迟；松手吸附最近边（动画 180ms）；贴边后距屏幕边 6dp；位置记忆。
- 隐藏：无动画直接消失，恢复入口在通知栏与桌面图标。
- **不透明度作用在整球**（含角标），不要在内部再叠半透明。

### 4.11 通知栏媒体通知（`.bc-notif`）

原型中作为独立画板，画成系统通知卡片（宽 380dp，左右各 16dp 屏边距）：

- `border-radius:16px; background:#1A2122; border:1px solid var(--bc-ov-border); padding:12px 14px;`
- 行 1：`14dp 小图标（--bc-accent）+ 「正在投屏 · 客厅电视」12sp --bc-text-2`（右对齐时间「现在」11sp `--bc-text-3`）。
- 行 2：标题 14sp/500 `--bc-text-1`，单行省略。
- 行 3：2dp 进度条（`--bc-ov-track` + `--bc-accent`）+ 时间 `11sp mono --bc-text-2`（`12:34 / 45:02`）。
- 行 4：3 个 40dp 图标按钮：暂停/播放（主）、快进 10s、停止。图标 20dp，`--bc-text-1`，停止用 `#FF6B6B`。
- 与 P7 控制面板**状态实时同步**：任一入口操作 ≤1s 反映到另一处（原型在画板角标注释：`同步源：电视端回执`）。
- 通知被划掉后：可从悬浮球 / 首页恢复（画板注释）。
- 浅色系统主题变体：bg `#FFFFFF`，描边 `--bc-pg-border`，文字换 `.pg` 语义（同一结构，加 `.is-light` 类）。

### 4.12 进度条 Progress（`.bc-progress`）— 7 种状态

结构：
```html
<div class="bc-progress" data-state="normal|dragging|seeking|success|rollback|locked|offline">
  <div class="bc-progress__track"><div class="bc-progress__fill"></div><div class="bc-progress__thumb"></div></div>
  <div class="bc-progress__times">
    <span class="bc-num bc-progress__cur">12:34</span>
    <span class="bc-num bc-progress__dur">45:02</span>
  </div>
</div>
```

基础：轨道高 4dp（`.is-tall` 用于拖动热区外层 44dp 透明容器）；填充 `--bc-accent`；thumb 18dp 白心 + 2dp 青环；时间行 `margin-top:10px; display:flex; justify-content:space-between; font:500 15px var(--bc-font-num);`（左 `--bc-text-1`，右 `--bc-text-2`，均 ≥7:1）。

| # | 状态 | 表现 | 交互 / 文案 |
|---|------|------|-------------|
| 1 | **normal** | 填充 + thumb 在当前位置 | 点按跳转 / 长按拖动 |
| 2 | **dragging** | thumb 22dp + 8dp 光晕；**时间气泡**在 thumb 正上方 24dp：`bg #232D2E; border:1px solid var(--bc-border-strong); radius:8px; padding:6px 10px; font:500 13px var(--bc-font-num); color:#F2F5F5` 文案 `→ 18:20`；气泡下方 8dp 小三角（旋转 45° 同色方块）；左侧时间码变 `--bc-accent` 并显示目标值 | **拖动中不发送 seek**；界面跟手不回弹；锁定 `overflow:hidden` 防抖动 |
| 3 | **seeking** | 填充延到目标位；目标位出现 2dp 高、24dp 宽高亮段（`--bc-accent`，1.2s 脉冲 opacity .45→1）；thumb 变 16dp 环形 spinner；下方出现一行 13sp `--bc-text-2`：`正在跳转…`（前置 12dp spinner，**禁止用三点跳动 + 渐变**） | 松手后进入；≤2s 电视生效 |
| 4 | **success** | 回到 normal；时间码 200ms 内保持 `--bc-accent` 后回 `--bc-text-1`；填充一次 200ms 亮度脉冲 | + Toast `已跳转到 12:34`（1.5s） |
| 5 | **rollback** | 填充 + thumb 200ms `ease-out` 回弹到电视实际位置；轨道 300ms 显示 1px `--bc-warning` 描边；下方 ErrorBar（warn 变体）：`电视无响应，已恢复到 12:30` + `[重试] [知道了]` | 连续 2 次失败 → ErrorBar 文案改 `该内容暂不支持跳转，可以试试「快退 / 快进 10 秒」`，不再自动重试 |
| 6 | **locked** | 轨道 `--bc-ov-track-off`、填充 `#465152`、**无 thumb、无拖动热区（`pointer-events:none`）**；时间码保持 `--bc-text-2`（8.2:1）；下方说明行：14dp info 图标 + 13sp `--bc-text-2`：`该内容不支持拖动进度`（直播：`直播中，不支持拖动进度`）；**快退/快进按钮同时置灰** | 拖动无任何反馈、不发请求；播放/暂停、音量、停止仍可用 |
| 7 | **offline** | 轨道 `#2A3232`、填充 `#465152`、无 thumb；轨道/填充层 `opacity:.55`，**时间码保持 `--bc-text-2` 不动**；面板顶部 ErrorBar（danger）：`连接已断开` + `电视可能已停止播放` + `[重连] [重新投屏]`；所有控制按钮 `disabled` | 断连判定 ≤5s；重连后自动再同步 |

**快退/快进 10s 按钮**（`.bc-skipbtn`）：56dp 圆形，图标 24dp + 数字 10 角标式内嵌（内联 SVG，非文字叠加）；位于进度条两侧（控制面板内是主行左右两端）。到片头/片尾：置灰 + 该按钮下方或 tooltip 原因「已在片头」/「已在片尾」。

### 4.13 错误条 ErrorBar（`.bc-errorbar`）

```
display:flex; gap:10px; padding:12px 14px; border-radius:12px;
background:rgba(255,107,107,.10); border:1px solid rgba(255,107,107,.28);
```
- 结构：`[16dp 图标] [标题 14sp/600 + 正文 13sp/1.45] [动作区：ghost 按钮 13sp，右对齐或换行到下方]`。
- 变体：`.is-danger`（默认，如上）/ `.is-warn`（`rgba(242,179,61,.10)` + 描边 `rgba(242,179,61,.30)`，图标 `#F2B33D`）/ `.is-info`（`--bc-accent-soft` + 描边 `rgba(45,212,191,.24)`，图标 `--bc-accent`）。
- **硬规则：ErrorBar 必须同时包含「一句话原因」+「至少一个可行动作」**。动作只能是：重试 / 换设备 / 去登录 / 知道了 / 复制错误码 / 快退快进 10 秒 / 重连 / 重新投屏。
- 标题用色：danger `#FFB4B4`（11.7:1）、warn `#F7D08A`、info `#8FF0E2`；正文 `--bc-text-2`。
- 错误码（如 `错误码 412`）用 `--bc-font-num` 11sp `--bc-text-3` 放右下，附「复制错误码」。

### 4.14 悬浮小条 Mini Bar（`.bc-mini`）— 控制面板最小化态

`height:44px; border-radius:22px; background:rgba(13,18,19,.92); backdrop-filter:blur(20px); border:1px solid var(--bc-border); padding:0 8px 0 14px; display:flex; align-items:center; gap:10px;` 定位 `bottom: calc(12px + env(safe-area-inset-bottom)); left:12px; right:12px;`
内容：设备名 11sp `--bc-text-2`（max 72px 省略）+ 2dp 进度条（`flex:1`）+ 时间 `11sp mono --bc-text-1`（`18:20`）+ 暂停 32dp + 停止 32dp 图标按钮。**小条上可直接暂停/停止，收起不打断投屏**。

### 4.15 图标规范（Icons）

- **全部内联 SVG 线性图标**，`viewBox="0 0 24 24"`，`stroke="currentColor"`，`stroke-width="1.75"`，`stroke-linecap="round"`，`stroke-linejoin="round"`，`fill="none"`。
- 尺寸：24dp（默认）/ 20dp（按钮内、列表）/ 16dp（errorbar、气泡）/ 14dp（通知小图标）。
- 颜色：`currentColor`（继承文字色），**禁止多色图标**（B 站粉徽标除外，仅 6dp 圆点可用粉）。
- **禁止 emoji 当图标**（PRD 线框里的 ⏪ ⏸ ⏩ 📺 ⚙ 全部替换为 SVG）。
- 必备图标清单：`cast / cast-active / close / chevron-right / chevron-down / check / info / warning / rewind-10 / forward-10 / play / pause / volume / volume-mute / stop / minimize / refresh / link / qr / history / chart / bug / tv / account / lock / wifi / settings / more`。

---

## 5. Layout

### 5.1 画板与栅格

| 项 | 值 |
|---|---|
| 基准画板 | **412 × 915 dp**（1dp = 1px） |
| 屏幕边距 | 16dp（面板 / 页面统一） |
| 栅格 | 12 列 / gutter 8dp / margin 16dp（仅在需要对齐的统计页与设置页使用） |
| 列宽 | 页面内容 `max-width: 560dp` 居中（大屏 / 折叠） |
| 面板内边距 | `8px 16px calc(16px + safe-area)`（top 8 给抓手） |
| 卡片间距 | 12dp |
| 区块间距 | 24dp（页面）/ 16dp（面板） |

### 5.2 间距体系（4dp 基准，8dp 节奏）

| Token | 值 | 用途 |
|---|---|---|
| `--bc-sp-1` | 4 | 图标与文字紧邻、胶囊内点与字 |
| `--bc-sp-2` | 8 | 行内元素间距、按钮 gap、气泡内边距 |
| `--bc-sp-3` | 12 | 卡片内行距、面板内分区间距 |
| `--bc-sp-4` | 16 | 标准内边距、屏幕边距、卡片 padding |
| `--bc-sp-5` | 20 | 按钮横向 padding、大标题上间距 |
| `--bc-sp-6` | 24 | 区块间距、页面分节 |
| `--bc-sp-8` | 32 | 页面顶部留白、空态插图间距 |
| `--bc-sp-10` | 40 | 启动页、空态大留白 |

### 5.3 圆角

| Token | 值 | 用途 |
|---|---|---|
| `--bc-r-xs` | 6 | 气泡小三角、标签 |
| `--bc-r-sm` | 10 | 分段选择器项、输入框、小按钮 |
| `--bc-r-md` | 12 | 按钮、卡片内按钮、errorbar、toast |
| `--bc-r-lg` | 14 | 卡片、菜单 |
| `--bc-r-xl` | 20 | bottom sheet 顶部、通知卡 |
| `--bc-r-pill` | 999 | 胶囊、小条 |
| `--bc-r-ball` | 28 | 悬浮球（56/2） |

### 5.4 安全区

- 顶部：状态栏 24dp（原型在画板内画 24dp 安全区，内容从 y=24 起）；`padding-top: max(24px, env(safe-area-inset-top))`。
- 底部：手势条 16dp；所有贴底元素 `padding-bottom: calc(16px + env(safe-area-inset-bottom))`。
- 悬浮球贴边：距屏边 6dp，避开屏幕圆角（top 不得 < 88dp，bottom 不得 > 915-140dp，避开 B 站底部导航 56dp 区与播放控制区）。
- 小条：`left/right:12dp`，`bottom: 12 + safe-area`。
- 通知栏：系统级，不在 App 安全区内。

### 5.5 覆盖层合成（原型必做）

每个覆盖层画板必须包含 3 层，从下到上：
1. **`.bc-video-mock`（B 站播放页占位底图）**：**中性灰阶**，禁止使用 B 站真实配色与 logo。结构：顶部 44dp 条（左返回箭头 + 右侧 2 个灰块）、中部 16:9 视频占位（`#2A2A2A` 底 + 中央 40dp 播放三角灰影）、底部 56dp 条（进度细线 + 3 个灰块）、右侧竖排 3 个 32dp 灰圆。**最多 1 处粉色（一个 6dp 小圆点）**。
2. **`.bc-scrim`**：`background:rgba(0,0,0,.62)`（仅当面板打开时；悬浮球单独存在时**不加 scrim**，只用局部暗角或直接叠在 mock 上）。
3. **覆盖层本体**（`.ov` 作用域）。

### 5.6 控制面板布局骨架（P7，约 470dp 高）

```
y0   抓手 4dp + 8dp
y12  Header 48dp：▣ 正在投屏 · 客厅电视 [×]        ← 状态胶囊 is-casting + 设备名 + 关闭
y60  分割线
y72  标题区 44dp：《标题》1 行省略 + 次行 1080P60 · AVC 12sp
y116 控制主行 72dp：⏪10（56）  ▶/⏸（72 主）  ⏩10（56）
y188 进度条区：轨道 4dp + 44dp 热区 + 时间行 15sp mono
y252 分割线
y264 音量行 48dp：🔊 ━━━●━━ 60% [静音]
y312 分割线
y324 三段按钮行：选集 / 换清晰度 / 换设备（各 44dp 高 secondary）
y376 停止投屏（56dp 高，danger ghost 变体，全宽）
y444 bottom padding 16 + safe-area
```
**验收**：470dp 内不滚动即可完成「拖进度 / 暂停 / 调音量 / 停止」四件事。

---

## 6. Depth & Elevation

### 6.1 分层策略（暗色下阴影几乎不可见，**用表面亮度差 + 发丝描边分层**）

| 层 | 表面 | 描边 | 阴影 | 用途 |
|---|---|---|---|---|
| L0 视频底图 | mock 灰阶 | 无 | 无 | 被压暗的 B 站页 |
| L1 面板底 | `#141B1C` | `1px rgba(255,255,255,.08)` | `--bc-shadow-sheet` | bottom sheet |
| L2 面板内卡片 | `#1C2526` | `1px rgba(255,255,255,.08)` | none | 卡片、输入、气泡 |
| L3 浮起（球/小条/通知/Toast） | `#0D1213` / `#232D2E` | `1px rgba(255,255,255,.14)` | 各自 shadow | 浮在最上 |

> 表面亮度差必须 ≥ 3%（`#141B1C` → `#1C2526` 约 3.2% 相对亮度差），否则在低亮度屏上分不开。

### 6.2 阴影令牌

```css
--bc-shadow-sheet: 0 -8px 32px rgba(0,0,0,.55), 0 -1px 0 rgba(255,255,255,.06);
--bc-shadow-ball:  0 4px 16px rgba(0,0,0,.45), 0 0 0 1px rgba(255,255,255,.08);
--bc-shadow-toast: 0 8px 24px rgba(0,0,0,.50);
--bc-shadow-menu:  0 12px 32px rgba(0,0,0,.55), 0 0 0 1px rgba(255,255,255,.08);
--bc-shadow-card:  0 1px 2px rgba(14,21,20,.06), 0 0 0 1px rgba(14,21,20,.04); /* 仅浅色页卡片 */
```
- 阴影**只允许**出现在：悬浮球、sheet、toast、菜单、小条、通知卡、浅色页卡片。
- **禁止**给面板内卡片加投影（用描边）；**禁止**多层阴影叠加（≥3 层 drop shadow）。

### 6.3 毛玻璃（backdrop-filter）与降级

| 元素 | 值 | 降级 |
|---|---|---|
| bottom sheet | `blur(20px) saturate(120%)` | `background: rgba(20,27,28,.97)` |
| 小条 | `blur(20px)` | `background: rgba(13,18,19,.97)` |
| toast | `blur(20px) saturate(120%)` | `background: rgba(35,45,46,.98)` |
| 悬浮球 | **不用毛玻璃**（性能 + 贴视频边缘会糊成一团） | — |
| 通知卡 | 不用（系统渲染） | — |

降级写法（**必须照抄**）：
```css
@supports not ((backdrop-filter: blur(1px)) or (-webkit-backdrop-filter: blur(1px))) {
  .bc-sheet { background: rgba(20,27,28,.97); }
  .bc-mini  { background: rgba(13,18,19,.97); }
  .bc-toast { background: rgba(35,45,46,.98); }
}
```
> 注意：`backdrop-filter` 在 `overflow` + `border-radius` 组合下会产生 1px 白边，sheet 需加 `isolation:isolate`。

### 6.4 Z-index 层级

| Token | 值 | 元素 |
|---|---|---|
| `--bc-z-video` | 1 | B 站底图 mock |
| `--bc-z-scrim` | 100 | 压暗层 |
| `--bc-z-ball` | 200 | 悬浮球 |
| `--bc-z-mini` | 250 | 悬浮小条 |
| `--bc-z-sheet` | 300 | bottom sheet / 快捷菜单（菜单 320） |
| `--bc-z-bubble` | 350 | 时间气泡（必须在 sheet 之上，且不裁剪） |
| `--bc-z-toast` | 400 | Toast |
| `--bc-z-notif` | 500 | 通知栏（系统层，仅画板展示） |

---

## 7. Cautions

### 7.1 Never Do（硬禁区）

1. **禁止紫色渐变**：任何 `linear-gradient` 含紫色相（hue 250–300）、任何 `#8B5CF6 / #7C3AED / #A855F7` 系、任何紫→粉→蓝三色渐变。**也不做「深色底 + 顶部微光」的 AI 感氛围光**。本项目唯一允许的渐变是「同色系 4% 以内的透明度渐变」且仅用于 scrim 边缘。
2. **禁止 emoji 当图标**：⏪⏸⏩📺⚙🔊 一律替换为内联 SVG 线性图标（`stroke-width:1.75`，`currentColor`）。PRD 线框里的 emoji 只是占位语义，不得照搬。
3. **禁止「圆角卡片 + 左彩边」**：`border-left:3px solid <accent>` 的卡片（常见于"列表卡片/设置卡片"）**一律禁止**。分层只用背景差 + 全周描边。同理禁止顶部彩条、禁止卡片内彩色竖线。
4. **禁止无解释的置灰 / 失败**：
   - 任何 `disabled` 必须同容器内出现 `.bc-reason` 原因文案（唯一豁免：状态胶囊已明示结果的「已完成」行）。
   - 任何失败必须走 ErrorBar，含「中文原因 + 至少 1 个动作」。
   - 禁止「未知错误」「操作失败」这类无信息文案（PRD M9-15 兜底也要带一句话原因 + 错误码）。
5. **禁止在浅色页用 `#2DD4BF` 做文字/图标**（1.9:1，不可读）；浅色页强调一律 `#0F766E`。
6. **禁止纯白大面积铺底**（页面底必须 `#F3F5F5`）；**禁止纯黑 `#000000`**（最深用 `#0D1213`）。
7. **禁止只靠颜色传达状态**：选中/成功/失败/断开必须「颜色 + 图标或文字或形状」双编码。
8. **禁止动效超过 250ms**（面板进出 ≤220ms，反馈 ≤120ms）；禁止弹跳（bounce）、禁止旋转超过 360°、禁止循环动画同时出现 ≥2 处。
9. **禁止模仿 B 站官方视觉**：不得使用 B 站 logo、粉主色、B 站字体排版、官方图标；底图 mock 必须中性灰阶；粉色只出现在 2 个徽标且 <5% 面积。
10. **禁止用 Toast 承载失败**；禁止 `alert()` 风格居中弹窗（确认类一律 bottom sheet）。
11. **禁止悬浮球不透明度 < 30%**（滑杆下限锁定 30%）；禁止悬浮球遮挡 B 站底部导航 56dp 区。
12. **禁止 3 个以上同权重主按钮同屏**：一个面板只有 1 个 primary；其余降级为 secondary / ghost。
13. **禁止文字溢出未处理**：标题 1 行省略、设备名 max-width 省略、时间码 `nowrap`。
14. **禁止引入任何外部字体 / 图标 CDN / 图片资源**（全部内联 SVG + 系统字体栈）。

### 7.2 Prefer（推荐替代）

- 用**表面亮度差 + 发丝描边**替代阴影做分层（暗色下更可靠）。
- 用**状态胶囊 + 原因行**替代「灰掉一个按钮」来禁用功能（先解释，再禁用）。
- 用**乐观态（按下即反馈）→ 回执收敛 → 失败回滚**的三段式反馈（PRD M8-01/M8-05），而不是"点了等结果"。
- 用**等宽 tabular-nums** 让进度数字不抖；用 `min-width` 固定时间码容器宽度。
- 用**线性图标 + 文字**做状态编码，颜色只是第三重冗余。
- 用**最小化小条**替代"关掉面板就看不到控制"（收起不打断投屏）。
- 空态与错误态都给「下一步做什么」的单一动作（如「没复制链接？粘贴 B 站链接手动投屏 →」）。

---

## 8. Responsive Behavior

### 8.1 断点（dp）

| 名称 | 宽度 | 行为 |
|---|---|---|
| Compact | < 360dp | 屏幕边距 12dp；按钮 44dp 高；时间码 14sp；卡片 padding 12dp；标签可换行 |
| **Base（基准）** | **360–479dp（412 为主）** | 单列；面板全宽；按 §5 规范 |
| Large | 480–599dp | 面板内容 `max-width:420dp` 居中；页面 `max-width:520dp` |
| Foldable / Tablet | ≥ 600dp | bottom sheet 变**居中卡片**：`width:420dp; margin:auto; bottom:24dp; border-radius:20px`（四角全圆）；页面内容 `max-width:560dp` 居中；统计页 3 列 → 3 列不变但间距 16dp |

### 8.2 适配规则

1. **高度自适应**：sheet `max-height:88vh`，内容超出才滚动；控制面板在任何宽度下**必须一屏可见**（不滚动完成拖进度/暂停/音量/停止）。
2. **横屏（landscape）**：sheet 高度 ≤ `92vh` 并允许内滚动；控制面板的「控制主行 + 进度条」保持固定不滚（sticky 在 sheet 顶部）。横屏时悬浮球仍贴左右边，不贴上下。
3. **字体放大 1.3×**（Android 系统字号）：时间码与主按钮文字 `white-space:nowrap` + 不缩字号；sheet 高度允许增至 `92vh`；`--bc-fs-label` 以上的行高按比例增长，容器 `min-height` 而非固定 `height`（除按钮与图标按钮）。
4. **超长中文标题**：控制面板 1 行省略，投屏面板 2 行 clamp；**标题长短变化不得改变面板高度**（标题区固定高度）。
5. **无网络 / 无设备**：空态用 32dp 留白 + 一句原因 + 一个动作按钮，不做插图（保持工具感）。
6. **深色变体**：全屏页支持 `.pg--dark`（把 `.pg` 语义映射到 `.ov` 色值），通过设置项「始终深色界面」切换；覆盖层**永不跟随系统浅色**。
7. **小屏 360×800**：控制面板「选集 / 换清晰度 / 换设备」三段按钮改为 2 列（第三项换行），仍不滚动主操作区。
8. **安全区变化**（手势导航 / 三键导航）：底部 padding 由 `env(safe-area-inset-bottom)` 驱动，三键导航下不额外留白。

---

## 9. Agent Prompt Guide

### 9.1 Key Instructions（构建师必读）

1. **只写 CSS 变量，不写死颜色**。组件里出现 `#` 十六进制即为缺陷（唯一例外：内联 SVG 的 `currentColor` 之外，无）。
2. **双表面用作用域类切换**：覆盖层画板的外层容器加 `class="ov"`，全屏页加 `class="pg"`。语义变量由这两个类解析，组件 CSS 只写一份。
3. **画板结构固定**：`<div class="bc-artboard" style="width:412px;height:915px">` 内含 `.bc-video-mock`（仅覆盖层画板）→ `.bc-scrim`（仅面板打开时）→ 覆盖层本体。
4. **每个覆盖层画板都要有被压暗的 B 站页 mock**（灰阶、非官方、最多 1 个粉点），不得只画浮层漂浮在白底上。
5. **1dp = 1px**，画板 412×915。所有尺寸用 px 直写，不用 rem/em（避免缩放歧义）；字号用 px 但语义上等同 sp。
6. **图标全部内联 SVG**，`stroke-width:1.75`，`currentColor`，`viewBox="0 0 24 24"`；**不得出现 emoji**（写代码前 grep 一遍 ⏪⏸⏩📺⚙🔊⚠）。
7. **状态用 `data-*` 驱动**：`.bc-ball[data-state="idle|loading|casting|error"]`、`.bc-progress[data-state="normal|dragging|seeking|success|rollback|locked|offline"]`，CSS 用属性选择器写各态，**不要为每个状态另起一个 class**。
8. **所有失败态必须含 ErrorBar（原因 + 动作）**，所有禁用态必须含 `.bc-reason`。
9. **动效 ≤220ms**，统一 `transition: all var(--bc-dur-2) var(--bc-ease)`；不做循环装饰动画（除 spinner）。
10. **每个画板下方加一行 `.bc-annotation`（11sp，`--bc-text-3`）** 标注该画板对应的 PRD 需求编号（如 `M8-03 拖动 seek`），便于质检对照。
11. **禁止引入任何外部资源**（字体 / 图标库 / 图片 / CDN）。
12. 时间码用 `.bc-num`（`font-family:var(--bc-font-num); font-variant-numeric:tabular-nums;`），并保证 `min-width:44px`。

### 9.2 Class 命名约定

| 层级 | 规则 | 示例 |
|---|---|---|
| 画板 | `.bc-artboard` / `.bc-artboard--panel` / `.bc-artboard--page` | — |
| 底图 | `.bc-video-mock` / `.bc-scrim` | — |
| 作用域 | `.ov` / `.pg` / `.pg--dark` | 决定语义变量 |
| 块（BEM block） | `.bc-<block>` | `.bc-sheet` `.bc-ball` `.bc-btn` `.bc-card` `.bc-row` `.bc-radio` `.bc-seg` `.bc-slider` `.bc-switch` `.bc-pill` `.bc-toast` `.bc-progress` `.bc-errorbar` `.bc-notif` `.bc-mini` `.bc-menu` `.bc-bubble` `.bc-iconbtn` `.bc-skipbtn` |
| 元素 | `.bc-<block>__<el>` | `.bc-progress__track` `__fill` `__thumb` `__times` `__cur` `__dur`；`.bc-sheet__header` `__handle` `__body` `__footer` |
| 变体/状态 | `.is-<modifier>` | `.is-primary` `.is-secondary` `.is-ghost` `.is-danger` `.is-danger-solid` `.is-block` `.is-disabled` `.is-loading` `.is-active` `.is-light` `.is-tall` |
| 语义小件 | `.bc-num`（等宽数字）/ `.bc-reason`（禁用原因）/ `.bc-annotation`（画板注释）/ `.bc-section-title`（分组标签） | — |

### 9.3 必须还原的细节清单（DoR — 缺一即不合格）

- [ ] 悬浮球 56dp、整体 `opacity:.6`、四态角标位置 `-2px/-2px`
- [ ] 悬浮球 `casting` 态：1.5dp 青环 + 青图标 + 右上小圆角标（不是整球变青）
- [ ] 时间气泡在 thumb 正上方、含 `→ 18:20`、下方有 8dp 小三角
- [ ] 进度条 `dragging` 与 `seeking` 是**两个**不同状态（气泡 vs 「正在跳转…」）
- [ ] `locked` 态：无 thumb、无热区、时间码**不灰**（8.2:1）、下方有原因行
- [ ] `offline` 态：轨道/填充 `opacity:.55`，时间码不动，顶部 ErrorBar 含 `[重连][重新投屏]`
- [ ] `rollback` 态：填充回弹 + 轨道 300ms 警示描边 + ErrorBar「电视无响应，已恢复到 12:30」
- [ ] 控制面板 470dp 内一屏可见四件主操作，无滚动
- [ ] 音量滑杆静音前后记住原音量（画板注释说明）
- [ ] 小条 44dp 高、圆角 22dp、含暂停与停止
- [ ] 通知卡与面板「两处同步」在画板注释里写明同步源为电视端回执
- [ ] 浅色页主按钮是 `#0F766E` + 白字，不是 `#2DD4BF`
- [ ] 粉色只出现在「B 站」与「大会员」两个徽标，且不可点
- [ ] 权限页 4 行 = 图标 + 权限名 + 用途说明 + 状态胶囊 + 按钮
- [ ] 免责声明页底部双按钮固定（`我已了解并同意` primary / `退出` ghost），正文可滚动
- [ ] 扫码页二维码区是**白底**（浅色页卡片内），倒计时用等宽数字
- [ ] 诊断页日志块用 `--bc-pg-sunken` 底 + 等宽 12sp，含「一键复制（不含 Cookie）」按钮
- [ ] 每个置灰处都有原因文案
- [ ] 无 emoji、无紫色渐变、无左彩边卡片

### 9.4 Quick CSS Snippet（可直接复制到原型 `<style>` 顶部）

```css
/* ============ BiliCast Overlay · Design Tokens v1.0 ============ */
:root{
  /* 品牌 */
  --bc-accent:#2DD4BF; --bc-accent-press:#14B8A6; --bc-accent-ink:#0F766E;
  --bc-accent-soft:rgba(45,212,191,.14); --bc-accent-on:#06231F;
  --bc-bili-pink:#FB7299; --bc-bili-pink-soft:rgba(251,114,153,.16); --bc-bili-pink-ink:#A81C48;

  /* 覆盖层（深色）原始色 */
  --bc-ov-s0:#0D1213; --bc-ov-s1:#141B1C; --bc-ov-s2:#1C2526; --bc-ov-s3:#263131;
  --bc-ov-border:rgba(255,255,255,.08); --bc-ov-border-strong:rgba(255,255,255,.14);
  --bc-ov-text-1:#F2F5F5; --bc-ov-text-2:#A9B6B5; --bc-ov-text-3:#7C8A8A; --bc-ov-text-dis:#5E6B6B;
  --bc-ov-track:rgba(255,255,255,.16); --bc-ov-track-off:#465152; --bc-scrim:rgba(0,0,0,.62);

  /* 页面（浅色）原始色 */
  --bc-pg-bg:#F3F5F5; --bc-pg-card:#FFFFFF; --bc-pg-sunken:#EAEFEF;
  --bc-pg-border:#E3E9E9; --bc-pg-border-strong:#CDD8D8;
  --bc-pg-text-1:#0E1514; --bc-pg-text-2:#4A5858; --bc-pg-text-3:#637373; --bc-pg-text-dis:#9AA6A6;
  --bc-pg-track:#DFE6E6;

  /* 语义 */
  --bc-success:#4ADE80; --bc-success-ink:#15803D;
  --bc-warning:#F2B33D; --bc-warning-ink:#7A5300;
  --bc-danger:#FF6B6B; --bc-danger-ink:#C0364D; --bc-danger-solid:#C93038;

  /* 字体 */
  --bc-font-sans:"HarmonyOS Sans SC","PingFang SC","Noto Sans SC","Source Han Sans SC","Roboto",system-ui,-apple-system,sans-serif;
  --bc-font-num:ui-monospace,"SF Mono","Roboto Mono",Menlo,"HarmonyOS Sans SC",monospace;

  /* 字号 */
  --bc-fs-display:28px; --bc-fs-h1:22px; --bc-fs-h2:18px; --bc-fs-h3:17px; --bc-fs-h4:16px;
  --bc-fs-body:15px; --bc-fs-sm:13px; --bc-fs-label:12px; --bc-fs-cap:11px;
  --bc-fs-time:15px; --bc-fs-time-sm:11px; --bc-fs-stat:28px;

  /* 间距 */
  --bc-sp-1:4px; --bc-sp-2:8px; --bc-sp-3:12px; --bc-sp-4:16px;
  --bc-sp-5:20px; --bc-sp-6:24px; --bc-sp-8:32px; --bc-sp-10:40px;

  /* 圆角 */
  --bc-r-xs:6px; --bc-r-sm:10px; --bc-r-md:12px; --bc-r-lg:14px;
  --bc-r-xl:20px; --bc-r-pill:999px; --bc-r-ball:28px;

  /* 动效 */
  --bc-dur-1:120ms; --bc-dur-2:180ms; --bc-dur-3:220ms;
  --bc-ease:cubic-bezier(.2,.8,.2,1); --bc-ease-out:cubic-bezier(.2,.9,.3,1);

  /* 阴影 */
  --bc-shadow-sheet:0 -8px 32px rgba(0,0,0,.55), 0 -1px 0 rgba(255,255,255,.06);
  --bc-shadow-ball:0 4px 16px rgba(0,0,0,.45), 0 0 0 1px rgba(255,255,255,.08);
  --bc-shadow-toast:0 8px 24px rgba(0,0,0,.50);
  --bc-shadow-menu:0 12px 32px rgba(0,0,0,.55), 0 0 0 1px rgba(255,255,255,.08);
  --bc-shadow-card:0 1px 2px rgba(14,21,20,.06), 0 0 0 1px rgba(14,21,20,.04);

  /* 层级 */
  --bc-z-video:1; --bc-z-scrim:100; --bc-z-ball:200; --bc-z-mini:250;
  --bc-z-sheet:300; --bc-z-menu:320; --bc-z-bubble:350; --bc-z-toast:400; --bc-z-notif:500;

  /* 尺寸 */
  --bc-touch:48px; --bc-btn-h:48px; --bc-ball:56px;
}

/* 语义解析：覆盖层（深色，强制，不跟随系统） */
.ov{
  --bc-bg:var(--bc-ov-s1); --bc-bg-deep:var(--bc-ov-s0); --bc-card:var(--bc-ov-s2); --bc-card-hover:var(--bc-ov-s3);
  --bc-border:var(--bc-ov-border); --bc-border-strong:var(--bc-ov-border-strong);
  --bc-text-1:var(--bc-ov-text-1); --bc-text-2:var(--bc-ov-text-2); --bc-text-3:var(--bc-ov-text-3); --bc-text-dis:var(--bc-ov-text-dis);
  --bc-track:var(--bc-ov-track); --bc-accent-text:var(--bc-accent); --bc-accent-fill:var(--bc-accent); --bc-on-accent:var(--bc-accent-on);
  color:var(--bc-text-1); font-family:var(--bc-font-sans);
}
/* 语义解析：全屏页（浅色，可 .pg--dark 切深） */
.pg{
  --bc-bg:var(--bc-pg-bg); --bc-bg-deep:var(--bc-pg-sunken); --bc-card:var(--bc-pg-card); --bc-card-hover:#F7FAFA;
  --bc-border:var(--bc-pg-border); --bc-border-strong:var(--bc-pg-border-strong);
  --bc-text-1:var(--bc-pg-text-1); --bc-text-2:var(--bc-pg-text-2); --bc-text-3:var(--bc-pg-text-3); --bc-text-dis:var(--bc-pg-text-dis);
  --bc-track:var(--bc-pg-track); --bc-accent-text:var(--bc-accent-ink); --bc-accent-fill:var(--bc-accent-ink); --bc-on-accent:#FFFFFF;
  color:var(--bc-text-1); font-family:var(--bc-font-sans);
}
.pg--dark{
  --bc-bg:var(--bc-ov-s1); --bc-bg-deep:var(--bc-ov-s0); --bc-card:var(--bc-ov-s2); --bc-card-hover:var(--bc-ov-s3);
  --bc-border:var(--bc-ov-border); --bc-border-strong:var(--bc-ov-border-strong);
  --bc-text-1:var(--bc-ov-text-1); --bc-text-2:var(--bc-ov-text-2); --bc-text-3:var(--bc-ov-text-3); --bc-text-dis:var(--bc-ov-text-dis);
  --bc-track:var(--bc-ov-track); --bc-accent-text:var(--bc-accent); --bc-accent-fill:var(--bc-accent); --bc-on-accent:var(--bc-accent-on);
}

/* 等宽数字 */
.bc-num{ font-family:var(--bc-font-num); font-variant-numeric:tabular-nums; font-feature-settings:"tnum" 1; }

/* 毛玻璃降级 */
@supports not ((backdrop-filter:blur(1px)) or (-webkit-backdrop-filter:blur(1px))){
  .bc-sheet{ background:rgba(20,27,28,.97) !important; }
  .bc-mini{ background:rgba(13,18,19,.97) !important; }
  .bc-toast{ background:rgba(35,45,46,.98) !important; }
}
```

### 9.5 画板清单对照（供排期，22–26 个）

| # | 画板 | 作用域 | 关键状态 |
|---|---|---|---|
| 1 | 启动页 | `.pg` | — |
| 2 | 免责声明（首次必读） | `.pg` | 正文滚动 + 底部固定双按钮 |
| 3 | 权限引导（4 项） | `.pg` | 未授权 / 部分授权 / 全部已授权（3 变体可合 1 板注释） |
| 4 | 首页（设备 / 登录态 / 最近） | `.pg` | 已连接 / 无设备空态 |
| 5 | 扫码登录 | `.pg` | 二维码有效 / 已过期 / 成功 |
| 6 | 设置 | `.pg` | 账号 / 清晰度 / 悬浮球（不透明度滑杆）/ 缓存 / 关于 |
| 7 | 关于与免责声明 | `.pg` | — |
| 8 | 诊断信息 | `.pg` | 日志块 + 复制 |
| 9 | 历史记录 | `.pg` | 有记录 / 空态 |
| 10 | 本地统计 | `.pg` | 3 个等宽数字卡片 |
| 11 | 悬浮球（四态） | `.ov` | idle / loading / casting / error（4 个独立画板，均叠 mock） |
| 12 | 投屏面板 P5 | `.ov` | 识别成功 / 识别中 / 识别失败 + 手动粘贴 |
| 13 | 投屏进度浮层 P6 | `.ov` | 4 阶段步骤条 + 取消 |
| 14 | 控制面板 P7（8 变体） | `.ov` | ①正常播放 ②暂停 ③拖动气泡 ④seeking ⑤成功轻提示 ⑥失败回滚 ⑦不可 seek ⑧断连 |
| 15 | 控制面板最小化小条 | `.ov` | 播放中 / 暂停 |
| 16 | 停止投屏确认 sheet | `.ov` | — |
| 17 | 通知栏媒体通知 P8 | `.ov` | 播放中 / 暂停（可 1 板 2 态） |

---

**文档结束** · 变更请升版本号并同步 PRD 需求编号。任何与本文件冲突的实现，以本文件为准；本文件未覆盖的细节，回到 PRD §8.3 文案表取文案。
