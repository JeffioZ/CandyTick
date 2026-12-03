package io.candy.tick.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
