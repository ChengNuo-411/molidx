package com.molidx.shared

import android.graphics.Bitmap

/**
 * 对话与视觉解题客户端（桌宠对话 + 双击「解题」共用）：
 * - chat()：多轮对话，注入 DIY 人格 systemPrompt，纯文本回答
 * - solveWithImage()：把裁剪区域图片发给视觉模型，按「答案优先 + 解析折叠」输出
 * 具体协议适配（OpenAI / Responses / Anthropic / Gemini）统一在 LlmClient。
 */
object ChatClient {
    sealed class Result {
        data class Ok(val text: String) : Result()
        data class Err(val message: String) : Result()
    }

    data class Msg(val role: String, val content: String)

    suspend fun chat(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<Msg>,
        apiBase: String = Prompts.API_BASE,
        protocol: ApiProtocol = ApiProtocol.OPENAI,
        onDelta: ((String) -> Unit)? = null,
        reasoningEffort: String? = null,
    ): Result = toResult(
        LlmClient.complete(
            cfg = LlmClient.Cfg(protocol, apiBase, apiKey, model, reasoningEffort = reasoningEffort),
            systemPrompt = systemPrompt,
            history = history.map { LlmClient.Msg(it.role, it.content) },
            onDelta = onDelta,
        ),
    )

    suspend fun solveWithImage(
        apiKey: String,
        model: String,
        bitmap: Bitmap,
        ocrText: String? = null,
        apiBase: String = Prompts.API_BASE,
        protocol: ApiProtocol = ApiProtocol.OPENAI,
        onDelta: ((String) -> Unit)? = null,
        reasoningEffort: String? = null,
    ): Result = toResult(
        LlmClient.complete(
            cfg = LlmClient.Cfg(protocol, apiBase, apiKey, model, reasoningEffort = reasoningEffort),
            systemPrompt = Prompts.SOLVE_SYSTEM_PROMPT,
            history = listOf(LlmClient.Msg("user", buildSolvePrompt(ocrText))),
            image = bitmap,
            onDelta = onDelta,
        ),
    )

    private fun buildSolvePrompt(ocrText: String?): String {
        val ocr = (ocrText ?: "").trim().take(400)
        return if (ocr.isNotEmpty()) "请解答图中这道题，以下是辅助识别到的文字：\n$ocr"
        else "请解答图中这道题，给出分步过程。"
    }

    private fun toResult(r: LlmClient.Result): Result = when (r) {
        is LlmClient.Result.Ok -> Result.Ok(r.text)
        is LlmClient.Result.Err -> Result.Err(r.message)
    }
}
