# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

- **Primary users:** Android 进阶用户、开源软件爱好者与开发者。他们在手机或平板上长期关注多个 GitHub 开源仓库的动态与版本发布，并希望统一检查与安装本机已安装应用的更新（覆盖 GitHub Release 与多家主流应用商店）。
- **Core jobs:**
  1. 无需登录即可快速订阅、整理、筛选并跟进 GitHub 仓库的 README、Releases 与 Commits。
  2. 及时发现已关联仓库或本机已安装应用的新版本，校验签名并安全下载安装（含 APK 与分包归档）。
  3. 在移动端舒适阅读长文档（含子文档、锚点、表格与重度 HTML 混排）及按需调用自有密钥进行页面翻译。

## Product Purpose

CandyTick 是一款专注 Android 原生体验的**仓库版本追踪与多应用商店更新聚合工具**。它轻量、无需绑定账号、数据保存在本地，在同一个应用内完成「订阅追踪 → 阅读变更 → 发现更新 → 校验安装」。

## Positioning

- **轻量本地优先：** 无需注册账号，订阅列表与状态存于本机，支持 JSON 备份导出/导入；敏感凭证（GitHub Token、自有翻译 API 密钥）仅通过本机加密存储且不参与导出。
- **双轨更新能力：** 同时支持 GitHub 仓库（预留多托管源 `SourceProvider` 扩展）与 13 家 Android 应用商店的更新检查协议，自动比对版本与校验签名。
- **专注阅读与效率：** 详情页保留硬件加速 WebView 以完整渲染复杂 README 文档，同时通过原生 Compose 列表提供高效的提交记录、发布说明与商店更新操作流。

## Operating Context

- **运行环境：** Android 10（API 29）至 Android 17（API 37），涵盖单手竖屏手机、折叠屏与平板（640dp 居中内容列）。
- **高频使用场景：**
  - 每日快速扫一眼首页卡片，判断哪些仓库有新发布或新动态，以及商店更新汇总数量。
  - 从系统更新通知直接冷启动或热跳到对应仓库的指定 Release 或商店更新页。
  - 在详情页三个页签（README / Releases / Commits）间高频切换，并拉起底部浮层执行分支切换、应用关联、下载确认或翻译开关。
  - 在设置中管理同步周期、网络/流量下载策略、外观主题、桌面图标与中英文切换。

## Capabilities and Constraints

- **核心路由与导航结构（`miuix-nav` `AppNavHost` + `HomeShellScreen`）：**
  - `HomeShellScreen` 承载底部导航栏（订阅 / 商店 / 设置）；当本机应用更新总开关关闭时，自动隐藏「商店」Tab 收敛为两栏。
  - `RouteHome`（首页订阅列表 + 右上角 `+` 添加/发现入口 + 排序/多关键词搜索/置顶/滑删撤销）
  - `RouteAdd`（首页右上角 `+` 进入的二级页：URL/仓库名/关键词搜索 + 热门发现与随机推荐）
  - `RouteDetail` / `RoutePreview`（仓库详情与未订阅预览：README / Releases / Commits 三 Tab）
  - `RouteStoreUpdates`（多应用商店本机应用更新检查、搜索、分 Tab 管理与下载安装）
  - `RouteStoreSettings`（总开关、商店开关、优先级排序、系统应用扫描策略；六大 OEM 新装默认开启总开关与本机厂商商店，其他品牌默认关闭）
  - `RouteSettings`（外观、语言、图标、动态取色、同步频率默认每 12 小时、Token、自更新、AI 翻译、备份与缓存）
  - `RouteOpenSourceLicenses`（开源许可声明）
- **持续扩展边界（不可写死或删减）：**
  - `SourceProvider`（当前默认 `PROVIDER_GITHUB`，预留多代码托管平台扩展）。
  - `StoreCatalog` 与 `StoreSource` 协议层（当前接入 13 家商店，支持持续增减商店源与优先级编排）。
  - 应用内中英文热切换（不 `recreate` Activity）、三档可切换桌面图标（跟随系统 `LauncherSystem` / 浅色 `LauncherLight` / 深色 `LauncherDark`）、自更新链路（`SelfUpdater` + `UpdateSheet`）。
- **硬性技术约束：**
  - 详情页 README Tab **必须保留硬件加速 `WebView`**（严禁切换软件渲染以防 OOM/白屏，也不替换为原生 Markdown 渲染库）。
  - 统一停用实时渐进模糊与液态玻璃采样（`miuix-glass` / `miuix-blur` 的 `LayerBackdrop` 与 Chromium WebView 硬件合成层冲突会引发闪烁掉帧），全应用收敛至统一的实底表面体系。
  - 技术栈：Kotlin + Jetpack Compose + Navigation 3 + `miuix-ui 0.9.5-rc05`（已移除 `miuix-glass`）+ `androidx.core:core-splashscreen`。
- **核心工程约束（不可退化）：**
  - **保守版本比较原则：** 双方都能解析出数字基线才比较，否则返回「不可比」，绝不退化为字符串不等即报更新。
  - **多 APK 自动选择：** 仅识别 `.apk` / `.apks` / `.xapk` / `.apkm`，按文件名 ABI 别名表（`arm64-v8a`/`aarch64`、`armeabi-v7a`、`x86_64`、`universal`/`all`）自动预选并保留完整列表手选，不引入正则配置复杂度。
  - **下载保留与签名冲突：** 安装失败不删除私有目录 APK 以免重复下载；遇 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 给专属渠道签名冲突提示，不做重签名。
  - **旧数据永不丢与单项隔离：** 刷新失败保留缓存并以非阻塞横幅呈现，单仓库失败不拖垮整列表。
  - **依赖升级纪律：** 版本统一在 `gradle/libs.versions.toml` 单点管理，避免随意引入不稳定 `@ExperimentalXxx` API。

## Brand Commitments

- **应用名称：** CandyTick（支持中英文双语界面）。
- **设计模式：** 主界面为 `Operate`（操作与信息扫描效率优先），详情文档/发布说明区为 `Read`（长文可读性与版式节奏优先）。
- **视觉体系基线：** 已完成 Mineral Cobalt 实底视觉系统重构（配色、排版、实底层级、动效与品牌标识），具体规范以根目录 `DESIGN.md` 为唯一权威。

## Accessibility & Inclusion

- 完整支持系统字体缩放（`sp` 单位，需通过 `font_scale = 1.3x–1.5x` 防溢出验收）。
- 完整支持系统「移除动画 / 动画时长缩放 = 0」设置（`rememberMotionEnabled()`）。
- 完整支持 Android 预测性返回手势（`enableOnBackInvokedCallback = true`）与 TalkBack 读屏（`contentDescription`、`LiveRegionMode.Polite` 及可访问超时计算）。
- 所有可点击目标满足 Android `48×48dp` 最小触控热区标准。
