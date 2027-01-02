# CandyTick Design System Specification (`DESIGN.md`)

> **版本状态：** 现行设计系统基线（`main` 分支）  
> **目标平台：** Android 原生（API 29–37，Jetpack Compose + miuix-nav + `miuix-ui / miuix-preference / miuix-glass 0.9.5-rc08`）  
> **设计模式：** `Operate`（列表/追踪/更新/设置）+ `Read`（README/发布说明/提交记录）  
> **目标风格：** **克制的原生工具风格（Restrained Precision Native Utility）** — 充足留白、清晰的实底色阶层级、0.5dp 极细描边、轻量阴影与等宽数字排版；Android 13+ 可选液态玻璃增强（见 §1.2），关闭或低版本回到实底体系。

---

## 1. 架构与视觉硬约束

### 1.1 产品定位与扩展边界
CandyTick 是专注 Android 移动端体验的开源仓库版本追踪、多应用商店更新与应用分析工具，具备持续迭代与多源扩展定位。所有 UI 改版必须尊重以下架构边界，**严禁将扩展入口或状态逻辑写死/删减**：
- **路由与大屏容器（`AppNavHost`）：** 完整保留 miuix-nav 路由（`RouteHome`、`RouteAdd`、`RouteDetail`、`RoutePreview`、`RouteStoreUpdates`、`RouteStoreSettings`、`RouteSettings`、`RouteInspectSettings`、`RouteDownloadSettings`、`RouteDiagnosticsSettings`、`RouteTabOrderSettings`、`RouteGitHubAccelSettings`、`RouteOpenSourceLicenses`、`RouteAppDetail`、`RouteSnapshotDiff`），维持全局 640dp 内容列居中策略，保证手机、折叠屏与平板自动获得舒适行长。
- **多源扩展槽位：** 保留 `SourceProvider`（`provider` 字段）与 `StoreCatalog`（15 家应用商店协议与优先级配置）的 UI 展示与筛选扩展能力。
- **核心交互能力：** 保留多语言热切换（简/繁/英/日/韩，不重建 Activity）、三档桌面图标切换、首页五种排序/置顶/内联搜索/滑删撤销、详情三 Tab（README/Releases/Commits）及流式翻译、全局自更新浮层（`UpdateSheet`）与顶层反馈宿主（`FeedbackHost`）。

### 1.2 渲染与表面体系（铁律）
1. **README / 发布说明由原生 Compose Markdown 渲染器渲染，不再使用 WebView：** 相关缓存、过滚与翻译逻辑按原生列表处理，不再有 WebView 跨 Tab 复用与硬件加速约束。
2. **液态玻璃是可选增强（设置 → 外观，默认开启，仅 API 33+ 生效）：** 由 `isRuntimeShaderSupported()` 判定，关闭或不支持时一律回到下面第 3 条的实底体系，不创建离屏图层：
   - 根内容挂 `LocalRootBackdrop`（供浮层、确认框、Toast 采样），页面级顶栏/页签/搜索框用 `rememberOptionalGlassBackdrop` + `captureGlassBackdrop`；**禁止**在 `captureGlassBackdrop` 内部放采样同一 backdrop 的组件（循环采样会变成纯透明块）。
   - **适用面：** 顶栏（`GlassTopAppBar`）、底栏与侧栏、分段页签、业务浮层（`GlassBottomSheet`）、确认框（`GlassDialog`）、设置下拉（`GlassDropdownPreference`）、页面浮动搜索框与 Toast。
   - **不适用面（保持实底）：** 列表卡片、状态页、README 文档卡、骨架屏、设置里的 Switch / Arrow 行与下拉刷新头——miuix-glass 无对应版本，或位于不透明页面上没有玻璃意义。
   - 实底回退：所有页面顶栏、内容卡片、底部弹层、对话框与提示胶囊在关闭玻璃或 API 29–32 时均采用**统一的实底表面体系**。
3. **实底质感三要素：**
   - **Surface 色阶层级（Tonal Hierarchy）：** 通过 4 级低饱和中性实底区分画布、卡片、抬升区与浮层，而非依靠透明度或模糊。
   - **极细描边（Hairline Stroke）：** 以 `0.5dp` 低对比度边框界定卡片、输入框与浮层边界，替代厚重投影。
   - **轻阴影（Whispered Elevation）：** 仅用于 L3 浮动覆盖层（提示胶囊、弹出菜单、浮层上沿），浅色用低透明冷灰影、深色靠亮度阶梯与极细顶缘微亮边区分。
4. **玻璃浮层内部规则：**
   - 卡片统一走 `SheetCard`，开玻璃时底色为 `sheetCardColor()`（`GlassCardDefaults.color()` 的半透明填充），**不加描边**；描边只属于「按钮」（如 `SheetDestructiveAction`）与胶囊，用来界定半透明面上的可点击范围。
   - 浮层内输入框用 `GlassTextField` + 同款半透明填充（由 `LocalGlassSheetSurface` 触发），**不再叠 `Modifier.glass`**；页面浮动搜索框才叠 `Modifier.glass`。
   - 浮层内选中行、分隔线、危险操作色分别取 `sheetSelectedRowColor()`、`sheetDividerColor()`（基于 `onSurface` 的 4 态半透明发丝线：浅实底 10%、深实底/浅玻璃 11%、深玻璃 12%，避免 L0 卡片与半透明玻璃面吞掉分隔线；`12–16dp` 短竖线因视觉面积小，统一用 `1dp` 线宽 + `onSurface` 浅 18% / 深 22%）与语义 `error`，不在页面内另写。
   - **浮层内按压态防融底：** 浅色液态玻璃浮层中 `SheetCard` 亮底仅略高于外层玻璃底板，全局默认 10% 叠黑会把按住行压穿底板导致卡片轮廓融底；深色实底浮层中 L1 卡片（`#171A20`）默认 10% 叠白则会越过 L3 浮层（`#252A34`）造成层级倒挂。`CandyDialog` 与 `CandyConfirmDialog` 统一通过 `LocalIndication` 注入 `SheetPressIndication`（浅玻璃按压 `4.5%` / 悬停聚焦 `3%`、深玻璃 `6%` / `4%`、深实底 `5%` / `3.5%`，浅实底沿用全局 `MiuixIndication`），一次性覆盖浮层内所有卡片行、次级按钮与危险操作项；主按钮仍各自保持独立 `MiuixIndication`。
   - 半透明表面上的文字对比度必须在深色、浅色与复杂背景三种情况下人工验收，不依赖默认值。

---

## 2. 配色与多态（Color & Polymorphism）

### 2.1 视觉性格与静态默认色板（Mineral Cobalt）
默认采用冷静克制的 **Mineral Cobalt（矿物钴蓝 + 冷灰中性阶梯）** 色板：
- **品牌主色：** 沉稳、高辨识度的钴蓝（不使用紫蓝渐变或高饱和荧光色），在工具界面的大量中性留白中只用于**主要动作、当前选中态、可用更新提示与链接**，确保全屏彩色占比克制在 10% 以内。
- **中性底色：** 浅色采用带极微冷调的瓷白/浅灰底，避免刺眼纯白满屏；深色采用低眩光炭墨灰阶（`#0F1115` 起步，非纯黑 `#000000` 避免 OLED 拖影与过强对比），卡片与浮层逐级提亮。

### 2.2 四级中性实底表面阶梯（Surface Ladder）

| 层级 | 语义角色 | 浅色模式 (Light) | 深色模式 (Dark) | 对应 `MiuixTheme.colorScheme` 槽位 | 典型承载组件 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **L0** | **Canvas / Background** | `#F4F6F9` | `#0F1115` | `background` | 页面主画布、窗口底色、启动屏底色、全页顶栏实底（配 20dp `topEdgeFeather` 渐隐羽化） |
| **L1** | **Surface / Card** | `#FFFFFF` | `#171A20` | `surface` / `surfaceContainer` | 仓库卡片、商店应用卡片、设置分组容器、README 文档卡、输入框底、深色浮层内卡片（`sheetCardColor()`） |
| **L2** | **Elevated / Tonal Surface** | `#EAEFF5` | `#20242D` | `surfaceContainerHigh` / `secondaryContainer` | 次级嵌套区块（如 `AppLinkRow`）、搜索栏底、分段器轨道、未激活标签底 |
| **L3** | **Floating Overlay** | `#FFFFFF` | `#252A34` | `surfaceContainerHighest`（浮层容器显式指定） | `OverlayBottomSheet`、`OverlayDialog`、`OverlayListPopup`、`FeedbackHost` 提示胶囊 |

> **层级规则：**
> - 浅色模式下，L0 (`#F4F6F9`) 与 L1 (`#FFFFFF`) 靠明显明度差分离；L3 浮层在白底上叠加 `0.5dp` 极细描边与轻阴影，确保压在 L1 卡片上时轮廓清晰不融边。
> - 深色模式下，L0 → L1 → L2 → L3 严格按明度递增（`#0F1115` → `#171A20` → `#20242D` → `#252A34`），符合「越高越亮」的深色材质物理规律。
> - 开启液态玻璃时，L3 浮层与浮层内卡片改为半透明玻璃面，层级由玻璃材质与 `GlassCard` 填充表达；本表的实底色阶是关闭玻璃或 API < 33 时的回退基准，二者都要在深浅色下验收。

### 2.3 品牌色、辅助色、文字色、描边与语义色

| 类别 | Token 名称 | 浅色模式 (Light) | 深色模式 (Dark) | 对比度要求 / 用途 |
| :--- | :--- | :--- | :--- | :--- |
| **主色** | `Primary` | `#2658D6` | `#6FA0FF` | 主按钮底色、关键进度条、主图标强调（浅色配白字 `6.09:1`；深色配深墨字 `#0B152E` `7.02:1`，与 V3-B 海蓝宝石标识同源） |
| | `OnPrimary` | `#FFFFFF` | `#0B152E` | 主色按钮/徽章上的前景文字与图标 |
| | `PrimaryVariant` | `#1E4EC7` | `#87AAFF` | 文本链接、文本按钮、选中态文字、焦点高亮（在 L0/L1 上 ≥ 4.5:1） |
| | `PrimaryContainer` | `#E8F0FE` | `#1C2A4A` | 轻主色胶囊、当前选中的轻量标签、置顶标记底 |
| | `OnPrimaryContainer` | `#193E9E` | `#C7DAFF` | `PrimaryContainer` 上的文字与图标 |
| **文字** | `TextPrimary` | `#111622` | `#EEF1F6` | 标题、正文主内容（在 L1 上 ≥ 13:1） |
| | `TextSecondary` | `#4E586B` | `#A4AEBF` | 副标题、摘要、说明文本（在 L1 上 ≥ 6.5:1） |
| | `TextTertiary` | `#616D82` | `#8993A6` | 时间戳、次级元数据、占位提示（全表面常规小字 ≥ 4.5:1） |
| | `TextDisabled` | `#A6B0C2` | `#4E5666` | 禁用态文字与图标 |
| **描边** | `HairlineOutline` (`outline`) | `#DCE2EC` | `#2D3340` | 卡片外框、输入框未聚焦描边、胶囊边框（统一 `0.5dp`） |
| | `DividerLine` (`dividerLine`) | `#E6EBF2` | `#252B36` | 卡片内部分割线、顶栏滚动态底边线（统一 `0.5dp`） |
| | `WindowDimming` | `#520B0F19` (32%) | `#8A05070B` (54%) | 底部弹层与对话框背景遮罩 |
| **语义色** | `Success` / `Container` | `#137A55` / `#E5F5EE` | `#4DD19D` / `#142F25` | 已安装最新、下载完成、签名通过、同步成功（深色活跃徽章柔和调优：底 `#172B26`、字 `#63D1A7`、圆点 `#4DD19D`） |
| | `Warning` / `Container` | `#965405` / `#FDF3E3` | `#F0B44C` / `#332713` | 限流提醒、预发布版本（Pre-release）、缓存过期降级、移动网络确认（深色偶有徽章：底 `#2D2518`、字 `#E8B55B`） |
| | `Error` / `Container` | `#C42B37` / `#FCEBEC` | `#F57680` / `#3B1B20` | 请求失败、签名冲突、删除警示、错误反馈胶囊（深色停更徽章：底 `#331D22`、字 `#F59BA2`） |
| | `Info` / `Container` | `#0D70A3` / `#E6F4FC` | `#58C4F6` / `#132A3C` | 有新版本/新动态提示、系统信息说明（海蓝青色相与 `Primary` 区分，呼应 V3-B 标识青碧折光，L2 底面对比度 `4.70:1`）；`BranchChip` 统一为无描边等高软胶囊（非默认分支取 `primaryContainer` + `onPrimaryContainer`） |

### 2.4 多态与动态取色规则（ThemeMode & Dynamic Color）
1. **主题模式：** 保留 `ThemeMode` 三档切换（`SYSTEM` 跟随系统、`LIGHT` 浅色、`DARK` 深色）。
2. **动态取色（Material You / Monet，Android 12+ 可选扩展）：**
   - 直接依托 `miuix-ui 0.9.5-rc08` 原生提供的 `ThemeController` + `ColorSchemeMode`（`System` / `Light` / `Dark` / `MonetSystem` / `MonetLight` / `MonetDark`）与 `DynamicColors_androidKt` 能力，不手写脆弱的反射取色。
   - **默认开启静态 Mineral Cobalt 色板**，当用户在设置中开启「动态取色（跟随壁纸）」且系统为 Android 12+ 时，切换至 `Monet*` 模式；Android 10–11 自动回退静态色板。
   - **动态取色约束：** 无论是否启用动态取色，**表面阶梯必须保持实底与低饱和度**，**四大语义色（Success / Warning / Error / Info）保持固定高辨识度不随壁纸漂移**，避免绿色壁纸下分不清成功与普通按钮、红色壁纸下分不清错误与主按钮。
3. **53 槽全量映射：** 静态主题通过 `lightColorScheme(...)` / `darkColorScheme(...)` 全量覆盖 `miuix-ui` `Colors` 的全部 53 个槽位，严禁残留库默认蓝色。
4. **README 与 Markdown 交互联动：** 原生 Compose Markdown 渲染器直接读取当前生效的 `MiuixTheme.colorScheme`（正文取 `onSurface`、次字取 `onSurfaceVariantSummary`、链接取 `primaryVariant`、背景取 `surfaceContainer`、代码块底取 `surfaceContainerHigh`、边框取 `dividerLine`），确保浅/深色与动态取色切换时 README 与原生卡片无缝一致；全站 Markdown 支持文本选择（通过 `ReadOnlyTextContextMenuToolbarProvider` 消除取消选区时的孤立「全选」闪现）、代码块语言头栏与一键复制（无语言块悬浮圆底隔离横滚文字），以及全屏截图/图片画廊查看器（1x–4x 缩放、暗/亮画布切换与系统栏图标联动、原图/动图保存与分享）。

### 2.5 状态栏、导航栏与窗口底色（Edge-to-Edge）
- **窗口配置：** `enableEdgeToEdge()` + `WindowCompat.setDecorFitsSystemWindows(window, false)` + `window.isNavigationBarContrastEnforced = false`（消除三键导航栏灰色半透纱罩）。
- **图标对比度：** `WindowCompat.getInsetsController(window, view)` 严格同步：
  - 浅色主题：`isAppearanceLightStatusBars = true`，`isAppearanceLightNavigationBars = true`（深色图标）。
  - 深色主题：`isAppearanceLightStatusBars = false`，`isAppearanceLightNavigationBars = false`（浅色图标）。
- **防切换闪白：** 每次 `dark` 状态变更时，同步更新 `window.decorView.setBackgroundColor(background.toArgb())`，消除暗色内容下透出浅色窗口底的闪白问题。
- **反色保护：** 保持 `AndroidManifest.xml` 中 `android.vivo_nightmode_support = false`，防止国产 ROM 强制二次反色破坏对比度。

---

## 3. 排版与字号字重（Typography）

### 3.1 字体栈与 `miuix 0.9.5-rc08` `TextStyles` 映射
遵循 Android 原生阅读习惯，采用**系统无衬线字体**（英文 Roboto / 中文系统默认 Noto Sans CJK）作为界面主字体，**系统等宽字体（`FontFamily.Monospace`）**专用于技术标识符（版本号、Commit SHA、包名、文件路径、错误码）。

通过 `MiuixTheme(colors = ..., textStyles = CandyTextStyles)` 统一覆写 `miuix-ui 0.9.5-rc08` 的 `TextStyles` 14 槽位，**禁止在业务页面随意硬编码零散字号**：

| 语义角色 | `MiuixTheme.textStyles` 槽位 | 字号 (`sp`) | 行高 (`sp`) | 字重 (`FontWeight`) | 字距 (`sp`) | 使用场景 |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| **大标题** | `title1` | `28sp` | `34sp` | `Bold (700)` | `-0.2sp` | 展开态顶栏大标题（如使用大顶栏） |
| **页面标题** | `title2` | `22sp` | `28sp` | `SemiBold (600)` | `-0.1sp` | 浮层标题、空态/错误态主标题 |
| **顶栏标题** | `title3` | `18sp` | `24sp` | `SemiBold (600)` | `0sp` | `SmallTopAppBar` 页面主标题、弹窗主标题 |
| **卡片/分组标题** | `title4` | `16sp` | `22sp` | `SemiBold (600)` | `0sp` | 仓库名、应用名、Release 标题、表单区块头 |
| **强正文** | `headline1` | `16sp` | `22sp` | `Medium (500)` | `0sp` | 设置行主标签、列表次级强调标题 |
| **次强正文** | `headline2` | `15sp` | `21sp` | `Medium (500)` | `0sp` | 分段 Tab 标签、开关行标题、底部操作项 |
| **区块小标** | `subtitle` | `13sp` | `18sp` | `SemiBold (600)` | `+0.2sp` | 设置分组小标题（`SmallTitle`）、列表日期/分类头 |
| **默认正文** | `main` / `body1` | `15sp` | `22sp` | `Normal (400)` | `0sp` | 输入框文本、对话框说明、常规正文 |
| **长文正文** | `paragraph` | `15sp` | `24sp` | `Normal (400)` | `0sp` | Release Notes Markdown 正文、Commit 详情正文（行高比 1.6× 保障阅读呼吸感） |
| **次级正文** | `body2` | `14sp` | `20sp` | `Normal (400)` | `0sp` | 仓库简介、设置项副说明、卡片摘要、提示胶囊文案 |
| **按钮文本** | `button` | `15sp` | `20sp` | `SemiBold (600)` | `0sp` | 主/次按钮、确认操作按钮 |
| **辅助说明** | `footnote1` | `13sp` | `18sp` | `Normal (400)` | `0sp` | 时间戳、元数据、商店来源名 |
| **微标签/徽章** | `footnote2` | `12sp` | `16sp` | `Medium (500)` | `+0.1sp` | 版本号徽章、Pre-release / 更新标签、底部导航标签（启用 `OpticalCenterLineHeightStyle`） |

> **语义与等宽扩展样式（扩展 Token，不侵入 `TextStyles` 14 槽）：**
> - `OpticalCenterLineHeightStyle`：`LineHeightStyle(Alignment.Center, Trim.None)`，统一应用于 `button`、`footnote2`、`BadgeNumericStyle` 与 `MonoTokenStyle`，保持标准行盒高度同时消除中英文胶囊垂直偏下。
> - `LabelStrongStyle`：`13sp` / 行高 `18sp` / `FontWeight.Medium`，用于版本对比、筛选芯片与次级强调标签；多态 Tab / 芯片 / 底栏选中态保持恒定 `Medium` 字重（靠实底容器与高对比前景色区分，消除切换横向位移）。
> - `SectionLabelStyle`：`13sp` / 行高 `18sp` / `FontWeight.SemiBold` / 字距 `+0.1sp`，用于 Release 折叠头与内联强调操作。
> - `BadgeNumericStyle`：`12sp` / 行高 `16sp` / `FontWeight.SemiBold` / 字距 `+0.1sp` / `tnum` / 光学居中，用于底栏计数角标、Release 徽章与安装包计数。
> - `MonoTokenStyle`：`12sp` / 行高 `16sp` / `FontFamily.Monospace` / `FontWeight.Medium` / `tnum` / 光学居中，用于 `v1.2.3`、短 SHA `a1b2c3d`、子文档路径、错误码 `HTTP 403`。
> - `MonoCodeBlockStyle`：`13sp` / 行高 `20sp` / `FontFamily.Monospace`，用于 Release Notes 代码块与英文提交原文（Commit 中文译文自动切换至无衬线 `body2`）。

### 3.2 数字防跳动规范（Tabular Numerals）
所有**会动态变化或需要纵向对齐的数字**必须声明 `fontFeatureSettings = "tnum"`：
- 下载进度百分比（`42%`）与实时吞吐/已下载体积（`12.4 / 28.0 MB`）。
- 仓库 Star 数、更新计数角标、商店扫描进度（`14 / 38`）。
- 相对时间与版本比对（`1.4.2 → 1.5.0`）。
- 额度与千位计数（如 API 限额 `4,925 / 5,000`）：同屏数字统一千分位分隔（`%,d`）；若配进度条，文案首读项与进度条含义保持同向（进度条表示剩余时先报剩余再报已用）。

### 3.3 系统字体放大（`font_scale` 1.3×–1.5×）防溢出策略
1. **全量 `sp` 与弹性高度：** 严禁给文字使用 `dp`；严禁对包含文本的卡片、列表行、按钮、Tab 或提示胶囊设置固定 `height(...)`，一律使用 `heightIn(min = ...)` + 上下 `padding`。
2. **截断与换行分流：**
   - 单行标识（顶栏标题、仓库名、包名、Tab 文字）：`maxLines = 1` + `overflow = TextOverflow.Ellipsis`。
   - 极短居中主标题与提示胶囊（`FeedbackHost` 配套首帧宽度收缩、`StatusPage` / `ListEmptyState` 主标题）：启用 `LineBreak.Heading`，保证折行时两行宽度均衡、无孤儿尾词；**居中多行说明与副标题**（浮层摘要 `SheetSummaryText`、`StatusPage` 副标题与首页空态副标题）统一通过 `BalancedCenteredText`（`TextMeasurer` 首帧同步测量）在自然折行掉孤儿尾字时优先在语义标点（含 `·`）处断行，既不劈开中文词组也不出现极短尾行；**左对齐正文说明、关于页标语、FAQ 问句与错误横幅禁止使用 `LineBreak.Heading` 或强制标点断行**。
   - 多行描述（仓库简介、Commit 摘要）：`maxLines = 2` + `TextOverflow.Ellipsis`。
3. **操作区防挤压：** 列表行与卡片中，左侧主内容容器必须使用 `Modifier.weight(1f)`，右侧主按钮/状态徽章保留固有宽度，必要时允许主/次信息拆为双行流式排列（`FlowRow`），绝不截断「更新 / 安装 / 重试」等关键按钮文字。
4. **验收门禁：** 每个核心页面在真机/模拟器开启 `font_scale = 1.3` 时不得出现文字重叠、裁切或按钮溢出屏幕。

---

## 4. Loading 与状态反馈规范（Loading & States）

### 4.1 双向防闪烁原则（宽限期 + 最小驻留）
- **被动加载用进场宽限：** 页面首次加载、切页或缓存命中/快速网络响应（`< 100ms`）时，**禁止先闪一下骨架屏或转圈再出内容**；仅当加载持续超过 `100ms` 且当前无可用缓存数据时，才淡入加载占位态。
- **主动动作 0ms 即显 + 最小驻留 + 单向演进：** 用户主动点击触发的保存、校验、刷新动作（如保存快照、按钮提交）应 **0ms 即刻露出忙碌态**，一旦露出至少驻留 `380–420ms`（系统关闭动画时零延迟透传），杜绝快返回时的 1–3 帧闪灭；主文案保持静止，细粒度进度计数延迟 `300ms` 后作为次级等宽副行柔和淡入并**单向演进**（已露出则持续到完成，绝不中途跳回缩窄）；顶栏动作钮在主体已有居中 loading 时采用 `busy` 态（延后 `80ms` 按压释放周期再锁触摸，不闪灰、不腰斩松手动画、同时防重入）。

### 4.2 四类状态分层规范

| 状态类型 | 适用场景 | 视觉形态与组件 | 交互与防抖规则 |
| :--- | :--- | :--- | :--- |
| **1. 页面级骨架屏** | 首次无缓存加载首页、详情页（README / Releases / Commits）、发现列表、商店更新扫描、自更新日志 | L1 实底卡片容器 + `onSurface` 实底圆角占位条（`8dp` 圆角），单程 `900ms` 亮度呼吸（亮色 alpha `0.04 ↔ 0.12`、静态 `0.08`；暗色 alpha `0.045 ↔ 0.145`、静态 `0.095`），低动效模式与复挂静态骨架保持中值 | 骨架与真实内容复用相同卡片宽度与圆角；README 骨架与内容挂载在同一 `LazyColumn` key 下，通过遮罩淡出切换，杜绝外框跳闪 |
| **2. 局部加载指示器** | 按钮提交（校验 Token、添加仓库）、单行检查更新、APK 下载进度、商店扫描、README 流式翻译 | 按钮内联加载指示替换图标且保持按钮宽度不塌缩；线性进度条采用 `LinearProgressIndicator`（全圆角实底空轨 + `Primary` 进度，下载 `4dp` / 扫描 `2dp`），`0%` 时隐去左端圆帽色块（`0% → 0.5%` 线性渐显），定长 ↔ 不定长采用常驻纯空轨 + 透明前景交叉淡化；下载左侧主状态文案（获取地址 / 百分比 / 校验中）统一 `13sp Medium`（`LabelStrongStyle`、`18sp` 行高）+ `onSurfaceContainer`，右侧体积用 `12sp` 浅灰 `onBackgroundVariant` | 下载中保持「取消」可点，同位切态零高度抖动、零明暗跳变，且仅当前活跃进度层保留无障碍进度语义；流式翻译在文档顶部展开轻量化进度条（`已完成 X / Y 段` + 停止按钮），不阻塞已渲染正文阅读 |
| **3. 下拉刷新** | 首页仓库同步、详情页刷新、商店更新重新检查 | 使用 `miuix-ui` `PullToRefresh` + `rememberPullToRefreshState`，指示器色取 `PrimaryVariant` | 刷新期间**完整保留当前列表与滚动位置**（不清空、不跳顶）；完成后轻触觉反馈，若无变化静默收起 |
| **4. 空态 / 错误态 / 缓存降级** | 无订阅、搜索无结果、无 README、网络/API 限流错误、有缓存但后台同步失败 | **整页空/错态（`StatusPage`）：** 居中 48dp 低饱和圆底图标 + `title2` 标题 + `body2` 清晰原因（错误附带等宽短错误码）+ 1 个明确主按钮（如「添加仓库」「重试」）及可选次级文字动作（如「导入已有订阅」）。<br>**缓存降级态（`ErrorBanner`）：** 当本地已有缓存但本次刷新失败，顶部展示非阻塞 L2/Warning 实底提示条（含原因 + 重试），不覆盖下方可读内容 | 严禁出现无文案的纯空白页；错误提示必须给出可执行下一步（重试 / 配置 Token / 检查网络） |

### 4.3 瞬时反馈胶囊（`FeedbackHost`）
- 位于根 `Scaffold` 之上，底部居中，统一最小高度 `48dp`（`heightIn(min = 48.dp)` 弹性适配大字体）、`14sp (body2)` 文案、`20dp` 状态图标；API 33+ 开启液态玻璃时采样 `LocalRootBackdrop` 并叠半透明 tonal 底保障文字对比度，关闭玻璃或 API < 33 回退**实底 L3 表面 + `0.5dp` 极细描边 + 轻阴影**（浅色 `Black 11%` 阴影 + `outline`，深色 `Black 36%` 阴影 + `White 9%` 微亮边）。
- 多行折行启用 `LineBreak.Heading` 并首帧收缩至实际最长行宽，消除右侧空白；错误码采用 `6dp` 圆角等宽紧凑技术标签，操作按钮（`6dp` 同心内边距、`48×48dp` 热区）与错误码标签均遵循 L3 浮层深浅呼应法则（深色以主色/错误色 20%–22% 叠亮预合成实底 + 轻细边，浅色走 `*Container` + 轻细边）。
- 位置通过 `WindowInsets.navigationBars.add(64.dp).union(WindowInsets.ime)` 避让导航栏与软键盘（含 `24dp` 下缘柔影缓冲），首页底栏叠加 `32dp`、常规底部弹层叠加 `56dp`（主按钮下方含次级链接栏的 `UpdateSheet` 叠加 `84dp`、`StoreUpdateSheet` 叠加 `108dp`）。
- 停留时长分档：普通短提示 `2.0s`、错误提示 `3.5s`、带操作按钮默认 `4.5s`（列表删除「撤销」`5.0s`），统一接入 `AccessibilityManager.calculateRecommendedTimeoutMillis`；进出场**只做原位淡入淡出（150ms 快显）+ 0.96→1.0 微缩放（220ms 落位），不做位移**，且在 `AnimatedVisibility` 内侧预留阴影外扩缓冲（左右/上 `16dp`、下 `24dp` 完整覆盖 `12dp` 模糊 + `4dp` 偏移尾羽）避免进出场直边裁切。

---

## 5. 过渡与动效规范（Motion & Transitions）

### 5.1 动效原则
- **克制、指向明确：** 动效仅用于表达空间关系（页面层级、面板展开、状态切换），不拖慢高频操作。
- **物理真实、无多余回弹：** 界面元素以快速起步、平稳落位（Decelerate）为主，避免多余回弹和晃动。

### 5.2 统一时长与缓动阶梯（`Motion` Token）

| 档位 | 时长 | 缓动曲线 | 典型应用场景 |
| :--- | :---: | :--- | :--- |
| **`PRESS`** | `80ms` | 线性 / 即时 | 卡片、列表行、图标按钮按压染色（按下即显，松手保持 80ms 后淡出） |
| **`MICRO`** | `150ms` | `DecelerateEasing()` | 小元素显隐、徽章变化、README 遮罩淡出、列表项增删 |
| **`PHASE`** | `180ms` | `DecelerateEasing()` | 同容器状态相变（下载按钮「更新 → 进度 → 安装」的 `AnimatedContent` + `SizeTransform` 同步） |
| **`PANEL`** | `220ms` | `DecelerateEasing()` | 搜索栏展开收起、提示胶囊进出、折叠面板（Release Notes / Commit 正文）、顶栏滚动态边界线淡入 |
| **`NAV`** | `260ms` | `LinearOutSlowInEasing` | `miuix-nav` 页面前进/返回转场 |
| **`PROGRESS`** | `300ms` | `LinearEasing` | 下载进度条平滑插值（进度单调，线性才不误导用户） |

### 5.3 核心交互动效细则
1. **页面切换与预测性返回（`miuix-nav`）：**
   - 前进：新页 100% 不透明自右侧滑入（`+100% → 0`），旧页向左 25% 视差退让（`0 → -25%`），全程无交叉透明，避免两页顶栏叠字。
   - 返回：严格镜像（顶页滑出右侧，下层页从 `-25% → 0` 归位）。
   - **预测性返回（`predictivePopTransitionSpec`）：** 强制使用 `LinearEasing` 逐帧跟手，确保位移与手指严格 1:1 对应。
   - **全局图片查看器返回优先级：** `MarkdownImageViewerOverlay` 挂载在根 `Scaffold` 与 `NavDisplay` 上方，按 `key(active.id)` 动态注册 `BackHandler`，确保在详情页或底部弹层上方点开大图时，首次返回直接关闭图片查看器而不穿透底层页面或浮层。
2. **弹窗与底部抽屉：**
   - 开玻璃时使用 `GlassBottomSheet` / `GlassDialog` 的原生入场动效与模糊面（采样根 backdrop）；关玻璃或 API < 33 回退 `OverlayBottomSheet` 原生 `SheetMotion`，实底滑入/微缩放 + 遮罩平滑淡入，不触发离屏模糊计算。
3. **Tab 与状态切换：**
   - 详情页与商店更新页的 `HorizontalPager` 与分段 Tab 双向联动；点击 Tab 跨多页跳转时走平滑短距切换，切换瞬间不销毁已加载的 README 内容。
4. **列表交互：**
   - 列表排序/同步重排采用无回弹弹簧（`dampingRatio = 1f`, `stiffness = 260f`）。
   - 右滑删除（36% 阈值或明确快甩，配 `5s` 可撤销提示胶囊）、左滑置顶/取消置顶（28% 阈值 + 橡皮筋阻尼限幅），并支持**长按卡片弹出快捷操作浮层**（仓库身份头 + 置顶/删除等宽双按钮）：前置方向锁不吞纵向滚动，支持反悔急拉取消，带明确阈值触觉反馈与图标旁短文字标签渐显。
5. **同位状态相变与浮层退场留帧：**
   - 同容器/同位置的文案与动作区切换（如 `statusTextTransition`、`downloadActionTransition`）统一采用**无空窗同步交叉淡化**（退场 `PRESS 80ms` 快于进场 `PHASE 180ms Decelerate`），禁止通过 `enterDelay` 制造透明空白低谷；发生尺寸变化时同步配合 `SizeTransform` 或 `CandyExpandableVisibility`，禁止在卡片/浮层内用裸 `if` 硬插导致高度跳动。
   - 条件弹窗/底部浮层及状态容器在关闭退场期间须冻结末帧展示数据（或通过 `AnimatedContent` 参数消费状态，如快照捕获 `SnapshotCapturingView` 锁存最后有效进度），避免退场第 0 帧标题、计数或正文清空塌陷；跨配置变更的凭据类全局浮层（令牌与翻译配置）由 `GlobalOverlayState.Saver` 统一持久化挂载与显隐状态。
6. **关于页品牌签名动效（`AboutBrandHeader` / `CadenceAuraController`）：**
   - **可见起手与转场衔接：** 关于页 `64dp`（圆角 `18dp`）图标在进入页面的 `260ms` 右侧滑入期间始终以 100% 完整静态态呈现，不以空底板或半透明起手；首次入场等待 `180ms`（页面接近落位）后触发 `840ms` 节拍声场动效，并由页面层 `rememberSaveable` 记录已播状态，避免 `LazyColumn` 回收滚回顶部或配置变更时重复播放。
   - **无裁切外场与内部协同：** 顶栏已呈现应用名，头部不再重复应用标题，改为 `64dp` 图标上下各留 `24dp` 对称光学净距（下方折算 `40dp` 版本胶囊热区自带的 `8dp` 透明余量），再以 `10dp` 紧密编组版本胶囊与一句话定位、`24dp` 分隔下方区块；外层 `drawBehind` 绘制的瞬态辉光（外扩 `≤ 24dp`）与方圆渐变波纹（最大外扩 `22dp`，首圈 `1:30` 星点按 `√2 × (half - r) + r` 贴轨）完全消散在留白内不撞字，静止态辉光归零。外场配色跟随页面深浅底色（`LocalDarkTheme`）而非图标风格，确保「深色图标 + 浅色底」与「浅色图标 + 深色底」均有清晰对比度。图标本体同步配合 Z 轴微浮起（`1.0 → 1.05 → 1.0`）、`-12°` 摆轮式旋正、`1:30` 节拍点径向微弹、底板天光/青碧充能与斜向釉面掠光，S1 三层下投影与左上光源始终保持世界坐标系恒定。
   - **Tap-to-Tick 连敲与零空闲功耗：** 开启系统动效时点击图标（`90ms` 防抖）可连续叠加最多 5 圈波纹并触发 `TextHandleMove` 轻触觉（被动进页不震动），外层保留 `64dp` 静止热区、内层同步缩放图标与圆角按压态；帧循环由 `withFrameNanos` + `Channel` 驱动并在波纹消散后彻底挂起（待机 0fps、Draw 阶段延迟读取做到 0 重组、复用 `CadenceBadgeFrame` 避免逐帧分配）。
7. **低动效偏好（Reduce Motion）：**
   - 统一通过 `rememberMotionEnabled()` 监听 `Settings.Global.ANIMATOR_DURATION_SCALE != 0f`。
   - 关闭动画时：所有 `AnimatedVisibility` / `AnimatedContent` 退化为 `EnterTransition.None` / `ExitTransition.None` + `snap()`，骨架屏停止呼吸动画，开屏退场直接 `provider.remove()`，关于页图标直接静态呈现且不挂载点击重播热区。

---

## 6. 品牌标识与 Android 工程细节

### 6.1 品牌标识与自适应图标（Adaptive Icon）
- **品牌几何符号：** 围绕「Candy（糖果/模块颗粒）」与「Tick（刻度/版本对勾）」构建几何标识——由**圆角几何外环与居中刻度/对勾**构成，不使用高光拟物与复杂多层径向模糊渐变，在 24dp 通知小图标到 108dp 桌面图标尺寸下均保持清晰。
- **Android Adaptive Icon 规格：**
  - 画布固定 `108×108dp`（`viewportWidth="108"`, `viewportHeight="108"`）。
  - 系统裁剪视口 `72×72dp`；**核心图形严格控制在居中 `66dp` 直径安全圆内**（半径 `≤ 33dp`，距画布边 `≥ 21dp`），确保在圆形、方圆（Squircle）、圆角矩形、水滴等所有 OEM 桌面遮罩下均无裁切。
  - **三层完整配置：** `<background>`（浅色海蓝宝石釉底 `#4585FF → #295EE0 → #1C44BA` 配左上天光与右下青碧折光；深色炭墨极夜 `#222836 → #151922 → #0D1017` 配克制蓝调天光与青碧微折光，去外环避免 OEM 方圆贴边）、`<foreground>`（P1 黄金比例 `r=18.2 / sw=5.2 / core=7.0 / dot=3.3` 的深浅同源霜白浮雕刻度环 + 冰透琉璃核 + 冰白蓝韵 1:30 节拍点 + S1 三层洁净下投影）、`<monochrome>`（同比例纯白剪影用于 Android 13+ 桌面主题图标），并配套 `mipmap-mdpi` 至 `mipmap-xxxhdpi` 4× 超采样抗锯齿兼容位图（`mipmap-xxxhdpi` 为 `384×384` 并覆盖浅/深三套）。
- **三档可切换桌面图标兼容：** 保留 `AndroidManifest.xml` 中 `LauncherLight`（Manifest 默认启用以兼容 1.x 升级，避免老用户丢快捷方式或出双图标）、`LauncherDark`、`LauncherSystem` 三个 `activity-alias` 入口；业务默认偏好为「跟随系统」，运行期按系统深浅在 `LauncherLight` 与 `LauncherDark` 间原子切换。
- **文档与网页 SVG 徽标：** `docs/images/logo-light.svg` 与 `docs/images/logo-dark.svg` 采用 `320×320`（展示尺寸 `80×80` 的 4× 整数倍）并直接以圆角 `<rect rx="26">` 绘制底板，避免使用 `<clipPath>` 导致浏览器渲染圆角锯齿。

### 6.2 启动屏衔接（SplashScreen）
- 依托 `androidx.core:core-splashscreen:1.2.0`（`Theme.CandyTick.Splash`）。
- `windowSplashScreenBackground` 严格等于对应模式的 **L0 `Background`**（浅色 `#F4F6F9`、深色 `#0F1115`），与首帧 Compose 首页底色完全一致，避免冷启动闪白或底色跳变。
- `windowSplashScreenAnimatedIcon` 使用独立静态纯平无影矢量 `@drawable/ic_splash_logo`（浅/深色分套，严格对齐 P1 黄金比例，在 L0 画布上锐利无脏边，避免与系统启动缩放产生动效冲突）。
- 退场动画：真冷启动执行 `200ms` 整屏同步平滑淡出 + 图标微呼吸缩放（`1.0 → 1.04`，`DecelerateInterpolator`）；后台被杀冷重建（`savedInstanceState != null`）与低动效模式下直接 `provider.remove()` 零延迟直达，并安全判空 `iconView` 兼容 OEM 空开屏场景。

### 6.3 Edge-to-Edge 安全边距与软键盘避让（Insets）
- **单点消费原则：** 避免双层叠加 `statusBarsPadding()` 或 `navigationBarsPadding()` 导致大黑边/大白边。
  - **顶部：** 由每页 `SmallTopAppBar` / `TopAppBar` 统一消费 `WindowInsets.statusBars` 与顶部 `displayCutout`；列表内容通过 `Scaffold` 的 `contentPadding` 起始，不出现顶栏下方裸露硬切边。
  - **底部（列表/滚动页）：** 内容列表 `LazyColumn` 的 `contentPadding` 底部叠加 `WindowInsets.navigationBars` + `16dp` 呼吸留白，使最后一张卡片可完整滚到系统手势条上方。
  - **底部弹层（`CandySheet`）：** 弹层底板通底铺满，内部容器显式叠加水平 `displayCutout.union(navigationBars)`、底部 `navigationBars` 与 `imePadding()`（含输入框的弹层如 Token / 翻译设置 / 重命名），并在宽屏下居中限宽 `640dp` 对齐主内容列，确保确认按钮不被手势条、挖孔或软键盘遮挡。
  - **软键盘避让：** `MainActivity` 维持 `android:windowSoftInputMode="adjustResize"`；搜索页/添加页/表单页在输入区或滚动容器上应用 `Modifier.imePadding()`。
  - **横屏/大屏：** `AppNavHost` 消费两侧 `displayCutout.union(navigationBars)` 水平安全边距，宽屏内容列按模式居中限宽（阅读/设置/弹层 `640dp`，首页列表/商店/应用分析等操作页 `720dp`）；`themes.xml` 声明 `windowLayoutInDisplayCutoutMode="shortEdges"` 保证冷启动首帧无缝铺满挖孔区。

### 6.4 触控热区、间距网格与圆角体系
- **间距基准：** 严格使用 `4dp` 基准网格（页面左右边距 `16dp`、卡片间距 `10dp–12dp`、仓库/商店/添加预览卡片内边距统一 `horizontal = 16dp, top/vertical = 12dp`、区块间距 `20dp–24dp`）；首页与详情页统一采用 `48dp`（圆角 `12dp`）仓库头像，`RepoIdentityHeader` 右侧列统一 `spacedBy(6.dp)`，全站微状态胶囊统一 `vertical = 2dp`（`20dp` 等高体系）；四套视觉选择器弹层采用 `14dp` 内圆角 + `5dp` 边距 = `19dp` 外圆角同心几何。
- **L0 画布轻量工具栏 / 分组操作栏规范：** 位于 L0 画布、介于分段页签与首张 L1 卡片之间的次级工具栏（如「已忽略」顶部说明与「全部恢复」、「已安装」与应用分析页的筛选/排序栏），严禁将带底色描边的实体按钮裸浮在 L0 画布上与纯灰说明并排（避免左轻右重及与下方卡片内按钮右缘错位 `16dp`）；筛选/排序胶囊栏统一复用 `CandyFilterSortBar`（尾随动作按条件显示时由内容自身提供起始间距，隐藏时不占外层行距），轻量文字工具栏统一采用「左 `14dp` 柔灰图标 + 精简说明，右 `14dp` 图标 + 主色 `CompactTextAction`（`offset(x = TextActionInset)` 右缘齐平，批量动作仅 `≥ 2` 项时显示）」。所有工具栏均须**按视觉可见边折算净距**，通过 `compactTouchHeight` 保留完整 `48dp` 触控热区并将布局占位收紧至视觉高度（筛选胶囊栏 `36dp` + `top = 2dp`、轻文字工具栏 `26dp` + `top = 0dp`），使各页签「分段栏下沿 → 首项可见顶边」统一锁定 `14dp`（实底 `10dp`）、「首项可见底边 → 首张卡片」紧凑落在 `10–14dp`。
- **浮层内部间距角色（按关系定，不定单一值）：** 同一组内相邻元素（说明文字与输入框 `8dp`、按钮与按钮 `10dp`）紧靠；不同组之间（卡片与卡片、卡片与操作区）`12dp`；可点击目标之间不少于 `8dp`。隐藏态的可折叠子项不得留在带 `spacedBy` 的列里（会多出一份间距），需和相邻元素包在同一组里。当浮层内含 `verticalScroll` 且使用 `LinkText(alignInk = true)` 时，`CandyDialog` 传 `contentHorizontalPadding = 8.dp` 并将剩余 `8.dp` 放入滚动内容内部，确保 `±8dp` 负偏移按压墨迹不被滚动视口裁切。
- **凭据类配置弹层规范（GitHub 令牌 / 翻译密钥）：** 密码框浮动标签使用中性名词（如「个人访问令牌」「API 密钥」），避免已填态仍显示「粘贴…」指令；输入非空时尾部提供一键清空 + 显隐切换；已保存且未改动时主按钮保持禁用（仅凭据失效或编辑后激活）；已保存态在底部提供显式警示色「移除」文字动作，不依赖用户手动删空输入框隐式触发。
- **圆角体系：**
  - 大容器/底部弹层顶角：`20dp`
  - 常规卡片（`Card`）/ 对话框：`16dp`
  - 输入框 / 全站实体操作按钮（含 `CompactActionButton`）/ 分段器容器：`12dp` Squircle（仅 Toast 内部操作钮沿用 `18dp` 同心圆角贴合 `24dp` 胶囊外廓）
  - 内部次级区块 / 列表项选中底：`10dp`
  - 提示胶囊 / 状态标签 / 筛选胶囊 / 计数微标：`999dp`（全圆角胶囊，与 `12dp` 方圆角操作按钮形成清晰视觉语法区分）或 `6dp`（紧凑技术标签）
- **最小触控热区：** 所有图标按钮、卡片内次级操作、折叠开关、徽章可点击项均满足 **`≥ 48×48dp`**（视觉图标可为 `20dp–24dp`，通过外围透明热区补足），相邻可点击目标间距 **`≥ 8dp`**。

### 6.5 `miuix 0.9.5-rc08` 真实组件库能力与工程约束
基于对本地 `top.yukonga.miuix.kmp:miuix-ui / miuix-preference:0.9.5-rc08` 的实际核对，全应用遵循「非必要不自绘、优先使用原生能力与官方参数定制」原则：

| 维度 | 允许且优先使用的 `miuix 0.9.5-rc08` 真实 API | 禁用 / 规避项与工程注意事项 |
| :--- | :--- | :--- |
| **主题入口与反馈** | `MiuixTheme(controller: ThemeController, textStyles, content)`；`ColorSchemeMode`（含 `MonetSystem/Light/Dark`）；全局 `LocalIndication` 统一使用 `MiuixIndication`（浮层内由 `CandyDialog` / `CandyConfirmDialog` 按表面档位覆写为 `SheetPressIndication` 防融底） | 静态 `MiuixTheme(colors = ...)` 不会自动同步 `LocalContentColor`，在 `CandyTickTheme` 中统一补齐 |
| **页面脚手架与顶栏** | `Scaffold`、`SmallTopAppBar`、`TopAppBar`、`GlassTopAppBar`、`MiuixScrollBehavior`、`rememberTopAppBarState` | 开启玻璃时用 `GlassTopAppBar`（带渐进模糊，此时不再叠 `topEdgeFeather`）；关闭或 API < 33 回退 **L0 实底不变色 + 20dp `topEdgeFeather` 顶缘渐隐羽化** |
| **卡片与表面** | 纯原生 `Card(colors = CardDefaults.defaultColors(...), cornerRadius = 16.dp)`、`HorizontalDivider`、`SmallTitle` | 去掉自绘卡片描边与自研 `CardPressIndication`，靠 L0/L1 实底色阶、Squircle 曲率与全局 `MiuixIndication` 建立层次；含嵌套子按钮的卡片走 Main-pass `clickable` 避免子按钮与父卡片双响 |
| **浮层与弹窗** | `GlassBottomSheet`、`GlassDialog`（关玻璃时 `backdrop = null` 回退 L3 实底）、`OverlayBottomSheet`、`OverlayListPopup` | 业务浮层统一走 `CandyDialog`、短确认框统一走 `CandyConfirmDialog`，**禁止业务代码直接调用 `GlassBottomSheet` / `OverlayBottomSheet` / `OverlayDialog`**；全应用所有浮层（确认、提醒、排序/筛选、快捷操作、选择器、表单、更新详情与协议正文）统一收口到基于原生 `OverlayBottomSheet` 的 `CandyDialog`（贴底贴边、20dp 顶圆角；开玻璃时为玻璃面 + 半透明无描边 `SheetCard`，关玻璃时为 L3 实底 + 冷墨遮罩 + 原生无描边 `SheetCard`/`Card`；内容用 `BasicComponent`/`TextButton`，危险次级操作用 `SheetDestructiveAction`） |
| **输入与设置生态** | 状态式 `TextField`（L2 `surfaceContainerHigh` 实底无描边）、`SwitchPreference`、`ArrowPreference`、`OverlayDropdownPreference`、`OverlaySpinnerPreference`、`RadioButtonPreference`、`CheckboxPreference` | 输入框统一走 `CandyTextField`：开玻璃时，页面浮动搜索框用 `GlassTextField` + `Modifier.glass`，浮层内输入框用仅带半透明填充的 `GlassTextField`。保留 `CandyTextField` 层的本地回声队列（防快打/拼音吞字）与最大长度/密码遮罩；设置项前置图标采用原生 `startAction`（20dp 线框图标 + 12dp 图文距），去掉自绘方形 `IconChip`；全应用设置单选（语言、深浅模式、桌面图标、同步频率、流量下载策略、F-Droid 镜像源）统一经 `CandyDropdownRow`：开玻璃时为 `GlassDropdownPreference`，否则为无图标 `OverlaySpinnerPreference` 原生下拉菜单 |
| **导航与页签** | `NavigationBar` / `NavigationRail` + 自控 `NavBadge`、`TabRowWithContour` | 开玻璃时用 `GlassNavigationBar` / `GlassNavigationRail` 与 `GlassSegmentedTabRow`（宽屏侧栏通过 `AdaptiveLayout` 统一收口：`showToggle = false` 避免折叠态与顶栏标题重叠，`600–839dp` 或矮横屏 `<480dp` 宽度收敛为 `172dp`，`≥840dp` 常规宽屏沿用 `250dp`）；以下为关玻璃的回退形态：`HomeShellScreen` 在 `<600dp` 用原生 `NavigationBar`、`≥600dp` 自动切换原生 `NavigationRail`（统一无底块、主色高亮、无矩形按压色块）；导航数字角标统一走 `NavBadge`（`15dp` 紧凑胶囊 + `10sp SemiBold` `tnum` 光学居中 + 轻微内收偏移，严丝合缝位于玻璃选中胶囊内；未选中实心主色无描边提醒、选中退让为 `primaryContainer` 浅钴蓝 + `0.5dp` 极细主色边；「订阅」为未读且可更新提醒型角标，「商店」为可更新总数角标）；详情/商店/发现三处分段页签统一使用原生 `TabRowWithContour`（48dp 高 + L2/L1-L3 色阶），详情未读采用贴字右上肩原生 6dp `Badge()` |
| **列表物理与反馈** | `overScrollVertical`、`scrollEndHaptic`、`Button`、`CompactActionButton`、`TextButton`、`IconButton(48dp)`、`PullToRefresh`、`LinearProgressIndicator`、`verticalScrollBar` | 长列表统一挂 `.overScrollVertical(isEnabled = { motionEnabled })` + `.scrollEndHaptic()`；全站紧凑实体操作按钮统一收敛至 `CompactActionButton`（`12dp` Squircle、视觉高 `34dp` / 热区 `48dp`、`body2 SemiBold` 光学居中、`SinkFeedback`、4 档语义色阶 `Primary/Tonal/Secondary/Destructive`）；轻量加载保留自有 2×2 四点 `LoadingDots`；`FeedbackHost` 保留现有独立实现并补齐操作钮 `SinkFeedback` |
| **依赖状态** | `miuix-ui`、`miuix-preference`、`miuix-nav`、`miuix-material`、`miuix-blur`、`miuix-glass` | `miuix-blur` 声明 minSdk 33，通过 `tools:overrideLibrary` 兼容应用 minSdk 29，运行时以 `isRuntimeShaderSupported()` 保护；已移除 `androidx.navigation3` |

---

## 7. 页面级设计落点基线

1. **主壳层与首页（`HomeShellScreen` / `ListScreen`）：** 底部导航栏（订阅 / 商店 / 分析 / 设置；当商店总开关关闭时自动隐藏商店 Tab 收敛为三栏，重复点击当前 Tab 平滑滚回顶部）+ L0 顶栏（配 20dp 羽化，订阅页顶栏保留内容操作与右上角 `+` 添加/发现入口）+ 动态收敛筛选胶囊栏（`CandyFilterChipBar`：按需展示「全部」与计数 `> 0` 的「可更新 / 未读」筛选项，全归零时平滑收起；移除冗余的首页商店更新卡，统一由底栏「商店」Tab 与数字角标承接）+ 订阅仓库卡片列表（L1 实底无描边原生 `Card`，支持多关键词 AND 搜索）。
2. **添加与发现（`AddScreen`）：** 顶部高对比实底搜索输入条（含图标样式粘贴按钮）+ 清晰分隔的直达预览与热门发现卡片。
3. **仓库详情与预览（`DetailScreen`）：** 顶栏 + 仓库信息头（48dp 头像与首页零跳动、`AppLinkRow` L2 轻胶囊）+ 分段 Tab（README / Releases / Commits）；原生 Markdown 渲染的 README 内容与 L1 卡片底色无缝一致。
4. **多商店更新与设置（`StoreUpdatesScreen` / `StoreSettingsScreen`）：** 顶部总开关（八大 OEM 新装默认开启并启用本机厂商商店，其他品牌默认关闭）+ 扫描进度条/筛选 Tab + 应用更新卡（48dp 汇总行动胶囊热区与深色压暗反馈）+ 商店覆盖批量查询与单应用手动下载浮层。
5. **应用分析与快照（`InspectScreen` / `AppDetailScreen` / `SnapshotDiffScreen`）：** 顶部分段 Tab（应用 / 快照）+ 搜索与统一筛选/排序栏（`CandyFilterSortBar`）；应用详情页通过共享分组列表（`InspectGroupedCardList`）分标签展示原生库（ELF 与架构）、四大组件、DEX、权限、元数据、静态库、签名及应用特征徽章，支持云端 SDK 规则库与外部 APK 分析；快照页记录并高亮对比安装/更新/卸载后的结构变更。
6. **应用设置（`SettingsScreen`）：** 顶部条件式提醒条（新版/令牌失效/缺权限按需显示，最多 2 条）+ 5 组全单行布局（外观 / 核心服务 / 同步更新 / 数据管理 / 关于），全列统一单色线框前置图标；次级与低频配置归位至 7 个二级页（`页签顺序` / `GitHub 加速` / `商店更新` / `应用分析` / `安装设置` / `故障排查` / 一站式 `关于 CandyTick`）；同步频率默认 `EVERY_12_HOURS`。
