package io.candy.tick.core.common.model

import kotlinx.serialization.Serializable

/**
 * 平台无关的仓库全局唯一标识（面向未来多代码托管源扩展：GitHub / GitLab / Gitea / Codeberg）。
 * 编码格式："<providerId>:<remoteId>"，例如 "github:123456"。
 */
@Serializable
data class RepoUid(
    val providerId: String,
    val remoteId: String,
) {
    val serialized: String get() = "$providerId:$remoteId"

    companion object {
        const val PROVIDER_GITHUB: String = "github"

        fun github(id: Long): RepoUid = RepoUid(PROVIDER_GITHUB, id.toString())

        fun parse(raw: String): RepoUid? {
            val idx = raw.indexOf(':')
            if (idx <= 0 || idx >= raw.lastIndex) return null
            return RepoUid(raw.substring(0, idx), raw.substring(idx + 1))
        }
    }
}
