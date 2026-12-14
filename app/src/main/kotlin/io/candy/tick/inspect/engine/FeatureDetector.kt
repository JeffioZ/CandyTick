package io.candy.tick.inspect.engine

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import io.candy.tick.R
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.NativeLibItem
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

/**
 * Mirrors LibChecker's `PackageFeatureDetector` + `GetAppDetailFeaturesUseCase`.
 * Detects InstallSource, 16KB Page Size, Kotlin, Jetpack Compose, AGP, Split APKs, Xposed, Play Signing, and PWA.
 */
object FeatureDetector {

    fun detectFeatures(
        context: Context,
        packageInfo: PackageInfo,
        installSource: String?,
        nativeLibsByDir: Map<String, List<NativeLibItem>>,
        isExternalApk: Boolean,
        pm: PackageManager? = null,
        useIec: Boolean = false,
    ): List<FeatureBadge> {
        val badges = mutableListOf<FeatureBadge>()
        val ai = packageInfo.applicationInfo

        // Always include (i) App Info trigger first
        badges += FeatureBadge(
            kind = FeatureKind.APP_INFO,
            title = context.getString(R.string.inspect_app_info_title),
            summary = context.getString(R.string.inspect_app_info_summary),
        )

        if (!isExternalApk && !installSource.isNullOrBlank()) {
            val installerLabel = pm?.let { manager ->
                runCatching {
                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        manager.getApplicationInfo(installSource, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        manager.getApplicationInfo(installSource, 0)
                    }
                    manager.getApplicationLabel(info).toString().takeIf(String::isNotBlank)
                }.getOrNull()
            }
            badges += FeatureBadge(
                kind = FeatureKind.INSTALL_SOURCE,
                title = context.getString(R.string.inspect_feature_install_source),
                summary = installerLabel ?: installSource,
                detailLines = listOfNotNull(
                    installerLabel?.let { context.getString(R.string.inspect_feature_installer_name) to it },
                    context.getString(R.string.inspect_feature_installer_pkg) to installSource,
                ),
                packageNameRef = installSource,
            )
        }

        // Aligned 1:1 with LibChecker GetAppDetailFeaturesUseCase order:
        // App Info -> Install Source -> Split APKs -> Xposed -> Kotlin -> AGP -> Jetpack Compose -> Play Signing -> PWA -> 16 KB
        // Split APKs (base.apk + splits with size & split type classification)
        val splits = ai?.splitSourceDirs.orEmpty()
        if (splits.isNotEmpty()) {
            val baseSize = ai?.sourceDir?.let { File(it).length() } ?: 0L
            val lines = buildList {
                if (!ai?.sourceDir.isNullOrBlank()) {
                    add(context.getString(R.string.inspect_feature_split_base) to formatBytes(baseSize, useIec))
                }
                splits.forEach { path ->
                    val name = path.substringAfterLast('/')
                    val size = File(path).length()
                    val kindTag = classifySplitName(context, name)
                    val displayLabel = if (kindTag != null) "$name ($kindTag)" else name
                    add(displayLabel to formatBytes(size, useIec))
                }
            }
            badges += FeatureBadge(
                kind = FeatureKind.SPLIT_APKS,
                title = "Split APKs",
                summary = context.getString(R.string.inspect_feature_split_summary, splits.size + 1, splits.size),
                detailLines = lines,
            )
        }

        // Archive-level evidence: Xposed, Kotlin, AGP, Jetpack Compose
        val sourceDir = ai?.sourceDir
        if (!sourceDir.isNullOrBlank()) {
            val baseFile = File(sourceDir)
            if (baseFile.isFile && baseFile.canRead()) {
                val evidence = scanArchiveEvidence(baseFile)
                if (evidence.hasXposed || hasXposedMeta(packageInfo)) {
                    val xposedDesc = ai.metaData?.getString("xposeddescription")?.takeIf(String::isNotBlank)
                    @Suppress("DEPRECATION")
                    val xposedMinVer = ai.metaData?.get("xposedminversion")?.toString()?.takeIf(String::isNotBlank)
                    badges += FeatureBadge(
                        kind = FeatureKind.XPOSED,
                        title = context.getString(R.string.inspect_feature_xposed_title),
                        summary = xposedDesc ?: context.getString(R.string.inspect_feature_xposed_summary),
                        detailLines = listOfNotNull(
                            xposedMinVer?.let { context.getString(R.string.inspect_feature_xposed_min_api) to it },
                            context.getString(R.string.inspect_feature_xposed_decl) to context.getString(
                                if (evidence.hasXposed) R.string.inspect_feature_xposed_modern else R.string.inspect_feature_xposed_classic,
                            ),
                        ),
                    )
                }
                if (evidence.hasKotlin) {
                    badges += FeatureBadge(
                        kind = FeatureKind.KOTLIN,
                        title = "Kotlin",
                        summary = evidence.kotlinVersion?.let {
                            context.getString(R.string.inspect_feature_kotlin_ver_summary, it)
                        } ?: context.getString(R.string.inspect_feature_kotlin_detected),
                        detailLines = listOfNotNull(
                            evidence.kotlinVersion?.let { context.getString(R.string.inspect_feature_kotlin_ver) to it },
                            context.getString(R.string.inspect_feature_evidence) to evidence.kotlinEvidence,
                        ),
                        sourceUrl = "https://kotlinlang.org/",
                    )
                }
                if (evidence.agpVersion != null) {
                    badges += FeatureBadge(
                        kind = FeatureKind.AGP,
                        title = "Android Gradle Plugin",
                        summary = context.getString(R.string.inspect_feature_agp_summary, evidence.agpVersion),
                        detailLines = listOf(context.getString(R.string.inspect_feature_agp_ver) to evidence.agpVersion),
                        sourceUrl = "https://developer.android.com/build/gradle-build-overview",
                    )
                }
                if (evidence.hasCompose) {
                    badges += FeatureBadge(
                        kind = FeatureKind.COMPOSE,
                        title = "Jetpack Compose",
                        summary = evidence.composeVersion?.let {
                            context.getString(R.string.inspect_feature_compose_ver_summary, it)
                        } ?: context.getString(R.string.inspect_feature_compose_detected),
                        detailLines = listOfNotNull(
                            evidence.composeVersion?.let { context.getString(R.string.inspect_feature_compose_ver) to it },
                            context.getString(R.string.inspect_feature_evidence) to evidence.composeEvidence,
                        ),
                        sourceUrl = "https://developer.android.com/compose",
                    )
                }
            }
        }

        // Play App Signing
        val meta = ai?.metaData
        if (meta != null &&
            meta.getString("com.android.stamp.type") == "STAMP_TYPE_DISTRIBUTION_APK" &&
            meta.getString("com.android.stamp.source") == "https://play.google.com/store"
        ) {
            badges += FeatureBadge(
                kind = FeatureKind.PLAY_SIGNING,
                title = "Play App Signing",
                summary = context.getString(R.string.inspect_feature_play_sign_summary),
                detailLines = listOf(
                    context.getString(R.string.inspect_feature_play_sign_issuer) to "Google Play Store",
                    context.getString(R.string.inspect_feature_play_sign_type) to "STAMP_TYPE_DISTRIBUTION_APK",
                ),
                sourceUrl = "https://developer.android.com/studio/publish/app-signing#enroll",
            )
        }

        // PWA
        if (meta?.keySet()?.any { it.startsWith("org.chromium.webapk.shell_apk") } == true) {
            val startUrl = meta.getString("org.chromium.webapk.shell_apk.startUrl")?.takeIf(String::isNotBlank)
            badges += FeatureBadge(
                kind = FeatureKind.PWA,
                title = "PWA (WebAPK)",
                summary = context.getString(R.string.inspect_feature_pwa_summary),
                detailLines = listOfNotNull(
                    startUrl?.let { context.getString(R.string.inspect_feature_pwa_start_url) to it },
                    context.getString(R.string.inspect_feature_pwa_shell) to "Chromium WebAPK Shell",
                ),
            )
        }

        // 16 KB Page Size check across 64-bit native libs
        val elfLibs = nativeLibsByDir.values.flatten().filter { it.elfInfo.isElf && it.elfInfo.is64Bit }
        if (elfLibs.isNotEmpty()) {
            val all16Kb = elfLibs.all { it.elfInfo.is16KbAligned }
            val alignedCount = elfLibs.count { it.elfInfo.is16KbAligned }
            badges += FeatureBadge(
                kind = FeatureKind.PAGE_SIZE_16KB,
                title = context.getString(R.string.inspect_feature_16kb_title),
                summary = if (all16Kb) {
                    context.getString(R.string.inspect_feature_16kb_ok)
                } else {
                    context.getString(R.string.inspect_feature_16kb_partial, alignedCount, elfLibs.size)
                },
                detailLines = listOf(
                    context.getString(R.string.inspect_feature_16kb_total) to context.getString(R.string.inspect_feature_16kb_count, elfLibs.size),
                    context.getString(R.string.inspect_feature_16kb_aligned) to context.getString(R.string.inspect_feature_16kb_count, alignedCount),
                    context.getString(R.string.inspect_feature_16kb_status) to context.getString(
                        if (all16Kb) R.string.inspect_feature_16kb_compat_yes else R.string.inspect_feature_16kb_compat_no,
                    ),
                ),
                sourceUrl = "https://developer.android.com/guide/practices/page-sizes",
                isPositive = all16Kb,
            )
        }

        return badges
    }

    private fun classifySplitName(context: Context, fileName: String): String? {
        val lower = fileName.lowercase()
        return when {
            lower.contains("arm64") || lower.contains("armeabi") || lower.contains("x86") ->
                context.getString(R.string.inspect_feature_split_abi)
            lower.contains("dpi") ->
                context.getString(R.string.inspect_feature_split_dpi)
            Regex("config\\.[a-z]{2}(_[a-z]{2})?\\.apk$").containsMatchIn(lower) ->
                context.getString(R.string.inspect_feature_split_locale)
            else -> null
        }
    }

    fun buildAppProperties(
        context: Context,
        packageInfo: PackageInfo,
        packageSizeBytes: Long,
        useIec: Boolean = false,
        externalSourceLabel: String? = null,
    ): List<Pair<String, String>> {
        val ai = packageInfo.applicationInfo
        val yes = context.getString(R.string.inspect_yes)
        val no = context.getString(R.string.inspect_no)
        val props = mutableListOf<Pair<String, String>>()
        props += context.getString(R.string.inspect_prop_pkg_name) to packageInfo.packageName
        props += context.getString(R.string.inspect_prop_ver_name) to (packageInfo.versionName ?: "—")
        props += context.getString(R.string.inspect_prop_ver_code) to packageInfo.longVersionCode.toString()
        if (ai != null) {
            props += "Target SDK" to ai.targetSdkVersion.toString()
            props += "Min SDK" to ai.minSdkVersion.toString()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                props += "Compile SDK" to ai.compileSdkVersion.toString()
            }
            props += "UID" to ai.uid.toString()
            props += context.getString(R.string.inspect_prop_process) to (ai.processName ?: packageInfo.packageName)
            props += context.getString(R.string.inspect_prop_data_dir) to (ai.dataDir ?: "—")
            props += context.getString(R.string.inspect_prop_apk_path) to (externalSourceLabel ?: ai.sourceDir ?: "—")
            props += context.getString(R.string.inspect_prop_apk_size) to formatBytes(packageSizeBytes, useIec = useIec)
            props += context.getString(R.string.inspect_prop_debuggable) to if ((ai.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) yes else no
            props += context.getString(R.string.inspect_prop_allow_backup) to if ((ai.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0) yes else no
            props += context.getString(R.string.inspect_prop_large_heap) to if ((ai.flags and android.content.pm.ApplicationInfo.FLAG_LARGE_HEAP) != 0) yes else no
        }
        return props
    }

    fun detectLocaleResources(
        pm: PackageManager,
        packageInfo: PackageInfo,
        isExternalApk: Boolean,
    ): List<String> {
        val ai = packageInfo.applicationInfo ?: return emptyList()
        val locales = sortedSetOf<String>()
        if (!isExternalApk) {
            runCatching {
                val res = pm.getResourcesForApplication(ai)
                res.assets.locales?.forEach { loc ->
                    if (loc.isNotBlank() && loc != "und") {
                        locales += loc
                    }
                }
            }
        }
        ai.splitSourceDirs?.forEach { path ->
            val fn = path.substringAfterLast('/').lowercase()
            val match = Regex("config\\.([a-z]{2}(?:_[a-z]{2})?)\\.apk$").find(fn)
            if (match != null) {
                locales += match.groupValues[1].replace('_', '-')
            }
        }
        return locales.toList()
    }

    private data class ArchiveEvidence(
        val hasKotlin: Boolean = false,
        val kotlinVersion: String? = null,
        val kotlinEvidence: String = "",
        val hasCompose: Boolean = false,
        val composeVersion: String? = null,
        val composeEvidence: String = "",
        val agpVersion: String? = null,
        val hasXposed: Boolean = false,
    )

    private fun scanArchiveEvidence(apkFile: File): ArchiveEvidence {
        var hasKotlin = false
        var kotlinVersion: String? = null
        var kotlinEvidence = ""
        var hasCompose = false
        var composeVersion: String? = null
        var composeEvidence = ""
        var agpVersion: String? = null
        var hasXposed = false

        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    when {
                        name == "kotlin-tooling-metadata.json" || name.startsWith("kotlin/") -> {
                            hasKotlin = true
                            if (kotlinEvidence.isEmpty()) kotlinEvidence = name
                        }
                        name == "META-INF/kotlin-stdlib.version" || name == "META-INF/kotlin-stdlib-common.version" -> {
                            hasKotlin = true
                            kotlinEvidence = name
                            if (kotlinVersion == null) kotlinVersion = readTinyText(zip, entry)
                        }
                        name.startsWith("META-INF/androidx.compose.") && name.endsWith(".version") -> {
                            hasCompose = true
                            composeEvidence = name
                            if (composeVersion == null) composeVersion = readTinyText(zip, entry)
                        }
                        name == "META-INF/com/android/build/gradle/app-metadata.properties" -> {
                            val props = Properties()
                            runCatching { zip.getInputStream(entry).use { props.load(it) } }
                            agpVersion = props.getProperty("androidGradlePluginVersion")
                        }
                        name == "META-INF/xposed/module.prop" -> {
                            hasXposed = true
                        }
                    }
                }
            }
        }

        return ArchiveEvidence(
            hasKotlin = hasKotlin,
            kotlinVersion = kotlinVersion,
            kotlinEvidence = kotlinEvidence,
            hasCompose = hasCompose,
            composeVersion = composeVersion,
            composeEvidence = composeEvidence,
            agpVersion = agpVersion,
            hasXposed = hasXposed,
        )
    }

    private fun readTinyText(zip: ZipFile, entry: java.util.zip.ZipEntry): String? = runCatching {
        if (entry.size > 4096) return null
        zip.getInputStream(entry).bufferedReader().use { it.readText().trim().takeIf(String::isNotEmpty) }
    }.getOrNull()

    private fun hasXposedMeta(packageInfo: PackageInfo): Boolean {
        val meta = packageInfo.applicationInfo?.metaData ?: return false
        return meta.getBoolean("xposedmodule", false) || meta.containsKey("xposedminversion")
    }
}

fun formatBytes(bytes: Long, useIec: Boolean): String {
    if (bytes < 0L) return "0 B"
    val unit = if (useIec) 1024.0 else 1000.0
    if (bytes < unit) return "$bytes B"
    val suffixes = if (useIec) {
        arrayOf("KiB", "MiB", "GiB", "TiB")
    } else {
        arrayOf("KB", "MB", "GB", "TB")
    }
    var value = bytes.toDouble()
    var idx = -1
    while (value >= unit && idx < suffixes.lastIndex) {
        value /= unit
        idx++
    }
    return String.format(java.util.Locale.US, "%.2f %s", value, suffixes[idx])
}

fun androidVersionNameForApi(api: Int): String = when (api) {
    29 -> "Android 10"
    30 -> "Android 11"
    31 -> "Android 12"
    32 -> "Android 12L"
    33 -> "Android 13"
    34 -> "Android 14"
    35 -> "Android 15"
    36 -> "Android 16"
    37 -> "Android 17"
    else -> "API $api"
}
