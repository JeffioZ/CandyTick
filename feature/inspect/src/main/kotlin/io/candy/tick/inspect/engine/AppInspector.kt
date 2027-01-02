package io.candy.tick.inspect.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.Build
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.AppDetailData
import io.candy.tick.inspect.DexLibItem
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.InspectAppItem
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.rules.ChartRulesStore
import io.candy.tick.inspect.rules.RulesDatabase
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Lightweight fingerprint for detecting installed-package changes on resume without reading APKs.
 */
data class InstalledPackageStamp(
    val versionCode: Long,
    val lastUpdateTime: Long,
    val isEnabled: Boolean,
    val sourceDir: String?,
)

/**
 * Orchestrates fast installed-app indexing and full single-app / external `.apk` inspection.
 */
class AppInspector(
    private val context: Context,
    private val rulesDatabase: RulesDatabase,
    private val chartRulesStore: ChartRulesStore? = null,
) {
    private val pm: PackageManager = context.packageManager
    private val componentReader = PackageComponentReader(context, rulesDatabase)
    private val cacheFile: File = File(context.applicationContext.filesDir, "inspect_apps_cache.json")
    private val cacheJson = Json { ignoreUnknownKeys = true }
    private val cacheStoreLazy = lazy {
        io.candy.tick.core.data.AtomicJsonStore(
            file = cacheFile,
            serializer = kotlinx.serialization.builtins.ListSerializer(InspectAppItem.serializer()),
            defaultValue = { emptyList() },
            ioDispatcher = Dispatchers.IO,
            json = cacheJson,
        )
    }
    private val cacheStore by cacheStoreLazy

    /** Non-blocking memory peek: returns cached apps immediately if already loaded into memory. */
    fun peekCachedApps(): List<InspectAppItem> =
        if (cacheStoreLazy.isInitialized()) cacheStore.current else emptyList()

    suspend fun loadCachedApps(): List<InspectAppItem> = withContext(Dispatchers.IO) {
        if (!cacheFile.isFile) return@withContext emptyList()
        cacheStore.current
    }

    suspend fun saveCachedApps(items: List<InspectAppItem>) = withContext(Dispatchers.IO) {
        cacheStore.update { items }
    }

    suspend fun clearCachedApps() = withContext(Dispatchers.IO) {
        if (cacheStoreLazy.isInitialized()) {
            cacheStore.clearAndDelete()
        } else {
            runCatching { cacheFile.delete() }
        }
    }

    suspend fun loadInstalledPackageStamps(): Map<String, InstalledPackageStamp> = withContext(Dispatchers.IO) {
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())
        buildMap(packages.size) {
            for (pi in packages) {
                val ai = pi.applicationInfo ?: continue
                put(
                    pi.packageName,
                    InstalledPackageStamp(
                        versionCode = pi.longVersionCode,
                        lastUpdateTime = pi.lastUpdateTime,
                        isEnabled = ai.enabled,
                        sourceDir = ai.sourceDir,
                    ),
                )
            }
        }
    }

    suspend fun loadPackageStamp(packageName: String): InstalledPackageStamp? = withContext(Dispatchers.IO) {
        val pi = componentReader.getPackageInfoSafe(packageName, 0) ?: return@withContext null
        val ai = pi.applicationInfo ?: return@withContext null
        InstalledPackageStamp(
            versionCode = pi.longVersionCode,
            lastUpdateTime = pi.lastUpdateTime,
            isEnabled = ai.enabled,
            sourceDir = ai.sourceDir,
        )
    }

    suspend fun loadInstalledApps(
        cachedByPackage: Map<String, InspectAppItem> = emptyMap(),
    ): List<InspectAppItem> = withContext(Dispatchers.IO) {
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())

        val semaphore = Semaphore(6)
        coroutineScope {
            packages.map { pi ->
                async {
                    val cached = cachedByPackage[pi.packageName]
                    val ai = pi.applicationInfo
                    if (cached != null && ai != null &&
                        cached.versionCode == pi.longVersionCode &&
                        cached.lastUpdateTime == pi.lastUpdateTime &&
                        cached.isEnabled == ai.enabled &&
                        cached.sourceDir == ai.sourceDir
                    ) {
                        cached
                    } else {
                        semaphore.withPermit {
                            toInspectAppItem(pi)
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    suspend fun inspectInstalledApp(
        packageName: String,
        useIec: Boolean = false,
        ruleLanguage: String = Locale.getDefault().toLanguageTag(),
    ): AppDetailData? = withContext(Dispatchers.IO) {
        val basePi = componentReader.getPackageInfoSafe(packageName, PackageManager.GET_META_DATA)
            ?: return@withContext null
        buildAppDetail(
            basePi = basePi,
            archivePath = null,
            externalUriLabel = null,
            useIec = useIec,
            ruleLanguage = ruleLanguage,
        )
    }

    suspend fun inspectLocalApkFiles(
        apkFiles: List<File>,
        includeDex: Boolean = false,
        useIec: Boolean = false,
        ruleLanguage: String = Locale.getDefault().toLanguageTag(),
    ): AppDetailData? = withContext(Dispatchers.IO) {
        val validFiles = apkFiles.filter { it.isFile && it.canRead() && it.name.endsWith(".apk", ignoreCase = true) }
        val baseFile = validFiles.firstOrNull() ?: return@withContext null
        val extraSplits = validFiles.drop(1)
        val currentJob = coroutineContext[kotlinx.coroutines.Job]
        val archiveFlags = PackageManager.GET_META_DATA or
            PackageManager.GET_SERVICES or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SHARED_LIBRARY_FILES or
            PackageManager.GET_SIGNING_CERTIFICATES or
            PackageManager.MATCH_DISABLED_COMPONENTS
        val fullPi = componentReader.getArchivePackageInfo(baseFile.absolutePath, archiveFlags)
        val basePi = fullPi
            ?: componentReader.getArchivePackageInfo(baseFile.absolutePath, PackageManager.GET_META_DATA)
            ?: return@withContext null
        basePi.applicationInfo?.apply {
            sourceDir = baseFile.absolutePath
            publicSourceDir = baseFile.absolutePath
            if (extraSplits.isNotEmpty()) {
                splitSourceDirs = extraSplits.map { it.absolutePath }.toTypedArray()
                splitPublicSourceDirs = splitSourceDirs
            }
        }
        buildAppDetail(
            basePi = basePi,
            archivePath = baseFile.absolutePath,
            externalUriLabel = baseFile.name,
            useIec = useIec,
            hasFullArchiveInfo = fullPi != null,
            ruleLanguage = ruleLanguage,
            includeDex = includeDex,
            isCancelled = { currentJob?.isActive == false },
        )
    }

    suspend fun inspectExternalApk(
        apkUriString: String,
        useIec: Boolean = false,
        ruleLanguage: String = Locale.getDefault().toLanguageTag(),
    ): AppDetailData? = withContext(Dispatchers.IO) {
        val currentJob = coroutineContext[kotlinx.coroutines.Job]
        val tempFile = copyUriToTempApk(apkUriString) { currentJob?.isActive == false } ?: return@withContext null
        try {
            val archiveFlags = PackageManager.GET_META_DATA or
                PackageManager.GET_SERVICES or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.GET_PERMISSIONS or
                PackageManager.GET_SHARED_LIBRARY_FILES or
                PackageManager.GET_SIGNING_CERTIFICATES or
                PackageManager.MATCH_DISABLED_COMPONENTS
            val fullPi = componentReader.getArchivePackageInfo(tempFile.absolutePath, archiveFlags)
            val basePi = fullPi
                ?: componentReader.getArchivePackageInfo(tempFile.absolutePath, PackageManager.GET_META_DATA)
                ?: return@withContext null
            buildAppDetail(
                basePi = basePi,
                archivePath = tempFile.absolutePath,
                externalUriLabel = apkUriString,
                useIec = useIec,
                hasFullArchiveInfo = fullPi != null,
                ruleLanguage = ruleLanguage,
                isCancelled = { currentJob?.isActive == false },
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun rematchDexRules(items: List<DexLibItem>): List<DexLibItem> = withContext(Dispatchers.IO) {
        val cache = HashMap<String, io.candy.tick.inspect.RuleEntity?>(items.size * 2)
        items.map { item -> item.copy(rule = matchDexRuleMemoized(item.name, cache)) }
    }

    suspend fun inspectDexPackages(
        sourceDir: String?,
        splitSourceDirs: List<String>,
        ownPackageName: String,
    ): List<DexLibItem> = withContext(Dispatchers.IO) {
        val paths = buildList {
            if (!sourceDir.isNullOrBlank()) add(sourceDir)
            splitSourceDirs.filter { it.isNotBlank() }.forEach { add(it) }
        }
        if (paths.isEmpty()) return@withContext emptyList()
        scanAndMatchDex(paths, ownPackageName)
    }

    /**
     * Scans DEX packages and evaluates declarative cloud chart/feature rules in a single pass.
     * Returns both the matched DEX items (to reuse directly in the DEX tab) and full cloud badges.
     */
    suspend fun inspectDexAndCloudFeatures(
        data: AppDetailData,
        ruleLanguage: String = Locale.getDefault().toLanguageTag(),
    ): Pair<List<DexLibItem>, List<FeatureBadge>> = withContext(Dispatchers.IO) {
        val paths = buildList {
            if (!data.sourceDir.isNullOrBlank()) add(data.sourceDir)
            data.splitSourceDirs.filter { it.isNotBlank() }.forEach { add(it) }
        }
        val definitions = chartRulesStore?.definitions().orEmpty()
        val dexQueries = ChartRuleEvaluator.collectDexQueries(definitions)
        if (paths.isEmpty()) {
            val signals = data.chartSignals
            val badges = if (signals != null && definitions.isNotEmpty()) {
                ChartRuleEvaluator.evaluate(context, definitions, signals, dexReady = true, language = ruleLanguage)
            } else {
                emptyList()
            }
            return@withContext emptyList<DexLibItem>() to badges
        }
        val activeJob = coroutineContext[kotlinx.coroutines.Job]
        val scanResult = DexPackageScanner.scanApkPathsWithQueries(
            apkPaths = paths,
            ownPackageName = data.packageName,
            queries = dexQueries,
            isCancelled = { activeJob?.isActive == false },
        )
        // Guard against evaluating ChartRuleEvaluator (especially `not(dex_class)`) on truncated DEX results
        kotlinx.coroutines.currentCoroutineContext().let { ctx ->
            if (ctx[kotlinx.coroutines.Job]?.isActive == false) throw kotlinx.coroutines.CancellationException()
        }
        val dexItems = matchDexPackages(scanResult.packages)
        val signals = data.chartSignals?.copy(matchedDexQueries = scanResult.matchedQueries)
        val cloudBadges = if (signals != null && definitions.isNotEmpty()) {
            ChartRuleEvaluator.evaluate(context, definitions, signals, dexReady = true, language = ruleLanguage)
        } else {
            emptyList()
        }
        dexItems to cloudBadges
    }

    private fun scanAndMatchDex(apkPaths: List<String>, ownPackageName: String): List<DexLibItem> {
        val rawPackages = DexPackageScanner.scanApkPaths(apkPaths, ownPackageName)
        return matchDexPackages(rawPackages)
    }

    private fun matchDexPackages(packages: List<String>): List<DexLibItem> {
        if (packages.isEmpty()) return emptyList()
        val cache = HashMap<String, io.candy.tick.inspect.RuleEntity?>(packages.size * 2)
        return packages.map { pkg ->
            DexLibItem(name = pkg, rule = matchDexRuleMemoized(pkg, cache))
        }
    }

    private fun matchDexRuleMemoized(
        pkg: String,
        cache: MutableMap<String, io.candy.tick.inspect.RuleEntity?>,
    ): io.candy.tick.inspect.RuleEntity? {
        if (cache.containsKey(pkg)) return cache[pkg]
        val direct = rulesDatabase.match(pkg, RuleType.DEX)
        if (direct != null) {
            cache[pkg] = direct
            return direct
        }
        val dot = pkg.lastIndexOf('.')
        val parent = if (dot > 0) pkg.substring(0, dot) else null
        val resolved = if (parent != null && (parent.indexOf('.') > 0 || parent.length > 3)) {
            matchDexRuleMemoized(parent, cache)
        } else {
            null
        }
        cache[pkg] = resolved
        return resolved
    }

    private fun buildAppDetail(
        basePi: PackageInfo,
        archivePath: String?,
        externalUriLabel: String?,
        useIec: Boolean,
        hasFullArchiveInfo: Boolean = false,
        ruleLanguage: String = Locale.getDefault().toLanguageTag(),
        includeDex: Boolean = true,
        isCancelled: () -> Boolean = { false },
    ): AppDetailData {
        val pkgName = basePi.packageName
        val ai = basePi.applicationInfo
        val isExternal = archivePath != null
        val preloadedArchivePi = if (isExternal && hasFullArchiveInfo) basePi else null
        val label = runCatching {
            ai?.loadLabel(pm)?.toString()
        }.getOrNull().orEmpty().ifBlank { pkgName }

        val rawNativeByDir = ElfAnalyzer.scanNativeLibs(basePi, parseElf = true)
        val abi = ElfAnalyzer.resolvePrimaryAbiFromDirs(basePi, rawNativeByDir.keys, isExternalApk = isExternal)
        val matchedNativeByDir = rawNativeByDir.mapValues { (_, list) ->
            list.map { item ->
                item.copy(rule = rulesDatabase.match(item.name, RuleType.NATIVE))
            }
        }

        val services = componentReader.readServices(pkgName, archivePath, preloadedArchivePi)
        val activities = componentReader.readActivities(pkgName, archivePath, preloadedArchivePi)
        val receivers = componentReader.readReceivers(pkgName, archivePath, preloadedArchivePi)
        val providers = componentReader.readProviders(pkgName, archivePath, preloadedArchivePi)
        val permissions = componentReader.readPermissions(pkgName, archivePath, preloadedArchivePi)
        val metadata = componentReader.readMetadata(pkgName, archivePath, preloadedArchivePi ?: if (!isExternal) basePi else null)
        val staticLibs = componentReader.readStaticLibs(pkgName, archivePath, preloadedArchivePi)
        val signatures = componentReader.readSignatures(pkgName, archivePath, preloadedArchivePi)
        val launchActivities = if (isExternal) emptyList() else componentReader.readLaunchActivities(pkgName)
        val installSource = if (isExternal) null else componentReader.resolveInstallSource(pkgName)
        val totalSize = componentReader.computeTotalApkSize(ai)
        val baseFeatures = FeatureDetector.detectFeatures(context, basePi, installSource, matchedNativeByDir, isExternal, pm, useIec)
        val appProperties = FeatureDetector.buildAppProperties(context, basePi, totalSize, useIec, externalSourceLabel = externalUriLabel)
        val localeResources = FeatureDetector.detectLocaleResources(pm, basePi, isExternal)

        val compileSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ai?.compileSdkVersion ?: 0
        } else {
            0
        }

        val chartDefinitions = chartRulesStore?.definitions().orEmpty()
        val hasChartRules = chartDefinitions.isNotEmpty()
        val baseApkPath = archivePath ?: ai?.sourceDir
        val splitPaths = if (isExternal) emptyList() else ai?.splitSourceDirs?.toList().orEmpty()
        val (manifestSignals, matchedArchiveEntries) = if (hasChartRules) {
            val neededArchiveEntries = ChartRuleEvaluator.collectNeededArchiveEntries(chartDefinitions)
            readManifestAndArchiveSignals(baseApkPath, splitPaths, neededArchiveEntries)
        } else {
            ManifestSignals() to emptySet()
        }
        val nativeLibNames = if (hasChartRules) {
            matchedNativeByDir.values.asSequence().flatten().map { it.name }.toSet()
        } else {
            emptySet()
        }
        val requestedPerms = if (hasChartRules) {
            permissions.mapTo(LinkedHashSet(permissions.size)) { it.name }
        } else {
            emptySet()
        }
        val hasAdaptiveIcon = if (hasChartRules) detectAdaptiveIcon(ai) else false

        var preloadedDex: List<DexLibItem>? = null
        var chartSignals = ChartEvalSignals(
            targetSdk = ai?.targetSdkVersion ?: 0,
            nativeLibNames = nativeLibNames,
            archiveEntries = matchedArchiveEntries,
            manifestSignals = manifestSignals,
            requestedPermissions = requestedPerms,
            hasAdaptiveIcon = hasAdaptiveIcon,
        )

        val cloudFeatures = if (archivePath != null && includeDex) {
            val dexQueries = if (hasChartRules) ChartRuleEvaluator.collectDexQueries(chartDefinitions) else emptySet()
            val scanResult = DexPackageScanner.scanApkPathsWithQueries(
                apkPaths = listOf(archivePath),
                ownPackageName = pkgName,
                queries = dexQueries,
                isCancelled = isCancelled,
            )
            if (isCancelled()) throw kotlinx.coroutines.CancellationException()
            preloadedDex = matchDexPackages(scanResult.packages)
            chartSignals = chartSignals.copy(matchedDexQueries = scanResult.matchedQueries)
            if (hasChartRules) {
                ChartRuleEvaluator.evaluate(context, chartDefinitions, chartSignals, dexReady = true, language = ruleLanguage)
            } else {
                emptyList()
            }
        } else {
            if (hasChartRules) {
                ChartRuleEvaluator.evaluate(context, chartDefinitions, chartSignals, dexReady = false, language = ruleLanguage)
            } else {
                emptyList()
            }
        }
        val features = if (cloudFeatures.isEmpty()) baseFeatures else baseFeatures + cloudFeatures

        return AppDetailData(
            packageName = pkgName,
            label = label,
            versionName = basePi.versionName ?: "—",
            versionCode = basePi.longVersionCode,
            abi = abi,
            targetSdk = ai?.targetSdkVersion ?: 0,
            minSdk = ai?.minSdkVersion ?: 0,
            compileSdk = compileSdk,
            packageSizeBytes = totalSize,
            firstInstallTime = basePi.firstInstallTime,
            lastUpdateTime = basePi.lastUpdateTime,
            isExternalApk = isExternal,
            sourceDir = if (isExternal) null else ai?.sourceDir,
            splitSourceDirs = splitPaths,
            installSource = installSource,
            features = features,
            appProperties = appProperties,
            localeResources = localeResources,
            nativeLibsByDir = matchedNativeByDir,
            services = services,
            activities = activities,
            receivers = receivers,
            providers = providers,
            permissions = permissions,
            metadata = metadata,
            staticLibs = staticLibs,
            signatures = signatures,
            launchActivities = launchActivities,
            preloadedDexLibs = preloadedDex,
            chartSignals = chartSignals,
        )
    }

    private fun readManifestAndArchiveSignals(
        baseApkPath: String?,
        splitPaths: List<String>,
        neededArchiveEntries: Set<String>,
    ): Pair<ManifestSignals, Set<String>> {
        if (baseApkPath.isNullOrBlank()) return ManifestSignals() to emptySet()
        val file = File(baseApkPath)
        if (!file.isFile || !file.canRead()) return ManifestSignals() to emptySet()
        val foundEntries = LinkedHashSet<String>()
        val manifest = runCatching {
            ZipFile(file).use { zip ->
                val sigs = AxmlManifestReader.readFromZip(zip)
                for (entryName in neededArchiveEntries) {
                    if (zip.getEntry(entryName) != null) foundEntries += entryName
                }
                sigs
            }
        }.getOrDefault(ManifestSignals())
        if (neededArchiveEntries.size > foundEntries.size && splitPaths.isNotEmpty()) {
            for (split in splitPaths) {
                if (foundEntries.size == neededArchiveEntries.size) break
                val splitFile = File(split)
                if (!splitFile.isFile || !splitFile.canRead()) continue
                io.candy.tick.util.runQuietly {
                    ZipFile(splitFile).use { zip ->
                        for (entryName in neededArchiveEntries) {
                            if (entryName !in foundEntries && zip.getEntry(entryName) != null) {
                                foundEntries += entryName
                            }
                        }
                    }
                }
            }
        }
        return manifest to foundEntries
    }

    private fun detectAdaptiveIcon(ai: ApplicationInfo?): Boolean {
        if (ai == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            ai.loadIcon(pm) is AdaptiveIconDrawable
        }.getOrDefault(false)
    }

    private fun toInspectAppItem(pi: PackageInfo): InspectAppItem? {
        val ai = pi.applicationInfo ?: return null
        val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName)
        val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isSystemFramework = isSystem && (
            ai.sourceDir?.startsWith("/system/framework/") == true ||
                pi.packageName == "android"
            )
        val isOverlay = ElfAnalyzer.isOverlayPackage(pi)
        val abi = ElfAnalyzer.resolvePrimaryAbi(pi, isExternalApk = false)
        val sizeBytes = componentReader.computeTotalApkSize(ai)
        val compileSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ai.compileSdkVersion
        } else {
            0
        }
        return InspectAppItem(
            packageName = pi.packageName,
            label = label.ifBlank { pi.packageName },
            versionName = pi.versionName ?: "—",
            versionCode = pi.longVersionCode,
            abi = abi,
            targetSdk = ai.targetSdkVersion,
            minSdk = ai.minSdkVersion,
            compileSdk = compileSdk,
            firstInstallTime = pi.firstInstallTime,
            lastUpdateTime = pi.lastUpdateTime,
            packageSizeBytes = sizeBytes,
            isSystem = isSystem,
            isSystemFramework = isSystemFramework,
            isOverlay = isOverlay,
            isSplitApk = !ai.splitSourceDirs.isNullOrEmpty(),
            isEnabled = ai.enabled,
            sourceDir = ai.sourceDir,
        )
    }

    private fun copyUriToTempApk(uriString: String, isCancelled: () -> Boolean = { false }): File? {
        val maxApkBytes = 1024L * 1024L * 1024L // 1 GiB upper bound
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val direct = File(uri.path!!)
            val canonicalTarget = runCatching { direct.canonicalFile }.getOrNull() ?: return null
            val privateDataDir = runCatching { context.dataDir.canonicalFile }.getOrNull()
            val insidePrivateSandbox = privateDataDir != null && (
                canonicalTarget == privateDataDir ||
                    canonicalTarget.path.startsWith(privateDataDir.path + File.separator)
                )
            if (insidePrivateSandbox) return null
            if (canonicalTarget.isFile && canonicalTarget.canRead()) {
                if (canonicalTarget.length() > maxApkBytes) return null
                val copy = runCatching { File.createTempFile("inspect_apk_", ".apk", context.cacheDir) }.getOrNull()
                    ?: return null
                return runCatching {
                    canonicalTarget.inputStream().use { input ->
                        FileOutputStream(copy).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                if (isCancelled() || Thread.currentThread().isInterrupted) error("Cancelled")
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > maxApkBytes) error("External APK exceeds 1 GiB limit")
                                output.write(buf, 0, read)
                            }
                        }
                    }
                    copy
                }.onFailure { copy.delete() }.getOrNull()
            }
        }
        val dest = runCatching { File.createTempFile("inspect_apk_", ".apk", context.cacheDir) }.getOrNull()
            ?: return null
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        if (isCancelled() || Thread.currentThread().isInterrupted) error("Cancelled")
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxApkBytes) error("External APK exceeds 1 GiB limit")
                        output.write(buf, 0, read)
                    }
                }
            } ?: run {
                dest.delete()
                return null
            }
            dest
        }.onFailure { dest.delete() }.getOrNull()
    }
}
