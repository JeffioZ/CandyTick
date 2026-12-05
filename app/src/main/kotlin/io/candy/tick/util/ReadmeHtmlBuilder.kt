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

/**
 * 将 GitHub HTML API（`Accept: application/vnd.github.html+json`）返回的清洗 HTML 片段，
 * 包装为适配 Miuix 亮/暗色主题、带 CSP 沙箱防护、高度同步、锚点定位与 DOM 无损翻译桥接的完整 HTML5 文档。
 */
object ReadmeHtmlBuilder {

    const val JS_BRIDGE_NAME = "CandyReadmeBridge"

    fun wrap(bodyHtml: String, theme: ReadmeThemeColors): String {
        val colorScheme = if (theme.isDark) "dark" else "light"
        val nonce = java.util.UUID.randomUUID().toString().replace("-", "")
        return buildString(bodyHtml.length + 4096) {
            append("<!DOCTYPE html>\n<html lang=\"und\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no\">\n")
            append("<meta name=\"color-scheme\" content=\"").append(colorScheme).append("\">\n")
            append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src https: http: data:; style-src 'unsafe-inline'; script-src 'nonce-").append(nonce).append("';\">\n")
            append("<style>\n")
            append(buildCss(theme))
            append("\n</style>\n</head>\n<body>\n<main id=\"candy-readme-root\" class=\"markdown-body\">\n")
            append(bodyHtml)
            append("\n</main>\n<script nonce=\"").append(nonce).append("\">\n")
            append(BRIDGE_SCRIPT)
            append("\n</script>\n</body>\n</html>")
        }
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
            overflow-wrap: anywhere;
            overflow-x: hidden;
            -webkit-text-size-adjust: 100%;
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
        h1 { font-size: 1.48em; padding-bottom: 0.28em; border-bottom: 1px solid var(--border); }
        h2 { font-size: 1.26em; padding-bottom: 0.22em; border-bottom: 1px solid var(--border); }
        h3 { font-size: 1.12em; }
        h4 { font-size: 1.02em; }
        h5, h6 { font-size: 0.94em; color: var(--fg-muted); }
        p, ul, ol, dl, blockquote, pre, details, .candy-table-wrap { margin: 0 0 0.85em 0; }
        a { color: var(--link); text-decoration: none; }
        a:active { opacity: 0.72; }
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
        ${if (t.isDark) """
        img[src$="#gh-light-mode-only"], img[src*="#gh-light-mode-only"] { display: none !important; }
        """ else """
        img[src$="#gh-dark-mode-only"], img[src*="#gh-dark-mode-only"] { display: none !important; }
        """}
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

            // 主动拦截页内 #anchor 点击（Android WebView 对同页 hash 跳转默认不回调 shouldOverrideUrlLoading）
            document.addEventListener('click', function(e) {
                var node = e.target;
                while (node && node.tagName !== 'A') node = node.parentElement;
                if (!node) return;
                var href = node.getAttribute('href') || '';
                if (href.length > 1 && href.charAt(0) === '#') {
                    e.preventDefault();
                    window.__candyScrollToAnchor(href.slice(1));
                }
            }, true);

            // HTML 块级无损逐段翻译（保留 <code>/<a>/<strong> 等内联标签，不拆碎句子；回填前白名单清洗）
            var BLOCK_SELECTOR = 'h1,h2,h3,h4,h5,h6,p,li,td,th,summary,blockquote';
            var SAFE_INLINE = { A: 1, CODE: 1, STRONG: 1, B: 1, EM: 1, I: 1, DEL: 1, S: 1, BR: 1, KBD: 1, SPAN: 1, SUB: 1, SUP: 1, SMALL: 1, MARK: 1 };
            var DROP_TAGS = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, IFRAME: 1, OBJECT: 1, EMBED: 1 };
            var savedBlocks = [];

            function isSafeHref(raw) {
                var cleaned = (raw || '').replace(/[\u0000-\u0020]+/g, '');
                if (!cleaned) return false;
                return /^(https?:|mailto:|#|\/|\.)/i.test(cleaned);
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
                                    continue;
                                }
                                if (tag === 'A' && (name === 'id' || name === 'name') && /^user-content-[a-zA-Z0-9_-]+$/.test(val)) {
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
                    if (el.closest('pre, script, style, svg')) continue;
                    // 仅采集叶子级块元素，避免父子块重复翻译
                    if (el.querySelector('p, ul, ol, table, pre, blockquote, h1, h2, h3, h4, h5, h6')) continue;
                    var text = (el.textContent || '').trim();
                    if (text.length < 2) continue;
                    if (/^[\d\s.,:;!?/\\|()\[\]{}<>+=_*~`"'@#￥$%^&—–-]+$/.test(text)) continue;
                    if (/^https?:\/\/\S+$/i.test(text)) continue;
                    // 跳过含图片/徽章或任务列表复选框的块级整段替换，防止回填清洗吞掉图标与复选框
                    if (el.querySelector('img, input')) continue;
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
