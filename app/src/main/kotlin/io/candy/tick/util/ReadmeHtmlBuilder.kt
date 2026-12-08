package io.candy.tick.util

/**
 * WebView README 渲染主题色（全部使用标准 `#RRGGBB` / `rgba(...)` CSS 色值，纯 Kotlin 可单测）。
 */
data class ReadmeThemeColors(
    val isDark: Boolean,
    val textHex: String,
    val mutedTextHex: String,
    val linkHex: String,
    val surfaceHex: String,
    val subtleSurfaceHex: String,
    val borderHex: String,
    val accentHex: String,
    val noteHex: String,
    val tipHex: String,
    val importantHex: String,
    val warningHex: String,
    val cautionHex: String,
)

data class ReadmeUiLabels(
    val viewOnGitHub: String = "View on GitHub",
    val viewSource: String = "View source",
    val diagramHint: String = "Interactive diagram is not rendered inline",
)

/**
 * 将 GitHub HTML API（`Accept: application/vnd.github.html+json`）返回的清洗 HTML 片段，
 * 包装为适配 Miuix 亮/暗色主题、带 CSP 沙箱防护、高度同步、锚点定位与 DOM 无损翻译桥接的完整 HTML5 文档。
 */
object ReadmeHtmlBuilder {

    const val JS_BRIDGE_NAME = "CandyReadmeBridge"

    fun wrap(
        bodyHtml: String,
        theme: ReadmeThemeColors,
        labels: ReadmeUiLabels = ReadmeUiLabels(),
        docUrl: String? = null,
        docLang: String = "und",
    ): String {
        val colorScheme = if (theme.isDark) "dark" else "light"
        val safeLang = sanitizeLangTag(docLang)
        val nonce = java.util.UUID.randomUUID().toString().replace("-", "")
        val configScript = buildString {
            append("window.__candyUi = {")
            append("viewOnGitHub:").append(jsStringLiteral(labels.viewOnGitHub)).append(',')
            append("viewSource:").append(jsStringLiteral(labels.viewSource)).append(',')
            append("diagramHint:").append(jsStringLiteral(labels.diagramHint)).append(',')
            append("docUrl:").append(if (docUrl.isNullOrBlank()) "''" else jsStringLiteral(docUrl)).append(',')
            append("isDark:").append(theme.isDark)
            append("};\n")
        }
        return buildString(bodyHtml.length + 4096) {
            append("<!DOCTYPE html>\n<html lang=\"").append(safeLang).append("\" data-theme=\"").append(colorScheme).append("\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no\">\n")
            append("<meta name=\"color-scheme\" content=\"").append(colorScheme).append("\">\n")
            append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src https: http: data:; style-src 'unsafe-inline'; script-src 'nonce-").append(nonce).append("';\">\n")
            append("<style>\n")
            append(buildCss(theme))
            append("\n</style>\n</head>\n<body>\n<main id=\"candy-readme-root\" class=\"markdown-body\">\n")
            append(bodyHtml)
            append("\n</main>\n<script nonce=\"").append(nonce).append("\">\n")
            append(configScript)
            append(BRIDGE_SCRIPT)
            append("\n</script>\n</body>\n</html>")
        }
    }

    /** 纯主题切换时生成轻量 JS 原地更新 `:root` CSS 变量与 color-scheme，避免重载整页丢失 DOM 译文。 */
    fun buildThemeUpdateJs(t: ReadmeThemeColors): String {
        val colorScheme = if (t.isDark) "dark" else "light"
        return """(function(){var s=document.documentElement.style;""" +
            """s.setProperty('--fg',${jsStringLiteral(t.textHex)});""" +
            """s.setProperty('--fg-muted',${jsStringLiteral(t.mutedTextHex)});""" +
            """s.setProperty('--link',${jsStringLiteral(t.linkHex)});""" +
            """s.setProperty('--surface',${jsStringLiteral(t.surfaceHex)});""" +
            """s.setProperty('--surface-subtle',${jsStringLiteral(t.subtleSurfaceHex)});""" +
            """s.setProperty('--border',${jsStringLiteral(t.borderHex)});""" +
            """s.setProperty('--accent',${jsStringLiteral(t.accentHex)});""" +
            """s.setProperty('--alert-note',${jsStringLiteral(t.noteHex)});""" +
            """s.setProperty('--alert-tip',${jsStringLiteral(t.tipHex)});""" +
            """s.setProperty('--alert-important',${jsStringLiteral(t.importantHex)});""" +
            """s.setProperty('--alert-warning',${jsStringLiteral(t.warningHex)});""" +
            """s.setProperty('--alert-caution',${jsStringLiteral(t.cautionHex)});""" +
            """var m=document.querySelector('meta[name="color-scheme"]');if(m)m.content='$colorScheme';""" +
            """document.documentElement.dataset.theme='$colorScheme';""" +
            """if(window.__candyUi)window.__candyUi.isDark=${t.isDark};""" +
            """if(window.__candyReportHeight)window.__candyReportHeight();""" +
            """})();"""
    }

    /** 动态同步文档 lang 属性（切换中英文或 DOM 译文时确保 CJK 字形与断行规则准确）。 */
    fun buildLangUpdateJs(lang: String): String {
        val safeLang = sanitizeLangTag(lang)
        return """(function(){document.documentElement.lang=${jsStringLiteral(safeLang)};if(window.__candyReportHeight)window.__candyReportHeight();})();"""
    }

    private fun sanitizeLangTag(lang: String): String {
        val cleaned = lang.trim().filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }
        return cleaned.ifEmpty { "und" }
    }

    private fun jsStringLiteral(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '<' -> append("\\u003C")
                '>' -> append("\\u003E")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> append(ch)
            }
        }
        append('"')
    }

    private fun buildCss(t: ReadmeThemeColors): String = """
        :root {
            --fg: ${t.textHex};
            --fg-muted: ${t.mutedTextHex};
            --link: ${t.linkHex};
            --surface: ${t.surfaceHex};
            --surface-subtle: ${t.subtleSurfaceHex};
            --border: ${t.borderHex};
            --accent: ${t.accentHex};
            --alert-note: ${t.noteHex};
            --alert-tip: ${t.tipHex};
            --alert-important: ${t.importantHex};
            --alert-warning: ${t.warningHex};
            --alert-caution: ${t.cautionHex};
        }
        * { box-sizing: border-box; }
        html, body {
            margin: 0;
            padding: 0;
            background: var(--surface);
            color: var(--fg);
            font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans CJK SC", "PingFang SC", sans-serif;
            font-size: 14.5px;
            line-height: 1.62;
            word-wrap: break-word;
            overflow-wrap: break-word;
            overflow-x: hidden;
            -webkit-text-size-adjust: 100%;
        }
        html[data-theme="dark"] body {
            line-height: 1.66;
            letter-spacing: 0.01em;
        }
        .markdown-body { padding: 2px 0 8px 0; }
        .markdown-body > *:first-child { margin-top: 0 !important; }
        .markdown-body > *:last-child { margin-bottom: 0 !important; }
        .markdown-body .anchor,
        .markdown-body a.anchor,
        .markdown-body .octicon-link { display: none !important; }
        h1, h2, h3, h4, h5, h6 {
            margin: 1.15em 0 0.5em 0;
            font-weight: 600;
            line-height: 1.3;
            color: var(--fg);
        }
        h1 { font-size: 1.52em; letter-spacing: -0.01em; padding-bottom: 0.28em; border-bottom: 1px solid var(--border); }
        h2 { font-size: 1.28em; letter-spacing: -0.01em; padding-bottom: 0.22em; border-bottom: 1px solid var(--border); }
        h3 { font-size: 1.14em; }
        h4 { font-size: 1.06em; }
        h5, h6 { font-size: 0.96em; color: var(--fg-muted); }
        p, ul, ol, dl, blockquote, pre, details, .candy-table-wrap { margin: 0 0 0.85em 0; }
        a[href] {
            color: var(--link);
            text-decoration: underline;
            text-decoration-thickness: 1px;
            text-underline-offset: 2.5px;
            text-decoration-color: color-mix(in srgb, var(--link) 42%, transparent);
            overflow-wrap: anywhere;
        }
        a[href]:has(img), a.candy-diagram-link { text-decoration: none; }
        a[href]:active { opacity: 0.72; }
        code, td, th { overflow-wrap: anywhere; }
        .sr-only,
        .js-render-enrichment-loader,
        .js-render-needs-enrichment .render-plaintext-hidden {
            display: none !important;
        }
        .candy-diagram-card {
            margin: 0 0 0.9em 0;
            padding: 12px 14px;
            border-radius: 12px;
            border: 1px solid var(--border);
            background: var(--surface-subtle);
        }
        .candy-diagram-head {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 8px;
            flex-wrap: wrap;
        }
        .candy-diagram-title {
            font-size: 0.92em;
            font-weight: 600;
            color: var(--fg);
        }
        .candy-diagram-badge {
            display: inline-block;
            padding: 2px 7px;
            border-radius: 6px;
            font-size: 0.75em;
            font-weight: 600;
            letter-spacing: 0.03em;
            text-transform: uppercase;
            color: var(--fg-muted);
            background: var(--surface);
            border: 1px solid var(--border);
        }
        .candy-diagram-hint {
            margin: 8px 0 0 0;
            font-size: 0.86em;
            color: var(--fg-muted);
        }
        .candy-diagram-link {
            font-size: 0.84em;
            font-weight: 500;
            color: var(--link);
            text-decoration: none;
        }
        .candy-pie-wrap {
            display: flex;
            flex-direction: column;
            align-items: center;
            gap: 12px;
            margin-top: 10px;
        }
        .candy-pie-svg {
            width: 204px;
            height: 204px;
            max-width: 100%;
            overflow: visible;
        }
        .candy-pie-slice {
            cursor: pointer;
            transition: opacity 0.15s ease, transform 0.15s ease;
            transform-origin: 110px 110px;
        }
        .candy-pie-legend {
            width: 100%;
            display: flex;
            flex-direction: column;
            gap: 4px;
        }
        .candy-pie-item {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 5px 8px;
            border-radius: 8px;
            border: 1px solid transparent;
            font-size: 0.86em;
            color: var(--fg);
            cursor: pointer;
            transition: background 0.15s ease, border-color 0.15s ease, opacity 0.15s ease;
        }
        .candy-pie-item.is-active {
            background: var(--surface);
            border-color: var(--border);
        }
        .candy-pie-item.is-active .candy-pie-val {
            color: var(--fg);
            font-weight: 600;
        }
        .candy-pie-item.is-dim {
            opacity: 0.45;
        }
        .candy-pie-swatch {
            width: 10px;
            height: 10px;
            border-radius: 3px;
            flex: 0 0 10px;
        }
        .candy-pie-label {
            flex: 1 1 auto;
            min-width: 0;
        }
        .candy-pie-val {
            flex: 0 0 auto;
            color: var(--fg-muted);
            font-variant-numeric: tabular-nums;
            white-space: nowrap;
        }
        .candy-diagram-source {
            margin: 10px 0 0 0;
            padding: 0;
            border: none;
            background: transparent;
        }
        .candy-diagram-source > summary {
            font-size: 0.84em;
            font-weight: 500;
            color: var(--fg-muted);
        }
        .candy-diagram-source > pre {
            margin: 8px 0 0 0;
            background: var(--surface);
            border: 1px solid var(--border);
        }
        hr { border: 0; border-top: 1px solid var(--border); margin: 1.2em 0; }
        ul, ol { padding-left: 1.45em; }
        li + li { margin-top: 0.28em; }
        li > p { margin-bottom: 0.45em; }
        input[type="checkbox"] { margin-right: 0.4em; accent-color: var(--accent); }
        blockquote {
            margin-left: 0;
            padding: 0.2em 0 0.2em 0.9em;
            color: var(--fg-muted);
            border-left: 3px solid var(--border);
        }
        code, tt, kbd {
            font-family: ui-monospace, "JetBrains Mono", "Roboto Mono", monospace;
            font-size: 0.88em;
        }
        :not(pre) > code {
            padding: 0.14em 0.38em;
            border-radius: 6px;
            background: var(--surface-subtle);
        }
        kbd {
            display: inline-block;
            padding: 0.12em 0.42em;
            border-radius: 5px;
            border: 1px solid var(--border);
            background: var(--surface-subtle);
            font-size: 0.82em;
        }
        pre {
            padding: 12px 14px;
            border-radius: 12px;
            background: var(--surface-subtle);
            overflow-x: auto;
            -webkit-overflow-scrolling: touch;
            line-height: 1.48;
        }
        pre code {
            background: transparent;
            padding: 0;
            white-space: pre;
            word-wrap: normal;
            overflow-wrap: normal;
        }
        img, svg {
            max-width: 100%;
            height: auto;
            vertical-align: middle;
        }
        p img, a img { border-radius: 6px; }
        .candy-table-wrap {
            width: 100%;
            overflow-x: auto;
            -webkit-overflow-scrolling: touch;
            border-radius: 10px;
            border: 1px solid var(--border);
        }
        table {
            border-collapse: collapse;
            width: 100%;
            min-width: max-content;
            font-size: 0.92em;
        }
        th, td {
            padding: 7px 10px;
            border-bottom: 1px solid var(--border);
            border-right: 1px solid var(--border);
            text-align: left;
            vertical-align: top;
        }
        th:last-child, td:last-child { border-right: none; }
        tr:last-child td { border-bottom: none; }
        thead th {
            background: var(--surface-subtle);
            font-weight: 600;
        }
        details {
            border: 1px solid var(--border);
            border-radius: 12px;
            padding: 8px 12px;
            background: var(--surface-subtle);
        }
        summary {
            cursor: pointer;
            font-weight: 600;
            outline: none;
        }
        details[open] > summary { margin-bottom: 8px; }
        .markdown-alert {
            padding: 10px 12px;
            margin: 0 0 0.85em 0;
            border-left: 3.5px solid var(--alert-note);
            border-radius: 0 10px 10px 0;
            background: var(--surface-subtle);
        }
        .markdown-alert-title {
            display: flex;
            align-items: center;
            gap: 6px;
            font-weight: 600;
            margin-bottom: 4px;
        }
        .markdown-alert-note { border-left-color: var(--alert-note); }
        .markdown-alert-note .markdown-alert-title { color: var(--alert-note); }
        .markdown-alert-tip { border-left-color: var(--alert-tip); }
        .markdown-alert-tip .markdown-alert-title { color: var(--alert-tip); }
        .markdown-alert-important { border-left-color: var(--alert-important); }
        .markdown-alert-important .markdown-alert-title { color: var(--alert-important); }
        .markdown-alert-warning { border-left-color: var(--alert-warning); }
        .markdown-alert-warning .markdown-alert-title { color: var(--alert-warning); }
        .markdown-alert-caution { border-left-color: var(--alert-caution); }
        .markdown-alert-caution .markdown-alert-title { color: var(--alert-caution); }
        :root[data-theme="dark"] img[src$="#gh-light-mode-only"],
        :root[data-theme="dark"] img[src*="#gh-light-mode-only"] { display: none !important; }
        :root[data-theme="light"] img[src$="#gh-dark-mode-only"],
        :root[data-theme="light"] img[src*="#gh-dark-mode-only"] { display: none !important; }
    """.trimIndent()

    private val BRIDGE_SCRIPT = """
        (function() {
            var bridge = window.$JS_BRIDGE_NAME;
            var lastHeight = -1;
            var timer = null;

            function reportHeightNow() {
                if (!bridge || !bridge.onHeightChanged) return;
                var root = document.getElementById('candy-readme-root');
                var h = root ? Math.ceil(root.getBoundingClientRect().height) : Math.ceil(document.documentElement.scrollHeight);
                if (h > 0 && h !== lastHeight) {
                    lastHeight = h;
                    bridge.onHeightChanged(h);
                }
            }

            function scheduleHeight() {
                if (timer) clearTimeout(timer);
                timer = setTimeout(reportHeightNow, 180);
            }

            // 宽表格包裹横向滚动容器，避免撑爆视口宽度
            var tables = document.querySelectorAll('.markdown-body table');
            for (var i = 0; i < tables.length; i++) {
                var tbl = tables[i];
                if (tbl.parentElement && !tbl.parentElement.classList.contains('candy-table-wrap')) {
                    var wrap = document.createElement('div');
                    wrap.className = 'candy-table-wrap';
                    tbl.parentElement.insertBefore(wrap, tbl);
                    wrap.appendChild(tbl);
                }
            }

            // GitHub 富媒体占位区块（Mermaid / GeoJSON / STL 等）：在首帧测高前完成替换，避免二次高度跳动。
            (function enhanceRichBlocks() {
                var ui = window.__candyUi || {};
                var sections = document.querySelectorAll('section.js-render-needs-enrichment');
                if (!sections || sections.length === 0) return;

                var DEFAULT_PIE_PALETTE = ui.isDark
                    ? ['#6b96ff', '#4dd19d', '#f0b44c', '#f57680', '#a98bff', '#5cc2e8', '#f07ca4', '#9aa8bd']
                    : ['#2558d4', '#137a55', '#965405', '#c42b37', '#6b48c7', '#1b6e8c', '#b53b62', '#4b5e75'];

                function safeCssColor(raw, fallback) {
                    if (typeof raw !== 'string') return fallback;
                    var s = raw.trim();
                    if (/^#([0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i.test(s)) return s;
                    if (/^rgba?\(\s*\d{1,3}\s*,\s*\d{1,3}\s*,\s*\d{1,3}(\s*,\s*(0|1|0?\.\d+))?\s*\)$/i.test(s)) return s;
                    return fallback;
                }

                function srgbChannel(v) {
                    var s = v / 255;
                    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
                }

                function contrastTextOnHex(hex) {
                    var m = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(hex || '');
                    if (!m) return '#ffffff';
                    var h = m[1];
                    if (h.length === 3) h = h[0] + h[0] + h[1] + h[1] + h[2] + h[2];
                    var r = parseInt(h.slice(0, 2), 16);
                    var g = parseInt(h.slice(2, 4), 16);
                    var b = parseInt(h.slice(4, 6), 16);
                    var lum = 0.2126 * srgbChannel(r) + 0.7152 * srgbChannel(g) + 0.0722 * srgbChannel(b);
                    return lum > 0.179 ? '#111622' : '#ffffff';
                }

                function parseMermaidPie(raw) {
                    if (!raw) return null;
                    var text = raw.replace(/\r\n?/g, '\n');
                    var themeVars = {};
                    var initMatch = text.match(/%%\{\s*init\s*:\s*([\s\S]*?)\s*\}%%/i);
                    if (initMatch) {
                        try {
                            var parsedInit = JSON.parse(initMatch[1]);
                            if (parsedInit && parsedInit.themeVariables) {
                                themeVars = parsedInit.themeVariables;
                            }
                        } catch (e) {}
                        text = text.replace(/%%\{[\s\S]*?\}%%/g, '');
                    }
                    var lines = text.split('\n');
                    var started = false;
                    var showData = false;
                    var title = '';
                    var items = [];
                    for (var i = 0; i < lines.length; i++) {
                        var line = lines[i].trim();
                        if (!line || line.indexOf('%%') === 0) continue;
                        if (!started) {
                            var head = line.match(/^pie(?:\s+(showData))?(?:\s+title\s+(.+))?$/i);
                            if (!head) return null;
                            started = true;
                            showData = !!head[1];
                            if (head[2]) title = head[2].trim();
                            continue;
                        }
                        if (!title && /^title\s+(.+)$/i.test(line)) {
                            title = line.replace(/^title\s+/i, '').trim();
                            continue;
                        }
                        var m = line.match(/^"([^"]+)"\s*:\s*([0-9]+(?:\.[0-9]+)?)\s*$/);
                        if (m) {
                            items.push({ label: m[1], value: parseFloat(m[2]) });
                        }
                    }
                    if (!started || items.length === 0) return null;
                    var total = 0;
                    for (var j = 0; j < items.length; j++) {
                        if (items[j].value > 0) total += items[j].value;
                    }
                    if (total <= 0) return null;
                    return { title: title, showData: showData, items: items, total: total, themeVars: themeVars };
                }

                function createSvgEl(tag, attrs) {
                    var el = document.createElementNS('http://www.w3.org/2000/svg', tag);
                    for (var k in attrs) {
                        if (Object.prototype.hasOwnProperty.call(attrs, k)) {
                            el.setAttribute(k, String(attrs[k]));
                        }
                    }
                    return el;
                }

                function makeExternalGitHubLink(docUrl, uiLabels) {
                    if (!docUrl || !isSafeHref(docUrl)) return null;
                    var ghLink = document.createElement('a');
                    ghLink.className = 'candy-diagram-link';
                    ghLink.setAttribute('href', docUrl);
                    ghLink.textContent = (uiLabels.viewOnGitHub || 'View on GitHub') + ' ↗';
                    ghLink.addEventListener('click', function(ev) {
                        if (bridge && bridge.onOpenExternal) {
                            ev.preventDefault();
                            ev.stopPropagation();
                            bridge.onOpenExternal(docUrl);
                        }
                    });
                    return ghLink;
                }

                function buildPieCard(pie, docUrl, uiLabels) {
                    var card = document.createElement('div');
                    card.className = 'candy-diagram-card';

                    var head = document.createElement('div');
                    head.className = 'candy-diagram-head';
                    if (pie.title) {
                        var titleEl = document.createElement('span');
                        titleEl.className = 'candy-diagram-title';
                        titleEl.textContent = pie.title;
                        head.appendChild(titleEl);
                    } else {
                        var badge = document.createElement('span');
                        badge.className = 'candy-diagram-badge';
                        badge.textContent = 'Mermaid';
                        head.appendChild(badge);
                    }
                    var ghLink = makeExternalGitHubLink(docUrl, uiLabels);
                    if (ghLink) head.appendChild(ghLink);
                    card.appendChild(head);

                    var wrap = document.createElement('div');
                    wrap.className = 'candy-pie-wrap';

                    var svg = createSvgEl('svg', {
                        'class': 'candy-pie-svg',
                        'viewBox': '0 0 220 220',
                        'role': 'img',
                        'aria-label': pie.title || 'Pie chart'
                    });
                    var cx = 110, cy = 110, r = 92;
                    var startAngle = -Math.PI / 2;
                    var sliceEls = [];
                    var legendEls = [];
                    var activeIdx = -1;

                    function setActive(idx) {
                        activeIdx = (activeIdx === idx) ? -1 : idx;
                        for (var k = 0; k < legendEls.length; k++) {
                            var isTarget = (activeIdx === k);
                            legendEls[k].classList.toggle('is-active', isTarget);
                            legendEls[k].classList.toggle('is-dim', activeIdx !== -1 && !isTarget);
                        }
                        for (var s = 0; s < sliceEls.length; s++) {
                            var sl = sliceEls[s];
                            var on = (activeIdx === sl.idx);
                            sl.el.style.opacity = (activeIdx === -1 || on) ? '1' : '0.35';
                            sl.el.style.transform = on ? 'scale(1.03)' : 'scale(1)';
                        }
                    }

                    var positiveCount = 0;
                    for (var p = 0; p < pie.items.length; p++) {
                        if (pie.items[p].value > 0) positiveCount++;
                    }

                    var legend = document.createElement('div');
                    legend.className = 'candy-pie-legend';

                    for (var i = 0; i < pie.items.length; i++) {
                        var item = pie.items[i];
                        var fallbackColor = DEFAULT_PIE_PALETTE[i % DEFAULT_PIE_PALETTE.length];
                        var color = safeCssColor(pie.themeVars['pie' + (i + 1)], fallbackColor);
                        var labelFg = contrastTextOnHex(color);
                        var frac = item.value / pie.total;
                        var pctNum = Math.round(frac * 100);
                        var pctExact = (frac * 100).toFixed(1) + '%';

                        if (item.value > 0) {
                            var targetSvgSlice = null;
                            if (positiveCount === 1) {
                                targetSvgSlice = createSvgEl('circle', {
                                    cx: cx, cy: cy, r: r,
                                    fill: color,
                                    stroke: 'var(--surface)',
                                    'stroke-width': '1.5',
                                    'class': 'candy-pie-slice'
                                });
                                svg.appendChild(targetSvgSlice);
                                var fullLbl = createSvgEl('text', {
                                    x: String(cx), y: String(cy),
                                    fill: labelFg,
                                    'font-size': '13',
                                    'font-weight': '600',
                                    'text-anchor': 'middle',
                                    'dominant-baseline': 'central',
                                    'pointer-events': 'none'
                                });
                                fullLbl.textContent = '100%';
                                svg.appendChild(fullLbl);
                            } else {
                                var sweep = frac * Math.PI * 2;
                                var endAngle = startAngle + sweep;
                                var x1 = cx + r * Math.cos(startAngle);
                                var y1 = cy + r * Math.sin(startAngle);
                                var x2 = cx + r * Math.cos(endAngle);
                                var y2 = cy + r * Math.sin(endAngle);
                                var largeArc = sweep > Math.PI ? 1 : 0;
                                var d = 'M ' + cx + ' ' + cy +
                                    ' L ' + x1.toFixed(2) + ' ' + y1.toFixed(2) +
                                    ' A ' + r + ' ' + r + ' 0 ' + largeArc + ' 1 ' + x2.toFixed(2) + ' ' + y2.toFixed(2) + ' Z';
                                targetSvgSlice = createSvgEl('path', {
                                    d: d,
                                    fill: color,
                                    stroke: 'var(--surface)',
                                    'stroke-width': '1.5',
                                    'stroke-linejoin': 'round',
                                    'class': 'candy-pie-slice'
                                });
                                svg.appendChild(targetSvgSlice);
                                if (frac >= 0.07) {
                                    var mid = startAngle + sweep / 2;
                                    var tx = cx + (r * 0.62) * Math.cos(mid);
                                    var ty = cy + (r * 0.62) * Math.sin(mid);
                                    var lbl = createSvgEl('text', {
                                        x: tx.toFixed(1),
                                        y: ty.toFixed(1),
                                        fill: labelFg,
                                        'font-size': '12',
                                        'font-weight': '600',
                                        'text-anchor': 'middle',
                                        'dominant-baseline': 'central',
                                        'pointer-events': 'none'
                                    });
                                    lbl.textContent = pctNum + '%';
                                    svg.appendChild(lbl);
                                }
                                startAngle = endAngle;
                            }
                            (function(index) {
                                targetSvgSlice.addEventListener('click', function() { setActive(index); });
                            })(i);
                            sliceEls.push({ idx: i, el: targetSvgSlice });
                        }

                        var row = document.createElement('div');
                        row.className = 'candy-pie-item';
                        var swatch = document.createElement('span');
                        swatch.className = 'candy-pie-swatch';
                        swatch.style.background = color;
                        var textEl = document.createElement('span');
                        textEl.className = 'candy-pie-label';
                        textEl.textContent = item.label;
                        var valEl = document.createElement('span');
                        valEl.className = 'candy-pie-val';
                        valEl.textContent = pie.showData ? (item.value + ' · ' + pctExact) : pctExact;
                        row.appendChild(swatch);
                        row.appendChild(textEl);
                        row.appendChild(valEl);
                        (function(index) {
                            row.addEventListener('click', function() { setActive(index); });
                        })(i);
                        legend.appendChild(row);
                        legendEls.push(row);
                    }

                    wrap.appendChild(svg);
                    wrap.appendChild(legend);
                    card.appendChild(wrap);
                    return card;
                }

                function buildFallbackCard(typeLabel, rawSource, docUrl, uiLabels) {
                    var card = document.createElement('div');
                    card.className = 'candy-diagram-card';

                    var head = document.createElement('div');
                    head.className = 'candy-diagram-head';
                    var badge = document.createElement('span');
                    badge.className = 'candy-diagram-badge';
                    badge.textContent = typeLabel || 'Diagram';
                    head.appendChild(badge);
                    var ghLink = makeExternalGitHubLink(docUrl, uiLabels);
                    if (ghLink) head.appendChild(ghLink);
                    card.appendChild(head);

                    var hint = document.createElement('p');
                    hint.className = 'candy-diagram-hint';
                    hint.textContent = uiLabels.diagramHint || 'Interactive diagram is not rendered inline';
                    card.appendChild(hint);

                    if (rawSource) {
                        var details = document.createElement('details');
                        details.className = 'candy-diagram-source';
                        var summary = document.createElement('summary');
                        summary.textContent = uiLabels.viewSource || 'View source';
                        var pre = document.createElement('pre');
                        var code = document.createElement('code');
                        code.textContent = rawSource.trim();
                        pre.appendChild(code);
                        details.appendChild(summary);
                        details.appendChild(pre);
                        card.appendChild(details);
                    }
                    return card;
                }

                for (var s = 0; s < sections.length; s++) {
                    var sec = sections[s];
                    var type = (sec.getAttribute('data-type') || '').toLowerCase();
                    var target = sec.querySelector('.js-render-enrichment-target');
                    var pre = sec.querySelector('pre');
                    var raw = (target && target.getAttribute('data-plain')) || (pre && pre.textContent) || '';
                    var rendered = null;
                    if (type === 'mermaid') {
                        var pie = parseMermaidPie(raw);
                        if (pie) rendered = buildPieCard(pie, ui.docUrl, ui);
                    }
                    if (!rendered) {
                        rendered = buildFallbackCard(type || 'diagram', raw, ui.docUrl, ui);
                    }
                    if (sec.parentElement) {
                        sec.parentElement.replaceChild(rendered, sec);
                    }
                }
            })();

            // 修复部分 README 直接粘贴 github.com/.../blob/... 导致图片无法直出的问题（保留 #gh-dark-mode-only 等哈希）
            var imgs = document.querySelectorAll('img');
            var initialReported = false;
            var initialTimer = null;

            function hasPendingImages() {
                for (var m = 0; m < imgs.length; m++) {
                    if (!imgs[m].complete) return true;
                }
                return false;
            }

            function finishInitialReport() {
                if (initialTimer) {
                    clearTimeout(initialTimer);
                    initialTimer = null;
                }
                if (!initialReported) {
                    initialReported = true;
                    reportHeightNow();
                }
            }

            function onImageSettled() {
                if (!initialReported) {
                    if (!hasPendingImages()) finishInitialReport();
                    return;
                }
                scheduleHeight();
            }

            for (var j = 0; j < imgs.length; j++) {
                var img = imgs[j];
                var src = img.getAttribute('src') || '';
                if (/^https?:\/\/github\.com\/[^/]+\/[^/]+\/blob\//i.test(src) && src.indexOf('raw=true') === -1) {
                    var hashIdx = src.indexOf('#');
                    var beforeHash = hashIdx === -1 ? src : src.slice(0, hashIdx);
                    var hashPart = hashIdx === -1 ? '' : src.slice(hashIdx);
                    var sep = beforeHash.indexOf('?') === -1 ? '?' : '&';
                    img.setAttribute('src', beforeHash + sep + 'raw=true' + hashPart);
                }
                img.addEventListener('load', onImageSettled);
                img.addEventListener('error', onImageSettled);
            }

            if (typeof ResizeObserver !== 'undefined') {
                var ro = new ResizeObserver(function() {
                    if (initialReported) scheduleHeight();
                });
                var observeTarget = document.getElementById('candy-readme-root') || document.body;
                ro.observe(observeTarget);
            }
            window.__candyReportHeight = function() {
                if (initialTimer) {
                    clearTimeout(initialTimer);
                    initialTimer = null;
                }
                initialReported = true;
                lastHeight = -1;
                reportHeightNow();
            };
            window.addEventListener('load', function() {
                if (!initialReported) {
                    finishInitialReport();
                } else {
                    reportHeightNow();
                }
            });
            document.addEventListener('toggle', scheduleHeight, true);
            if (hasPendingImages()) {
                initialTimer = setTimeout(finishInitialReport, 350);
            } else {
                finishInitialReport();
            }

            // 锚点定位：兼容 GitHub HTML API 自动添加的 user-content- 前缀、隐藏 a.anchor 及 <a name>
            window.__candyScrollToAnchor = function(slug) {
                if (!slug || !bridge || !bridge.onScrollToY) return;
                var decoded = slug;
                try { decoded = decodeURIComponent(slug); } catch (e) {}
                var candidates = [
                    slug, 'user-content-' + slug,
                    slug.toLowerCase(), 'user-content-' + slug.toLowerCase(),
                    decoded, 'user-content-' + decoded,
                    decoded.toLowerCase(), 'user-content-' + decoded.toLowerCase()
                ];
                var el = null;
                for (var k = 0; k < candidates.length; k++) {
                    el = document.getElementById(candidates[k]);
                    if (el) break;
                }
                if (!el) {
                    var named = document.getElementsByName(decoded);
                    if (named && named.length > 0) el = named[0];
                }
                if (!el) {
                    var namedPrefixed = document.getElementsByName('user-content-' + decoded);
                    if (namedPrefixed && namedPrefixed.length > 0) el = namedPrefixed[0];
                }
                if (el) {
                    // GitHub 把 id 放在被 display:none 隐藏的 a.anchor 上，需回退到可见父节点（如 h2/h3）测坐标
                    var target = el;
                    while (target && target.getClientRects && target.getClientRects().length === 0 && target.parentElement) {
                        target = target.parentElement;
                    }
                    var rect = target.getBoundingClientRect();
                    bridge.onScrollToY(Math.max(0, Math.round(rect.top + window.scrollY)));
                }
            };

            // 主动拦截页内 #anchor 与根目录相对路径 /... 点击：
            // 1) Android WebView 对同页 hash 跳转默认不回调 shouldOverrideUrlLoading；
            // 2) 以 / 开头的路径若交给 WebView 基于 raw.githubusercontent.com/{owner}/{repo}/{branch}/ 解析，会丢失 owner/repo 前缀。
            document.addEventListener('click', function(e) {
                var node = e.target;
                while (node && node.tagName !== 'A') node = node.parentElement;
                if (!node) return;
                var href = (node.getAttribute('href') || '').trim();
                if (!href) return;
                if (href.charAt(0) === '#') {
                    e.preventDefault();
                    if (href.length > 1) {
                        window.__candyScrollToAnchor(href.slice(1));
                    } else if (bridge && bridge.onScrollToY) {
                        bridge.onScrollToY(0);
                    }
                    return;
                }
                if (href.charAt(0) === '/' && href.charAt(1) !== '/') {
                    if (bridge && bridge.onLinkClick) {
                        e.preventDefault();
                        bridge.onLinkClick(href);
                    }
                }
            }, true);

            // HTML 块级无损逐段翻译（保留 <code>/<a>/<strong> 等内联标签，不拆碎句子；回填前白名单清洗）
            var BLOCK_SELECTOR = 'h1,h2,h3,h4,h5,h6,p,li,td,th,summary,blockquote';
            var SAFE_INLINE = { A: 1, CODE: 1, STRONG: 1, B: 1, EM: 1, I: 1, DEL: 1, S: 1, BR: 1, KBD: 1, SPAN: 1, SUB: 1, SUP: 1, SMALL: 1, MARK: 1 };
            var DROP_TAGS = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, IFRAME: 1, OBJECT: 1, EMBED: 1 };
            var savedBlocks = [];

            function isSafeHref(raw) {
                var trimmed = (raw || '').trim();
                if (!trimmed) return false;
                var compact = trimmed.replace(/[\u0000-\u0020]+/g, '');
                if (!compact) return false;
                if (/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(compact)) {
                    return /^(https?:|mailto:)/i.test(compact);
                }
                return true;
            }

            function sanitizeFragment(html) {
                var tpl = document.createElement('template');
                tpl.innerHTML = html;
                function walk(parent) {
                    var children = Array.prototype.slice.call(parent.childNodes);
                    for (var i = 0; i < children.length; i++) {
                        var child = children[i];
                        if (child.nodeType === 1) {
                            var tag = child.tagName;
                            if (DROP_TAGS[tag]) {
                                parent.removeChild(child);
                                continue;
                            }
                            if (!SAFE_INLINE[tag]) {
                                var txt = document.createTextNode(child.textContent || '');
                                parent.replaceChild(txt, child);
                                continue;
                            }
                            var attrs = Array.prototype.slice.call(child.attributes);
                            for (var a = 0; a < attrs.length; a++) {
                                var name = attrs[a].name.toLowerCase();
                                var val = attrs[a].value || '';
                                if (tag === 'A' && name === 'href' && isSafeHref(val)) {
                                    var trimmedHref = val.trim();
                                    if (trimmedHref !== val) child.setAttribute('href', trimmedHref);
                                    continue;
                                }
                                if (tag === 'A' && (name === 'id' || name === 'name') && /^user-content-[^\s"'<>]+$/.test(val)) {
                                    continue;
                                }
                                if (tag === 'A' && name === 'class' && val.trim() === 'anchor') {
                                    continue;
                                }
                                child.removeAttribute(attrs[a].name);
                            }
                            walk(child);
                        }
                    }
                }
                walk(tpl.content);
                return tpl.innerHTML;
            }

            function ensureBlocksCollected() {
                if (savedBlocks.length > 0) return;
                var root = document.getElementById('candy-readme-root') || document.body;
                var nodes = root.querySelectorAll(BLOCK_SELECTOR);
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.closest('pre, script, style, svg, .js-render-needs-enrichment, .candy-diagram-card')) continue;
                    // 仅采集叶子级块元素，避免父子块重复翻译
                    if (el.querySelector('p, ul, ol, table, pre, blockquote, h1, h2, h3, h4, h5, h6')) continue;
                    var text = (el.textContent || '').trim();
                    if (text.length < 2) continue;
                    if (/^[\d\s.,:;!?/\\|()\[\]{}<>+=_*~`"'@#￥$%^&—–-]+$/.test(text)) continue;
                    if (/^https?:\/\/\S+$/i.test(text)) continue;
                    // 跳过含图片/徽章、内联 SVG（如 GitHub Alert 图标）或任务列表复选框的块级整段替换，防止回填清洗吞掉图标与复选框
                    if (el.querySelector('img, input, svg')) continue;
                    savedBlocks.push({ id: savedBlocks.length, el: el, origHtml: el.innerHTML });
                }
            }

            window.__candyCollectTranslatable = function() {
                ensureBlocksCollected();
                var list = [];
                for (var i = 0; i < savedBlocks.length; i++) {
                    list.push({ id: savedBlocks[i].id, html: savedBlocks[i].origHtml });
                }
                return JSON.stringify(list);
            };

            window.__candyApplyTranslations = function(map) {
                if (!map) return;
                ensureBlocksCollected();
                for (var i = 0; i < savedBlocks.length; i++) {
                    var item = savedBlocks[i];
                    var translated = map[String(item.id)];
                    if (typeof translated === 'string' && translated.length > 0) {
                        item.el.innerHTML = sanitizeFragment(translated);
                    }
                }
                scheduleHeight();
            };

            window.__candyRestoreOriginal = function() {
                for (var i = 0; i < savedBlocks.length; i++) {
                    savedBlocks[i].el.innerHTML = savedBlocks[i].origHtml;
                }
                scheduleHeight();
            };
        })();
    """.trimIndent()
}
