package io.candy.tick.data.translation

import io.candy.tick.data.model.TranslationConfig
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslatorTest {

    @Test
    fun `chatCompletionsUrl normalizes trailing slash and existing path`() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            Translator.chatCompletionsUrl("https://api.deepseek.com/v1"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            Translator.chatCompletionsUrl("https://api.deepseek.com/v1/"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            Translator.chatCompletionsUrl("https://api.openai.com/v1/chat/completions"),
        )
        assertNull(Translator.chatCompletionsUrl("ftp://invalid.example.com"))
        assertNull(Translator.chatCompletionsUrl("https://"))
        assertNull(Translator.chatCompletionsUrl("https://bad host"))
    }

    @Test
    fun `parseDeepSeekBalance formats CNY and USD balances`() {
        val cny = """{"is_available":true,"balance_infos":[{"currency":"CNY","total_balance":"9.82"}]}"""
        assertEquals("¥9.82", Translator.parseDeepSeekBalance(cny))

        val usd = """{"is_available":true,"balance_infos":[{"currency":"USD","total_balance":"4.50"}]}"""
        assertEquals("$4.50", Translator.parseDeepSeekBalance(usd))

        assertNull(Translator.parseDeepSeekBalance("""{"balance_infos":[]}"""))
    }

    @Test
    fun `parseIndexedJsonMap handles plain JSON and fenced JSON`() {
        val plain = """{"0":"快速开始","1":"运行 <code>cargo install</code>"}"""
        assertEquals(
            mapOf(0 to "快速开始", 1 to "运行 <code>cargo install</code>"),
            Translator.parseIndexedJsonMap(plain),
        )

        val fenced = "```json\n{\"2\": \"提示\"}\n```"
        assertEquals(mapOf(2 to "提示"), Translator.parseIndexedJsonMap(fenced))
    }

    @Test
    fun `extractErrorHint classifies unsupported params and missing models`() {
        val paramErr = """{"error":{"message":"Unsupported parameter: 'max_tokens' is not supported with this model.","type":"invalid_request_error","param":"max_tokens"}}"""
        val paramHint = Translator.extractErrorHint(paramErr)
        assertTrue(Translator.isUnsupportedParamError(paramHint))
        assertFalse(Translator.isModelNotFoundError(paramHint))

        val modelErr = """{"error":{"message":"The model `foo-bar` does not exist","code":"model_not_found"}}"""
        val modelHint = Translator.extractErrorHint(modelErr)
        assertTrue(Translator.isModelNotFoundError(modelHint))
        assertFalse(Translator.isUnsupportedParamError(modelHint))
    }

    @Test
    fun `splitMarkdownChunks splits on paragraph boundaries without breaking fenced code`() {
        val codeBlock = buildString {
            append("```kotlin\n")
            append("fun demo() {\n\n")
            append("    println(\"keep intact\")\n")
            append("}\n")
            append("```")
        }
        val md = "Intro paragraph.\n\n$codeBlock\n\nClosing paragraph."
        val chunks = Translator.splitMarkdownChunks(md, maxChars = 40)
        assertEquals(3, chunks.size)
        assertEquals("Intro paragraph.", chunks[0])
        assertEquals(codeBlock, chunks[1])
        assertEquals("Closing paragraph.", chunks[2])
    }

    @Test
    fun `translation cache persists to disk and reloads after memory clear`() = runBlocking {
        val dir = Files.createTempDirectory("candytick-tr-cache").toFile()
        try {
            val cache = TranslationCache(dir)
            cache.put("zh-CN", "deepseek-chat", "Hello world", "你好世界")
            assertEquals("你好世界", cache.peek("zh-CN", "deepseek-chat", "Hello world"))
            cache.clearMemory()
            assertNull(cache.peek("zh-CN", "deepseek-chat", "Hello world"))
            assertEquals("你好世界", cache.get("zh-CN", "deepseek-chat", "Hello world"))
            assertEquals("你好世界", cache.peek("zh-CN", "deepseek-chat", "Hello world"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `getCached trims model name consistently`() = runBlocking {
        val dir = Files.createTempDirectory("candytick-tr-trim").toFile()
        try {
            val cache = TranslationCache(dir)
            cache.put("zh-CN", "deepseek-chat", "Release notes", "更新日志")
            val translator = Translator(
                configProvider = {
                    TranslationConfig(
                        baseUrl = "https://api.deepseek.com/v1",
                        model = "  deepseek-chat  ",
                    )
                },
                apiKeyProvider = { "sk-test" },
                cacheDir = dir,
            )
            // 通过 translateBatch 命中同目录磁盘缓存并预热内存（不发网络请求），验证前后空格 trim 一致性
            val batch = translator.translateBatch(listOf("Release notes"), "zh-CN")
            assertEquals("更新日志", batch.translations["Release notes"])
            assertEquals("更新日志", translator.getCached("Release notes", "zh-CN"))
            val emptyModelTranslator = Translator(
                configProvider = { TranslationConfig(model = "   ") },
                cacheDir = dir,
            )
            assertNull(emptyModelTranslator.getCached("Release notes", "zh-CN"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `translation cache prunes oldest disk files when exceeding entry limit`() = runBlocking {
        val dir = Files.createTempDirectory("candytick-tr-prune").toFile()
        try {
            val sub = File(dir, TranslationCache.DIR_NAME).apply { mkdirs() }
            // 预置超过上限的旧文件
            val now = System.currentTimeMillis()
            val oldest = File(sub, "00000000000000000000000000000000.txt").apply {
                writeText("old")
                setLastModified(now - 10_000L)
            }
            for (i in 1..TranslationCache.MAX_DISK_ENTRIES) {
                File(sub, "%032x.txt".format(i)).apply {
                    writeText("v$i")
                    setLastModified(now - 5_000L + i)
                }
            }
            val cache = TranslationCache(dir)
            // 写入 20 次触发一次清理周期
            for (i in 1..20) {
                cache.put("zh-CN", "m", "src-$i", "dst-$i")
            }
            val remaining = sub.listFiles { f -> f.isFile && f.name.endsWith(".txt") }.orEmpty()
            assertTrue("remaining=${remaining.size}", remaining.size <= TranslationCache.MAX_DISK_ENTRIES)
            assertFalse(oldest.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `resolveTargetLanguage maps all supported app languages`() {
        val dir = Files.createTempDirectory("candytick-tr-lang").toFile()
        try {
            val translator = Translator(
                configProvider = { TranslationConfig() },
                cacheDir = dir,
            )
            assertEquals("zh-CN", translator.resolveTargetLanguage("zh"))
            assertEquals("zh-CN", translator.resolveTargetLanguage("zh-CN"))
            assertEquals("zh-TW", translator.resolveTargetLanguage("zh-Hant"))
            assertEquals("zh-TW", translator.resolveTargetLanguage("zh-TW"))
            assertEquals("zh-TW", translator.resolveTargetLanguage("zh-HK"))
            assertEquals("ja", translator.resolveTargetLanguage("ja"))
            assertEquals("ko", translator.resolveTargetLanguage("ko"))
            assertEquals("en", translator.resolveTargetLanguage("en"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
