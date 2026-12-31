package io.candy.tick.inspect.rules

import io.candy.tick.core.data.AtomicFiles
import io.candy.tick.util.runQuietly
import java.io.File
import java.io.IOException

/**
 * 双文件（数据文件 + 元数据文件）原子切换与故障回滚发布器。
 * 总是先将旧活动文件备份到 `.bak`，再晋升新文件，任一步骤失败时无条件恢复两个旧文件，
 * 修复 POSIX 直接 rename 跳过备份导致元数据写入失败时无法回滚的缺陷。
 */
internal object AtomicFilePairPublisher {

    fun recoverBackups(primaryActive: File, metaActive: File) {
        val primaryBak = backupOf(primaryActive)
        val metaBak = backupOf(metaActive)
        val hasAnyBackup = primaryBak.isFile || metaBak.isFile
        if (!primaryActive.isFile || !metaActive.isFile) {
            if (hasAnyBackup) {
                if (primaryBak.isFile) {
                    runQuietly { AtomicFiles.moveReplacing(primaryBak, primaryActive) }
                } else if (primaryActive.isFile) {
                    runQuietly { primaryActive.delete() }
                }
                if (metaBak.isFile) {
                    runQuietly { AtomicFiles.moveReplacing(metaBak, metaActive) }
                } else if (metaActive.isFile) {
                    runQuietly { metaActive.delete() }
                }
            }
        } else if (hasAnyBackup) {
            if (primaryBak.isFile) runQuietly { primaryBak.delete() }
            if (metaBak.isFile) runQuietly { metaBak.delete() }
        }
    }

    fun promotePair(
        primaryTemp: File,
        primaryActive: File,
        metaTemp: File,
        metaActive: File,
    ) {
        val primaryBak = backupOf(primaryActive)
        val metaBak = backupOf(metaActive)
        var primaryBackedUp = false
        var metaBackedUp = false
        var primaryPromoted = false
        var metaPromoted = false

        try {
            if (primaryBak.exists()) runQuietly { primaryBak.delete() }
            if (metaBak.exists()) runQuietly { metaBak.delete() }

            if (primaryActive.isFile) {
                AtomicFiles.moveReplacing(primaryActive, primaryBak)
                primaryBackedUp = true
            }
            if (metaActive.isFile) {
                AtomicFiles.moveReplacing(metaActive, metaBak)
                metaBackedUp = true
            }

            AtomicFiles.moveReplacing(primaryTemp, primaryActive)
            primaryPromoted = true

            AtomicFiles.moveReplacing(metaTemp, metaActive)
            metaPromoted = true

            if (primaryBackedUp && primaryBak.exists()) runQuietly { primaryBak.delete() }
            if (metaBackedUp && metaBak.exists()) runQuietly { metaBak.delete() }
        } catch (e: Exception) {
            if (metaPromoted && metaActive.exists()) runQuietly { metaActive.delete() }
            if (primaryPromoted && primaryActive.exists()) runQuietly { primaryActive.delete() }
            if (primaryBackedUp && primaryBak.isFile) {
                runQuietly { AtomicFiles.moveReplacing(primaryBak, primaryActive) }
            }
            if (metaBackedUp && metaBak.isFile) {
                runQuietly { AtomicFiles.moveReplacing(metaBak, metaActive) }
            }
            throw (e as? IOException ?: IOException("Failed to promote file pair", e))
        } finally {
            if (primaryTemp.exists()) runQuietly { primaryTemp.delete() }
            if (metaTemp.exists()) runQuietly { metaTemp.delete() }
        }
    }

    private fun backupOf(active: File): File = File(active.parentFile, "${active.name}.bak")
}
