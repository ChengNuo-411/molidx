package com.molidx.shared

/** 解析解题模式的「答案优先 + 解析折叠」输出，并统一数学公式定界符 */
object SolveResultParser {
    data class Parsed(val answer: String, val solution: String?)

    private val solveMarkers = listOf("【解析】", "【解答】", "【解题过程】", "【过程】", "【详解】")
    private val answerMarkers = listOf("【答案】", "【最终答案】", "【结论】")

    fun parse(raw: String): Parsed {
        val text = raw.trim()
        if (text.isEmpty()) return Parsed("", null)
        val solIdx = solveMarkers.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()
        if (solIdx == null) return Parsed(stripAnswerPrefix(text), null)
        var answer = text.substring(0, solIdx).trim()
        answerMarkers.forEach { answer = answer.removePrefix(it).trim() }
        if (answer.isEmpty()) answer = "见下方解析"
        val solution = text.substring(solIdx).trim()
        return Parsed(answer, solution.ifBlank { null })
    }

    private fun stripAnswerPrefix(text: String): String {
        var out = text
        answerMarkers.forEach { out = out.removePrefix(it).trim() }
        return out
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
