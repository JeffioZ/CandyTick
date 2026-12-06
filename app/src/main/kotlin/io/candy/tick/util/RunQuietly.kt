package io.candy.tick.util

import kotlinx.coroutines.CancellationException

/** 执行非关键兜底操作，静默忽略异常（协程取消正常透传）。 */
internal inline fun runQuietly(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
    }
}

/** 协程安全版 runCatching：遇到 CancellationException 立即向上传播，不吞掉取消信号。 */
internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}
