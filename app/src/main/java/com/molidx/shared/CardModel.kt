package com.molidx.shared

import com.google.gson.annotations.SerializedName
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/** 概念链接（前置 / 下游 / 其他义项） */
data class LinkTerm(
    @SerializedName("term") val term: String = "",
    @SerializedName("reason") val reason: String = "",
)

/** 来源（Android 端可用无障碍记录当前 App 名 / 网页标题） */
data class CardSource(
    @SerializedName("url") val url: String = "",
    @SerializedName("title") val title: String = "",
)

/** SM-2 复习状态 */
data class Review(
    @SerializedName("ease") val ease: Double = 2.5,
    @SerializedName("interval") val interval: Int = 0,
    @SerializedName("repetitions") val repetitions: Int = 0,
    @SerializedName("due") val due: String = "",
    @SerializedName("last_review") val lastReview: String? = null,
)

/** 卡片模型：字段与扩展 lib/card.js 对齐，用于 Gson 持久化与跨端导入导出 */
data class Card(
    @SerializedName("id") val id: String = UUID.randomUUID().toString(),
    @SerializedName("term") val term: String = "",
    @SerializedName("term_en") val termEn: String = "",
    @SerializedName("domain") val domain: String = "",
    @SerializedName("plain") val plain: String = "",
    @SerializedName("rigorous") val rigorous: String = "",
    @SerializedName("example") val example: String = "",
    @SerializedName("sense") val sense: String = "",
    @SerializedName("senses") val senses: List<LinkTerm> = emptyList(),
    @SerializedName("prereq") val prereq: List<LinkTerm> = emptyList(),
    @SerializedName("downstream") val downstream: List<LinkTerm> = emptyList(),
    @SerializedName("tags") val tags: List<String> = emptyList(),
    @SerializedName("source") val source: CardSource = CardSource(),
    @SerializedName("created_at") val createdAt: String = nowIso(),
    @SerializedName("review") val review: Review = Srs.defaultReview(),
    @SerializedName("notes") val notes: String = "",
)

/** 本地时间 ISO 8601（带时区偏移，如 2026-12-26T15:50:00+08:00） */
fun nowIso(): String {
    val now = OffsetDateTime.now(ZoneId.systemDefault()).withNano(0)
    return now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
}

private val cjkRegex = Regex("[\\u3400-\\u9fff]")
private val acronymRegex = Regex("^[A-Z][A-Z0-9-]{1,9}$")
private val symbolNoiseRegex = Regex("[\\d\\s.,;:!?，。；：！？、（）()\\[\\]【】\"'“”‘’\\-—_/\\\\]+")

/** 判断选中文本是否像一个可查询的术语：1~30 字且不是纯数字/纯符号 */
fun isTermLike(text: String?): Boolean {
    val t = (text ?: "").trim()
    if (t.length !in 1..30) return false
    return t.replace(symbolNoiseRegex, "").length >= 1
}

fun isAcronym(s: String?): Boolean = acronymRegex.matches((s ?: "").trim())

fun looksEnglish(s: String?): Boolean {
    val t = (s ?: "").trim()
    return Regex("[A-Za-z]").containsMatchIn(t) && !cjkRegex.containsMatchIn(t)
}

fun englishWarnings(card: Card, inputTerm: String?): List<String> {
    val w = mutableListOf<String>()
    val en = card.termEn
    if (en.isBlank()) w.add("英文翻译为空，建议点「再查一次」")
    else if (isAcronym(en)) w.add("英语名仍是大写缩写，建议再查一次补全英文全称")
    if (looksEnglish(inputTerm) && !cjkRegex.containsMatchIn(card.term)) {
        w.add("缺少对应的中文译名，建议再查一次")
    }
    return w
}

private fun str(obj: JSONObject?, key: String): String =
    try {
        (obj?.opt(key) as? String)?.trim() ?: ""
    } catch (_: Exception) {
        ""
    }

private fun normLinks(raw: Any?): List<LinkTerm> {
    if (raw !is JSONArray) return emptyList()
    val out = mutableListOf<LinkTerm>()
    for (i in 0 until raw.length()) {
        val item = raw.opt(i)
        var term = ""
        var reason = ""
        when (item) {
            is String -> term = item.trim()
            is JSONObject -> {
                term = str(item, "term")
                reason = str(item, "reason")
            }
        }
        if (term.isNotEmpty()) out.add(LinkTerm(term, reason))
        if (out.size >= 3) break
    }
    return out
}

/** 把模型返回的任意 JSON 结构补全为合法 Card，返回 Pair(card, warnings) */
fun normalizeCard(
    raw: JSONObject,
    term: String?,
    domain: String? = null,
    source: CardSource = CardSource(),
): Pair<Card, List<String>> {
    val warnings = mutableListOf<String>()
    val tags = mutableListOf<String>()
    raw.optJSONArray("tags")?.let { arr ->
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty() && s !in tags) tags.add(s)
        }
    }
    val dom = str(raw, "domain").ifBlank { (domain ?: "").trim() }.ifBlank { "通用百科" }
    if (tags.isEmpty()) tags.add(dom)

    val sense = str(raw, "sense")
    val card = Card(
        id = UUID.randomUUID().toString(),
        term = str(raw, "term").ifBlank { (term ?: "").trim() },
        termEn = str(raw, "term_en"),
        domain = dom,
        plain = str(raw, "plain"),
        rigorous = str(raw, "rigorous"),
        example = str(raw, "example"),
        sense = sense,
        senses = normLinks(raw.opt("senses")).filter { it.term != sense },
        prereq = normLinks(raw.opt("prereq")),
        downstream = normLinks(raw.opt("downstream")),
        tags = tags.take(4),
        source = source,
        createdAt = nowIso(),
        review = Srs.defaultReview(),
        notes = str(raw, "notes"),
    )

    val input = (term ?: "").trim()
    val termEn = if (card.termEn.isEmpty() && looksEnglish(input) && !isAcronym(input)) input else card.termEn
    val finalCard = card.copy(termEn = termEn)

    val textFields = mapOf("plain" to finalCard.plain, "rigorous" to finalCard.rigorous, "example" to finalCard.example)
    for ((k, value) in textFields) {
        if (value.isEmpty()) warnings.add("字段 $k 为空，已补空串")
    }
    for (k in listOf("prereq", "downstream")) {
        val size = if (k == "prereq") finalCard.prereq.size else finalCard.downstream.size
        if (size < 2) warnings.add("字段 $k 少于 2 条")
    }
    for (w in englishWarnings(finalCard, input)) {
        if (w !in warnings) warnings.add(w)
    }
    return finalCard to warnings
}
