package io.candy.tick.util

/**
 * 统一的安全文件名校验工具（防路径穿越与非法分隔符），取代多处重复的同名校验。
 */
object SafeFilename {
    fun isValid(name: String): Boolean =
        name.isNotBlank() &&
            name != "." &&
            name != ".." &&
            '/' !in name &&
            '\\' !in name &&
            '\u0000' !in name &&
            !name.contains("..")
}
