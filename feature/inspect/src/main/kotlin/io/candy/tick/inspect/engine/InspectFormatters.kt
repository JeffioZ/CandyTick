package io.candy.tick.inspect.engine

private val IEC_SUFFIXES = arrayOf("KiB", "MiB", "GiB", "TiB")
private val SI_SUFFIXES = arrayOf("KB", "MB", "GB", "TB")

fun formatBytes(bytes: Long, useIec: Boolean): String {
    if (bytes < 0L) return "0 B"
    val unit = if (useIec) 1024.0 else 1000.0
    if (bytes < unit) return "$bytes B"
    val suffixes = if (useIec) IEC_SUFFIXES else SI_SUFFIXES
    var value = bytes.toDouble()
    var idx = -1
    while (value >= unit && idx < suffixes.lastIndex) {
        value /= unit
        idx++
    }
    // Avoid formatting 999.999 KB as "1000.00 KB" after rounding
    if (value >= unit - 0.005 && idx < suffixes.lastIndex) {
        value /= unit
        idx++
    }
    return String.format(java.util.Locale.US, "%.2f %s", value, suffixes[idx])
}

/**
 * 格式化带符号的相对变化百分比（用于快照体积、原生库、DEX 类数变更）：
 * 当绝对变化率非零但小于 0.05%（四舍五入后为 0.0%）时，显示 `+<0.1%` / `-<0.1%`，
 * 彻底避免 `-0.0%` 浮点负零和 `+0.0%` 误导。
 */
fun formatSignedDeltaPercent(delta: Long, oldValue: Long): String {
    if (oldValue <= 0L || delta == 0L) return ""
    val sign = if (delta > 0L) "+" else "-"
    val absPct = kotlin.math.abs(delta).toDouble() / oldValue * 100.0
    return if (absPct < 0.05) {
        ", $sign<0.1%"
    } else {
        String.format(java.util.Locale.US, ", %s%.1f%%", sign, absPct)
    }
}

fun androidVersionNameForApi(api: Int): String = when (api) {
    21 -> "Android 5.0"
    22 -> "Android 5.1"
    23 -> "Android 6"
    24 -> "Android 7.0"
    25 -> "Android 7.1"
    26 -> "Android 8.0"
    27 -> "Android 8.1"
    28 -> "Android 9"
    29 -> "Android 10"
    30 -> "Android 11"
    31 -> "Android 12"
    32 -> "Android 12L"
    33 -> "Android 13"
    34 -> "Android 14"
    35 -> "Android 15"
    36 -> "Android 16"
    37 -> "Android 17"
    else -> "API $api"
}
