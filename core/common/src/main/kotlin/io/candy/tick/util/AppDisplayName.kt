package io.candy.tick.util

/** PackageManager can return the package or component name when no display label was declared. */
fun appDisplayName(packageName: String, label: CharSequence?): String? =
    label?.toString()?.trim()?.takeIf {
        it.isNotEmpty() && !it.equals(packageName, ignoreCase = true) &&
            !it.startsWith("$packageName.", ignoreCase = true) && !it.startsWith("$packageName/", ignoreCase = true)
    }
