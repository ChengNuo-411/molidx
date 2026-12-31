package com.molidx.capture

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.molidx.shared.isTermLike
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 本地中文离线 OCR：ML Kit TextRecognition（中文模型随包，不上传整图）。
 * 识别结果按行/词切分为可点击的术语候选列表。
 */
object OcrEngine {
    /** OCR 识别出的一行文字及其在传入位图中的坐标框 */
    data class OcrLine(val text: String, val box: Rect?)

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /** 识别每一行文字并保留行框，便于按行过滤聊天/评论噪声 */
    suspend fun recognizeLines(bitmap: Bitmap): List<OcrLine> = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val lines = visionText.textBlocks
                    .flatMap { it.lines }
                    .mapNotNull { line ->
                        val text = line.text.trim()
                        if (text.isEmpty()) null else OcrLine(text, line.boundingBox)
                    }
                if (cont.isActive) cont.resume(lines)
            }
            .addOnFailureListener { error ->
                if (cont.isActive) cont.resumeWithException(error)
            }
            .addOnCanceledListener {
                if (cont.isActive) cont.resumeWithException(IllegalStateException("OCR task canceled"))
            }
    }

    /** 识别整段文字（保留换行），供解题/段落类解释使用（按需调用，不在截图关键路径上） */
    suspend fun recognizeText(bitmap: Bitmap): String =
        recognizeLines(bitmap).joinToString("\n") { it.text }.trim()

    suspend fun recognize(bitmap: Bitmap): List<String> {
        return recognizeLines(bitmap)
            .flatMap { line ->
                // 先按行取，再按空格/标点切细粒度词组，交由 isTermLike 过滤
                line.text.split(Regex("[\\s,.;:!?，。；：！？、（）()\\[\\]【】]+"))
            }
            .map { it.trim() }
            .filter { isTermLike(it) }
            .distinct()
            .take(30)
    }
}
