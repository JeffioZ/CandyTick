<div align="center">

# CandyTick

<p><strong>Subscribe to GitHub repositories on Android, browse commits and releases, and find updates for your installed apps.</strong></p>

<p>Subscribe to public repositories without an account, browse commits by branch,<br>read release notes, and get notified when a new version is published.</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/JeffioZ/CandyTick?display_name=tag&sort=semver&style=flat&color=2558D4"></a>
  <a href="https://github.com/JeffioZ/CandyTick/releases"><img alt="Total downloads" src="https://img.shields.io/github/downloads/JeffioZ/CandyTick/total?style=flat&label=downloads&color=1D47B0"></a>
  <img alt="Android 10 or later" src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%2B%29-2558D4?style=flat&logo=android&logoColor=white">
  <a href="LICENSE"><img alt="GPL-3.0 license" src="https://img.shields.io/github/license/JeffioZ/CandyTick?style=flat&color=3C6284"></a>
  <a href="https://github.com/JeffioZ/CandyTick/stargazers"><img alt="Stars" src="https://img.shields.io/github/stars/JeffioZ/CandyTick?style=flat&color=806119"></a>
</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="Download the latest APK" src="https://img.shields.io/badge/Download-Latest%20APK-2558D4?style=for-the-badge&logo=github&logoColor=white"></a>
</p>

<p><a href="README.md">简体中文</a></p>

</div>

> **System requirements:** Android 10 (API 29) or later. Lightweight universal ARM APK compatible with most Android phones and tablets.

## 🏠 Home

<p align="center"><sub>Subscribed repositories appear as cards that keep your reading position steady across refreshes.<br>
Sort five ways — recent activity, available updates, activity level, and more — each reversible.</sub></p>

<p align="center">
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Home screen in light mode showing subscribed repositories and their activity levels" width="42%"></a>
  &ensp;
  <a href="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="The same repository list in dark mode" width="42%"></a>
</p>

## ✨ At a Glance

<table>
  <thead>
    <tr>
      <th width="150" align="left">Capability</th>
      <th align="left">Details</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>📬&nbsp;<b>Subscribe</b></td>
      <td>Paste a link, type a repository name, search by keyword, or browse trending &amp; random picks — no GitHub account needed.</td>
    </tr>
    <tr>
      <td>📜&nbsp;<b>Browse activity</b></td>
      <td>Read repository READMEs (with sub-document &amp; anchor navigation), commits by branch, and Markdown release notes where <code>#123</code> links straight to the issue; optional AI translation using your own API key.</td>
    </tr>
    <tr>
      <td>📲&nbsp;<b>Update apps</b></td>
      <td>Track updates via GitHub releases or multiple app stores (OEM, community, and F-Droid / IzzyOnDroid) with version comparison, signature verification, source priority ordering, installed-app filtering/sorting and ignore lists, APK &amp; split-bundle installs, and built-in self-updates.</td>
    </tr>
    <tr>
      <td>🔔&nbsp;<b>Notifications</b></td>
      <td>Background sync notifies you when new packages land and flags new releases or commits in-app, with an option to pause auto-sync on mobile data.</td>
    </tr>
    <tr>
      <td>📌&nbsp;<b>Organize</b></td>
      <td>Pin favorites, multi-keyword search across names, notes, packages, and descriptions, sort five ways, and undo accidental deletions.</td>
    </tr>
    <tr>
      <td>💾&nbsp;<b>Backup</b></td>
      <td>Save subscriptions to a local JSON file, copy to clipboard, or share; importing automatically skips duplicates.</td>
    </tr>
    <tr>
      <td>🎨&nbsp;<b>Appearance</b></td>
      <td>Light, dark, or system theme, Android 12+ dynamic color, switchable light / dark / system launcher icon, and English / Chinese support.</td>
    </tr>
  </tbody>
</table>

## 🔒 Privacy & Network

CandyTick requires no account and stores your subscriptions locally on your phone. The GitHub API allows up to 60 anonymous requests per hour; adding a [GitHub token](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api) in Settings typically raises that limit to 5,000 per hour (tokens are encrypted locally and excluded from backups and exports).

When checking for app updates, CandyTick reads your installed app list locally to match repositories and compare versions (without collecting unrelated analytics) and sends the package names of the apps it checks to the online stores you enable; some stores also receive details such as the installed app version and your phone model. For F-Droid and IzzyOnDroid, CandyTick downloads the app catalog and compares versions on your phone.

Translation is off by default. Only after you configure your own OpenAI-compatible API key in Settings and turn translation on does CandyTick send text on the current page to your chosen endpoint (API keys are encrypted locally via AndroidKeyStore and excluded from backups and exports).

## 🚀 Get Started

1. Download the APK from [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) and install it.
2. Switch to the **Discover** tab at the bottom (or tap the add button on the empty home screen), then paste a GitHub repository URL (such as `JeffioZ/CandyTick`), enter a name, or search by keyword.
3. Check the repository in the preview and tap **Add repository**.

Want updates for a specific app? Add its GitHub repository — CandyTick links apps with matching names and lets you know when a new version lands. To check updates across all your installed apps, switch to the **Stores** tab at the bottom (or enable it under **Settings → Installed app updates**).

## 📚 More

- 📝 [Changelog](CHANGELOG.md) — every change per version, with an English summary

## 🔨 Build from source

Release builds use JDK 21. See the [app build configuration](app/build.gradle.kts) for the required Android SDK platform. To try the latest changes on `main`, build a debug APK from the project root:

```sh
bash gradlew assembleDebug
```

In Windows PowerShell, run `.\gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## 🤝 Credits

CandyTick uses [Miuix](https://github.com/compose-miuix-ui/miuix) components and [Phosphor](https://phosphoricons.com) icons. [Obtainium](https://github.com/ImranR98/Obtainium) inspired how CandyTick compares versions and selects packages, and [Trove](https://github.com/BeiChen-CN/Trove) served as a reference for parts of the app store update protocols.

## 📄 License

[GPL-3.0](LICENSE)
