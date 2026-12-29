package com.molidx.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordRankerTest {
    @Test
    fun techTermsRankFirst() {
        val text = "求函数极限，洛必达法则与泰勒展开"
        val terms = WordRanker.rank(text)
        assertFalse(terms.isEmpty())
        assertTrue(terms.size <= 8)
        assertTrue(terms.contains("函数"))
        assertTrue(terms.contains("极限"))
        assertTrue(terms.take(3).any { it == "洛必达法则" || it == "泰勒展开" })
        // 每个候选都必须来自选区文本本身
        terms.forEach { assertTrue("'$it' 不在选区文本内", text.contains(it)) }
    }

    @Test
    fun englishAndModelsAreKept() {
        val text = "Transformer attention 与 V81浮士德"
        val terms = WordRanker.rank(text)
        assertTrue(terms.contains("Transformer"))
        assertTrue(terms.contains("attention"))
        assertTrue(terms.contains("V81"))
    }

    @Test
    fun segmentedWordsAvoidJunkFragments() {
        val text = "但是前几天看实验室是离心机还是啥 好像也是这个数字"
        val segments = listOf("但是", "前", "几天", "看", "实验室", "是", "离心机", "还是", "啥", "好像", "也", "这个", "数字")
        val terms = WordRanker.rank(text, 8, segments)
        assertTrue(terms.contains("实验室"))
        assertTrue(terms.contains("离心机"))
        assertTrue(terms.contains("数字"))
        terms.forEach {
            assertTrue("'$it' 不在选区文本内", text.contains(it))
            assertFalse("不应出现半截碎片: $it", it == "验室" || it == "心机" || it == "离心")
        }
    }

    @Test
    fun blankTextHasNoCandidate() {
        assertEquals(emptyList<String>(), WordRanker.rank("   "))
    }

    @Test
    fun chatUiNoiseLinesAreIgnored() {
        val lines = listOf(
            "LV39 大活奔忙 火钳",
            "鹭棚 13:52",
            "还有",
            "关话题",
            "但是前几天看实验室是离心机还是啥",
            "好像也是这个数字",
            "回复",
        )
        assertTrue(WordRanker.isUiNoiseLine("LV39 大活奔忙 火钳"))
        assertTrue(WordRanker.isUiNoiseLine("鹭棚 13:52"))
        assertTrue(WordRanker.isUiNoiseLine("回复"))
        assertFalse(WordRanker.isUiNoiseLine("但是前几天看实验室是离心机还是啥"))
        val seeds = listOf("但是", "前几天", "看", "实验室", "是", "离心机", "还是", "啥", "好像", "也是", "这个", "数字", "奔忙", "火钳")
        val terms = WordRanker.rankFromLines(lines, 8, seeds)
        assertTrue("terms=$terms", terms.contains("实验室"))
        assertTrue("terms=$terms", terms.contains("离心机"))
        assertFalse(terms.any { it.contains("LV") || it == "火钳" || it == "奔忙" || it == "大活" })
    }

    @Test
    fun commentMetaAndNicknamesDoNotBecomeCandidates() {
        val lines = listOf(
            "神奇阳阳呀",
            "3小时前 · 广西 回复",
            "在哪玩，我来品鉴品鉴",
            "4小时前 · 安徽 回复",
            "XXX",
            "5小时前 · 山东 回复",
            "怎么让我们进入心流状态",
        )
        assertTrue(WordRanker.isMetaLine("3小时前 · 广西 回复"))
        assertTrue(WordRanker.isUiNoiseLine("神奇阳阳呀") == false)
        val seeds = listOf("神奇", "阳阳", "小时", "广西", "回复", "在", "哪", "玩", "我", "来", "品鉴", "安徽", "山东", "怎么", "我们", "进入", "心流", "状态")
        val terms = WordRanker.rankFromLines(lines, 8, seeds)
        assertTrue("terms=$terms", terms.contains("品鉴"))
        assertFalse("terms=$terms", terms.any { it == "广西" || it == "回复" || it == "小时" || it == "安徽" || it == "山东" || it == "阳阳" || it == "神奇" })
        terms.forEach { assertTrue("'$it' 不在有效正文内", lines.any { it.contains(it) }) }
    }

    @Test
    fun duplicateCandidatesAreCaseInsensitive() {
        val terms = WordRanker.rank("Transformer transformer TRANSFORMER")
        assertEquals(1, terms.count { it.equals("Transformer", ignoreCase = true) })
        assertEquals(terms.size, terms.map { it.lowercase() }.distinct().size)
    }
}
