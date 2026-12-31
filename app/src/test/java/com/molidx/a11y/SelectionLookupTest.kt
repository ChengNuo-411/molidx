package com.molidx.a11y

import com.molidx.overlay.JasmineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SelectionLookupTest {
    @Test
    fun forwardAndReverseRangesUseUtf16OffsetsAndReturnOnlyTheTerm() {
        val text = "🌸 熵增 茉莉"
        assertEquals("熵增", selectedTerm(text, 2, 6))
        assertEquals("熵增", selectedTerm(text, 6, 2))
        assertEquals("茉莉", selectedTerm(text, text.length, 6))
        assertNull(selectedTerm(text, 1, 4))
        assertNull(selectedTerm(text, 0, 1))
    }

    @Test
    fun fallbackPairsEachRangeWithItsOwnText() {
        assertEquals("离心机", selectedTerm("错误文本", -1, -1, "看离心机", 4, 1))
        assertEquals("熵增", selectedTerm("熵增", 0, 2, "别的词", 0, 3))
        assertEquals("熵增", selectedTerm("熵增", -1, -1, null, 0, 2))
    }

    @Test
    fun caretAndInvalidIndicesNeverReturnTheWholeMessage() {
        assertNull(selectedTerm(null, -1, -1, "私人消息", 2, 2))
        assertNull(selectedTerm("旧选区", 0, 3, "私人消息", 0, 0))
        assertNull(selectedTerm(null, -1, -1, "私人消息", -1, -1))
        assertNull(selectedTerm(null, -1, -1, "私人消息", 0, 8))
        assertNull(selectedTerm("123", 3, 0))
        assertNull(selectedTerm("词".repeat(31), 0, 31))
    }

    @Test
    fun onlyReadOnlyExternalSourcesAndVisibleNonCaptureStatesAreEligible() {
        assertTrue(allowsSelection("chat", "own", false, false))
        assertFalse(allowsSelection(null, "own", false, false))
        assertFalse(allowsSelection("own", "own", false, false))
        assertFalse(allowsSelection("chat", "own", true, false))
        assertFalse(allowsSelection("chat", "own", false, true))
        assertFalse(allowsAutoLookup(false, JasmineState.DEFAULT))
        assertTrue(allowsAutoLookup(true, JasmineState.DEFAULT))
        assertTrue(allowsAutoLookup(true, JasmineState.PET_CHAT))
        assertFalse(allowsAutoLookup(true, JasmineState.GHOST))
        assertFalse(allowsAutoLookup(true, JasmineState.CAPTURE))
        assertFalse(allowsAutoLookup(true, JasmineState.DROPLETS))
    }

    @Test
    fun draggingRestartsDelayAndReleasesBothNodes() = runTest {
        val sent = mutableListOf<String>()
        var released = 0
        val lookup = SelectionDebouncer(this, { true }) { sent.add(it) }
        lookup.submit("离心", { true }) { released++ }
        advanceTimeBy(450)
        lookup.submit("离心机", { true }) { released++ }
        advanceTimeBy(499)
        assertTrue(sent.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("离心机"), sent)
        assertEquals(2, released)
    }

    @Test
    fun cancellationDisabledSwitchOrChangedWindowSuppressPendingRequest() = runTest {
        var enabled = true
        var released = 0
        val lookup = SelectionDebouncer(this, { enabled }) { error("不应发送 $it") }
        lookup.submit("取消", { true }) { released++ }
        advanceTimeBy(100)
        lookup.cancel()
        advanceUntilIdle()
        lookup.submit("切换窗口", { false }) { released++ }
        advanceUntilIdle()
        lookup.submit("关闭设置", { true }) { released++ }
        advanceTimeBy(300)
        enabled = false
        advanceUntilIdle()
        assertEquals(3, released)
    }

    @Test
    fun serviceShutdownReleasesPendingNodeWithoutSending() = runTest {
        val service = Job()
        var released = 0
        val lookup = SelectionDebouncer(CoroutineScope(coroutineContext + service), { true }) { error("不应发送 $it") }
        lookup.submit("服务关闭", { true }) { released++ }
        advanceTimeBy(450)
        service.cancel()
        advanceUntilIdle()
        assertEquals(1, released)
    }
}
