package io.candy.tick.core.common

import kotlinx.coroutines.CancellationException

/**
 * 执行非关键清理/收尾逻辑并静默吞掉非取消异常，严禁吞掉 [CancellationException] 破坏结构化并发。
 */
inline fun <T> runSafely(block: () -> T): T? = try {
    block()
} catch (ce: CancellationException) {
    throw ce
} catch (_: Exception) {
    null
}
