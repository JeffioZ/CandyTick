package io.candy.tick.data

import io.candy.tick.data.model.parseInstant
import kotlinx.serialization.Serializable

// GitHub API DTO（容错解析，字段缺失不崩；只声明业务需要的字段）

@Serializable
internal data class GhRepo(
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
internal data class GhOwner(val login: String = "", val avatar_url: String? = null)

@Serializable
internal data class GhLicense(val spdx_id: String? = null)

@Serializable
internal data class GhCommit(
    val sha: String = "",
    val commit: GhCommitDetail = GhCommitDetail(),
)

@Serializable
internal data class GhCommitDetail(
    val message: String = "",
    val author: GhPerson? = null,
    val committer: GhPerson? = null,
)

@Serializable
internal data class GhBranch(val name: String = "")

@Serializable
internal data class GhPerson(val name: String? = null, val date: String? = null)

@Serializable
internal data class GhRelease(
    val body: String? = null,
    val tag_name: String = "",
    val name: String? = null,
    val published_at: String? = null,
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

@Serializable
internal data class GhAsset(
    val name: String = "",
    val url: String? = null,
    val browser_download_url: String = "",
    val size: Long = 0,
    val updated_at: String? = null,
)

@Serializable
internal data class GhSearch(
    val total_count: Int = 0,
    val incomplete_results: Boolean = true,
    val items: List<GhRepo> = emptyList(),
)

@Serializable
internal data class GhCompare(val status: String = "")

@Serializable
internal data class GhUser(val login: String = "")

@Serializable
internal data class GhContentFile(
    val path: String = "",
    val content: String? = null,
    val encoding: String? = null,
    val html_url: String? = null,
)

@Serializable
internal data class GhRateLimitResponse(val resources: GhRateLimitResources = GhRateLimitResources())

@Serializable
internal data class GhRateLimitResources(val core: GhRateLimitBucket = GhRateLimitBucket())

@Serializable
internal data class GhRateLimitBucket(
    val limit: Int = 60,
    val remaining: Int = 0,
    val used: Int? = null,
    val reset: Long? = null,
)

@Serializable
internal data class GhErrorMessage(val message: String? = null)
