<div align="center">

# CandyTick

<p><strong>在 Android 上订阅 GitHub 仓库，跟进提交和版本发布，为已安装的应用查找更新。</strong></p>

<p>无需登录即可订阅公开仓库，按分支浏览提交记录，<br>阅读发布说明，并在新版本发布时收到提醒。</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="最新版本" src="https://img.shields.io/github/v/release/JeffioZ/CandyTick?display_name=tag&sort=semver&style=flat&color=2558D4"></a>
  <a href="https://github.com/JeffioZ/CandyTick/releases"><img alt="下载总量" src="https://img.shields.io/github/downloads/JeffioZ/CandyTick/total?style=flat&label=downloads&color=1D47B0"></a>
  <img alt="Android 10 及以上" src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%2B%29-2558D4?style=flat&logo=android&logoColor=white">
  <a href="LICENSE"><img alt="GPL-3.0 许可证" src="https://img.shields.io/github/license/JeffioZ/CandyTick?style=flat&color=3C6284"></a>
  <a href="https://github.com/JeffioZ/CandyTick/stargazers"><img alt="星标" src="https://img.shields.io/github/stars/JeffioZ/CandyTick?style=flat&color=806119"></a>
</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="下载最新版 APK" src="https://img.shields.io/badge/下载-最新版%20APK-2558D4?style=for-the-badge&logo=github&logoColor=white"></a>
</p>

<p><a href="README.en.md">English</a></p>

</div>

> **系统要求：** Android 10（API 29）及以上。轻量通用 ARM 安装包，兼容绝大多数 Android 手机与平板。

## 🏠 首页

<p align="center"><sub>订阅的仓库以卡片呈现，刷新与阅读时保持当前位置不跳屏。<br>
支持按最近活动、可用更新、活跃程度等五种方式排序，均可反向排列。</sub></p>

<p align="center">
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/1.png" alt="浅色模式下的首页，列出订阅的仓库及其活跃程度" width="42%"></a>
  &ensp;
  <a href="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/zh-CN/images/phoneScreenshots/2.png" alt="深色模式下的同一份仓库列表" width="42%"></a>
</p>

## ✨ 功能一览

<table>
  <thead>
    <tr>
      <th width="130" align="left">功能</th>
      <th align="left">说明</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>📬&nbsp;<b>订阅仓库</b></td>
      <td>粘贴链接、输入仓库名、按关键词搜索，或通过热门发现与随机推荐添加，无需登录 GitHub 账号。</td>
    </tr>
    <tr>
      <td>📜&nbsp;<b>浏览动态</b></td>
      <td>阅读仓库 README（支持子文档与锚点跳转）、按分支查看提交记录与 Markdown 发布说明，<code>#123</code> 可直达 Issue；配置自有 AI 密钥后支持一键翻译。</td>
    </tr>
    <tr>
      <td>📲&nbsp;<b>更新应用</b></td>
      <td>支持关联 GitHub 仓库，也可通过主流厂商、综合社区及 F-Droid / IzzyOnDroid 等多家应用商店检查更新，自动对比版本并校验签名。可调整渠道优先级、筛选排序已安装应用、管理忽略列表，兼容 APK 与分包归档安装；应用自身同样支持一键检查更新。</td>
    </tr>
    <tr>
      <td>🔔&nbsp;<b>更新提醒</b></td>
      <td>后台定期同步，发现新版安装包时及时通知，非安装包仓库也会在应用内标记新动态；可设为使用移动数据时暂停自动同步。</td>
    </tr>
    <tr>
      <td>📌&nbsp;<b>整理订阅</b></td>
      <td>置顶常看仓库、多关键词搜索（仓库名 / 备注 / 包名 / 简介）、五种排序方式切换，滑删后支持撤销。</td>
    </tr>
    <tr>
      <td>💾&nbsp;<b>备份迁移</b></td>
      <td>支持将订阅保存为本地 JSON 文件、复制到剪贴板或直接分享；导入时自动跳过已订阅仓库。</td>
    </tr>
    <tr>
      <td>🎨&nbsp;<b>外观语言</b></td>
      <td>支持浅色 / 深色 / 跟随系统主题、Android 12+ 动态取色、浅色 / 深色 / 跟随系统桌面图标与中英文切换。</td>
    </tr>
  </tbody>
</table>

## 🔒 隐私与网络

CandyTick 无需注册，订阅保存在手机本地。匿名调用 GitHub API 时，每小时最多可发起 60 次请求；在设置中添加 [GitHub 令牌](https://docs.github.com/zh/rest/using-the-rest-api/rate-limits-for-the-rest-api) 后，限额通常可提高到每小时 5,000 次（令牌仅加密保存在本机，不参与备份与导出）。

检查本机应用更新时，CandyTick 仅在本地读取已安装应用列表用于关联仓库与比对版本（不采集或上传无关统计数据），并把待检查应用的包名发给你启用的在线商店；部分商店还会收到应用版本、手机型号等信息。使用 F-Droid 或 IzzyOnDroid 时，CandyTick 会下载应用目录，在手机上比对版本。

翻译功能默认关闭。只有当你在设置中填好自己的 OpenAI 兼容 API 密钥并手动开启翻译时，CandyTick 才会把当前页面待翻译的文本发往你指定的接口服务商（密钥仅通过 AndroidKeyStore 加密保存在本机，不参与备份与导出）。

## 🚀 快速上手

1. 从 [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) 下载 APK 并安装。
2. 切到底部 **发现** 页（或点首页空态中的添加按钮），粘贴 GitHub 仓库链接（如 `JeffioZ/CandyTick`），或输入仓库名、按关键词搜索。
3. 确认预览中的仓库信息，点 **添加仓库**。

想跟进某个应用的更新？添加它的 GitHub 仓库，CandyTick 会自动关联同名应用，有新版时提醒你。想集中检查手机上全部已装应用的更新，直接切到底部 **商店** 页（或在 **设置 → 本机应用更新** 中开启）。

## 📚 更多

- 📝 [更新日志](CHANGELOG.md) — 每个版本的全部变化，附英文摘要

## 🔨 从源码构建

发布构建使用 JDK 21，所需 Android SDK 平台见[应用构建配置](app/build.gradle.kts)。想体验主分支最新改动，可在项目根目录直接构建调试包：

```sh
bash gradlew assembleDebug
```

在 Windows PowerShell 中运行 `.\gradlew.bat assembleDebug`。调试包生成在 `app/build/outputs/apk/debug/app-debug.apk`。

## 🤝 致谢

CandyTick 的界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix) 和 [Phosphor 图标](https://phosphoricons.com)。版本比较和安装包选择参考了 [Obtainium](https://github.com/ImranR98/Obtainium)，部分应用商店更新检查协议参考了 [Trove](https://github.com/BeiChen-CN/Trove)。

## 📄 许可证

[GPL-3.0](LICENSE)
