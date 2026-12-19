package io.candy.tick.core.common

import java.time.Instant

/** 统一时钟抽象，便于时间相关逻辑（活跃度、缓存 TTL、相对时间）脱离系统时钟单测。 */
interface AppClock {
    fun now(): Instant
    fun epochMillis(): Long = now().toEpochMilli()
}

object SystemAppClock : AppClock {
    override fun now(): Instant = Instant.now()
    override fun epochMillis(): Long = System.currentTimeMillis()
}
