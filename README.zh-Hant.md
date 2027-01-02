<div align="center">

<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/logo-light.svg">
    <img alt="CandyTick 標誌" src="docs/images/logo-light.svg" width="80" height="80">
  </picture>
  <br>
  CandyTick
</h1>

<p><strong>在 Android 上訂閱 GitHub 儲存庫、透過多家商店檢查應用程式更新，並分析已安裝應用程式與外部 APK。</strong></p>

<p>免登入即可訂閱公開儲存庫，依分支瀏覽提交紀錄與 README，<br>集中檢查本機應用程式更新，並檢視原生函式庫、元件詳情與快照變更。</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="最新版本" src="https://img.shields.io/github/v/release/JeffioZ/CandyTick?display_name=tag&amp;sort=semver&amp;style=flat&amp;color=2658D6"></a>
  <a href="https://github.com/JeffioZ/CandyTick/actions/workflows/ci.yml"><img alt="CI 狀態" src="https://img.shields.io/github/actions/workflow/status/JeffioZ/CandyTick/ci.yml?branch=main&amp;style=flat&amp;logo=github&amp;label=CI"></a>
  <img alt="Android 10 以上" src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%2B%29-2658D6?style=flat&amp;logo=android&amp;logoColor=white">
  <a href="LICENSE"><img alt="GPL-3.0 授權條款" src="https://img.shields.io/github/license/JeffioZ/CandyTick?style=flat&amp;color=3C6284"></a>
  <a href="https://github.com/JeffioZ/CandyTick/releases"><img alt="累計下載" src="https://img.shields.io/github/downloads/JeffioZ/CandyTick/total?style=flat&amp;label=downloads&amp;color=0F9D7A"></a>
</p>

<p>
  <a href="https://github.com/JeffioZ/CandyTick/releases/latest"><img alt="下載最新版 APK" src="https://img.shields.io/badge/%E4%B8%8B%E8%BC%89-%E6%9C%80%E6%96%B0%E7%89%88%20APK-2658D6?style=flat&amp;logo=github&amp;logoColor=white"></a>
</p>

<p>
  <a href="README.md">English</a> ·
  <a href="README.zh-CN.md">简体中文</a> ·
  <strong>繁體中文</strong> ·
  <a href="README.ja.md">日本語</a> ·
  <a href="README.ko.md">한국어</a>
</p>

</div>

> **系統需求：** Android 10（API 29）以上，通用 ARM 安裝檔，相容多數 Android 手機與平板。  
> **關於專案：** CandyTick 是作者借助 AI 開發的個人專案，用來滿足自己的小眾日常需求——將 GitHub 儲存庫追蹤、多商店更新與應用程式分析整合在同一個輕量應用程式中。專案依自用節奏維護，歡迎試用、回報問題或自行修改。

## 介面預覽

<p align="center"><sub>包含訂閱、商店、分析與設定四個主頁面，支援淺色 / 深色主題與 Android 13+ 液態玻璃效果（預覽圖自動跟隨目前頁面深淺模式切換）。</sub></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/showcase-zh-hant-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/images/showcase-zh-hant-light.png">
    <img alt="CandyTick 訂閱、商店、分析與設定四個主頁面預覽" src="docs/images/showcase-zh-hant-light.png" width="100%">
  </picture>
</p>

<details>
<summary>檢視淺色 / 深色單頁截圖（8 張）</summary>

<p align="center"><sub><strong>淺色模式</strong> · 訂閱 / 商店 / 分析 / 設定</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/1.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/1.png" alt="淺色模式下的訂閱頁，顯示已訂閱的 GitHub 儲存庫與活躍狀態" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/2.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/2.png" alt="淺色模式下的商店更新頁，顯示可更新、已安裝與已忽略分頁" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/3.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/3.png" alt="淺色模式下的應用程式分析頁，列出已安裝應用程式的架構、版本與目標 SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/4.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/4.png" alt="淺色模式下的設定頁，包含外觀、核心服務與同步選項" width="23%"></a>
</p>

<p align="center"><sub><strong>深色模式</strong> · 訂閱 / 商店 / 分析 / 設定</sub></p>
<p align="center">
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/5.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/5.png" alt="深色模式下的訂閱頁，顯示已訂閱的 GitHub 儲存庫與活躍狀態" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/6.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/6.png" alt="深色模式下的商店更新頁，顯示可更新、已安裝與已忽略分頁" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/7.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/7.png" alt="深色模式下的應用程式分析頁，列出已安裝應用程式的架構、版本與目標 SDK" width="23%"></a>
  &nbsp;
  <a href="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/8.png"><img src="docs/fastlane/metadata/android/zh-Hant/images/phoneScreenshots/8.png" alt="深色模式下的設定頁，包含外觀、核心服務與同步選項" width="23%"></a>
</p>

</details>

## 功能一覽

| 功能 | 說明 |
| --- | --- |
| **訂&#8288;閱&#8288;儲&#8288;存&#8288;庫** | 貼上連結、輸入儲存庫名稱、依關鍵字搜尋、從本機已安裝應用程式發現開源儲存庫，或從熱門探索與隨機推薦加入，無需登入 GitHub 帳號。 |
| **瀏&#8288;覽&#8288;動&#8288;態** | 閱讀儲存庫 README（支援子文件與錨點跳轉）、依分支檢視提交紀錄與發行說明，`#123` 可直達 Issue；支援選取複製、程式碼區塊一鍵複製與圖片全螢幕縮放儲存，設定自有 AI API 金鑰後可翻譯頁面、產生跨版本更新速讀，並對照待裝 APK 的本機檢查結果核對。 |
| **更&#8288;新&#8288;應&#8288;用** | 透過 GitHub 發行頁或 15 家應用程式商店（8 家主流廠商、5 家綜合社群及 F-Droid / IzzyOnDroid）檢查更新，自動比對版本並驗證簽章；待裝 APK 就緒後可在安裝前於本機檢查敏感權限、第三方 SDK、大小、架構與 16KB 頁對齊（更新時比對變化，首裝時顯示概覽）。支援依儲存庫開啟預發行與滾動版本追蹤、未訂閱預覽直接下載、選用 GitHub 加速、偵測小米灰度更新、商店覆蓋批次查詢與手動下載、自訂來源優先順序、背景下載保活、APK / 分割封裝安裝及應用程式自身更新。 |
| **應&#8288;用&#8288;分&#8288;析** | 檢視已安裝應用程式及外部 APK 的原生函式庫（ELF 與架構）、四大元件、DEX、權限、中繼資料、靜態函式庫、簽章與應用程式特徵；內建雲端 SDK 識別規則庫，支援儲存快照以比對版本、SDK、體積與元件變化，支援匯出差異報告與 JSON 快照備份。 |
| **更&#8288;新&#8288;提&#8288;醒** | 背景定期同步，發現新版安裝檔時即時通知，非安裝檔儲存庫也會在應用程式內標記新動態；可設定使用行動數據時暫停自動同步。 |
| **整&#8288;理&#8288;訂&#8288;閱** | 釘選常看儲存庫、依「可更新 / 未讀」快速篩選、多關鍵字搜尋（儲存庫名稱 / 備註 / 套件名稱 / 簡介）、五種排序方式切換與一鍵全部已讀，滑動刪除後支援復原。 |
| **備&#8288;份&#8288;移&#8288;轉** | 支援將訂閱儲存為本機 JSON 檔案、複製到剪貼簿或直接分享；匯入支援 CandyTick 與 Obtainium 備份 JSON，也可直接貼上 GitHub 連結清單批次匯入，自動略過已訂閱儲存庫。 |
| **外&#8288;觀&#8288;語&#8288;言** | 支援淺色 / 深色 / 跟隨系統主題、Android 12+ 動態取色、Android 13+ 液態玻璃效果（可關閉）、自訂底欄與分頁順序、可切換淺/深/跟隨系統桌面圖示，以及簡/繁/英/日/韓五種介面語言。 |

## 隱私與網路

- **本機儲存與 GitHub 權杖：** CandyTick 無需註冊，訂閱資料儲存在手機本機。匿名呼叫 GitHub API 每小時最多 60 次請求；在設定中加入 [GitHub 權杖](https://docs.github.com/zh/rest/using-the-rest-api/rate-limits-for-the-rest-api) 後，限額通常可提升至每小時 5,000 次。權杖僅加密儲存在本機，不參與備份與匯出。
- **GitHub 加速（選用）：** 預設關閉。開啟後支援社群節點、自訂位址或節點訂閱，並可一鍵測速與自動切換；僅對 GitHub 安裝檔、雲端規則庫與儲存庫圖片走所選加速節點，GitHub 權杖與 API 請求始終直連，所有安裝檔下載後仍在本機驗證雜湊與簽章。
- **商店更新：** 僅在本機讀取已安裝應用程式清單，用於關聯儲存庫與比對版本，不蒐集或上傳無關統計資料。檢查更新時會將待檢查應用程式的套件名稱傳送給你啟用的線上商店，部分商店還會收到應用程式版本、手機型號等資訊；使用 F-Droid 或 IzzyOnDroid 時，CandyTick 會下載應用程式目錄並在本機比對版本。下載安裝檔時直接連線對應來源，不經過中轉或託管伺服器，也不修改安裝檔，安裝前會在本機驗證簽章。
- **應用分析與雲端規則：** 應用程式解析、特徵偵測與快照比對全部在本機完成，不上傳應用程式清單或快照資料。僅在你手動檢查或開啟「自動更新規則」時下載公開的 SDK 識別規則庫，用於說明元件與原生函式庫來源。
- **頁面翻譯與跨版本速讀：** 預設不主動傳送請求。只有在設定中填好自己的 OpenAI 相容 API 金鑰並手動開啟翻譯或點擊「產生速讀」後，CandyTick 才會將目前頁面文字或所選版本的發行說明（開啟檢查核對時含本機靜態檢查摘要）傳送至你指定的 API 服務商，結果僅快取於本機。金鑰僅加密儲存在本機，不參與備份與匯出。

## 快速上手

1. 從 [Releases](https://github.com/JeffioZ/CandyTick/releases/latest) 下載 APK 並安裝。
2. 點擊首頁頂欄的 **+** 按鈕（或首頁空狀態中的新增按鈕），貼上 GitHub 儲存庫連結、輸入儲存庫名稱（如 `JeffioZ/CandyTick`）、依關鍵字搜尋，或瀏覽熱門探索。
3. 確認預覽中的儲存庫資訊，點擊 **新增儲存庫**。

想追蹤某個應用程式的更新，加入它的 GitHub 儲存庫即可，CandyTick 會自動關聯同名應用程式並在有新版時提醒你。想集中檢查全部已安裝應用程式的更新，切換至底部 **商店** 分頁即可（未顯示時可在 **設定 → 商店更新** 中開啟）。如果想檢視應用程式的原生函式庫、元件詳情或記錄快照變更，切換至底部 **分析** 分頁即可，也可在檔案管理員中透過「開啟方式」直接分析外部 APK。

## 更多文件

- [更新日誌](CHANGELOG.md) —— 每個版本的完整變更，附英文摘要
- [產品說明](PRODUCT.md) —— 產品定位、核心路由與工程約束（簡體中文）
- [設計規範](DESIGN.md) —— 視覺色板、排版、表面層級與動效基線（簡體中文）

## 從原始碼建置

發行建置使用 JDK 21，所需 Android SDK 平台見[應用程式建置設定](app/build.gradle.kts)。想體驗主分支最新改動，可在專案根目錄直接建置偵錯安裝檔：

```sh
bash gradlew assembleDebug
```

在 Windows PowerShell 中執行 `.\gradlew.bat assembleDebug`。偵錯安裝檔輸出於 `app/build/outputs/apk/debug/app-debug.apk`。

## 致謝

CandyTick 的介面使用 [Miuix](https://github.com/compose-miuix-ui/miuix) 與 [Phosphor 圖示](https://phosphoricons.com)（完整開源授權清單可在應用程式內 **設定 → 關於 CandyTick** 檢視）。版本比較與安裝檔選擇參考了 [Obtainium](https://github.com/ImranR98/Obtainium)，部分應用程式商店的更新檢查協定參考了 [Trove](https://github.com/BeiChen-CN/Trove)，應用程式元件解析與快照比對思路參考了 [LibChecker](https://github.com/LibChecker/LibChecker) 並使用 [LibChecker-Rules](https://github.com/LibChecker/LibChecker-Rules) 作為雲端識別規則庫，相關程式碼皆由 CandyTick 獨立實作。

## 授權條款

[GPL-3.0](LICENSE)

CandyTick 是獨立開源專案，與 GitHub 及各應用程式商店無關聯，相關商標與安裝檔的版權歸原權利人所有。權利人如需移除某個更新來源，請提交 Issue 聯繫。
