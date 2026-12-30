package com.molidx.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** 把用户选择的图片压缩后复制到应用私有目录（不依赖持久 URI 权限），返回绝对路径 */
fun saveBackgroundImage(context: Context, uri: Uri, prefix: String): String? = runCatching {
    val src = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
    val maxDim = 1600f
    val scale = (maxDim / max(src.width, src.height)).coerceAtMost(1f)
    val w = max(1, (src.width * scale).roundToInt())
    val h = max(1, (src.height * scale).roundToInt())
    val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, w, h, true) else src
    val dir = File(context.filesDir, "backgrounds").apply { mkdirs() }
    dir.listFiles()?.filter { it.name.startsWith("${prefix}_") }?.forEach { it.delete() }
    val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    if (bmp !== src) bmp.recycle()
    src.recycle()
    file.absolutePath
}.getOrNull()

@Composable
fun rememberBackgroundImage(path: String): ImageBitmap? {
    val image by produceState<ImageBitmap?>(initialValue = null, path) {
        value = if (path.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }
    return image
}

/**
 * 面板背景：有图片时居中裁剪铺满，再叠一层半透明玻璃渐变保证文字可读；
 * 没有图片时保持原来的玻璃渐变。
 */
@Composable
fun Modifier.panelBackground(path: String, top: Color, bottom: Color): Modifier {
    val bg = rememberBackgroundImage(path)
    return this.drawBehind {
        if (bg != null) {
            val cover = max(size.width / bg.width, size.height / bg.height)
            val dw = (bg.width * cover).roundToInt()
            val dh = (bg.height * cover).roundToInt()
            drawImage(
                image = bg,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bg.width, bg.height),
                dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                dstSize = IntSize(dw, dh),
                filterQuality = FilterQuality.Medium,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        top.copy(alpha = (top.alpha * 0.55f).coerceAtLeast(0.25f)),
                        bottom.copy(alpha = (bottom.alpha * 0.68f).coerceAtLeast(0.30f)),
                    ),
                ),
            )
        } else {
            drawRect(brush = Brush.verticalGradient(listOf(top, bottom)))
        }
    }
}
