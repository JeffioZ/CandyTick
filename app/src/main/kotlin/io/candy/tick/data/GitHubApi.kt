package io.candy.tick.data

import io.candy.tick.util.runQuietly
import io.candy.tick.data.download.ApkDownloader
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.parseInstant
import io.candy.tick.util.ApkPicker
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * GitHub REST 请求、条件缓存和安装包流式下载。
 */
class GitHubApi(
    private val tokenProvider: () -> String?,
    baseClient: OkHttpClient = OkHttpClient(),
) {

    /** 匿名限额保护场景的判断（如分支日期的全量拉取）：是否配置了未遭 401 拒绝的令牌——
     *  rejected 后实际走匿名 60/h，fullPage 门必须跟着关（DSH 全量 review H1） */
    val hasToken: Boolean get() = !tokenProvider().isNullOrBlank() && !rejected.value

    private val json = Json { ignoreUnknownKeys = true }
    private val client = baseClient.newBuilder()
        .connectTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_S, TimeUnit.SECONDS) // 整体超时 15s（四类失败约定）
        .build()
    private val downloadClient = client.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()

    /** GitHub core API 额度快照（来自每次响应头或免费 /rate_limit 接口） */
    data class RateLimitInfo(
        val limit: Int,
        val used: Int,
        val remaining: Int,
        val resetAt: Instant?,
        val authenticated: Boolean,
    )

    sealed interface TokenValidation {
        data class Valid(val username: String?, val rateLimit: RateLimitInfo?) : TokenValidation
        data object Invalid : TokenValidation
    }

    /** Token 被 GitHub 拒绝（401）过：已自动降级匿名，设置页提示用户清理 */
    private val rejected = MutableStateFlow(false)
    val tokenRejected: StateFlow<Boolean> = rejected.asStateFlow()

    private val _rateLimit = MutableStateFlow<RateLimitInfo?>(null)
    val rateLimit: StateFlow<RateLimitInfo?> = _rateLimit.asStateFlow()

    /** 换新 Token 验证通过后清除降级标记 */
    fun clearTokenRejected() {
        rejected.value = false
    }

    /** 新凭据已确认落盘后写入对应的额度快照 */
    fun applyRateLimit(info: RateLimitInfo) {
        updateRateLimit(info, force = true)
    }

    suspend fun repoInfo(owner: String, repo: String, etag: String? = null): RepoInfoResult =
        withContext(Dispatchers.IO) {
            try {
                readAuthenticated(request(apiUrl("repos", owner, repo), etag)) {
                    checkHttp(it)
                    when (it.code) {
                        304 -> RepoInfoResult.NotModified
                        else -> {
                            val gh = json.decodeFromString<GhRepo>(it.body.string())
                            RepoInfoResult.Fetched(gh.toInfo(gh.owner.login, gh.name, it.header("etag")))
                        }
                    }
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    suspend fun commits(owner: String, repo: String, page: Int = 1, sha: String? = null): List<CommitRecord> =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "commits")
                    .newBuilder()
                    .addQueryParameter("per_page", COMMITS_PER_PAGE.toString())
                    .addQueryParameter("page", page.toString())
                    .apply { if (sha != null) addQueryParameter("sha", sha) }
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    if (it.isEmptyRepo()) return@readAuthenticated emptyList()
                    if (sha != null && it.isMissingRef()) throw SourceException(SourceError.BranchUnavailable)
                    checkHttp(it)
                    json.decodeFromString<List<GhCommit>>(it.body.string()).map { c ->
                        CommitRecord(
                            sha = c.sha,
                            message = c.commit.message,
                            author = c.commit.author?.name,
                            // committer date 优先：落枝时间才是「该分支最后有动静」的真源
                            // （rebase/squash 会改写 committer），与 tip 快照/分支行同口径，
                            // 保证首页卡片时间与详情提交首行精确一致
                            date = parseInstant(c.commit.committer?.date ?: c.commit.author?.date),
                        )
                    }
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    suspend fun branches(owner: String, repo: String, page: Int): BranchPage =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "branches")
                    .newBuilder()
                    .addQueryParameter("per_page", "100")
                    .addQueryParameter("page", page.toString())
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    checkHttp(it)
                    BranchPage(
                        names = json.decodeFromString<List<GhBranch>>(it.body.string()).map { branch -> branch.name },
                        hasNext = it.header("Link")?.contains("rel=\"next\"") == true,
                    )
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    suspend fun releases(owner: String, repo: String, page: Int = 1, perPage: Int = RELEASES_PER_PAGE): List<ReleaseRecord> =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "releases")
                    .newBuilder()
                    .addQueryParameter("per_page", perPage.toString())
                    .addQueryParameter("page", page.toString())
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    checkHttp(it)
                    json.decodeFromString<List<GhRelease>>(it.body.string()).map(::toReleaseRecord)
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    suspend fun releaseByTag(owner: String, repo: String, tag: String): ReleaseRecord =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "releases", "tags", tag)
                readAuthenticated(request(url, etag = null)) {
                    checkHttp(it)
                    toReleaseRecord(json.decodeFromString<GhRelease>(it.body.string()))
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    suspend fun latestStableRelease(owner: String, repo: String): ReleaseRecord? =
        withContext(Dispatchers.IO) {
            try {
                readAuthenticated(request(apiUrl("repos", owner, repo, "releases", "latest"), etag = null)) {
                    if (it.code == 404) return@readAuthenticated null
                    checkHttp(it)
                    toReleaseRecord(json.decodeFromString<GhRelease>(it.body.string()))
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    /**
     * 拉取最新发布版本：
     * - [includePrerelease] = false：走 `/releases/latest`（仅正式版，供后台自动更新）。
     * - [includePrerelease] = true：拉取近期发布，过滤草稿后按版本号择优（供手动检查包含测试版）。
     */
    suspend fun latestRelease(
        owner: String,
        repo: String,
        includePrerelease: Boolean,
    ): ReleaseRecord? {
        if (!includePrerelease) return latestStableRelease(owner, repo)
        return withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "releases")
                    .newBuilder()
                    .addQueryParameter("per_page", "10")
                    .addQueryParameter("page", "1")
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    if (it.code == 404) return@readAuthenticated null
                    checkHttp(it)
                    val published = json.decodeFromString<List<GhRelease>>(it.body.string())
                        .filter { r -> !r.draft && r.tag_name.isNotBlank() }
                        .map(::toReleaseRecord)
                    pickLatestRelease(published)
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }
    }

    /**
     * 拉取仓库默认 README（GitHub 服务端直接渲染为清洗后的 HTML）。
     * 304 复用缓存；404 或空仓库返回 [ReadmeResult.NotFound]（私有仓 Token 失效仍正常抛 TokenRejected）。
     */
    suspend fun readme(
        owner: String,
        repo: String,
        ref: String? = null,
        etag: String? = null,
    ): ReadmeResult = fetchHtmlDocument(
        url = apiUrl("repos", owner, repo, "readme").newBuilder().apply {
            if (!ref.isNullOrBlank()) addQueryParameter("ref", ref)
        }.build(),
        owner = owner,
        repo = repo,
        ref = ref,
        fallbackPath = "README.md",
        etag = etag,
    )

    /**
     * 拉取同仓库指定 Markdown 文件的渲染 HTML（用于多语言 README 等页内切换）。
     */
    suspend fun markdownFile(
        owner: String,
        repo: String,
        path: String,
        ref: String? = null,
        etag: String? = null,
    ): ReadmeResult {
        val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return ReadmeResult.NotFound
        val url = BASE_URL.toHttpUrl().newBuilder()
            .addPathSegment("repos")
            .addPathSegment(owner)
            .addPathSegment(repo)
            .addPathSegment("contents")
            .apply {
                segments.forEach(::addPathSegment)
                if (!ref.isNullOrBlank()) addQueryParameter("ref", ref)
            }
            .build()
        return fetchHtmlDocument(
            url = url,
            owner = owner,
            repo = repo,
            ref = ref,
            fallbackPath = segments.joinToString("/"),
            etag = etag,
        )
    }

    private suspend fun fetchHtmlDocument(
        url: HttpUrl,
        owner: String,
        repo: String,
        ref: String?,
        fallbackPath: String,
        etag: String?,
    ): ReadmeResult = withContext(Dispatchers.IO) {
        try {
            readAuthenticated(request(url, etag = etag, accept = ACCEPT_HTML)) { response ->
                if (response.code == 304) return@readAuthenticated ReadmeResult.NotModified
                if (response.isEmptyRepo()) return@readAuthenticated ReadmeResult.NotFound
                checkHttp(response)
                val html = response.body.string()
                val resolvedPath = DATA_PATH_REGEX.find(html)?.groupValues?.getOrNull(1)
                    ?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() } ?: fallbackPath
                val resolvedBranch = ref?.takeIf { it.isNotBlank() } ?: "HEAD"
                val htmlUrl = buildGitHubBlobUrl(owner, repo, resolvedBranch, resolvedPath)
                ReadmeResult.Fetched(
                    ReadmeDocument(
                        path = resolvedPath,
                        branch = resolvedBranch,
                        html = html,
                        htmlUrl = htmlUrl,
                        etag = response.header("ETag"),
                    ),
                )
            }
        } catch (e: SourceException) {
            if (e.error == SourceError.NotFound) ReadmeResult.NotFound else throw e
        } catch (e: Exception) {
            rethrowMapped(e)
        }
    }

    /**
     * 供 WebView `shouldInterceptRequest` 在后台线程加载私有仓库 `raw.githubusercontent.com` 图片使用。
     * 仅当已配置可用 Token 且目标主机为 `raw.githubusercontent.com` 时才附带认证头。
     */
    data class RawResource(
        val mimeType: String,
        val encoding: String?,
        val statusCode: Int,
        val reasonPhrase: String,
        val stream: java.io.InputStream,
    )

    fun fetchAuthenticatedRawResource(url: String): RawResource? {
        if (!hasToken) return null
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || !parsed.host.equals("raw.githubusercontent.com", ignoreCase = true) || parsed.port != 443) {
            return null
        }
        val req = Request.Builder().url(parsed).apply { addToken() }.build()
        var response: Response? = null
        return try {
            response = client.newCall(req).execute()
            // 非 2xx（含 Token 失效 401/403）直接关闭连接并回退交由 WebView 匿名加载，避免误伤公开仓图片
            if (response.code !in 200..299) {
                response.close()
                return null
            }
            val res = response
            val contentType = res.body.contentType()
            val mime = contentType?.let { "${it.type}/${it.subtype}" }
                ?: guessMimeFromPath(parsed.encodedPath)
            val safeStream = object : java.io.FilterInputStream(res.body.byteStream()) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        res.close()
                    }
                }
            }
            RawResource(
                mimeType = mime,
                encoding = contentType?.charset()?.name(),
                statusCode = res.code,
                reasonPhrase = res.message.ifBlank { "OK" },
                stream = safeStream,
            )
        } catch (_: Exception) {
            runQuietly { response?.close() }
            null
        }
    }

    /**
     * 后台同步 release 列表使用 ETag。304 无需传输正文，已认证请求还可节省主配额。
     */
    suspend fun releasesForSync(owner: String, repo: String, etag: String? = null): SyncReleasesResult =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "releases")
                    .newBuilder()
                    .addQueryParameter("per_page", RELEASES_PER_PAGE.toString())
                    .build()
                readAuthenticated(request(url, etag)) {
                    when (it.code) {
                        304 -> SyncReleasesResult.NotModified
                        else -> {
                            checkHttp(it)
                            SyncReleasesResult.Page(
                                releases = json.decodeFromString<List<GhRelease>>(it.body.string()).map(::toReleaseRecord),
                                etag = it.header("etag"),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    /**
     * 后台同步专用：浏览分支 tip sha（per_page=1 条件请求）。
     * 「有新提交」的精确信号源：pushed_at 统计任意分支的推送（dev 推进会让它前进而
     * 浏览分支毫无动静），直接用它判定会误亮。branch = null 即默认分支。
     */
    suspend fun commitsTip(owner: String, repo: String, branch: String?, etag: String? = null): SyncCommitTipResult =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "commits")
                    .newBuilder()
                    .addQueryParameter("per_page", "1")
                    .apply { branch?.let { addQueryParameter("sha", it) } }
                    .build()
                readAuthenticated(request(url, etag)) {
                    if (branch != null && it.isMissingRef()) throw SourceException(SourceError.BranchUnavailable)
                    when (it.code) {
                        304 -> SyncCommitTipResult.NotModified
                        409 -> if (it.isEmptyRepo()) SyncCommitTipResult.Tip("", it.header("etag"))
                            else throw SourceException(SourceError.Http(409))
                        else -> {
                            checkHttp(it)
                            val tip = json.decodeFromString<List<GhCommit>>(it.body.string()).firstOrNull()
                            SyncCommitTipResult.Tip(
                                sha = tip?.sha ?: "",
                                etag = it.header("etag"),
                                // 顺手带回落快照（首页卡片时间源）；committer date 与提交行/分支行同口径
                                date = tip?.let { c -> parseInstant(c.commit.committer?.date ?: c.commit.author?.date) },
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    /** 分支 tip 提交时间（per_page=1，committer date 优先）：per-branch 补齐用 */
    suspend fun branchTipDate(owner: String, repo: String, branch: String): Instant? =
        withContext(Dispatchers.IO) {
            try {
                val url = apiUrl("repos", owner, repo, "commits")
                    .newBuilder()
                    .addQueryParameter("per_page", "1")
                    .addQueryParameter("sha", branch)
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    checkHttp(it)
                    json.decodeFromString<List<GhCommit>>(it.body.string()).firstOrNull()
                        ?.let { c -> parseInstant(c.commit.committer?.date ?: c.commit.author?.date) }
                }
            } catch (e: Exception) {
                rethrowMapped(e)
            }
        }

    /** 搜索辅助（添加页；Search API） */
    suspend fun search(
        query: String,
        sort: String? = null,
        order: String = "desc",
        perPage: Int = 20,
    ): RepoSearchPage = withContext(Dispatchers.IO) {
        try {
            val url = BASE_URL.toHttpUrl().newBuilder()
                .addPathSegment("search")
                .addPathSegment("repositories")
                .addQueryParameter("q", query.trim())
                .apply {
                    if (!sort.isNullOrBlank()) {
                        addQueryParameter("sort", sort)
                        addQueryParameter("order", order)
                    }
                }
                .addQueryParameter("per_page", perPage.coerceIn(1, 50).toString())
                .build()
            readAuthenticated(request(url, etag = null)) {
                checkHttp(it)
                val page = json.decodeFromString<GhSearch>(it.body.string())
                RepoSearchPage(
                    repositories = page.items.map { gh -> gh.toInfo(gh.owner.login, gh.name, etag = null) },
                    isComplete = !page.incomplete_results && page.items.size == page.total_count,
                )
            }
        } catch (e: Exception) {
            rethrowMapped(e)
        }
    }

    /** APK 下载：流式写文件 + 进度回调（下载保留语义由调用方管理文件生命周期） */
    suspend fun download(asset: ApkAsset, dest: File, onProgress: (Float) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            try {
                // 磁盘预检：写一半 ENOSPC 体验最差；repo / 自更新 / 商店下载共用此口
                ApkDownloader.checkDiskSpace(dest, asset.size)
                val endpoint = asset.url.toHttpUrl()
                val request = Request.Builder().url(endpoint).apply {
                    if (endpoint.isHttps && endpoint.host == "api.github.com" && endpoint.port == 443) {
                        addToken()
                        header("Accept", "application/octet-stream")
                    }
                }.build()
                val downloadContext = coroutineContext
                readAuthenticated(request, downloadClient, blocking = true) { response ->
                    checkHttp(response)
                    val body = response.body
                    val total = body.contentLength().takeIf { it > 0 } ?: asset.size
                    body.byteStream().use { input ->
                        ApkDownloader.streamToFile(
                            input = input,
                            dest = dest,
                            expectedTotal = total,
                            context = downloadContext,
                            onProgress = { progress -> progress.fraction?.let(onProgress) },
                        )
                    }
                }
                dest
            } catch (e: Exception) {
                // 磁盘满等写盘失败此前裸抛 IOException，把 UI 协程直接带崩
                rethrowMapped(e)
            }
        }

    /** Token 测试连接：200 返回用户名与额度 / 401 无效 / 403 兜底查 /rate_limit / 网络异常上抛 */
    suspend fun validateToken(token: String): TokenValidation = withContext(Dispatchers.IO) {
        val trimmed = token.trim()
        val url = BASE_URL.toHttpUrl().newBuilder().addPathSegment("user").build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $trimmed")
            .header("Accept", "application/vnd.github+json")
            .build()
        val probe = readResponse(request, client) {
            when (it.code) {
                200 -> {
                    val user = runCatching { json.decodeFromString<GhUser>(it.body.string()) }.getOrNull()
                    val rate = parseRateLimitHeader(it, authenticated = true)
                    TokenValidation.Valid(
                        username = user?.login?.takeIf { login -> login.isNotBlank() },
                        rateLimit = rate,
                    )
                }
                401 -> TokenValidation.Invalid
                403 -> null
                else -> throw SourceException(SourceError.Http(it.code))
            }
        }
        if (probe != null) return@withContext probe
        // 少数细粒度 PAT 可能禁用了 /user，但仍享有 5000/h core 额度：用免费的 /rate_limit 兜底确认
        val rate = io.candy.tick.util.runCatchingCancellable { fetchRateLimitForToken(trimmed) }.getOrNull()
        if (rate != null && rate.limit > 60) {
            TokenValidation.Valid(username = null, rateLimit = rate)
        } else {
            throw SourceException(SourceError.Http(403))
        }
    }

    /** 免费查询当前 core API 额度（官方不消耗配额）；未填或已失效时查匿名额度 */
    suspend fun fetchRateLimit(): RateLimitInfo? = withContext(Dispatchers.IO) {
        val activeToken = if (!rejected.value) tokenProvider()?.takeIf { it.isNotBlank() } else null
        io.candy.tick.util.runCatchingCancellable {
            fetchRateLimitForToken(activeToken).also { updateRateLimit(it, force = true) }
        }.getOrNull()
    }

    /** 已配置有效 Token 但本地未缓存用户名时，补拉一次当前登录用户名 */
    suspend fun fetchUsername(): String? = withContext(Dispatchers.IO) {
        val activeToken = (if (!rejected.value) tokenProvider()?.takeIf { it.isNotBlank() } else null)
            ?: return@withContext null
        val url = BASE_URL.toHttpUrl().newBuilder().addPathSegment("user").build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${activeToken.trim()}")
            .header("Accept", "application/vnd.github+json")
            .build()
        io.candy.tick.util.runCatchingCancellable {
            readResponse(request, client) {
                if (it.code == 200) {
                    json.decodeFromString<GhUser>(it.body.string()).login.takeIf { login -> login.isNotBlank() }
                } else null
            }
        }.getOrNull()
    }

    private suspend fun fetchRateLimitForToken(token: String?): RateLimitInfo {
        val url = BASE_URL.toHttpUrl().newBuilder().addPathSegment("rate_limit").build()
        val request = Request.Builder()
            .url(url)
            .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer ${token.trim()}") }
            .header("Accept", "application/vnd.github+json")
            .build()
        return readResponse(request, client) { response ->
            checkHttp(response)
            val core = json.decodeFromString<GhRateLimitResponse>(response.body.string()).resources.core
            val used = core.used ?: (core.limit - core.remaining).coerceAtLeast(0)
            RateLimitInfo(
                limit = core.limit,
                used = used,
                remaining = core.remaining,
                resetAt = core.reset?.let(Instant::ofEpochSecond),
                authenticated = !token.isNullOrBlank(),
            )
        }
    }

    /**
     * 额度状态更新：
     * - force=true（主动 /rate_limit 或新 Token 验证通过）：直接采用最新权威值；
     * - force=false（普通请求响应头顺手捕获）：仅接受与当前认证态一致的响应，且在同一重置窗口内
     *   保持已用数单调不减，防止并发同步乱序返回时 UI 数字来回跳动。
     */
    private fun updateRateLimit(incoming: RateLimitInfo, force: Boolean = false) {
        if (force) {
            _rateLimit.value = incoming
            return
        }
        if (incoming.authenticated != hasToken) return
        while (true) {
            val prev = _rateLimit.value
            val sameReset = prev?.resetAt == incoming.resetAt || (
                prev?.resetAt != null && incoming.resetAt != null &&
                    kotlin.math.abs(prev.resetAt.epochSecond - incoming.resetAt.epochSecond) <= 60L
                )
            val sameWindow = prev != null &&
                prev.authenticated == incoming.authenticated &&
                prev.limit == incoming.limit &&
                sameReset
            if (sameWindow && incoming.used < prev.used) return
            if (_rateLimit.compareAndSet(prev, incoming)) return
        }
    }

    private fun parseRateLimitHeader(response: Response, authenticated: Boolean): RateLimitInfo? {
        val resource = response.header("x-ratelimit-resource")
        if (resource != null && resource != "core") return null
        val limit = response.header("x-ratelimit-limit")?.toIntOrNull() ?: return null
        val remaining = response.header("x-ratelimit-remaining")?.toIntOrNull() ?: return null
        val used = response.header("x-ratelimit-used")?.toIntOrNull() ?: (limit - remaining).coerceAtLeast(0)
        val reset = response.header("x-ratelimit-reset")?.toLongOrNull()?.let(Instant::ofEpochSecond)
        return RateLimitInfo(
            limit = limit,
            used = used,
            remaining = remaining,
            resetAt = reset,
            authenticated = authenticated,
        )
    }

    // ---- 内部：请求 / 错误映射 ----

    /**
     * 非 HTTP 异常统一收敛为 SourceException：此前 JSON 解析失败（SerializationException）、
     * 下载写盘失败（IOException，磁盘满）等会裸抛——下拉刷新直接崩、worker 静默失败。
     * 按「拿不到有效数据」归网络类（UI 有既有文案）；写盘时空间耗尽（ENOSPC）单列——
     * 它和网络无关，提示「网络不可达」会把用户引去排查网络。
     */
    private fun rethrowMapped(e: Throwable): Nothing = when (e) {
        is kotlinx.coroutines.CancellationException -> throw e
        is SourceException -> throw e
        is InterruptedIOException -> throw SourceException(SourceError.Timeout, e)
        // Android 把写盘的 errno 拼进 IOException 的 message（"write failed: ENOSPC (No space left on device)"）
        is IOException -> if (e.message?.contains("ENOSPC") == true) {
            throw SourceException(SourceError.StorageFull, e)
        } else throw SourceException(SourceError.NetworkUnreachable, e)
        else -> throw SourceException(SourceError.NetworkUnreachable, e)
    }

    private fun request(url: HttpUrl, etag: String?, accept: String = "application/vnd.github+json"): Request {
        val builder = Request.Builder().url(url)
        etag?.let { builder.header("If-None-Match", it) }
        builder.addToken()
        builder.header("Accept", accept)
        return builder.build()
    }

    private fun Request.Builder.addToken() {
        if (!rejected.value) tokenProvider()?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
    }

    /** 在 OkHttp 调度器中读取完整响应，取消协程时同时中断排队、建连和读包。 */
    private suspend fun <T> readResponse(request: Request, client: OkHttpClient, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    val error = if (e is InterruptedIOException) SourceError.Timeout else SourceError.NetworkUnreachable
                    continuation.resumeWith(Result.failure(SourceException(error, e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!continuation.isActive) {
                        response.close()
                        return
                    }
                    try {
                        if (request.url.host == "api.github.com" &&
                            request.url.encodedPath != "/rate_limit" &&
                            response.code != 401
                        ) {
                            parseRateLimitHeader(response, authenticated = request.header("Authorization") != null)
                                ?.let { updateRateLimit(it, force = false) }
                        }
                        val result = response.use(read)
                        continuation.resumeWith(Result.success(result))
                    } catch (e: Exception) {
                        continuation.resumeWith(Result.failure(e))
                    }
                }
            })
        }

    private class RejectedToken : Exception()

    /** 在调用方 Dispatchers.IO 线程执行同步下载，避免大文件流式读盘长期占用 OkHttp Dispatcher 线程池。 */
    private suspend fun <T> readResponseBlocking(request: Request, client: OkHttpClient, read: (Response) -> T): T {
        val call = client.newCall(request)
        val handle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        return try {
            call.execute().use { response ->
                if (request.url.host == "api.github.com" &&
                    request.url.encodedPath != "/rate_limit" &&
                    response.code != 401
                ) {
                    parseRateLimitHeader(response, authenticated = request.header("Authorization") != null)
                        ?.let { updateRateLimit(it, force = false) }
                }
                read(response)
            }
        } catch (e: IOException) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val error = if (e is InterruptedIOException) SourceError.Timeout else SourceError.NetworkUnreachable
            throw SourceException(error, e)
        } finally {
            handle?.dispose()
        }
    }

    private suspend fun <T> readAuthenticated(
        request: Request,
        httpClient: OkHttpClient = client,
        blocking: Boolean = false,
        read: (Response) -> T,
    ): T {
        suspend fun execute(req: Request, block: (Response) -> T): T =
            if (blocking) readResponseBlocking(req, httpClient, block) else readResponse(req, httpClient, block)
        return try {
            execute(request) {
                if (it.code == 401 && request.header("Authorization") != null) throw RejectedToken()
                read(it)
            }
        } catch (_: RejectedToken) {
            if (request.header("Authorization") == "Bearer ${tokenProvider()}") rejected.value = true
            try {
                execute(request.newBuilder().removeHeader("Authorization").build(), read)
            } catch (e: SourceException) {
                // 401 后匿名重试仍 404：是私有仓库或 Token 已失效——归并为「Token 无效/无权」，
                // 不再让私有仓用户看到误导性的「仓库不存在」（还多烧一次配额）
                if (e.error is SourceError.NotFound) throw SourceException(SourceError.TokenRejected, e)
                throw e
            }
        }
    }

    private fun checkHttp(response: Response) {
        if (response.code == 304) return
        when {
            response.code == 404 -> throw SourceException(SourceError.NotFound)
            // 429（主/次限流通用信号）：Retry-After 秒数换恢复时间
            response.code == 429 -> throw SourceException(
                SourceError.RateLimited(
                    response.header("retry-after")?.toLongOrNull()?.let(Instant.now()::plusSeconds),
                ),
            )
            response.code == 403 && response.header("x-ratelimit-remaining") == "0" -> {
                val reset = response.header("x-ratelimit-reset")?.toLongOrNull()
                throw SourceException(
                    SourceError.RateLimited(retryAt = reset?.let(Instant::ofEpochSecond)),
                )
            }
            // 二级限流：403 带 Retry-After 但无 remaining 头——此前落「服务异常(403)」
            response.code == 403 && response.header("retry-after") != null -> throw SourceException(
                SourceError.RateLimited(
                    response.header("retry-after")?.toLongOrNull()?.let(Instant.now()::plusSeconds),
                ),
            )
            !response.isSuccessful -> throw SourceException(SourceError.Http(response.code))
        }
    }

    private fun Response.isEmptyRepo(): Boolean =
        code == 409 && peekBody(1024).string().contains("Git Repository is empty", ignoreCase = true)

    private fun Response.isMissingRef(): Boolean =
        code == 422 && peekBody(4096).string().contains("No commit found for SHA", ignoreCase = true)

    private fun apiUrl(vararg segments: String): HttpUrl =
        BASE_URL.toHttpUrl().newBuilder().apply { segments.forEach(::addPathSegment) }.build()

    /** GhRelease → ReleaseRecord（releases / releasesForSync 共用） */
    private fun toReleaseRecord(r: GhRelease): ReleaseRecord {
        val validAssets = r.assets.filter { a -> a.name.isNotBlank() && a.name == File(a.name).name }
        val (packageAssets, remainingAssets) = validAssets.partition { a -> ApkPicker.isPackageAsset(a.name) }
        val useApiAssetUrl = !tokenProvider().isNullOrBlank() && !rejected.value
        return ReleaseRecord(
            tagName = r.tag_name,
            name = r.name,
            publishedAt = parseInstant(r.published_at),
            body = r.body ?: "",
            prerelease = r.prerelease,
            draft = r.draft,
            // 只收 Android 安装包格式：.apk（标准）/ .apks（split）/ .xapk / .apkm
            // 桌面资产（AppImage/msi/zip）不混入 apkAssets，单列于 otherAssets 供次级展示
            apkAssets = packageAssets.map { a ->
                ApkAsset(
                    name = a.name,
                    url = if (useApiAssetUrl) a.url ?: a.browser_download_url else a.browser_download_url,
                    size = a.size,
                )
            },
            otherAssets = remainingAssets
                .filter { a -> a.browser_download_url.isNotBlank() }
                .map { a ->
                    ApkAsset(
                        name = a.name,
                        url = a.browser_download_url,
                        size = a.size,
                    )
                },
        )
    }

    private fun buildGitHubBlobUrl(owner: String, repo: String, branch: String, path: String): String =
        "https://github.com".toHttpUrl().newBuilder()
            .addPathSegment(owner)
            .addPathSegment(repo)
            .addPathSegment("blob")
            .apply {
                branch.split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment)
                path.split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment)
            }
            .build()
            .toString()

    private fun guessMimeFromPath(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "ico" -> "image/x-icon"
        else -> "application/octet-stream"
    }

    companion object {
        private const val BASE_URL = "https://api.github.com"
        private const val ACCEPT_HTML = "application/vnd.github.html+json"
        private const val TIMEOUT_S = 15L
        private val DATA_PATH_REGEX = Regex("""data-path="([^"]+)"""")

        /** 从已发布列表里按版本号选出最新一条；不可比时保留列表先序（GitHub 按创建时间倒序）。 */
        internal fun pickLatestRelease(releases: List<ReleaseRecord>): ReleaseRecord? {
            if (releases.isEmpty()) return null
            return releases.reduce { best, candidate ->
                val cmp = io.candy.tick.util.VersionCompare.compare(candidate.tagName, best.tagName)
                if (cmp != null && cmp > 0) candidate else best
            }
        }
    }
}

// ---- GitHub DTO（仅本文件可见；容错解析，字段缺失不崩）。只声明用得到的字段 ----

@Serializable
private data class GhRepo(
    val id: Long = 0,
    val name: String = "",
    val description: String? = null,
    val archived: Boolean = false,
    val pushed_at: String? = null,
    val default_branch: String? = null,
    val stargazers_count: Int = 0,
    val owner: GhOwner = GhOwner(),
    val forks_count: Int = 0,
    val open_issues_count: Int = 0,
    val license: GhLicense? = null,
    val html_url: String = "",
) {
    fun toInfo(owner: String, repo: String, etag: String?) = RepoInfo(
        githubId = id,
        owner = owner,
        repo = repo,
        stars = stargazers_count,
        pushedAt = parseInstant(pushed_at),
        archived = archived,
        description = description,
        etag = etag,
        defaultBranch = default_branch,
        forks = forks_count,
        openIssues = open_issues_count,
        license = license?.spdx_id,
        ownerAvatar = this.owner.avatar_url,
        htmlUrl = html_url,
    )
}

@Serializable
private data class GhOwner(val login: String = "", val avatar_url: String? = null)

@Serializable
private data class GhLicense(val spdx_id: String? = null)

@Serializable
private data class GhCommit(
    val sha: String = "",
    val commit: GhCommitDetail = GhCommitDetail(),
)

@Serializable
private data class GhCommitDetail(
    val message: String = "",
    val author: GhPerson? = null,
    val committer: GhPerson? = null,
)

@Serializable
private data class GhBranch(val name: String = "")

@Serializable
private data class GhPerson(val name: String? = null, val date: String? = null)

@Serializable
private data class GhRelease(
    val body: String? = null,
    val tag_name: String = "",
    val name: String? = null,
    val published_at: String? = null,
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

@Serializable
private data class GhAsset(
    val name: String = "",
    val url: String? = null,
    val browser_download_url: String = "",
    val size: Long = 0,
)

@Serializable
private data class GhSearch(
    val total_count: Int = 0,
    val incomplete_results: Boolean = true,
    val items: List<GhRepo> = emptyList(),
)

@Serializable
private data class GhUser(val login: String = "")

@Serializable
private data class GhRateLimitResponse(val resources: GhRateLimitResources = GhRateLimitResources())

@Serializable
private data class GhRateLimitResources(val core: GhRateLimitBucket = GhRateLimitBucket())

@Serializable
private data class GhRateLimitBucket(
    val limit: Int = 60,
    val remaining: Int = 0,
    val used: Int? = null,
    val reset: Long? = null,
)
