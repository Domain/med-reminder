# 记得吃药 · 设计系统

> MedReminder Design System · v1.0
>
> 本规范是「记得吃药」Android App 的**单一事实来源（Single Source of Truth）**。
> 所有色值、字号、间距、圆角均从生产代码（`Ui.kt` 的 `C` object、`themes.xml`、各 Activity 的组件调用）中提取，
> 而非凭空设计。任何视觉改动都应先更新本规范，再落到代码。

---

## 目录

1. [设计原则](#1-设计原则)
2. [设计令牌 Design Tokens](#2-设计令牌-design-tokens)
   - [2.1 色彩 Color](#21-色彩-color)
   - [2.2 字体排印 Typography](#22-字体排印-typography)
   - [2.3 间距 Spacing](#23-间距-spacing)
   - [2.4 圆角 Radius](#24-圆角-radius)
   - [2.5 描边与阴影](#25-描边与阴影)
3. [图标系统 Iconography](#3-图标系统-iconography)
4. [组件库 Components](#4-组件库-components)
5. [设计模式 Patterns](#5-设计模式-patterns)
6. [可访问性 Accessibility](#6-可访问性-accessibility)
7. [代码落地映射](#7-代码落地映射)
8. [维护与变更](#8-维护与变更)

---

## 1. 设计原则

这五条原则指导所有设计决策，按优先级排列。当原则冲突时，以上者为先。

| # | 原则 | 含义 | 在 Product 中的体现 |
|---|---|---|---|
| 1 | **信息高于装饰** | 用药信息是安全相关信息，任何视觉处理都不得牺牲可读性 | 大字号药名、高对比文字、纯色块状态标识 |
| 2 | **状态一目了然** | 每一剂在任何时刻都处于明确状态，颜色语义全局一致 | 5 态色彩语义（已吃/待吃/推迟/漏服/跳过）贯穿全 App |
| 3 | **不确认，不停止** | 提醒是持续状态而非一次性事件，直到用户主动确认 | 重复提醒链、全屏提醒、通知操作三件套 |
| 4 | **隐私默认保护** | 会暴露在锁屏/通知栏/手环的信息可一键脱敏 | 隐私模式：只说「该吃药了」 |
| 5 | **一致即高效** | 相同语义使用相同 token，不引入孤立值 | 所有组件走 `Ui.kt` 的工厂函数，不手写样式 |

**视觉基调**：深色优先、低饱和背景 + 高饱和强调色、紧凑信息密度、无拟物、无渐变堆砌。
品牌色为薄荷绿 `#3DDC97`——既是「已确认/健康」的语义色，也是全局强调色。

---

## 2. 设计令牌 Design Tokens

### 2.1 色彩 Color

#### 2.1.1 中性层级（Neutral Surfaces）

从最深到最浅的四层背景，构成信息的纵深。

| Token | 代码常量 | HEX | 用途 |
|---|---|---|---|
| `bg` | `C.bg` | `#080B10` | 全局页面底色、全屏提醒底 |
| `bgSoft` | `C.bgSoft` | `#0D1218` | 次级区域底（保留） |
| `surface` | `C.surface` | `#131A23` | 卡片、分组容器、快捷面板卡 |
| `surface2` | `C.surface2` | `#1A232E` | 卡片内嵌块、时间选择、ghost 按钮 |

层级关系：`bg` → `surface` → `surface2`，相邻层明度差约 6–10%，足以区分但不跳跃。

#### 2.1.2 文本层级（Text）

| Token | 代码常量 | HEX | 用途 |
|---|---|---|---|
| `text` | `C.text` | `#E9F0F8` | 主文本、标题、数值 |
| `text2` | `C.text2` | `#A9B8C9` | 副文本、说明、次要按钮字 |
| `muted` | `C.muted` | `#77879A` | 辅助信息、eyebrow、禁用态、时间戳 |
| `onMint` | `C.onMint` | `#04231A` | 薄荷绿实底上的文字 |

#### 2.1.3 品牌与语义色（Brand & Semantic）

| Token | 代码常量 | HEX | 语义 |
|---|---|---|---|
| `mint` | `C.mint` | `#3DDC97` | 品牌主色 / 已确认 / 成功 / 选中 |
| `blue` | `C.blue` | `#5AA9FF` | 推迟 / 信息 |
| `amber` | `C.amber` | `#FFB020` | 待处理 / 警告 / 需授权 |
| `red` | `C.red` | `#FF6B6B` | 漏服 / 错误 / 待办角标 |
| `purple` | `C.purple` | `#B98CFF` | 扩展强调（当前用于统计） |

#### 2.1.4 描边（Stroke）

以半透明白叠加实现，自动适配任意底色。

| Token | 代码常量 | 值 | 等效不透明度 |
|---|---|---|---|
| `line` | `C.line` | `#14FFFFFF` | 白 8% — 常规分隔线、卡片描边 |
| `lineStrong` | `C.lineStrong` | `#24FFFFFF` | 白 14% — 强分隔、次级按钮描边 |

#### 2.1.5 药品调色板（Med Palette）

用于区分不同药品的色标，按添加顺序循环分配。

| 序 | HEX | 序 | HEX |
|---|---|---|---|
| 1 | `#4C9AFF` | 4 | `#FFB020` |
| 2 | `#3DDC97` | 5 | `#FF6B8A` |
| 3 | `#B98CFF` | 6 | `#4DD0E1` |

代码：`C.palette`（`IntArray`）。药品色标为 9dp × 9dp、3dp 圆角的色块（`medColorChip`）。

#### 2.1.6 对比度审计（WCAG 2.1）

采用相对亮度算法精确计算。**AA 正文需 ≥ 4.5:1，大字需 ≥ 3:1。**

| 前景 / 背景 | 比值 | 判定 |
|---|---|---|
| `text` / `bg` | 17.16 | ✅ AAA |
| `text` / `surface` | 15.24 | ✅ AAA |
| `text` / `surface2` | 13.81 | ✅ AAA |
| `text2` / `bg` | 9.75 | ✅ AAA |
| `text2` / `surface` | 8.66 | ✅ AAA |
| `text2` / `surface2` | 7.85 | ✅ AAA |
| `muted` / `bg` | 5.36 | ✅ AA |
| `muted` / `surface` | 4.76 | ✅ AA（临界） |
| `muted` / `surface2` | 4.32 | ⚠️ 仅大字达标 |
| `mint` / `bg` | 11.15 | ✅ AAA |
| `mint` / `surface` | 9.90 | ✅ AAA |
| `onMint` / `mint` | 9.43 | ✅ AAA |
| `amber` / `surface` | 9.57 | ✅ AAA |
| `blue` / `surface` | 7.13 | ✅ AAA |
| `red` / `surface` | 6.31 | ✅ AA |
| `purple` / `surface` | 6.88 | ✅ AA |
| 白字 / `red` 角标 | 2.78 | ❌ 不达标 |

> **已知问题与修正建议**
> 1. **白字 / 红色角标（2.78）**：底部导航待办数量角标 `roundBg(C.red)` + 白字不达标。
>    建议改为 `onMint` 同系的深色 `#2A0808` 文字，或加深红底至 `#C03434` 保留白字。
> 2. **`muted` / `surface2`（4.32）与 `skipped` chip（4.10）**：仅满足大字。
>    建议将 `muted` 提亮至 `#8B9AAE`（`/surface2` ≈ 5.4）用于正文场景。
>
> 这两项在 v1.0 规范中记录为待办，不阻塞当前发布。

### 2.2 字体排印 Typography

#### 2.2.1 字体族

系统默认无衬线字体（`Typeface.DEFAULT` / `DEFAULT_BOLD`），中文跟随系统（小米为 MiSans / Android 默认 Noto Sans CJK）。**不引入自定义字体**，保证零资源体积与系统一致性。

所有 `TextView` 统一设置 `includeFontPadding = false`（见 `Ui.kt: tv()`），消除中文字体的额外行内边距，使视觉居中更精确。

#### 2.2.2 字号阶梯（sp）

代码中实际使用的字号收敛为以下层级：

| 层级 | 字号 | 字重 | token 参考 | 典型用途 |
|---|---|---|---|---|
| Display | 25 | Bold | `header title` | 页面主标题 |
| H1 | 21 | Bold | `statCard value` | 统计数值 |
| H2 | 20 | Bold | `miniStat value` | 次级数值 |
| H3 | 19 | Bold | 弹窗标题 | 对话框标题 |
| H4 | 18 | Bold | `NagActivity` 主按钮 | 全屏提醒主操作 |
| H5 | 16 | Bold | 弹窗正文强调 | 分组操作按钮 |
| Title | 15 | Bold | 通知标题 | 通知卡片标题 |
| Subtitle | 14 | Bold | `sectionTitle` / `blockBtn` | 区块标题、主按钮 |
| Body-lg | 13.5 | Regular/Bold | `row2 title` | 设置行标题 |
| Body | 13 | Regular | `actionBtn` / `timeText` | 按钮、时间值 |
| Body-sm | 12.5 | Regular/Bold | 通知副按钮 | 紧凑正文 |
| Caption-lg | 12 | Regular | `emptyBox sub` | 说明文字 |
| Caption | 11.5 | Regular/Bold | `eyebrow` / `permissionRow` | 眉题、状态按钮 |
| Caption-sm | 11 | Regular | `group title` / `row2 sub` | 分组标题、行副文本 |
| Micro | 10.5 | Regular | `chip` / `nav label` / `statCard label` | 状态标签、导航文字 |
| Tiny | 9 | Bold | 导航角标 | 角标数字 |

> **使用原则**：字号种类已偏多（16 档）。新增界面应优先复用既有档位，不创造 12.3sp 这类孤立值。
> 若需收敛，建议目标为 8 档：25 / 20 / 16 / 14 / 13 / 12 / 11 / 10。

### 2.3 间距 Spacing

以 **dp** 为单位。代码中以 4 为基准网格，允许 1dp 的半档用于微调。

| token | 值 (dp) | 典型用途 |
|---|---|---|
| `space-0.5` | 2 | 图标与文字微距 |
| `space-1` | 4 | 角标内边距、紧凑间距 |
| `space-1.5` | 6 | 标题行内间距 |
| `space-2` | 8 | 元素间距、pill 内边距 |
| `space-2.5` | 10 | 按钮水平内边距 |
| `space-3` | 12 | 行内边距、卡片内边距 |
| `space-3.5` | 14 | 卡片内边距、分组内边距 |
| `space-4` | 16 | 区块间距、按钮垂直内边距 |
| `space-5` | 20 | 大区块间距、空状态内边距 |
| `space-6` | 24 | 页面边缘留白基准 |
| `space-8` | 32 | 空状态垂直留白 |

**页面容器**：主内容区左右 `24dp`（`buildRoot` 的 padding），卡片之间纵向 `10–14dp`。

### 2.4 圆角 Radius

| token | 值 (dp) | 用途 |
|---|---|---|
| `radius-xs` | 3 | 药品色标 `medColorChip` |
| `radius-sm` | 8 | 时间选择器 `timeText`、小徽标 |
| `radius-md` | 12 | `blockBtn`、统计卡 `statCard/miniStat`、快捷面板卡 |
| `radius-lg` | 16 | 分组 `group`、空状态 `emptyBox`、通知卡 |
| `radius-xl` | 18 | 标准卡片 `card()` 默认值 |
| `radius-2xl` | 20 | 大卡片、药丸容器 |
| `radius-pill` | 999 | `pill` / `chip` / 胶囊按钮 `actionBtn` / 角标 |

> `actionBtn` 用 999 全圆角，`blockBtn` 用 12dp——**语义区分**：胶囊按钮用于行内小操作，块按钮用于整行主操作。

### 2.5 描边与阴影

**描边**：统一 1dp（`roundBg` 的 `strokeWidthDp` 默认 1），颜色用 `C.line` / `C.lineStrong` 半透明白。

**阴影**：克制使用，仅两处：
- 完成度圆环 `RingView`：`setShadowLayer(8dp, 0, 0, #663DDC97)` — 薄荷绿 40% 柔光，表达进度活力。
- 其余组件**不使用阴影**，靠背景层级与描边建立纵深（深色主题下阴影收益低）。

---

## 3. 图标系统 Iconography

**风格**：线性、圆头、24×24dp 网格，2dp 笔画（系统内置资源风格）。

| 图标 | 资源名 | 尺寸 | 用途 |
|---|---|---|---|
| 药品/启动 | `ic_launcher_med` | 启动器 | App 图标 |
| 通知 | `ic_notify` | 24dp（通知小图标 18dp 视觉） | 状态栏、通知操作 |
| 今天 | `ic_tab_today` | 22dp | 底部导航 |
| 药品 | `ic_tab_meds` | 22dp | 底部导航 |
| 记录 | `ic_tab_logs` | 22dp | 底部导航 |
| 购药 | `ic_tab_shop` | 22dp | 底部导航 |
| 我的 | `ic_tab_settings` | 22dp | 底部导航 |

**着色规则**：导航图标选中态 `C.mint`、未选中 `C.muted`（`setColorFilter`）；通知小图标由系统按 `setColor(m.color)` 着色。
图标始终配文字标签，不单独使用（避免语义不明）。

---

## 4. 组件库 Components

所有组件通过 `Ui.kt` 或 Activity 内的工厂函数创建，禁止散落手写样式。

### 4.1 文本 `tv()`
- **构造**：`Context.tv(text, size, color, bold)`
- **规格**：显式 `WRAP_CONTENT`（修复竖向 LinearLayout 默认 `MATCH_PARENT` 导致文字拉满、居中失效的问题）
- **变体**：由字号阶梯 + 文本色层级组合，见 2.2 / 2.1.2

### 4.2 药丸标签 `pill()`
- **规格**：11sp、水平内边距 9dp / 垂直 3dp、999 圆角
- **配色**：前景/背景成对传入，背景常用 `shade(语义色, 34)` 的半透明版本
- **用途**：药品规格、频次、短状态标记

### 4.3 状态标签 `chip(status, label)`
全局状态语义的唯一出口：

| status | 前景 | 背景 | 文案示例 |
|---|---|---|---|
| `taken` | `mint` | `shade(mint,34)` | 已吃 08:02 |
| `pending` | `amber` | `shade(amber,40)` | 待吃 |
| `snoozed` | `blue` | `shade(blue,34)` | 推迟 10 分钟 |
| `missed` | `red` | `shade(red,34)` | 漏服 |
| `skipped` | `muted` | `shade(muted,30)` | 已跳过 |

10.5sp、8dp/3dp 内边距、999 圆角。

### 4.4 按钮

| 组件 | 圆角 | 内边距 | 字号 | 用途 |
|---|---|---|---|---|
| `actionBtn` | 999 | 14/10 | 13 | 行内胶囊操作（检查更新、权限） |
| `blockBtn` | 12 | 12/13 | 14 Bold | 整行主操作（导出、试一下、打开应用） |
| 全屏主按钮 | 16 | 16/19 | 18 Bold | 锁屏提醒「我已经吃了」 |

**层级**：每屏只有一个 mint 实底主按钮；次级操作用 `surface2` + `lineStrong` 描边。

### 4.5 卡片 `card()`
- **规格**：18dp 圆角、`surface` 底、`line` 描边，默认竖向
- **变体**：`card(12)` 紧凑卡，`card(16, TRANSPARENT, lineStrong)` 空状态虚化卡

### 4.6 设置分组 `group()` + `row2()`
- `group(title)`：11sp muted、字距 0.1、左侧标题 + 16dp 圆角卡片容器
- `row2()`：12dp 垂直内边距、标题 13.5sp + 副文本 11sp，行间 1dp `vline`
- **首行**不画分隔线（`first = true`）

变体：`switchRow`（右侧 Switch）、`permissionRow`（右侧状态按钮，就绪 mint / 待授权 amber）。

### 4.7 统计卡 `statCard()` / `miniStat()`
- 12dp 圆角、12dp 内边距
- 数值 21/20sp、语义色、Bold；标签 10.5/11sp muted

### 4.8 完成度圆环 `RingView`
- 96dp 见方，8dp 描边，起始角 -90°（12 点方向）
- 轨道 `0x22FFFFFF`，进度 `mint` + 薄荷柔光，圆头线帽
- 中心叠加大号百分比文字（固定宽度 64dp + 自适应字号，修复错位）

### 4.9 底部导航
- 5 tab 等宽，图标 22dp + 文字 10.5sp
- 选中 mint / 未选中 muted，「今天」带待办数红色角标（9sp 白字）

### 4.10 对话框
系统 `AlertDialog.Builder`，自定义 view 作为内容。用于服药登记、补货、跳过原因、更新提示、许可证、自检报告。

### 4.11 全屏提醒 `NagActivity`
- 独立 task（`taskAffinity=""` + `singleInstance`），锁屏可见、点亮屏幕、常亮
- 结构：提醒次数眉题 → 呼吸圆环 → 超时文案 → 大字药名 → 剂量说明 → 备注 → 主按钮 + 两个次按钮
- **隐私模式**：药名/剂量/备注替换为「该吃药了 / 具体药品已隐藏」

### 4.12 快捷操作面板 `QuickActionActivity`
- 对话框主题，点通知正文进入
- 列出全部待确认剂次，每剂三按钮，操作后即时刷新
- 兼容 MIUI 折叠通知按钮的场景

### 4.13 系统通知 `notification_dose.xml`
- 自定义 RemoteViews，**自带深色底 `notify_card_bg`**（避免 MIUI 刷成浅灰导致浅字不可见）
- 标题 + 副文本 + 三按钮（已吃了 mint 实底 / 推迟、跳过深蓝灰实底）
- 同时保留标准 `addAction` 作为兼容路径

---

## 5. 设计模式 Patterns

### 5.1 服药状态机

```
待吃(pending) ──点已吃了──→ 已吃(taken)  [写入记录，停止提醒]
     │
     ├─点推迟10分钟─→ 推迟(snoozed) ─到期─→ 回到待吃，继续提醒
     │
     ├─点跳过(选原因)─→ 跳过(skipped) [写入记录，停止提醒]
     │
     └─超时未处理─→ 漏服(missed) [继续提醒，渐加密]
```

**规则**：未确认前提醒不停止；超时 15 分钟后间隔缩短至 3 分钟，1 小时后 2 分钟；免打扰时段 ×4 拉长。

### 5.2 隐私模式
一处开关（`hideName`），作用于所有公开表面：通知栏、锁屏全屏页、手环镜像、快捷面板。
App 内部（今天/药品/记录页）始终显示完整信息。开关随备份走，换机不丢。

### 5.3 提醒分级
| 级别 | 触发 | 表现 |
|---|---|---|
| 到点 | 计划时刻 | 通知 + 声音/震动 + 全屏 Intent |
| 重复 | 未确认，按 `nagMin` | 通知更新，间隔随超时递减 |
| 兜底 | 主闹钟外 | +90s 备份闹钟，防系统漏发 |
|  buy药 | 库存低 | `med_info` 低重要度渠道，不打扰 |

### 5.4 空状态
`emptyBox(title, sub)`：透明底 + `lineStrong` 描边、16dp 圆角、32dp 垂直留白、居中标题 14sp + 说明 12sp。

---

## 6. 可访问性 Accessibility

**目标**：WCAG 2.1 AA，正文 ≥ 4.5:1，大字 ≥ 3:1。

- ✅ 主要文本组合全部达标（见 2.1.6），`text`/`text2` 达 AAA。
- ⚠️ 三处待修：白字红角标（2.78）、`muted`/`surface2`（4.32）、`skipped` chip（4.10）。
- **触摸目标**：主按钮高度 ≥ 44dp（`blockBtn` 垂直内边距 13dp + 14sp 字 ≈ 44dp）；导航项整格可点。
- **文字缩放**：字号用 sp，跟随系统字体设置。
- **动效**：仅圆环呼吸与列表过渡，无闪烁；尊重系统减少动画偏好（建议在后续版本接入）。
- **语义**：图标始终配文字；状态用颜色 + 文案双编码，不依赖颜色单独传达。
- **隐私**：锁屏通知默认 `VISIBILITY_PUBLIC`，隐私模式开启后脱敏——注意这属于隐私与可访问性的权衡点，用户可自行选择。

---

## 7. 代码落地映射

| 设计 token | 代码位置 | 修改影响面 |
|---|---|---|
| 颜色 / 调色板 | `Ui.kt` → `object C` | 全局，改一处全 App 生效 |
| 字号 / 文本构造 | `Ui.kt` → `tv()` / `pill()` | 所有文本 |
| 卡片 / 圆角 | `Ui.kt` → `card()` / `roundBg()` | 所有卡片 |
| 按钮 | `Ui.kt` → `actionBtn()` / `blockBtn()` | 所有操作 |
| 状态语义 | `MainActivity.kt` → `chip()` | 所有状态标签 |
| 底部导航 | `MainActivity.kt` → `buildNav()` | 导航 |
| 全屏提醒 | `NagActivity.kt` | 锁屏体验 |
| 快捷面板 | `QuickActionActivity.kt` | 通知交互 |
| 通知样式 | `res/layout/notification_dose.xml` + `res/drawable/notify_btn_*.xml` | 系统通知 |
| 主题 | `res/values/themes.xml` | AppTheme / NagTheme / QuickTheme |

**扩展新界面 checklist**：
1. 颜色只用 `C.*`，不写裸 HEX；
2. 文本走 `tv()`，字号取自 2.2 阶梯；
3. 容器走 `card()`，圆角取自 2.4；
4. 按钮走 `actionBtn()` / `blockBtn()`；
5. 状态走 `chip()`；
6. 提交前对照第 6 节检查对比度。

---

## 8. 维护与变更

- **版本**：本规范为 v1.0，与 App v2.2 对应。
- **变更流程**：视觉调整 → 更新本文档对应 token 与对比度 → 同步代码 → CI 验证。
- **可视化版本**：`design-system/index.html`（可直接浏览器打开，含色板、字阶、组件预览）。
- **审计数据**：对比度由 WCAG 2.1 相对亮度算法计算，计算脚本见 `design-system/contrast.py`。

> 设计系统不是一次性交付物。每次视觉迭代后，请回到这里更新它。

---

**UI Designer** · 记得吃药设计系统 v1.0 · 2026-12-09
