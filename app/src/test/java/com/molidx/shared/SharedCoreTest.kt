package com.molidx.shared

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 与扩展 lib/srs.js、lib/card.js 一致性校验 */
class SharedCoreTest {
    @Test
    fun pyRound_bankersRounding() {
        assertEquals(2.0, Srs.pyRound(2.5), 0.0)
        assertEquals(4.0, Srs.pyRound(3.5), 0.0)
        assertEquals(3.0, Srs.pyRound(2.6), 0.0)
    }

    @Test
    fun reviewCard_qualityHigh_progression() {
        val r0 = Srs.defaultReview("2026-12-28")
        val r1 = Srs.reviewCard(r0, 5, "2026-12-28")
        assertEquals(1, r1.interval)
        assertEquals(1, r1.repetitions)
        assertEquals("2026-12-29", r1.due)
        assertEquals(2.6, r1.ease, 0.0001)

        val r2 = Srs.reviewCard(r1, 5, "2026-12-29")
        assertEquals(6, r2.interval)
        assertEquals("2027-01-04", r2.due)

        val r3 = Srs.reviewCard(r2, 5, "2027-01-04")
        assertEquals(16, r3.interval) // pyRound(6 * 2.7) = 16
    }

    @Test
    fun reviewCard_qualityLow_resets() {
        val r = Srs.reviewCard(Srs.defaultReview("2026-12-28"), 2, "2026-12-28")
        assertEquals(0, r.repetitions)
        assertEquals(1, r.interval)
        assertTrue(r.ease >= 1.3)
    }

    @Test
    fun isTermLike_filtersNoise() {
        assertTrue(isTermLike("熵增"))
        assertTrue(isTermLike("YSZ"))
        assertTrue(isTermLike("Citywalk"))
        assertFalse(isTermLike("12345"))
        assertFalse(isTermLike("。。。！？"))
        assertFalse(isTermLike(""))
    }

    @Test
    fun normalizeCard_fillsDefaults() {
        val raw = JSONObject("""
            {"term":"熵增","term_en":"Entropy Increase","plain":"房间会自己变乱","rigorous":"孤立系统熵不减","example":"不收拾的桌面","prereq":[{"term":"热力学第二定律","reason":"基础"}],"downstream":[],"tags":["物理"]}
        """.trimIndent())
        val (card, warnings) = normalizeCard(raw, "熵增")
        assertEquals("熵增", card.term)
        assertEquals("Entropy Increase", card.termEn)
        assertEquals("通用百科", card.domain) // domain 缺失时兜底
        assertTrue(card.prereq.size == 1)
        assertTrue(warnings.any { it.contains("downstream") })
    }

    @Test
    fun buildUserMessage_truncatesContext() {
        val long = "字".repeat(200)
        val msg = Prompts.buildUserMessage("熵增", long, "物理义项")
        assertTrue(msg.contains("义项：物理义项"))
        assertTrue(msg.length < 200)
    }

    @Test
    fun solveParser_answerFirstAndSolutionSeparate() {
        val raw = "【答案】x = 2\n【解析】移项得 ${'$'}${'$'}x = 2${'$'}${'$'}"
        val p = SolveResultParser.parse(raw)
        assertEquals("x = 2", p.answer)
        assertTrue(p.solution!!.contains("【解析】"))
        assertTrue(p.solution!!.contains("${'$'}${'$'}x = 2${'$'}${'$'}"))
    }

    @Test
    fun solveParser_normalizesDollarDelimiters() {
        assertEquals(
            "设 ${'$'}${'$'}x = 1${'$'}${'$'}，则 ${'$'}${'$'}y = 2${'$'}${'$'}",
            SolveResultParser.normalizeMathDelimiters("设 ${'$'}x = 1${'$'}，则 \\(y = 2\\)"),
        )
        assertEquals(
            "${'$'}${'$'}x${'$'}${'$'} 不变",
            SolveResultParser.normalizeMathDelimiters("${'$'}${'$'}x${'$'}${'$'} 不变"),
        )
    }

    @Test
    fun keyValidation_acceptsCommonProviders() {
        assertEquals(null, LlmClient.keyError("sk-abc123DEF"))
        assertEquals(null, LlmClient.keyError("AIzaSy-abc_123"))
        assertEquals("sk-abc123", LlmClient.normalizeKey(" sk-abc\n123 "))
        assertTrue(LlmClient.keyError("sk-以下选择题")!!.contains("格式不正确"))
        assertTrue(LlmClient.keyError("abc")!!.contains("太短"))
    }

    @Test
    fun providerPresets_coverProtocols() {
        assertTrue(ProviderPresets.all.any { it.protocol == ApiProtocol.OPENAI })
        assertTrue(ProviderPresets.all.any { it.protocol == ApiProtocol.ANTHROPIC })
        assertTrue(ProviderPresets.all.any { it.protocol == ApiProtocol.GEMINI })
        assertEquals("deepseek", ProviderPresets.find("deepseek").id)
        assertTrue(ProviderPresets.find("deepseek").suggestedModels.contains("deepseek-flash"))
        assertTrue(ProviderPresets.find("deepseek").suggestedModels.contains("deepseek-v4-pro"))
        assertFalse(ProviderPresets.find("deepseek").suggestedModels.contains("deepseek-v4.1-flash"))
    }

    @Test
    fun deepSeekModelNames_areNormalizedAndFetchedListIsAuthoritative() {
        assertEquals("deepseek-flash", ProviderPresets.normalizeModel("deepseek", "deepseek-v4.1-flash"))
        assertEquals("deepseek-flash", ProviderPresets.normalizeModel("deepseek", "deepseek-chat"))
        // 其他服务商的自定义模型名不应被改写
        assertEquals("my-custom-model", ProviderPresets.normalizeModel("openai_compat", "my-custom-model"))
        val fetched = listOf("deepseek-flash", "deepseek-v4-pro")
        assertEquals(fetched, ProviderPresets.candidates("deepseek", fetched))
        assertEquals("deepseek-flash", ProviderPresets.pickModel("deepseek", "deepseek-v4.1-flash", fetched))
        assertEquals("deepseek-v4-pro", ProviderPresets.pickModel("deepseek", "deepseek-v4-pro", fetched))
        assertEquals("deepseek-flash", ProviderPresets.pickModel("deepseek", "unknown", fetched))
    }

    @Test
    fun solveAgent_repairsBrokenFormatting() {
        val bad = "**3. 反偏**\n```\n答案：${'$'}${'$'}x=1\n解析：见上\n```"
        assertTrue(SolveAgent.needsRepair(bad))
        val fixed = SolveAgent.sanitizeFormatting(bad)
        assertFalse(fixed.contains("**"))
        assertFalse(fixed.contains("```"))
        assertTrue(fixed.contains("反偏"))
    }

    @Test
    fun thinkingLevels_resolveForDeepSeek() {
        assertEquals("低", Prompts.thinkingLabel("low"))
        assertEquals("自动", Prompts.thinkingLabel("bogus"))
        assertEquals("low", Prompts.resolveThinking("auto", solve = false))
        assertEquals("high", Prompts.resolveThinking("auto", solve = true))
        assertEquals("off", Prompts.resolveThinking("off", solve = true))
        assertEquals("max", Prompts.resolveThinking("max", solve = false))
    }

    @Test
    fun solveAgent_acceptsWellFormedOutput() {
        val good = "【答案】\\( x = 2 \\)\n【解析】移项得 \\( x = 2 \\)"
        val normalized = SolveResultParser.normalizeMathDelimiters(good)
        assertFalse(SolveAgent.needsRepair(normalized))
    }
}
