package io.candy.tick.inspect.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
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
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Step-by-step PackageManager component reader with Binder TransactionTooLargeException isolation
 * and external `.apk` archive support.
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

    fun readServices(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> {
        val flags = PackageManager.GET_SERVICES or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi = preloadedPi ?: load(packageName, archivePath, flags) ?: return emptyList()
        return pi.services.orEmpty().map { svc ->
            ComponentItem(
                name = svc.name,
                processName = svc.processName.orEmpty(),
                enabled = svc.isEnabled,
                exported = svc.exported,
                rule = rulesDatabase.match(svc.name, RuleType.SERVICE),
            )
        }
    }

    fun readActivities(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi = preloadedPi ?: load(packageName, archivePath, flags) ?: return emptyList()
        return pi.activities.orEmpty().map { act ->
            ComponentItem(
                name = act.name,
                processName = act.processName.orEmpty(),
                enabled = act.isEnabled,
                exported = act.exported,
                rule = rulesDatabase.match(act.name, RuleType.ACTIVITY),
            )
        }
    }

    fun readReceivers(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> {
        val flags = PackageManager.GET_RECEIVERS or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi = preloadedPi ?: load(packageName, archivePath, flags) ?: return emptyList()
        return pi.receivers.orEmpty().map { rcv ->
            ComponentItem(
                name = rcv.name,
                processName = rcv.processName.orEmpty(),
                enabled = rcv.isEnabled,
                exported = rcv.exported,
                rule = rulesDatabase.match(rcv.name, RuleType.RECEIVER),
            )
        }
    }

    fun readProviders(packageName: String, archivePath: String? = null, preloadedPi: PackageInfo? = null): List<ComponentItem> {
        val flags = PackageManager.GET_PROVIDERS or PackageManager.MATCH_DISABLED_COMPONENTS
        val pi = preloadedPi ?: load(packageName, archivePath, flags) ?: return emptyList()
        return pi.providers.orEmpty().map { prv ->
            ComponentItem(
                name = prv.name,
                processName = prv.processName.orEmpty(),
                enabled = prv.isEnabled,
                exported = prv.exported,
                rule = rulesDatabase.match(prv.name, RuleType.PROVIDER),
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
            val protection = resolveProtectionLevel(permName)
            PermissionItem(
                name = permName,
                granted = granted,
                protectionLevel = protection,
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
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val pi = preloadedPi ?: load(packageName, archivePath, flags) ?: return emptyList()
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
                    md5 = digestHex(raw, "MD5"),
                    sha1 = digestHex(raw, "SHA-1"),
                    sha256 = digestHex(raw, "SHA-256"),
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
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(act.name)
            LaunchActivityItem(
                label = label.ifBlank { act.name.substringAfterLast('.') },
                className = act.name,
                packageName = act.packageName,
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

    private fun resolveProtectionLevel(permissionName: String): String = runCatching {
        val info = pm.getPermissionInfo(permissionName, 0)
        val base = info.protection
        when (base) {
            PermissionInfo.PROTECTION_NORMAL -> "normal"
            PermissionInfo.PROTECTION_DANGEROUS -> "dangerous"
            PermissionInfo.PROTECTION_SIGNATURE -> "signature"
            else -> "other"
        }
    }.getOrDefault("normal")

    private fun digestHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
