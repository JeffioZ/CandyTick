package io.candy.tick.inspect.rules

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RemoteChartManifest(
    val schemaVersion: Int,
    val bundleVersion: Int,
    val minimumAppVersionCode: Int = 0,
    val bundleSize: Long,
    val bundleSha256: String,
) {
    fun validate() {
        require(schemaVersion == 1 && bundleVersion > 0) {
            "Unsupported chart manifest schema=$schemaVersion bundleVersion=$bundleVersion"
        }
        require(SHA256_REGEX.matches(bundleSha256) && bundleSize in 1..MAX_BUNDLE_BYTES) {
            "Invalid chart bundle checksum or size"
        }
    }

    companion object {
        private val SHA256_REGEX = Regex("[a-f0-9]{64}")
        const val MAX_BUNDLE_BYTES = 4L * 1024 * 1024
    }
}

@Serializable
data class LocalChartMetadata(
    val schemaVersion: Int = 1,
    val bundleVersion: Int = 0,
    val bundleSha256: String = "",
    val ruleCount: Int = 0,
)

@Serializable
data class ChartLocalizedText(
    val translations: Map<String, String> = emptyMap(),
) {
    fun resolve(language: String): String {
        if (translations.isEmpty()) return ""
        val normalized = language.trim().lowercase()
        val preferredKeys = when {
            normalized.startsWith("zh") && (normalized.contains("hant") || normalized.contains("tw") || normalized.contains("hk")) ->
                listOf("zh-Hant", "zh-TW", "zh-Hans", "en")
            normalized.startsWith("zh") ->
                listOf("zh-Hans", "en")
            normalized.startsWith("ja") ->
                listOf("ja", "en", "zh-Hans")
            normalized.startsWith("ko") ->
                listOf("ko", "en", "zh-Hans")
            else ->
                listOf("en", "zh-Hans")
        }
        for (key in preferredKeys) {
            translations[key]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return translations.values.firstOrNull { it.isNotBlank() }.orEmpty()
    }
}

@Serializable
data class ChartRuleDetails(
    val description: ChartLocalizedText = ChartLocalizedText(),
    val referenceUrl: String = "",
)

@Serializable
data class ChartRuleIcon(
    val asset: String = "",
    val renderMode: String = "monochrome",
    val tintRole: String = "on_surface",
)

@Serializable
data class ChartDexNameMatcher(
    val operator: String,
    val value: String,
)

@Serializable
data class ChartMethodReference(
    val definingClass: String,
    val name: String,
    val parameterTypes: List<String>? = null,
)

@Serializable
data class ChartDexClassQuery(
    val name: ChartDexNameMatcher? = null,
    val stringConstants: List<String> = emptyList(),
    val methodReferences: List<ChartMethodReference> = emptyList(),
)

@Serializable
data class ChartManifestAttribute(
    val element: String,
    val name: String,
    val boolean: Boolean,
)

@Serializable
data class ChartRuleValue(
    val integer: Int? = null,
    val string: String? = null,
    val strings: List<String> = emptyList(),
    val dexClasses: List<ChartDexClassQuery> = emptyList(),
    val manifestAttribute: ChartManifestAttribute? = null,
)

@Serializable
data class ChartRuleCondition(
    val evidence: String? = null,
    val operator: String? = null,
    val value: ChartRuleValue? = null,
    val all: List<ChartRuleCondition> = emptyList(),
    val any: List<ChartRuleCondition> = emptyList(),
    val not: ChartRuleCondition? = null,
)

@Serializable
data class ChartRulePredicate(
    val evidence: String? = null,
    val operator: String? = null,
    val value: ChartRuleValue? = null,
    val condition: ChartRuleCondition? = null,
    val matchedTitle: ChartLocalizedText = ChartLocalizedText(),
    val unmatchedTitle: ChartLocalizedText = ChartLocalizedText(),
) {
    fun effectiveCondition(): ChartRuleCondition? = condition ?: if (evidence != null && operator != null && value != null) {
        ChartRuleCondition(evidence = evidence, operator = operator, value = value)
    } else {
        null
    }
}

@Serializable
data class ChartRuleFacetItem(
    val id: String,
    val title: ChartLocalizedText = ChartLocalizedText(),
    val shortTitle: ChartLocalizedText? = null,
    val condition: ChartRuleCondition,
)

@Serializable
data class ChartRuleFacets(
    val matchedTitle: ChartLocalizedText = ChartLocalizedText(),
    val unmatchedTitle: ChartLocalizedText = ChartLocalizedText(),
    val items: List<ChartRuleFacetItem> = emptyList(),
)

@Serializable
data class ChartRuleCalculation(
    val kind: String,
    val predicate: ChartRulePredicate? = null,
    val facets: ChartRuleFacets? = null,
)

@Serializable
data class ChartRuleDefinition(
    val id: String,
    val revision: Int = 1,
    val source: String = "official",
    val title: ChartLocalizedText = ChartLocalizedText(),
    val details: ChartRuleDetails = ChartRuleDetails(),
    val icon: ChartRuleIcon = ChartRuleIcon(),
    val calculation: ChartRuleCalculation,
    val releaseChannel: String = "stable",
    val fingerprint: String = "standard",
)

@Serializable
data class ChartRuleCatalog(
    val schemaVersion: Int = 1,
    val definitions: List<ChartRuleDefinition> = emptyList(),
)

/**
 * Local store for LibChecker-Rules declarative chart/feature rules (`chart/cloud/v1/chart.bundle`).
 * Stored under `filesDir/inspect_rules/chart` so `CacheManager` never clears it.
 */
class ChartRulesStore(context: Context) {
    private val appContext = context.applicationContext
    private val chartDir: File = File(appContext.filesDir, "inspect_rules/chart")
    private val lock = Any()

    @Volatile
    private var loaded: Boolean = false
    private var cachedDefinitions: List<ChartRuleDefinition> = emptyList()
    private var metadata: LocalChartMetadata = LocalChartMetadata()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    val activeCatalogFile: File get() = File(chartDir, "catalog.json")
    val activeMetadataFile: File get() = File(chartDir, "metadata.json")
    val storageDir: File get() = chartDir
    val hasLocalCatalog: Boolean get() = synchronized(lock) { activeCatalogFile.isFile }

    fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            reloadLocked()
        }
    }

    fun definitions(): List<ChartRuleDefinition> {
        ensureLoaded()
        return synchronized(lock) { cachedDefinitions }
    }

    fun localBundleVersion(): Int {
        ensureLoaded()
        return synchronized(lock) { metadata.bundleVersion }
    }

    fun installFromBundle(bundleFile: File, manifest: RemoteChartManifest): Int {
        manifest.validate()
        val rawCatalog = extractCatalogJsonFromBundle(bundleFile)
        val parsed = parseCatalogJson(rawCatalog)
        val stableDefs = parsed.definitions.filter { it.releaseChannel == "stable" }
        require(stableDefs.isNotEmpty()) { "Chart catalog contains no stable definitions" }

        val metaObj = LocalChartMetadata(
            schemaVersion = parsed.schemaVersion,
            bundleVersion = manifest.bundleVersion,
            bundleSha256 = manifest.bundleSha256,
            ruleCount = stableDefs.size,
        )
        val metaJson = catalogJson.encodeToString(metaObj)

        synchronized(lock) {
            check(chartDir.mkdirs() || chartDir.isDirectory) { "Cannot create chart rules directory" }
            val tmpCatalog = File(chartDir, "catalog.json.tmp")
            val tmpMeta = File(chartDir, "metadata.json.tmp")
            val backupCatalog = File(chartDir, "catalog.json.bak")
            val backupMeta = File(chartDir, "metadata.json.bak")
            try {
                writeTextSynced(tmpCatalog, rawCatalog)
                writeTextSynced(tmpMeta, metaJson)

                // POSIX 同目录 renameTo 可直接原子替换目标文件，避免先移走旧文件造成瞬时缺失窗口；
                // 仅在直接替换失败时回退到备份+替换+回滚路径。
                var catalogPromoted = tmpCatalog.renameTo(activeCatalogFile)
                var catalogBackedUp = false
                if (!catalogPromoted) {
                    val hadCatalog = activeCatalogFile.isFile
                    if (hadCatalog) {
                        backupCatalog.delete()
                        catalogBackedUp = activeCatalogFile.renameTo(backupCatalog)
                        check(catalogBackedUp) { "Failed to back up existing chart catalog.json" }
                    }
                    catalogPromoted = tmpCatalog.renameTo(activeCatalogFile)
                }

                if (!catalogPromoted) {
                    if (catalogBackedUp && backupCatalog.isFile) {
                        activeCatalogFile.delete()
                        backupCatalog.renameTo(activeCatalogFile)
                    }
                    error("Failed to publish chart catalog.json")
                }

                val metaPromoted = tmpMeta.renameTo(activeMetadataFile) || runCatching {
                    val hadMeta = activeMetadataFile.isFile
                    if (hadMeta) {
                        backupMeta.delete()
                        activeMetadataFile.renameTo(backupMeta)
                    }
                    if (!tmpMeta.renameTo(activeMetadataFile)) {
                        tmpMeta.copyTo(activeMetadataFile, overwrite = true)
                    }
                    true
                }.getOrDefault(false)

                if (!metaPromoted) {
                    if (backupMeta.isFile && !activeMetadataFile.isFile) backupMeta.renameTo(activeMetadataFile)
                    if (catalogBackedUp && backupCatalog.isFile) {
                        activeCatalogFile.delete()
                        backupCatalog.renameTo(activeCatalogFile)
                    }
                    error("Failed to publish chart metadata.json")
                }

                backupCatalog.delete()
                backupMeta.delete()
                cachedDefinitions = stableDefs
                metadata = metaObj
                loaded = true
                _revision.value += 1
            } finally {
                tmpCatalog.delete()
                tmpMeta.delete()
            }
        }
        return stableDefs.size
    }

    private fun reloadLocked() {
        try {
            val backupCatalog = File(chartDir, "catalog.json.bak")
            if (!activeCatalogFile.isFile && backupCatalog.isFile) {
                backupCatalog.renameTo(activeCatalogFile)
            }
            val backupMeta = File(chartDir, "metadata.json.bak")
            if (!activeMetadataFile.isFile && backupMeta.isFile) {
                backupMeta.renameTo(activeMetadataFile)
            }
            if (!activeCatalogFile.isFile) {
                cachedDefinitions = emptyList()
                metadata = LocalChartMetadata()
                return
            }
            val parsed = runCatching {
                parseCatalogJson(activeCatalogFile.readText(Charsets.UTF_8))
            }.getOrNull()
            if (parsed == null) {
                cachedDefinitions = emptyList()
                metadata = LocalChartMetadata()
                return
            }
            cachedDefinitions = parsed.definitions.filter { it.releaseChannel == "stable" }
            metadata = if (activeMetadataFile.isFile) {
                runCatching {
                    catalogJson.decodeFromString<LocalChartMetadata>(activeMetadataFile.readText(Charsets.UTF_8))
                }.getOrElse {
                    LocalChartMetadata(schemaVersion = parsed.schemaVersion, ruleCount = cachedDefinitions.size)
                }
            } else {
                LocalChartMetadata(schemaVersion = parsed.schemaVersion, ruleCount = cachedDefinitions.size)
            }
        } finally {
            loaded = true
        }
    }

    private fun writeTextSynced(file: File, content: String) {
        FileOutputStream(file).use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
    }

    companion object {
        private const val MAX_CATALOG_BYTES = 2 * 1024 * 1024
        internal val catalogJson = Json { ignoreUnknownKeys = true }

        fun parseCatalogJson(raw: String): ChartRuleCatalog {
            val catalog = catalogJson.decodeFromString<ChartRuleCatalog>(raw)
            require(catalog.schemaVersion == 1) { "Unsupported chart catalog schemaVersion=${catalog.schemaVersion}" }
            return catalog
        }

        fun extractCatalogJsonFromBundle(bundleFile: File): String {
            ZipFile(bundleFile).use { zip ->
                val entry = zip.getEntry("catalog.json")
                    ?: error("chart.bundle missing catalog.json")
                require(!entry.isDirectory) { "catalog.json is a directory" }
                val out = ByteArrayOutputStream()
                zip.getInputStream(entry).use { input ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        require(total <= MAX_CATALOG_BYTES) { "catalog.json exceeds size limit" }
                        out.write(buf, 0, read)
                    }
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }
    }
}
