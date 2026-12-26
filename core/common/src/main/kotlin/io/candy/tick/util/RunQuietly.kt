package io.candy.tick.util

import kotlinx.coroutines.CancellationException

/** 执行非关键兜底操作，静默忽略异常（协程取消与 JVM Error 正常透传）。 */
inline fun runQuietly(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}

/** 协程安全版 runCatching：遇到 CancellationException 与 JVM Error 立即向上传播。 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
