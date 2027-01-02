package io.candy.tick.inspect.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import io.candy.tick.inspect.ComponentItem
import io.candy.tick.inspect.LaunchActivityItem
import io.candy.tick.inspect.MetadataItem
import io.candy.tick.inspect.PermissionItem
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.SignatureInfo
import io.candy.tick.inspect.StaticLibItem
import io.candy.tick.inspect.rules.RulesDatabase
import io.candy.tick.util.HexEncoding
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Step-by-step PackageManager component reader with Binder TransactionTooLargeException isolation,
 * cached permission protection-level lookups, and external `.apk` archive support.
 */
class PackageComponentReader(
    private val context: Context,
    private val rulesDatabase: RulesDatabase,
) {
    private val pm: PackageManager = context.packageManager

    fun getPackageInfoSafe(packageName: String, flags: Int): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
    }.getOrNull()

    fun getArchivePackageInfo(apkPath: String, flags: Int): PackageInfo? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, flags)
        }
        info?.applicationInfo?.let { ai ->
            ai.sourceDir = apkPath
            ai.publicSourceDir = apkPath
        }
        info
    }.getOrNull()

    fun readServices(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> =
        readComponents(packageName, archivePath, preloadedPi, PackageManager.GET_SERVICES, RuleType.SERVICE) { it.services }

    fun readActivities(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> =
        readComponents(packageName, archivePath, preloadedPi, PackageManager.GET_ACTIVITIES, RuleType.ACTIVITY) { it.activities }

    fun readReceivers(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> =
        readComponents(packageName, archivePath, preloadedPi, PackageManager.GET_RECEIVERS, RuleType.RECEIVER) { it.receivers }

    fun readProviders(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> =
        readComponents(packageName, archivePath, preloadedPi, PackageManager.GET_PROVIDERS, RuleType.PROVIDER) { it.providers }

    private inline fun <T : ComponentInfo> readComponents(
        packageName: String,
        archivePath: String?,
        preloadedPi: PackageInfo?,
        componentFlag: Int,
        ruleType: Int,
        selector: (PackageInfo) -> Array<T>?,
    ): List<ComponentItem> {
        val pi = preloadedPi ?: load(packageName, archivePath, componentFlag or PackageManager.MATCH_DISABLED_COMPONENTS)
            ?: return emptyList()
        val array = selector(pi) ?: return emptyList()
        return array.map { comp ->
            val compName = comp.name.orEmpty()
            ComponentItem(
                name = compName,
                processName = comp.processName.orEmpty(),
                enabled = comp.isEnabled,
                exported = comp.exported,
                rule = rulesDatabase.match(compName, ruleType),
            )
        }
    }

    fun readPermissions(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<PermissionItem> {
        val pi = preloadedPi ?: load(packageName, archivePath, PackageManager.GET_PERMISSIONS) ?: return emptyList()
        val reqPerms = pi.requestedPermissions.orEmpty()
        val reqFlags = pi.requestedPermissionsFlags
        return reqPerms.mapIndexed { idx, permName ->
            val granted = archivePath == null &&
                reqFlags != null &&
                idx < reqFlags.size &&
                (reqFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            PermissionItem(
                name = permName,
                granted = granted,
                protectionLevel = resolveProtectionLevel(permName),
                rule = rulesDatabase.match(permName, RuleType.PERMISSION),
            )
        }
    }

    fun readMetadata(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<MetadataItem> {
        val pi = preloadedPi ?: load(packageName, archivePath, PackageManager.GET_META_DATA) ?: return emptyList()
        val bundle = pi.applicationInfo?.metaData ?: return emptyList()
        return bundle.keySet().sorted().map { key ->
            @Suppress("DEPRECATION")
            val raw = bundle.get(key)?.toString().orEmpty()
            MetadataItem(
                name = key,
                value = raw,
                rule = rulesDatabase.match(key, RuleType.METADATA),
            )
        }
    }

    fun readStaticLibs(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<StaticLibItem> {
        val pi = preloadedPi ?: load(packageName, archivePath, PackageManager.GET_SHARED_LIBRARY_FILES) ?: return emptyList()
        val ai = pi.applicationInfo ?: return emptyList()
        val paths = ai.sharedLibraryFiles.orEmpty()
        return paths.map { path ->
            val fileName = path.substringAfterLast('/')
            val name = fileName.removeSuffix(".jar").removeSuffix(".apk")
            StaticLibItem(
                name = name,
                version = 0L,
                path = path,
                rule = rulesDatabase.match(name, RuleType.STATIC)
                    ?: rulesDatabase.match(fileName, RuleType.STATIC),
            )
        }
    }

    fun readSignatures(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<SignatureInfo> {
        val pi = preloadedPi ?: load(packageName, archivePath, PackageManager.GET_SIGNING_CERTIFICATES) ?: return emptyList()
        val signingInfo = pi.signingInfo ?: return emptyList()
        val certs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }.orEmpty()
        val cf = CertificateFactory.getInstance("X.509")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return certs.mapNotNull { sig ->
            runCatching {
                val raw = sig.toByteArray()
                val cert = cf.generateCertificate(ByteArrayInputStream(raw)) as X509Certificate
                SignatureInfo(
                    subject = cert.subjectX500Principal.name,
                    issuer = cert.issuerX500Principal.name,
                    validFrom = fmt.format(cert.notBefore),
                    validUntil = fmt.format(cert.notAfter),
                    md5 = digestColonHex(raw, "MD5"),
                    sha1 = digestColonHex(raw, "SHA-1"),
                    sha256 = digestColonHex(raw, "SHA-256"),
                    algorithm = cert.sigAlgName.orEmpty(),
                )
            }.getOrNull()
        }
    }

    fun readLaunchActivities(packageName: String): List<LaunchActivityItem> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            `package` = packageName
        }
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())
        return resolved.mapNotNull { ri ->
            val act = ri.activityInfo ?: return@mapNotNull null
            val actName = act.name.orEmpty()
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(actName)
            LaunchActivityItem(
                label = label.ifBlank { actName.substringAfterLast('.') },
                className = actName,
                packageName = act.packageName.orEmpty(),
            )
        }
    }

    fun resolveInstallSource(packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(packageName)
        }
    }.getOrNull()

    fun computeTotalApkSize(ai: ApplicationInfo?): Long {
        if (ai == null) return 0L
        var total = ai.sourceDir?.let { File(it).length() } ?: 0L
        ai.splitSourceDirs?.forEach { split ->
            total += File(split).length()
        }
        return total
    }

    private fun load(packageName: String, archivePath: String?, flags: Int): PackageInfo? =
        if (archivePath != null) getArchivePackageInfo(archivePath, flags)
        else getPackageInfoSafe(packageName, flags)

    private fun resolveProtectionLevel(permissionName: String): String {
        protectionLevelCache[permissionName]?.let { return it }
        val resolved = runCatching {
            when (pm.getPermissionInfo(permissionName, 0).protection) {
                PermissionInfo.PROTECTION_NORMAL -> "normal"
                PermissionInfo.PROTECTION_DANGEROUS -> "dangerous"
                PermissionInfo.PROTECTION_SIGNATURE -> "signature"
                else -> "other"
            }
        }.getOrNull() ?: return "normal"
        if (protectionLevelCache.size < MAX_PROTECTION_LEVEL_CACHE_SIZE) {
            protectionLevelCache.putIfAbsent(permissionName, resolved)
        }
        return resolved
    }

    private fun digestColonHex(bytes: ByteArray, algorithm: String): String =
        HexEncoding.encodeColonUpper(MessageDigest.getInstance(algorithm).digest(bytes))

    companion object {
        private const val MAX_PROTECTION_LEVEL_CACHE_SIZE = 512
        private val protectionLevelCache = ConcurrentHashMap<String, String>(128)
    }
}
