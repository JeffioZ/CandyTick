package io.candy.tick.data

/** GitHub 实现：纯委托，OkHttp 细节收敛在 GitHubApi.kt */
class GitHubProvider(private val api: GitHubApi) : SourceProvider {
    override suspend fun repoInfo(owner: String, repo: String, etag: String?) =
        api.repoInfo(owner, repo, etag)

    override suspend fun commits(owner: String, repo: String, page: Int, sha: String?) =
        api.commits(owner, repo, page, sha)

    override suspend fun releases(owner: String, repo: String, page: Int, perPage: Int) =
        api.releases(owner, repo, page, perPage)

    override suspend fun releaseByTag(owner: String, repo: String, tag: String) =
        api.releaseByTag(owner, repo, tag)

    override suspend fun releasesForSync(owner: String, repo: String, etag: String?) =
        api.releasesForSync(owner, repo, etag)

    override suspend fun commitTipForSync(owner: String, repo: String, branch: String?, etag: String?) =
        api.commitsTip(owner, repo, branch, etag)

    override suspend fun branches(owner: String, repo: String, page: Int) = api.branches(owner, repo, page)

    override suspend fun branchTipDate(owner: String, repo: String, branch: String) =
        api.branchTipDate(owner, repo, branch)

    override suspend fun search(query: String, sort: String?, order: String, perPage: Int) =
        api.search(query, sort, order, perPage)

    override suspend fun readme(owner: String, repo: String, ref: String?, etag: String?) =
        api.readme(owner, repo, ref, etag)

    override suspend fun markdownFile(owner: String, repo: String, path: String, ref: String?, etag: String?) =
        api.markdownFile(owner, repo, path, ref, etag)

    override suspend fun compareCommits(owner: String, repo: String, baseSha: String, headSha: String) =
        api.compareCommits(owner, repo, baseSha, headSha)
}
