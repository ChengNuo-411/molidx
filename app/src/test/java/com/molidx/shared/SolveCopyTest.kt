package com.molidx.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SolveCopyTest {
    @Test
    fun numberedAnswersKeepMathSourceAndSkipAllSolutionVariants() {
        val answer = "（1）\\(x^2\\)\n（2）\\[y=\\frac{1}{2}\\]\n（3）\$z\$"
        for (marker in listOf("【解析】", "【详解】", "【解答】", "【过程】", "【解题过程】")) {
            val parsed = SolveResultParser.parse("【最终答案】\n$answer$marker 说明")
            assertEquals(answer, parsed.answer)
            assertEquals("$marker 说明", parsed.solution)
        }
    }

    @Test
    fun repeatedBlocksKeepQuestionNumbersAndExcludeEachDerivation() {
        val raw = "1. 【答案】A\n【解析】第一题步骤\n第2题【答案】B\n【详解】第二题步骤"
        val parsed = SolveResultParser.parse(raw)
        assertEquals("1. A\n第2题 B", parsed.answer)
        assertEquals("1. 【解析】第一题步骤\n第2题 【详解】第二题步骤", parsed.solution)
    }

    @Test
    fun fallbackFormatsRetainOnlyTheAnswer() {
        assertEquals("A", SolveResultParser.parse("答案：A\n解析：排除法").answer)
        assertEquals("B", SolveResultParser.parse("【结论】：B【解析】提及【答案】的说明").answer)
        assertEquals("C", SolveResultParser.parse("C【解析】说明").answer)
        assertEquals("3. D", SolveResultParser.parse("3. D").answer)
    }

    @Test
    fun headingsOnTheirOwnLinesAreNotPartOfCopiedAnswer() {
        val raw = "### 答案\nC\n### 解析\n逐项排除"
        assertEquals("C", SolveResultParser.parse(raw).answer)
        assertEquals("B", SolveResultParser.parse("答案\nB\n解析\n推导").answer)
        assertEquals("解析几何", SolveResultParser.parse("【答案】解析几何").answer)
    }

    @Test
    fun summaryInsideExplanationIsNotAnotherAnswer() {
        val solution = "【解析】排除法\n结论：A，其他选项均可排除。"
        val parsed = SolveResultParser.parse("【答案】A\n$solution")
        assertEquals("A", parsed.answer)
        assertEquals(solution, parsed.solution)
    }

    @Test
    fun missingSectionsNeverBecomeCopyableLabels() {
        assertEquals("", SolveResultParser.parse("【解析】步骤").answer)
        assertEquals("", SolveResultParser.parse("【答案】\n【解析】").answer)
        assertNull(SolveResultParser.parse("【答案】A\n【解析】  ").solution)
        assertNull(SolveResultParser.parse("  ").solution)
    }
}
