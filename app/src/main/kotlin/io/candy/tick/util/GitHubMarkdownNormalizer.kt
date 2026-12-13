package io.candy.tick.util

/**
 * GitHub 风格 Markdown 兼容归一化器（纯 Kotlin，可单测）。
 *
 * 将 GitHub README / Release Notes 中常见、但纯 GFM 渲染器无法直接建树的混写 HTML
 * 转换为标准 GFM Markdown 与轻量化布局标记：
 * - 完整保护围栏代码块（``` / ~~~）与单行/跨行行内代码（`...`）不被改写；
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
    // 允许跨单行换行的行内代码（如 README 自动折行的命令），但不跨段落空行
    private val inlineCodeSpanRegex = Regex("""(`+)((?:[^`\n]|\n(?!\n))+?)\1""")
    private val multiBlankLinesRegex = Regex("""\n{3,}""")

    private const val CENTER_START = "\u0001CT_CENTER_START\u0001"
    private const val CENTER_END = "\u0001CT_CENTER_END\u0001"
    private const val DETAILS_START_PREFIX = "\u0001CT_DETAILS_START:"
    private const val DETAILS_END = "\u0001CT_DETAILS_END\u0001"

    internal const val CELL_HEADING_START = "\u0002H\u0002"
    internal const val CELL_HEADING_END = "\u0002/H\u0002"
    internal const val CELL_SUB_START = "\u0002S\u0002"
    internal const val CELL_SUB_END = "\u0002/S\u0002"
    internal const val CELL_BR = "\u0002BR\u0002"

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

        val normalizedNewlines = markdown.replace("\r\n", "\n").replace('\r', '\n')
        val segments = splitByCodeFences(normalizedNewlines)
        val out = StringBuilder(normalizedNewlines.length)
        for (seg in segments) {
            if (seg.isCodeFence) {
                out.append(seg.text)
            } else {
                out.append(normalizeProseSegment(seg.text, isDark, keepCenterMarkers))
            }
        }
        return out.toString()
            .replace(multiBlankLinesRegex, "\n\n")
            .trim('\n')
    }

    private data class Segment(val text: String, val isCodeFence: Boolean)

    private fun splitByCodeFences(text: String): List<Segment> {
        val lines = text.split('\n')
        val result = ArrayList<Segment>()
        val buf = StringBuilder()
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0

        fun flush(isFence: Boolean) {
            if (buf.isNotEmpty()) {
                result.add(Segment(buf.toString(), isFence))
                buf.setLength(0)
            }
        }

        for ((idx, line) in lines.withIndex()) {
            val trimmed = line.trimStart()
            val leadingSpaces = line.length - trimmed.length
            val isFenceLine = leadingSpaces <= 3 && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))

            if (!inFence && isFenceLine) {
                flush(isFence = false)
                inFence = true
                fenceChar = trimmed[0]
                fenceLen = trimmed.takeWhile { it == fenceChar }.length
                buf.append(line)
                if (idx < lines.lastIndex) buf.append('\n')
            } else if (inFence && isFenceLine && trimmed[0] == fenceChar &&
                trimmed.takeWhile { it == fenceChar }.length >= fenceLen &&
                trimmed.dropWhile { it == fenceChar }.isBlank()
            ) {
                buf.append(line)
                if (idx < lines.lastIndex) buf.append('\n')
                flush(isFence = true)
                inFence = false
            } else {
                buf.append(line)
                if (idx < lines.lastIndex) buf.append('\n')
            }
        }
        flush(isFence = inFence)
        return result
    }

    private fun normalizeProseSegment(segment: String, isDark: Boolean, keepCenterMarkers: Boolean): String {
        // 1) 保护行内代码 `...`，防止正文里的标签示例被误删
        val placeholders = ArrayList<String>()
        var text = inlineCodeSpanRegex.replace(segment) { m ->
            val id = placeholders.size
            placeholders.add(m.value)
            "\u0000CODE$id\u0000"
        }

        // 2) 移除 HTML 注释，归一化空白实体（&nbsp; / &ensp; / &emsp;）
        text = htmlCommentRegex.replace(text, "")
        if ('&' in text) {
            text = text
                .replace("&nbsp;", " ")
                .replace("&ensp;", " ")
                .replace("&emsp;", " ")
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
            if (keepCenterMarkers) {
                text = detailsBlockRegex.replace(text) { m ->
                    val rawTitle = normalizeInlineHtml(m.groupValues[1], isDark)
                        .let { inlineWrapperTagRegex.replace(it, "") }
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
            text = summaryRegex.replace(text) { m ->
                val title = normalizeInlineHtml(m.groupValues[1], isDark)
                    .let { inlineWrapperTagRegex.replace(it, "") }
                    .replace('\n', ' ')
                    .trim()
                if (title.isEmpty()) "" else "\n\n**${title.removeSurrounding("**")}**\n\n"
            }
            text = detailsOpenRegex.replace(text, "\n\n")
            text = detailsCloseRegex.replace(text, "\n\n")

            // 4) 先展开 <picture> 为单个 <img>（保留外层可能的 <a> 包裹）
            text = pictureRegex.replace(text) { m ->
                resolvePictureToImgTag(m.groupValues[1], isDark)
            }

            // 5) 转换 HTML <table> 为 GFM 管道表（仅处理非嵌套表格）
            text = htmlTableRegex.replace(text) { m ->
                val tableAttrs = parseAttributes(m.groupValues[1])
                val inner = m.groupValues[2]
                if (inner.contains("<table", ignoreCase = true)) m.value
                else convertHtmlTable(tableAttrs, inner, isDark, keepRichMarkers = keepCenterMarkers)
            }

            // 6) 转换 HTML 标题 / 引用 / 列表 / 分割线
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

            text = htmlBlockquoteRegex.replace(text) { m ->
                val body = normalizeInlineHtml(m.groupValues[1], isDark).trim()
                if (body.isEmpty()) ""
                else "\n\n" + body.lines().joinToString("\n") { "> ${it.trim()}" } + "\n\n"
            }

            text = htmlListRegex.replace(text) { m ->
                val inner = m.groupValues[2]
                if (inner.contains("<ul", ignoreCase = true) || inner.contains("<ol", ignoreCase = true)) {
                    m.value
                } else {
                    convertHtmlList(ordered = m.groupValues[1].equals("ol", ignoreCase = true), inner = inner, isDark = isDark)
                }
            }

            text = htmlHrRegex.replace(text, "\n\n---\n\n")

            // 7) 行内链接图片、独立图片、普通链接与行内样式
            text = normalizeInlineHtml(text, isDark)

            // 8) 剥离跨块外壳标签（<div align="center">、<center>、<p align="center"> 等），保留居中语义标记
            val hadBlockWrapper = blockWrapperTagRegex.containsMatchIn(text)
            if (hadBlockWrapper) {
                text = stripBlockWrappers(text, keepCenterMarkers)
                // 剥离 <div>/<p> 后消除内部缩进，防止 4 空格缩进被 CommonMark 误判为代码块
                text = dedentHtmlWrappedLines(text)
            }
            text = inlineWrapperTagRegex.replace(text, "")
        }

        // 8.5) 仅在纯文本归一化模式（无自绘表格渲染时）展开含图片的 GFM 管道画廊表；
        // 应用内 README 使用自绘 CandyMarkdownTable，完整保留原始带边框多列图片表格。
        if (!keepCenterMarkers && text.contains('|') && text.contains("![")) {
            text = unrollMarkdownImageTables(text)
        }

        // 9) 还原行内代码占位符
        if (placeholders.isNotEmpty()) {
            for (i in placeholders.indices) {
                text = text.replace("\u0000CODE$i\u0000", placeholders[i])
            }
        }
        return text
    }

    private fun normalizeInlineHtml(raw: String, isDark: Boolean): String {
        var text = raw
        // <a href="..."><img ...></a> -> [![alt](src)](href)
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
        // 独立 <img ...> -> ![alt](src)
        text = imgTagRegex.replace(text) { m ->
            buildImageMarkdown(parseAttributes(m.groupValues[1]), isDark)
        }
        // 行内样式标签先转再转 <a>，让 <a href="..."><b>文字</b></a> 变成 [**文字**](...)
        text = htmlCodeRegex.replace(text) { m ->
            val code = m.groupValues[1].trim()
            if (code.isEmpty()) "" else "`$code`"
        }
        text = htmlStrongRegex.replace(text) { m ->
            val inner = m.groupValues[2].trim()
            if (inner.isEmpty()) "" else "**$inner**"
        }
        text = htmlEmRegex.replace(text) { m ->
            val inner = m.groupValues[2].trim()
            if (inner.isEmpty()) "" else "*$inner*"
        }
        text = htmlStrikeRegex.replace(text) { m ->
            val inner = m.groupValues[2].trim()
            if (inner.isEmpty()) "" else "~~$inner~~"
        }
        // 普通 <a href="...">label</a> -> [label](href)
        text = htmlLinkRegex.replace(text) { m ->
            val attrs = parseAttributes(m.groupValues[1])
            val href = attrs["href"]?.trim().orEmpty()
            val label = inlineWrapperTagRegex.replace(m.groupValues[2], "")
                .replace(htmlBrRegex, " ")
                .replace('\n', ' ')
                .trim()
            when {
                href.isEmpty() -> label
                label.isEmpty() -> href
                else -> "[$label]($href)"
            }
        }
        text = htmlBrRegex.replace(text, "  \n")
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
        // 保留 HTML <img width="96"> / <img width="42%"> / <img height="32"> 的尺寸提示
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
        // 仅对 <95% 的显式缩比（如 width="42%" / width="32%"）保留比例提示；100% 按默认整宽处理
        return num.takeIf { it in 10..94 }
    }

    private fun stripBlockWrappers(text: String, keepCenterMarkers: Boolean): String {
        if (!keepCenterMarkers) return blockWrapperTagRegex.replace(text, "\n")
        val stack = ArrayList<Pair<String, Boolean>>()
        var centerDepth = 0
        return blockWrapperTagRegex.replace(text) { m ->
            val isClose = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase()
            if (!isClose) {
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
        }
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

                var processed = htmlHeadingRegex.replace(cellHtml) { hm ->
                    val h = hm.groupValues[3].trim()
                    when {
                        h.isEmpty() -> ""
                        keepRichMarkers -> "$CELL_HEADING_START$h$CELL_HEADING_END$CELL_BR"
                        else -> "**$h**"
                    }
                }
                if (keepRichMarkers) {
                    processed = htmlSubSmallRegex.replace(processed) { sm ->
                        val s = sm.groupValues[2].trim()
                        if (s.isEmpty()) "" else "$CELL_SUB_START$s$CELL_SUB_END"
                    }
                    processed = htmlBrRegex.replace(processed, CELL_BR)
                }
                val normalizedCell = normalizeInlineHtml(processed, isDark)
                    .let { blockWrapperTagRegex.replace(it, "\n") }
                    .let { inlineWrapperTagRegex.replace(it, "") }
                    .replace("&nbsp;", " ")
                    .trim()
                if (normalizedCell.contains("![")) hasImageCell = true
                cells.add(normalizedCell)
            }
            if (cells.isNotEmpty()) {
                rows.add(Row(cells, isHeader = allHeader))
            }
        }
        if (rows.isEmpty()) return ""

        // 仅在纯文本归一化模式展开含图片的 HTML 表格；应用内 README 保留原始多列带边框图片表格
        if (hasImageCell && !keepRichMarkers) {
            val sb = StringBuilder("\n\n")
            var i = 0
            while (i < rows.size) {
                val row = rows[i]
                val next = rows.getOrNull(i + 1)
                if (row.isHeader && next != null && !next.isHeader && next.cells.any { it.contains("![") }) {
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
            .replace(Regex("""\s{2,}"""), " ")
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
            // 纯 Markdown 输出模式（无富文本标记时）：将单行 KPI 指标卡表格拆成表头 + 数据行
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
            // 无表头 HTML 表格（含 KPI 单行指标表）：保持原始单行结构 + 空表头占位，由渲染层隐藏空表头并按真实 <h3>/<sub> 还原字号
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

    /** 将画廊单元格内的图片与后续文字说明用空行隔开，保证图片作为独立整宽块清晰展示 */
    private fun separateImageAndCaption(cell: String): String {
        val lines = cell.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size <= 1) return cell.trim()
        return lines.joinToString("\n\n")
    }

    private val gfmTableSeparatorRegex = Regex("""^\s*\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?\s*$""")

    /**
     * 检测并展开含图片（`![...](...)`）的 GFM 管道表（桌面端多列截图画廊），
     * 保留纯文字数据表不变。
     */
    private fun unrollMarkdownImageTables(text: String): String {
        val lines = text.split('\n')
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            if (i + 2 < lines.size &&
                lines[i].contains('|') &&
                gfmTableSeparatorRegex.matches(lines[i + 1])
            ) {
                var end = i + 2
                while (end < lines.size && lines[end].contains('|') && lines[end].isNotBlank()) {
                    end++
                }
                val bodyLines = lines.subList(i + 2, end)
                val hasImages = bodyLines.any { it.contains("![") }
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
                .let { blockWrapperTagRegex.replace(it, " ") }
                .let { inlineWrapperTagRegex.replace(it, "") }
                .replace('\n', ' ')
                .trim()
            if (content.isEmpty()) null
            else if (ordered) "${idx + 1}. $content" else "- $content"
        }.toList()
        if (items.isEmpty()) return ""
        return "\n\n" + items.joinToString("\n") + "\n\n"
    }

    /**
     * 剥离 `<div>` / `<p>` 等外壳后，把仅为了 HTML 美观而缩进的非列表行去缩进，
     * 避免 CommonMark 把 4+ 空格开头的普通段落/标题/图片误判为缩进代码块。
     */
    private fun dedentHtmlWrappedLines(text: String): String =
        text.split('\n').joinToString("\n") { line ->
            val trimmed = line.trimStart()
            if (trimmed.isEmpty()) return@joinToString ""
            val leading = line.length - trimmed.length
            // HTML 块内普通行（非嵌套列表）的行首缩进在浏览器中都会被折叠；
            // 仅保留嵌套列表项的缩进，避免 2 空格缩进的 <img>/<a> 标签行在渲染时变成 3 个空格宽间隔
            if (leading > 0 && !isNestedListLine(trimmed)) {
                trimmed
            } else {
                line
            }
        }

    private fun isNestedListLine(trimmed: String): Boolean =
        trimmed.startsWith("- ") ||
            trimmed.startsWith("* ") ||
            trimmed.startsWith("+ ") ||
            (trimmed.first().isDigit() && trimmed.indexOf(". ") in 1..4)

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

    private val refLinkDefRegex = Regex("""^[ ]{0,3}\[[^\]]+]:[ \t]+\S.*$""")

    /**
     * 将已归一化的长 Markdown 按安全块边界（优先二级/三级标题，其次段落空行）切分为若干渲染块，
     * 绝不在围栏代码块或 GFM 表格中间截断；若文档含引用式链接定义（`[id]: url`），自动保留到用到的块，
     * 供 `LazyColumn` 真正按需懒加载，避免 30+ SVG / 400+ 块在首帧一次性挂载卡顿。
     */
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
        var inFence = false
        var fenceChar = '`'
        var fenceLen = 0
        var inCentered = false
        var activeDetailsTitle: String? = null
        val detailsBuf = StringBuilder()

        fun flushBlock() {
            val s = cur.toString().trim('\n')
            if (s.isNotEmpty()) blocks.add(StyledMarkdownChunk(s, centered = inCentered))
            cur.setLength(0)
        }

        for (line in lines) {
            val trimmed = line.trimStart()
            if (!inFence && activeDetailsTitle == null && trimmed.startsWith(DETAILS_START_PREFIX) && trimmed.endsWith("\u0001")) {
                flushBlock()
                activeDetailsTitle = trimmed.removePrefix(DETAILS_START_PREFIX).removeSuffix("\u0001").trim()
                detailsBuf.setLength(0)
                continue
            }
            if (!inFence && activeDetailsTitle != null && trimmed == DETAILS_END) {
                val body = detailsBuf.toString().trim('\n')
                if (body.isNotEmpty()) {
                    blocks.add(StyledMarkdownChunk(body, centered = false, summaryTitle = activeDetailsTitle))
                }
                activeDetailsTitle = null
                detailsBuf.setLength(0)
                continue
            }
            if (activeDetailsTitle != null) {
                if (trimmed == CENTER_START || trimmed == CENTER_END) continue
                if (detailsBuf.isNotEmpty()) detailsBuf.append('\n')
                detailsBuf.append(line)
                continue
            }
            if (!inFence && trimmed == CENTER_START) {
                flushBlock()
                inCentered = true
                continue
            }
            if (!inFence && trimmed == CENTER_END) {
                flushBlock()
                inCentered = false
                continue
            }
            val leading = line.length - trimmed.length
            val isFenceLine = leading <= 3 && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))
            if (!inFence && isFenceLine) {
                inFence = true
                fenceChar = trimmed[0]
                fenceLen = trimmed.takeWhile { it == fenceChar }.length
            } else if (inFence && isFenceLine && trimmed[0] == fenceChar &&
                trimmed.takeWhile { it == fenceChar }.length >= fenceLen &&
                trimmed.dropWhile { it == fenceChar }.isBlank()
            ) {
                inFence = false
            }

            if (!inFence && refLinkDefRegex.matches(line)) {
                refDefs.add(line)
            }

            if (!inFence && line.isBlank() && cur.isNotEmpty()) {
                flushBlock()
            } else {
                if (cur.isNotEmpty()) cur.append('\n')
                cur.append(line)
            }
        }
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
