package io.candy.tick.util

import java.net.URLDecoder
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * README 内链接点击后的分类路由动作。
 */
sealed interface ReadmeLinkAction {
    /** 页内标题锚点跳转（如 `#installation`） */
    data class Anchor(val slug: String) : ReadmeLinkAction

    /** 同仓库 Markdown 文档页内切换（如多语言 `./README_zh.md`） */
    data class InRepoMarkdown(
        val path: String,
        val ref: String? = null,
        val anchor: String? = null,
    ) : ReadmeLinkAction

    /** 同仓库 Releases 页面或指定 Tag 跳转 */
    data class InRepoReleases(val tag: String? = null) : ReadmeLinkAction

    /** 同仓库 Commits 页面跳转 */
    data object InRepoCommits : ReadmeLinkAction

    /** 同仓库 Release 下的 Android 安装包直链 */
    data class DirectPackageDownload(
        val url: String,
        val fileName: String,
        val tag: String? = null,
    ) : ReadmeLinkAction

    /** 其余链接（补全为完整外部 URL 后由系统浏览器打开） */
    data class ExternalUrl(val url: String) : ReadmeLinkAction
}

/**
 * GitHub README 链接与相对路径分类解析器。
 * 统一识别多语言 `.md`、页内锚点、Release/Commit 跳转、APK 直链、相对图片地址与外部链接。
 */
object ReadmeLinkResolver {

    private val markdownExtensions = setOf("md", "markdown", "mdown", "mkdn", "mkd")
    private val mdImageRegex = Regex("""(!\[[^\]]*]\()([^)\s]+)([^)]*\))""")
    private val htmlImgSrcRegex = Regex("""(<img\b[^>]*?\bsrc\s*=\s*)(["'])([^"']+)\2""", RegexOption.IGNORE_CASE)
    private val htmlSourceSrcsetRegex = Regex("""(<source\b[^>]*?\bsrcset\s*=\s*)(["'])([^"']+)\2""", RegexOption.IGNORE_CASE)

    /**
     * 将 Markdown 正文中的相对图片路径（`![alt](...)`、`<img src="...">` 与 `<source srcset="...">`）
     * 以及 GitHub `blob` 图片链接改写为 `raw.githubusercontent.com` 绝对地址，跳过围栏代码块（``` / ~~~）。
     */
    fun rewriteRelativeImageUrls(
        markdown: String,
        owner: String,
        repo: String,
        branch: String,
        currentPath: String,
    ): String {
        if (!markdown.contains("![") &&
            !markdown.contains("<img", ignoreCase = true) &&
            !markdown.contains("<source", ignoreCase = true)
        ) return markdown
        val lines = markdown.lines()
        val out = StringBuilder(markdown.length + 64)
        var inFence = false
        var fenceChar = '`'
        for ((idx, line) in lines.withIndex()) {
            if (idx > 0) out.append('\n')
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val ch = trimmed[0]
                if (!inFence) {
                    inFence = true
                    fenceChar = ch
                } else if (ch == fenceChar) {
                    inFence = false
                }
                out.append(line)
                continue
            }
            if (inFence) {
                out.append(line)
                continue
            }
            var rewritten = line
            if (rewritten.contains("![")) {
                rewritten = mdImageRegex.replace(rewritten) { m ->
                    val resolved = resolveImageUrl(m.groupValues[2], owner, repo, branch, currentPath)
                    "${m.groupValues[1]}$resolved${m.groupValues[3]}"
                }
            }
            if (rewritten.contains("<img", ignoreCase = true)) {
                rewritten = htmlImgSrcRegex.replace(rewritten) { m ->
                    val resolved = resolveImageUrl(m.groupValues[3], owner, repo, branch, currentPath)
                    "${m.groupValues[1]}${m.groupValues[2]}$resolved${m.groupValues[2]}"
                }
            }
            if (rewritten.contains("<source", ignoreCase = true)) {
                rewritten = htmlSourceSrcsetRegex.replace(rewritten) { m ->
                    val rawSrcset = m.groupValues[3].trim()
                    val firstUrl = rawSrcset.substringBefore(',').trim().substringBefore(' ').trim()
                    val resolved = resolveImageUrl(firstUrl, owner, repo, branch, currentPath)
                    "${m.groupValues[1]}${m.groupValues[2]}$resolved${m.groupValues[2]}"
                }
            }
            out.append(rewritten)
        }
        return out.toString()
    }

    /**
     * 生成当前 Markdown 文件所在目录的 `raw.githubusercontent.com` 基准 URL，
     * 用于将相对路径图片和相对路径 `.md` 链接解析为完整地址。
     */
    fun baseUrlFor(
        owner: String,
        repo: String,
        branch: String,
        currentPath: String,
    ): String {
        val dir = currentPath.trim('/').substringBeforeLast('/', missingDelimiterValue = "")
        val builder = "https://raw.githubusercontent.com".toHttpUrl().newBuilder()
            .addPathSegment(owner)
            .addPathSegment(repo)
        branch.trim('/').split('/').filter { it.isNotEmpty() }.forEach(builder::addPathSegment)
        if (dir.isNotEmpty()) {
            dir.split('/').filter { it.isNotEmpty() }.forEach(builder::addPathSegment)
        }
        // 末尾补空段形成尾斜杠，确保 resolve() 将其视为目录而非文件名
        builder.addPathSegment("")
        return builder.build().toString()
    }

    private val EXPLICIT_SCHEME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")

    /**
     * 将 README 中出现的相对图片路径或 GitHub `blob` 图片链接解析为可直接拉取的绝对 URL。
     */
    fun resolveImageUrl(
        rawUrl: String,
        owner: String,
        repo: String,
        branch: String,
        currentPath: String,
    ): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return rawUrl
        if (trimmed.startsWith("data:", ignoreCase = true)) {
            return if (trimmed.startsWith("data:image/", ignoreCase = true)) rawUrl else ""
        }
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed != null) {
            val host = parsed.host.lowercase()
            val segments = parsed.pathSegments.filter { it.isNotEmpty() }
            if ((host == "github.com" || host == "www.github.com") &&
                segments.size >= 5 &&
                segments[2].equals("blob", ignoreCase = true)
            ) {
                return "https://raw.githubusercontent.com".toHttpUrl().newBuilder()
                    .addPathSegment(segments[0])
                    .addPathSegment(segments[1])
                    .apply { segments.drop(3).forEach(::addPathSegment) }
                    .build()
                    .toString()
            }
            return trimmed
        }
        if (trimmed.startsWith("//")) return "https:$trimmed"
        if (EXPLICIT_SCHEME_REGEX.containsMatchIn(trimmed)) return ""
        val resolved = if (trimmed.startsWith("/")) {
            val repoRoot = baseUrlFor(owner, repo, branch, "README.md").toHttpUrl()
            repoRoot.resolve(trimmed.removePrefix("/"))
        } else {
            baseUrlFor(owner, repo, branch, currentPath).toHttpUrl().resolve(trimmed)
        }
        return resolved?.toString().orEmpty()
    }

    /**
     * 对 README 内点击到的任意链接进行分类。
     */
    fun resolve(
        rawUrl: String,
        owner: String,
        repo: String,
        branch: String,
        currentPath: String,
    ): ReadmeLinkAction {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ReadmeLinkAction.ExternalUrl(rawUrl)

        // 1) 纯页内锚点 `#section`
        if (trimmed.startsWith("#")) {
            val slug = decodeFragment(trimmed.removePrefix("#"))
            return if (slug.isNotEmpty()) ReadmeLinkAction.Anchor(slug)
            else ReadmeLinkAction.ExternalUrl(rawUrl)
        }

        // 2) 非 http/https（如 mailto:）直接交由系统处理
        if (trimmed.contains("://") || trimmed.startsWith("mailto:", ignoreCase = true)) {
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return ReadmeLinkAction.ExternalUrl(trimmed)
            }
        }

        // 3) 若传入的是未展开的相对链接，先按规则解析为绝对 URL
        val base = baseUrlFor(owner, repo, branch, currentPath).toHttpUrl()
        val parsed = trimmed.toHttpUrlOrNull() ?: run {
            if (trimmed.startsWith("/") && !trimmed.startsWith("//")) {
                val repoPrefix = "/$owner/$repo"
                if (trimmed.equals(repoPrefix, ignoreCase = true) ||
                    trimmed.startsWith("$repoPrefix/", ignoreCase = true) ||
                    trimmed.startsWith("$repoPrefix#", ignoreCase = true) ||
                    trimmed.startsWith("$repoPrefix?", ignoreCase = true)
                ) {
                    "https://github.com$trimmed".toHttpUrlOrNull()
                } else {
                    val repoRoot = baseUrlFor(owner, repo, branch, "README.md").toHttpUrl()
                    repoRoot.resolve(trimmed.removePrefix("/"))
                }
            } else {
                base.resolve(trimmed)
            }
        } ?: return ReadmeLinkAction.ExternalUrl(trimmed)

        val host = parsed.host.lowercase()
        val segments = parsed.pathSegments.filter { it.isNotEmpty() }
        val fragment = parsed.fragment?.let(::decodeFragment)?.takeIf { it.isNotEmpty() }
        val normalizedCurrentPath = currentPath.trim('/')
        val currentDir = normalizedCurrentPath.substringBeforeLast('/', missingDelimiterValue = "")

        // 4) raw.githubusercontent.com/{owner}/{repo}/{ref}/{path...}
        if (host == "raw.githubusercontent.com" && segments.size >= 2 &&
            segments[0].equals(owner, ignoreCase = true) &&
            segments[1].equals(repo, ignoreCase = true)
        ) {
            val rest = segments.drop(2)
            val (ref, relPath) = splitRefAndPath(rest, branch)

            // 同分支同目录空路径或同文件 + fragment
            if (fragment != null && (ref.isEmpty() || ref == branch) &&
                (relPath.isEmpty() || relPath == currentDir ||
                    relPath.equals(normalizedCurrentPath, ignoreCase = true))
            ) {
                return ReadmeLinkAction.Anchor(fragment)
            }

            if (relPath.isNotEmpty() && isMarkdownPath(relPath)) {
                return ReadmeLinkAction.InRepoMarkdown(
                    path = relPath,
                    ref = ref.takeIf { it.isNotEmpty() && it != branch },
                    anchor = fragment,
                )
            }

            // 非 Markdown 相对源码文件/目录：还原为 GitHub blob/tree 网页地址供外部浏览器打开
            if (relPath.isNotEmpty()) {
                val isDir = parsed.encodedPath.endsWith("/")
                return ReadmeLinkAction.ExternalUrl(
                    buildGitHubBlobUrl(
                        owner = owner,
                        repo = repo,
                        branch = ref.ifEmpty { branch },
                        path = relPath,
                        fragment = fragment,
                        kind = if (isDir) "tree" else "blob",
                    ),
                )
            }
            return ReadmeLinkAction.ExternalUrl(buildGitHubRepoUrl(owner, repo))
        }

        // 5) github.com/{owner}/{repo}/...
        if ((host == "github.com" || host == "www.github.com") && segments.size >= 2 &&
            segments[0].equals(owner, ignoreCase = true) &&
            segments[1].equals(repo, ignoreCase = true)
        ) {
            val sub = segments.drop(2)
            // 仓库根地址 + 锚点（如 https://github.com/owner/repo#usage）
            if (sub.isEmpty()) {
                return if (fragment != null) ReadmeLinkAction.Anchor(fragment)
                else ReadmeLinkAction.ExternalUrl(parsed.toString())
            }

            when (sub[0].lowercase()) {
                "blob", "raw" -> {
                    val rest = sub.drop(1)
                    val (ref, relPath) = splitRefAndPath(rest, branch)
                    if (relPath.isNotEmpty() && isMarkdownPath(relPath)) {
                        if (fragment != null && relPath.equals(normalizedCurrentPath, ignoreCase = true) &&
                            (ref.isEmpty() || ref == branch)
                        ) {
                            return ReadmeLinkAction.Anchor(fragment)
                        }
                        return ReadmeLinkAction.InRepoMarkdown(
                            path = relPath,
                            ref = ref.takeIf { it.isNotEmpty() && it != branch },
                            anchor = fragment,
                        )
                    }
                }

                "releases" -> {
                    // /releases 或 /releases/latest
                    if (sub.size == 1 || (sub.size == 2 && sub[1].equals("latest", ignoreCase = true))) {
                        return ReadmeLinkAction.InRepoReleases(tag = null)
                    }
                    // /releases/tag/{tag}
                    if (sub.size >= 3 && sub[1].equals("tag", ignoreCase = true)) {
                        val tag = sub.drop(2).joinToString("/")
                        return ReadmeLinkAction.InRepoReleases(tag = tag)
                    }
                    // /releases/latest/download/{file}
                    if (sub.size == 4 && sub[1].equals("latest", ignoreCase = true) &&
                        sub[2].equals("download", ignoreCase = true)
                    ) {
                        val fileName = sub[3]
                        if (ApkPicker.isPackageAsset(fileName)) {
                            return ReadmeLinkAction.DirectPackageDownload(
                                url = parsed.toString(),
                                fileName = fileName,
                                tag = null,
                            )
                        }
                    }
                    // /releases/download/{tag}/{file}
                    if (sub.size >= 4 && sub[1].equals("download", ignoreCase = true)) {
                        val fileName = sub.last()
                        val tag = sub.subList(2, sub.size - 1).joinToString("/")
                        if (ApkPicker.isPackageAsset(fileName)) {
                            return ReadmeLinkAction.DirectPackageDownload(
                                url = parsed.toString(),
                                fileName = fileName,
                                tag = tag,
                            )
                        }
                    }
                }

                "commits" -> return ReadmeLinkAction.InRepoCommits
            }
        }

        return ReadmeLinkAction.ExternalUrl(parsed.toString())
    }

    private fun splitRefAndPath(rest: List<String>, knownBranch: String): Pair<String, String> {
        if (rest.isEmpty()) return "" to ""
        val branchSegs = knownBranch.trim('/').split('/').filter { it.isNotEmpty() }
        if (branchSegs.isNotEmpty() && rest.size >= branchSegs.size &&
            rest.subList(0, branchSegs.size) == branchSegs
        ) {
            return knownBranch to rest.drop(branchSegs.size).joinToString("/")
        }
        return rest.first() to rest.drop(1).joinToString("/")
    }

    private fun isMarkdownPath(path: String): Boolean {
        val ext = path.substringAfterLast('/', path).substringAfterLast('.', "").lowercase()
        return ext in markdownExtensions
    }

    private fun decodeFragment(raw: String): String =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw).trim()

    private fun buildGitHubRepoUrl(owner: String, repo: String): String =
        "https://github.com".toHttpUrl().newBuilder()
            .addPathSegment(owner)
            .addPathSegment(repo)
            .build()
            .toString()

    private fun buildGitHubBlobUrl(
        owner: String,
        repo: String,
        branch: String,
        path: String,
        fragment: String?,
        kind: String = "blob",
    ): String = "https://github.com".toHttpUrl().newBuilder()
        .addPathSegment(owner)
        .addPathSegment(repo)
        .addPathSegment(kind)
        .apply {
            branch.trim('/').split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment)
            path.trim('/').split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment)
            if (!fragment.isNullOrEmpty()) fragment(fragment)
        }
        .build()
        .toString()
}
