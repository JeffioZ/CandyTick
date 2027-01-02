<div align="center">

<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/logo-light.svg">
    <img alt="CandyTick 徽标" src="docs/images/logo-light.svg" width="80" height="80">
  </picture>
  <br>
  CandyTick
</h1>

<p><strong>在 Android 上订阅 GitHub 仓库、通过多家商店检查应用更新，并分析已安装应用与外部 APK。</strong></p>

<p>无需登录即可订阅公开仓库，按分支浏览提交记录与 README，<br>集中检查本机应用更新，并查看原生库、组件详情与快照变更。</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="最新版本" src="https://img.shields.io/github/v/release/JeffioZ/CandyTick?display_name=tag&amp;sort=semver&amp;style=flat&amp;color=2658D6"></a>
  <a href="https://github.com/JeffioZ/CandyTick/actions/workflows/ci.yml"><img alt="CI 状态" src="https://img.shields.io/github/actions/workflow/status/JeffioZ/CandyTick/ci.yml?branch=main&amp;style=flat&amp;logo=github&amp;label=CI"></a>
  <img alt="Android 10 及以上" src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%2B%29-2658D6?style=flat&amp;logo=android&amp;logoColor=white">
  <a href="LICENSE"><img alt="GPL-3.0 许可证" src="https://img.shields.io/github/license/JeffioZ/CandyTick?style=flat&amp;color=3C6284"></a>
  <a href="https://github.com/JeffioZ/CandyTick/releases"><img alt="累计下载" src="https://img.shields.io/github/downloads/JeffioZ/CandyTick/total?style=flat&amp;label=downloads&amp;color=0F9D7A"></a>
</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="下载最新版 APK" src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD-%E6%9C%80%E6%96%B0%E7%89%88%20APK-2658D6?style=flat&amp;logo=github&amp;logoColor=white"></a>
</p>

<p>
  <a href="README.md">English</a> ·
  <strong>简体中文</strong> ·
  <a href="README.zh-Hant.md">繁體中文</a> ·
  <a href="README.ja.md">日本語</a> ·
  <a href="README.ko.md">한국어</a>
</p>

</div>

> **系统要求：** Android 10（API 29）及以上，通用 ARM 安装包，适配大多数 Android 手机与平板。  
> **关于项目：** CandyTick 是作者借助 AI 开发的个人项目，用来满足自己的小众日常需求——把 GitHub 仓库追踪、多商店更新和应用分析合在一个轻量应用里。项目按自用节奏维护，欢迎试用、反馈或自行修改。

## 界面预览

<p align="center"><sub>包含订阅、商店、分析与设置四个主页面，支持浅色 / 深色主题与 Android 13+ 液态玻璃效果（预览图自动跟随当前页面深浅模式切换）。</sub></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/showcase-zh-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/showcase-zh-light.png">
    <img alt="CandyTick 订阅、商店、分析与设置四个一级页面预览" src="docs/images/showcase-zh-light.png" width="100%">
  </picture>
</p>

<details>
<summary>查看浅色 / 深色单屏全览（8 张）</summary>

<p align="center"><sub><strong>浅色模式</strong> · 订阅 / 商店 / 分析 / 设置</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png" alt="浅色模式下的订阅页，列出已订阅的 GitHub 仓库与活跃状态" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/2.png" alt="浅色模式下的商店更新页，展示可更新、已安装与已忽略分段" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/3.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/3.png" alt="浅色模式下的应用分析页，列出已安装应用的架构、版本与目标 SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/4.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/4.png" alt="浅色模式下的设置页，包含外观、核心服务与同步选项" width="23%"></a>
</p>

<p align="center"><sub><strong>深色模式</strong> · 订阅 / 商店 / 分析 / 设置</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/5.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/5.png" alt="深色模式下的订阅页，列出已订阅的 GitHub 仓库与活跃状态" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/6.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/6.png" alt="深色模式下的商店更新页，展示可更新、已安装与已忽略分段" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/7.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/7.png" alt="深色模式下的应用分析页，列出已安装应用的架构、版本与目标 SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/8.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/8.png" alt="深色模式下的设置页，包含外观、核心服务与同步选项" width="23%"></a>
</p>

</details>

## 功能一览

| 功能 | 说明 |
| --- | --- |
| **订&#8288;阅&#8288;仓&#8288;库** | 粘贴链接、输入仓库名、按关键词搜索、从本机已装应用发现开源仓库，或从热门发现与随机推荐添加，无需登录 GitHub 账号。 |
| **浏&#8288;览&#8288;动&#8288;态** | 阅读仓库 README（支持子文档与锚点跳转）、按分支查看提交记录与发布说明，`#123` 可直达 Issue；支持划词复制、代码块一键复制与图片全屏缩放保存，配置自有 AI 接口密钥后可翻译页面、生成跨版本更新速读，并对照待装 APK 的本地体检结果核对。 |
| **更&#8288;新&#8288;应&#8288;用** | 通过 GitHub 发布页或 15 家应用商店（8 家主流厂商、5 家综合社区及 F-Droid / IzzyOnDroid）检查更新，自动比对版本并校验签名；待装 APK 就绪后可在安装前于本机检查敏感权限、第三方 SDK、体积、架构与 16KB 页对齐（更新时对比变化，首装时展示概览）。支持按仓库开启预发布与滚动版本追踪、未订阅预览直下、可选 GitHub 加速、探测小米灰度更新、商店覆盖批量查询与手动下载、自定义源优先级、后台下载保活、APK / 分包安装及应用自身更新。 |
| **应&#8288;用&#8288;分&#8288;析** | 查看已安装应用及外部 APK 的原生库（ELF 与架构）、四大组件、DEX、权限、元数据、静态库、签名与应用特征；内置云端 SDK 识别规则库，支持保存快照以对比版本、SDK、体积与组件变化，支持导出差异报告与 JSON 快照备份。 |
| **更&#8288;新&#8288;提&#8288;醒** | 后台定期同步，发现新版安装包时及时通知，非安装包仓库也会在应用内标记新动态；可设为使用移动数据时暂停自动同步。 |
| **整&#8288;理&#8288;订&#8288;阅** | 置顶常看仓库、按「可更新 / 未读」快速筛选、多关键词搜索（仓库名 / 备注 / 包名 / 简介）、五种排序方式切换与一键全部已读，滑删后支持撤销。 |
| **备&#8288;份&#8288;迁&#8288;移** | 支持将订阅保存为本地 JSON 文件、复制到剪贴板或直接分享；导入支持 CandyTick 与 Obtainium 备份 JSON，也可直接粘贴 GitHub 链接列表批量导入，自动跳过已订阅仓库。 |
| **外&#8288;观&#8288;语&#8288;言** | 支持浅色 / 深色 / 跟随系统主题、Android 12+ 动态取色、Android 13+ 液态玻璃效果（可关闭）、自定义底栏与页签顺序、可切换浅/深/跟随系统桌面图标，以及简/繁/英/日/韩五种界面语言。 |

## 隐私与网络

- **本地存储与 GitHub 令牌：** CandyTick 无需注册，订阅保存在手机本地。匿名调用 GitHub API 时每小时最多发起 60 次请求；在设置中添加 [GitHub 令牌](https://docs.github.com/zh/rest/using-the-rest-api/rate-limits-for-the-rest-api) 后，限额通常可提高到每小时 5,000 次。令牌仅加密保存在本机，不参与备份与导出。
- **GitHub 加速（可选）：** 默认关闭。开启后支持社区节点、自定义地址或节点订阅，并可一键测速与自动切换；仅对 GitHub 安装包、云端规则库与仓库图片走所选加速节点，GitHub 令牌与 API 请求始终直连，所有安装包下载后仍在本机校验哈希与签名。
- **商店更新：** 仅在本地读取已安装应用列表，用于关联仓库与比对版本，不采集或上传无关统计数据。检查更新时会把待检查应用的包名发给你启用的在线商店，部分商店还会收到应用版本、手机型号等信息；使用 F-Droid 或 IzzyOnDroid 时，CandyTick 会下载应用目录并在本机比对版本。下载安装包时直接连接对应来源，不经过中转或托管服务器，也不修改安装包，安装前会在本地校验签名。
- **应用分析与云端规则：** 应用解析、特征检测与快照对比全部在本机完成，不上传应用列表或快照数据。仅在你手动检查或开启「自动更新规则」时下载公开的 SDK 识别规则库，用于说明组件与原生库来源。
- **页面翻译与跨版本速读：** 默认不主动发请求。只有在设置中填好自己的 OpenAI 兼容 API 密钥并手动开启翻译或点击「生成速读」后，CandyTick 才会将当前页面文本或所选版本的发布说明（开启体检核对时含本机静态体检摘要）发往你指定的接口服务商，结果仅缓存在本机。密钥仅加密保存在本机，不参与备份与导出。

## 快速上手

1. 从 [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) 下载 APK 并安装。
2. 点首页顶栏的 **+** 按钮（或首页空态中的添加按钮），粘贴 GitHub 仓库链接、输入仓库名（如 `JeffioZ/CandyTick`）、按关键词搜索，或浏览热门发现。
3. 确认预览中的仓库信息，点 **添加仓库**。

想跟进某个应用的更新，添加它的 GitHub 仓库即可，CandyTick 会自动关联同名应用并在有新版时提醒你。想集中检查全部已安装应用的更新，切到底部 **商店** 页即可（未显示时可在 **设置 → 商店更新** 中开启）。如果想查看应用的原生库、组件详情或记录快照变更，切到底部 **分析** 页即可，也可在文件管理器中通过「打开方式」直接分析外部 APK。

## 更多文档

- [更新日志](CHANGELOG.md) —— 每个版本的完整变更，附英文摘要
- [产品说明](PRODUCT.md) —— 产品定位、核心路由与工程约束
- [设计规范](DESIGN.md) —— 视觉色板、排版、表面层级与动效基线

## 从源码构建

发布构建使用 JDK 21，所需 Android SDK 平台见[应用构建配置](app/build.gradle.kts)。想体验主分支最新改动，可在项目根目录直接构建调试包：

```sh
bash gradlew assembleDebug
```

在 Windows PowerShell 中运行 `.\gradlew.bat assembleDebug`。调试包生成在 `app/build/outputs/apk/debug/app-debug.apk`。

## 致谢

CandyTick 的界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix) 和 [Phosphor 图标](https://phosphoricons.com)（完整开源协议清单可在应用内 **设置 → 关于 CandyTick** 查看）。版本比较和安装包选择参考了 [Obtainium](https://github.com/ImranR98/Obtainium)，部分应用商店的更新检查协议参考了 [Trove](https://github.com/BeiChen-CN/Trove)，应用组件解析与快照对比思路参考了 [LibChecker](https://github.com/LibChecker/LibChecker) 并使用 [LibChecker-Rules](https://github.com/LibChecker/LibChecker-Rules) 作为云端识别规则库，相关代码均由 CandyTick 独立实现。

## 许可证

[GPL-3.0](LICENSE)

CandyTick 是独立开源项目，与 GitHub 及各应用商店无关联，相关商标与安装包的版权归原权利方所有。权利方如需移除某个更新源，请提交 Issue 联系。
