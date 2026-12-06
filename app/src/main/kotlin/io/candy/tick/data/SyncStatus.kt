package io.candy.tick.data

import io.candy.tick.data.model.RepoSnapshot
import io.candy.tick.data.model.ApkPublication
import java.time.Instant

data class RepoReleaseCheck(val addedAt: Instant, val order: Long)

/** 首页只显示已开始执行的自动同步。每轮有独立身份，供页面判断是否已离开过。 */
sealed interface SyncStatus {
    data object Idle : SyncStatus
    class Running : SyncStatus
    data class Done(
        val run: Running,
        val changed: Int,
        val failed: Int,
        val total: Int = 0,
        /** 整轮失败且全部为限流：首页胶囊改报「已达上限」而非笼统「同步失败」 */
        val rateLimited: Boolean = false,
        /** 限流恢复时间（多个仓取最晚）；限流但拿不到时间时为 null */
        val rateLimitRetryAt: Instant? = null,
        val refreshedReleases: Map<Long, RepoReleaseCheck> = emptyMap(),
    ) : SyncStatus {
        val allFailed: Boolean get() = total > 0 && failed >= total
    }
}

/**
 * 快照「有新活动」判定：release tag 变化，或浏览分支 tip sha 变化（首页圆点与同步结果共用，口径一致）。
 * pushedAt 判定已退场（2026-11-21）：GitHub 的 pushed_at 统计**任意分支**的推送——
 * dev 分支推进会让它前进而浏览分支毫无动静（InstallerX-Revived 实例：pushed_at
 * 当天更新、main 最新提交停在 9 天前），圆点误亮且详情页无从查证。改为 lastCommitSha
 * （SyncJobService 按浏览分支条件请求维护，304 表示内容未变）。基线缺失（null：首次/切分支/导入）
 * 只记录不亮灯。
 */
object SnapshotDiff {
    fun hasNewActivity(old: RepoSnapshot, new: RepoSnapshot, linked: Boolean = true): Boolean =
        (if (linked) {
            releaseChanged(old, new.currentReleaseTag) && !releaseMovedBack(old.latestApk, new.latestApk)
        } else {
            anyReleaseChanged(old, new.latestRelease?.tag) && !releaseMovedBack(old.latestRelease, new.latestRelease)
        }) || commitChanged(old, new.lastCommitSha)

    fun releaseMovedBack(old: ApkPublication?, current: ApkPublication?): Boolean =
        old?.publishedAt != null && current?.publishedAt != null && old.tag != current.tag &&
            current.publishedAt < old.publishedAt

    fun releaseChanged(old: RepoSnapshot, tag: String?): Boolean =
        !old.importedReleaseBaseline && (old.releaseBaselineKnown || old.currentReleaseTag != null) &&
            !tag.isNullOrEmpty() && tag != old.currentReleaseTag

    fun anyReleaseChanged(old: RepoSnapshot, tag: String?): Boolean =
        !old.importedReleaseBaseline && (old.anyReleaseBaselineKnown || old.latestRelease != null) &&
            !tag.isNullOrEmpty() && tag != old.latestRelease?.tag

    fun commitChanged(old: RepoSnapshot, sha: String?): Boolean =
        !old.importedCommitBaseline && old.lastCommitSha != null && !sha.isNullOrEmpty() && sha != old.lastCommitSha
}
