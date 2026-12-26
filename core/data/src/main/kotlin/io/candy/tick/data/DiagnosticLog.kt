package io.candy.tick.data

import android.os.Build
import io.candy.tick.util.runQuietly
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * 轻量本地脱敏诊断日志：环形保留近期同步、商店与安装异常摘要，用于排查接口或安装问题。
 * 严格脱敏，绝不写入 GitHub Token、翻译 API Key 或 Bearer 凭据。
 */
object DiagnosticLog {
    private const val MAX_ENTRIES = 120
    private val lock = Any()
    private val entries = ArrayDeque<String>(MAX_ENTRIES)
    private val timeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneOffset.UTC)
    private val flushScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
    private val ioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "candytick-diag-log").apply { isDaemon = true }
    }

    private val fileLock = Any()
    private val bearerRegex = Regex("""(?i)\b(bearer|token|basic)\s+[A-Za-z0-9._\-+=/]{8,}""")
    private val secretTokenRegex = Regex("""\b(?:(?:ghp|gho|ghu|ghs|ghr|github_pat)_|sk[-_]|gsk_|hf_|xai-|pplx-|AIza)[A-Za-z0-9_\-]{8,}""")
    private val jwtRegex = Regex("""\beyJ[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}\b""")
    private val querySecretRegex = Regex("""(?i)([?&](?:api[_-]?key|apikey|access[_-]?token|token|key|secret|auth|password|sig|sign)=)[^&\s#]+""")
    private val headerSecretRegex = Regex("""(?i)\b(authorization|x-api-key|api-key)(\s*[:=]\s*["']?)[^\s"',;}{]+""")
    private val urlUserinfoRegex = Regex("""(https?://)([^/\s@:]+(?::[^/\s@]*)?)@""")

    @Volatile
    private var logFile: File? = null

    fun init(cacheDir: File) {
        val file = File(cacheDir, "diagnostic.log")
        logFile = file
        val diskLines = if (file.isFile) {
            runCatching { file.readLines().filter { it.isNotBlank() }.takeLast(MAX_ENTRIES) }.getOrNull().orEmpty()
        } else emptyList()
        val shouldFlush = synchronized(lock) {
            if (diskLines.isNotEmpty()) {
                val early = entries.toList()
                entries.clear()
                val merged = (diskLines + early).takeLast(MAX_ENTRIES)
                merged.forEach { entries.addLast(it) }
            }
            entries.isNotEmpty()
        }
        if (shouldFlush) scheduleFlush()
    }

    fun record(category: String, message: String, code: String? = null) {
        val ts = timeFmt.format(Instant.now())
        val safeMsg = redact(message).replace('\n', ' ').replace('\r', ' ').take(220)
        val suffix = code?.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
        val line = "$ts [$category]$suffix $safeMsg"
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) entries.removeFirst()
            entries.addLast(line)
        }
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (logFile == null) return
        if (!flushScheduled.compareAndSet(false, true)) return
        runQuietly {
            ioExecutor.execute {
                flushScheduled.set(false)
                flushNow()
            }
        }
    }

    private fun flushNow() {
        synchronized(fileLock) {
            val file = logFile ?: return
            val content = synchronized(lock) {
                if (entries.isEmpty()) return
                entries.joinToString("\n")
            }
            var tmp: File? = null
            runQuietly {
                val parent = file.parentFile ?: return@runQuietly
                parent.mkdirs()
                val tmpFile = File(parent, "${file.name}.tmp")
                tmp = tmpFile
                tmpFile.writeText(content)
                if (!tmpFile.renameTo(file)) {
                    java.nio.file.Files.move(
                        tmpFile.toPath(),
                        file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            }
            tmp?.let { if (it.exists()) runQuietly { it.delete() } }
        }
    }

    fun redact(raw: String): String = raw
        .replace(bearerRegex, "$1 [REDACTED]")
        .replace(secretTokenRegex, "[REDACTED]")
        .replace(jwtRegex, "[REDACTED]")
        .replace(querySecretRegex, "$1[REDACTED]")
        .replace(headerSecretRegex, "$1$2[REDACTED]")
        .replace(urlUserinfoRegex, "$1[REDACTED]@")

    fun exportReport(
        appVersion: String?,
        repoCount: Int,
        storeEnabled: Boolean,
        enabledStores: List<String>,
    ): String {
        val snapshot = synchronized(lock) { entries.toList() }
        val abis = runCatching { Build.SUPPORTED_ABIS?.joinToString(",") }.getOrNull().orEmpty()
        val sdk = runCatching { Build.VERSION.SDK_INT }.getOrDefault(0)
        return buildString {
            appendLine("# CandyTick Diagnostic Report")
            appendLine("Generated (UTC): ${Instant.now()}")
            appendLine("App Version: ${appVersion ?: "unknown"}")
            appendLine("Android SDK: $sdk | ABIs: ${abis.ifBlank { "unknown" }}")
            appendLine("Tracked Repos: $repoCount")
            appendLine("Store Updates: ${if (storeEnabled) "enabled (${enabledStores.joinToString(",")})" else "disabled"}")
            appendLine()
            appendLine("## Recent Events (${snapshot.size})")
            if (snapshot.isEmpty()) {
                appendLine("(No recent errors recorded)")
            } else {
                snapshot.forEach { appendLine(it) }
            }
        }
    }

    fun eventCount(): Int = synchronized(lock) { entries.size }

    fun clear(): Boolean = synchronized(fileLock) {
        synchronized(lock) { entries.clear() }
        val file = logFile
        if (file != null && file.exists()) file.delete() else true
    }

    fun clearForTest() {
        synchronized(lock) {
            entries.clear()
            logFile = null
        }
    }
}
