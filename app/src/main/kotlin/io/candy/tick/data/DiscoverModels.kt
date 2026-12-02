package io.candy.tick.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 添加页空态榜单分类：基于动态时间窗构造 Search Query，避免老牌开发库永久霸榜。 */
enum class DiscoverCategory {
    ANDROID,
    TRENDING,
    RISING,
    ;

    fun buildQuery(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): String = when (this) {
        ANDROID -> "topic:android-app pushed:>=${today.minusDays(90)} stars:>50"
        TRENDING -> "created:>=${today.minusDays(14)} stars:>100"
        RISING -> "created:>=${today.minusDays(60)} stars:>300"
    }

    val sort: String get() = "stars"
    val order: String get() = "desc"
}

data class DiscoverResult(
    val repositories: List<RepoInfo>,
    val isStale: Boolean = false,
)

@Serializable
internal data class CachedDiscoverEntry(
    val fetchedAtEpochMs: Long,
    val items: List<CachedDiscoverRepo>,
)

@Serializable
internal data class CachedDiscoverRepo(
    val githubId: Long,
    val owner: String,
    val repo: String,
    val stars: Int,
    val pushedAtEpochMs: Long? = null,
    val archived: Boolean = false,
    val description: String? = null,
    val defaultBranch: String? = null,
    val forks: Int = 0,
    val openIssues: Int = 0,
    val license: String? = null,
    val ownerAvatar: String? = null,
    val htmlUrl: String = "",
)

internal object DiscoverCacheCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(fetchedAtEpochMs: Long, repositories: List<RepoInfo>): String {
        val entry = CachedDiscoverEntry(
            fetchedAtEpochMs = fetchedAtEpochMs,
            items = repositories.map { it.toCached() },
        )
        return json.encodeToString(entry)
    }

    fun decode(raw: String): Pair<Long, List<RepoInfo>>? = runCatching {
        val entry = json.decodeFromString<CachedDiscoverEntry>(raw)
        entry.fetchedAtEpochMs to entry.items.map { it.toRepoInfo() }
    }.getOrNull()

    private fun RepoInfo.toCached() = CachedDiscoverRepo(
        githubId = githubId,
        owner = owner,
        repo = repo,
        stars = stars,
        pushedAtEpochMs = pushedAt?.toEpochMilli(),
        archived = archived,
        description = description,
        defaultBranch = defaultBranch,
        forks = forks,
        openIssues = openIssues,
        license = license,
        ownerAvatar = ownerAvatar,
        htmlUrl = htmlUrl,
    )

    private fun CachedDiscoverRepo.toRepoInfo() = RepoInfo(
        githubId = githubId,
        owner = owner,
        repo = repo,
        stars = stars,
        pushedAt = pushedAtEpochMs?.let(Instant::ofEpochMilli),
        archived = archived,
        description = description,
        etag = null,
        defaultBranch = defaultBranch,
        forks = forks,
        openIssues = openIssues,
        license = license,
        ownerAvatar = ownerAvatar,
        htmlUrl = htmlUrl,
    )
}
