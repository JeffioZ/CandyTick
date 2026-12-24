# LibChecker Upstream Sync Ledger

This module (`:feature:inspect`, package `io.candy.tick.inspect`) isolates all app-inspection, native ELF parsing, DEX package scanning, `LibChecker-Rules` v5 matching/updating, and snapshot diffing logic from CandyTick's UI (`:app`, `io.candy.tick.ui.inspect`).

## Pinned Upstream Baseline

- **Repository**: `https://github.com/LibChecker/LibChecker`
- **Branch / Commit**: `master@256683c` (2026-12-13)
- **Rules Repository**: `LibChecker/LibChecker-Rules` (`rules-data` branch for v5 `manifest.json` + `releases/<dataVersion>/android-v5.zip`; `v4` branch for cloud detail JSON)
- **License**: Apache-2.0 (see `app/src/main/kotlin/io/candy/tick/ui/settings/OpenSourceLicenses.kt`)

## 1:1 File Mapping (CandyTick ↔ LibChecker Upstream)

| CandyTick (`feature/inspect/src/main/kotlin/io/candy/tick/inspect/`) | LibChecker Upstream (`com.absinthe.libchecker/`) | Notes |
| --- | --- | --- |
| `InspectModels.kt` | `constant/Constants.kt`, `constant/options/AdvancedOptions.kt`, `constant/options/SnapshotOptions.kt`, `domain/app/detail/model/*`, `domain/snapshot/model/*` | Pure Kotlin data models & exact upstream defaults |
| `InspectPrefsStore.kt` | `constant/GlobalValues.kt`, `constant/options/*` | Upstream defaults: `GitLab`, `notify` (询问), `MODE_SORT_BY_SIZE`, `DEFAULT_OPTIONS` |
| `PackageChangeMonitor.kt` | `data/app/LocalPackageChangeObserver.kt` | Package install/remove/replace/change broadcast observer with 120ms batching |
| `rules/RulesDatabase.kt` | `database/RulesRepository.kt`, `docs/rules-data.md` | Native `SQLiteDatabase` reader for v5 `rules_table` (9 columns, zero Room/KSP, `revision` signal) |
| `rules/RulesUpdater.kt` | `data/rules/RuleBundleStore.kt`, `data/rules/AndroidCloudRulesRepository.kt`, `api/ApiManager.kt`, `data/app/RemoteLibraryDetailRepository.kt` | V5 manifest + SHA-256 verified ZIP extraction + silent first-download & 24h auto-update + GitLab↔GitHub failover & cache + `chart/cloud/v1/chart.bundle` sync |
| `rules/ChartRulesStore.kt` | `chart/schema/v1/chart-rule.schema.json`, `chart/cloud/v1/chart.bundle` | Declarative cloud chart/feature rules store (`catalog.json` extraction, SHA-256 verification, stable channel filter) |
| `engine/AxmlManifestReader.kt` | Binary `AndroidManifest.xml` parser | Pure Kotlin AXML reader for `<receiver><intent-filter><action>` and `<application>` boolean attributes |
| `engine/ChartRuleEvaluator.kt` | Declarative chart rule evaluator (`predicate` & `facets`) | Three-valued logic evaluator surfacing ITGSA (VoIP, Fair Runtime Memory, etc.), Flutter, ReactiveX, Predictive Back, Adaptive Icon, Live Update badges on App Detail |
| `engine/ElfAnalyzer.kt` | `utils/elf/ElfParser.java`, `utils/elf/NativeLibraryAnalyzer.kt`, `utils/apk/ZipDataOffsetReader.kt` | Pure Kotlin ELF32/ELF64 parser (`PT_LOAD` 16KB check, `DT_NEEDED`, stripped/symtab, ABI scan) |
| `engine/DexPackageScanner.kt` | `utils/dex/FastDexFileFactory.java`, `domain/app/detail/content/*` | Pure Kotlin DEX package scanner for APK/installed DEX classification |
| `engine/PackageComponentReader.kt` | `utils/PackageUtils.kt`, `domain/app/detail/content/*` | Step-by-step `PackageManager` queries + Binder fallback + external `.apk` archive inspection |
| `engine/FeatureDetector.kt` | `domain/app/feature/PackageFeatureDetector.kt`, `domain/app/buildmetadata/*` | InstallSource, Split APKs, 16KB, Kotlin, Compose, AGP, Xposed, Play Signing, PWA |
| `engine/InspectFormatters.kt` | — | Shared formatting helpers for inspect UI & diff reports |
| `engine/AppInspector.kt` | `domain/app/list/*`, `domain/app/detail/*` | Orchestrates installed app indexing and single-app / external APK inspection |
| `snapshot/SnapshotDatabase.kt` | `database/LCDatabase.kt`, `database/SnapshotDao.kt` | Independent `snapshots.db` via native `SQLiteOpenHelper` (never cleared by `CacheManager`) |
| `snapshot/SnapshotCaptureEngine.kt` | `domain/snapshot/sync/*` | Incremental capture reusing unchanged `lastUpdateTime + versionCode` |
| `snapshot/SnapshotDiffer.kt` | `domain/snapshot/comparison/usecase/SnapshotPairDiff.kt`, `domain/snapshot/backup/*` | 4-kind diff (`ADDED / REMOVED / CHANGED / MOVED`), report export & JSON backup/restore |

## How to Sync with Upstream

1. Check upstream diff since the pinned commit:
   `git log 256683c..origin/master --oneline -- app/src/main/kotlin/com/absinthe/libchecker/utils/elf app/src/main/kotlin/com/absinthe/libchecker/data/rules app/src/main/kotlin/com/absinthe/libchecker/domain/app/feature app/src/main/kotlin/com/absinthe/libchecker/domain/snapshot/comparison docs/rules-data.md`
2. Port pure logic changes into the mapped file(s) under `feature/inspect/src/main/kotlin/io/candy/tick/inspect/` without touching UI files unless new user-facing fields are added.
3. Update the pinned commit hash above and in `OpenSourceLicenses.kt`.
