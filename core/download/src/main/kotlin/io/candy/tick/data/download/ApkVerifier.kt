package io.candy.tick.data.download

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

enum class HashAlgorithm(val jcaName: String) {
    MD5("MD5"),
    SHA256("SHA-256"),
}

data class ExpectedHash(
    val algorithm: HashAlgorithm,
    val hex: String,
)

enum class SignatureVerdict {
    MATCH,
    DIFFERENT,
    UNKNOWN,
}

enum class VerificationFailure {
    FILE_MISSING,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    INVALID_ARCHIVE,
    PACKAGE_MISMATCH,
    VERSION_NOT_NEWER,
    VERSION_MISMATCH,
    TARGET_NOT_INSTALLED,
    SIGNATURE_MISMATCH,
}

sealed interface VerificationResult {
    data class Passed(
        val packageName: String,
        val versionCode: Long,
        val versionName: String?,
        val signature: SignatureVerdict,
        val is32BitOnlyOn64BitDevice: Boolean,
    ) : VerificationResult

    data class Failed(val reason: VerificationFailure) : VerificationResult
}

data class ArchiveSnapshot(
    val packageName: String,
    val versionCode: Long,
    val versionName: String?,
    val certSha256s: Set<String>,
    val nativeAbis: Set<String>,
    val signingHistory: Set<String> = emptySet(),
)

/**
 * 安装包落盘校验器：核对文件完整性（大小 / 哈希）、包名、版本号、签名一致性以及 64/32 位架构兼容性。
 * 核心判定函数保持纯 Kotlin，方便 JVM 单元测试覆盖。
 */
object ApkVerifier {

    private val sha256Hex = Regex("^[a-f0-9]{64}$")
    private val arm64Abis = setOf("arm64-v8a")
    private val abi32Bit = setOf("armeabi-v7a", "armeabi", "x86")
    private const val MAX_ZIP_ENTRIES = 65_535

    fun verifyFileIntegrity(
        file: File,
        expectedSize: Long = 0L,
        expectedHash: ExpectedHash? = null,
    ): VerificationFailure? {
        if (!file.isFile) return VerificationFailure.FILE_MISSING
        if (expectedSize > 0 && file.length() != expectedSize) {
            return VerificationFailure.SIZE_MISMATCH
        }
        if (expectedHash != null && expectedHash.hex.isNotBlank()) {
            val actual = runCatching { computeFileHash(file, expectedHash.algorithm) }.getOrNull()
            if (actual == null || !actual.equals(expectedHash.hex.trim(), ignoreCase = true)) {
                return VerificationFailure.HASH_MISMATCH
            }
        }
        return null
    }

    /** 校验 .apks / .xapk / .apkm 单文件分包归档（完整大小/哈希 + 至少包含一个内嵌 APK）。 */
    fun verifyPackageBundle(
        file: File,
        expectedSize: Long = 0L,
        expectedHash: ExpectedHash? = null,
    ): VerificationFailure? {
        verifyFileIntegrity(file, expectedSize, expectedHash)?.let { return it }
        val hasEmbeddedApk = runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var count = 0
                while (entries.hasMoreElements() && count < MAX_ZIP_ENTRIES) {
                    count++
                    val entry = entries.nextElement()
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        return@use true
                    }
                }
                false
            }
        }.getOrDefault(false)
        return if (hasEmbeddedApk) null else VerificationFailure.INVALID_ARCHIVE
    }

    /**
     * 判断下载的单 APK 是否与本机已安装单 APK 完全相同：
     * 仅针对单 APK（非分包）且 versionCode、versionName 同时相等时生效；先比文件大小，再并行计算 SHA-256。
     */
    suspend fun isIdenticalToInstalled(
        context: Context,
        file: File,
        packageName: String,
        archiveVersionCode: Long,
        archiveVersionName: String?,
    ): Boolean = coroutineScope {
        if (!file.isFile) return@coroutineScope false
        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
        }.getOrNull() ?: return@coroutineScope false
        if (pkgInfo.longVersionCode != archiveVersionCode) return@coroutineScope false
        if ((pkgInfo.versionName ?: "") != (archiveVersionName ?: "")) return@coroutineScope false
        val appInfo = pkgInfo.applicationInfo ?: return@coroutineScope false
        if (!appInfo.splitSourceDirs.isNullOrEmpty()) return@coroutineScope false
        val installedPath = appInfo.sourceDir?.takeIf { it.isNotBlank() } ?: return@coroutineScope false
        val installedFile = File(installedPath)
        if (!installedFile.isFile || !installedFile.canRead()) return@coroutineScope false
        if (file.length() != installedFile.length()) return@coroutineScope false
        val newHashDeferred = async(Dispatchers.IO) {
            runCatching { computeFileHash(file, HashAlgorithm.SHA256) }.getOrNull()
        }
        val installedHashDeferred = async(Dispatchers.IO) {
            runCatching { computeFileHash(installedFile, HashAlgorithm.SHA256) }.getOrNull()
        }
        val newHash = newHashDeferred.await()
        val installedHash = installedHashDeferred.await()
        newHash != null && newHash == installedHash
    }

    fun verifyApk(
        context: Context,
        file: File,
        expectedPackage: String? = null,
        installedVersionCode: Long? = null,
        expectedSize: Long = 0L,
        expectedHash: ExpectedHash? = null,
        requireSignatureMatch: Boolean = true,
        expectedVersionCode: Long? = null,
        requireInstalled: Boolean = false,
        allowSameVersion: Boolean = false,
        allowZeroVersionCode: Boolean = false,
    ): VerificationResult {
        verifyFileIntegrity(file, expectedSize, expectedHash)?.let {
            return VerificationResult.Failed(it)
        }
        val pm = context.packageManager
        val archiveInfo = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return VerificationResult.Failed(VerificationFailure.INVALID_ARCHIVE)

        val pkg = archiveInfo.packageName.takeIf { it.isNotBlank() }
            ?: return VerificationResult.Failed(VerificationFailure.INVALID_ARCHIVE)
        if (expectedPackage != null && pkg != expectedPackage) {
            return VerificationResult.Failed(VerificationFailure.PACKAGE_MISMATCH)
        }
        val archiveCerts = extractCertSha256s(archiveInfo.signingInfo)
        val installed = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull()
        if (requireInstalled && installed == null) return VerificationResult.Failed(VerificationFailure.TARGET_NOT_INSTALLED)
        if (expectedVersionCode != null && archiveInfo.longVersionCode != expectedVersionCode) {
            return VerificationResult.Failed(VerificationFailure.VERSION_MISMATCH)
        }
        val installedCerts = extractCertSha256s(installed?.signingInfo)

        val snapshot = ArchiveSnapshot(
            packageName = pkg,
            versionCode = archiveInfo.longVersionCode,
            versionName = archiveInfo.versionName,
            certSha256s = archiveCerts,
            nativeAbis = extractApkAbis(file),
            signingHistory = if (archiveInfo.signingInfo?.hasMultipleSigners() == false)
                extractCertSha256s(archiveInfo.signingInfo, history = true) else emptySet(),
        )
        return evaluateMetadata(
            archive = snapshot,
            expectedPackage = expectedPackage,
            installedVersionCode = if (requireInstalled) installed?.longVersionCode else installedVersionCode,
            installedCertSha256s = installedCerts,
            deviceSupportedAbis = Build.SUPPORTED_ABIS.toList(),
            requireSignatureMatch = requireSignatureMatch,
            requireInstalled = requireInstalled,
            allowSameVersion = allowSameVersion,
            allowZeroVersionCode = allowZeroVersionCode,
        )
    }

    internal fun evaluateMetadata(
        archive: ArchiveSnapshot,
        expectedPackage: String? = null,
        installedVersionCode: Long? = null,
        installedCertSha256s: Set<String> = emptySet(),
        deviceSupportedAbis: List<String> = emptyList(),
        requireSignatureMatch: Boolean = true,
        requireInstalled: Boolean = false,
        allowSameVersion: Boolean = false,
        allowZeroVersionCode: Boolean = false,
    ): VerificationResult {
        if (expectedPackage != null && archive.packageName != expectedPackage) {
            return VerificationResult.Failed(VerificationFailure.PACKAGE_MISMATCH)
        }
        if (archive.certSha256s.isEmpty()) {
            return VerificationResult.Failed(VerificationFailure.INVALID_ARCHIVE)
        }
        val skipVersionCheck = allowZeroVersionCode && archive.versionCode == 0L
        val versionInvalid = !skipVersionCheck && installedVersionCode != null && if (allowSameVersion) {
            archive.versionCode < installedVersionCode
        } else {
            archive.versionCode <= installedVersionCode
        }
        if (versionInvalid) {
            return VerificationResult.Failed(VerificationFailure.VERSION_NOT_NEWER)
        }
        val normalizedHistory = archive.signingHistory.mapTo(HashSet(archive.signingHistory.size)) { it.trim().lowercase() }
        val sig = if (installedCertSha256s.size == 1 && archive.certSha256s.size == 1 &&
            installedCertSha256s.single().trim().lowercase() in normalizedHistory
        ) SignatureVerdict.MATCH else compareSignatures(installedCertSha256s, archive.certSha256s)
        if (requireSignatureMatch && (sig == SignatureVerdict.DIFFERENT || (requireInstalled && sig == SignatureVerdict.UNKNOWN))) {
            return VerificationResult.Failed(VerificationFailure.SIGNATURE_MISMATCH)
        }
        return VerificationResult.Passed(
            packageName = archive.packageName,
            versionCode = archive.versionCode,
            versionName = archive.versionName,
            signature = sig,
            is32BitOnlyOn64BitDevice = is32BitOnlyOn64Bit(archive.nativeAbis, deviceSupportedAbis),
        )
    }

    fun compareSignatures(installed: Set<String>, candidate: Set<String>): SignatureVerdict {
        val local = installed.map { it.trim().lowercase() }.filter(sha256Hex::matches).toSet()
        val remote = candidate.map { it.trim().lowercase() }.filter(sha256Hex::matches).toSet()
        if (local.isEmpty() || remote.isEmpty() || local.size != installed.size || remote.size != candidate.size) {
            return SignatureVerdict.UNKNOWN
        }
        return if (local == remote) SignatureVerdict.MATCH else SignatureVerdict.DIFFERENT
    }

    fun is32BitOnlyOn64Bit(apkAbis: Set<String>, deviceSupportedAbis: List<String>): Boolean {
        if (apkAbis.isEmpty()) return false
        val deviceHas64 = deviceSupportedAbis.any { it in arm64Abis || it == "x86_64" }
        if (!deviceHas64) return false
        val apkHas64 = apkAbis.any { it in arm64Abis || it == "x86_64" }
        return !apkHas64 && apkAbis.any { it in abi32Bit }
    }

    fun extractApkAbis(apkFile: File): Set<String> = runCatching {
        ZipFile(apkFile).use { zip ->
            val abis = mutableSetOf<String>()
            val entries = zip.entries()
            var count = 0
            while (entries.hasMoreElements() && count < MAX_ZIP_ENTRIES) {
                count++
                val name = entries.nextElement().name
                if (name.startsWith("lib/") && name.endsWith(".so")) {
                    val secondSlash = name.indexOf('/', startIndex = 4)
                    if (secondSlash > 4) {
                        val abi = name.substring(4, secondSlash)
                        if (abi.isNotBlank()) abis += abi
                    }
                }
            }
            abis
        }
    }.getOrDefault(emptySet())

    fun computeFileHash(file: File, algorithm: HashAlgorithm): String {
        val digest = MessageDigest.getInstance(algorithm.jcaName)
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().toHexLower()
    }

    private fun extractCertSha256s(signingInfo: SigningInfo?, history: Boolean = false): Set<String> {
        if (signingInfo == null) return emptySet()
        val signers = (if (history) signingInfo.signingCertificateHistory else signingInfo.apkContentsSigners) ?: return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return signers.map { sig -> digest.digest(sig.toByteArray()).toHexLower() }.toSet()
    }

    private fun ByteArray.toHexLower(): String = buildString(size * 2) {
        for (b in this@toHexLower) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
