# 更新日志

点版本号可打开发布页，查看说明或下载安装包。

<!--
格式借鉴 Keep a Changelog（https://keepachangelog.com/zh-CN/1.1.0/），版本号遵循语义化版本。
聚焦用户可见的结果与价值，避免堆砌底层实现细节（如依赖库或版本替换、内部模块名、编译与底层实现手法等）；内部重构、CI 调整一般不单列。
「新增」是以前没有的功能，「优化」是原有功能的改进，「修复」是修了不正常的行为。
条目归属以 tag 包含的提交为准（git log v前版..v本版）。
在相应版本的中文条目后附英文摘要。发版工作流会提取整个版本章节作为 GitHub Release 正文。
-->

[2.2.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.2.1
[2.2.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.2.0
[2.1.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.1.1
[2.1.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.1.0
[2.0.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.0.1
[2.0.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v2.0.0
[1.1.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v1.1.0
[1.0.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v1.0.0
[0.9.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0
[0.8.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.8.0
[0.7.2]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.7.2
[0.7.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.7.1
[0.7.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.7.0
[0.6.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.6.0
[0.5.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.5.1
[0.5.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.5.0
[0.4.2]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.4.2
[0.4.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.4.1
[0.4.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.4.0
[0.3.2]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.3.2
[0.3.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.3.1
[0.3.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.3.0
[0.2.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.2.1
[0.2.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.2.0
[0.1.0]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.1.0

## [2.2.1] - 2027-01-02

### 优化

- **应用分析、快照与商店查询性能提升**：加快应用详情扫描、特征规则匹配、快照捕获与备份导出，以及多商店更新检查与筛选排序响应，同时减少列表滑动与大图缩放时的界面卡顿。
- **缓存、翻译与数据持久化更稳妥**：改进本地缓存并发读写与异常恢复机制；长文档分块翻译遇到密钥错误、权限不足或限流等致命错误时会立即中止同批其余请求，不再等待超时；规则库与本地配置在异常中断后可更可靠地恢复。

### 修复

- 修复在详情页或更新弹窗中打开图片预览后，首次返回手势直接退出底层页面而非关闭图片查看器的问题（#26）。
- 修复「清理全部已下载安装包」在存储空间不足导致保存失败时，安装包未被删除且卡片仍停留在「待安装」状态的问题；以及手动安装中途取消或卸载应用后，临时安装包偶发残留的问题。
- 修复批量安装中因移动网络限制或后台中断被跳过的项目误标为「已取消」的问题，明确区分用户主动取消与其他跳过原因。
- 修复在详情页打开翻译配置弹窗后旋转屏幕或切换深浅色时弹窗意外关闭的问题，以及快照捕获结束淡出时进度计数导致布局跳动、商店筛选栏隐藏「恢复全部」后右侧多留空隙的问题。
- 修复部分应用在特征规则匹配（含非 ASCII 类名）、同版本手动重装探测及多商店更新对账中的偶发漏检与状态残留问题。

### English summary

- **Performance & Responsiveness**: Sped up App Inspect scanning, feature rule matching, snapshot capture and backup export, and multi-store update checks, while reducing jank during list scrolling and image viewer zooming.
- **Cache, Translation & Persistence Reliability**: Hardened concurrent local cache reads/writes and crash recovery; fatal errors during chunked README translation now cancel in-flight sibling requests immediately instead of waiting for timeouts.
- **Fixes**: Fixed the first back gesture popping the underlying screen instead of dismissing the image viewer (#26); fixed orphaned APKs and stale Ready-to-Install states when clearing downloads under low storage or canceling manual installs mid-way; separated user-canceled batch installs from metered/background skips; preserved the translation settings sheet across configuration changes, eliminated snapshot capture fade-out jump and hidden filter-bar trailing gap, and resolved edge-case misses in non-ASCII DEX rule matching, same-version store reinstalls, and update reconciliation.

## [2.2.0] - 2026-12-29

### 新增

- **新增联想应用商店与努比亚应用中心**：多商店更新现已接入联想与努比亚商店，并在商店更新卡片中为系统应用新增「系统」标识；同步补齐相关开源协议说明。
- **后台下载保活**：下载安装包切到后台时自动启用免弹窗保活与进度提示，减少大文件下载中途被系统中断的情况。

### 优化

- **液态玻璃与手势交互打磨**：带说明副标题的设置项下拉菜单（移动网络下载策略、F-Droid 镜像源、GitHub 加速范围与节点选择模式）现已统一呈现液态玻璃风格；平滑圆角与顶部渐进模糊过渡更自然，提示胶囊边缘更贴合；弹窗/弹层退场期间及返回手势被打断时响应更跟手，不再误吞底层点击。
- **底部导航栏与异形屏适配**：底部导航栏按屏幕圆角自适应底部留白，隐藏手势提示条时标签不再贴底，三键导航模式下布局更紧凑；宽屏液态玻璃侧边栏与顶栏安全区齐平。
- **缓存清理与内存优化**：统一管理应用内各类可清理缓存，清理更彻底，并在系统内存紧张时自动释放冗余缓存以降低内存占用。
- **网络、下载与应用分析稳定性加固**：全面加固 GitHub 同步、加速路由、翻译、各应用商店请求、安装包校验与分包解压、本地配置读写，以及特征规则更新、二进制解析与快照存储，减少弱网、异常响应或并发场景下的偶发失败。

### 修复

- 修复应用分析页在手势导航条与三键导航栏下底部留白偏少、可能被底栏遮挡的问题。
- 修复底部弹层越界回弹期间关闭时偶发缺少退场动画，以及部分小窗/分屏场景下的挖孔安全区偏移问题。
- 修复部分应用商店（含联想、努比亚）在重定向跳转或接口异常时下载失败的问题，以及分包解压异常中断后残留文件未及时清理的问题。

### English summary

- **Lenovo & Nubia Stores**: Added Lenovo and Nubia app stores to multi-store update checks, added a "System" badge for system apps on store cards, and updated open-source license attributions.
- **Background Download Keep-Alive**: Added zero-prompt background keep-alive with progress notifications so large APK downloads are less likely to be interrupted when switching away.
- **Liquid Glass, Gestures & Bottom Bar Polish**: Unified Liquid Glass dropdown menus for all settings options (including items with descriptions); refined smooth-corner silhouettes, progressive top-bar blur, toast alignment, popup exit touch release, and interrupted back-navigation physics; scaled bottom navigation bar spacing to screen corner radius with proper label clearance and compact three-button layout.
- **Cache, Reliability & Fixes**: Unified clearable cache management and memory trimming; hardened networking, store protocols, APK download/verification/bundle extraction, storage, and App Inspect scanning/snapshots; fixed missing bottom bar inset on App Inspect, missing sheet dismiss animation during overscroll rebound, split-screen/floating-window cutout insets, and store redirect/partial-bundle cleanup edge cases.

## [2.1.1] - 2026-12-26

### 修复

- 修复折叠屏内屏与平板等宽屏设备开启液态玻璃后，首页主内容区域可能被侧边导航栏挤压为空白的问题（#18）。
- 修复手机横屏等较矮视口下，应用分析详情与原生库信息弹层内容高度超出屏幕的问题。

### 优化

- **大屏、折叠屏与横屏适配**：折叠屏内屏竖持、分屏及手机横屏下将液态玻璃侧边栏收窄为更紧凑的宽度并移除易与顶栏重叠的折叠按钮；宽屏下按页面类型区分内容列宽，订阅列表、商店更新与应用分析页放宽至更舒展的浏览宽度，详情阅读、设置与弹层继续保持适中行长，同时保持普通手机竖屏布局不变。
- **关于页品牌徽标动效**：关于页顶部的 CandyTick 徽标新增入场光晕与点击轻弹动效（遵循系统「移除动画」设置）。

### English summary

- **Wide-Screen & Landscape Fixes**: Fixed the home content pane collapsing to a blank area on foldables and tablets when Liquid Glass navigation rail is enabled (#18); fixed App Inspect and native library detail sheets overflowing vertically on short landscape viewports.
- **Adaptive Layout Refinement**: Compacted the Liquid Glass navigation rail on medium-width screens (unfolded portrait, split-screen, and phone landscape) and removed the rail collapse toggle that overlapped the top bar; widened list/store/inspect columns on large screens while keeping reading, settings, and sheet widths comfortable and portrait phone layouts unchanged.
- **About Page Logo Motion**: Added subtle entrance aura and tap-to-tick feedback to the CandyTick brand mark on the About page (respects system Remove animations setting).

## [2.1.0] - 2026-12-25

### 新增

- **从商店手动下载与商店覆盖查询**：在应用详情浮层新增「从商店下载」，支持按指定商店单独查询安装包、比对签名与版本并直接覆盖安装（若与已装包完全一致会自动提示「无需安装」）；在「设置 → 商店更新」新增「商店覆盖查询」，可按单个商店批量检测本机应用的收录与版本状态，支持按结果筛选、断点续查，并可勾选多个应用一键「下载并安装」，自动区分已完成、已跳过与未安装状态。
- **云端应用特征识别**：应用分析支持同步云端特征规则库，自动扩展可识别的框架、组件与特征徽章（开启自动更新或手动检查规则库更新时均会同步）。
- **快照变化总览与视觉升级**：快照页顶部新增变化数量与分类汇总（新增 / 更新 / 移除 / 隐藏），纯元数据变动时自动精简差异条，并换用面向色觉无障碍优化的深浅色差异配色。

### 优化

- **冷启动、分析页与快照加载提速**：优化首次冷启动、列表滑动与界面刷新性能；应用分析页预热本地缓存并记住页签计数，冷启动切入时不再先闪空数字；快照对比改为仅对发生变动的应用做增量解析并支持后台预热，大幅缩短重复打开快照与查看详情的等待时间。
- **下载体验与同步流畅度**：下载进度更新改为局部刷新，减少页面整体重绘；仓库下拉同步完成后不再被后台商店检查阻塞；平滑新增仓库入场动效，并在切回应用时及时触发进程内同步。

### 修复

- 修复手动或批量从商店下载时快速取消/重开、弹出安装权限授权或取消系统安装器可能引发的临时包误删、状态错乱及残留缓存问题，并避免下载中途切换桌面图标中断任务。
- 修复未下载云端特征规则时重载规则库可能导致应用详情扫描持续转圈的问题，加固异常/加壳应用解析与规则写盘恢复，并修复运行时切换语言或异常卸载检测污染快照预热缓存的问题。
- 修复快照中已卸载应用卡片的对比度偏差与元数据展示顺序，以及部分机型上报首屏绘制完成时偶发安全异常的问题。

### English summary

- **Manual Store Download & Coverage Check**: Added "Download from store" in the store app sheet to query a specific store, verify signature and version, detect identical APKs, and install directly; added "Store coverage check" under Settings → Store updates to scan all installed apps against a single store with status filters, resumable scans, and multi-select batch download & install tracking completed, skipped, and cancelled items.
- **Cloud Feature Badges**: Added cloud feature rule syncing in App Inspect to expand detected framework and feature badges automatically (also synced during manual rule checks and downloads).
- **Snapshot Overview & Visuals**: Added snapshot change breakdown summaries, hid diff bars for metadata-only updates, and refined the CVD-safe light/dark diff palette.
- **Performance & Polish**: Faster cold starts and smoother scrolling/recomposition; prewarmed Inspect app caches and persisted tab counts to avoid cold-start badge flashes; switched Snapshot Diff to incremental delta parsing with idle background prewarm; unblocked manual repo refresh from background store checks and smoothed new-repo entrance animations.
- **Fixes**: Hardened manual/batch store download concurrency, external-installer cancellation handling, and cache cleanup; fixed App Detail scan stalls after rule reloads without cloud rules, hardened malformed APK parsing and atomic rule recovery, fixed snapshot prewarm locale/anomaly caching, restored deleted snapshot card contrast and metadata order, and prevented rare startup crashes when reporting first-frame readiness on certain devices.

## [2.0.1] - 2026-12-22

### 新增

- **跨模块应用入口打通**：在商店应用详情浮层右上角新增「分析」入口，点击可直接查看应用详情；在仓库详情页点按已关联应用的名称行即可进入应用分析，右侧由细竖线隔开保留更换与解绑操作；在应用分析详情页点按应用图标打开「进一步操作」，新增「检查更新」（跳转商店并定位到该应用）以及条件显示的「已关联仓库」直达入口。

### 优化

- **快照差异页与应用分析体验**：快照差异页的顶部应用卡片改为整卡可点，新安装应用的空态页直接提供「查看应用详情」按钮；进入应用分析详情时顶栏立即显示应用名，不再先闪包名，快速加载时不再闪出多余的加载动画；切换至空标签页时不再先闪出「共 0 项」再收起，各标签页空态按屏幕高度光学居中并更好避让软键盘。
- **下载状态与首页筛选稳定性**：统一操作按钮、关联行与下载进度条高度，切换下载状态时页面不再上下跳动；开启 GitHub 加速时首帧即预留加速节点行并平滑切换；首页筛选栏在首帧即显示已有未读计数，同步过程中不再中途弹出新的筛选标签，「全部已读」图标更换为更直观的已读信封。

### 修复

- 修复仓库详情页的 Releases 与 Commits 列表在本地缓存落后于最新快照或处于页面顶部时，未及时刷新出新内容的问题。

### English summary

- **Cross-Module App Links**: Added an Inspect pill in the store app sheet header, enabled tapping the linked-app row in Repository Detail to open App Inspect (separated by a hairline divider from change/unlink actions), and added Check updates (jumps to Stores focused on that app) plus a conditional Linked repo shortcut inside App Detail's Further actions sheet.
- **Snapshot Diff & App Inspect Polish**: Made the entire header card in Snapshot Diff tappable and added an inline View app details action on the new-install empty state; App Detail now shows the app name immediately instead of flashing the package name, avoids brief loading flashes on fast loads, freezes the sub-toolbar count while collapsing on empty tabs, and optically centers empty tab states with proper keyboard clearance.
- **Download & Home Filter Stability**: Unified action buttons, linked-app rows, and download progress to a consistent height so download transitions never jump; reserved the GitHub acceleration channel row from frame 0 with smooth updates; populated initial Home filter counts on frame 0 without popping in new chips mid-sync, and updated Mark all read to an open-envelope icon.
- **Fix**: Fixed stale Releases and Commits caches in Repository Detail not refreshing promptly when behind the latest snapshot or positioned at the top of the page.

## [2.0.0] - 2026-12-20

### 新增

- **GitHub 加速与预览直接下载**：在「设置 → GitHub 加速」中支持通过社区节点、自定义地址或节点订阅来加速下载安装包、规则库与仓库图片；支持一键测速、自动选用最快节点，节点不可用时可自动切换或回退直连，账号令牌始终直连，安装包仍在本机完成校验。未订阅的仓库在预览页也可以直接下载安装包。
- **自定义页签顺序**：在「设置 → 外观 → 页签顺序」中可按住拖动调整底部导航栏，以及仓库详情、商店更新、应用分析内的页签顺序，每组排在首位的会成为默认打开页，随时可恢复默认。
- **新增三种界面语言**：新增繁體中文、日本語与 한국어，现共支持 5 种语言并可在应用内即时切换。
- **更完整的版本追踪**：支持追踪滚动更新的预发布版本，并能更准确地识别带构建后缀、渠道前缀或提交记录的版本号差异。
- **首页筛选与快捷操作**：首页新增按需显示的「全部 / 可更新 / 未读」筛选栏，顶栏支持「全部收起」与「全部已读」。

### 优化

- **启动速度、内存与界面体验**：加快冷启动并优化图片内存回收；改进快照差异对比、折叠区块与仓库详情页头的过渡效果；默认桌面图标偏好调整为「跟随系统」；完善「分析」与应用详情页搜索时的键盘避让、小按钮点按区域、浅色对比度与读屏体验。
- **文案与多语言细节**：润色 GitHub 加速、页签顺序、快照对比与云端规则库的说明和错误提示，修正多语言用词与英文单复数。

### 修复

- 修复导出诊断日志时部分翻译密钥和链接凭据未被脱敏的问题。
- 修复应用分析部分兼容性检测不准确的问题，避免解析异常外部 APK 时占用过多内存。
- 修复首页筛选时展开卡片偶发收起或顶部留白跳动，以及返回首页时同步状态未及时更新的问题。

### English summary

- **GitHub Acceleration & Preview Downloads**: Added optional GitHub acceleration under Settings → GitHub acceleration using community nodes, custom addresses, or node subscriptions for packages, rule databases, and repository images, with speed testing, automatic fastest-node selection, and direct fallback (tokens stay direct and packages are verified locally). Unsubscribed repositories can also be downloaded directly from Preview.
- **Customizable Tab Order**: Added drag-to-reorder customization under Settings → Appearance → Tab order for the bottom bar and inner tabs across Detail, Stores, and Inspect, with one-tap reset per group.
- **Three New Interface Languages**: Added Traditional Chinese, Japanese, and Korean alongside English and Simplified Chinese with instant in-app switching.
- **Better Version Tracking**: Added tracking for rolling pre-releases and improved comparison for versions with build suffixes, channel prefixes, or commit tags.
- **Home Filters & Quick Actions**: Added contextual All / Updatable / Unread filter chips on Home, plus quick Collapse all and Mark all read actions in the top bar.
- **Polish & Fixes**: Faster cold start and better image memory cleanup; refined snapshot diff rows, collapsible sections, and detail header transitions; set the default launcher icon preference to Follow system; improved keyboard clearance during search, small touch targets, light-mode contrast, screen-reader announcements, and multi-language copy; fixed missing redaction for some API keys and URL credentials in diagnostic logs, external APK compatibility and memory safeguards, and Home filter/sync-state glitches.

## [1.1.0] - 2026-12-17

### 新增

- **Markdown 阅读交互增强**：仓库 README、发布说明与提交正文支持划词选择；代码块新增语言栏与一键复制按钮；点击文档图片可进入全屏查看器，支持 1×–4× 缩放、亮暗画布切换、多图翻页，以及原图与动图保存和分享。
- **已排除应用统一在「已安装」管理**：排除应用后不再从「已安装」列表消失，保留在列表中并标记「已排除」，仅跳过更新扫描；「已安装」筛选抽屉拆分为「应用类型」与「更新状态（已排除）」两组，支持在「已排除」视图单项恢复或一键全部恢复（均支持撤销），并移除「设置 → 商店更新」中重复的「已排除的应用」入口。
- **签名不兼容来源支持重新验证**：在应用详情浮层中，对已判定签名不一致的更新源新增「重新验证」入口，点按后可清除该来源的旧判定，原地重新下载并验证。

### 优化

- **应用分析与快照状态衔接**：优化保存快照、加载详情与空态切换时的过渡动画，避免快返回时加载提示闪灭或进度文案跳变，并统一遵循系统关闭动画设置；保存快照失败时补充错误提示。
- **横屏适配与界面动效**：补齐横屏全面屏安全边距，宽屏底部弹层居中限宽；同步批量更新与批量取消时的卡片动画节奏；消除进度条起步抖动与 0% 残留圆点；减少居中副标题折行时的孤字尾行。

### 修复

- 修复「可更新」页下载报错后点「忽略此版本」时，页签计数已减少但报错卡片仍滞留列表的问题，并阻止将签名不兼容来源误加入「已忽略」。
- 修复在外部安装、更新或卸载应用后返回「分析」页时，本机应用列表与快照状态未及时同步的问题。

### English summary

- **Enhanced Markdown Reading**: Added text selection across README, release notes, and commit details, code block headers with one-tap copy, and a fullscreen image/GIF viewer with 1×–4× zoom, light/dark canvas toggle, gallery swipe, save, and share.
- **Excluded Apps Managed in Installed Tab**: Excluded apps now remain visible in the Installed tab (marked as excluded and skipped during update checks) instead of disappearing. Split the Installed filter sheet into App type and Update status (Excluded) with single and batch restore (with undo), and removed the duplicate Excluded apps entry from Store Settings.
- **Re-verify Signature Mismatches**: Added a "Re-verify" action in the app update sheet for sources marked as signature-incompatible, clearing the cached verdict in place so the package can be downloaded and verified again.
- **Polish & Fixes**: Smoothed snapshot capture and empty-state transitions with proper reduce-motion support and save error feedback, completed landscape edge-to-edge insets and 640dp wide-screen sheet caps, synchronized bulk update/cancel card animations, eliminated progress bar jitter and 0% cap dots, reduced orphan line breaks in centered subtitles, fixed failed update cards lingering after ignoring a version, and fixed app/snapshot list sync when returning to the Inspect tab.

## [1.0.0] - 2026-12-16

### 新增

- **应用分析与快照对比**：主导航新增「分析」页签，可查看已安装应用的原生库（ELF 详情与架构）、四大组件、DEX、权限、元数据、静态库、签名及应用特征（如 Split APKs、Kotlin / Jetpack Compose / AGP 版本、Xposed 模块、Google Play 签名、16 KB 页对齐等），并支持通过系统「打开方式」分析外部 APK。内置云端 SDK 识别规则库（支持手动与每日静默更新）以及应用快照功能，可记录并对比应用安装、更新与卸载前后的版本、SDK、体积及组件变化，支持生成差异报告、管理历史快照和 JSON 快照备份导出/导入。
- **更多订阅导入方式**：支持导入 Obtainium 备份 JSON，也可直接粘贴每行一个 GitHub 链接或 `owner/repo` 批量导入；匿名或剩余配额偏低时会自动提示限流风险，中断后重导自动去重续传。
- **按仓库开启预发布版追踪**：仓库详情页「更多操作」新增「包含预发布版」开关，可按单个仓库决定是否同步并提醒测试版更新；多安装包仓库下载时会自动记住上次选择的安装包。
- **小米灰度更新探测**：在「设置 → 商店更新」中新增「探测小米灰度更新」开关，多轮探测分批推送的灰度版本。
- **设置页重构与二级页**：主设置精简为五组单行布局，顶部按需显示新版本、令牌失效与缺权限提醒条；将低频配置归入「商店更新」「应用分析」「安装设置」「故障排查」（新增运行诊断日志导出与重载应用列表）与「关于 CandyTick」（版本号点按复制、开源协议与致谢）五个二级页。

### 优化

- **商店协议与拆分包安装**：加固多商店网络请求、错误恢复与重试策略，改进 Split APK 及 `.apks` / `.xapk` / `.apkm` 安装体验；在商店设置修改更新源后，改为返回商店页时再统一触发更新检查，避免设置中途频繁拉取。
- **界面、动效与排版**：
  - 统一全应用左对齐顶栏、顶栏图标按钮边距与液态玻璃标题防溢出，重设计底部导航数字角标（更贴合玻璃选中胶囊）并统一紧凑操作按钮样式。
  - 统一全应用图标卡片规格与列表重排动画，补强更新日志的标题与加粗层级，优化应用详情页与设置更新浮层的冷启动展开流畅度。
  - 调整浮层在深浅色与液态玻璃模式下的按压反馈对比度，避免按下卡片首末行时与浮层底板融底；浮层居中副标题改用标点防孤儿折行并精简文案，减少异常断词与孤字尾行。
  - 优化 GitHub 令牌与 AI 翻译设置浮层的布局、文案与输入框清理动作，微调多处图标与中英文界面文案。

### 修复

- 修复查看仓库最新动态时，未加载页的旧未读记录未被同步清除的问题。
- 修复行内代码胶囊与相邻中文标点视觉重叠的问题。
- 修复搜索空态在软键盘弹出时底部出现双倍留白的问题。
- 修复快照卡片版本号折行时 ABI 徽标行被裁切的问题。
- 修复热启动仍触发开屏动画的问题，并加固冷启动退出时的状态处理。

### English summary

- **App Analysis & Snapshot Diff**: Added an "Inspect" tab to inspect installed apps' native libraries (ELF details & ABI), components, DEX, permissions, metadata, static libraries, signatures, and app features (Split APKs, Kotlin/Compose/AGP versions, Xposed, Play Signing, 16 KB page alignment, etc.), plus external APK inspection via system "Open with". Includes cloud SDK identification rules (manual & daily auto-update) and app snapshots to track version, SDK, size, and component changes across installs, updates, and uninstalls, with diff reports, history management, and JSON backup/restore.
- **Obtainium & Link-List Import**: Added support for importing Obtainium JSON backups and pasting GitHub URLs / `owner/repo` lists (one per line), with rate-limit warnings and automatic deduplication on retry.
- **Per-Repo Pre-release Tracking & Remembered Assets**: Added a per-repository "Include pre-releases" toggle in Detail → More Actions, and remembered the last selected asset for multi-APK releases.
- **Xiaomi Gray-Release Probe**: Added an optional toggle under Store Updates settings to probe staged Xiaomi gray rollouts.
- **Redesigned Settings & Subpages**: Reorganized Settings into 5 clean single-line groups with contextual attention banners (app update, invalid token, missing permissions) and 5 dedicated subpages (Store Updates, App Analysis, Installation, Troubleshooting with diagnostic log export & app list reload, and About CandyTick).
- **Polish & Fixes**: Hardened store protocols and Split APK / bundle installation, deferred store update checks until returning from Store Settings, unified left-aligned top bars, compact buttons, app icon cards, and nav badges, softened glass/dark sheet press indication to prevent blending into sheet surfaces, prevented orphan/mid-word breaks in sheet subtitles, and fixed off-page unread clearing, inline code pill overlap with punctuation, IME double bottom padding in search empty states, ABI row clipping on wrapped snapshot versions, and warm-start splash replay.

## [0.9.0] - 2026-12-13

### 新增

- **本机应用更新监控**：支持 13 家主流应用商店（小米、华为、荣耀、OPPO、vivo、三星、酷安、应用宝、豌豆荚、TapTap、应用汇、F-Droid、IzzyOnDroid），提供签名兼容性校验、Split APK 与 `.apks` / `.xapk` / `.apkm` 安装、更新源优先级排序（可恢复默认顺序）、固定来源、跳过版本、排除应用与批量操作（全部更新、取消下载、批量忽略，均支持撤销），并可随时查看各商店的检查状态与失败原因。已安装列表支持「用户应用 / 系统应用 / 后台组件」筛选与多种排序，应用详情浮层支持一键跳转本机系统商店；新装在六大主流国产机型默认开启并启用本机商店，其他品牌默认关闭；F-Droid 在中文环境默认使用清华镜像，非中文环境默认使用官方源。
- **仓库 README 原生阅读**：仓库详情页新增「README」页签，原生渲染图片、表格、代码块与折叠块并跟随深浅色及动态取色，支持页内多语言/子文档切换、文档内 Release 与安装包链接直接走应用内下载，以及本地缓存与离线查看。
- **自定义 AI 翻译（自带密钥）**：替代旧版内置免费翻译，可在设置中配置 OpenAI 兼容接口（内置 DeepSeek、通义千问、智谱 GLM 及自定义 HTTPS 地址），密钥端侧加密保存且不随备份导出；支持一键翻译仓库简介、更新日志、提交记录与长篇 README（支持分段流式显示、随时停止与译文缓存）。
- **发现榜单与随机推荐**：在首页顶栏添加入口内新增「Android / 飙升 / 新秀」三类 GitHub 热门榜单（前 20 项）与分类内「换一批」随机推荐，自动过滤已订阅仓库并支持缓存兜底。
- **外观与导航**：换用全新钴蓝色系与新版自适应桌面图标（默认浅色，可切换深色或跟随系统）；主界面采用底部导航栏，平板与折叠屏宽屏自动切换为侧边栏（订阅 / 商店 / 设置，关闭商店总开关时自动收起商店栏）；Android 12 及以上支持可选「动态取色（跟随壁纸）」，Android 13 及以上支持可选「液态玻璃」效果（覆盖导航栏、顶栏、页签、浮层、确认框、下拉菜单、搜索框与提示条，可在「设置 → 外观」关闭，低版本自动使用实底）。
- **快捷操作与设置**：
  - 首页支持多关键词空格分词搜索，长按仓库卡片可唤起快捷操作浮层（置顶 / 删除）；未关联本机应用的仓库支持追踪不含 APK 的普通 Release 更新，首页与详情页展示当前分支信息。
  - 包名、应用名、版本号、更新日志、仓库名与 Commit SHA 等高频信息支持长按复制。
  - 设置页新增「恢复默认设置」（保留订阅与密钥，支持撤销）、「开源许可」（含第三方开源库版本与致谢）、「常见问题」，以及合并后的「版本与更新」入口（支持在线查看当前版本更新日志与手动检测测试版；后台自动检查与自动下载仅限正式版），界面同步展示构建号以便区分不同构建。

### 优化

- **界面与交互**：统一卡片、弹层、输入框、下拉菜单、分段页签与加载指示样式；打开弹层、拖动列表、切换页签或页面时自动收起键盘并清除焦点；统一首页与详情页未读标识（新版本实心圆点、新提交空心圆环）、两行对齐版本对比与状态胶囊；改进长列表回顶曲线、首次使用引导、缺权限直达系统设置、错误横幅原地重试，以及令牌配置与订阅导入的原地唤起体验。
- **后台与性能**：后台同步与自更新下载改用系统原生调度（默认同步频率调整为每 12 小时），将冷启动的磁盘读写与调度操作移出主线程；优化已安装应用排序与安装包体积。
- **更新与缓存**：自身更新在未配置令牌且触发 GitHub 限流时，自动回退公开 `releases.atom` 源继续检查更新；「流量下载提醒」合并至主设置，统一覆盖商店与 GitHub 下载；「清理缓存」拆分为已下载安装包与其他缓存（榜单、README、译文、商店索引与临时文件）。
- **多语言、宽屏与无障碍**：润色中英文界面文案与单复数表达，改善大字体缩放、RTL 布局、折叠屏/平板宽屏适配及 TalkBack 朗读标签。

### 修复

- 修复第三方安装器装完直接打开或回桌面时安装包未自动清理的问题（含 `.apks` / `.xapk` / `.apkm`）。
- 修复「跟随系统」桌面图标在后台切换系统深浅色后，部分系统直接杀进程并回到首页的问题。
- 修复存储空间不足导致下载失败时被误报为网络错误的问题。
- 修复部分场景下返回手势跨页串扰、划删后快速撤销偶发卡片隐形、预览模式刷新期间切分支卡死，以及手动下载测试版后可能被后台自动安装的问题。

### English summary

- **Installed App Updates (13 Stores)**: Added local app update tracking across 13 app stores (Xiaomi, Huawei, Honor, OPPO, vivo, Samsung, CoolApk, Tencent, Wandoujia, TapTap, Appchina, F-Droid, and IzzyOnDroid) with signature checks, Split APK and `.apks` / `.xapk` / `.apkm` installs, source priority ordering (with reset to default), source pinning, version skipping, per-app exclusions, batch actions with undo, per-store check status & failure summaries, Installed tab filters/sorting, and one-tap jump to the device's OEM store. Enabled by default with the native OEM store on major Chinese OEM devices (off on other brands); F-Droid defaults to TUNA on Chinese locales and Official otherwise.
- **Native README Reader**: Added a README tab on repository detail pages with native Markdown rendering (images, tables, code blocks, collapsible sections, and light/dark/dynamic theme sync), in-app multi-language/sub-document switching, in-app handling for release and package links, and local caching for offline viewing.
- **Custom AI Translation (BYOK)**: Replaced the previous built-in free translation channels with configurable OpenAI-compatible endpoints (built-in DeepSeek, Qwen, Zhipu GLM, and custom HTTPS URLs) using on-device encrypted key storage excluded from backups, supporting one-tap streaming translation and caching for repo descriptions, release notes, commits, and READMEs.
- **Discover Rankings & Random Picks**: Added Android, Rising, and New GitHub top-20 rankings with local-pool shuffle inside the Home top-bar Add entry, excluding subscribed repos with cached fallback.
- **Visual System, Dynamic Color & Optional Liquid Glass**: Introduced a new cobalt-blue visual system, updated adaptive launcher icons (defaulting to light, with dark and follow-system options), and a bottom navigation bar that switches to a side rail on tablets and foldables (Repos / Stores / Settings). Android 12+ adds optional Dynamic Color (wallpaper-based), and Android 13+ adds an optional Liquid Glass effect across bars, tabs, sheets, dialogs, dropdowns, search fields, and toasts (toggleable under Settings → Appearance; solid surfaces on older versions).
- **Shortcuts, Settings & Polish**: Added multi-keyword home search, card long-press action sheets (pin/delete), Release tracking for repos without APK assets, current branch indicators, global long-press copy, Restore Default Settings (with undo), Open-Source Licenses with resolved versions, FAQ, a unified Version & Updates sheet (online changelog and manual pre-release checks, while background auto-updates remain stable-only), and build numbers. Migrated background sync and update downloads to native system scheduling (defaulting to every 12 hours), moved startup I/O off the main thread, added anonymous `releases.atom` fallback on GitHub rate limits, and unified metered-download prompts and split cache cleanup.
- **Fixes**: Fixed automatic APK cleanup after third-party installs (including `.apks` / `.xapk` / `.apkm`), background theme-change kills with the follow-system launcher icon, storage-full downloads misreported as network errors, cross-screen back-gesture interference, fast swipe-delete undo visibility, preview branch-switch refresh deadlocks, and background auto-install of manually downloaded pre-releases.

## [0.8.0] - 2026-11-28

### 新增

- 升级 Miuix 0.9.5-rc02，在 Android 13 及以上设备启用液态玻璃底部浮层与顶栏渐进模糊（对齐官方 `32dp` 半径、`curve = 0.25f` 衰减曲线与 16 段 Perlin smootherstep 遮罩，低版本平滑降级）。
- 全部图标迁移至 Phosphor Regular 图标体系，统一线条比例、视觉居中与顶栏玻璃按钮外观。
- 导入订阅完成后自动按配额安全预热尚未同步的仓库，未同步卡片支持清晰占位提示。

### 优化

- 统一崩溃日志、导入导出与清理缓存浮层交互，设置页清理缓存行直接显示占用体积，图标色块归纳为 7 组语义色。
- 优化加载与动效体验：主动加载与重试（卡片展开区、额度刷新、分支加载、详情分页重试）统一最短驻留时间以防闪烁，下拉刷新保底 `600ms` 并去除重复震动，首页顶栏同步完成图标缩短至 `2s` 后收起。
- 顶部 Toast 升级为 `24dp` 玻璃胶囊与中心对称形变，宽切窄不再先跳左再缩空壳；「撤销」等交互胶囊放宽内边距并补轻触感确认。
- 首页与详情页错误横幅统一平滑展开/收起，首页横幅随列表滚动进入顶栏渐进模糊，卡片展开区出错以紧凑单行呈现并支持原地重试。
- GitHub 令牌弹窗支持点击操作即收键盘、验证或移除成功后主按钮原地切换为「完成」一键关闭，已有有效令牌查看额度时不再自动弹出键盘。
- 首页卡片左右滑删除/置顶越过阈值时增加图标轻弹放大与可重复越线震动；首页搜索按钮改即刻轻缩放切换；状态角标补充单行防折行，失效角标改用信息图标与低活跃直观区分。
- 统一浅色模式玻璃浮层分隔线、缩略图细描边、浮层图文间距（`12dp`）、输入框尾部图标边距（`16dp` 对称）与 `LinkText` 外链样式。

### 修复

- 修复首页空态直达导入时首帧跳滚与玻璃浮层撞帧卡顿，以及输入法快打/拼音连续上屏偶发吞字跳光标的问题。
- 修复详情页下拉刷新中途滑到底部偶发不再自动翻页的边界竞态，以及空态/错误态切换页签时居中提示页左右抖动的问题。

### English summary

- Upgraded to Miuix 0.9.5-rc02 with Liquid Glass bottom sheets and progressive top-bar blur on Android 13+ (matching official 32dp radius, `curve = 0.25f`, and 16-stop Perlin smootherstep masking, with clean fallback on Android 10–12).
- Migrated all app icons to Phosphor Regular for consistent stroke weight and optical alignment, and refined top-bar glass buttons and Settings 7-hue semantic icon chips.
- Added quota-safe background warmup for newly imported repositories and a clear unsynced placeholder on cards.
- Unified minimum dwell guards across card retries, quota/branch/pagination retries, and pull-to-refresh (600ms) while removing duplicate pull-to-refresh haptics and shortening the title sync indicator to 2s.
- Upgraded Toast capsules with centered symmetric morphing, smoother spacing, and light haptic feedback on interactive actions (Undo).
- Smoothed Home and Detail error banner transitions, moved the Home banner into the scrollable list for seamless top-bar blur, simplified expanded card error/retry states, and added a one-tap "Done" flow (with auto keyboard dismiss) to the GitHub token sheet.
- Added threshold icon spring & repeatable haptics on swipe-to-delete/pin, crisp scale-morphing on the Home search toggle, single-line guards and an info icon on the Inaccessible badge, and unified light-mode glass dividers and spacing.
- Fixed import shortcut entry stutter, IME rapid-typing echo overwrites, Detail pagination stall after pull-to-refresh, and empty-state tab switch jitter.

## [0.7.2] - 2026-11-27

### 新增

- 「导出订阅」新增应用内三列导出去向浮层（本地文件 / 剪贴板 / 分享），支持直接通过系统文件选择器保存 JSON 备份文件，按需再唤起系统分享面板。

### 优化

- 优化首页列表排序与同步重排动效：在列表顶部切换排序方式、反转升降序或刷新发现新版本时，卡片以无回弹弹簧平滑移位，上移卡片临时浮在上层，屏外新进卡片原地淡入；滚动到中部或底部时，后台自动同步继续锁定阅读顺序，防止跳屏。
- 浅色主题主色调亮为薄荷翠（`#16A075`），用于下载主按钮、开关开启态与进度条；白底文字与图标统一采用 `#0E805E`，保持 WCAG AA 可读性。
- 未关联本地应用的仓库头像改用 8 组符合 WCAG AA 标准的渐变底色，按 `owner/repo` 均匀分配，并支持英文双字母与中文单字缩写。
- 优化应用自身更新浮层：顶部单行版本条新增相对发布时间，点击下载后版本条与更新日志保持显示，仅底部操作区原地切换为进度条与安装按钮，并调整各区块纵向间距。
- 统一应用内浮层样式：详情页「更多操作」改为淡薄荷图标徽章与中性危险操作卡片；「清理缓存」合并为单张软底分组卡与缩进分割线；「导入订阅」改为同款卡片浮层；「同步频率」升级为单行 4 列可视化缩略图，「深浅模式」「应用语言」同步调整缩略图并等高对齐；统一非搜索浮层的留白与圆角规格。
- 设置页「检查更新」行在后台静默检查或瞬时检查失败时始终只显示版本号，仅手动点击时短暂显示检查中并复用进行中的请求。

### English summary

- Added an in-app 3-column Export Subscriptions sheet (File / Clipboard / Share) with direct SAF JSON file saving so the system share sheet only opens when requested.
- Upgraded home list sort and sync reorders at the top of the list with a smooth no-bounce spring placement animation (upward cards layered above, newcomers gently fading in) while keeping reading order locked when scrolled down.
- Brightened the light-theme primary mint to `#16A075` for buttons, switches, and progress indicators while keeping `#0E805E` for WCAG AA text and icons.
- Upgraded unlinked repository avatars with 8 WCAG-AA gradients, `owner/repo` hashing, and smart dual-letter English / single-character CJK monograms.
- Refined the self-update sheet to show relative release time in the version banner, keep release notes visible throughout download and install states, and balance vertical spacing.
- Unified sheet design language across the app (mint icon badges and calm danger row in More Actions, single grouped card with inset divider in Cache Cleanup, matching minimal Import sheet, single-row 4-column Sync Frequency picker, refined Theme/Language thumbnails, and consistent radii/spacing).
- Kept the Settings Check for Updates row showing a clean monospace version during silent background checks, showing "Checking…" only on manual tap and reusing in-flight checks.

## [0.7.1] - 2026-11-26

### 优化

- 首页顶栏排序入口图标支持随升序 / 降序做 180° 平滑垂直翻转，与排序浮层内的方向指示保持一致。
- 首页仓库卡片展开 / 收起箭头统一为 180° 平滑旋转动效（遵循系统减弱动效），与详情页版本卡片手感一致。
- 自身更新浮层顶部新增无框柔和版本信息条（展示当前 → 目标版本与安装包体积），并在下载过程中保持连贯展示；后台已下载完成的新版在打开应用时也会主动提醒一次安装。
- 设置页「开源许可」改用天平图标，避免与「本地文件导入」重复。

### English summary

- Added a smooth 180° vertical flip animation to the home top-bar sort icon so it reflects the active ascending or descending order.
- Unified the home repository card expand/collapse chevron with a smooth 180° rotation (respecting reduced-motion settings) matching detail release cards.
- Polished the self-update sheet with a soft version banner showing current → target version and package size across NewVersion, Downloading, and Downloaded states, and auto-prompts once to install already-downloaded updates on launch.
- Updated the Open-source licenses row to use a Lucide scale icon.

## [0.7.0] - 2026-11-26

### 优化

- 调整桌面图标与开屏标志：优化中心糖珠光晕、渐变层次与 1.10× 比例，浅色与深色模式下观感更居中柔和。
- 统一应用内底部浮层样式：
  - 外观与偏好类（「桌面图标」「深浅模式」「应用语言」）升级为 3 列可视化缩略图选择器，附 2dp 聚焦环与大字号防裁切保护；
  - 「同步频率」升级为 2×2 柔和实色卡片，「导入订阅」升级为并排双动作卡片，「清理缓存」与详情页「更多操作」采用去线框柔和实色层与立体图标徽章；
  - 首页「排序方式」回归简洁原生列表，选中项以圆角薄荷胶囊高亮并补齐 180° 平滑翻转箭头动效，反向排序提示移至底部。
- 顶部提示胶囊（Toast）样式与排版优化：提升悬浮阴影与错误态柔和红描边，错误码改以弱化等宽字样呈现，并启用均衡断行消除多行孤儿尾词与右侧大块留白；同步精简导入失败与导入来源文案。
- 细节与无障碍优化：深色模式按压染色强度调柔至 9%（浅色保持 16%）；GitHub 令牌额度卡片新增语义状态点并将刷新按钮触控区扩至 48dp；全部浮层补齐横屏与大字号滚动兜底；全应用动效 100% 遵循系统「减弱动效」开关。
- 正式安装包体积减半（约 4.0 MB 降至约 2.0 MB）：开启 Release dex 压缩并剔除构建/调试期冗余元数据，保留全部开源许可声明。

### 修复

- 修复在前台直接切换「桌面图标」时可能触发系统杀进程闪退的问题，改为退回后台且无活跃下载时再平滑切换。
- 修复后台同步期间 GitHub 令牌额度显示偶发回退或重置时间抖动的问题，以及「打开应用时同步」残留旧任务导致不触发刷新的问题。

### English summary

- Refined the launcher and splash icon with balanced mint glow, gradients, and 1.10× proportions across light and dark themes.
- Unified bottom sheet design across the app: 3-column visual thumbnail pickers for App icon, Theme, and Language; borderless soft-surface cards for Sync frequency, Import subscriptions, Cache cleanup, and Detail More actions; and a clean frameless Sort sheet with a rounded mint selection pill and smooth 180° arrow flip.
- Polished feedback toasts with softer elevation, subtle error borders, muted monospace error codes, and balanced line breaking (`LineBreak.Heading`) to eliminate awkward orphan wraps.
- Reduced dark-mode press tint to 9% for softer tap feedback, expanded the token quota refresh button to a 48dp touch target, added scroll fallbacks to all sheets for landscape/large-font layouts, and ensured all animations respect reduced-motion settings.
- Cut release APK download size in half (~4.0 MB to ~2.0 MB) by enabling dex compression and stripping non-runtime build metadata while preserving all open-source licenses.
- Fixed a foreground crash when switching launcher icons by deferring component updates until the app enters the background with no active downloads, and stabilized GitHub token quota display and on-open sync scheduling.

## [0.6.0] - 2026-11-26

### 新增

- 详情页顶栏新增一键翻译按钮，点击后自动按应用当前语言翻译展示中的仓库简介、提交标题和已展开的版本更新日志，再点切回原文；内置多条免费通道自动切换。
- 设置页「GitHub 令牌」支持查看当前接口配额（已用、剩余、上限与重置倒计时），未填写时显示匿名额度，验证通过后显示对应用户名与认证额度，并支持手动刷新。
- 设置页「外观」新增「桌面图标」选项，支持在跟随系统、浅色、深色之间固定桌面图标颜色。
- 失败提示（顶部胶囊与行内错误条）末尾统一附带简短错误码，方便排查网络、限流、翻译或安装问题。

### 优化

- 详情页顶栏精简为「翻译」和「更多」两个按钮，将切换分支、在浏览器打开、复制仓库链接和移除仓库收进底部菜单，为仓库标题留出更多显示空间。
- 未关联本机已安装应用的订阅仓库不再推送新版本系统通知，仅保留应用内未读红点提醒。
- 令牌验证时的按钮变色与结果提示改为平滑过渡，避免弹窗高度突跳；外观设置项中文统一为「应用语言」「深浅模式」「桌面图标」。
- 按下按钮和设置项时的反馈更明显：一按就变色，松手后稍作停留再淡出，与卡片、图标按钮的手感一致。
- 对齐了几处界面细节：版本卡片里展开的更新内容与标题齐平，首页卡片展开后的内容、清除缓存弹层里的行和帮助链接的图标也落在同一条线上。
- 首页卡片展开、收起时的几处硬切改成过渡：未读圆点、「发现新版」标签、面板高度和「正在刷新」文字。同步结果提示改为列表更新完成后再出现。

### 修复

- 修复下载进度条走动时因数字宽度变化导致进度条左右伸缩的问题，并统一了头卡、版本卡片与自身更新弹层的进度条高度与间距。
- 输入框没有焦点时几乎看不出边界，现在带一圈淡淡的描边。
- 底部弹层的内容现在会避开系统导航栏，不再被它挡住。
- 粘贴以 `.git` 结尾的仓库克隆地址时，不再被误报为「内容不存在或无权访问」。
- 下载安装包时存储空间不足，现在提示「存储空间不足」，不再显示成网络不可用；下载不完整、安装包保存失败也改为明确的提示，不再显示英文原文。

### English summary

- Added an on-demand translate toggle in the repository detail top bar to translate visible repository descriptions, commit titles, and expanded release notes into the app's language, with automatic fallback across free translation endpoints.
- GitHub token settings now show live core API quota (used, remaining, limit, and reset time) for both anonymous and authenticated requests, along with the signed-in `@username` and a manual refresh button.
- Added an App icon setting under Appearance to keep the launcher icon on Follow system, Light, or Dark.
- Failure toasts and inline errors now include short diagnostic error codes (such as `E-NET`, `HTTP 403`, or `E-TR-429`) to make troubleshooting easier.
- Moved low-frequency detail actions (branch picker, open in browser, copy repository link, and remove repository) into a More sheet so repository titles have more room.
- Repositories without a linked local app no longer post new-release system notifications and only show in-app unread indicators.
- Smoothed button color and result-banner transitions in the token sheet, and fixed download progress bars changing width as numbers update while unifying height and spacing across all download views.
- Pressing a button or a settings row now gives clearer feedback, unfocused text fields show a faint outline, bottom sheets clear the system navigation bar, and several card/sheet alignments and home card expand transitions were tightened up.
- Pasting a `.git` clone URL no longer fails as inaccessible, and low-storage, incomplete-download, or save failures now show clear localized messages.

## [0.5.1] - 2026-11-23

### 优化

- 检查 CandyTick 更新遇到 GitHub 请求上限时，会直接说明稍后再试，不再显示成网络问题。
- 读屏更清楚：仓库卡片、搜索结果和提交记录会读出点按后的动作；展开卡片里的错误提示不再每分钟重复播报整张卡片。
- 校对英文界面：设置项和输入框提示不再折行，用词和标点更统一。

### 修复

- 订阅数据损坏被重置时，已下载的安装包不再被当作残留清掉，会保留一段时间供你找回。
- GitHub 令牌失效后，打开分支选择器仍会一页页加载全部日期，白白消耗每小时有限的请求次数；现在会自动改用省请求的方式。
- 剩余存储空间不够时，下载会直接失败并提示，不再下载到一半才出错。

### English summary

- Update checks that hit the GitHub request limit now say to try again later, instead of reporting a network problem.
- TalkBack reads out the action for repository cards, search results, and commit rows, and an error inside an expanded card no longer re-reads the whole card every minute.
- The English interface had a full copy pass: settings rows and input hints fit on one line, with more consistent wording and punctuation.
- When local data is corrupted and reset, downloaded packages are kept for a while instead of being cleaned up as leftovers.
- With an invalid GitHub token, the branch picker no longer pages through every branch and burns the hourly request quota.
- Downloads fail fast with a clear message when storage is low, instead of failing halfway through.

## [0.5.0] - 2026-11-22

### 新增

- 首页的五种排序都支持反向排列。再次点选当前排序方式即可切换方向，已置顶的仓库仍排在前面。
- 长按详情页右上角的地球图标，可复制仓库网址。
- 订阅或设置保存失败时，可以直接重试，也可以稍后从页面顶部重试。
- 订阅 CandyTick 自己的仓库时会自动关联本应用；手动取消关联后，详情页仍会给出重新关联的建议。
- 没有订阅时，首页提供「导入已有订阅」入口，点击后直达设置页并自动打开导入窗口。

### 优化

- 首页的「最近活动」时间，取所选分支最新提交和最新安装包发布时间中更近的一个。刷新、置顶或取消置顶时，列表会尽量保留当前阅读位置。
- 点开单个仓库的新版安装包通知后，详情页会定位到对应版本，只清除这次发布的未读标记。「可更新」仍按本机实际安装的版本判断。
- 离开详情页后，安装包会继续下载，返回即可查看进度。分包文件保留原扩展名，方便用兼容的安装程序打开。
- 仓库安装包在后台下载完成后，可从通知打开对应版本，即使离线也能安装本机已下载的文件。清理缓存时默认选中扫描到的安装包，崩溃日志可单独勾选。
- 「跟随系统」会按系统语言列表匹配，后台通知也会使用应用选定的语言。关闭 CandyTick 自动检查后会暂停自动下载，重新开启时恢复此前的下载偏好。
- 打开仓库时，已缓存的提交和版本记录随页面一起出现，刷新期间仍可查看、点按。没有缓存且首屏请求稍慢时，占位卡片会更早出现，切换到正在加载的页签也不用再等一轮。手动下拉时，仓库概况和历史记录随「刷新完成」一起更新。
- 首页搜索框展开后再弹出键盘，减少展开长列表时的卡顿。
- 搜索本机应用时，面板高度保持稳定。
- 分支选择器支持继续加载下一页。详情页空间不足时，提交和版本页签会一起改用短名称。
- 仓库卡片为完整路径留出更多宽度，长名称可在连字符等分隔处换行。清空搜索框后可直接继续输入。
- 已关联的仓库在搜索结果和预览中显示所关联应用的图标，与详情页一致。首次匹配本机应用时，也可以直接点「添加仓库」。
- 关闭仓库预览会回到原来的搜索位置。通过链接打开预览时，返回后可继续编辑链接或按「搜索」重新打开。
- 仓库搜索失败时会显示原因。提交或版本历史翻页失败时，可在现有列表末尾重试。
- 开启 CandyTick 自身更新的自动下载后，使用移动数据时也能下载新版。仓库自动同步仍遵循单独的网络设置。
- 首页排序浮层的标题和选项上移，与其他浮层的标题间距一致。
- 首页同步时，三点出现后才会显示完成图标。刷新期间，已展开的仓库卡片会保留活动时间和已有提交。
- 首页和详情页的版本摘要统一省略数字前的 `v`，方便对照本机版本。版本历史保留仓库的原始标签。
- 横屏或分屏时可滚动设置浮层，键盘弹出后也能找到保存按钮。窗口较矮时，自身更新的下载按钮会排在更新说明前面。
- 首页和详情页点标题回到顶部；已在顶部时再点一下，收起全部展开的卡片或更新日志。
- 没有订阅时，首页不再显示搜索和排序按钮，也不响应下拉刷新。
- 后台同步全部因 GitHub 限额失败时，结果胶囊直接说明限额和恢复时间；详情页任一列表加载成功后，会自动收起过期的限额提示。
- 删除仓库后，提示条会显示仓库名，连续删除时容易区分；撤销按钮加上浅色底，更容易点按。
- 确认滑动删除后，卡片在松手位置原地消散，不再回弹。
- 成功与失败的提示图标加上外圈，与部分失败时的图标风格统一。
- 下载中的取消按钮与进度条对齐，两侧间距相等；下载完成后安装与删除按钮的间距对称。
- 输入框未选中时有淡淡的描边，更容易辨认。
- 导出的备份只含仓库基础信息（关联应用、备注、置顶等），体积大幅缩小；旧版的完整备份仍可正常导入。断网导入时，卡片先显示名称等基本信息，联网后自动补全。
- 列表末尾的「已到底」标记颜色整体变淡，减少对内容的干扰。

### 修复

- 启动时暂时读不到本机数据，可以重新读取。大型订阅备份会以 JSON 文件分享。
- CandyTick 自身更新下载失败后，重试成功也会按「下载后打开安装程序」的设置处理。
- 手动取消应用关联后，重启 CandyTick 仍会记住这个选择。卸载已关联的应用后，CandyTick 会在下次检查时解除关联。
- 粘贴较长的 GitHub 令牌时，输入框会保留完整内容。
- 安装完成后，CandyTick 会清理与已装应用和版本匹配的 APK，并检查关联仓库的更新通知是否已过期。
- 在设置中点一次「通知权限」即可进入系统设置。系统无法打开权限设置、分享菜单或文件选择器时，应用会给出提示。
- 限额恢复后的首次刷新，不再把已看过的提交和版本重新标记为未读。
- 只有仓库确实无法访问（已删除或令牌无权限）时才显示「不可访问」；网络波动和限额不再误标，首页与详情页保持一致。
- 只有少量订阅时，仓库卡片不再出现在屏幕底部。
- 下载缺少文件大小的安装包时，会显示「正在下载」，避免进度一直停在 0%。
- 修复了自动同步与下拉刷新重叠时，刷新提示提前收起、展开卡片偶尔仍显示旧提交的问题。
- 修复相同的打包版本偶尔无法比对的问题。同一版本号末尾的 Git 提交哈希不同时，保留两边的版本信息供核对。

### English summary

- Retry unsaved subscription or settings changes immediately or from the banner later. If stored data is temporarily unavailable at startup, you can retry loading it. Large backups are shared as JSON files.
- Load more branches from the branch picker. The history tabs use shorter labels when space is tight.
- Tap the selected sort option again to reverse the order. Pinned repositories stay at the top. Recent activity includes commits on the selected branch and releases with installable packages. Refreshing or pinning a repository keeps the card you’re reading in view where possible.
- Open a notification for a single repository to go to that release. Only that release is marked as read. Update availability still depends on the installed version.
- Downloads continue after you leave the details page. Split packages keep their original extensions. After installation, CandyTick cleans up the matching APK and checks for stale update notifications.
- When a repository download finishes in the background, its notification opens the matching release. You can install the saved file even while offline. Clear cache preselects packages found during its scan and lets you choose whether to delete the crash log.
- Following the system language respects your full language preference list. Background notifications also use the app’s selected language. Turning off automatic CandyTick update checks pauses automatic downloads and remembers your choice for next time.
- Long-press the globe icon to copy the repository URL. The installed-app picker stays the same height as you search.
- Repository cards give the full path more room and wrap long names at separators. Clearing a search field brings the keyboard back for the next query.
- Search results and previews show the same app icon for a linked repository. You can tap Add while CandyTick looks for a matching installed app.
- Closing a repository preview returns you to your place in the search results. If you opened a link, you can edit it or press Search to reopen it.
- Repository search shows the reason for a failed request. If another page of commits or releases fails to load, you can retry at the end of the list.
- Cached commits and releases appear as the detail page opens and stay interactive during refresh. When the first page takes a moment, placeholders appear sooner, including when switching to a tab that is already loading. Pulling to refresh updates the overview and history together when the indicator shows “Refresh complete”.
- The keyboard opens after the home search field expands, reducing layout work when searching a long repository list.
- CandyTick can download its own updates over mobile data when automatic downloads are enabled. Repository sync still follows your network settings.
- Retrying a CandyTick update download now honors the setting to open the installer when the download finishes.
- Unlinking an app now persists across restarts. Uninstalled apps are unlinked on the next check, and long GitHub tokens can be pasted in full.
- The sort sheet now uses the same title spacing as other sheets. Tapping notification permission in Settings opens the system settings on the first tap. CandyTick shows a message if a settings page, share menu, or file picker is unavailable.
- The home screen shows a sync result icon only after the loading dots have appeared. Expanded cards keep their activity times and commits visible during refresh. When a pull-to-refresh overlaps with automatic sync, the indicator waits for expanded cards to catch up.
- Downloads show “Downloading…” when the package size is unknown. The percentage appears when the size is available.
- Version summaries omit the `v` prefix before a number, while release history preserves the original tag. Identical packaging labels now match, and different Git hashes on the same version no longer imply an update.
- Settings sheets scroll in short windows so their actions remain reachable with the keyboard open. In short windows the CandyTick update sheet places the download button above the release notes.
- Tap the home or detail title to scroll back to the top; tapping again while already there collapses the expanded cards or release notes.
- Subscribing to CandyTick's own repository links the app automatically, and the suggestion returns after you unlink it. An empty home screen offers an import entry that opens the import sheet in Settings.
- Without subscriptions the home screen hides search and sort and ignores pull-to-refresh. When a background sync fails entirely from GitHub rate limiting, the result message names the limit and when it resets.
- The undo pill after deleting a repository names it, and its action button sits on a subtle chip. A confirmed swipe delete dissolves in place instead of bouncing back.
- Result glyphs gained a ring, download controls are evenly spaced, and text fields show a faint stroke when unfocused.
- Backups now contain repository basics only; old full backups still import, and offline imports fill in once the network returns. Seen commits no longer relight as unread after a rate-limit window, and only truly inaccessible repositories show as such. The end-of-list marker stays faint, and a short list no longer sinks its last card to the bottom of the screen.

## [0.4.2] - 2026-11-20

### 优化

- 提交历史、版本历史等列表滚到底部时显示「已到底 · 共 N 项」，方便查看总数。

### 修复

- 版本卡片上的「删除已下载安装包」按钮与相邻按钮等高。列表行按下时的高亮和小标签也统一了圆角样式。

### English summary

- Paginated lists such as commit and release history show an end marker with the total count once you scroll to the bottom.
- The delete-download button aligns with its neighbors in height, and pressed rows share the same rounded highlight and chip styles as the rest of the app.

## [0.4.1] - 2026-11-20

### 优化

- 首页还没有订阅时，提示居中显示，原先的口号换成一行简短说明。搜索分支或本机应用没有结果时，也会显示提示。
- 设置页的主题和 Wi-Fi 图标改为居中的对称图形。首页「收起全部」改用列表加双上箭头的图标，与旁边的排序按钮呼应。

### 修复

- 经聊天工具转发的备份文件也能在文件选择器中选中。备份中的仓库都已订阅时会提示「没有新增」，导入大文件时会在后台读取。
- 统一了英文界面中应用更新通知渠道的名称和版本提示的大小写。

### English summary

- Empty and no-result states are centered with shorter, clearer copy, including branch and app searches with no matches.
- Theme and Wi-Fi icons are symmetric, and Collapse all pairs with the sort button using a list-and-chevrons icon.
- Backup files forwarded through chat apps can be selected in the file picker. Importing a backup with nothing new says so, and large files are read in the background.
- The English interface now uses consistent capitalization for the update channel name and version hints.

## [0.4.0] - 2026-11-20

### 新增

- 更新日志支持 Markdown 表格、粗体、删除线、代码块和自动链接。点 `#123` 这样的编号可打开对应的 GitHub Issue。过长的说明会截短显示，以免打开时卡顿。
- 点「仓库新版本」通知可打开仓库详情，点 CandyTick 自身更新通知可打开设置。同一轮同步发现多个仓库发版时，会合并为一条通知。
- 平板和展开的折叠屏可横屏使用，内容居中显示，并限制宽度以方便阅读。
- 首页展开多张仓库卡片后，可点顶部的「收起全部」一次收起。
- 打开搜索框即可输入，有内容时可一键清空，按回车可收起键盘。GitHub 令牌输入框也增加了提示标签。

### 优化

- 在添加仓库页点选搜索结果，即可在浮层中预览。关闭后保留搜索列表的阅读位置。预览中的本机应用关联状态与详情页显示一致。
- 按下卡片时表面会略微变暗，深色主题下的按压反馈更自然。
- 展开首页卡片时会同时加载提交与版本，缩短等待时间。刷新后，已展开的卡片会自动更新内容。
- 安装完成后，首页和详情页会立即刷新「有新版」标记。详情页顶部的下载入口也会显示进度。
- 同步部分失败时，提示会显示失败的仓库数量。全部失败时会单独说明。
- 首页搜索无结果时，引导文字在键盘上方居中显示。设置页的主题和 Wi-Fi 图标也调整为居中的对称图形。
- 各处应用图标使用一致的显示样式，白底图标加上细边框。清理缓存时，两类安装包合并为一项。

### 修复

- 开启「仅 Wi-Fi 同步」后，打开应用时的自动同步也会遵循此设置。
- 调整了下载失败提示的位置和样式，并在错误提示中加入重试按钮。
- 修复了安装包名称中的普通单词被误判为 ARM 架构标记的问题，例如 `Swarm`。
- 首页卡片提示有新版后，展开可看到最新内容。通过通知进入页面后，旋转屏幕也不会再次跳转。

### English summary

- Release notes render Markdown tables, bold, strikethrough, code blocks, and autolinks; `#123` opens the matching issue, and very long notes are trimmed to keep the page fast.
- Notification taps open the right screen — repository updates open the detail page, CandyTick updates open Settings — and simultaneous releases collapse into one grouped notification.
- Tablets and unfolded foldables get a centered, width-capped landscape layout, and expanded cards can all be collapsed from a single top-bar button.
- The search field focuses on open, clears with one tap, and dismisses the keyboard on Enter; the token field gained a hint label.
- Tapping a search result previews the repository in a sheet that keeps your place in the results when closed. Press states darken slightly, more naturally in dark mode.
- Expanding a card loads commits and releases together; installing an APK refreshes the update badges immediately, and the header download entry shows its progress.
- Sync reports the number of failed repositories when only some fail, and a full failure is called out separately.

## [0.3.2] - 2026-11-19

### 新增

- 点版本号可展开更新日志，其中的 GitHub 表情符号也能正常显示。日志中的链接和「查看完整更新说明」可在浏览器打开。点提交记录可前往 GitHub 查看变更。
- 版本历史为本机已安装的版本加上「当前」标签。有多个安装包时，使用 Windows 风格的单选框选择。

### 优化

- 设置页将权限选项移到对应功能旁，移除了「仅充电时同步」选项。
- 仓库路径改用等宽字体，与版本号和提交哈希的显示方式一致。
- 按下卡片或列表项时，两者都会略微下沉。
- 在较长的列表里展开更新日志后，滚动更流畅。

### English summary

- Tap a version to expand its release notes, with GitHub emoji rendered and links plus “View full changelog” opening in the browser; tapping a commit opens it on GitHub.
- The installed version is labeled “Current”, and releases with several packages pick between them with a Windows-style radio.
- Permission settings moved next to their features, repository paths use a monospace font, and expanded notes scroll smoothly in long lists.

## [0.3.1] - 2026-11-19

### 优化

- 移除了未使用的语言资源和冗余数据，安装包从约 3.9 MB 减至 3.6 MB，缩小约 270 KB。
- 在设置页点版本号即可检查更新，检查状态会随进度显示。「自动更新」选项单独成组。
- 应用更新弹窗中的版本说明、下载进度和安装按钮之间增加了过渡动画。
- 切换所选安装包时，选中动画更平稳。
- 详情页切换页签时，顶部图标会平滑出现或隐藏。卡片展开区域有独立底色，按下其中的选项时会显示圆角高亮。
- 「解除关联」改用断开的链条图标。
- 本机应用列表改在后台加载。打开选择器时可先看到加载动画，减少等待时的卡顿。
- 在系统无障碍设置中关闭动画后，加载和删除效果也会停止播放。

### 修复

- 增加了应用关联提示与上方分隔线的间距。
- 应用图标改用纯色背景，修复在部分第三方安装程序中显示异常的问题。
- 重复检查更新时，已下载的更新包会保留。
- 移除了可能引起系统组件显示异常的长按复制文字功能。

### English summary

- Unused resources were removed, shrinking the APK by about 270 KB, and tapping the version in Settings checks for updates with live status.
- The update sheet, package selection, and tab icons gained smoother transitions, and reduced-motion settings now stop loading and delete animations too.
- The installed-app list loads in the background, unlinking uses a broken-chain icon, and app icons use flat backgrounds that render correctly in third-party installers.
- Repeated update checks keep the downloaded package, and the long-press copy gesture that could glitch system components was removed.

## [0.3.0] - 2026-11-19

### 新增

- 手动或后台检查发现 CandyTick 新版本时，会打开独立弹窗。可在其中查看版本号、阅读更新说明、跟踪下载进度并安装。
- 安装包下载过程中可查看文件大小或取消下载。失败时会说明是网络错误、超时还是请求受限，并提供重试按钮。
- 清理缓存时可分别查看已下载的安装包、CandyTick 自身更新包和崩溃日志占用的空间，再勾选要清理的项目。
- 添加仓库页增加了输入提示。连续输入时会稍候再发起搜索，搜索或预览失败时可重试，遇到已订阅的仓库可直接打开。
- 切换语言后，界面会立即显示所选语言。
- 触发下拉刷新、滑动达到操作距离或确认删除时，会有振动反馈。
- 点首页或详情页顶部的标题，即可回到列表顶部。

### 优化

- 统一采用 Lucide 图标，并修复了部分图标显示不完整的问题。
- 桌面和启动画面的图标随系统主题切换，浅色模式使用奶油色背景，深色模式使用墨绿色背景。
- 缩小了各页卡片的边距，并统一了不同层级的行间距。
- 设置页将应用更新单独列出，合并同步与通知选项。「关于」中保留版本和链接信息。
- 调整了首页排序选项的顺序，增加「最近添加」。按 A–Z 排序时使用应用中显示的名称。
- 各列表底部统一显示「已到底」，搜索时的加载动画居中显示。
- 支持 APK、APKS、XAPK 和 APKM 四种安装包格式，可自动过滤没有安装包的版本。
- 同步期间下拉刷新时，状态提示保持可见。等待检查更新时，可重新打开更新弹窗查看进度。

### 修复

- 修复了只提供桌面端安装包的仓库（如部分 nightly 构建）被误标为「可更新」的问题。
- 清理崩溃日志后，设置页会立即显示新的占用空间。
- 删除仓库时的确认提示会说明实际清理的内容。
- 修复了滑动卡片时操作图标看不见、卡片抖动的问题。
- 修复了查看缺少发布说明的仓库时可能发生的崩溃。

### English summary

- A dedicated update sheet shows the new version, its notes, download progress, and install button; failures say whether it was the network, a timeout, or rate limiting, with a retry.
- Clear cache breaks down space by downloaded packages, self-updates, and crash logs before you choose what to remove.
- The add page gained input hints, debounced search, retryable failures, and a shortcut for already-subscribed repositories. Language changes apply immediately.
- Haptics confirm pull-to-refresh, swipe actions, and deletions; tapping the home or detail title scrolls back to the top.
- Icons were unified on Lucide, the launcher adapts to the system theme, and APK, APKS, XAPK, and APKM packages are all supported, with desktop-only releases filtered out and no longer marked updatable.

## [0.2.1] - 2026-11-17

### 新增

- 删除仓库、完成同步、导入备份或复制内容后，结果都显示在顶部提示条中。删除仓库后可直接点提示条上的「撤销」恢复。
- 发现 CandyTick 新版本后，检查更新入口下方会显示版本号、更新说明和下载按钮。
- 更新说明会显示 GitHub 上的发布正文。

### English summary

- Results for deletions, syncs, imports, and copies moved to a top toast bar, with an Undo action for deleted repositories.
- A new CandyTick version shows its number, release notes, and download button right under Check for updates, using the GitHub release body.

## [0.2.0] - 2026-11-17

### 新增

- 在详情页可切换分支查看提交记录，也可按名称搜索分支。
- 在首页左滑仓库卡片可将它置顶，再次左滑可取消置顶。已置顶的仓库排在列表最前面。
- 添加仓库时会自动识别已安装的对应应用。关联后，仓库标题会使用应用名称，应用改名时也会随之更新。
- 详情页顶部可下载新版、查看进度并安装，也可设置为下载完成后自动打开安装程序。
- 版本比较支持日期加提交哈希的写法（如 `26.11.caccb78`），以及 `2.2.2-rc0` 这样的预发布版本号。

### 优化

- 删除仓库时，卡片会以粒子消散的动画退出。
- 首页标题旁用三个跳动的圆点表示正在同步，完成后显示结果。
- 刷新或后台同步改变排序时，位置变化较大的卡片直接就位。
- 弹窗和底部浮层统一使用滑入和滑出动画。
- 打开添加仓库页或 GitHub 令牌输入框即可输入。
- 加载时统一显示三点动画，切换到内容时更平稳。
- 深色模式下，按钮的按压反馈和浮层边缘更清晰。
- 搜索时可按返回键退出搜索，或按回车收起键盘。

### 修复

- 修复了某些含 Git 提交哈希的版本号被误报为「无法比较」的问题。
- 修复了活跃仓库反复出现「有更新」标记的问题。
- 应用名称与仓库名称不完全相同时，也能自动关联对应的应用。
- 修复了导入订阅后首次同步把所有仓库都标为「有更新」的问题。
- 从其他页面返回首页时，修复了列表偶尔闪烁、顶部露出卡片边缘的问题。
- 修复了冷启动时偶尔发生的闪退。

### English summary

- The detail page can browse other branches and search them by name; swipe a home card left to pin or unpin it.
- Adding a repository auto-links its matching installed app, the title follows the app name, and the header downloads the new version with optional auto-install on completion.
- Version comparison understands date-plus-hash schemes like `26.11.caccb78` and prereleases such as `2.2.2-rc0`.
- Deletions dissolve into particles, syncing shows three bouncing dots by the title, and sheets share one slide animation.
- Fixed hash-bearing versions being reported incomparable, active repositories repeatedly flagged as updated, and all imported repositories lighting up after the first sync.

## [0.1.0] - 2026-11-16

首个公开版本。

### 功能

- 订阅 GitHub 仓库，按最近提交时间显示「活跃」「一般」「低活跃」或「疑似弃坑」，已归档的仓库单独标记。
- 在仓库详情页分页浏览提交历史和版本发布记录。
- 关联本机应用后会自动比较版本，并标记可用更新。
- 有多个 APK 时，按设备架构推荐下载。已下载的安装包会保留，安装失败后可再次使用。
- 后台定时同步并通知新版本，可设置仅在 Wi-Fi 下同步，或仅在充电时同步。
- 订阅公开仓库无需登录，添加 GitHub 令牌可将 API 请求限额提高到每小时 5,000 次。
- 首页支持搜索、多种排序和滑动删除，误删后可撤销。
- 可导出订阅并在另一台设备上合并导入。
- CandyTick 可检查自身更新。在 Android 12 及以上版本上，如果由 CandyTick 自身完成安装，可免确认更新。
- 支持深浅色主题、简体中文和英文界面。

### English summary

- First public release: subscribe to GitHub repositories, browse commits and releases, link installed apps for version checks, architecture-aware APK picks, background sync with notifications, optional token support, search, sort and undo on the home list, backup export and import, self-updates, dark and light themes, and Chinese and English interfaces.
