package com.molidx.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CopyTextTest {
    @Test
    fun wholeMessagePreservesWhitespaceMarkupEmojiAndFormulaSource() {
        val message = "  **解** ✨\n\\(x^2\\)\n  "
        assertEquals(message, message.copyableText())
        assertEquals("🌸", "🌸".copyableText())
        assertNull("  \n\t ".copyableText())
    }

    @Test
    fun solvingNeverOffersPlaceholderOrPartialText() {
        for (text in listOf("正在看图解题…", "【答案】3【解", "【答案】3【解析】计算中")) {
            val pending = OverlayResult(text, ResultMode.SOLVING)
            assertNull(pending.primaryCopy)
            assertNull(pending.fullCopy)
        }
    }

    @Test
    fun solvedUsesOnlyAnswerForPrimaryActionAndOriginalForFullText() {
        val answer = "1. A\n2. \\(x=2\\)"
        val raw = "  【答案】\n$answer\n【解析】逐题推导\n"
        val result = OverlayResult(raw, ResultMode.SOLVED)
        assertEquals(answer, result.primaryCopy)
        assertEquals(raw, result.fullCopy)
    }

    @Test
    fun emptyAnswerNeverCopiesUiPlaceholderOrExplanation() {
        val raw = "【答案】\n【解析】仅有推导"
        val result = OverlayResult(raw, ResultMode.SOLVED)
        assertNull(result.primaryCopy)
        assertEquals(raw, result.fullCopy)
        assertNull(OverlayResult("  ", ResultMode.SOLVED).primaryCopy)
        assertNull(OverlayResult("【答案】", ResultMode.SOLVED).primaryCopy)
    }

    @Test
    fun answerWithoutExplanationHasNoSecondaryCopyAction() {
        val result = OverlayResult("【答案】B", ResultMode.SOLVED)
        assertEquals("B", result.primaryCopy)
        assertNull(result.fullCopy)
    }

    @Test
    fun ordinaryResultsDoNotInterpretSolveMarkers() {
        val raw = "【答案】A【解析】解释"
        assertEquals(raw, OverlayResult(raw).primaryCopy)
        assertNull(OverlayResult(raw).fullCopy)
        assertNull(OverlayResult("").primaryCopy)
    }
}
