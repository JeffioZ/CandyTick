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
