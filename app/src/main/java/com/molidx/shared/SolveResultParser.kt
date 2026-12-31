package com.molidx.shared

/** 解析解题模式的「答案优先 + 解析折叠」输出，并统一数学公式定界符 */
object SolveResultParser {
    data class Parsed(val answer: String, val solution: String?)

    // 多题可能各写一组答案/解析，且题号在【答案】之前。只在行首识别新的
    // 答案段，避免把解析正文中引用的「【答案】」也收进答案。
    private const val LINE_START = """(?m)^[ \t]*(?:#{1,6}[ \t]+)?"""
    private const val ANSWER = "(?:答案|最终答案|结论)"
    private const val SOLUTION = "(?:解析|解答|解题过程|过程|详解)"
    private val answerHeader = Regex(
        LINE_START + """(?:(第[0-9一二三四五六七八九十]+题[：:]?|[（(]\d+[）)]|\d+[.．、)]|[①-⑳])\s*)?""" +
            """(?:【$ANSWER】[：:]?|$ANSWER[ \t]*(?:[：:]|$))""",
    )
    private val solutionHeader = Regex(
        """$LINE_START(?:【$SOLUTION】[：:]?|$SOLUTION[ \t]*(?:[：:]|$))|【$SOLUTION】[：:]?|\s$SOLUTION[：:]""",
    )

    fun parse(raw: String): Parsed {
        val text = raw.trim()
        val headers = answerHeader.findAll(text).filter { header ->
            // 解析末尾的「结论：」「最终答案：」常是总结，不是新题。
            header.range.first == 0 || header.groupValues[1].isNotEmpty() ||
                header.value.trimStart().startsWith("【答案】")
        }.toList()
        if (headers.isEmpty()) return parseBlock(text)

        val answers = mutableListOf<String>()
        val solutions = mutableListOf<String>()
        headers.forEachIndexed { index, header ->
            val end = headers.getOrNull(index + 1)?.range?.first ?: text.length
            val block = parseBlock(text.substring(header.range.last + 1, end).trim())
            val number = header.groupValues[1]
            val prefix = if (number.isEmpty()) "" else "$number "
            if (block.answer.isNotBlank()) answers += prefix + block.answer
            block.solution?.let { solutions += prefix + it }
        }
        return Parsed(answers.joinToString("\n"), solutions.joinToString("\n").ifBlank { null })
    }

    private fun parseBlock(text: String): Parsed {
        val marker = solutionHeader.find(text) ?: return Parsed(text, null)
        val answer = text.substring(0, marker.range.first).trim()
        val solution = if (text.substring(marker.range.last + 1).isBlank()) {
            null
        } else {
            text.substring(marker.range.first).trim()
        }
        return Parsed(answer, solution)
    }

    /**
     * 模型偶尔会写成 $...$、\(...\)、\[...\]，这里统一成 $$...$$，
     * 渲染端只需要处理一种定界符；已经是 $$...$$ 的原样保留。
     */
    fun normalizeMathDelimiters(text: String): String {
        val converted = text.replace("\\[", "$$").replace("\\]", "$$")
            .replace("\\(", "$$").replace("\\)", "$$")
        val sb = StringBuilder()
        var i = 0
        while (i < converted.length) {
            if (converted[i] == '$') {
                if (i + 1 < converted.length && converted[i + 1] == '$') {
                    sb.append("$$"); i += 2; continue
                }
                val close = converted.indexOf('$', i + 1)
                if (close > i) {
                    sb.append("$$").append(converted, i + 1, close).append("$$")
                    i = close + 1
                    continue
                }
            }
            sb.append(converted[i]); i++
        }
        return sb.toString()
    }
}
