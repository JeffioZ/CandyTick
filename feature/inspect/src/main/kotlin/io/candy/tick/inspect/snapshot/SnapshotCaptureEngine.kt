package io.candy.tick.inspect.snapshot

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotNativeEntry
import io.candy.tick.inspect.SnapshotPackageEntry
import io.candy.tick.inspect.engine.ElfAnalyzer
import io.candy.tick.inspect.engine.PackageComponentReader
import io.candy.tick.inspect.rules.RulesDatabase
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Incremental snapshot capture engine:
 * Reuses baseline `SnapshotAppRecord` whenever `(versionCode, lastUpdateTime)` is unchanged,
 * and scans only changed/new packages with bounded concurrency.
 */
class SnapshotCaptureEngine(
    private val context: Context,
    rulesDatabase: RulesDatabase,
) {
    private val pm: PackageManager = context.packageManager
    private val componentReader = PackageComponentReader(context, rulesDatabase)

    suspend fun queryInstalledPackageInfos(): List<PackageInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun captureCurrentState(
        baselineByPackage: Map<String, SnapshotAppRecord> = emptyMap(),
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
        trustEmptyPackageEntries: Boolean = false,
    ): List<SnapshotAppRecord> = capturePackages(
        packages = queryInstalledPackageInfos(),
        reuseCache = baselineByPackage,
        trustEmptyPackageEntries = trustEmptyPackageEntries,
        onProgress = onProgress,
    )

    suspend fun capturePackages(
        packages: List<PackageInfo>,
        reuseCache: Map<String, SnapshotAppRecord> = emptyMap(),
        trustEmptyPackageEntries: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<SnapshotAppRecord> = withContext(Dispatchers.IO) {
        if (packages.isEmpty()) return@withContext emptyList()
        val total = packages.size
        var completed = 0
        val progressLock = Any()
        val semaphore = Semaphore(8)

        coroutineScope {
            packages.map { pi ->
                async {
                    semaphore.withPermit {
                        val record = captureOne(
                            pi = pi,
                            baseline = reuseCache[pi.packageName],
                            trustEmptyPackageEntries = trustEmptyPackageEntries,
                        )
                        val doneNow = synchronized(progressLock) {
                            completed++
                            completed
                        }
                        if (doneNow % 10 == 0 || doneNow == total) {
                            onProgress?.invoke(doneNow, total)
                        }
                        record
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    suspend fun captureSinglePackage(
        packageName: String,
        baseline: SnapshotAppRecord? = null,
        trustEmptyPackageEntries: Boolean = false,
    ): SnapshotAppRecord? = withContext(Dispatchers.IO) {
        val pi = componentReader.getPackageInfoSafe(packageName, 0) ?: return@withContext null
        captureOne(pi, baseline, trustEmptyPackageEntries)
    }

    private fun captureOne(
        pi: PackageInfo,
        baseline: SnapshotAppRecord?,
        trustEmptyPackageEntries: Boolean = false,
    ): SnapshotAppRecord? {
        val ai = pi.applicationInfo ?: return null
        val pkgName = pi.packageName
        val vCode = pi.longVersionCode
        val updateTime = pi.lastUpdateTime

        if (baseline != null &&
            baseline.versionCode == vCode &&
            baseline.lastUpdateTime == updateTime &&
            (trustEmptyPackageEntries || baseline.packageEntries.isNotEmpty())
        ) {
            return baseline
        }

        val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pkgName).ifBlank { pkgName }
        val abi = ElfAnalyzer.resolvePrimaryAbi(pi, isExternalApk = false)
        val primaryAbiDir = AbiCode.label(abi)

        // Single-pass ZipFile scan for BOTH native `.so` libs and `classes*.dex` / `resources.arsc`
        val (nativeLibs, packageEntries) = scanArchiveEntriesSinglePass(ai, primaryAbiDir)

        // Single combined PackageManager IPC (falls back to split calls only on TransactionTooLargeException)
        val combinedFlags = PackageManager.GET_SERVICES or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_PERMISSIONS or
            PackageManager.GET_META_DATA or
            PackageManager.MATCH_DISABLED_COMPONENTS
        val fullPi = componentReader.getPackageInfoSafe(pkgName, combinedFlags)
        val services: List<String>
        val activities: List<String>
        val receivers: List<String>
        val providers: List<String>
        val permissions: List<String>
        val metadata: Map<String, String>
        if (fullPi != null) {
            services = fullPi.services.orEmpty().map { it.name }.sorted()
            activities = fullPi.activities.orEmpty().map { it.name }.sorted()
            receivers = fullPi.receivers.orEmpty().map { it.name }.sorted()
            providers = fullPi.providers.orEmpty().map { it.name }.sorted()
            permissions = fullPi.requestedPermissions.orEmpty().sorted()
            val bundle = fullPi.applicationInfo?.metaData
            metadata = if (bundle != null) {
                bundle.keySet().sorted().associateWith { key ->
                    @Suppress("DEPRECATION")
                    bundle.get(key)?.toString().orEmpty()
                }
            } else {
                emptyMap()
            }
        } else {
            services = componentReader.readServices(pkgName).map { it.name }.sorted()
            activities = componentReader.readActivities(pkgName).map { it.name }.sorted()
            receivers = componentReader.readReceivers(pkgName).map { it.name }.sorted()
            providers = componentReader.readProviders(pkgName).map { it.name }.sorted()
            permissions = componentReader.readPermissions(pkgName).map { it.name }.sorted()
            metadata = componentReader.readMetadata(pkgName).associate { it.name to it.value }
        }
        val sizeBytes = componentReader.computeTotalApkSize(ai)
        val compileSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ai.compileSdkVersion else 0

        return SnapshotAppRecord(
            packageName = pkgName,
            label = label,
            versionName = pi.versionName ?: "—",
            versionCode = vCode,
            firstInstallTime = pi.firstInstallTime,
            lastUpdateTime = updateTime,
            abi = abi,
            targetSdk = ai.targetSdkVersion,
            minSdk = ai.minSdkVersion,
            compileSdk = compileSdk,
            packageSizeBytes = sizeBytes,
            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            nativeLibs = nativeLibs,
            packageEntries = packageEntries,
            services = services,
            activities = activities,
            receivers = receivers,
            providers = providers,
            permissions = permissions,
            metadata = metadata,
        )
    }

    /**
     * Single-pass ZipFile scanner across base + split APKs that collects BOTH:
     * 1) native `.so` libraries under `lib/<abi>/` (selected for [primaryAbiDir], or first available ABI dir), and
     * 2) `classes*.dex` (header-only 112-byte read for `class_defs_size` + CRC32) & `resources.arsc`.
     * Cuts APK ZipFile open/close overhead in half compared to scanning them separately.
     */
    private fun scanArchiveEntriesSinglePass(
        ai: ApplicationInfo,
        primaryAbiDir: String,
    ): Pair<List<SnapshotNativeEntry>, List<SnapshotPackageEntry>> {
        val sources = buildList {
            ai.sourceDir?.let { add("" to it) }
            ai.splitSourceDirs?.forEachIndexed { idx, path ->
                val prefix = File(path).nameWithoutExtension.ifBlank { "split_${idx + 1}" }
                add("$prefix/" to path)
            }
        }
        val nativeByDir = linkedMapOf<String, MutableList<SnapshotNativeEntry>>()
        val packageEntries = mutableListOf<SnapshotPackageEntry>()
        for ((prefix, path) in sources) {
            io.candy.tick.util.runQuietly {
                ZipFile(File(path)).use { zip ->
                    val enumEntries = zip.entries()
                    while (enumEntries.hasMoreElements()) {
                        val ze = enumEntries.nextElement()
                        if (ze.isDirectory || ze.size < 0L) continue
                        val name = ze.name
                        if (name.startsWith("lib/") && name.endsWith(".so")) {
                            val parts = name.split('/')
                            if (parts.size >= 3) {
                                val abiDir = parts[1]
                                val libName = parts.last()
                                nativeByDir.getOrPut(abiDir) { mutableListOf() } += SnapshotNativeEntry(
                                    name = libName,
                                    sizeBytes = ze.size,
                                )
                            }
                            continue
                        }
                        if (ze.crc < 0L) continue
                        val isDex = isTopLevelDex(name)
                        val isArsc = name == "resources.arsc"
                        if (!isDex && !isArsc) continue
                        val classCount = if (isDex) {
                            runCatching {
                                zip.getInputStream(ze).use { readDexClassCount(it) }
                            }.getOrDefault(-1)
                        } else {
                            -1
                        }
                        packageEntries += SnapshotPackageEntry(
                            name = if (prefix.isEmpty()) name else "$prefix$name",
                            sizeBytes = ze.size,
                            crc32 = ze.crc,
                            classCount = classCount,
                        )
                    }
                }
            }
        }
        var selectedNatives = (nativeByDir[primaryAbiDir] ?: nativeByDir.values.firstOrNull().orEmpty())
            .distinctBy { it.name }
            .sortedBy { it.name }
        if (selectedNatives.isEmpty()) {
            val nativeDirPath = ai.nativeLibraryDir
            if (!nativeDirPath.isNullOrBlank()) {
                val soFiles = File(nativeDirPath).listFiles()?.filter { it.isFile && it.name.endsWith(".so") }.orEmpty()
                if (soFiles.isNotEmpty()) {
                    selectedNatives = soFiles.map { so ->
                        SnapshotNativeEntry(name = so.name, sizeBytes = so.length())
                    }.distinctBy { it.name }.sortedBy { it.name }
                }
            }
        }
        val sortedPkgEntries = packageEntries.sortedWith(
            compareBy<SnapshotPackageEntry> { dexSortKey(it.name) }.thenBy { it.name },
        )
        return selectedNatives to sortedPkgEntries
    }

    private fun isTopLevelDex(name: String): Boolean {
        if ('/' in name || !name.startsWith("classes") || !name.endsWith(".dex")) return false
        val mid = name.removePrefix("classes").removeSuffix(".dex")
        return mid.isEmpty() || mid.all { it.isDigit() }
    }

    private fun readDexClassCount(input: InputStream): Int {
        val header = ByteArray(112)
        var offset = 0
        while (offset < header.size) {
            val read = input.read(header, offset, header.size - offset)
            if (read <= 0) return -1
            offset += read
        }
        // Validate DEX magic "dex\n"
        if (header[0] != 0x64.toByte() ||
            header[1] != 0x65.toByte() ||
            header[2] != 0x78.toByte() ||
            header[3] != 0x0A.toByte()
        ) {
            return -1
        }
        // class_defs_size is a little-endian uint32 at byte offset 96 (0x60)
        val count = (header[96].toInt() and 0xFF) or
            ((header[97].toInt() and 0xFF) shl 8) or
            ((header[98].toInt() and 0xFF) shl 16) or
            ((header[99].toInt() and 0xFF) shl 24)
        return if (count >= 0) count else -1
    }

    private fun dexSortKey(name: String): Int {
        val fileName = name.substringAfterLast('/')
        if (fileName == "resources.arsc") return Int.MAX_VALUE
        val num = fileName.removePrefix("classes").removeSuffix(".dex").toIntOrNull()
        return num ?: 1
    }
}
