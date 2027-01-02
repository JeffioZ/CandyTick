package io.candy.tick.util

/** 本机应用开源仓库候选来源 */
enum class RepoHintSource {
    /** 来自 AndroidManifest.xml `<meta-data>` 显式声明的 GitHub 仓库链接 */
    MANIFEST,

    /** 来自 `io.github.<owner>.<repo>` / `com.github.<owner>.<repo>` 包名规范反推 */
    PACKAGE_NAME,
}

data class ExtractedRepoHint(
    val owner: String,
    val repo: String,
    val source: RepoHintSource,
)

/**
 * 纯本地、零外部目录依赖的 GitHub 仓库线索提取器：
 * 1. 优先从 AndroidManifest `<meta-data>` 中提取规范化 GitHub 仓库链接（过滤已知第三方 SDK 键）；
 * 2. 其次按 `io.github.<owner>.<repo>` / `com.github.<owner>.<repo>` 社区包名约定反推候选仓库。
 */
object InstalledRepoHintExtractor {

    private val IGNORED_META_KEY_PREFIXES = listOf(
        "com.google.",
        "androidx.",
        "android.",
        "com.facebook.",
        "com.huawei.",
        "com.xiaomi.",
        "com.heytap.",
        "com.oplus.",
        "com.vivo.",
        "com.tencent.",
        "com.alibaba.",
        "com.bytedance.",
        "io.sentry.",
        "com.crashlytics.",
        "com.appsflyer.",
        "com.umeng.",
        "cn.jpush.",
    )

    private val IGNORED_LIBRARY_OWNERS = setOf(
        "google",
        "androidx",
        "kotlin",
        "jetbrains",
        "square",
        "facebook",
        "firebase",
        "apache",
    )

    private val RESERVED_GITHUB_PATHS = setOf(
        "sponsors",
        "orgs",
        "topics",
        "users",
        "apps",
        "marketplace",
        "settings",
        "features",
        "about",
        "explore",
        "search",
        "security",
        "advisories",
        "collections",
        "events",
        "pricing",
        "login",
        "signup",
        "issues",
        "pulls",
        "notifications",
    )

    private val BUILD_VARIANT_SUFFIXES = setOf(
        "debug",
        "release",
        "beta",
        "alpha",
        "nightly",
        "canary",
        "dev",
        "foss",
        "fdroid",
        "libre",
        "play",
        "lite",
    )

    private val GITHUB_URL_IN_TEXT = Regex(
        """https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:[/?#][^\s"'<>]*)?""",
        RegexOption.IGNORE_CASE,
    )

    private val VALID_OWNER = Regex("""^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$""")
    private val VALID_REPO = Regex("""^[A-Za-z0-9_.-]{1,100}$""")

    fun extractBest(
        packageName: String,
        metaData: Map<String, String>,
    ): ExtractedRepoHint? {
        extractFromMetaData(metaData)?.let { return it }
        return extractFromPackageName(packageName)
    }

    fun extractFromMetaData(metaData: Map<String, String>): ExtractedRepoHint? {
        if (metaData.isEmpty()) return null
        // 优先检查语义最明确的 key（包含 source / repo / github），再扫描其余业务 key
        val ordered = metaData.entries
            .filter { (key, value) ->
                value.isNotBlank() && IGNORED_META_KEY_PREFIXES.none { key.startsWith(it, ignoreCase = true) }
            }
            .sortedByDescending { (key, _) ->
                val lower = key.lowercase()
                when {
                    lower.contains("github") || lower.contains("source") || lower.contains("repo") -> 1
                    else -> 0
                }
            }
        for ((key, rawValue) in ordered) {
            val trimmed = rawValue.trim()
            val directUrl = GITHUB_URL_IN_TEXT.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
            val parsed = when {
                directUrl != null -> UrlParser.parse(directUrl)
                key.contains("github", ignoreCase = true) || key.contains("repo", ignoreCase = true) ->
                    UrlParser.parse(trimmed.trimEnd('.', ',', ';'))
                else -> null
            } ?: continue
            val (owner, rawRepo) = parsed
            val repo = rawRepo.trimEnd('.')
            val ownerLower = owner.lowercase()
            if (ownerLower in IGNORED_LIBRARY_OWNERS || ownerLower in RESERVED_GITHUB_PATHS) continue
            if (!VALID_OWNER.matches(owner) || !VALID_REPO.matches(repo)) continue
            return ExtractedRepoHint(owner = owner, repo = repo, source = RepoHintSource.MANIFEST)
        }
        return null
    }

    fun extractFromPackageName(packageName: String): ExtractedRepoHint? {
        val parts = packageName.trim().split('.').filter { it.isNotEmpty() }
        if (parts.size < 4) return null
        val isGithubPrefix = (parts[0].equals("io", ignoreCase = true) || parts[0].equals("com", ignoreCase = true)) &&
            parts[1].equals("github", ignoreCase = true)
        if (!isGithubPrefix) return null

        val owner = parts[2]
        if (!VALID_OWNER.matches(owner) || owner.lowercase() in IGNORED_LIBRARY_OWNERS) return null

        val repoParts = parts.subList(3, parts.size).toMutableList()
        while (repoParts.size > 1 && repoParts.last().lowercase() in BUILD_VARIANT_SUFFIXES) {
            repoParts.removeAt(repoParts.lastIndex)
        }
        val repo = repoParts.joinToString(".")
        if (repo.isEmpty() || !VALID_REPO.matches(repo)) return null
        return ExtractedRepoHint(owner = owner, repo = repo, source = RepoHintSource.PACKAGE_NAME)
    }
}
