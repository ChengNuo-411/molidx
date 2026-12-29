package com.molidx.capture

import android.icu.text.BreakIterator
import java.util.Locale

/**
 * 使用 Android 自带的 ICU 词典分词。
 * 相比字符滑窗，它能把「实验室」「离心机」这类词整体切出，
 * 不会产生「险包坐」「包坐牢」这样的半截碎片。
 */
object WordSegmenter {
    fun segment(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return runCatching {
            val iterator = BreakIterator.getWordInstance(Locale.SIMPLIFIED_CHINESE)
            iterator.setText(text)
            val out = ArrayList<String>()
            var start = iterator.first()
            var end = iterator.next()
            while (end != BreakIterator.DONE) {
                out.add(text.substring(start, end))
                start = end
                end = iterator.next()
            }
            out
        }.getOrDefault(emptyList())
    }
}
