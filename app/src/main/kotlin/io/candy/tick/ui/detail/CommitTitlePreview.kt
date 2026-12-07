package io.candy.tick.ui.detail

import io.candy.tick.data.model.CommitRecord
import java.text.BreakIterator
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private const val TITLE_LIMIT = 512
private const val BODY_LIMIT = 4096

/** Bound the text shaped for a three-line preview, preserving complete grapheme clusters. */
internal fun commitTitlePreview(message: String): String {
    for (index in 0 until minOf(message.length, TITLE_LIMIT + 1)) {
        if (message[index] == '\n' || message[index] == '\r') return message.substring(0, index)
    }
    if (message.length <= TITLE_LIMIT) return message

    // Keep room for the ellipsis. Two neighbouring printable ASCII characters always separate.
    val cut = TITLE_LIMIT - 1
    val end = if (message[cut - 1] in ' '..'~' && message[cut] in ' '..'~') {
        cut
    } else {
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
        val nextCodePointEnd = cut + Character.charCount(message.codePointAt(cut))
        breaks.setText(message.substring(0, nextCodePointEnd))
        if (breaks.isBoundary(cut)) cut else breaks.preceding(cut)
    }
    return message.substring(0, end) + "…"
}

/** 提取首行标题之后的提交说明正文（去除首尾空行）；无正文返回 null。 */
internal fun commitBodyPreview(message: String): String? {
    var nlIndex = -1
    for (i in message.indices) {
        if (message[i] == '\n' || message[i] == '\r') {
            nlIndex = i
            break
        }
    }
    if (nlIndex < 0) return null
    var bodyStart = nlIndex + 1
    if (message[nlIndex] == '\r' && bodyStart < message.length && message[bodyStart] == '\n') {
        bodyStart++
    }
    if (bodyStart >= message.length) return null
    val body = message.substring(bodyStart).trim()
    if (body.isEmpty()) return null
    if (body.length <= BODY_LIMIT) return body
    var cut = BODY_LIMIT - 1
    if (cut > 0 && Character.isHighSurrogate(body[cut - 1])) cut--
    return body.substring(0, cut).trimEnd() + "…"
}

internal enum class CommitRowPosition { SINGLE, FIRST, MIDDLE, LAST }

internal sealed interface CommitListEntry {
    data class DateHeader(val date: LocalDate?, val isFirstGroup: Boolean, val occurrence: Int = 0) : CommitListEntry
    data class CommitItem(val commit: CommitRecord, val position: CommitRowPosition) : CommitListEntry
}

/**
 * 将提交列表按本地日历日期分组并展平为 LazyColumn 条目序列：
 * - 保持原始提交顺序，相邻同日提交合并为一个视觉卡片（跨页加载自动无缝衔接）
 * - 每条提交仍保持独立 LazyColumn item，完整守住单条已读标记、刷新防跳与虚拟化回收契约
 */
internal fun buildGroupedCommitEntries(
    commits: List<CommitRecord>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<CommitListEntry> {
    if (commits.isEmpty()) return emptyList()
    val result = ArrayList<CommitListEntry>(commits.size + 8)
    val dateCounts = HashMap<LocalDate?, Int>()
    var index = 0
    var firstGroup = true
    while (index < commits.size) {
        val groupDate = commits[index].date?.atZone(zone)?.toLocalDate()
        var groupEnd = index + 1
        while (groupEnd < commits.size && commits[groupEnd].date?.atZone(zone)?.toLocalDate() == groupDate) {
            groupEnd++
        }
        val occurrence = dateCounts[groupDate] ?: 0
        dateCounts[groupDate] = occurrence + 1
        result.add(CommitListEntry.DateHeader(groupDate, isFirstGroup = firstGroup, occurrence = occurrence))
        firstGroup = false
        val count = groupEnd - index
        for (offset in 0 until count) {
            val position = when {
                count == 1 -> CommitRowPosition.SINGLE
                offset == 0 -> CommitRowPosition.FIRST
                offset == count - 1 -> CommitRowPosition.LAST
                else -> CommitRowPosition.MIDDLE
            }
            result.add(CommitListEntry.CommitItem(commits[index + offset], position))
        }
        index = groupEnd
    }
    return result
}
