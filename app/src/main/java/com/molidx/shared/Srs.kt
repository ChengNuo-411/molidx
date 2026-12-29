package com.molidx.shared

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.round

/** 简化 SM-2 间隔重复：逐条移植自扩展 lib/srs.js（含 pyRound「四舍六入五成双」） */
object Srs {
    /** 对齐扩展 lib/srs.js 的每日复习上限 */
    const val REVIEW_DAILY_LIMIT = 20

    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    fun todayStr(): String = LocalDate.now().format(fmt)

    fun parseDate(dateStr: String): LocalDate? = try {
        LocalDate.parse(dateStr, fmt)
    } catch (_: Exception) {
        null
    }

    /** 日期字符串加 n 天，按本地日期计算，避免时区漂移 */
    fun addDays(dateStr: String, days: Int): String {
        val d = parseDate(dateStr) ?: LocalDate.now()
        return d.plusDays(days.toLong()).format(fmt)
    }

    /** 与 Python round() 一致的「四舍六入五成双」 */
    fun pyRound(x: Double): Double {
        val f = floor(x)
        val diff = x - f
        if (kotlin.math.abs(diff - 0.5) < 1e-9) return if (f.toLong() % 2L == 0L) f else f + 1
        return round(x)
    }

    fun defaultReview(today: String = todayStr()): Review =
        Review(ease = 2.5, interval = 0, repetitions = 0, due = today, lastReview = null)

    /** 输入当前 review 与评分 0~5，返回更新后的 review（不修改入参） */
    fun reviewCard(review: Review, quality: Int, today: String = todayStr()): Review {
        val q = quality.coerceIn(0, 5)
        var ease = review.ease
        var interval = review.interval
        var repetitions = review.repetitions

        if (q >= 3) {
            interval = when (repetitions) {
                0 -> 1
                1 -> 6
                else -> pyRound(interval * ease).toInt()
            }
            repetitions += 1
        } else {
            repetitions = 0
            interval = 1
        }

        val delta = 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)
        ease = (ease + delta).coerceAtLeast(1.3)
        // 保留 4 位小数，对齐 JS Number(ease.toFixed(4))
        ease = (kotlin.math.round(ease * 10000.0) / 10000.0)

        return Review(
            ease = ease,
            interval = interval,
            repetitions = repetitions,
            due = addDays(today, interval),
            lastReview = today,
        )
    }

    /** 今日复习队列：due <= 今天，按 due 升序，默认上限 20 张 */
    fun dueToday(cards: List<Card>, today: String = todayStr(), limit: Int = 20): List<Card> {
        return cards
            .filter { it.review.due <= today }
            .sortedWith(compareBy<Card> { it.review.due }.thenBy { it.createdAt })
            .take(limit.coerceAtLeast(0))
    }
}
