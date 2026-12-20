package io.candy.tick.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLogTest {

    @Test
    fun `redact strips hyphenated LLM keys, GitHub tokens, query secrets, and URL userinfo`() {
        val sample = buildString {
            append("openai=sk-proj-abc1234567890 ")
            append("deepseek=sk-1234567890abcdef ")
            append("anthropic=sk-ant-api03-xyz987654321 ")
            append("legacy=sk_live_1234567890 ")
            append("gh=ghp_1234567890abcdef ")
            append("pat=github_pat_11ABCDEFGH_1234567890 ")
            append("hdr=Bearer eyJhbGciOiJIUzI1NiJ9.payload ")
            append("url=https://alice:s3cr3t@example.com/v1?api_key=MYSECRETKEY123&token=TOK999#frag")
        }

        val redacted = DiagnosticLog.redact(sample)

        assertFalse(redacted.contains("sk-proj-abc"))
        assertFalse(redacted.contains("sk-1234567890"))
        assertFalse(redacted.contains("sk-ant-api03"))
        assertFalse(redacted.contains("sk_live_1234567890"))
        assertFalse(redacted.contains("ghp_1234567890"))
        assertFalse(redacted.contains("github_pat_11"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("alice:s3cr3t"))
        assertFalse(redacted.contains("MYSECRETKEY123"))
        assertFalse(redacted.contains("TOK999"))

        assertTrue(redacted.contains("https://[REDACTED]@example.com/v1?api_key=[REDACTED]&token=[REDACTED]#frag"))
        assertTrue(redacted.contains("Bearer [REDACTED]"))
    }
}
