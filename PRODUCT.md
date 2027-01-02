# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

- **Primary users:** Android 进阶用户、开源软件爱好者与开发者。他们在手机或平板上长期关注多个 GitHub 开源仓库的动态与版本发布，统一检查与安装本机已安装应用的更新（覆盖 GitHub Release 与多家主流应用商店），并偶尔需要分析已安装应用或外部 APK 的组件、原生库与版本变更。
- **Core jobs:**
  1. 无需登录即可快速订阅、整理、筛选并跟进 GitHub 仓库的 README、Releases（含单仓库预发布版开关）与 Commits。
  2. 及时发现已关联仓库或本机已安装应用的新版本，校验签名、在待装 APK 就绪后于本机检查敏感权限、第三方 SDK、体积、架构与 16KB 页对齐（更新时对比与已装版本的变化，首装时展示静态概览），并安全下载安装（含 APK 与分包归档）。
  3. 在移动端舒适阅读长文档（含子文档、锚点、表格与重度 HTML 混排），并按需调用自有密钥进行页面翻译、跨版本发布说明速读及待装 APK 体检交叉核对。
  4. 分析本机应用与外部 APK 的原生库、组件、权限、签名与技术特征，通过云端规则库识别 SDK 并以快照追踪应用更新前后的结构变化。

## Product Purpose

CandyTick 是作者借助 AI 开发的个人项目，定位为专注 Android 原生体验的**开源仓库追踪、多商店更新与应用分析工具**，用来满足将这三类小众日常需求合在一个轻量应用里的自用场景。它无需绑定账号，数据保存在本地，在同一个应用内涵盖仓库追踪、文档阅读、更新安装与应用分析。

## Positioning

- **轻量本地优先：** 无需注册账号，订阅列表、快照与状态存于本机，支持 JSON 备份导出/导入（订阅导入兼容 Obtainium 备份与 GitHub 链接列表）；敏感凭证（GitHub Token、自有 AI 接口密钥）仅通过本机加密存储且不参与导出。
- **双轨更新能力：** 同时支持 GitHub 仓库（预留多托管源 `SourceProvider` 扩展）与 15 家 Android 应用商店（8 家主流厂商、5 家社区及 F-Droid / IzzyOnDroid）的更新检查协议，自动比对版本与校验签名，待装 APK 就绪后支持在安装前本地检查敏感权限、第三方 SDK、体积、架构与 16KB 页对齐（更新对比变化，首装展示概览）；同时支持单应用手动下载、商店覆盖批量查询安装与后台下载保活。
- **专注阅读与效率：** 详情页使用原生 Compose Markdown 渲染器呈现 README 与发布说明，同时通过原生 Compose 列表提供高效的提交记录与商店更新操作流。

## Operating Context

- **运行环境：** Android 10（API 29）至 Android 17（API 37），涵盖单手竖屏手机、折叠屏与平板（640dp 居中内容列）。
- **高频使用场景：**
  - 每日快速扫一眼首页卡片，判断哪些仓库有新发布或新动态，以及商店更新汇总数量。
  - 从系统更新通知直接冷启动或热跳到对应仓库的指定 Release 或商店更新页。
  - 在详情页三个页签（README / Releases / Commits）间高频切换，并拉起底部浮层执行分支切换、应用关联、下载确认或翻译开关。
  - 在设置中管理同步周期、网络/流量下载策略、GitHub 加速节点、外观主题、页签顺序、桌面图标与多语言热切换（简/繁/英/日/韩）。

## Capabilities and Constraints

- **核心路由与导航结构（`miuix-nav` `AppNavHost` + `HomeShellScreen`）：**
  - `HomeShellScreen` 承载底部导航栏（订阅 / 商店 / 分析 / 设置）；当商店更新总开关关闭时，自动隐藏「商店」Tab。
  - `RouteHome`（首页订阅列表 + 右上角 `+` 添加/发现入口 + 排序/多关键词搜索/置顶/滑删撤销）
  - `RouteAdd`（首页右上角 `+` 进入的二级页：URL/仓库名/关键词搜索、本机已装应用开源仓库发现与热门发现/随机推荐）
  - `RouteDetail` / `RoutePreview`（仓库详情与未订阅预览：README / Releases / Commits 三 Tab）
  - `RouteStoreUpdates`（多应用商店本机应用更新检查、搜索、分 Tab 管理、下载安装与商店覆盖批量查询）
  - `RouteInspect` / `RouteAppDetail` / `RouteSnapshotDiff`（应用分析列表与快照 Tab、单应用/外部 APK 组件与原生库详情、快照差异对比与差异报告）
  - `RouteStoreSettings`（总开关、商店开关、小米灰度更新探测、优先级排序、商店覆盖查询入口、系统应用扫描策略；八大 OEM 新装默认开启总开关与本机厂商商店，其他品牌默认关闭）
  - `RouteSettings`（顶部条件提醒条 + 5 组全单行：外观、核心服务、同步更新、数据管理、关于；同步频率默认每 12 小时）
  - `RouteInspectSettings` / `RouteDownloadSettings` / `RouteDiagnosticsSettings` / `RouteTabOrderSettings` / `RouteGitHubAccelSettings`（应用分析、安装设置、故障排查、页签顺序、GitHub 加速二级页）
  - `RouteOpenSourceLicenses`（一站式「关于 CandyTick」：品牌头、GitHub 仓库、GPL-3.0 协议、开源库与致谢）
- **持续扩展边界（不可写死或删减）：**
  - `SourceProvider`（当前默认 `PROVIDER_GITHUB`，预留多代码托管平台扩展）。
  - `StoreCatalog` 与 `StoreSource` 协议层（当前接入 15 家商店，支持持续增减商店源与优先级编排）。
  - 应用内五种语言热切换（简体中文 / 繁體中文 / English / 日本語 / 한국어，不 `recreate` Activity）、三档可切换桌面图标（默认偏好「跟随系统」，Manifest 保持 `LauncherLight` 兼容 1.x 升级，运行期按系统深浅在 `LauncherLight` / `LauncherDark` 间切换）、自更新链路（`SelfUpdater` + `UpdateSheet`）。
- **硬性技术约束：**
  - 详情页 README 与更新日志采用原生 Compose Markdown 渲染器（`multiplatform-markdown-renderer 0.47.0` + Coil 3 图片/SVG/动图解码），不再依赖 `WebView`。
  - 液态玻璃（`miuix-glass` / `miuix-blur`）为 API 33+ 可选视觉增强（设置 → 外观，默认开启），由 `isRuntimeShaderSupported()` 判定；关闭或 API 29–32 一律回退统一的实底表面体系。
  - 技术栈与模块划分：Kotlin + Jetpack Compose + `miuix-nav` + `miuix 0.9.5-rc08`（`miuix-ui` / `miuix-preference` / `miuix-nav` / `miuix-material` / `miuix-blur` / `miuix-glass`）+ `androidx.core:core-splashscreen`；Gradle 多模块拆分为 `:app`、`:core:{common,data,network,download,ui}` 与 `:feature:{repos,store,inspect}`。
- **核心工程约束（不可退化）：**
  - **保守版本比较原则：** 双方都能解析出数字基线才比较，否则返回「不可比」，绝不退化为字符串不等即报更新。
  - **多 APK 自动选择：** 仅识别 `.apk` / `.apks` / `.xapk` / `.apkm`，按文件名 ABI 别名表（`arm64-v8a`/`aarch64`、`armeabi-v7a`、`x86_64`、`universal`/`all`）自动预选并保留完整列表手选，不引入正则配置复杂度。
  - **下载保留与签名冲突：** 安装失败不删除私有目录 APK 以免重复下载；遇 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 给专属渠道签名冲突提示，不做重签名。
  - **旧数据永不丢与单项隔离：** 刷新失败保留缓存并以非阻塞横幅呈现，单仓库失败不拖垮整列表。
  - **依赖升级纪律：** 版本统一在 `gradle/libs.versions.toml` 单点管理，避免随意引入不稳定 `@ExperimentalXxx` API。

## Brand Commitments

- **应用名称：** CandyTick（支持简/繁/英/日/韩五种界面语言）。
- **设计模式：** 主界面为 `Operate`（操作与信息扫描效率优先），详情文档/发布说明区为 `Read`（长文可读性与版式节奏优先）。
- **视觉体系基线：** Mineral Cobalt 实底色阶体系，Android 13+ 支持可选液态玻璃增强（配色、排版、实底层级、动效与品牌标识规范以根目录 `DESIGN.md` 为唯一权威）。

## Accessibility & Inclusion

- 完整支持系统字体缩放（`sp` 单位，需通过 `font_scale = 1.3x–1.5x` 防溢出验收）。
- 完整支持系统「移除动画 / 动画时长缩放 = 0」设置（`rememberMotionEnabled()`）。
- 完整支持 Android 预测性返回手势（`enableOnBackInvokedCallback = true`）与 TalkBack 读屏（`contentDescription`、`LiveRegionMode.Polite` 及可访问超时计算）。
- 所有可点击目标满足 Android `48×48dp` 最小触控热区标准。
