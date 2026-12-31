package io.candy.tick.data

import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.parseInstant
import io.candy.tick.util.VersionCompare
import io.candy.tick.util.runQuietly
import java.io.StringReader
import java.net.URLDecoder
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.w3c.dom.Element
import org.xml.sax.InputSource

/**
 * GitHub 自更新 Atom Feed 与网页兜底解析器（从 GitHubApi.kt 拆离）。
 * 负责无 API 配额时的 Atom XML 解析、HTML→Markdown 转换与版本号择优。
 */
object GitHubAtomFallback {
    private val HEADING_REGEX = Regex("""<h([1-6])[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LIST_ITEM_REGEX = Regex("""<li[^>]*>(.*?)</li>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LINK_REGEX = Regex("""<a\s+[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val CODE_REGEX = Regex("""<code[^>]*>(.*?)</code>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val STRONG_REGEX = Regex("""<(?:strong|b)(?:\s[^>]*)?>(.*?)</(?:strong|b)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val EM_REGEX = Regex("""<(?:em|i)(?:\s[^>]*)?>(.*?)</(?:em|i)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val BLOCK_END_REGEX = Regex("""</(?:p|ul|ol|div|blockquote)>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val CODE_INNER_HTML_TAG_REGEX = Regex(
        """</?(?:span|a|strong|em|b|i|br|div|p|code|pre|mark|small|sub|sup|ins|del|u|s)(?:\s+[^>]*)?/?>""",
        RegexOption.IGNORE_CASE,
    )
    private val MULTI_BLANK_LINE_REGEX = Regex("""\n{3,}""")

    fun parseSelfReleasesAtom(xml: String, owner: String, repo: String): List<ReleaseRecord> {
        val cleaned = xml.removePrefix("\uFEFF").trimStart()
        val prologEnd = cleaned.indexOf("<feed", ignoreCase = true).takeIf { it >= 0 } ?: minOf(cleaned.length, 512)
        val prolog = cleaned.substring(0, prologEnd)
        if (prolog.contains("<!DOCTYPE", ignoreCase = true) || prolog.contains("<!ENTITY", ignoreCase = true)) {
            throw IllegalArgumentException("DOCTYPE/ENTITY declarations are not allowed in Atom feed")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isExpandEntityReferences = false
            runQuietly { isXIncludeAware = false }
            runQuietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runQuietly { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runQuietly { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val builder = factory.newDocumentBuilder().apply {
            setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
        val doc = builder.parse(InputSource(StringReader(cleaned)))
        val entries = doc.getElementsByTagName("entry")
        val result = ArrayList<ReleaseRecord>(entries.length)
        for (i in 0 until entries.length) {
            val entry = entries.item(i) as? Element ?: continue
            var tagFromLink: String? = null
            var tagFromId: String? = null
            var updated: Instant? = null
            var contentHtml = ""
            val children = entry.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j) as? Element ?: continue
                when (child.tagName) {
                    "link" -> {
                        val rel = child.getAttribute("rel")
                        if (tagFromLink == null && (rel.isEmpty() || rel == "alternate")) {
                            tagFromLink = extractTagFromReleaseLocation(child.getAttribute("href"))
                        }
                    }
                    "id" -> {
                        val raw = child.textContent?.trim().orEmpty()
                        if (raw.contains('/')) {
                            tagFromId = raw.substringAfterLast('/').takeIf { it.isNotBlank() }
                        }
                    }
                    "updated" -> updated = parseInstant(child.textContent?.trim())
                    "content" -> contentHtml = child.textContent.orEmpty()
                }
            }
            val tag = (tagFromLink ?: tagFromId)?.trim().orEmpty()
            if (tag.isEmpty() || tag.contains('/')) continue
            result += buildSelfFallbackRelease(
                owner = owner,
                repo = repo,
                tag = tag,
                publishedAt = updated,
                body = atomHtmlToMarkdown(contentHtml),
                prerelease = VersionCompare.isPrerelease(tag),
            )
        }
        return result
    }

    fun extractTagFromReleaseLocation(location: String?): String? {
        if (location.isNullOrBlank()) return null
        val path = location.substringBefore('#').substringBefore('?')
        val marker = "/releases/tag/"
        val idx = path.indexOf(marker)
        if (idx < 0) return null
        val rawTag = path.substring(idx + marker.length).trimEnd('/')
        if (rawTag.isEmpty() || rawTag.contains('/')) return null
        return runCatching { URLDecoder.decode(rawTag.replace("+", "%2B"), Charsets.UTF_8.name()) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.contains('/') }
    }

    fun atomHtmlToMarkdown(html: String): String {
        if (html.isBlank()) return ""
        var text = html.replace("\r\n", "\n").replace('\r', '\n')
        // Protect <code>...</code> inner text from subsequent HTML_TAG_REGEX stripping (e.g. List<String>),
        // while still stripping GitHub syntax-highlighting / inline HTML wrapper tags (e.g. <span class="pl-k">).
        val codeSpans = ArrayList<String>()
        text = CODE_REGEX.replace(text) { m ->
            val token = "\u0000CODE${codeSpans.size}\u0000"
            val cleaned = CODE_INNER_HTML_TAG_REGEX.replace(m.groupValues[1], "")
            codeSpans += "`$cleaned`"
            token
        }
        text = HEADING_REGEX.replace(text) { m ->
            val level = m.groupValues[1].toInt().coerceIn(1, 6)
            val inner = HTML_TAG_REGEX.replace(m.groupValues[2], "").trim()
            "\n\n${"#".repeat(level)} $inner\n\n"
        }
        text = LIST_ITEM_REGEX.replace(text) { m ->
            "\n- ${m.groupValues[1].trim()}"
        }
        text = LINK_REGEX.replace(text) { m ->
            val href = m.groupValues[1].trim()
            val label = HTML_TAG_REGEX.replace(m.groupValues[2], "").trim().ifEmpty { href }
            "[$label]($href)"
        }
        text = STRONG_REGEX.replace(text) { m -> "**${m.groupValues[1]}**" }
        text = EM_REGEX.replace(text) { m -> "*${m.groupValues[1]}*" }
        text = BR_REGEX.replace(text, "\n")
        text = BLOCK_END_REGEX.replace(text, "\n\n")
        text = HTML_TAG_REGEX.replace(text, "")
        if (codeSpans.isNotEmpty()) {
            val restored = StringBuilder(text.length + 32)
            var pos = 0
            while (pos < text.length) {
                val start = text.indexOf("\u0000CODE", pos)
                if (start < 0) {
                    restored.append(text, pos, text.length)
                    break
                }
                restored.append(text, pos, start)
                val end = text.indexOf('\u0000', start + 5)
                val idx = if (end > start + 5) text.substring(start + 5, end).toIntOrNull() else null
                if (idx != null && idx in codeSpans.indices) {
                    restored.append(codeSpans[idx])
                    pos = end + 1
                } else {
                    restored.append(text[start])
                    pos = start + 1
                }
            }
            text = restored.toString()
        }
        text = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        return text.lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(MULTI_BLANK_LINE_REGEX, "\n\n")
            .trim()
    }

    fun buildSelfFallbackRelease(
        owner: String,
        repo: String,
        tag: String,
        publishedAt: Instant?,
        body: String,
        prerelease: Boolean,
    ): ReleaseRecord {
        val apkName = "candytick-$tag.apk"
        val apkUrl = GITHUB_WEB_URL.newBuilder()
            .addPathSegment(owner)
            .addPathSegment(repo)
            .addPathSegment("releases")
            .addPathSegment("download")
            .addPathSegment(tag)
            .addPathSegment(apkName)
            .build()
            .toString()
        return ReleaseRecord(
            tagName = tag,
            name = null,
            publishedAt = publishedAt,
            body = body,
            prerelease = prerelease,
            draft = false,
            apkAssets = listOf(ApkAsset(name = apkName, url = apkUrl, size = 0L)),
        )
    }

    private val GITHUB_WEB_URL = "https://github.com".toHttpUrl()

    fun pickLatestRelease(releases: List<ReleaseRecord>): ReleaseRecord? {
        if (releases.isEmpty()) return null
        var bestComparable: ReleaseRecord? = null
        for (candidate in releases) {
            if (!VersionCompare.isComparableFormat(candidate.tagName)) continue
            val current = bestComparable
            if (current == null) {
                bestComparable = candidate
            } else {
                val cmp = VersionCompare.compare(candidate.tagName, current.tagName)
                if (cmp != null && cmp > 0) bestComparable = candidate
            }
        }
        return bestComparable ?: releases.first()
    }
}
