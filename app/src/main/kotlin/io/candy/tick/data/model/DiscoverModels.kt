package io.candy.tick.data.model

import io.candy.tick.data.RepoInfo
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 判定仓库在指定天数内是否仍在维护（与 RepoStatus 一致：未归档且最近推送在 365 天内）。 */
fun RepoInfo.isMaintainedWithin(days: Long = 365L, now: Instant = Instant.now()): Boolean {
    if (archived) return false
    val pushed = pushedAt ?: return false
    return Duration.between(pushed, now).toDays() <= days
}

/** 添加页空态榜单分类：Android 高星应用 / 近半年新应用 / 全站近两周热榜（互不撞车）。 */
enum class DiscoverCategory {
    ANDROID,
    NEW_APPS,
    TRENDING,
    ;

    fun buildQuery(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): String = when (this) {
        ANDROID -> "topic:android-app archived:false pushed:>=${today.minusDays(90)} stars:>100"
        NEW_APPS -> "topic:android-app archived:false created:>=${today.minusDays(180)} stars:30..5000"
        TRENDING -> "archived:false created:>=${today.minusDays(14)} stars:>100"
    }

    /** 独立随机推荐池：1 年内仍在维护、未归档，避开头部老面孔以提升多样性。 */
    fun buildRandomPoolQuery(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): String = when (this) {
        ANDROID -> "topic:android-app archived:false pushed:>=${today.minusDays(365)} stars:50..5000"
        NEW_APPS -> "topic:android-app archived:false pushed:>=${today.minusDays(365)} created:>=${today.minusDays(365)} stars:20..1000"
        TRENDING -> "archived:false pushed:>=${today.minusDays(365)} stars:100..5000"
    }

    val sort: String get() = "stars"
    val order: String get() = "desc"
    val randomSort: String get() = "updated"
    val randomOrder: String get() = "desc"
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
