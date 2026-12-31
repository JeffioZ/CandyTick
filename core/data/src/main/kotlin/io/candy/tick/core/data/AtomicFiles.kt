package io.candy.tick.core.data

import io.candy.tick.core.common.runSafely
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * 统一原子落盘与损坏归档原语：
 * 写入 `.tmp` -> 可选 `fd.sync()` -> `ATOMIC_MOVE`（自动回退 `REPLACE_EXISTING`），异常时清理临时文件。
 */
object AtomicFiles {
    private val tmpCounter = AtomicLong(0L)

    fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun writeAtomically(
        target: File,
        sync: Boolean = true,
        uniqueTemp: Boolean = false,
        write: (FileOutputStream) -> Unit,
    ) {
        val parent = target.parentFile ?: throw IOException("Missing parent directory for ${target.path}")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Failed to create parent directory: ${parent.path}")
        }
        val tmpName = if (uniqueTemp) {
            "${target.name}.${System.nanoTime()}.${tmpCounter.incrementAndGet()}.tmp"
        } else {
            "${target.name}.tmp"
        }
        val tmp = File(parent, tmpName)
        var moved = false
        try {
            FileOutputStream(tmp).use { out ->
                write(out)
                out.flush()
                if (sync) out.fd.sync()
            }
            moveReplacing(tmp, target)
            moved = true
        } finally {
            if (!moved && tmp.exists()) {
                runSafely { tmp.delete() }
            }
        }
    }

    fun writeTextAtomically(
        target: File,
        text: String,
        sync: Boolean = true,
        uniqueTemp: Boolean = false,
    ) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeAtomically(target, sync = sync, uniqueTemp = uniqueTemp) { out ->
            out.write(bytes)
        }
    }

    fun archiveCorrupt(file: File, keepCount: Int = 3, archiveDir: File? = null) {
        val parent = archiveDir ?: file.parentFile ?: return
        if (!file.exists()) return
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Failed to create archive directory: ${parent.path}")
        }
        val archive = File(parent, "${file.name}.${UUID.randomUUID()}.corrupt")
        Files.move(file.toPath(), archive.toPath(), StandardCopyOption.REPLACE_EXISTING)
        runSafely {
            val prefix = "${file.name}."
            val corrupts = parent.listFiles { f ->
                f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".corrupt")
            }
                ?.map { it to it.lastModified() }
                ?.sortedByDescending { it.second }
                .orEmpty()
            corrupts.drop(keepCount).forEach { (f, _) -> runSafely { f.delete() } }
        }
    }
}
