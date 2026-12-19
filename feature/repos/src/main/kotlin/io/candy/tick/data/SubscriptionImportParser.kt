package io.candy.tick.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 订阅导入格式嗅探与解析：
 * 1. CandyTick 原生 JSON 备份（{"repos":[...]}）；
 * 2. Obtainium 导出 JSON（v2 {"schemaVersion":2,"apps":[...]}、旧版 {"apps":[...]} 或裸数组 [...]）；
 * 3. 多行 GitHub 仓库链接 / owner/repo 文本列表。
 */
object SubscriptionImportParser {

    enum class ExternalSourceKind { OBTAINIUM_JSON, URL_LIST }

    data class RepoSlug(val owner: String, val repo: String) {
        val key: String get() = "${owner.lowercase()}/${repo.lowercase()}"
    }

    sealed interface ParsedImport {
        data object CandyTickBackup : ParsedImport
        data class ExternalGitHub(
            val repos: List<RepoSlug>,
            val skippedNonGitHub: Int,
            val kind: ExternalSourceKind,
        ) : ParsedImport
        data object Invalid : ParsedImport
    }

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
    private val githubUrlRegex = Regex(
        """https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:[/?#].*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val slugRegex = Regex("""^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$""")
    private val reservedOwners = setOf(
        "apps", "collections", "enterprise", "explore", "features", "issues",
        "login", "marketplace", "new", "notifications", "organizations",
        "pricing", "pulls", "search", "security", "settings", "sponsors", "topics", "trending",
    )

    fun parse(rawText: String): ParsedImport {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ParsedImport.Invalid

        // 1) JSON 结构嗅探：CandyTick 原生备份 vs Obtainium 导出
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val element = runCatching { lenientJson.parseToJsonElement(trimmed) }.getOrNull()
            if (element is JsonObject && element["repos"] is JsonArray) {
                return ParsedImport.CandyTickBackup
            }
            val obtainiumApps = when {
                element is JsonObject && element["apps"] is JsonArray -> element["apps"] as JsonArray
                element is JsonArray && element.any { (it as? JsonObject)?.get("url") is JsonPrimitive } -> element
                else -> null
            }
            if (obtainiumApps != null) {
                return parseObtainiumApps(obtainiumApps)
            }
        }

        // 2) 多行 GitHub 链接或 owner/repo 列表
        return parseUrlLines(trimmed)
    }

    private fun parseObtainiumApps(apps: JsonArray): ParsedImport {
        val seen = LinkedHashSet<String>()
        val repos = mutableListOf<RepoSlug>()
        var skippedNonGitHub = 0
        for (item in apps) {
            val obj = item as? JsonObject ?: continue
            val url = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (url.isEmpty()) continue
            val slug = extractGitHubSlug(url)
            if (slug == null) {
                skippedNonGitHub++
            } else if (seen.add(slug.key)) {
                repos += slug
            }
        }
        return if (repos.isEmpty() && skippedNonGitHub == 0) {
            ParsedImport.Invalid
        } else {
            ParsedImport.ExternalGitHub(repos, skippedNonGitHub, ExternalSourceKind.OBTAINIUM_JSON)
        }
    }

    private fun parseUrlLines(text: String): ParsedImport {
        val seen = LinkedHashSet<String>()
        val repos = mutableListOf<RepoSlug>()
        var skipped = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim().trimStart('-', '*', '•').trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val slug = extractGitHubSlug(line)
            if (slug == null) {
                skipped++
            } else if (seen.add(slug.key)) {
                repos += slug
            }
        }
        return if (repos.isEmpty()) {
            ParsedImport.Invalid
        } else {
            ParsedImport.ExternalGitHub(repos, skipped, ExternalSourceKind.URL_LIST)
        }
    }

    fun extractGitHubSlug(raw: String): RepoSlug? {
        val cleaned = raw.trim().trimEnd('/')
        val urlMatch = githubUrlRegex.find(cleaned)
        if (urlMatch != null) {
            return validSlug(urlMatch.groupValues[1], urlMatch.groupValues[2])
        }
        val bareMatch = slugRegex.matchEntire(cleaned)
        if (bareMatch != null) {
            return validSlug(bareMatch.groupValues[1], bareMatch.groupValues[2])
        }
        return null
    }

    private fun validSlug(owner: String, rawRepo: String): RepoSlug? {
        val repo = rawRepo.removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank()) return null
        if (owner == "." || owner == ".." || repo == "." || repo == "..") return null
        if (owner.lowercase() in reservedOwners) return null
        return RepoSlug(owner, repo)
    }
}
