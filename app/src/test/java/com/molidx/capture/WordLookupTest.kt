package com.molidx.capture

import com.molidx.AppBus
import com.molidx.shared.WordRanker
import com.molidx.wordLookupResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordLookupTest {
    @Test
    fun recognizerFailureBlankImageAndUiOnlyTextEndInDifferentErrors() = runTest {
        val failure = wordLookupResult(null, { error("private data") }) as AppBus.Event.ExplainResult
        val blank = wordLookupResult(null, { emptyList() }) as AppBus.Event.ExplainResult
        val noise = wordLookupResult(null, { listOf("13:52", "回复") }, { listOf(it) }) as AppBus.Event.ExplainResult
        assertFalse(failure.ok || blank.ok || noise.ok)
        assertTrue(failure.message.contains("识别失败"))
        assertFalse(failure.message.contains("private data"))
        assertTrue(blank.message.contains("未识别到"))
        assertTrue(noise.message.contains("没有可查询的词"))
    }

    @Test(expected = CancellationException::class)
    fun supersededRecognitionIsNotReportedAsAnError() = runTest {
        wordLookupResult(null, { throw CancellationException("new region") })
    }

    @Test
    fun cachedAndRecognizedLinesUseTheSameNoiseFilterAndPreserveText() = runTest {
        val lines = listOf("LV39 大活奔忙 火钳", "离心机", "回复")
        val text = lines.joinToString("\n")
        val cached = wordLookupResult(text, { error("不应再次识别") }, { listOf(it) })
        val fresh = wordLookupResult(null, { lines }, { listOf(it) })
        assertEquals(AppBus.Event.WordCandidates(listOf("离心机"), text), fresh)
        assertEquals(fresh, cached)
    }

    @Test
    fun nicknamePrefixesDoNotSwallowWholeTerms() {
        assertEquals(listOf("UPnP"), WordRanker.rankFromLines(listOf("UPnP"), seeds = listOf("UPnP")))
        assertFalse(WordRanker.isUiNoiseLine("粉丝经济"))
        assertFalse(WordRanker.isUiNoiseLine("作者简介"))
        assertTrue(WordRanker.isUiNoiseLine("管理员 小明"))
        assertTrue(WordRanker.isUiNoiseLine("UP主：茉莉"))
        assertTrue(WordRanker.isUiNoiseLine("LV39大活奔忙"))
    }

    @Test
    fun unusableSeedsAllowOnlyCompletePunctuationDelimitedTerms() {
        val text = "「茉莉」「蟋蟀」".repeat(5)
        val lines = listOf("管理员 小明", text)
        val terms = WordRanker.rankFromLines(lines, seeds = listOf("小明", "茉", "莉", "蟋", "蟀"))
        assertEquals(listOf("茉莉", "蟋蟀"), terms)
    }
}
