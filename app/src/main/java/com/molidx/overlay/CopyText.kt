package com.molidx.overlay

import com.molidx.shared.SolveResultParser

/** 复制以模型返回或会话保存的文本为准，不从公式画布或选区反推原文。 */
internal fun String.copyableText(): String? = takeIf { it.isNotBlank() }

internal enum class ResultMode { PLAIN, SOLVING, SOLVED }

internal data class OverlayResult(val text: String, val mode: ResultMode = ResultMode.PLAIN) {
    val parsed = if (mode == ResultMode.SOLVED) SolveResultParser.parse(text) else null

    val primaryCopy: String? = when (mode) {
        ResultMode.PLAIN -> text.copyableText()
        ResultMode.SOLVING -> null // 可能仍是加载提示，或尚未收到完整的解析分隔符
        ResultMode.SOLVED -> parsed?.answer?.copyableText()
    }

    val fullCopy: String? = if (parsed?.solution != null) text else null
}
