package io.candy.tick.util

import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownNormalizerBenchmarkTest {

    @Test
    fun benchmarkLargeGitHubReadmeNormalization() {
        val sb = StringBuilder(64_000)
        sb.append("<div align=\"center\">\n<h1>CandyTick</h1>\n<picture><source media=\"(prefers-color-scheme: dark)\" srcset=\"dark.png\"><img src=\"light.png\" alt=\"logo\"></picture>\n</div>\n\n")
        for (i in 0 until 120) {
            sb.append("## Section $i with `inline_code_${i}_a` and `inline_code_${i}_b` and `inline_code_${i}_c`\n\n")
            sb.append("Use <b>bold $i</b> and <a href=\"https://example.com/$i\">link $i</a> with <code>cmd --flag=$i</code>.<br/>\n")
            sb.append("<table><tr><th>Col A</th><th>Col B</th></tr><tr><td>val   $i   one</td><td>val   $i   two</td></tr></table>\n\n")
        }
        val doc = sb.toString()

        repeat(3) { GitHubMarkdownNormalizer.normalizeForChunking(doc, isDark = true) }

        val iters = 10
        val t0 = System.nanoTime()
        var outLen = 0
        repeat(iters) {
            outLen = GitHubMarkdownNormalizer.normalizeForChunking(doc, isDark = true).length
        }
        val ms = (System.nanoTime() - t0) / 1_000_000.0 / iters
        println("BENCH_MARKDOWN_NORMALIZE_MS=%.3f outLen=%d".format(ms, outLen))
        assertTrue(outLen > 1000)
    }
}
