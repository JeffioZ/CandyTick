package io.candy.tick.data.translation

import io.candy.tick.core.network.LlmRequest
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.engine.AlignmentDelta
import io.candy.tick.inspect.engine.PreInstallDiffReport
import io.candy.tick.util.CountFormat
import io.candy.tick.util.VersionCompare
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ReleaseSummarySpan(
    val fromVersion: String,
    val toVersion: String,
    val releases: List<ReleaseRecord>,
    val isUpdateSpan: Boolean,
    val truncated: Boolean = false,
)

enum class ApkCrossCheckStatus {
    CONSISTENT,
    ATTENTION,
    UNVERIFIED,
}

data class ApkCrossCheckResult(
    val status: ApkCrossCheckStatus,
    val detail: String,
)

data class ReleaseSummaryReport(
    val breaking: List<String>,
    val features: List<String>,
    val fixes: List<String>,
    val apkCrossCheck: ApkCrossCheckResult? = null,
) {
    val isEmpty: Boolean
        get() = breaking.isEmpty() && features.isEmpty() && fixes.isEmpty() && apkCrossCheck == null
}

sealed interface ReleaseSummaryResult {
    data class Success(val report: ReleaseSummaryReport, val fromCache: Boolean) : ReleaseSummaryResult
    data class Failure(val errorCode: String) : ReleaseSummaryResult
}

/**
 * 跨版本更新速读引擎：
 * 1. 自动截取「已装版本 → 最新版」之间（或最近若干版本）的发布说明；
 * 2. 复用 [Translator] 的 BYOK OpenAI 兼容通道与本机两级磁盘缓存；
 * 3. 可选联动 [PreInstallDiffReport] 静态体检结果，与发布说明交叉核对真实权限、SDK 与架构变化。
 */
object ReleaseSummaryEngine {

    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_UPDATE_RELEASES = 8
    private const val MAX_RECENT_RELEASES = 5
    private const val MAX_BODY_CHARS_PER_RELEASE = 1_400
    private const val MAX_TOTAL_NOTES_CHARS = 7_500

    /**
     * 选择要汇总的版本跨度：
     * - 若已关联本机版本且存在比本机更新的 Release：汇总 (localVersion, latest] 之间最多 8 个版本；
     * - 否则若列表至少有 2 个非草稿 Release：汇总最近最多 5 个版本。
     */
    fun selectSpan(
        releases: List<ReleaseRecord>,
        localVersion: String?,
    ): ReleaseSummarySpan? {
        val visible = releases.filter { !it.draft }
        if (visible.isEmpty()) return null

        val installed = localVersion?.trim()?.takeIf { it.isNotEmpty() }
        if (installed != null) {
            val newer = ArrayList<ReleaseRecord>()
            for (rel in visible) {
                val cmp = VersionCompare.compareInstalled(rel.tagName, installed)
                if (cmp != null && cmp > 0) {
                    newer += rel
                } else if (cmp != null && cmp <= 0) {
                    break
                } else if (rel.tagName.equals(installed, ignoreCase = true) ||
                    rel.tagName.removePrefix("v").equals(installed.removePrefix("v"), ignoreCase = true)
                ) {
                    break
                }
            }
            if (newer.size >= 2 || (newer.size == 1 && visible.size >= 2)) {
                val capped = newer.take(MAX_UPDATE_RELEASES)
                return ReleaseSummarySpan(
                    fromVersion = installed,
                    toVersion = capped.first().tagName,
                    releases = capped,
                    isUpdateSpan = true,
                    truncated = newer.size > MAX_UPDATE_RELEASES,
                )
            }
        }

        if (visible.size < 2) return null
        val recent = visible.take(MAX_RECENT_RELEASES)
        return ReleaseSummarySpan(
            fromVersion = recent.last().tagName,
            toVersion = recent.first().tagName,
            releases = recent,
            isUpdateSpan = false,
        )
    }

    suspend fun summarize(
        translator: Translator,
        repoSlug: String,
        span: ReleaseSummarySpan,
        targetLang: String,
        apkDiff: PreInstallDiffReport? = null,
        forceRefresh: Boolean = false,
    ): ReleaseSummaryResult {
        val expectApkCheck = apkDiff != null
        val cacheKey = buildCacheKey(repoSlug, span, apkDiff)
        if (!forceRefresh) {
            val cached = translator.getCachedByKey(cacheKey, targetLang)
            if (!cached.isNullOrBlank()) {
                val parsed = parseResponse(cached, expectApkCheck = expectApkCheck)
                if (!parsed.isEmpty && (!expectApkCheck || parsed.apkCrossCheck != null)) {
                    return ReleaseSummaryResult.Success(parsed, fromCache = true)
                }
            }
        }

        val systemPrompt = buildSystemPrompt(targetLang, includeApkCheck = expectApkCheck)
        val userPrompt = buildUserPrompt(repoSlug, span, apkDiff)
        val response = translator.complete(
            LlmRequest(
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                temperature = 0.2,
            ),
        )
        return response.fold(
            onSuccess = { llm ->
                val raw = llm.content.trim()
                val parsed = parseResponse(raw, expectApkCheck = expectApkCheck)
                if (parsed.isEmpty || (expectApkCheck && parsed.apkCrossCheck == null)) {
                    ReleaseSummaryResult.Failure("E-PARSE")
                } else {
                    translator.putCachedByKey(cacheKey, targetLang, raw)
                    ReleaseSummaryResult.Success(parsed, fromCache = false)
                }
            },
            onFailure = { err ->
                ReleaseSummaryResult.Failure(err.message?.takeIf { it.isNotBlank() } ?: "E-TR")
            },
        )
    }

    internal fun buildCacheKey(
        repoSlug: String,
        span: ReleaseSummarySpan,
        apkDiff: PreInstallDiffReport?,
    ): String = buildString {
        append("release-summary:v1|")
        append(repoSlug.lowercase())
        append('|')
        append(span.fromVersion)
        append("->")
        append(span.toVersion)
        append('|')
        span.releases.forEach { rel ->
            append(rel.tagName)
            append(':')
            append(rel.name.orEmpty())
            append(':')
            append(rel.body.length)
            append(':')
            append(rel.body)
            append(';')
        }
        if (apkDiff != null) {
            append("|apk:")
            append(apkDiff.isFirstInstall)
            append(':')
            append(apkDiff.installedSizeBytes)
            append("->")
            append(apkDiff.candidateSizeBytes)
            append(':')
            append(apkDiff.candidateAbi)
            append(':')
            append(apkDiff.abiDowngradedTo32Bit)
            append(':')
            append(apkDiff.alignmentDelta.name)
            append(':')
            append(apkDiff.installedTargetSdk)
            append("->")
            append(apkDiff.candidateTargetSdk)
            append(':')
            append(apkDiff.addedSensitivePermissions.joinToString(",") { it.name })
            append(':')
            append(apkDiff.addedSdks.joinToString(",") { it.label })
        }
    }

    internal fun buildSystemPrompt(targetLang: String, includeApkCheck: Boolean): String {
        val langInstruction = when (targetLang) {
            "zh-CN" -> "Simplified Chinese (简体中文)"
            "zh-TW" -> "Traditional Chinese (繁體中文)"
            "ja" -> "Japanese (日本語)"
            "ko" -> "Korean (한국어)"
            else -> "English"
        }
        val apkSchema = if (includeApkCheck) {
            """,
  "apkCrossCheck": {
    "status": "consistent" | "attention" | "unverified",
    "detail": "One concise sentence comparing the APK static facts against the release notes."
  }"""
        } else {
            ""
        }
        val apkRule = if (includeApkCheck) {
            "\n- For apkCrossCheck: use \"attention\" if the APK adds sensitive permissions, third-party SDKs, 32-bit downgrade, or 16KB regression NOT explained by the release notes; use \"consistent\" if they align with the notes or no risky additions exist; otherwise \"unverified\"."
        } else {
            ""
        }
        return """
You are a concise Android release-notes analyst.
Summarize the cross-version changes into strict JSON in $langInstruction.
Output ONLY valid JSON without markdown code fences or extra prose:
{
  "breaking": ["up to 3 short bullet strings for breaking changes or migration steps, empty array if none"],
  "features": ["up to 4 short bullet strings for notable new features or improvements"],
  "fixes": ["up to 3 short bullet strings for important bug fixes"]$apkSchema
}
Rules:
- Keep each bullet under 45 words, factual, neutral, and specific (preserve exact version tags like v1.6.0).
- Never invent changes not present in the release notes.
- Deduplicate repeated entries across intermediate versions.$apkRule
        """.trimIndent()
    }

    internal fun buildUserPrompt(
        repoSlug: String,
        span: ReleaseSummarySpan,
        apkDiff: PreInstallDiffReport?,
    ): String = buildString {
        appendLine("Repository: $repoSlug")
        val spanSuffix = if (span.truncated) {
            "latest ${span.releases.size} releases; older intermediate releases omitted"
        } else {
            "${span.releases.size} releases"
        }
        appendLine("Version span: ${span.fromVersion} -> ${span.toVersion} ($spanSuffix)")
        appendLine()
        appendLine("Release notes (newest first):")
        var remaining = MAX_TOTAL_NOTES_CHARS
        for (rel in span.releases) {
            if (remaining <= 0) break
            val header = "## ${rel.tagName}" + (rel.name?.takeIf { it.isNotBlank() && it != rel.tagName }?.let { " — $it" } ?: "")
            val rawBody = rel.body.trim().ifBlank { "(No release notes provided)" }
            val truncatedBody = if (rawBody.length > MAX_BODY_CHARS_PER_RELEASE) {
                rawBody.take(MAX_BODY_CHARS_PER_RELEASE) + "…"
            } else {
                rawBody
            }
            val block = "$header\n$truncatedBody\n\n"
            if (block.length <= remaining) {
                append(block)
                remaining -= block.length
            } else {
                append(block.take(remaining))
                remaining = 0
            }
        }
        if (apkDiff != null) {
            appendLine()
            appendLine("Local APK static inspection facts (${if (apkDiff.isFirstInstall) "first install" else "upgrade diff"}):")
            val perms = apkDiff.addedSensitivePermissions.map { it.name.removePrefix("android.permission.") }
            val sdks = apkDiff.addedSdks.map { it.labelEn.ifBlank { it.label } }
            appendLine("- Sensitive permissions: ${if (perms.isEmpty()) "none" else perms.joinToString(", ")}")
            appendLine("- Known third-party SDKs: ${if (sdks.isEmpty()) "none" else sdks.joinToString(", ")}")
            if (!apkDiff.isFirstInstall && apkDiff.installedSizeBytes > 0L && apkDiff.candidateSizeBytes > 0L) {
                val sign = if (apkDiff.sizeDeltaBytes >= 0) "+" else "-"
                appendLine(
                    "- Package size: ${CountFormat.formatBytes(apkDiff.installedSizeBytes)} -> " +
                        "${CountFormat.formatBytes(apkDiff.candidateSizeBytes)} ($sign${CountFormat.formatBytes(kotlin.math.abs(apkDiff.sizeDeltaBytes))})",
                )
            } else if (apkDiff.candidateSizeBytes > 0L) {
                appendLine("- Package size: ${CountFormat.formatBytes(apkDiff.candidateSizeBytes)}")
            }
            appendLine("- ABI: ${AbiCode.label(apkDiff.candidateAbi)} (downgradedTo32Bit=${apkDiff.abiDowngradedTo32Bit})")
            appendLine("- 16KB page alignment: ${apkDiff.alignmentDelta.name}")
            if (apkDiff.candidateTargetSdk > 0) {
                appendLine("- Target API: ${if (apkDiff.installedTargetSdk > 0 && !apkDiff.isFirstInstall) "${apkDiff.installedTargetSdk} -> " else ""}${apkDiff.candidateTargetSdk}")
            }
        }
    }

    internal fun parseResponse(raw: String, expectApkCheck: Boolean): ReleaseSummaryReport {
        val cleaned = stripCodeFence(raw)
        val jsonText = extractJsonObject(cleaned)
        if (jsonText != null) {
            val parsed = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull()
            if (parsed != null) {
                fun readList(key: String): List<String> = parsed[key]
                    ?.let { runCatching { it.jsonArray }.getOrNull() }
                    ?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull?.trim() }.getOrNull() }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    .orEmpty()

                val breaking = readList("breaking")
                val features = readList("features")
                val fixes = readList("fixes")
                val crossObj = parsed["apkCrossCheck"]?.let { runCatching { it.jsonObject }.getOrNull() }
                val crossCheck = if (expectApkCheck && crossObj != null) {
                    val statusRaw = crossObj["status"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                    val detail = crossObj["detail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (detail.isNotBlank()) {
                        val status = when (statusRaw) {
                            "consistent", "ok", "match" -> ApkCrossCheckStatus.CONSISTENT
                            "attention", "warning", "mismatch", "caution" -> ApkCrossCheckStatus.ATTENTION
                            else -> ApkCrossCheckStatus.UNVERIFIED
                        }
                        ApkCrossCheckResult(status = status, detail = detail)
                    } else null
                } else null

                if (breaking.isNotEmpty() || features.isNotEmpty() || fixes.isNotEmpty() || crossCheck != null) {
                    return ReleaseSummaryReport(
                        breaking = breaking,
                        features = features,
                        fixes = fixes,
                        apkCrossCheck = crossCheck,
                    )
                }
            }
        }

        // 兜底：若第三方自定义模型未严格返回 JSON，则提取非空行作为变更要点
        val fallbackLines = cleaned.lines()
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
            .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("}") }
            .take(6)
        return ReleaseSummaryReport(
            breaking = emptyList(),
            features = fallbackLines,
            fixes = emptyList(),
            apkCrossCheck = null,
        )
    }

    private fun stripCodeFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        val body = trimmed.substring(firstNewline + 1)
        val closing = body.lastIndexOf("```")
        return (if (closing >= 0) body.substring(0, closing) else body).trim()
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }
}
