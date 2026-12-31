package io.candy.tick.data

import kotlinx.serialization.json.Json

/**
 * 全应用共享的不可变 [Json] 实例，避免跨模块重复构造相同的配置对象。
 */
object AppJson {
    val IgnoreUnknown: Json = Json {
        ignoreUnknownKeys = true
    }

    val EncodeDefaults: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val Lenient: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
}
