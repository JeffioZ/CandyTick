package io.candy.tick.inspect.engine

fun formatBytes(bytes: Long, useIec: Boolean): String {
    if (bytes < 0L) return "0 B"
    val unit = if (useIec) 1024.0 else 1000.0
    if (bytes < unit) return "$bytes B"
    val suffixes = if (useIec) {
        arrayOf("KiB", "MiB", "GiB", "TiB")
    } else {
        arrayOf("KB", "MB", "GB", "TB")
    }
    var value = bytes.toDouble()
    var idx = -1
    while (value >= unit && idx < suffixes.lastIndex) {
        value /= unit
        idx++
    }
    return String.format(java.util.Locale.US, "%.2f %s", value, suffixes[idx])
}

fun androidVersionNameForApi(api: Int): String = when (api) {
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
