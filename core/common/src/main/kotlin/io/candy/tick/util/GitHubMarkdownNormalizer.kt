package io.candy.tick.util

/**
 * GitHub 风格 Markdown 兼容归一化器（纯 Kotlin，可单测）。
 *
 * 将 GitHub README / Release Notes 中常见、但纯 GFM 渲染器无法直接建树的混写 HTML
 * 转换为标准 GFM Markdown 与轻量化布局标记：
 * - 完整保护围栏代码块（``` / ~~~）与单行/跨行行内代码（`...` / ``a ` b``）不被改写；
 * - 移除 HTML 注释，还原常用空白与属性实体；
 * - 按当前亮/暗主题展开 `<picture><source><img/></picture>` 与 `#gh-dark/light-mode-only`；
 * - 将 HTML `<table>`、`<h1..h6>`、`<a><img></a>`、`<img>`、`<a>`、`<blockquote>`、`<ul>/<ol>/<li>`、
 *   常见行内格式标签（`<b>`/`<strong>`/`<i>`/`<em>`/`<s>`/`<del>`/`<code>`/`<kbd>`）与 `<br>`/`<hr>` 归一化；
 * - 剥离跨块排版外壳标签（`<div align="center">`、`<center>`、`<p align="center">`、`<dl>` 等），
 *   保留居中与 `<details>/<summary>` 折叠块语义，并折叠 HTML 块内普通行的行首缩进。
 */
object GitHubMarkdownNormalizer {

    private const val ATTRS = """(?:[^>"']|"[^"]*"|'[^']*')*?"""

    private val htmlCommentRegex = Regex("""<!--[\s\S]*?-->""")
    private val detailsBlockRegex = Regex(
        """<details\b$ATTRS>\s*<summary\b$ATTRS>([\s\S]*?)</summary\s*>([\s\S]*?)</details\s*>""",
        RegexOption.IGNORE_CASE,
    )
    private val detailsOpenRegex = Regex("""<details\b$ATTRS>""", RegexOption.IGNORE_CASE)
    private val detailsCloseRegex = Regex("""</details\s*>""", RegexOption.IGNORE_CASE)
    private val summaryRegex = Regex("""<summary\b$ATTRS>([\s\S]*?)</summary\s*>""", RegexOption.IGNORE_CASE)
    private val pictureRegex = Regex("""<picture\b$ATTRS>([\s\S]*?)</picture\s*>""", RegexOption.IGNORE_CASE)
    private val sourceTagRegex = Regex("""<source\b($ATTRS)/?>""", RegexOption.IGNORE_CASE)
    private val imgTagRegex = Regex("""<img\b($ATTRS)/?>""", RegexOption.IGNORE_CASE)
    private val linkedImgRegex = Regex(
        """<a\b($ATTRS)>\s*<img\b($ATTRS)/?>\s*</a\s*>""",
        RegexOption.IGNORE_CASE,
    )
    private val htmlTableRegex = Regex("""<table\b($ATTRS)>([\s\S]*?)</table\s*>""", RegexOption.IGNORE_CASE)
    private val tableRowRegex = Regex("""<tr\b$ATTRS>([\s\S]*?)</tr\s*>""", RegexOption.IGNORE_CASE)
    private val tableCellRegex = Regex("""<(th|td)\b($ATTRS)>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlSubSmallRegex = Regex("""<(sub|small)\b$ATTRS>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlHeadingRegex = Regex("""<h([1-6])\b($ATTRS)>([\s\S]*?)</h\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlBlockquoteRegex = Regex("""<blockquote\b$ATTRS>([\s\S]*?)</blockquote\s*>""", RegexOption.IGNORE_CASE)
    private val htmlListRegex = Regex("""<(ul|ol)\b$ATTRS>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlListItemRegex = Regex("""<li\b$ATTRS>([\s\S]*?)</li\s*>""", RegexOption.IGNORE_CASE)
    private val htmlLinkRegex = Regex("""<a\b($ATTRS)>([\s\S]*?)</a\s*>""", RegexOption.IGNORE_CASE)
    private val htmlStrongRegex = Regex("""<(strong|b)\b$ATTRS>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlEmRegex = Regex("""<(em|i)\b$ATTRS>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlStrikeRegex = Regex("""<(s|del|strike)\b$ATTRS>([\s\S]*?)</\1\s*>""", RegexOption.IGNORE_CASE)
    private val htmlCodeRegex = Regex("""<(?:code|kbd)\b$ATTRS>([\s\S]*?)</(?:code|kbd)\s*>""", RegexOption.IGNORE_CASE)
    private val htmlHrRegex = Regex("""<hr\b$ATTRS/?>""", RegexOption.IGNORE_CASE)
    private val htmlBrRegex = Regex("""[ \t]*\n?[ \t]*<br\b$ATTRS/?>[ \t]*\n?[ \t]*""", RegexOption.IGNORE_CASE)

    // 跨块外壳标签（剥离后转换行，不保留裸标签源码）
    private val blockWrapperTagRegex = Regex(
        """<(/?)(div|p|center|section|article|header|footer|main|nav|aside|figure|figcaption|hgroup|thead|tbody|tfoot|dl|dt|dd)\b($ATTRS)>""",
        RegexOption.IGNORE_CASE,
    )
    // 纯样式行内壳标签（剥离标签保留内容）
    private val inlineWrapperTagRegex = Regex(
        """</?(?:span|font|u|ins|mark|small|big|abbr|cite|sub|sup)\b$ATTRS>""",
        RegexOption.IGNORE_CASE,
    )
    // GitHub 早期亮暗色后缀图片：![alt](url#gh-dark-mode-only) / [![alt](url#gh-light-mode-only)](href)
    private val mdThemeImageRegex = Regex("""!\[[^\]]*]\([^)\s]+#gh-(dark|light)-mode-only\)""", RegexOption.IGNORE_CASE)
    private val mdLinkedThemeImageRegex = Regex(
        """\[!\[[^\]]*]\([^)\s]+#gh-(dark|light)-mode-only\)]\([^)]+\)""",
        RegexOption.IGNORE_CASE,
    )

    private val attrRegex = Regex(
        """([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
    )
    private val multiBlankLinesRegex = Regex("""\n{3,}""")
    private val multiSpaceRegex = Regex("""\s{2,}""")
    private val gfmTableSeparatorRegex = Regex("""^\s*\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?\s*$""")
    private val refLinkDefRegex = Regex("""^[ ]{0,3}\[[^\]]+]:[ \t]+\S.*$""")

    private const val CODE_MARKER_PREFIX = "\u0000CODE"
    private const val CENTER_START = "\u0001CT_CENTER_START\u0001"
    private const val CENTER_END = "\u0001CT_CENTER_END\u0001"
    private const val DETAILS_START_PREFIX = "\u0001CT_DETAILS_START:"
    private const val DETAILS_END = "\u0001CT_DETAILS_END\u0001"

    const val CELL_HEADING_START = "\u0002H\u0002"
    const val CELL_HEADING_END = "\u0002/H\u0002"
    const val CELL_SUB_START = "\u0002S\u0002"
    const val CELL_SUB_END = "\u0002/S\u0002"
    const val CELL_BR = "\u0002BR\u0002"

    data class StyledMarkdownChunk(
        val markdown: String,
        val centered: Boolean = false,
        val summaryTitle: String? = null,
    )

    fun normalize(markdown: String, isDark: Boolean): String =
        normalizeInternal(markdown, isDark, keepCenterMarkers = false)

    fun normalizeForChunking(markdown: String, isDark: Boolean): String =
        normalizeInternal(markdown, isDark, keepCenterMarkers = true)

    private fun normalizeInternal(markdown: String, isDark: Boolean, keepCenterMarkers: Boolean): String {
        if (markdown.isEmpty()) return markdown
        // 快速通道：没有 HTML 标签、主题后缀图片或含图管道表，直接原样返回
        if ('<' !in markdown &&
            !markdown.contains("#gh-", ignoreCase = true) &&
            !(markdown.contains('|') && markdown.contains("!["))
        ) return markdown

        val normalizedNewlines = if ('\r' in markdown) {
            markdown.replace("\r\n", "\n").replace('\r', '\n')
        } else {
            markdown
        }
        val segments = MarkdownFences.split(normalizedNewlines)
        val out = StringBuilder(normalizedNewlines.length)
        for (seg in segments) {
            if (seg.isCodeFence) {
                out.append(seg.text)
            } else {
                out.append(normalizeProseSegment(seg.text, isDark, keepCenterMarkers))
            }
        }
        val combined = out.toString()
        val collapsed = if ("\n\n\n" in combined) multiBlankLinesRegex.replace(combined, "\n\n") else combined
        return collapsed.trim('\n')
    }

    /**
     * 线性时间 O(N) 的行内代码段保护器：
     * 严格按 CommonMark 反引号定界长度匹配（支持 ``a ` b`` 与单行折行，不跨空行 `\n\n`），
     * 彻底消除正则回溯风险并替代 O(M*N) 的占位符还原循环。
     */
    private fun protectInlineCodeSpans(segment: String, placeholders: ArrayList<String>): String {
        val firstTick = segment.indexOf('`')
        if (firstTick < 0) return segment
        val len = segment.length
        val out = StringBuilder(len)
        var i = 0
        while (i < len) {
            val tick = segment.indexOf('`', i)
            if (tick < 0) {
                out.append(segment, i, len)
                break
            }
            if (tick > i) out.append(segment, i, tick)
            var tickEnd = tick
            while (tickEnd < len && segment[tickEnd] == '`') tickEnd++
            val runLen = tickEnd - tick
            // 向后查找等长闭合反引号序列，不跨空行
            var j = tickEnd
            var closeStart = -1
            while (j < len) {
                val ch = segment[j]
                if (ch == '\n' && j + 1 < len && segment[j + 1] == '\n') break
                if (ch == '`') {
                    var closeEnd = j
                    while (closeEnd < len && segment[closeEnd] == '`') closeEnd++
                    if (closeEnd - j == runLen) {
                        closeStart = j
                        break
                    }
                    j = closeEnd
                } else {
                    j++
                }
            }
            if (closeStart > tickEnd) {
                val closeEnd = closeStart + runLen
                val id = placeholders.size
                placeholders.add(segment.substring(tick, closeEnd))
                out.append(CODE_MARKER_PREFIX).append(id).append('\u0000')
                i = closeEnd
            } else {
                out.append(segment, tick, tickEnd)
                i = tickEnd
            }
        }
        return out.toString()
    }

    /** 单趟 O(N) 还原全部行内代码占位符。 */
    private fun restorePlaceholders(text: String, placeholders: List<String>): String {
        if (placeholders.isEmpty()) return text
        val first = text.indexOf(CODE_MARKER_PREFIX)
        if (first < 0) return text
        val out = StringBuilder(text.length + placeholders.size * 16)
        var pos = 0
        val prefixLen = CODE_MARKER_PREFIX.length
        while (pos < text.length) {
            val hit = text.indexOf(CODE_MARKER_PREFIX, pos)
            if (hit < 0) {
                out.append(text, pos, text.length)
                break
            }
            if (hit > pos) out.append(text, pos, hit)
            val idStart = hit + prefixLen
            val idEnd = text.indexOf('\u0000', idStart)
            if (idEnd > idStart) {
                val id = parseNonNegativeInt(text, idStart, idEnd)
                if (id in placeholders.indices) {
                    out.append(placeholders[id])
                    pos = idEnd + 1
                    continue
                }
            }
            out.append(CODE_MARKER_PREFIX)
            pos = idStart
        }
        return out.toString()
    }

    private fun parseNonNegativeInt(s: String, start: Int, end: Int): Int {
        var value = 0
        for (i in start until end) {
            val d = s[i] - '0'
            if (d !in 0..9) return -1
            if (value > (Int.MAX_VALUE - d) / 10) return -1
            value = value * 10 + d
        }
        return value
    }

    private fun normalizeProseSegment(segment: String, isDark: Boolean, keepCenterMarkers: Boolean): String {
        // 1) 保护行内代码 `...`，防止正文里的标签示例被误删
        val placeholders = ArrayList<String>()
        var text = protectInlineCodeSpans(segment, placeholders)

        // 2) 移除 HTML 注释，归一化空白实体（&nbsp; / &ensp; / &emsp;）
        if ("<!--" in text) {
            text = htmlCommentRegex.replace(text, "")
        }
        if ('&' in text) {
            if ("&nbsp;" in text) text = text.replace("&nbsp;", " ")
            if ("&ensp;" in text) text = text.replace("&ensp;", " ")
            if ("&emsp;" in text) text = text.replace("&emsp;", " ")
        }

        // 3) 处理 #gh-dark-mode-only / #gh-light-mode-only 主题图片
        val dropTheme = if (isDark) "light" else "dark"
        if (text.contains("#gh-", ignoreCase = true)) {
            text = mdLinkedThemeImageRegex.replace(text) { m ->
                if (m.groupValues[1].equals(dropTheme, ignoreCase = true)) "" else m.value
            }
            text = mdThemeImageRegex.replace(text) { m ->
                if (m.groupValues[1].equals(dropTheme, ignoreCase = true)) "" else m.value
            }
        }

        if ('<' in text) {
            // 3.5) <details>/<summary>：在分块渲染模式下保留原生折叠语义，纯文本模式展平为加粗标题 + 正文
            if (text.contains("<details", ignoreCase = true) ||
                text.contains("</details", ignoreCase = true) ||
                text.contains("<summary", ignoreCase = true)
            ) {
                if (keepCenterMarkers) {
                    text = detailsBlockRegex.replace(text) { m ->
                        val rawTitle = normalizeInlineHtml(m.groupValues[1], isDark)
                            .let { if ('<' in it) inlineWrapperTagRegex.replace(it, "") else it }
                            .replace('\n', ' ')
                            .trim()
                            .removeSurrounding("**")
                            .trim()
                        val body = m.groupValues[2].trim()
                        if (rawTitle.isEmpty()) {
                            "\n\n$body\n\n"
                        } else {
                            "\n\n$DETAILS_START_PREFIX$rawTitle\u0001\n\n$body\n\n$DETAILS_END\n\n"
                        }
                    }
                }
                if (text.contains("<summary", ignoreCase = true)) {
                    text = summaryRegex.replace(text) { m ->
                        val title = normalizeInlineHtml(m.groupValues[1], isDark)
                            .let { if ('<' in it) inlineWrapperTagRegex.replace(it, "") else it }
                            .replace('\n', ' ')
                            .trim()
                        if (title.isEmpty()) "" else "\n\n**${title.removeSurrounding("**")}**\n\n"
                    }
                }
                if (text.contains("<details", ignoreCase = true)) {
                    text = detailsOpenRegex.replace(text, "\n\n")
                }
                if (text.contains("</details", ignoreCase = true)) {
                    text = detailsCloseRegex.replace(text, "\n\n")
                }
            }

            // 4) 先展开 <picture> 为单个 <img>（保留外层可能的 <a> 包裹）
            if (text.contains("<picture", ignoreCase = true)) {
                text = pictureRegex.replace(text) { m ->
                    resolvePictureToImgTag(m.groupValues[1], isDark)
                }
            }

            // 5) 转换 HTML <table> 为 GFM 管道表（仅处理非嵌套表格）
            if (text.contains("<table", ignoreCase = true)) {
                text = htmlTableRegex.replace(text) { m ->
                    val tableAttrs = parseAttributes(m.groupValues[1])
                    val inner = m.groupValues[2]
                    if (inner.contains("<table", ignoreCase = true)) m.value
                    else convertHtmlTable(tableAttrs, inner, isDark, keepRichMarkers = keepCenterMarkers)
                }
            }

            // 6) 转换 HTML 标题 / 引用 / 列表 / 分割线
            if (text.contains("<h", ignoreCase = true)) {
                text = htmlHeadingRegex.replace(text) { m ->
                    val level = m.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 1
                    val attrs = parseAttributes(m.groupValues[2])
                    val isCentered = keepCenterMarkers && attrs["align"].equals("center", ignoreCase = true)
                    val headingBody = normalizeInlineHtml(m.groupValues[3], isDark)
                        .replace('\n', ' ')
                        .trim()
                    when {
                        headingBody.isEmpty() -> ""
                        isCentered -> "\n\n$CENTER_START\n\n${"#".repeat(level)} $headingBody\n\n$CENTER_END\n\n"
                        else -> "\n\n${"#".repeat(level)} $headingBody\n\n"
                    }
                }
            }

            if (text.contains("<blockquote", ignoreCase = true)) {
                text = htmlBlockquoteRegex.replace(text) { m ->
                    val body = normalizeInlineHtml(m.groupValues[1], isDark).trim()
                    if (body.isEmpty()) ""
                    else "\n\n" + body.lines().joinToString("\n") { "> ${it.trim()}" } + "\n\n"
                }
            }

            if (text.contains("<ul", ignoreCase = true) || text.contains("<ol", ignoreCase = true)) {
                text = htmlListRegex.replace(text) { m ->
                    val inner = m.groupValues[2]
                    if (inner.contains("<ul", ignoreCase = true) || inner.contains("<ol", ignoreCase = true)) {
                        m.value
                    } else {
                        convertHtmlList(ordered = m.groupValues[1].equals("ol", ignoreCase = true), inner = inner, isDark = isDark)
                    }
                }
            }

            if (text.contains("<hr", ignoreCase = true)) {
                text = htmlHrRegex.replace(text, "\n\n---\n\n")
            }

            // 7) 行内链接图片、独立图片、普通链接与行内样式
            if ('<' in text) {
                text = normalizeInlineHtml(text, isDark)
            }

            // 8) 剥离跨块外壳标签（<div align="center">、<center>、<p align="center"> 等），保留居中语义标记
            if ('<' in text) {
                val stripped = stripBlockWrappers(text, keepCenterMarkers)
                if (stripped !== text) {
                    text = dedentHtmlWrappedLines(stripped)
                }
                if ('<' in text) {
                    text = inlineWrapperTagRegex.replace(text, "")
                }
            }
        }

        // 8.5) 仅在纯文本归一化模式（无自绘表格渲染时）展开含图片的 GFM 管道画廊表；
        // 应用内 README 使用自绘 CandyMarkdownTable，完整保留原始带边框多列图片表格。
        if (!keepCenterMarkers && '|' in text && "![" in text) {
            text = unrollMarkdownImageTables(text)
        }

        // 9) 单趟还原行内代码占位符
        return restorePlaceholders(text, placeholders)
    }

    private fun normalizeInlineHtml(raw: String, isDark: Boolean): String {
        if ('<' !in raw) return raw
        var text = raw
        val hasImg = text.contains("<img", ignoreCase = true)
        val hasLink = text.contains("<a", ignoreCase = true)
        // <a href="..."><img ...></a> -> [![alt](src)](href)
        if (hasImg && hasLink) {
            text = linkedImgRegex.replace(text) { m ->
                val aAttrs = parseAttributes(m.groupValues[1])
                val imgAttrs = parseAttributes(m.groupValues[2])
                val href = aAttrs["href"]?.trim().orEmpty()
                val imgMd = buildImageMarkdown(imgAttrs, isDark)
                when {
                    imgMd.isEmpty() -> ""
                    href.isEmpty() -> imgMd
                    else -> "[$imgMd]($href)"
                }
            }
        }
        // 独立 <img ...> -> ![alt](src)
        if (hasImg && text.contains("<img", ignoreCase = true)) {
            text = imgTagRegex.replace(text) { m ->
                buildImageMarkdown(parseAttributes(m.groupValues[1]), isDark)
            }
        }
        // 行内样式标签先转再转 <a>，让 <a href="..."><b>文字</b></a> 变成 [**文字**](...)
        if (text.contains("<code", ignoreCase = true) || text.contains("<kbd", ignoreCase = true)) {
            text = htmlCodeRegex.replace(text) { m ->
                val code = m.groupValues[1].trim()
                if (code.isEmpty()) "" else "`$code`"
            }
        }
        if (text.contains("<strong", ignoreCase = true) || text.contains("<b", ignoreCase = true)) {
            text = htmlStrongRegex.replace(text) { m ->
                val inner = m.groupValues[2].trim()
                if (inner.isEmpty()) "" else "**$inner**"
            }
        }
        if (text.contains("<em", ignoreCase = true) || text.contains("<i", ignoreCase = true)) {
            text = htmlEmRegex.replace(text) { m ->
                val inner = m.groupValues[2].trim()
                if (inner.isEmpty()) "" else "*$inner*"
            }
        }
        if (text.contains("<s", ignoreCase = true) || text.contains("<del", ignoreCase = true)) {
            text = htmlStrikeRegex.replace(text) { m ->
                val inner = m.groupValues[2].trim()
                if (inner.isEmpty()) "" else "~~$inner~~"
            }
        }
        // 普通 <a href="...">label</a> -> [label](href)
        if (hasLink && text.contains("<a", ignoreCase = true)) {
            text = htmlLinkRegex.replace(text) { m ->
                val attrs = parseAttributes(m.groupValues[1])
                val href = attrs["href"]?.trim().orEmpty()
                val rawLabel = m.groupValues[2]
                val label = (if ('<' in rawLabel) inlineWrapperTagRegex.replace(rawLabel, "") else rawLabel)
                    .let { if (it.contains("<br", ignoreCase = true)) htmlBrRegex.replace(it, " ") else it }
                    .replace('\n', ' ')
                    .trim()
                when {
                    href.isEmpty() -> label
                    label.isEmpty() -> href
                    else -> "[$label]($href)"
                }
            }
        }
        if (text.contains("<br", ignoreCase = true)) {
            text = htmlBrRegex.replace(text, "  \n")
        }
        return text
    }

    private fun resolvePictureToImgTag(inner: String, isDark: Boolean): String {
        var darkSrc: String? = null
        var lightSrc: String? = null
        for (m in sourceTagRegex.findAll(inner)) {
            val attrs = parseAttributes(m.groupValues[1])
            val media = attrs["media"]?.lowercase().orEmpty()
            val srcset = attrs["srcset"]?.trim()
                ?.substringBefore(',')
                ?.trim()
                ?.substringBefore(' ')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: continue
            when {
                "prefers-color-scheme" in media && "dark" in media -> if (darkSrc == null) darkSrc = srcset
                "prefers-color-scheme" in media && "light" in media -> if (lightSrc == null) lightSrc = srcset
            }
        }
        val imgMatch = imgTagRegex.find(inner)
        val imgAttrs = imgMatch?.let { parseAttributes(it.groupValues[1]) }.orEmpty()
        val fallbackSrc = imgAttrs["src"]?.trim()?.takeIf { it.isNotEmpty() }
        val alt = imgAttrs["alt"]?.trim().orEmpty()
        val chosen = if (isDark) {
            darkSrc ?: fallbackSrc ?: lightSrc
        } else {
            lightSrc ?: fallbackSrc ?: darkSrc
        } ?: return ""
        val escapedAlt = alt.replace("\"", "&quot;")
        val widthAttr = imgAttrs["width"]?.trim()?.takeIf { it.isNotEmpty() }?.let { """ width="$it"""" }.orEmpty()
        val heightAttr = imgAttrs["height"]?.trim()?.takeIf { it.isNotEmpty() }?.let { """ height="$it"""" }.orEmpty()
        return """<img src="$chosen" alt="$escapedAlt"$widthAttr$heightAttr />"""
    }

    private fun buildImageMarkdown(attrs: Map<String, String>, isDark: Boolean): String {
        val rawSrc = attrs["src"]?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        if (isDark && rawSrc.endsWith("#gh-light-mode-only", ignoreCase = true)) return ""
        if (!isDark && rawSrc.endsWith("#gh-dark-mode-only", ignoreCase = true)) return ""
        val alt = attrs["alt"]?.trim()?.replace("]", "\\]").orEmpty()
        val widthPx = parseNumericPx(attrs["width"])
        val widthPct = if (widthPx == null) parsePercentWidth(attrs["width"]) else null
        val heightPx = if (widthPx == null && widthPct == null && !isStandardBadgeHost(rawSrc)) {
            parseNumericPx(attrs["height"])
        } else null
        val hint = when {
            widthPx != null -> "ct-w=$widthPx"
            widthPct != null -> "ct-wp=$widthPct"
            heightPx != null -> "ct-h=$heightPx"
            else -> null
        }
        val src = if (hint != null) {
            val sep = if ('#' in rawSrc) "&" else "#"
            "${rawSrc}${sep}$hint"
        } else rawSrc
        return "![$alt]($src)"
    }

    private fun isStandardBadgeHost(url: String): Boolean {
        val lower = url.lowercase()
        return "img.shields.io" in lower || "badgen.net" in lower || "badges.crowdin.net" in lower
    }

    private fun parseNumericPx(raw: String?): Int? {
        val trimmed = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.endsWith("%")) return null
        val num = trimmed.removeSuffix("px").trim().toIntOrNull() ?: return null
        return num.takeIf { it in 8..2000 }
    }

    private fun parsePercentWidth(raw: String?): Int? {
        val trimmed = raw?.trim()?.takeIf { it.endsWith("%") } ?: return null
        val num = trimmed.removeSuffix("%").trim().toIntOrNull() ?: return null
        return num.takeIf { it in 10..94 }
    }

    /** 剥离块级外壳标签；若无匹配直接返回原引用（`===`），未闭合居中块在末尾自动补齐结束标记。 */
    private fun stripBlockWrappers(text: String, keepCenterMarkers: Boolean): String {
        val firstMatch = blockWrapperTagRegex.find(text) ?: return text
        if (!keepCenterMarkers) return blockWrapperTagRegex.replace(text, "\n")
        val stack = ArrayList<Pair<String, Boolean>>()
        var centerDepth = 0
        val out = StringBuilder(text.length)
        var lastEnd = 0
        var m: MatchResult? = firstMatch
        while (m != null) {
            out.append(text, lastEnd, m.range.first)
            val isClose = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase()
            val replacement = if (!isClose) {
                val attrs = parseAttributes(m.groupValues[3])
                val isCentered = tag == "center" || attrs["align"].equals("center", ignoreCase = true)
                stack.add(tag to isCentered)
                if (isCentered) {
                    val wasZero = centerDepth == 0
                    centerDepth++
                    if (wasZero) "\n\n$CENTER_START\n\n" else "\n\n"
                } else {
                    "\n\n"
                }
            } else {
                val idx = stack.indexOfLast { it.first == tag }
                if (idx >= 0) {
                    val (_, wasCentered) = stack.removeAt(idx)
                    if (wasCentered && centerDepth > 0) {
                        centerDepth--
                        if (centerDepth == 0) "\n\n$CENTER_END\n\n" else "\n\n"
                    } else {
                        "\n\n"
                    }
                } else {
                    "\n\n"
                }
            }
            out.append(replacement)
            lastEnd = m.range.last + 1
            m = m.next()
        }
        out.append(text, lastEnd, text.length)
        if (centerDepth > 0) {
            out.append("\n\n").append(CENTER_END).append("\n\n")
        }
        return out.toString()
    }

    private fun convertHtmlTable(
        tableAttrs: Map<String, String>,
        inner: String,
        isDark: Boolean,
        keepRichMarkers: Boolean,
    ): String {
        data class Row(val cells: List<String>, val isHeader: Boolean)

        val tableAlign = tableAttrs["align"]?.trim()?.lowercase()
        val colAligns = ArrayList<String?>()
        val rows = ArrayList<Row>()
        var hasImageCell = false
        for (rowMatch in tableRowRegex.findAll(inner)) {
            val rowHtml = rowMatch.groupValues[1]
            val cells = ArrayList<String>()
            var allHeader = true
            var colIdx = 0
            for (cellMatch in tableCellRegex.findAll(rowHtml)) {
                val tag = cellMatch.groupValues[1]
                val cellAttrs = parseAttributes(cellMatch.groupValues[2])
                val cellHtml = cellMatch.groupValues[3]
                if (!tag.equals("th", ignoreCase = true)) allHeader = false
                val align = cellAttrs["align"]?.trim()?.lowercase() ?: tableAlign
                while (colAligns.size <= colIdx) colAligns.add(null)
                if (colAligns[colIdx] == null && align != null) colAligns[colIdx] = align
                colIdx++

                var processed = if (cellHtml.contains("<h", ignoreCase = true)) {
                    htmlHeadingRegex.replace(cellHtml) { hm ->
                        val h = hm.groupValues[3].trim()
                        when {
                            h.isEmpty() -> ""
                            keepRichMarkers -> "$CELL_HEADING_START$h$CELL_HEADING_END$CELL_BR"
                            else -> "**$h**"
                        }
                    }
                } else cellHtml
                if (keepRichMarkers) {
                    if (processed.contains("<sub", ignoreCase = true) || processed.contains("<small", ignoreCase = true)) {
                        processed = htmlSubSmallRegex.replace(processed) { sm ->
                            val s = sm.groupValues[2].trim()
                            if (s.isEmpty()) "" else "$CELL_SUB_START$s$CELL_SUB_END"
                        }
                    }
                    if (processed.contains("<br", ignoreCase = true)) {
                        processed = htmlBrRegex.replace(processed, CELL_BR)
                    }
                }
                val normalizedCell = normalizeInlineHtml(processed, isDark)
                    .let { if ('<' in it) blockWrapperTagRegex.replace(it, "\n") else it }
                    .let { if ('<' in it) inlineWrapperTagRegex.replace(it, "") else it }
                    .let { if ("&nbsp;" in it) it.replace("&nbsp;", " ") else it }
                    .trim()
                if ("![" in normalizedCell) hasImageCell = true
                cells.add(normalizedCell)
            }
            if (cells.isNotEmpty()) {
                rows.add(Row(cells, isHeader = allHeader))
            }
        }
        if (rows.isEmpty()) return ""

        if (hasImageCell && !keepRichMarkers) {
            val sb = StringBuilder("\n\n")
            var i = 0
            while (i < rows.size) {
                val row = rows[i]
                val next = rows.getOrNull(i + 1)
                if (row.isHeader && next != null && !next.isHeader && next.cells.any { "![" in it }) {
                    val count = maxOf(row.cells.size, next.cells.size)
                    for (c in 0 until count) {
                        val title = stripRichCellMarkers(row.cells.getOrElse(c) { "" }).replace('\n', ' ').trim()
                        val body = stripRichCellMarkers(next.cells.getOrElse(c) { "" }).trim()
                        if (title.isNotEmpty()) sb.append("**").append(title.removeSurrounding("**")).append("**\n\n")
                        if (body.isNotEmpty()) sb.append(separateImageAndCaption(body)).append("\n\n")
                    }
                    i += 2
                } else {
                    for (cell in row.cells) {
                        val body = stripRichCellMarkers(cell).trim()
                        if (body.isNotEmpty()) sb.append(separateImageAndCaption(body)).append("\n\n")
                    }
                    i++
                }
            }
            return sb.toString()
        }

        val colCount = rows.maxOf { it.cells.size }.coerceAtLeast(1)
        fun cleanPipeCell(raw: String): String = raw
            .replace('\n', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()
            .removeSuffix(CELL_BR)
            .replace("|", "\\|")

        fun padRow(cells: List<String>): String =
            (0 until colCount).joinToString(" | ", prefix = "| ", postfix = " |") { idx ->
                cleanPipeCell(cells.getOrElse(idx) { "" })
            }

        val separatorRow = (0 until colCount).joinToString(" | ", prefix = "| ", postfix = " |") { idx ->
            when (colAligns.getOrNull(idx)) {
                "center" -> ":---:"
                "right" -> "---:"
                else -> "---"
            }
        }

        val sb = StringBuilder("\n\n")
        val firstIsHeader = rows.first().isHeader
        if (firstIsHeader) {
            sb.appendLine(padRow(rows.first().cells))
            sb.appendLine(separatorRow)
            for (r in 1 until rows.size) {
                sb.appendLine(padRow(rows[r].cells))
            }
        } else if (!keepRichMarkers && rows.size == 1 && rows.first().cells.all { it.trimStart().startsWith("**") && it.contains("**") }) {
            val headers = ArrayList<String>(colCount)
            val bodies = ArrayList<String>(colCount)
            for (cell in rows.first().cells) {
                val trimmed = cell.trim()
                val closeIdx = trimmed.indexOf("**", startIndex = 2)
                if (closeIdx > 2) {
                    headers.add(trimmed.substring(0, closeIdx + 2))
                    bodies.add(trimmed.substring(closeIdx + 2).trim())
                } else {
                    headers.add("")
                    bodies.add(trimmed)
                }
            }
            sb.appendLine(padRow(headers))
            sb.appendLine(separatorRow)
            sb.appendLine(padRow(bodies))
        } else {
            sb.appendLine((0 until colCount).joinToString(" | ", prefix = "| ", postfix = " |") { " " })
            sb.appendLine(separatorRow)
            for (row in rows) {
                sb.appendLine(padRow(row.cells))
            }
        }
        sb.append('\n')
        return sb.toString()
    }

    private fun stripRichCellMarkers(text: String): String = text
        .replace(CELL_HEADING_START, "**")
        .replace(CELL_HEADING_END, "**")
        .replace(CELL_SUB_START, "")
        .replace(CELL_SUB_END, "")
        .replace(CELL_BR, "\n")

    private fun separateImageAndCaption(cell: String): String {
        val lines = cell.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size <= 1) return cell.trim()
        return lines.joinToString("\n\n")
    }

    private fun unrollMarkdownImageTables(text: String): String {
        val lines = text.split('\n')
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            if (i + 2 < lines.size &&
                '|' in lines[i] &&
                gfmTableSeparatorRegex.matches(lines[i + 1])
            ) {
                var end = i + 2
                while (end < lines.size && '|' in lines[end] && lines[end].isNotBlank()) {
                    end++
                }
                val bodyLines = lines.subList(i + 2, end)
                val hasImages = bodyLines.any { "![" in it }
                if (hasImages) {
                    val headers = splitPipeRow(lines[i])
                    if (out.isNotEmpty() && out.last().isNotBlank()) out.add("")
                    for (rowLine in bodyLines) {
                        val cells = splitPipeRow(rowLine)
                        for (c in cells.indices) {
                            val cell = cells[c].trim()
                            if (cell.isEmpty()) continue
                            val header = headers.getOrNull(c)?.trim().orEmpty()
                            if (header.isNotEmpty()) {
                                out.add("**${header.removeSurrounding("**")}**")
                                out.add("")
                            }
                            out.add(cell)
                            out.add("")
                        }
                    }
                    i = end
                    continue
                }
            }
            out.add(lines[i])
            i++
        }
        return out.joinToString("\n")
    }

    private fun splitPipeRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val result = ArrayList<String>()
        val cur = StringBuilder()
        var idx = 0
        while (idx < s.length) {
            val ch = s[idx]
            if (ch == '\\' && idx + 1 < s.length && s[idx + 1] == '|') {
                cur.append('|')
                idx += 2
            } else if (ch == '|') {
                result.add(cur.toString().trim())
                cur.setLength(0)
                idx++
            } else {
                cur.append(ch)
                idx++
            }
        }
        result.add(cur.toString().trim())
        return result
    }

    private fun convertHtmlList(ordered: Boolean, inner: String, isDark: Boolean): String {
        val items = htmlListItemRegex.findAll(inner).mapIndexedNotNull { idx, m ->
            val content = normalizeInlineHtml(m.groupValues[1], isDark)
                .let { if ('<' in it) blockWrapperTagRegex.replace(it, " ") else it }
                .let { if ('<' in it) inlineWrapperTagRegex.replace(it, "") else it }
                .replace('\n', ' ')
                .trim()
            if (content.isEmpty()) null
            else if (ordered) "${idx + 1}. $content" else "- $content"
        }.toList()
        if (items.isEmpty()) return ""
        return "\n\n" + items.joinToString("\n") + "\n\n"
    }

    private fun dedentHtmlWrappedLines(text: String): String {
        val out = StringBuilder(text.length)
        var pos = 0
        val len = text.length
        while (pos <= len) {
            val nl = text.indexOf('\n', pos)
            val end = if (nl >= 0) nl else len
            var lead = pos
            while (lead < end && text[lead].isWhitespace()) lead++
            if (lead == end) {
                // 空行直接输出空
            } else if (lead > pos && !isNestedListLine(text, lead, end)) {
                out.append(text, lead, end)
            } else {
                out.append(text, pos, end)
            }
            if (nl < 0) break
            out.append('\n')
            pos = nl + 1
        }
        return out.toString()
    }

    private fun isNestedListLine(text: String, start: Int, end: Int): Boolean {
        val rem = end - start
        if (rem < 2) return false
        val first = text[start]
        if ((first == '-' || first == '*' || first == '+') && text[start + 1] == ' ') return true
        if (first.isDigit()) {
            val maxDot = minOf(start + 4, end - 2)
            for (i in start + 1..maxDot) {
                if (text[i] == '.' && text[i + 1] == ' ') return true
                if (!text[i].isDigit()) return false
            }
        }
        return false
    }

    private fun parseAttributes(attrText: String): Map<String, String> {
        if (attrText.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (m in attrRegex.findAll(attrText)) {
            val key = m.groupValues[1].lowercase()
            val rawValue = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
            val value = if ('&' in rawValue) {
                rawValue
                    .replace("&amp;", "&")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
            } else {
                rawValue
            }
            map[key] = value
        }
        return map
    }

    fun splitIntoRenderChunks(
        normalizedMarkdown: String,
        maxChars: Int = 1600,
        firstChunkMaxChars: Int = 900,
    ): List<String> = splitIntoStyledChunks(normalizedMarkdown, maxChars, firstChunkMaxChars).map { it.markdown }

    fun splitIntoStyledChunks(
        normalizedMarkdown: String,
        maxChars: Int = 1600,
        firstChunkMaxChars: Int = 900,
    ): List<StyledMarkdownChunk> {
        val effectiveFirstMax = minOf(firstChunkMaxChars, maxChars)
        val hasSpecialMarkers = CENTER_START in normalizedMarkdown ||
            CENTER_END in normalizedMarkdown ||
            DETAILS_START_PREFIX in normalizedMarkdown ||
            DETAILS_END in normalizedMarkdown
        if (!hasSpecialMarkers && normalizedMarkdown.length <= effectiveFirstMax) {
            return listOf(StyledMarkdownChunk(normalizedMarkdown, centered = false))
        }
        val lines = normalizedMarkdown.split('\n')
        val blocks = ArrayList<StyledMarkdownChunk>()
        val refDefs = ArrayList<String>()
        val cur = StringBuilder()
        val fenceTracker = MarkdownFences.Tracker()
        var inCentered = false
        var activeDetailsTitle: String? = null
        val detailsBuf = StringBuilder()

        fun flushBlock() {
            val s = cur.toString().trim('\n')
            if (s.isNotEmpty()) blocks.add(StyledMarkdownChunk(s, centered = inCentered))
            cur.setLength(0)
        }

        fun flushDetails() {
            val title = activeDetailsTitle ?: return
            val body = detailsBuf.toString().trim('\n')
            if (body.isNotEmpty()) {
                blocks.add(StyledMarkdownChunk(body, centered = false, summaryTitle = title))
            }
            activeDetailsTitle = null
            detailsBuf.setLength(0)
        }

        for (line in lines) {
            val trimmed = line.trimStart()
            if (!fenceTracker.inFence && activeDetailsTitle == null && trimmed.startsWith(DETAILS_START_PREFIX) && trimmed.endsWith("\u0001")) {
                flushBlock()
                activeDetailsTitle = trimmed.removePrefix(DETAILS_START_PREFIX).removeSuffix("\u0001").trim()
                detailsBuf.setLength(0)
                continue
            }
            if (!fenceTracker.inFence && activeDetailsTitle != null && trimmed == DETAILS_END) {
                flushDetails()
                continue
            }
            if (activeDetailsTitle != null) {
                if (trimmed == CENTER_START || trimmed == CENTER_END) continue
                if (detailsBuf.isNotEmpty()) detailsBuf.append('\n')
                detailsBuf.append(line)
                continue
            }
            if (!fenceTracker.inFence && trimmed == CENTER_START) {
                flushBlock()
                inCentered = true
                continue
            }
            if (!fenceTracker.inFence && trimmed == CENTER_END) {
                flushBlock()
                inCentered = false
                continue
            }

            val lineInFence = fenceTracker.consumeLine(line)

            if (!lineInFence && refLinkDefRegex.matches(line)) {
                refDefs.add(line)
            }

            if (!lineInFence && line.isBlank() && cur.isNotEmpty()) {
                flushBlock()
            } else {
                if (cur.isNotEmpty()) cur.append('\n')
                cur.append(line)
            }
        }
        flushDetails()
        flushBlock()
        if (blocks.isEmpty()) return listOf(StyledMarkdownChunk("", centered = false))
        if (blocks.size == 1) return blocks

        val chunks = ArrayList<StyledMarkdownChunk>()
        val acc = StringBuilder()
        var accCentered = blocks[0].centered
        for (block in blocks) {
            if (block.summaryTitle != null) {
                if (acc.isNotEmpty()) {
                    chunks.add(StyledMarkdownChunk(acc.toString(), centered = accCentered))
                    acc.setLength(0)
                }
                chunks.add(block)
                continue
            }
            val limit = if (chunks.isEmpty()) effectiveFirstMax else maxChars
            val isHeading = block.markdown.startsWith("## ") || block.markdown.startsWith("### ")
            val alignmentChanged = acc.isNotEmpty() && block.centered != accCentered
            val wouldOverflow = acc.isNotEmpty() && acc.length + 2 + block.markdown.length > limit
            val splitBeforeHeading = isHeading && acc.length >= limit / 3
            if (alignmentChanged || wouldOverflow || splitBeforeHeading) {
                chunks.add(StyledMarkdownChunk(acc.toString(), centered = accCentered))
                acc.setLength(0)
                accCentered = block.centered
            } else if (acc.isEmpty()) {
                accCentered = block.centered
            }
            if (acc.isNotEmpty()) acc.append("\n\n")
            acc.append(block.markdown)
        }
        if (acc.isNotEmpty()) chunks.add(StyledMarkdownChunk(acc.toString(), centered = accCentered))
        if (chunks.size <= 1) return chunks

        val refBlock = if (refDefs.isNotEmpty()) "\n\n" + refDefs.joinToString("\n") else ""
        return if (refBlock.isEmpty()) chunks else chunks.map { chunk ->
            if (chunk.markdown.contains("][")) chunk.copy(markdown = chunk.markdown + refBlock) else chunk
        }
    }
}
