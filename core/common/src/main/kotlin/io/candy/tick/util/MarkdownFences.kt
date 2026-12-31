package io.candy.tick.util

/**
 * 统一的 CommonMark 围栏代码块（``` / ~~~）状态机与分段器。
 * 严格校验前导空格 <= 3、同字符匹配、闭合围栏长度 >= 开启长度且后随空白，
 * 取代各模块重复且行为不一的围栏判定逻辑。
 */
object MarkdownFences {

    data class Segment(val text: String, val isCodeFence: Boolean)

    class Tracker {
        var inFence: Boolean = false
            private set
        private var fenceChar: Char = '`'
        private var fenceLen: Int = 0

        /**
         * 消费单行文本，返回更新后的围栏状态。
         * 若本行恰好闭合围栏，返回值仍为 `true`（本行属于围栏），但随后 `inFence` 变为 `false`。
         */
        fun consumeLine(line: String): Boolean {
            val trimmedStart = countLeadingSpaces(line)
            if (trimmedStart <= 3 && trimmedStart < line.length) {
                val ch = line[trimmedStart]
                if (ch == '`' || ch == '~') {
                    val runLen = countCharRun(line, trimmedStart, ch)
                    if (runLen >= 3) {
                        if (!inFence) {
                            // CommonMark: 反引号围栏的 info string 不能包含反引号
                            if (ch != '`' || line.indexOf('`', trimmedStart + runLen) < 0) {
                                inFence = true
                                fenceChar = ch
                                fenceLen = runLen
                                return true
                            }
                        } else if (ch == fenceChar && runLen >= fenceLen && isBlankFrom(line, trimmedStart + runLen)) {
                            inFence = false
                            fenceLen = 0
                            return true
                        }
                    }
                }
            }
            return inFence
        }
    }

    /** 将文本按围栏代码块切分为交替的普通正文段与代码块段（单次扫描，无 split('\n') 大数组分配）。 */
    fun split(text: String): List<Segment> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<Segment>(8)
        val tracker = Tracker()
        var segStart = 0
        var segIsFence = false
        var hasSeg = false
        var pos = 0
        val len = text.length

        while (pos < len) {
            val nl = text.indexOf('\n', pos)
            val lineEnd = if (nl >= 0) nl else len
            val line = text.substring(pos, lineEnd)
            val wasInFence = tracker.inFence
            val lineInFence = tracker.consumeLine(line)
            val nextPos = if (nl >= 0) nl + 1 else len

            if (!hasSeg) {
                segStart = pos
                segIsFence = lineInFence
                hasSeg = true
            } else if (!wasInFence && lineInFence) {
                // 正文 -> 围栏开启
                if (pos > segStart) result.add(Segment(text.substring(segStart, pos), isCodeFence = false))
                segStart = pos
                segIsFence = true
            } else if (wasInFence && !tracker.inFence) {
                // 围栏闭合行：将闭合行一并归入当前围栏段并立即截断
                result.add(Segment(text.substring(segStart, nextPos), isCodeFence = true))
                segStart = nextPos
                segIsFence = false
                hasSeg = false
            }
            pos = nextPos
        }

        if (hasSeg && segStart < len) {
            result.add(Segment(text.substring(segStart, len), isCodeFence = segIsFence))
        }
        return result
    }

    private fun countLeadingSpaces(line: String): Int {
        var i = 0
        while (i < line.length && line[i] == ' ') i++
        return i
    }

    private fun countCharRun(line: String, start: Int, ch: Char): Int {
        var i = start
        while (i < line.length && line[i] == ch) i++
        return i - start
    }

    private fun isBlankFrom(line: String, start: Int): Boolean {
        for (i in start until line.length) {
            val c = line[i]
            if (c != ' ' && c != '\t' && c != '\r') return false
        }
        return true
    }
}
