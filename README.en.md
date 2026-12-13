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

<p><strong>Subscribe to GitHub repositories on Android, browse commits and releases, and find updates for your installed apps.</strong></p>

<p>Subscribe to public repositories without an account, browse commits by branch,<br>read READMEs and release notes, and get notified when a new version is published.</p>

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

<p><a href="README.md">简体中文</a></p>

</div>

> **System requirements:** Android 10 (API 29) or later. Universal ARM APK compatible with most Android phones and tablets.

## 🏠 Home

<p align="center"><sub>Home in light and dark modes — cards show each repository's activity status and recent updates while keeping your reading position steady across refreshes.</sub></p>

<p align="center">
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Home screen in light mode showing subscribed repositories and their activity levels" width="42%"></a>
  &ensp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="The same repository list in dark mode" width="42%"></a>
</p>

## ✨ At a Glance

| Capability | Details |
| --- | --- |
| 📬&nbsp;**Subscribe** | Paste a link, type a repository name, search by keyword, or browse trending & random picks — no GitHub account needed. |
| 📜&nbsp;**Browse&nbsp;activity** | Read repository READMEs (with sub-document & anchor navigation), commits by branch, and release notes where `#123` links straight to the issue; optional AI translation using your own API key. |
| 📲&nbsp;**Update&nbsp;apps** | Check updates from GitHub Releases or multiple app stores (OEM, community, and F-Droid / IzzyOnDroid) with version comparison and signature checks. Supports custom source priority, app filtering and ignore lists, APK / split-bundle installs, and self-updates. |
| 🔔&nbsp;**Notifications** | Background sync notifies you when new packages land and flags new releases or commits in-app, with an option to pause auto-sync on mobile data. |
| 📌&nbsp;**Organize** | Pin favorites, multi-keyword search across names, notes, packages, and descriptions, sort five ways, and undo accidental deletions. |
| 💾&nbsp;**Backup** | Save subscriptions to a local JSON file, copy to clipboard, or share; importing automatically skips duplicates. |
| 🎨&nbsp;**Appearance** | Light, dark, or system theme, Android 12+ dynamic color, Android 13+ liquid glass effect (optional), switchable light / dark / system launcher icons, and English / Chinese UI. |

## 🔒 Privacy & Network

- **Local storage & GitHub token:** CandyTick requires no account and stores your subscriptions locally on your phone. Anonymous GitHub API requests are limited to 60 per hour; adding a [GitHub token](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api) in Settings typically raises that limit to 5,000 per hour. Tokens are encrypted locally and excluded from backups and exports.
- **Installed app updates:** CandyTick reads your installed app list locally to match repositories and compare versions without collecting unrelated analytics. It sends the package names of checked apps to the online stores you enable, and some stores also receive details such as the installed version and phone model. For F-Droid and IzzyOnDroid, CandyTick downloads the catalog and compares versions on your phone. Packages are downloaded directly from the selected source without relay or hosting servers, left unmodified, and signature-verified locally before installation.
- **Page translation:** Off by default. Only after you configure your own OpenAI-compatible API key in Settings and turn translation on does CandyTick send text on the current page to your chosen endpoint. API keys are encrypted locally and excluded from backups and exports.

## 🚀 Get Started

1. Download the APK from [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) and install it.
2. Tap the **+** button in the top bar on Home (or the add button on the empty screen), then paste a GitHub repository URL, enter a name (such as `JeffioZ/CandyTick`), search by keyword, or browse Discover.
3. Check the repository in the preview and tap **Add repository**.

Want updates for a specific app? Add its GitHub repository — CandyTick links apps with matching names and lets you know when a new version lands. To check updates across all your installed apps, switch to the **Stores** tab at the bottom (or enable it under **Settings → Installed app updates** if hidden).

## 📚 More

- 📝 [Changelog](CHANGELOG.md) — every change per version, with an English summary

## 🔨 Build from source

Release builds use JDK 21. See the [app build configuration](app/build.gradle.kts) for the required Android SDK platform. To try the latest changes on `main`, build a debug APK from the project root:

```sh
bash gradlew assembleDebug
```

In Windows PowerShell, run `.\gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## 🤝 Credits

CandyTick uses [Miuix](https://github.com/compose-miuix-ui/miuix) components and [Phosphor](https://phosphoricons.com) icons (full open-source license attributions are available in **Settings → Licenses**). [Obtainium](https://github.com/ImranR98/Obtainium) inspired how CandyTick compares versions and selects packages, and [Trove](https://github.com/BeiChen-CN/Trove) served as a reference for parts of the app store update protocols; all code is written independently in CandyTick.

## 📄 License

[GPL-3.0](LICENSE)

CandyTick is an independent open-source project and is not affiliated with GitHub or any app store. All trademarks and app packages belong to their respective owners. Rights holders who need a source removed can open an issue.
