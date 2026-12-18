package io.candy.tick.data

import io.candy.tick.util.runQuietly
import io.candy.tick.data.download.ApkDownloader
import io.candy.tick.data.model.ApkAsset
import io.candy.tick.data.model.CommitRecord
import io.candy.tick.data.model.ReleaseRecord
import io.candy.tick.data.model.parseInstant
import io.candy.tick.util.ApkPicker
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.StringReader
import java.net.URLDecoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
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
    private val accelEngine: io.candy.tick.data.accel.GitHubAccelerationEngine? = null,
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
    private val noRedirectClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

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

    /**
     * 比较同仓库两个 commit 的先后关系（headSha 相对 baseSha）。
     * 匿名额度余量过低（<= 5）时跳过，避免把最后几次额度耗在辅助比对上。
     */
    suspend fun compareCommits(owner: String, repo: String, baseSha: String, headSha: String): CommitCompareResult =
        withContext(Dispatchers.IO) {
            if (!hasToken && rateLimit.value?.remaining?.let { it <= 5 } == true) {
                return@withContext CommitCompareResult.Failed
            }
            try {
                val url = apiUrl("repos", owner, repo, "compare", "$baseSha...$headSha")
                    .newBuilder()
                    .addQueryParameter("per_page", "1")
                    .build()
                readAuthenticated(request(url, etag = null)) {
                    if (it.code == 404 || it.code == 422) return@readAuthenticated CommitCompareResult.Incomparable
                    checkHttp(it)
                    when (json.decodeFromString<GhCompare>(it.body.string()).status) {
                        "ahead" -> CommitCompareResult.Ordered(1)
                        "behind" -> CommitCompareResult.Ordered(-1)
                        "identical" -> CommitCompareResult.Ordered(0)
                        else -> CommitCompareResult.Incomparable
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                CommitCompareResult.Failed
            }
        }

    sealed interface SelfReleasesResult {
        data object NotModified : SelfReleasesResult
        data class Page(val releases: List<ReleaseRecord>, val etag: String?) : SelfReleasesResult
    }

    /**
     * 自身更新与本机更新日志共用接口：单次拉取近期发布列表（过滤草稿与空 tag）并支持 ETag 条件请求。
     * 304 响应不传输正文，由调用方复用已缓存的原始列表按 includePrerelease 重新筛选，避免正式版/测试版口径污染。
     */
    suspend fun selfReleases(
        owner: String,
        repo: String,
        etag: String? = null,
    ): SelfReleasesResult = withContext(Dispatchers.IO) {
        try {
            val url = apiUrl("repos", owner, repo, "releases")
                .newBuilder()
                .addQueryParameter("per_page", "10")
                .addQueryParameter("page", "1")
                .build()
            readAuthenticated(request(url, etag = etag)) {
                when (it.code) {
                    304 -> SelfReleasesResult.NotModified
                    404 -> SelfReleasesResult.Page(emptyList(), it.header("etag"))
                    else -> {
                        checkHttp(it)
                        val published = json.decodeFromString<List<GhRelease>>(it.body.string())
                            .filter { r -> !r.draft && r.tag_name.isNotBlank() }
                            .map(::toReleaseRecord)
                        SelfReleasesResult.Page(published, it.header("etag"))
                    }
                }
            }
        } catch (e: Exception) {
            rethrowMapped(e)
        }
    }

    /**
     * 自身更新限流兜底（零 Token）：当 api.github.com 返回 403/429 时，匿名拉取公开 releases.atom，
     * 不消耗 API 配额且不附带 Authorization 头；仅查正式版且 Atom 前 10 条全为预发布版时，
     * 再补一次不跟随重定向的 HEAD /releases/latest 获取最新正式版 tag。
     * 依赖 .github/workflows/release.yml 固定产物命名 candytick-<tag>.apk 与含 '-' 即预发布版约定。
     */
    suspend fun selfReleasesFromAtom(
        owner: String,
        repo: String,
        includePrerelease: Boolean,
    ): List<ReleaseRecord> = withContext(Dispatchers.IO) {
        try {
            val atomUrl = "https://github.com".toHttpUrl().newBuilder()
                .addPathSegment(owner)
                .addPathSegment(repo)
                .addPathSegment("releases.atom")
                .build()
            val req = Request.Builder()
                .url(atomUrl)
                .header("Accept", "application/atom+xml, application/xml;q=0.9, */*;q=0.8")
                .build()
            val releases = readResponse(req, client) {
                checkHttp(it)
                val xml = readLimitedUtf8(it.body, ATOM_MAX_BYTES)
                parseSelfReleasesAtom(xml, owner, repo)
            }
            if (!includePrerelease && releases.none { !it.prerelease }) {
                val latestStable = latestStableTagViaWeb(owner, repo)
                if (latestStable != null) {
                    return@withContext releases + buildSelfFallbackRelease(
                        owner = owner,
                        repo = repo,
                        tag = latestStable,
                        publishedAt = null,
                        body = "",
                        prerelease = false,
                    )
                }
            }
            releases
        } catch (e: Exception) {
            rethrowMapped(e)
        }
    }

    private suspend fun latestStableTagViaWeb(owner: String, repo: String): String? {
        val latestUrl = "https://github.com".toHttpUrl().newBuilder()
            .addPathSegment(owner)
            .addPathSegment(repo)
            .addPathSegment("releases")
            .addPathSegment("latest")
            .build()
        val req = Request.Builder().url(latestUrl).head().build()
        return readResponse(req, noRedirectClient) { response ->
            when (response.code) {
                in 300..399 -> extractTagFromReleaseLocation(response.header("Location"))
                404 -> null
                else -> {
                    checkHttp(response)
                    null
                }
            }
        }
    }

    /**
     * 拉取仓库默认 README（原始 Markdown 文本 + 真实路径）。
     * 304 复用缓存；404 或空仓库返回 [ReadmeResult.NotFound]（私有仓 Token 失效仍正常抛 TokenRejected）。
     */
    suspend fun readme(
        owner: String,
        repo: String,
        ref: String? = null,
        etag: String? = null,
    ): ReadmeResult = fetchMarkdownDocument(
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
     * 拉取同仓库指定 Markdown 文件的原始内容（用于多语言 README 等页内切换）。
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
        return fetchMarkdownDocument(
            url = url,
            owner = owner,
            repo = repo,
            ref = ref,
            fallbackPath = segments.joinToString("/"),
            etag = etag,
        )
    }

    private suspend fun fetchMarkdownDocument(
        url: HttpUrl,
        owner: String,
        repo: String,
        ref: String?,
        fallbackPath: String,
        etag: String?,
    ): ReadmeResult = withContext(Dispatchers.IO) {
        try {
            val first = readAuthenticated(request(url, etag = etag)) { response ->
                if (response.code == 304) return@readAuthenticated null
                if (response.isEmptyRepo()) return@readAuthenticated Pair<GhContentFile?, String?>(null, null)
                checkHttp(response)
                val dto = json.decodeFromString<GhContentFile>(response.body.string())
                Pair<GhContentFile?, String?>(dto, response.header("ETag"))
            } ?: return@withContext ReadmeResult.NotModified

            val (dto, responseEtag) = first
            if (dto == null) return@withContext ReadmeResult.NotFound

            val resolvedPath = dto.path.trim().trimStart('/').takeIf { it.isNotEmpty() } ?: fallbackPath
            val resolvedBranch = ref?.takeIf { it.isNotBlank() } ?: "HEAD"
            val htmlUrl = dto.html_url?.takeIf { it.isNotBlank() }
                ?: buildGitHubBlobUrl(owner, repo, resolvedBranch, resolvedPath)

            val markdown = when {
                !dto.content.isNullOrEmpty() && dto.encoding.equals("base64", ignoreCase = true) ->
                    String(java.util.Base64.getMimeDecoder().decode(dto.content), Charsets.UTF_8)
                !dto.content.isNullOrEmpty() -> dto.content
                else -> readAuthenticated(request(url, etag = null, accept = ACCEPT_RAW)) { rawResp ->
                    checkHttp(rawResp)
                    rawResp.body.string()
                }
            }

            ReadmeResult.Fetched(
                ReadmeDocument(
                    path = resolvedPath,
                    branch = resolvedBranch,
                    markdown = markdown,
                    htmlUrl = htmlUrl,
                    etag = responseEtag,
                ),
            )
        } catch (e: SourceException) {
            if (e.error == SourceError.NotFound) ReadmeResult.NotFound else throw e
        } catch (e: Exception) {
            rethrowMapped(e)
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

    /** APK 下载：流式写文件 + 进度回调（仅在 GitHub 加速开启时通过 onChannel 报告通道状态） */
    suspend fun download(
        asset: ApkAsset,
        dest: File,
        onChannel: (host: String?, visible: Boolean) -> Unit = { _, _ -> },
        onProgress: (io.candy.tick.data.download.DownloadProgress) -> Unit = {},
    ): File =
        withContext(Dispatchers.IO) {
            try {
                // 磁盘预检：写一半 ENOSPC 体验最差；repo / 自更新 / 商店下载共用此口
                ApkDownloader.checkDiskSpace(dest, asset.size)
                val endpoint = asset.url.toHttpUrl()
                val isApiEndpoint = endpoint.isHttps && endpoint.host == "api.github.com" && endpoint.port == 443
                val downloadContext = coroutineContext

                val engine = accelEngine
                val accelEnabled = engine?.currentPrefs()?.enabled == true
                // 已配置 Token 时 asset.url 会指向 api.github.com（兼容私有仓）；
                // 公开仓安装包优先使用无凭据的 browserUrl 走加速节点，绝不携带 Authorization；
                // 若为私有仓（节点返回 404）或节点均失败，再按原 endpoint（带 Token 直连）回退。
                val accelTargetStr = asset.browserUrl?.takeIf { it.isNotBlank() } ?: asset.url
                val accelTargetEndpoint = accelTargetStr.toHttpUrlOrNull()
                if (engine != null && accelEnabled && accelTargetEndpoint != null &&
                    io.candy.tick.data.accel.GitHubAccelerationEngine.isAcceleratableUrl(accelTargetEndpoint, hasAuthHeader = false)
                ) {
                    val prefs = engine.currentPrefs()
                    engine.ensureReadyForDownload()
                    val candidates = engine.candidateNodesForRequest(prefs)
                    var lastError: Exception? = null
                    for (node in candidates) {
                        val accelUrl = io.candy.tick.data.accel.GitHubAccelerationEngine
                            .buildAcceleratedUrl(node.url, accelTargetStr)
                            .toHttpUrlOrNull() ?: continue
                        onChannel(node.host, true)
                        val accelReq = Request.Builder().url(accelUrl).build()
                        try {
                            readResponseBlocking(accelReq, downloadClient) { response ->
                                val isHtml = response.header("Content-Type")
                                    ?.startsWith("text/html", ignoreCase = true) == true
                                if (isHtml) {
                                    engine.reportNodeFailure(node.id, blockedHtml = true)
                                    throw IOException("Blocked HTML response from acceleration node")
                                }
                                checkHttp(response)
                                val body = response.body
                                val total = body.contentLength().takeIf { it > 0 } ?: asset.size
                                body.byteStream().use { input ->
                                    ApkDownloader.streamToFile(
                                        input = input,
                                        dest = dest,
                                        expectedTotal = total,
                                        context = downloadContext,
                                        onProgress = onProgress,
                                    )
                                }
                            }
                            engine.reportNodeSuccess(node.id)
                            return@withContext dest
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            dest.delete()
                            val mapped = (e as? SourceException)?.error
                            if (mapped == SourceError.StorageFull) throw e
                            // 已配置 Token 且代理返回 404：极可能是私有仓，不标记节点故障，直接跳出回退带 Token 直连
                            if (isApiEndpoint && mapped == SourceError.NotFound) {
                                lastError = e
                                break
                            }
                            val isBlocked = e.message?.contains("Blocked HTML") == true
                            // 匿名遇到 404 可能是远端资产已删除，不把健康节点打入 10 分钟冷却
                            if (!isBlocked && mapped != SourceError.NotFound) {
                                engine.reportNodeFailure(node.id, blockedHtml = false)
                            }
                            DiagnosticLog.record(
                                category = "accel",
                                message = "download node ${node.host} failed (${if (isBlocked) "blocked_html" else mapped?.toString() ?: e.javaClass.simpleName})",
                            )
                            onProgress(
                                io.candy.tick.data.download.DownloadProgress(
                                    bytesRead = 0L,
                                    totalBytes = asset.size.coerceAtLeast(0L),
                                    fraction = if (asset.size > 0L) 0f else null,
                                ),
                            )
                            lastError = e
                        }
                    }
                    if (candidates.isNotEmpty() && !prefs.fallbackToDirect && !(isApiEndpoint && (lastError as? SourceException)?.error == SourceError.NotFound)) {
                        throw lastError ?: SourceException(SourceError.NetworkUnreachable)
                    }
                    if (candidates.isNotEmpty()) {
                        DiagnosticLog.record("accel", "all ${candidates.size} nodes failed, falling back to GitHub direct")
                    }
                }

                onChannel(null, accelEnabled)
                val request = Request.Builder().url(endpoint).apply {
                    if (isApiEndpoint) {
                        addToken()
                        header("Accept", "application/octet-stream")
                    }
                }.build()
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
                            onProgress = onProgress,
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
            if (prev != null &&
                prev.authenticated == incoming.authenticated &&
                prev.resetAt != null &&
                incoming.resetAt != null &&
                incoming.resetAt.epochSecond < prev.resetAt.epochSecond - 60L
            ) {
                return
            }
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
    private class ScopedTokenRejected : Exception()

    /** 细粒度 PAT 对特定仓库无权访问时 GitHub 返回非限流 403；与配额耗尽严格区分。 */
    private fun Response.isTokenPermissionRejected(): Boolean {
        if (code != 403) return false
        if (header("x-ratelimit-remaining") == "0" || header("retry-after") != null) return false
        val raw = runCatching { peekBody(4096).string() }.getOrNull().orEmpty()
        val message = runCatching { json.decodeFromString<GhErrorMessage>(raw).message }.getOrNull().orEmpty()
        if (message.isBlank()) return false
        return message.contains("access token", ignoreCase = true) ||
            message.contains("bad credentials", ignoreCase = true) ||
            message.contains("resource not accessible", ignoreCase = true)
    }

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
            rethrowMapped(e)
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
        suspend fun retryAnonymous(): T = try {
            execute(request.newBuilder().removeHeader("Authorization").build(), read)
        } catch (e: SourceException) {
            // 401/令牌拒访 403 后匿名重试仍 404：是私有仓库或 Token 已失效——归并为「Token 无效/无权」，
            // 不再让私有仓用户看到误导性的「仓库不存在」（还多烧一次配额）
            if (e.error is SourceError.NotFound) throw SourceException(SourceError.TokenRejected, e)
            throw e
        }
        return try {
            execute(request) {
                if (it.code == 401 && request.header("Authorization") != null) throw RejectedToken()
                if (it.code == 403 && request.header("Authorization") != null && it.isTokenPermissionRejected()) {
                    throw ScopedTokenRejected()
                }
                read(it)
            }
        } catch (_: RejectedToken) {
            if (request.header("Authorization") == "Bearer ${tokenProvider()}") rejected.value = true
            retryAnonymous()
        } catch (_: ScopedTokenRejected) {
            // 细粒度 PAT 仅对该仓库无权：不把全局 Token 标为失效，仅本次匿名重试公开仓
            retryAnonymous()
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
                    updatedAt = parseInstant(a.updated_at),
                    browserUrl = a.browser_download_url.takeIf { it.isNotBlank() },
                )
            },
            otherAssets = remainingAssets
                .filter { a -> a.browser_download_url.isNotBlank() }
                .map { a ->
                    ApkAsset(
                        name = a.name,
                        url = a.browser_download_url,
                        size = a.size,
                        updatedAt = parseInstant(a.updated_at),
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

    companion object {
        private const val BASE_URL = "https://api.github.com"
        private const val ACCEPT_RAW = "application/vnd.github.raw+json"
        private const val TIMEOUT_S = 15L
        private const val ATOM_MAX_BYTES = 256 * 1024
        private val HEADING_REGEX = Regex("""<h([1-6])[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val LIST_ITEM_REGEX = Regex("""<li[^>]*>(.*?)</li>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val LINK_REGEX = Regex("""<a\s+[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val CODE_REGEX = Regex("""<code[^>]*>(.*?)</code>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val STRONG_REGEX = Regex("""<(?:strong|b)(?:\s[^>]*)?>(.*?)</(?:strong|b)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val EM_REGEX = Regex("""<(?:em|i)(?:\s[^>]*)?>(.*?)</(?:em|i)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        private val BLOCK_END_REGEX = Regex("""</(?:p|ul|ol|div|blockquote)>""", RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_BLANK_LINE_REGEX = Regex("""\n{3,}""")

        private fun readLimitedUtf8(body: okhttp3.ResponseBody, maxBytes: Int): String {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) throw IOException("Atom feed exceeds $maxBytes bytes")
                    out.write(buf, 0, read)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        }

        internal fun parseSelfReleasesAtom(xml: String, owner: String, repo: String): List<ReleaseRecord> {
            val cleaned = xml.removePrefix("\uFEFF").trimStart()
            val factory = DocumentBuilderFactory.newInstance().apply {
                isExpandEntityReferences = false
                runQuietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runQuietly { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runQuietly { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(cleaned)))
            val entries = doc.getElementsByTagName("entry")
            val result = ArrayList<ReleaseRecord>(entries.length)
            for (i in 0 until entries.length) {
                val entry = entries.item(i) as? Element ?: continue
                var tagFromLink: String? = null
                var tagFromId: String? = null
                var updated: Instant? = null
                var contentHtml = ""
                val children = entry.childNodes
                for (j in 0 until children.length) {
                    val child = children.item(j) as? Element ?: continue
                    when (child.tagName) {
                        "link" -> {
                            val rel = child.getAttribute("rel")
                            if (tagFromLink == null && (rel.isEmpty() || rel == "alternate")) {
                                tagFromLink = extractTagFromReleaseLocation(child.getAttribute("href"))
                            }
                        }
                        "id" -> {
                            val raw = child.textContent?.trim().orEmpty()
                            if (raw.contains('/')) {
                                tagFromId = raw.substringAfterLast('/').takeIf { it.isNotBlank() }
                            }
                        }
                        "updated" -> updated = parseInstant(child.textContent?.trim())
                        "content" -> contentHtml = child.textContent.orEmpty()
                    }
                }
                val tag = (tagFromLink ?: tagFromId)?.trim().orEmpty()
                if (tag.isEmpty() || tag.contains('/')) continue
                result += buildSelfFallbackRelease(
                    owner = owner,
                    repo = repo,
                    tag = tag,
                    publishedAt = updated,
                    body = atomHtmlToMarkdown(contentHtml),
                    prerelease = tag.contains('-'),
                )
            }
            return result
        }

        internal fun extractTagFromReleaseLocation(location: String?): String? {
            if (location.isNullOrBlank()) return null
            val path = location.substringBefore('#').substringBefore('?')
            val marker = "/releases/tag/"
            val idx = path.indexOf(marker)
            if (idx < 0) return null
            val rawTag = path.substring(idx + marker.length).trimEnd('/')
            if (rawTag.isEmpty() || rawTag.contains('/')) return null
            return runCatching { URLDecoder.decode(rawTag.replace("+", "%2B"), Charsets.UTF_8.name()) }
                .getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.contains('/') }
        }

        internal fun atomHtmlToMarkdown(html: String): String {
            if (html.isBlank()) return ""
            var text = html.replace("\r\n", "\n").replace('\r', '\n')
            text = HEADING_REGEX.replace(text) { m ->
                val level = m.groupValues[1].toInt().coerceIn(1, 6)
                val inner = HTML_TAG_REGEX.replace(m.groupValues[2], "").trim()
                "\n\n${"#".repeat(level)} $inner\n\n"
            }
            text = LIST_ITEM_REGEX.replace(text) { m ->
                "\n- ${m.groupValues[1].trim()}"
            }
            text = LINK_REGEX.replace(text) { m ->
                val href = m.groupValues[1].trim()
                val label = HTML_TAG_REGEX.replace(m.groupValues[2], "").trim().ifEmpty { href }
                "[$label]($href)"
            }
            text = CODE_REGEX.replace(text) { m -> "`${m.groupValues[1]}`" }
            text = STRONG_REGEX.replace(text) { m -> "**${m.groupValues[1]}**" }
            text = EM_REGEX.replace(text) { m -> "*${m.groupValues[1]}*" }
            text = BR_REGEX.replace(text, "\n")
            text = BLOCK_END_REGEX.replace(text, "\n\n")
            text = HTML_TAG_REGEX.replace(text, "")
            text = text
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
            return text.lines()
                .joinToString("\n") { it.trimEnd() }
                .replace(MULTI_BLANK_LINE_REGEX, "\n\n")
                .trim()
        }

        internal fun buildSelfFallbackRelease(
            owner: String,
            repo: String,
            tag: String,
            publishedAt: Instant?,
            body: String,
            prerelease: Boolean,
        ): ReleaseRecord {
            val apkName = "candytick-$tag.apk"
            val apkUrl = "https://github.com".toHttpUrl().newBuilder()
                .addPathSegment(owner)
                .addPathSegment(repo)
                .addPathSegment("releases")
                .addPathSegment("download")
                .addPathSegment(tag)
                .addPathSegment(apkName)
                .build()
                .toString()
            return ReleaseRecord(
                tagName = tag,
                name = null,
                publishedAt = publishedAt,
                body = body,
                prerelease = prerelease,
                draft = false,
                apkAssets = listOf(ApkAsset(name = apkName, url = apkUrl, size = 0L)),
            )
        }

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
    val updated_at: String? = null,
)

@Serializable
private data class GhSearch(
    val total_count: Int = 0,
    val incomplete_results: Boolean = true,
    val items: List<GhRepo> = emptyList(),
)

@Serializable
private data class GhCompare(val status: String = "")

@Serializable
private data class GhUser(val login: String = "")

@Serializable
private data class GhContentFile(
    val path: String = "",
    val content: String? = null,
    val encoding: String? = null,
    val html_url: String? = null,
)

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

@Serializable
private data class GhErrorMessage(val message: String? = null)
