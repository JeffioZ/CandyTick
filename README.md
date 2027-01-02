<div align="center">

<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/logo-light.svg">
    <img alt="CandyTick logo" src="docs/images/logo-light.svg" width="80" height="80">
  </picture>
  <br>
  CandyTick
</h1>

<p><strong>Subscribe to GitHub repositories on Android, check multi-store app updates, and inspect installed apps or external APKs.</strong></p>

<p>Subscribe to public repositories without an account, browse commits and READMEs by branch,<br>track app updates across stores, and inspect native libraries, components, and snapshot diffs.</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/JeffioZ/CandyTick?display_name=tag&amp;sort=semver&amp;style=flat&amp;color=2658D6"></a>
  <a href="https://github.com/JeffioZ/CandyTick/actions/workflows/ci.yml"><img alt="CI status" src="https://img.shields.io/github/actions/workflow/status/JeffioZ/CandyTick/ci.yml?branch=main&amp;style=flat&amp;logo=github&amp;label=CI"></a>
  <img alt="Android 10 or later" src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%2B%29-2658D6?style=flat&amp;logo=android&amp;logoColor=white">
  <a href="LICENSE"><img alt="GPL-3.0 license" src="https://img.shields.io/github/license/JeffioZ/CandyTick?style=flat&amp;color=3C6284"></a>
  <a href="https://github.com/JeffioZ/CandyTick/releases"><img alt="Total downloads" src="https://img.shields.io/github/downloads/JeffioZ/CandyTick/total?style=flat&amp;label=downloads&amp;color=0F9D7A"></a>
</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="Download the latest APK" src="https://img.shields.io/badge/Download-Latest%20APK-2658D6?style=flat&amp;logo=github&amp;logoColor=white"></a>
</p>

<p>
  <strong>English</strong> ·
  <a href="README.zh-CN.md">简体中文</a> ·
  <a href="README.zh-Hant.md">繁體中文</a> ·
  <a href="README.ja.md">日本語</a> ·
  <a href="README.ko.md">한국어</a>
</p>

</div>

> **System requirements:** Android 10 (API 29) or later. Universal ARM APK compatible with most Android phones and tablets.  
> **About this project:** CandyTick is a personal project built with AI to scratch a niche personal itch — combining GitHub repository tracking, multi-store app updates, and APK inspection in one lightweight app. It is maintained at the author's own pace; feedback, issues, and forks are welcome.

## Screenshots

<p align="center"><sub>All four top-level tabs — Repos, Stores, Inspect, and Settings — with light/dark themes and optional Android 13+ liquid glass (automatically adapts to your GitHub color scheme).</sub></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/showcase-en-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/showcase-en-light.png">
    <img alt="CandyTick overview showing Repos, Stores, Inspect, and Settings" src="docs/images/showcase-en-light.png" width="100%">
  </picture>
</p>

<details>
<summary>View individual light &amp; dark screenshots (8)</summary>

<p align="center"><sub><strong>Light mode</strong> · Repos / Stores / Inspect / Settings</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Repos tab in light mode showing subscribed GitHub repositories and activity levels" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Stores tab in light mode showing Updates, Installed, and Ignored tabs" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Inspect tab in light mode listing installed apps with ABI, version, and target SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="Settings tab in light mode showing appearance, core services, and sync options" width="23%"></a>
</p>

<p align="center"><sub><strong>Dark mode</strong> · Repos / Stores / Inspect / Settings</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/5.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Repos tab in dark mode showing subscribed GitHub repositories and activity levels" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/6.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Stores tab in dark mode showing Updates, Installed, and Ignored tabs" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/7.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" alt="Inspect tab in dark mode listing installed apps with ABI, version, and target SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/8.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" alt="Settings tab in dark mode showing appearance, core services, and sync options" width="23%"></a>
</p>

</details>

## At a Glance

| Capability | Details |
| --- | --- |
| **Subscribe** | Paste a link, type a repository name, search by keyword, discover open-source repositories from installed apps, or browse trending & random picks — no GitHub account needed. |
| **Browse&nbsp;activity** | Read repository READMEs (with sub-document & anchor navigation), commits by branch, and release notes where `#123` links straight to the issue; supports text selection, one-tap code copy, fullscreen image viewing & saving, and optional AI page translation plus cross-version release digests (with optional APK scan cross-checking) using your own API key. |
| **Update&nbsp;apps** | Check updates from GitHub Releases (with per-repo pre-release / rolling-release tracking, preview downloads, and optional GitHub acceleration) or 15 app stores (8 OEM including optional Xiaomi gray-release probing, 5 community stores, and F-Droid / IzzyOnDroid) with version comparison and signature checks, plus local pre-install APK checks of sensitive permissions, third-party SDKs, size, ABI, and 16KB page alignment (diffs on updates, static overview on first install). Supports per-store coverage checks & manual downloads, custom source priority, app filtering and ignore lists, background download keep-alive, APK / split-bundle installs, and self-updates. |
| **Inspect&nbsp;apps** | Inspect native libraries (ELF details & ABI), Android components, DEX, permissions, metadata, static libraries, signatures, and app features for installed apps and external APKs. Includes cloud SDK identification rules and app snapshots to diff version, SDK, size, and component changes, with diff reports and JSON snapshot backup/restore. |
| **Notifications** | Background sync notifies you when new packages land and flags new releases or commits in-app, with an option to pause auto-sync on mobile data. |
| **Organize** | Pin favorites, filter by Updatable / Unread, multi-keyword search across names, notes, packages, and descriptions, sort five ways, mark all read, and undo accidental deletions. |
| **Backup** | Save subscriptions to a local JSON file, copy to clipboard, or share; imports support CandyTick and Obtainium JSON backups as well as pasted GitHub link lists with automatic deduplication. |
| **Appearance** | Light, dark, or system theme, Android 12+ dynamic color, Android 13+ liquid glass effect (optional), customizable tab order, switchable light / dark / system launcher icons, and 5 interface languages (English, Simplified/Traditional Chinese, Japanese, Korean). |

## Privacy & Network

- **Local storage & GitHub token:** CandyTick requires no account and stores your subscriptions locally on your phone. Anonymous GitHub API requests are limited to 60 per hour; adding a [GitHub token](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api) in Settings typically raises that limit to 5,000 per hour. Tokens are encrypted locally and excluded from backups and exports.
- **GitHub acceleration (optional):** Off by default. Supports community nodes, custom addresses, or node subscriptions with speed testing and automatic failover. Only public GitHub packages, cloud rule archives, and repository images route through selected nodes; tokens and API requests always stay direct, and downloaded packages are verified locally.
- **Store updates:** CandyTick reads your installed app list locally to match repositories and compare versions without collecting unrelated analytics. It sends the package names of checked apps to the online stores you enable, and some stores also receive details such as the installed version and phone model. For F-Droid and IzzyOnDroid, CandyTick downloads the catalog and compares versions on your phone. Packages are downloaded directly from the selected source without relay or hosting servers, left unmodified, and signature-verified locally before installation.
- **App analysis & cloud rules:** App inspection, feature detection, and snapshot diffing all run locally on your device without uploading your app list or snapshots. Public SDK identification rules are downloaded only when you check manually or enable auto-update rules.
- **Page translation & release digests:** Off by default. Only after you configure your own OpenAI-compatible API key in Settings and turn translation on or tap Summarize does CandyTick send text on the current page or selected release notes (plus local APK static diff facts if cross-check is enabled) to your chosen endpoint; results are cached locally. API keys are encrypted locally and excluded from backups and exports.

## Get Started

1. Download the APK from [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) and install it.
2. Tap the **+** button in the top bar on Home (or the add button on the empty screen), then paste a GitHub repository URL, enter a name (such as `JeffioZ/CandyTick`), search by keyword, or browse Discover.
3. Check the repository in the preview and tap **Add repository**.

Want updates for a specific app? Add its GitHub repository — CandyTick links apps with matching names and lets you know when a new version lands. To check updates across all your installed apps, switch to the **Stores** tab at the bottom (or enable it under **Settings → Store updates** if hidden). To inspect native libraries, components, or snapshot diffs, open the **Inspect** tab — or open any external APK with CandyTick from your file manager.

## More Documentation

- [Changelog](CHANGELOG.md) — every change per version, with an English summary
- [Product Specification](PRODUCT.md) — product positioning, navigation routes, and engineering constraints (Chinese)
- [Design System](DESIGN.md) — color tokens, typography, surface hierarchy, and motion baseline (Chinese)

## Build from Source

Release builds use JDK 21. See the [app build configuration](app/build.gradle.kts) for the required Android SDK platform. To try the latest changes on `main`, build a debug APK from the project root:

```sh
bash gradlew assembleDebug
```

In Windows PowerShell, run `.\gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Credits

CandyTick uses [Miuix](https://github.com/compose-miuix-ui/miuix) components and [Phosphor](https://phosphoricons.com) icons (full open-source license attributions are available in **Settings → About CandyTick**). [Obtainium](https://github.com/ImranR98/Obtainium) inspired how CandyTick compares versions and selects packages, [Trove](https://github.com/BeiChen-CN/Trove) served as a reference for parts of the app store update protocols, and [LibChecker](https://github.com/LibChecker/LibChecker) inspired the app component inspection and snapshot diff design (using [LibChecker-Rules](https://github.com/LibChecker/LibChecker-Rules) for cloud SDK identification); all code is written independently in CandyTick.

## License

[GPL-3.0](LICENSE)

CandyTick is an independent open-source project and is not affiliated with GitHub or any app store. All trademarks and app packages belong to their respective owners. Rights holders who need a source removed can open an issue.
