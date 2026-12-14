package io.candy.tick.data

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GitHubApiAuthFallbackTest {

    @Test
    fun `fine-grained PAT 403 falls back anonymously on public repo without marking token rejected`() = runBlocking {
        val seenAuth = mutableListOf<String?>()
        val client = mockClient { req ->
            val auth = req.header("Authorization")
            seenAuth += auth
            if (auth != null) {
                jsonResponse(req, 403, """{"message":"Resource not accessible by personal access token"}""")
            } else {
                jsonResponse(req, 200, """{"id":42,"name":"demo","owner":{"login":"octocat"},"stargazers_count":10}""")
            }
        }
        val api = GitHubApi(tokenProvider = { "github_pat_scoped" }, baseClient = client)
        val result = api.repoInfo("octocat", "demo")
        assertTrue(result is RepoInfoResult.Fetched)
        assertEquals(42L, (result as RepoInfoResult.Fetched).info.githubId)
        assertEquals(listOf("Bearer github_pat_scoped", null), seenAuth)
        assertFalse(api.tokenRejected.value)
    }

    @Test
    fun `fine-grained PAT 403 on private repo maps anonymous 404 to TokenRejected`() = runBlocking {
        val seenAuth = mutableListOf<String?>()
        val client = mockClient { req ->
            val auth = req.header("Authorization")
            seenAuth += auth
            if (auth != null) {
                jsonResponse(req, 403, """{"message":"Resource not accessible by personal access token"}""")
            } else {
                jsonResponse(req, 404, """{"message":"Not Found"}""")
            }
        }
        val api = GitHubApi(tokenProvider = { "github_pat_scoped" }, baseClient = client)
        try {
            api.repoInfo("octocat", "private-repo")
            fail("Expected TokenRejected")
        } catch (e: SourceException) {
            assertEquals(SourceError.TokenRejected, e.error)
        }
        assertEquals(listOf("Bearer github_pat_scoped", null), seenAuth)
        assertFalse(api.tokenRejected.value)
    }

    @Test
    fun `rate-limited 403 does not retry anonymously`() = runBlocking {
        val calls = AtomicInteger()
        val client = mockClient { req ->
            calls.incrementAndGet()
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(403)
                .message("Forbidden")
                .header("x-ratelimit-remaining", "0")
                .header("x-ratelimit-reset", "1800000000")
                .body("""{"message":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }
        val api = GitHubApi(tokenProvider = { "github_pat_valid" }, baseClient = client)
        try {
            api.repoInfo("octocat", "demo")
            fail("Expected RateLimited")
        } catch (e: SourceException) {
            assertTrue(e.error is SourceError.RateLimited)
        }
        assertEquals(1, calls.get())
        assertFalse(api.tokenRejected.value)
    }

    @Test
    fun `401 invalid token still marks tokenRejected and retries anonymously`() = runBlocking {
        val seenAuth = mutableListOf<String?>()
        val client = mockClient { req ->
            val auth = req.header("Authorization")
            seenAuth += auth
            if (auth != null) {
                jsonResponse(req, 401, """{"message":"Bad credentials"}""")
            } else {
                jsonResponse(req, 200, """{"id":7,"name":"demo","owner":{"login":"octocat"},"stargazers_count":1}""")
            }
        }
        val api = GitHubApi(tokenProvider = { "ghp_revoked" }, baseClient = client)
        val result = api.repoInfo("octocat", "demo")
        assertTrue(result is RepoInfoResult.Fetched)
        assertEquals(listOf("Bearer ghp_revoked", null), seenAuth)
        assertTrue(api.tokenRejected.value)
    }

    private fun mockClient(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonResponse(req: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()
}
