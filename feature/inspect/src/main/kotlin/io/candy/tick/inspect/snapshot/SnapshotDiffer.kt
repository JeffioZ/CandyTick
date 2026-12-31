package io.candy.tick.inspect.snapshot

import io.candy.tick.inspect.AbiCode
import io.candy.tick.inspect.DiffItemRow
import io.candy.tick.inspect.DiffKind
import io.candy.tick.inspect.RuleEntity
import io.candy.tick.inspect.RuleType
import io.candy.tick.inspect.SnapshotAppRecord
import io.candy.tick.inspect.SnapshotDiffItem
import io.candy.tick.inspect.SnapshotNativeEntry
import io.candy.tick.inspect.SnapshotPackageEntry
import io.candy.tick.inspect.engine.formatBytes
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Pure Kotlin 4-kind Snapshot Diff Engine (ADDED / REMOVED / CHANGED / MOVED)
 * + plain-text Diff Report generator. Pure JVM, unit-testable.
 */
object SnapshotDiffer {

    fun computeDiffs(
        baseline: List<SnapshotAppRecord>,
        current: List<SnapshotAppRecord>,
        ruleLookup: ((name: String, type: Int) -> RuleEntity?)? = null,
        useIec: Boolean = false,
        contentChangedLabel: String = "Content changed",
    ): List<SnapshotDiffItem> {
        val oldMap = baseline.associateBy { it.packageName }
        val newMap = current.associateBy { it.packageName }
        val allPackages = (oldMap.keys + newMap.keys).sorted()

        val diffs = mutableListOf<SnapshotDiffItem>()
        for (pkg in allPackages) {
            val old = oldMap[pkg]
            val cur = newMap[pkg]
            val item = when {
                old == null && cur != null -> buildAddedApp(cur, ruleLookup, useIec)
                old != null && cur == null -> buildRemovedApp(old, ruleLookup, useIec)
                old != null && cur != null -> buildChangedApp(old, cur, ruleLookup, useIec, contentChangedLabel)
                else -> null
            }
            if (item != null && item.hasAnyDiff) {
                diffs += item
            }
        }
        return diffs.sortedByDescending { it.updateTime }
    }

    private fun buildAddedOrRemovedApp(
        record: SnapshotAppRecord,
        added: Boolean,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
        useIec: Boolean,
    ): SnapshotDiffItem {
        val kind = if (added) DiffKind.ADDED else DiffKind.REMOVED
        val intFmt = NumberFormat.getIntegerInstance(Locale.US)
        fun row(name: String, detail: String?, ruleType: Int? = null) = DiffItemRow(
            name = name,
            kind = kind,
            oldDetail = if (added) null else detail,
            newDetail = if (added) detail else null,
            ruleType = ruleType,
            rule = if (ruleType != null) ruleLookup?.invoke(name, ruleType) else null,
        )
        return SnapshotDiffItem(
            packageName = record.packageName,
            oldLabel = if (added) null else record.label,
            newLabel = if (added) record.label else null,
            oldVersionName = if (added) null else record.versionName,
            newVersionName = if (added) record.versionName else null,
            oldVersionCode = if (added) null else record.versionCode,
            newVersionCode = if (added) record.versionCode else null,
            oldAbi = if (added) null else record.abi,
            newAbi = if (added) record.abi else null,
            oldTargetSdk = if (added) null else record.targetSdk,
            newTargetSdk = if (added) record.targetSdk else null,
            oldMinSdk = if (added) null else record.minSdk,
            newMinSdk = if (added) record.minSdk else null,
            oldCompileSdk = if (added) null else record.compileSdk,
            newCompileSdk = if (added) record.compileSdk else null,
            oldPackageSize = if (added) null else record.packageSizeBytes,
            newPackageSize = if (added) record.packageSizeBytes else null,
            updateTime = record.lastUpdateTime,
            isNewInstalled = added,
            isDeleted = !added,
            packageDiffs = record.packageEntries.map { entry ->
                val detail = buildString {
                    append(formatBytes(entry.sizeBytes, useIec))
                    if (entry.classCount >= 0) append(" · ${intFmt.format(entry.classCount)} classes")
                }
                row(entry.name, detail)
            },
            nativeDiffs = record.nativeLibs.map { row(it.name, formatBytes(it.sizeBytes, useIec), RuleType.NATIVE) },
            serviceDiffs = record.services.map { row(it, null, RuleType.SERVICE) },
            activityDiffs = record.activities.map { row(it, null, RuleType.ACTIVITY) },
            receiverDiffs = record.receivers.map { row(it, null, RuleType.RECEIVER) },
            providerDiffs = record.providers.map { row(it, null, RuleType.PROVIDER) },
            permissionDiffs = record.permissions.map { row(it, null, RuleType.PERMISSION) },
            metadataDiffs = record.metadata.entries.map { (k, v) -> row(k, v, RuleType.METADATA) },
        )
    }

    private fun buildAddedApp(
        cur: SnapshotAppRecord,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
        useIec: Boolean,
    ): SnapshotDiffItem = buildAddedOrRemovedApp(cur, added = true, ruleLookup = ruleLookup, useIec = useIec)

    private fun buildRemovedApp(
        old: SnapshotAppRecord,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
        useIec: Boolean,
    ): SnapshotDiffItem = buildAddedOrRemovedApp(old, added = false, ruleLookup = ruleLookup, useIec = useIec)

    private fun buildChangedApp(
        old: SnapshotAppRecord,
        cur: SnapshotAppRecord,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
        useIec: Boolean,
        contentChangedLabel: String,
    ): SnapshotDiffItem? {
        // Fast path: identical SnapshotAppRecord -> zero allocations (100x+ speedup on unchanged apps)
        if (old == cur) return null

        val packageDiffs = diffPackageEntries(old.packageEntries, cur.packageEntries, useIec, contentChangedLabel)
        val nativeDiffs = diffNativeLibs(old.nativeLibs, cur.nativeLibs, ruleLookup, useIec)
        val serviceDiffs = diffStringSet(old.services, cur.services, RuleType.SERVICE, ruleLookup)
        val activityDiffs = diffStringSet(old.activities, cur.activities, RuleType.ACTIVITY, ruleLookup)
        val receiverDiffs = diffStringSet(old.receivers, cur.receivers, RuleType.RECEIVER, ruleLookup)
        val providerDiffs = diffStringSet(old.providers, cur.providers, RuleType.PROVIDER, ruleLookup)
        val permissionDiffs = diffStringSet(old.permissions, cur.permissions, RuleType.PERMISSION, ruleLookup)
        val metadataDiffs = diffMetadata(old.metadata, cur.metadata, ruleLookup)

        val metaChanged = old.versionCode != cur.versionCode ||
            old.versionName != cur.versionName ||
            old.abi != cur.abi ||
            old.targetSdk != cur.targetSdk ||
            old.minSdk != cur.minSdk ||
            old.compileSdk != cur.compileSdk ||
            old.label != cur.label ||
            old.packageSizeBytes != cur.packageSizeBytes ||
            old.lastUpdateTime != cur.lastUpdateTime

        if (!metaChanged &&
            packageDiffs.isEmpty() &&
            nativeDiffs.isEmpty() &&
            serviceDiffs.isEmpty() &&
            activityDiffs.isEmpty() &&
            receiverDiffs.isEmpty() &&
            providerDiffs.isEmpty() &&
            permissionDiffs.isEmpty() &&
            metadataDiffs.isEmpty()
        ) {
            return null
        }

        return SnapshotDiffItem(
            packageName = cur.packageName,
            oldLabel = old.label,
            newLabel = cur.label,
            oldVersionName = old.versionName,
            newVersionName = cur.versionName,
            oldVersionCode = old.versionCode,
            newVersionCode = cur.versionCode,
            oldAbi = old.abi,
            newAbi = cur.abi,
            oldTargetSdk = old.targetSdk,
            newTargetSdk = cur.targetSdk,
            oldMinSdk = old.minSdk,
            newMinSdk = cur.minSdk,
            oldCompileSdk = old.compileSdk,
            newCompileSdk = cur.compileSdk,
            oldPackageSize = old.packageSizeBytes,
            newPackageSize = cur.packageSizeBytes,
            oldUpdateTime = old.lastUpdateTime,
            updateTime = cur.lastUpdateTime,
            isNewInstalled = false,
            isDeleted = false,
            packageDiffs = packageDiffs,
            nativeDiffs = nativeDiffs,
            serviceDiffs = serviceDiffs,
            activityDiffs = activityDiffs,
            receiverDiffs = receiverDiffs,
            providerDiffs = providerDiffs,
            permissionDiffs = permissionDiffs,
            metadataDiffs = metadataDiffs,
        )
    }

    private fun diffPackageEntries(
        oldList: List<SnapshotPackageEntry>,
        newList: List<SnapshotPackageEntry>,
        useIec: Boolean,
        contentChangedLabel: String,
    ): List<DiffItemRow> {
        // Avoid false-positive ADDED rows when comparing against legacy snapshots that had no packageEntries
        if (oldList == newList || oldList.isEmpty() || newList.isEmpty()) return emptyList()
        val oldMap = oldList.associateBy { it.name }
        val newMap = newList.associateBy { it.name }
        val intFmt = NumberFormat.getIntegerInstance(Locale.US)
        val rows = mutableListOf<DiffItemRow>()
        val allNames = (oldMap.keys + newMap.keys).sortedWith(
            compareBy<String> { name ->
                val f = name.substringAfterLast('/')
                if (f == "resources.arsc") Int.MAX_VALUE
                else io.candy.tick.inspect.engine.DexPackageScanner.dexOrder(f)
            }.thenBy { it },
        )
        for (name in allNames) {
            val o = oldMap[name]
            val n = newMap[name]
            when {
                o == null && n != null -> {
                    val detail = buildString {
                        append(formatBytes(n.sizeBytes, useIec))
                        if (n.classCount >= 0) append("\n${intFmt.format(n.classCount)} classes")
                    }
                    rows += DiffItemRow(name = name, kind = DiffKind.ADDED, newDetail = detail)
                }
                o != null && n == null -> {
                    val detail = buildString {
                        append(formatBytes(o.sizeBytes, useIec))
                        if (o.classCount >= 0) append("\n${intFmt.format(o.classCount)} classes")
                    }
                    rows += DiffItemRow(name = name, kind = DiffKind.REMOVED, oldDetail = detail)
                }
                o != null && n != null && (o.sizeBytes != n.sizeBytes || o.crc32 != n.crc32 || o.classCount != n.classCount) -> {
                    val isDex = o.classCount >= 0 || n.classCount >= 0
                    val detail = if (isDex) {
                        if (o.crc32 != n.crc32 && o.sizeBytes == n.sizeBytes && o.classCount == n.classCount) {
                            buildString {
                                append(contentChangedLabel)
                                append('\n')
                                append(formatBytes(n.sizeBytes, useIec))
                                if (n.classCount >= 0) append("\n${intFmt.format(n.classCount)} classes")
                            }
                        } else {
                            val sizePart = buildMetricChangedExtra(
                                oldValue = o.sizeBytes,
                                newValue = n.sizeBytes,
                                formatValue = { formatBytes(it, useIec) },
                                formatDelta = { formatBytes(it, useIec) },
                            )
                            val classPart = if (o.classCount >= 0 && n.classCount >= 0) {
                                buildMetricChangedExtra(
                                    oldValue = o.classCount.toLong(),
                                    newValue = n.classCount.toLong(),
                                    formatValue = { "${intFmt.format(it)} classes" },
                                    formatDelta = { "${intFmt.format(it)} classes" },
                                )
                            } else if (n.classCount >= 0) {
                                "${intFmt.format(n.classCount)} classes"
                            } else {
                                null
                            }
                            if (classPart != null) "$sizePart\n$classPart" else sizePart
                        }
                    } else {
                        // Resource entry (e.g. resources.arsc)
                        if (o.sizeBytes == n.sizeBytes && o.crc32 != n.crc32) {
                            "$contentChangedLabel\n${formatBytes(n.sizeBytes, useIec)}"
                        } else {
                            buildMetricChangedExtra(
                                oldValue = o.sizeBytes,
                                newValue = n.sizeBytes,
                                formatValue = { formatBytes(it, useIec) },
                                formatDelta = { formatBytes(it, useIec) },
                            )
                        }
                    }
                    rows += DiffItemRow(
                        name = name,
                        kind = DiffKind.CHANGED,
                        oldDetail = null,
                        newDetail = detail,
                    )
                }
            }
        }
        return rows
    }

    private fun buildMetricChangedExtra(
        oldValue: Long,
        newValue: Long,
        formatValue: (Long) -> String,
        formatDelta: (Long) -> String,
    ): String {
        if (oldValue == newValue) return formatValue(newValue)
        val delta = newValue - oldValue
        return buildString {
            append(formatValue(oldValue))
            append(" → ")
            append(formatValue(newValue))
            append('\n')
            append(if (delta > 0L) "+" else "-")
            append(formatDelta(abs(delta)))
            if (oldValue != 0L) {
                append(io.candy.tick.inspect.engine.formatSignedDeltaPercent(delta, oldValue))
            }
        }
    }

    private fun diffNativeLibs(
        oldList: List<SnapshotNativeEntry>,
        newList: List<SnapshotNativeEntry>,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
        useIec: Boolean,
    ): List<DiffItemRow> {
        if (oldList == newList) return emptyList()
        val oldMap = oldList.associateBy { it.name }
        val newMap = newList.associateBy { it.name }
        // Aligned with LibChecker visitNamedSnapshotDiff: CHANGED -> REMOVED -> ADDED
        val changedRows = mutableListOf<DiffItemRow>()
        val removedRows = mutableListOf<DiffItemRow>()
        val addedRows = mutableListOf<DiffItemRow>()
        for (name in (oldMap.keys + newMap.keys).sorted()) {
            val o = oldMap[name]
            val n = newMap[name]
            when {
                o == null && n != null -> addedRows += DiffItemRow(
                    name = name,
                    kind = DiffKind.ADDED,
                    newDetail = formatBytes(n.sizeBytes, useIec = useIec),
                    ruleType = RuleType.NATIVE,
                    rule = ruleLookup?.invoke(name, RuleType.NATIVE),
                )
                o != null && n == null -> removedRows += DiffItemRow(
                    name = name,
                    kind = DiffKind.REMOVED,
                    oldDetail = formatBytes(o.sizeBytes, useIec = useIec),
                    ruleType = RuleType.NATIVE,
                    rule = ruleLookup?.invoke(name, RuleType.NATIVE),
                )
                o != null && n != null && o.sizeBytes != n.sizeBytes -> changedRows += DiffItemRow(
                    name = name,
                    kind = DiffKind.CHANGED,
                    oldDetail = null,
                    newDetail = buildMetricChangedExtra(
                        oldValue = o.sizeBytes,
                        newValue = n.sizeBytes,
                        formatValue = { formatBytes(it, useIec) },
                        formatDelta = { formatBytes(it, useIec) },
                    ),
                    ruleType = RuleType.NATIVE,
                    rule = ruleLookup?.invoke(name, RuleType.NATIVE),
                )
            }
        }
        return changedRows + removedRows + addedRows
    }

    private fun diffStringSet(
        oldList: List<String>,
        newList: List<String>,
        ruleType: Int,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
    ): List<DiffItemRow> {
        if (oldList == newList) return emptyList()
        val oldSet = oldList.toSet()
        val newSet = newList.toSet()
        val removed = (oldSet - newSet).toMutableSet()
        val added = (newSet - oldSet).toMutableSet()
        val rows = mutableListOf<DiffItemRow>()

        // Detect MOVED components (same simple class name relocated to another package path)
        if (ruleType != RuleType.PERMISSION && removed.isNotEmpty() && added.isNotEmpty()) {
            val removedBySimple = removed.groupBy { it.substringAfterLast('.') }
            val addedBySimple = added.groupBy { it.substringAfterLast('.') }
            val movedRows = mutableListOf<DiffItemRow>()
            for ((simple, remMatches) in removedBySimple) {
                val addMatches = addedBySimple[simple] ?: continue
                if (remMatches.size == 1 && addMatches.size == 1) {
                    val from = remMatches.first()
                    val to = addMatches.first()
                    removed.remove(from)
                    added.remove(to)
                    movedRows += DiffItemRow(
                        name = to,
                        kind = DiffKind.MOVED,
                        oldDetail = from,
                        newDetail = to,
                        ruleType = ruleType,
                        rule = ruleLookup?.invoke(to, ruleType),
                    )
                }
            }
            movedRows.sortedBy { it.name }.forEach { rows += it }
        }

        // Aligned with LibChecker visitComponentSnapshotDiff / visitSetSnapshotDiff: MOVED -> REMOVED -> ADDED
        removed.sorted().forEach { rows += removedRow(it, ruleType, ruleLookup) }
        added.sorted().forEach { rows += addedRow(it, ruleType, ruleLookup) }
        return rows
    }

    private fun diffMetadata(
        oldMap: Map<String, String>,
        newMap: Map<String, String>,
        ruleLookup: ((String, Int) -> RuleEntity?)?,
    ): List<DiffItemRow> {
        if (oldMap == newMap) return emptyList()
        // Aligned with LibChecker visitNamedSnapshotDiff: CHANGED -> REMOVED -> ADDED
        val changedRows = mutableListOf<DiffItemRow>()
        val removedRows = mutableListOf<DiffItemRow>()
        val addedRows = mutableListOf<DiffItemRow>()
        for (key in (oldMap.keys + newMap.keys).sorted()) {
            val o = oldMap[key]
            val n = newMap[key]
            when {
                o == null && n != null -> addedRows += DiffItemRow(
                    name = key,
                    kind = DiffKind.ADDED,
                    newDetail = n,
                    ruleType = RuleType.METADATA,
                    rule = ruleLookup?.invoke(key, RuleType.METADATA),
                )
                o != null && n == null -> removedRows += DiffItemRow(
                    name = key,
                    kind = DiffKind.REMOVED,
                    oldDetail = o,
                    ruleType = RuleType.METADATA,
                    rule = ruleLookup?.invoke(key, RuleType.METADATA),
                )
                o != null && n != null && o != n -> changedRows += DiffItemRow(
                    name = key,
                    kind = DiffKind.CHANGED,
                    oldDetail = o,
                    newDetail = n,
                    ruleType = RuleType.METADATA,
                    rule = ruleLookup?.invoke(key, RuleType.METADATA),
                )
            }
        }
        return changedRows + removedRows + addedRows
    }

    private fun addedRow(name: String, type: Int, ruleLookup: ((String, Int) -> RuleEntity?)?) =
        DiffItemRow(name = name, kind = DiffKind.ADDED, ruleType = type, rule = ruleLookup?.invoke(name, type))

    private fun removedRow(name: String, type: Int, ruleLookup: ((String, Int) -> RuleEntity?)?) =
        DiffItemRow(name = name, kind = DiffKind.REMOVED, ruleType = type, rule = ruleLookup?.invoke(name, type))

    fun generateTextReport(diff: SnapshotDiffItem, useIec: Boolean): String = buildString {
        val headerLabel = if (!diff.isNewInstalled && !diff.isDeleted &&
            diff.oldLabel != null && diff.newLabel != null && diff.oldLabel != diff.newLabel
        ) {
            "${diff.oldLabel} -> ${diff.newLabel}"
        } else {
            diff.displayLabel
        }
        appendLine("$headerLabel (${diff.packageName})")
        if (diff.isNewInstalled) {
            appendLine("Status: Newly Installed")
            appendLine("Version: ${diff.newVersionName} (${diff.newVersionCode})")
        } else if (diff.isDeleted) {
            appendLine("Status: Uninstalled")
            appendLine("Version: ${diff.oldVersionName} (${diff.oldVersionCode})")
        } else {
            if (diff.oldVersionName != diff.newVersionName || diff.oldVersionCode != diff.newVersionCode) {
                appendLine("Version: ${diff.oldVersionName} (${diff.oldVersionCode}) -> ${diff.newVersionName} (${diff.newVersionCode})")
            }
            if (diff.oldPackageSize != null && diff.newPackageSize != null && diff.oldPackageSize != diff.newPackageSize) {
                val delta = diff.newPackageSize - diff.oldPackageSize
                val sign = if (delta >= 0L) "+" else "-"
                val pct = io.candy.tick.inspect.engine.formatSignedDeltaPercent(delta, diff.oldPackageSize)
                appendLine(
                    "Size: ${formatBytes(diff.oldPackageSize, useIec)} -> ${formatBytes(diff.newPackageSize, useIec)} " +
                        "($sign${formatBytes(kotlin.math.abs(delta), useIec)}$pct)",
                )
            }
            if (diff.oldTargetSdk != diff.newTargetSdk && diff.oldTargetSdk != null && diff.newTargetSdk != null) {
                appendLine("Target SDK: ${diff.oldTargetSdk} -> ${diff.newTargetSdk}")
            }
            if (diff.oldMinSdk != diff.newMinSdk && diff.oldMinSdk != null && diff.newMinSdk != null) {
                appendLine("Min SDK: ${diff.oldMinSdk} -> ${diff.newMinSdk}")
            }
            if (diff.oldCompileSdk != diff.newCompileSdk && diff.oldCompileSdk != null && diff.newCompileSdk != null) {
                appendLine("Compile SDK: ${diff.oldCompileSdk} -> ${diff.newCompileSdk}")
            }
            if (diff.oldAbi != diff.newAbi && diff.oldAbi != null && diff.newAbi != null) {
                appendLine("ABI: ${AbiCode.label(diff.oldAbi)} -> ${AbiCode.label(diff.newAbi)}")
            }
        }
        fun appendSection(title: String, rows: List<DiffItemRow>) {
            if (rows.isEmpty()) return
            appendLine()
            appendLine("[$title] (${rows.size})")
            rows.forEach { row ->
                val sym = when (row.kind) {
                    DiffKind.ADDED -> "+"
                    DiffKind.REMOVED -> "-"
                    DiffKind.CHANGED -> "~"
                    DiffKind.MOVED -> ">"
                }
                val detail = when (row.kind) {
                    DiffKind.CHANGED -> if (row.oldDetail != null) {
                        val oldFlat = row.oldDetail.replace("\n", ", ")
                        val newFlat = row.newDetail.orEmpty().replace("\n", ", ")
                        " ($oldFlat -> $newFlat)"
                    } else if (!row.newDetail.isNullOrBlank()) {
                        " (${row.newDetail.replace("\n", ", ")})"
                    } else {
                        ""
                    }
                    DiffKind.MOVED -> " (from ${row.oldDetail})"
                    else -> ""
                }
                appendLine("  $sym ${row.name}$detail")
            }
        }
        appendSection("Native Libraries", diff.nativeDiffs)
        appendSection("Services", diff.serviceDiffs)
        appendSection("Activities", diff.activityDiffs)
        appendSection("Receivers", diff.receiverDiffs)
        appendSection("Providers", diff.providerDiffs)
        appendSection("Permissions", diff.permissionDiffs)
        appendSection("Metadata", diff.metadataDiffs)
        appendSection("Package", diff.packageDiffs)
    }.trimEnd()
}
