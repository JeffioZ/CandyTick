package io.candy.tick.data.store

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import io.candy.tick.util.appDisplayName
import java.security.MessageDigest

data class InstalledAppScan(val apps: List<LocalInstalledApp>, val complete: Boolean)

/**
 * 本机已装应用扫描器：
 * - 关闭「检查系统应用」时，仅扫描带桌面图标的非系统应用，列表干净、开销极低；
 * - 开启「检查系统应用」时，扫描全量已安装包（含无桌面图标的后台系统组件，如智能服务等），
 *   自动剔除 APEX 与 RRO 资源叠加包，并将桌面应用排在前面、后台组件排在后面。
 */
object InstalledAppScanner {

    fun scan(
        context: Context,
        includeSystemApps: Boolean,
    ): InstalledAppScan {
        val pm = context.packageManager
        val selfPkg = context.packageName
        var complete = !needsInstalledAppsPermission(context)
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            pm.queryIntentActivities(launcherIntent, 0)
        } catch (e: RuntimeException) {
            android.util.Log.w("InstalledAppScanner", "Could not enumerate launcher activities", e)
            if (!includeSystemApps) return InstalledAppScan(emptyList(), complete = false)
            emptyList() // The package query below is authoritative for this scope.
        }
        val launcherLabels = LinkedHashMap<String, String>(activities.size)
        for (ri in activities) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == selfPkg || pkg in launcherLabels) continue
            if (!includeSystemApps && isSystemPackage(ai.applicationInfo)) continue
            val label = appDisplayName(pkg, runCatching { ri.loadLabel(pm) }.getOrNull()) ?: ""
            launcherLabels[pkg] = label
        }

        val md5Digest = MessageDigest.getInstance("MD5")
        val sha256Digest = MessageDigest.getInstance("SHA-256")

        if (!includeSystemApps) {
            val result = ArrayList<LocalInstalledApp>(launcherLabels.size)
            for ((pkg, activityLabel) in launcherLabels) {
                @Suppress("DEPRECATION")
                val pkgInfo = try {
                    pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                } catch (_: PackageManager.NameNotFoundException) {
                    complete = false
                    continue
                } catch (_: RuntimeException) {
                    complete = false
                    continue
                }
                val appInfo = pkgInfo.applicationInfo
                val isSystem = isSystemPackage(appInfo)
                if (isSystem) continue
                val versionCode = pkgInfo.longVersionCode
                if (versionCode <= 0L) continue
                val label = activityLabel.ifBlank {
                    appDisplayName(pkg, runCatching { appInfo?.loadLabel(pm) }.getOrNull()) ?: pkg
                }
                val sigs = extractPrimarySignatureHashes(pkgInfo.signingInfo, md5Digest, sha256Digest)
                result += LocalInstalledApp(
                    packageName = pkg,
                    displayName = label,
                    versionCode = versionCode,
                    versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: versionCode.toString(),
                    isSystemApp = false,
                    targetSdkVersion = appInfo?.targetSdkVersion?.takeIf { it > 0 } ?: 35,
                    signatureMd5 = sigs.md5,
                    signatureSha256 = sigs.sha256,
                    oppoLegacySignatureMd5 = sigs.oppoLegacyMd5,
                    splits = extractSplits(pkgInfo),
                    installedByXiaomiMarket = isInstalledByXiaomiMarket(pm, pkg),
                    firstInstallTimeMs = sanitizePackageTimeMs(pkgInfo.firstInstallTime),
                    lastUpdateTimeMs = sanitizePackageTimeMs(pkgInfo.lastUpdateTime),
                    apkSizeBytes = computeApkSizeBytes(appInfo),
                )
            }
            result.sortBy { it.displayName.lowercase() }
            return InstalledAppScan(result, complete)
        }

        val visibilityFlags = PackageManager.MATCH_UNINSTALLED_PACKAGES or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS
        val queryFlags = visibilityFlags or PackageManager.GET_SIGNING_CERTIFICATES
        @Suppress("DEPRECATION")
        val bulkPackages = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(queryFlags.toLong()))
            } else {
                pm.getInstalledPackages(queryFlags)
            }
        } catch (_: SecurityException) {
            return InstalledAppScan(emptyList(), complete = false)
        } catch (e: RuntimeException) {
            android.util.Log.w("InstalledAppScanner", "Could not enumerate installed packages", e)
            null
        }
        val installedPackages = if (!bulkPackages.isNullOrEmpty()) {
            if (bulkPackages.none { it.packageName == selfPkg }) complete = false
            bulkPackages
        } else {
            if (!complete) return InstalledAppScan(emptyList(), complete = false)
            // Read a smaller list first if the bulk request for every package and certificate failed.
            @Suppress("DEPRECATION")
            val apps = try {
                pm.getInstalledApplications(visibilityFlags)
            } catch (_: RuntimeException) {
                return InstalledAppScan(emptyList(), complete = false)
            }
            if (apps.none { it.packageName == selfPkg }) complete = false
            apps.filter { it.flags and FLAG_INSTALLED_FOR_USER != 0 && it.packageName != selfPkg }.mapNotNull { app ->
                try {
                    pm.getPackageInfo(app.packageName, queryFlags)
                } catch (_: PackageManager.NameNotFoundException) {
                    complete = false
                    null
                } catch (_: RuntimeException) {
                    complete = false
                    null
                }
            }
        }
        val launcherList = ArrayList<LocalInstalledApp>(launcherLabels.size)
        val headlessList = ArrayList<LocalInstalledApp>(installedPackages.size)
        val seen = HashSet<String>(installedPackages.size)
        for (pkgInfo in installedPackages) {
            val pkg = pkgInfo.packageName
            if (pkg == selfPkg || !seen.add(pkg)) continue
            if (pkgInfo.isApex) continue
            val appInfo = pkgInfo.applicationInfo ?: continue
            if ((appInfo.flags and FLAG_INSTALLED_FOR_USER) == 0) continue
            val isSystem = isSystemPackage(appInfo)
            if (isSystem && isOverlayPackage(pkg, appInfo.sourceDir)) continue
            val versionCode = pkgInfo.longVersionCode
            if (versionCode <= 0L) continue
            val activityLabel = launcherLabels[pkg]
            val hasLauncher = activityLabel != null
            val label = activityLabel?.takeIf { it.isNotBlank() }
                ?: appDisplayName(pkg, runCatching { appInfo.loadLabel(pm) }.getOrNull())
                ?: pkg
            val sigs = extractPrimarySignatureHashes(pkgInfo.signingInfo, md5Digest, sha256Digest)
            val item = LocalInstalledApp(
                packageName = pkg,
                displayName = label,
                versionCode = versionCode,
                versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: versionCode.toString(),
                isSystemApp = isSystem,
                targetSdkVersion = appInfo.targetSdkVersion.takeIf { it > 0 } ?: 35,
                signatureMd5 = sigs.md5,
                signatureSha256 = sigs.sha256,
                oppoLegacySignatureMd5 = sigs.oppoLegacyMd5,
                splits = extractSplits(pkgInfo),
                installedByXiaomiMarket = isInstalledByXiaomiMarket(pm, pkg),
                hasLauncher = hasLauncher,
                firstInstallTimeMs = sanitizePackageTimeMs(pkgInfo.firstInstallTime),
                lastUpdateTimeMs = sanitizePackageTimeMs(pkgInfo.lastUpdateTime),
                apkSizeBytes = computeApkSizeBytes(appInfo),
            )
            if (hasLauncher) launcherList += item else headlessList += item
        }
        launcherList.sortBy { it.displayName.lowercase() }
        headlessList.sortBy { it.displayName.lowercase() }
        return InstalledAppScan(launcherList + headlessList, complete)
    }

    private data class SignatureHashes(
        val md5: String = "",
        val sha256: String = "",
        val oppoLegacyMd5: String = "",
    )

    fun extractSignatureSha256(signingInfo: SigningInfo?): String {
        if (signingInfo == null) return ""
        val sha256Digest = MessageDigest.getInstance("SHA-256")
        return if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners.orEmpty()
                .map { sha256Digest.digest(it.toByteArray()).toHexString() }
                .sorted().joinToString("+")
        } else {
            val bytes = signingInfo.signingCertificateHistory?.lastOrNull()?.toByteArray() ?: return ""
            sha256Digest.digest(bytes).toHexString()
        }
    }

    private fun extractPrimarySignatureHashes(
        signingInfo: SigningInfo?,
        md5Digest: MessageDigest,
        sha256Digest: MessageDigest,
    ): SignatureHashes {
        if (signingInfo == null) return SignatureHashes()
        val bytes = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            // signingCertificateHistory 按旧→新排列，取末项为当前生效签名证书；为空时回退 apkContentsSigners
            (signingInfo.signingCertificateHistory?.lastOrNull()
                ?: signingInfo.apkContentsSigners?.firstOrNull())?.toByteArray()
        } ?: return SignatureHashes()
        val md5 = md5Digest.digest(bytes).toHexString()
        val sha256 = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners.orEmpty()
                .map { sha256Digest.digest(it.toByteArray()).toHexString() }
                .sorted().joinToString("+")
        } else sha256Digest.digest(bytes).toHexString()
        // OPPO UpgradeReqV2 field 7：先把证书 DER 字节转为大写十六进制串，再做 MD5 并输出大写 HEX
        val derUpperHexBytes = bytes.toHexString(HexFormat.UpperCase).toByteArray(Charsets.US_ASCII)
        val oppoLegacyMd5 = md5Digest.digest(derUpperHexBytes).toHexString(HexFormat.UpperCase)
        return SignatureHashes(md5 = md5, sha256 = sha256, oppoLegacyMd5 = oppoLegacyMd5)
    }

    private fun extractSplits(pkgInfo: PackageInfo): String {
        val names = pkgInfo.splitNames.orEmpty().filter { it.isNotBlank() }.sorted()
        return if (names.isEmpty()) "0" else names.joinToString(separator = "#", prefix = "1:[", postfix = "]")
    }

    @Suppress("DEPRECATION")
    private fun isInstalledByXiaomiMarket(pm: PackageManager, packageName: String): Boolean = runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(packageName).installingPackageName
        } else {
            pm.getInstallerPackageName(packageName)
        }
        installer == "com.xiaomi.market"
    }.getOrDefault(false)

    private fun computeApkSizeBytes(appInfo: ApplicationInfo?): Long {
        if (appInfo == null) return 0L
        val paths = LinkedHashSet<String>(4)
        appInfo.publicSourceDir?.takeIf { it.isNotBlank() }?.let(paths::add)
        appInfo.splitPublicSourceDirs.orEmpty().forEach { path ->
            if (!path.isNullOrBlank()) paths.add(path)
        }
        var total = 0L
        for (path in paths) {
            val len = runCatching { java.io.File(path).length() }.getOrDefault(0L)
            if (len > 0L) total += len
        }
        return total
    }

    private fun isSystemPackage(appInfo: ApplicationInfo?): Boolean {
        if (appInfo == null) return false
        val flags = appInfo.flags
        if ((flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) return true
        val dir = appInfo.sourceDir.orEmpty()
        return SYSTEM_PATH_PREFIXES.any { dir.startsWith(it) }
    }

    private fun isOverlayPackage(packageName: String, sourceDir: String?): Boolean {
        val lower = packageName.lowercase()
        if (lower.contains(".overlay") || lower.contains("auto_generated_rro")) return true
        val dir = sourceDir?.lowercase().orEmpty()
        return dir.contains("/overlay/") || dir.contains("/product/overlay")
    }

    private fun sanitizePackageTimeMs(rawMs: Long): Long =
        if (rawMs >= MIN_VALID_PACKAGE_TIME_MS) rawMs else 0L

    // Android 预装/系统包常返回 Unix Epoch（1970 附近）或 AOSP 编译占位时间（2009-01-01），非真实安装/更新时间
    private const val MIN_VALID_PACKAGE_TIME_MS = 1_262_304_000_000L // 2010-01-01T00:00:00Z
    // ApplicationInfo.FLAG_INSTALLED（@hide）：配合 MATCH_UNINSTALLED_PACKAGES 过滤已卸载残留，保留当前用户已装（含停用待用）组件
    private const val FLAG_INSTALLED_FOR_USER = 1 shl 23
    private val SYSTEM_PATH_PREFIXES = listOf("/system/", "/system_ext/", "/product/", "/vendor/", "/odm/", "/oem/")
}
