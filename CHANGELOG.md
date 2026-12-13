# 更新日志

点版本号可打开发布页，查看说明或下载安装包。

<!--
格式借鉴 Keep a Changelog（https://keepachangelog.com/zh-CN/1.1.0/），版本号遵循语义化版本。
聚焦用户可见的结果与价值，避免堆砌底层实现细节（如依赖库或版本替换、内部模块名、编译与底层实现手法等）；内部重构、CI 调整一般不单列。
「新增」是以前没有的功能，「优化」是原有功能的改进，「修复」是修了不正常的行为。
条目归属以 tag 包含的提交为准（git log v前版..v本版）。
在相应版本的中文条目后附英文摘要。发版工作流会提取整个版本章节作为 GitHub Release 正文。
-->

[0.9.0-rc.5]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-rc.5
[0.9.0-rc.4]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-rc.4
[0.9.0-rc.3]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-rc.3
[0.9.0-rc.2]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-rc.2
[0.9.0-rc.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-rc.1
[0.9.0-beta.12]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.12
[0.9.0-beta.11]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.11
[0.9.0-beta.10]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.10
[0.9.0-beta.9]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.9
[0.9.0-beta.8]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.8
[0.9.0-beta.7]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.7
[0.9.0-beta.6]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.6
[0.9.0-beta.5]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.5
[0.9.0-beta.4]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.4
[0.9.0-beta.3]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.3
[0.9.0-beta.2]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.2
[0.9.0-beta.1]: https://github.com/JeffioZ/CandyTick/releases/tag/v0.9.0-beta.1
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

## [0.9.0-rc.5] - 2026-12-12

### 新增

- 液态玻璃效果（Android 13 及以上）：底栏、侧栏、顶栏、页签、浮层、确认框、下拉菜单和搜索框改用实时模糊的玻璃质感，可在「设置 → 外观」关闭；Android 12 及以下自动使用实底。
- 设置新增「恢复默认设置」：还原偏好，保留订阅与密钥，恢复后可撤销。

### 优化

- 「发现」入口从底栏移到首页顶栏的添加按钮里。
- README 与更新日志改用原生 Markdown 渲染，不再依赖 WebView。
- 重做「已安装」页的筛选浮层，空状态居中显示。
- 弹层、列表拖动、切换页签和页面时会自动收起键盘并清除输入焦点。
- 界面组件和弹层统一改用 Miuix 原生实现，并缩短多处设置项的副标题，让它们尽量单行显示。

### 修复

- 修复在后台切换系统深浅色后回到应用，会被部分系统直接杀掉并回到首页的问题：「跟随系统」桌面图标改为在应用退到后台时再同步。
- 修复翻译设置浮层里主按钮与上方内容间距过大的问题，并缩小令牌页刷新按钮的按压反馈。

### English summary

- Added a liquid glass effect (Android 13+) to the navigation bar and rail, top bars, tabs, sheets, dialogs, dropdown menus and search fields. It can be turned off in Settings → Appearance, and older Android versions keep solid surfaces.
- Added "Restore default settings", which resets preferences while keeping subscriptions and keys, with undo.
- Moved the Discover entry from the bottom bar to the add button in the home top bar, switched README and changelog rendering to a native Markdown renderer, redesigned the installed-apps filter sheet, and dismissed the keyboard and input focus when sheets open, lists are dragged, or tabs and pages change.
- Fixed the app being killed after the system theme changed in the background, which brought users back to the home page: the follow-system launcher icon now syncs when the app moves to the background. Also fixed an oversized gap above the translation sheet's main button and reduced the token refresh button's press feedback.

## [0.9.0-rc.4] - 2026-12-10

### 新增

- 开源许可详情浮层展示第三方开源库版本（构建期自动解析，涵盖传递依赖）：单版本库显示在协议标签旁，多模块组合库在正文滚动区顶部按模块列出，均支持长按复制；同时将 Trove 致谢条目的仓库标识从协议胶囊样式中独立出来。

### 优化

- 统一页面加载指示为 2×2 点阵动效，错误与限流提示横幅支持原地重试并调整限流提示分行文案；GitHub 令牌配置与订阅导入浮层收口为全局弹层，可在触发位置直接打开。
- 升级界面组件库 Miuix 至 `0.9.5-rc06`。

### English summary

- Added automatically resolved dependency versions to open-source license detail sheets (including transitive libraries): single-version entries appear beside the license pill and multi-module entries list sub-modules above the license text, with text selection enabled; separated Trove's repository slug from the license pill style.
- Adopted a unified 2×2 loading-dot indicator, added in-place retry to error banners with clearer two-line rate-limit copy, and promoted GitHub token and subscription import dialogs to global sheets accessible directly from prompts.
- Updated Miuix to `0.9.5-rc06`.

## [0.9.0-rc.3] - 2026-12-10

### 新增

- 版本信息新增基于提交记录的构建号（Build Number）并在界面展示，方便区分不同测试构建。

### 优化

- 统一详情页页签与首页卡片的未读标识：新版本用 `6dp` 钴蓝实心圆点，新提交用 `6dp` 空心描边环；详情页未读点改为锚定在文字右上肩位并加边界钳制，兼顾宽屏归属感与大字体防溢出，同时补充非对称进退场、新版本到达单次微光环、吸顶动效连续性、按压同步微缩与 TalkBack 去重。
- 调整首页仓库卡片状态行与柔和状态胶囊，统一详情页与商店更新页的下载进度布局及操作状态过渡。
- 收敛刷新状态的单一视觉焦点并禁用空态下的无效下拉，平顺化商店更新页的权限提示、骨架屏切换与空错态重试过渡。
- 调整开源许可页与详情浮层布局，润色应用内中英文界面文案与文档表述。

### English summary

- Added a commit-based build number (with local sequence support) and displayed it in the app UI to distinguish test builds.
- Unified unread indicators across Home repo cards and Detail tabs (`6dp` solid cobalt dot for releases, `6dp` hollow ring for commits); anchored detail tab pips to a clamped upper-right text shoulder with asymmetric enter/exit motion, one-shot arrival halo, sticky-tab animation continuity, press-scale sync, and deduplicated TalkBack labels.
- Refined repo card status rows, soft status pills, download progress layouts, and store action transitions.
- Unified single-focus refresh indicators, disabled no-op pulls on empty states, and smoothed store permission, skeleton, and retry transitions.
- Polished the open-source licenses screen, detail sheet layout, and Chinese/English UI and documentation copy.

## [0.9.0-rc.2] - 2026-12-10

### 优化

- 统一底部浮层的磁贴样式与按压反馈：导出订阅、导入订阅与崩溃日志改为和「应用语言」一致的 56dp 无外框独立磁贴；7 个磁贴浮层统一根据磁贴明暗切换按压遮罩（浅色用黑纱、深色用白纱、双拼左右分纱）并配合微缩放回弹，消除外层灰块闪烁。
- 优化「已排除的应用」浮层：空态放入与「数据与隐私说明」相同的内嵌卡片，精简中英文副标题使其与单行列表等高；列表行增高至 62dp，「恢复」按钮改为中性轻胶囊，逐个恢复时先淡出再合拢（无裁切、离屏原子淡出）并采用 `1 → 0` 原地 Fade-Through 过渡；本机应用更新设置行存在排除项时，左侧图标保持中性色。
- 状态选择浮层（应用语言、深浅模式、桌面图标、同步频率、F-Droid 镜像源、流量下载提醒）与「全部恢复」统一增加 `110ms` 关闭延迟，避免选中态还没显示就收起；同时调整确认弹窗按钮组为 `8dp` 间距，为 README 附件下载文件名加上内嵌卡片，并弱化清理缓存中 0 字节项的显示、改用柔和的「无」状态标签。
- 发现页热门排行榜 `#1 / #2 / #3` 改用金 / 银 / 铜金属质感徽章（带轻微顶光渐变与 `0.5dp` 细边），与 `#4+` 扁平冷灰和「已订阅」钴蓝徽章区分更清晰。
- 统一全应用 Phosphor 线框图标风格、排序箭头翻转动画与 RTL 镜像适配。

### 修复

- 修复已有其他底部浮层打开时，全局自动更新浮层（`UpdateSheet`）同时弹出导致双重遮罩的问题。

### English summary

- Unified bottom-sheet visual language and interaction rhythm: refactored Export, Import, and Crash Log sheets to match App Language's borderless 56dp independent tiles, and unified all 7 tile sheets with luminance-aware press scrims (dark scrim on light tiles, light scrim on dark tiles, split scrim on system-follow tiles) plus smooth micro-scale rebound with zero outer-box flicker.
- Polished the Excluded Apps sheet: wrapped the empty state in the same inset card as Data Note with concise single-line copy matching a single row's height, switched row restore actions to restrained neutral pills, added offscreen atomic fade-then-collapse row removal and equal-height `1 → 0` Fade-Through transitions, and kept the settings row icon neutral when apps are excluded.
- Added a `110ms` confirmation beat before passive dismissal on state-picker sheets (Language, Theme Mode, App Icon, Sync Frequency, F-Droid Mirror, Metered Download) and Restore All, tightened confirmation sheet button-group spacing (`8dp`), wrapped README download filenames in a neutral file card, and dimmed zero-byte rows with a quiet status pill in Cache Cleanup.
- Upgraded Discover leaderboard `#1 / #2 / #3` badges to metallic Gold / Silver / Bronze (subtle top-light sheen + `0.5dp` hairline border) for clear hierarchy against `#4+` flat neutral chips and cobalt "Subscribed" badges.
- Unified Phosphor icon styling, sort-direction flip animation, and RTL mirroring across the app, and deferred auto `UpdateSheet` presentation while another `CandySheet` is active.

## [0.9.0-rc.1] - 2026-12-09

### 优化

- 发现页新增 4 小时 SWR 缓存与后台刷新列表项平滑动效，提升磁盘与图标缓存的稳定性；收紧发现页随机推荐区、商店设置页、筛选栏与限流横幅的间距并对齐边缘。
- 重做本机应用更新「检查未完成」与缺少应用列表权限的空态页面：隐藏重复的顶部汇总卡，按实际原因分别提示（单来源点名、多来源计数、缺权限时直达系统设置并在返回后自动刷新），支持按钮原地加载态与直达「查看检查详情」。
- 调整本机应用更新页的加载状态与三页签独立手动下拉刷新：可更新、已安装、已忽略各自只刷新本页数据（避免外部刷新带出多余下拉圈）；打开检查详情浮层时背景保持静默；顶栏刷新与搜索按钮合并到固定单槽位并原地平滑切换。
- 关闭应用商店更新默认 HTTP 自动重试（单次 30 秒超时即返回），避免代理或节点异常时长时间卡顿等待。
- 优化首页空态、滑删手感、末条删除过渡，以及全应用描边、阴影、顶缘羽化与滚动条覆盖细节。

### 修复

- 修复冷启动立即进入商店页时首帧闪现「正在检查更新…」的问题；修复点击「重试」后副文案行数变化导致居中内容上下跳动、切回页签时按钮先闪 300ms「重试」，以及商店页与详情页下拉刷新时头卡和空态位移不同步的问题。
- 修复夜间模式自适应图标、分组列表按压与卡片展开按压淡出细节。

### English summary

- Added 4-hour SWR caching and smooth background list-update animations on Discover, hardened disk and icon caches, and tightened spacing rhythm and optical edge alignment across Discover, Store Settings, Installed filters, and rate-limit banners.
- Redesigned Store Updates' incomplete-check and missing app-list permission empty states: hides the duplicate summary card, shows exact failure causes (single store name, multi-store count, or direct system-settings action with automatic refresh on resume), and adds in-place busy button feedback with a direct "View check summary" link.
- Unified loading focus and independent pull-to-refresh across all three Store tabs (Updatable, Installed, Ignored) with manual-only pull triggers, silenced background spinners while Check Summary is open, and merged the mutually exclusive Refresh/Search top-bar icons into a single in-place animated slot.
- Disabled automatic HTTP retries for store update checks (single 30s timeout) to prevent long stalls on unreachable endpoints or proxy routes.
- Refined Home empty state, swipe-to-delete physics, last-item delete transition, app-wide borders/shadows/edge feathers/scrollbars, night adaptive icon, and fixed cold-start loading flicker, retry subtitle vertical jump, tab-revisit 300ms busy button flicker, and pull-to-refresh parallax drift on Store and Detail empty states.

## [0.9.0-beta.12] - 2026-12-09

### 新增

- 「设置」正式并入底部导航栏，与「首页 / 商店 / 发现」同级直达，并优化底栏标签交互与重选回顶体验。
- 本机应用更新「已安装」页签新增排序与筛选底部浮层，并统一全应用弹层选中行的底色、描边与动效样式。

### 优化

- 调整全应用多行分组列表的按压反馈（覆盖设置页、本机应用更新设置页、商店检查详情「管理更新源」、多渠道单选卡、开源许可、详情更多浮层及提交历史日期分组）：改为绘制层内缩同心圆角（`4dp×3dp` 呼吸缝），消除全宽按压与内缩细分割线的边缘割裂，同时保持 48dp 触控热区不变，以及单行独立卡片的满幅按压效果。
- 统一全应用圆角阶梯与描边曲率：`CandyCard` 与 `CandySheet` 描边对齐 Miuix 超椭圆（Squircle），全宽按钮与输入框统一为 `12dp`，新增 `Compact (8dp)` 规格，并修复主题/图标可视化选择器按压外框反同心、渠道优先级拖拽行同心偏移及浮层内卡片圆角不一致的问题。
- 统一全应用动效时长、缓动曲线与系统「移除动画」下的直切（snap）行为，优化各页面空态、错误态、加载态与微交互过渡；触觉反馈仅保留给物理手势与校验结果。
- 统一全应用排版字阶、徽章尺寸、分段页签字重、README WebView 缩放及浮层内 Toast 避让高度，调整 Toast 尺寸、多行适配、错误码标签与深色 L3 对比度。

### 修复

- 修复发现页搜索结果首卡上边缘、横向滑卡与 `HorizontalPager` 左右描边以及 3 处浮层内层滚动容器边缘紧贴 `0px` 裁切边的问题。
- 修复发现页搜索结果点击进入详情页后退返回时，列表区域重复播放多余 `8dp` 垂直上移动画的问题。
- 修复通知渠道、角标、摘要与权限引导细节，以及 Monet 动态取色下弹层遮罩色不一致、详情移除弹层并发竞争、切页签未清旧未读标与首页删除卡片页脚跳变的问题。

### English summary

- Moved Settings into the bottom navigation bar alongside Home, Store, and Discover with polished tab interactions, and added dedicated Sort & Filter bottom sheets for Store's Installed tab with unified sheet selection styling.
- Upgraded all multi-row grouped lists (Settings, Store Settings, Check Summary "Manage sources", multi-source picker, Open-Source Licenses, Detail More Actions, and Commit date groups) to draw-phase inset concentric press highlights (`4dp×3dp` breathing gap), eliminating hairline divider clashes while keeping full 48dp touch targets and full-bleed press on single-row cards.
- Unified app-wide corner radii and Squircle stroke alignment (`CandyCard` and `CandySheet`), standardized full-width buttons and text fields to `12dp`, added the `Compact (8dp)` token, and fixed anti-concentric/drifted radii across visual pickers, priority drag rows, and sheet cards.
- Unified motion timings, reduce-motion snap specs, empty/error/loading states, restrained haptics, typography/badge tokens, Toast multiline layout & dark L3 contrast, and notification channel/permission UX.
- Fixed `0px` clip-edge hairline shaving on Discover search results, horizontal carousels, and nested sheet scroll containers; fixed spurious vertical slide-in replay when returning from Detail to search results; and fixed Monet sheet scrim drift, unread clearing, and home footer delete animation.

## [0.9.0-beta.11] - 2026-12-08

### 优化

- 自身更新检查在未配置令牌且触发 GitHub API 限流（403/429）时，自动匿名回退至公开 `releases.atom`（及正式版 `/releases/latest`）获取最新版本与更新说明，无需配置令牌即可继续检查与安装更新。
- 校准浅色、深色与动态取色（Monet）下的次级文字、页脚、未选单选环、底部导航及徽章对比度，并为 README 内联 Mermaid 饼图补充深浅双套色板与标准 WCAG 文字对比度计算。
- 重构本机应用更新「检查详情」浮层：已启用更新源改为无框响应式双列状态清单（大字体自动单列）并补齐 TalkBack 状态朗读，卡片底行新增「管理更新源」直达入口，概览卡统一成功绿语义色、补齐已扫描应用数摘要与检查中实时进度条，失败或未检查时提供吸底「重新检查 / 立即检查」操作及平滑动效。
- 优化仓库详情「版本历史」卡片头部：主标题独占首行并统一使用系统无衬线字体，状态胶囊与发布时间排在次行，消除长标题导致的孤立胶囊行、折行缩进与右侧外链图标错位。
- 全应用版本号（详情页版本对比、首页展开态、商店卡片与更新弹层、自更新横幅、设置页更新徽标）统一改为系统无衬线字体加等宽数字（`tnum`）并垂直居中，等宽字体仅保留给短 SHA、文件名与仓库路径。同时统一全应用下拉刷新顶部间距，修正提交页 `[···]` / `[📋 SHA]` 的按压裁切，并为首页卡片置顶图钉图标加入淡入缩放动效。
- 详情页「版本 / 提交」分段页签新增与首页同源的未读圆点提示（主色新版本 / 中性新提交），标已读后原地平滑缩放淡出且不引起文字位移；同步优化跨页签跳转为错峰淡出淡入（Fade-through）过渡。
- 升级全应用 5 档语义触觉反馈（分段页签/筛选胶囊 `SegmentTick`、拖拽换位 `SegmentFrequentTick` 与落位 `GestureEnd`、横滑越阈 `GestureThresholdActivate`、二态开关 `ToggleOn/Off`、复制/轻操作 `Confirm` 与表单校验失败 `Reject`），并补齐剪贴板复制与删除下载包等缺失触觉。
- 优化设置页语言、深浅模式与动态取色的切换过渡：选择浮层收起后再应用更改，动态取色在开关滑块落位后再切色板，并仅在视觉状态实际变化时以绘制期纯色轻纱过渡（不触发重组）；冷启动时状态栏与窗口底色提前对齐已选深浅模式；README 切换主题改为 0ms 原地 CSS 变量换肤（含 GitHub `#gh-dark/light-mode-only` 双版图片切换），保留已翻译 DOM 且不失效高度缓存。
- 优化多处触控、布局与适配细节：扩展首页卡片展开区、提交列表「展开 / 复制 SHA」与分支胶囊的触控热区；底栏高度随系统字体缩放适配并在软键盘弹出时自动收起；商店优先级弹窗支持拖拽到视口边缘自动滚动；横屏与大字体下各选择浮层保持可滚动，不裁切底部按钮。同时统一独立路由页底部导航栏的 Edge-to-Edge 滚动、弹层 4dp 网格底部留白与注脚色阶，并改进 F-Droid / IzzyOnDroid 同版本号多 ABI 优选（64 位优先于 32 位）及低动效一致性。
- 润色英文界面文案（调整 36 处表达、弯撇号缩写、标点与术语一致性）。

### 修复

- 修复深色模式下详情页与本机应用更新页分段 Tab 滑块层级倒置的问题。
- 修复本机应用更新卡片行动按钮在禁用态下缺少视觉区分的问题。
- 修复发现页骨架卡片高度与真实内容偏差导致的加载跳动，以及随机推荐区骨架切真实卡片时的露空闪烁。
- 修复首页标题栏同步状态指示在并发商店检查时可能闪断、吞掉完成符或卡在加载态的问题，并优化三点与 ✓/✕ 切换的错峰过渡。
- 修复详情页 README / 版本 / 提交滑到底部继续上拉触发弹性拉伸时，吸顶页签栏上移并与固定顶缘羽化遮罩错位穿模的问题，以及越过吸顶边界时的 10dp 微跳。
- 修复商店页下拉刷新跨页签残留、异步合流导致的「先消失又重弹」与「刷新完成 / 正在检查」状态打架问题；下拉刷新仅保留在「可更新」与非搜索态「已安装」页签（移除「已忽略」下拉），并在开关搜索时保持列表与筛选条滚位不重置。
- 修复商店「已安装」页签筛选条横滑被外层 `HorizontalPager` 抢占切页、右侧边缘硬裁切的问题：阻断横向手势冒泡、补齐左右动态渐隐羽化与边缘胶囊按需滚入视口。
- 修复长按提交卡片与商店卡片复制时的双重震动、`InstallManager` 在应用内独立语言下报错串用系统语言、首页空态与搜索无结果态遗漏底部导航栏避让，以及 README 首屏未加载完时切主题被静默吞掉的问题。
- 修复磁盘写满（`ENOSPC`）下载失败被误报为网络错误、翻译服务商切换保存非原子性及密钥写入失败误删旧密钥、应用内热切语言后滑删撤销文案残留旧语言的问题。
- 修复详情页翻译并发自动关闭竞态、切换翻译模型/服务商后 README 不重译、提交标题带前后空白时译文命中失败、翻译 GitHub Alert 吞掉 `<svg>` 图标，以及翻译设置草稿和设置页选择浮层在旋转屏幕后丢失的问题。
- 修复本机应用更新「可更新」页签离线检查失败后下方空白无重试入口、状态切换卡片高度下沉、更新弹窗退场闪回默认源、打开商店总开关未主动请求应用列表权限，以及 OPPO/小米异常哈希校验与三星 Emoji 更新日志实体解码问题。

### English summary

- Added an anonymous `releases.atom` (and `/releases/latest` for stable) fallback for self-update checks when GitHub API rate limits (403/429) are hit without a token.
- Calibrated light, dark, and Monet dynamic color contrast across supporting text, footers, unselected radios, bottom navigation, and badges, and added light/dark Mermaid pie palettes with WCAG sRGB text contrast.
- Redesigned the Store Updates "Check summary" sheet with a borderless responsive 2-column source list (auto single-column at large font sizes, with TalkBack state labels), an in-card "Manage sources" row, scanned-app summary, live check progress, success-green completion state, and pinned recheck actions.
- Unified Release card titles and all version strings across Detail, Home, Store cards/sheets, self-update banner, and Settings to system sans-serif + `tnum` (reserving monospace for SHAs, filenames, and repo paths), aligned pull-to-refresh top spacing, clipped commit `[···]`/`[SHA]` press ripples, and added smooth fade/scale animation for home pin icons.
- Added home-aligned unread indicator dots to Detail Releases/Commits tabs with zero-shift scale/fade clearing, and refined non-adjacent pager tab jumps to a smooth fade-through transition.
- Upgraded app-wide haptics to 5 semantic tiers (`SegmentTick`, `SegmentFrequentTick`/`GestureEnd`, `GestureThresholdActivate`, `ToggleOn`/`ToggleOff`, `Confirm`/`Reject`), eliminated long-press copy double-vibrations, and filled missing copy/delete feedback.
- Refined language, theme, and dynamic color switching (deferred to sheet exit / switch glide with a zero-recomposition draw-phase veil and cold-start bar sync), and upgraded README WebView to 0ms in-place CSS variable re-theming (including `#gh-dark/light-mode-only` image switching) that preserves DOM translations.
- Fixed Detail screen sticky tabs shifting/clipping against the top edge feather during bottom overscroll (and the 10dp sticky boundary jump), fixed Store pull-to-refresh cross-tab bleed and async bounce race (scoped to Updates & non-search Installed with state preserved on search toggle), and isolated `InstalledFilterBar` horizontal scroll from `HorizontalPager` with dynamic edge fades and on-demand chip reveal.
- Unified Edge-to-Edge bottom insets across standalone screens, aligned sheet bottom padding to the 4dp grid and footnote hierarchy, polished 36 English UI strings, and fixed `InstallManager` locale leakage, home empty-state bottom insets, `ENOSPC` misclassification, atomic translation saving, Detail translation edge cases, and OPPO/Xiaomi/Samsung protocol issues.

## [0.9.0-beta.10] - 2026-12-07

### 新增

- 「商店设置 → 调整更新源优先级」新增「恢复默认顺序」按钮，手动拖回默认顺序时也会自动复位默认标记。

### 优化

- 优化浅色 / 深色 / 跟随系统三套自适应桌面图标、品牌标识与应用冷启动退场过渡动画。
- 统一本机应用更新卡片的紧凑操作按钮规格，并锁定汇总卡、浮层下载源行与详情页关联应用行的高度，消除切页签、点击安装与切换下载源时的跳动。
- 统一全应用状态文案错峰淡入淡出过渡（消除「上次检查 ↔ 正在检查」叠字重影与进度条硬切），并为商店下载解析补齐单一高度页脚与 350ms 宽限期防闪现。
- 优化跨页签跳转、刷新图标惯性停转、深浅色骨架屏呼吸亮度、浮层底部提示避让，以及发现页随机推荐卡片等高与防闪烁表现。

### 修复

- 修复 README 相对/根路径链接解析、内联 Mermaid 饼图 SVG 渲染、WebView 复挂遮罩与 JS 桥 URL 协议校验问题。
- 修复清理缓存时 WebView 与可重建缓存文件未能一次清净的问题，以及冷启动自更新浮层重复检查的问题。
- 修复点击安装时顶栏「更多 / 设置」图标提前跳变与预览页顶栏添加按钮硬切的问题。

### English summary

- Added a "Reset to default order" action in store priority settings (with automatic reset when dragged back to default).
- Refined adaptive launcher icons, brand marks, and splash exit transitions, plus README link/Mermaid rendering and single-pass cache cleanup.
- Stabilized heights and unified compact action buttons, staggered status text transitions, and download-resolving grace periods across Store Updates, Home, Detail, and Settings.

## [0.9.0-beta.9] - 2026-12-07

### 新增

- 引入「矿物钴蓝（Mineral Cobalt）」视觉系统、L0–L3 统一实底色阶层级与新版自适应桌面图标，并新增底部三标签导航栏（订阅 / 商店 / 发现，设置入口保留在顶栏右上角）。
- 本机应用更新新增总开关：六大主流 OEM 机型新装默认开启并启用本机厂商商店，其他品牌默认关闭并自动隐藏对应底部标签。
- 首页搜索支持多关键词空格分词 AND 匹配，便于快速筛选订阅仓库。

### 优化

- 全应用顶栏统一为实底 + 20dp 渐隐羽化，统一卡片与头部间距、底部浮层及可视化选择器样式，优化深色模式状态徽章与分支标签配色，并校准多态按压反馈。
- 优化下载/取消按钮的淡入淡出过渡、首页展开卡刷新状态的垂直滚动切换，以及商店优先级拖拽排序弹窗的边界、对比度与分隔线表现。
- 默认后台同步频率调整为每 12 小时。

### 修复

- 修复下拉刷新切换底部标签后异常重播、多提交日期分组圆角边框错位的问题。
- 完善 GitHub 令牌额度刷新逻辑，并移除小米商店硬编码的 `oaId` 灰度桶参数以避免漏报新版。

### English summary

- Introduced the new Mineral Cobalt visual system with solid L0–L3 surface hierarchy, updated adaptive launcher icons, and a 3-tab bottom navigation bar (Repos / Stores / Discover, with Settings in the top-right app bar).
- Added a master toggle for Store Updates (enabled by default with the native OEM store on major OEM devices, disabled with the tab hidden on other devices) and multi-keyword AND search on the home screen.
- Unified top bar feathering, card/header spacing, bottom sheets, visual pickers, dark-mode badge/branch pairing, press feedback, download/cancel transitions, expanded card refresh ticker, and store priority drag-to-reorder sheet; changed the default background sync interval to every 12 hours.
- Fixed pull-to-refresh re-triggering across tab switches, multi-commit date group rounded borders, GitHub token rate-limit refresh edge cases, and removed the hardcoded Xiaomi `oaId` bucket pin.

## [0.9.0-beta.8] - 2026-12-06

### 新增

- 设置页「关于」新增「开源许可」独立页面，集中展示依赖的开源项目与致谢说明。

### 优化

- 将设置页「检查更新」与「更新日志」合并为统一的「版本与更新」入口及单浮层：本机版本号改为页底静态落款，支持单次请求（含 ETag 条件缓存）同时核对更新与加载本机日志，优化双测试版长版本号排版、冷启动单焦点加载、操作按钮图标及液态玻璃次要按钮样式。
- 后台同步与自动下载迁移至系统原生 JobScheduler，精简依赖并降低后台调度开销。

### 修复

- 修复顶栏渐进模糊在页面切换时的闪烁问题，并提升网络请求、并发状态与界面重组的稳定性。

### English summary

- Added a dedicated "Licenses" screen under Settings -> About listing open-source dependencies and credits.
- Merged "Check for updates" and "Changelog" into a unified "Version & updates" entry and bottom sheet: moved the installed version to a static Settings footer, combined update checks and local release notes into a single ETag-cached request, improved long dual-prerelease layouts, unified cold-start loading focus, added leading icons to sheet action buttons, and adapted secondary buttons for liquid glass.
- Migrated background sync and update downloads to native Android `JobScheduler` for a lighter footprint.
- Fixed top bar progressive blur flicker across navigation transitions and hardened networking, concurrency, and Compose stability.

## [0.9.0-beta.7] - 2026-12-06

### 优化

- 首页展开卡与详情页头部统一采用两行对齐版本对比与四字状态轻胶囊（「有新版本」「已是最新」「版本较新」「无法比较」），超长版本号展示更规整；详情页版本区支持整体长按一次复制两行版本信息。
- 重写长列表点击标题返回顶部动效，改为单段连续阻尼曲线，消除首页掉帧、详情页一闪而过与设置页两段顿挫。
- 添加页发现区复用统一的跨页签切换逻辑，并统一详情页跨页微移幅度，让全应用多页签切换体验一致。

### English summary

- Unified two-line aligned version comparisons and compact status pills across the Home expanded card and Detail header, improving readability for long version strings; added whole-block long-press copy for the Detail version summary.
- Replaced `LazyListState` scroll-to-top with a single continuous damped curve to eliminate frame drops on Home, overly abrupt jumps on Detail, and two-stage pauses on Settings.
- Shared the cross-tab pager jump controller with the Add screen's Discover section and aligned Detail tab shift distance for consistent multi-tab transitions across the app.

## [0.9.0-beta.6] - 2026-12-06

### 优化

- 详情页「发布」卡片更新说明折叠栏改为固定标题，移除标题区重复展开触发并修正标题与发布时间间距，同时统一全应用外链与访问 GitHub 图标。
- 优化本机应用更新页的交互与文案，为主要操作按钮补充图标并改善文字截断，同时将发现页榜单推荐扩充至前 20 项。
- 完善「清理缓存」范围：补充 WebView 网页图片、README、译文与 F-Droid 内存索引缓存的统计与清理。

### English summary

- Kept the Release notes accordion header fixed on expand, removed duplicate expand triggers from the release title row, tightened title-to-timestamp spacing, and unified external link / open-on-GitHub icons across the app.
- Polished Store Updates UI & copy, added leading icons with improved truncation to primary action buttons, and expanded Discover rankings to top 20.
- Expanded "Clear cache" to also cover WebView image caches, README & translation caches, and F-Droid in-memory index state.

## [0.9.0-beta.5] - 2026-12-06

### 优化

- 详情页「发布」与「提交」列表对齐 GitHub 原生布局风格，优化提交标题预览、版本信息层次与外部链接视觉提示。
- 添加页仓库预览复用详情页样式并统一骨架屏体验；「随机推荐」优先筛选近一年仍有维护的活跃仓库。
- 优化首页卡片状态指示器、关于页「更新日志」浮层状态显示、顶栏边缘羽化、顶部反馈胶囊与自身更新流程。
- 润色全应用中英文文案、英文单复数与翻译表述；升级构建工具链至 Gradle 9.9.3 与 Kotlin 2.5.0。

### 修复

- 优化自定义 AI 翻译引擎、译文缓存与翻译设置浮层交互，修复边界错误与密钥存储异常。
- 修复 README WebView 垂直滚动冲突、图片加载闪烁及渲染叠加层问题。
- 改进三星应用商店 XML 解析逻辑并同步多家本机应用商店的上游协议变化，提升检查与下载稳定性。

### English summary

- Aligned the Detail screen's Releases and Commits lists with GitHub's native layout, improving commit title previews, version hierarchy, and external link cues.
- Unified Add screen repository previews with DetailScreen and skeleton loading states, and refined random discovery picks to favor repos maintained within the past year.
- Polished home card status indicators, the Settings changelog sheet, top-edge feathering, feedback toasts, self-updater UX, and English/Chinese copy & plurals; upgraded toolchain to Gradle 9.9.3 and Kotlin 2.5.0.
- Hardened the BYOK AI translation engine, cache, key storage, and settings sheet UX.
- Fixed README WebView vertical scroll conflicts, image flashing, and overlay rendering issues.
- Hardened Samsung App Store XML parsing and aligned local app store adapters with upstream protocol updates for more reliable checks and downloads.

## [0.9.0-beta.4] - 2026-12-03

### 新增

- 仓库详情页新增「README」页签：支持原生渲染 GitHub README（含图片、表格、代码块与深浅色适配）、页内多语言 README 切换、文档内 Release/下载链接直达应用内下载，以及本地缓存与弱网兜底。
- 新增自定义 AI 翻译服务（BYOK）：支持在设置页配置 OpenAI 兼容接口（内置 DeepSeek、通义千问、智谱 GLM 及自定义端点），API Key 端侧加密存储且不随备份导出；支持仓库简介、更新日志与 README 一键翻译（含进度显示、随时中止与译文缓存）。
- 自身更新支持手动检测测试版（后台自动检查与自动下载保持仅检测正式版）：手动命中测试版时浮层标题标示「发现测试版」并附温和提示。
- 设置页「关于」新增「更新日志」入口，在线拉取并展示当前安装版本的 GitHub Release 说明（含进程内缓存、空态与失败重试）。

### 优化

- 优化详情页与本机应用更新页签样式，以及添加页热门榜单交互细节。

### English summary

- Added a README tab on the repository detail screen with styled GitHub README rendering, in-page multi-language README switching, in-app handling for release/download links, and local caching with stale fallback.
- Added BYOK AI translation in Settings (OpenAI-compatible providers including DeepSeek, Qwen, Zhipu GLM, and custom endpoints) with on-device encrypted key storage and one-tap translation for repo descriptions, release notes, and READMEs.
- Manual self-update checks now include GitHub pre-releases with a clear "Pre-release available" title and gentle notice, while background auto-check and auto-download remain stable-only.
- Added a "Changelog" entry under Settings → About to view the current version's GitHub Release notes online with in-memory caching, empty/error states, and retry support.

## [0.9.0-beta.3] - 2026-12-03

### 新增

- 添加页空态新增 GitHub 热门榜单与随机推荐：支持「Android / 飙升 / 新秀」三个带图标页签及左右跟手滑动切换，支持分类内「换一批」随机抽样（自动过滤已订阅项目并优先避开榜单前 3 名），点击卡片复用原有预览与本机应用匹配流程；内置 30 分钟内存与磁盘缓存，支持弱网/限流降级兜底。
- 设置页「清理缓存」拆分为「已下载的安装包」与「其他缓存（榜单推荐、商店索引与临时文件）」，清理时同步清空进程内榜单内存缓存。

### 优化

- 统一详情页与添加页骨架屏呼吸动效与首屏铺满布局，复用真实标题行消除加载前后的位置跳跃与空白闪烁。
- 优化榜单排名徽章样式与左对齐排布，并为软件更新页签补充统一风格图标。
- 平滑本机应用更新卡片按钮与下载进度状态过渡，优化商店浮层文案并清理废弃字符串资源。
- 升级 UI 库 `miuix` 至 `0.9.5-rc04`。

### English summary

- Added GitHub trending lists and random picks to the Add Repository empty state with an icon-equipped 3-tab swipeable pager (`Android / Rising / New`), local-pool shuffle (excluding subscribed repos and top-3 duplicates), 30-minute memory/disk caching with stale-cache fallback, and shared preview/app-matching flow.
- Split Settings cache cleanup into "Downloaded packages" and "Other cache" (discover recommendations, store index, and temp files), also clearing in-memory discover cache on cleanup.
- Unified skeleton loading pulse and full-viewport layout across Detail and Add screens with zero-shift section headers and smoother transitions.
- Polished ranking badges with consistent left alignment, added matching icons to Store Update tabs, smoothed store update card button/progress transitions, and upgraded `miuix` to `0.9.5-rc04`.

## [0.9.0-beta.2] - 2026-12-02

### 优化

- 重构本机应用更新设置页：统一设置行与语义图标徽章，区分设备品牌与第三方/开源应用商店分组，精简来源优先级文案，优化数据说明与已排除应用浮层。
- 精简本机应用更新 App 浮层：移除冗余调试卡片与重复入口，多来源切换支持行内图钉快捷固定来源，底部次级操作整合为自动折行链接栏，删除安装包按钮改为平滑收起过渡。
- 优化已安装页签筛选胶囊的状态色与触感反馈，修复结果未变化时切换引起的列表闪烁，并简化批量筛选的切换动效。
- 详情页恢复简洁的「提交 / 发布」页签切换过渡，移除易误触的自定义横滑手势。

### 修复

- 对齐小米应用商店协议参数、请求头与完整签名白名单，提升下载元数据获取兼容性。
- 修复使用第三方安装器装完应用后直接打开或返回桌面时安装包未自动清理的问题，同步支持仓库 `.apks` / `.xapk` / `.apkm` 安装后清理。

### English summary

- Redesigned the Store Update Settings screen with semantic icon chips, grouped OEM vs. third-party/open-source stores, concise source-priority copy, and refined info/exclusions sheets.
- Streamlined the app update bottom sheet with inline source pinning, a wrapping secondary link row, and smooth collapse animation when deleting downloaded APKs.
- Polished installed-app filter chips and list transitions to eliminate flicker when results are unchanged and remove overlapping ghost frames on bulk filter switches; restored clean tab transitions on the Detail screen.
- Aligned Xiaomi App Store protocol parameters, headers, and full signing key whitelist for better download compatibility.
- Fixed automatic post-install APK cleanup when using third-party installers (including `.apks`/`.xapk`/`.apkm` bundles in repository downloads).

## [0.9.0-beta.1] - 2026-12-02

### 新增

- 新增「本机应用更新」监控：支持 13 家主流应用商店（小米、华为、荣耀、OPPO、vivo、三星、酷安、应用宝、豌豆荚、TapTap、应用汇、F-Droid、IzzyOnDroid），支持签名兼容性校验、Split APK / `.apks` / `.xapk` / `.apkm` 安装、渠道优先级排序、跳过版本与排除应用。
- 本机应用更新页签支持整体左右滑动切换（与页签滑块 1:1 跟手并独立记忆滚动位置）；右上角 `...` 菜单按当前页签上下文收纳批量操作（全部更新、取消全部下载、全部忽略、全部取消忽略，均支持撤销）与本机应用更新设置。
- 已安装页签新增「全部 / 用户应用 / 系统应用 / 后台组件」筛选胶囊，应用详情浮层支持按设备品牌一键跳转本机系统应用商店对应页面（小米/华为/荣耀/OPPO/vivo/三星及通用 `market://` 回退）。
- 新增全局长按复制与触觉 + 顶栏胶囊反馈，覆盖包名、应用名、版本号、更新日志、仓库名与 Commit SHA 等高频信息。
- 未关联本机应用的仓库支持追踪不含 APK 资产的普通 Release 更新；详情页支持左右滑动切换「提交 / 发布」，并在首页与详情页展示当前分支信息。

### 优化

- 升级 Miuix 至 `0.9.5-rc03` 并接入长列表滚动指示条，统一顶栏标题与滚动渐显体验。
- 将「流量下载提醒」合并至主设置「更新与安装」组，同步覆盖本机应用更新与 GitHub Release 下载确认；本机应用更新设置页顶部直接复用实时状态入口卡片。
- 统一更新浮层日志软底卡片、优化详情骨架呼吸动效与分支浮层排序。

### 修复

- 修复商店网络瞬断重试、三星应用商店协议适配、批量安装队列与仓库装后自动关联过渡等边界问题。

### English summary

- Added installed app update tracking across 13 major app stores with signature verification, Split APK / bundle installation, custom source priority, version skipping, and per-app exclusions.
- Added horizontal swipe paging (`HorizontalPager`) for store update tabs, tab-aware overflow batch actions (update all, cancel downloads, ignore/unignore all with Undo), installed app type filters (All / User / System / Background), and direct jump to the device's OEM app store page.
- Added unified long-press copy with haptic and top-capsule feedback across package names, app names, versions, changelogs, repository names, and commit SHAs.
- Added Release tracking for repositories without APK assets, current branch display on Home and Detail screens, horizontal swipe tab switching on Detail screens, and promoted "Mobile data prompt" into main Settings for both store and GitHub downloads.
- Upgraded to Miuix `0.9.5-rc03` with scrollbar indicators, refined top-bar scroll reveal, and improved store retry/install queue reliability.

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
