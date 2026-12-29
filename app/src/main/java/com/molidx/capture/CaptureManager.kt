package com.molidx.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * MediaProjection 截屏管理（技术方案 §3 双击截屏）：
 * - Android 14+ 强制每个 MediaProjection 会话由用户授权，且一个 token 只能创建一个 VirtualDisplay；
 * - 授权成功后立即创建并保活「ImageReader + VirtualDisplay」，但 VirtualDisplay 的 surface
 *   平时置空、不接收任何画面；只有真正截屏时才临时接上 ImageReader 取一帧后立刻断开，
 *   既满足 Android 14+ 复用同一会话不再弹授权，又避免常驻 60fps 录屏耗电/发热/拖慢浮窗动画；
 * - 仅在系统 onStop/服务销毁时释放。截全屏后按框选 Rect 裁剪该区域做本地 OCR，不上传整图。
 */
class CaptureManager(private val context: Context) {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    /** 截屏请求等待的下一帧（仅抓帧瞬间存在） */
    private var pendingFrame: CompletableDeferred<Image?>? = null
    private val mpm: MediaProjectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    fun hasAuthorization(): Boolean = projection != null && virtualDisplay != null

    fun permissionIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ 默认弹窗会让人选“单个应用/整个屏幕”；这里直接请求整屏，避免选错后截不到目标画面
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }

    /** 绑定 Activity 授权结果；必须尽快创建 VirtualDisplay（Android 14+ 限制），之后持续复用 */
    fun attach(resultCode: Int, data: Intent): MediaProjection? {
        release()
        return try {
            val proj = mpm.getMediaProjection(resultCode, data) ?: return null
            projection = proj
            proj.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    release(stopProjection = false)
                    CaptureAuthorization.ready = false
                    com.molidx.overlay.JasmineOverlayService.resetCaptureState()
                    runCatching { (context as? android.app.Service)?.stopSelf() }
                }
            }, mainHandler)
            startVirtualDisplay(proj)
            if (virtualDisplay != null) proj else {
                release()
                null
            }
        } catch (_: Throwable) {
            release()
            null
        }
    }

    /** 创建常驻 VirtualDisplay，但默认不接 Surface；需要截屏时再临时接上 ImageReader */
    private fun startVirtualDisplay(proj: MediaProjection) {
        val display: Display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        if (w <= 0 || h <= 0) return
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ r ->
            val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            val pending = pendingFrame
            if (pending != null && !pending.isCompleted) {
                if (pending.complete(image)) pendingFrame = null else runCatching { image.close() }
            } else {
                runCatching { image.close() }
            }
        }, mainHandler)
        val vd = proj.createVirtualDisplay(
            "molidx_capture", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, mainHandler,
        )
        if (vd == null) {
            runCatching { reader.close() }
            return
        }
        imageReader = reader
        virtualDisplay = vd
        // 平时不接收画面：省电、降热、不抢主线程/GPU 带宽
        runCatching { vd.setSurface(null) }
    }

    /** 抓取当前最新一帧屏幕并裁剪出 rect 区域；失败返回 null */
    suspend fun captureRegion(rect: RectF): Bitmap? {
        if (projection == null || virtualDisplay == null) return null
        val image = withContext(Dispatchers.Main) { grabFreshFrame() } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val full = copyImageToBitmap(image) ?: return@withContext null
                try {
                    val left = rect.left.toInt().coerceIn(0, full.width - 1)
                    val top = rect.top.toInt().coerceIn(0, full.height - 1)
                    val right = rect.right.toInt().coerceIn(left + 1, full.width)
                    val bottom = rect.bottom.toInt().coerceIn(top + 1, full.height)
                    val cropped = Bitmap.createBitmap(full, left, top, right - left, bottom - top)
                    if (cropped !== full) full.recycle()
                    cropped
                } catch (_: Throwable) {
                    runCatching { full.recycle() }
                    null
                }
            } finally {
                runCatching { image.close() }
            }
        }
    }

    /** 临时把 ImageReader 接到 VirtualDisplay 上，拿到下一帧后立刻断开 */
    private suspend fun grabFreshFrame(): Image? {
        val vd = virtualDisplay ?: return null
        val reader = imageReader ?: return null
        // 丢弃旧帧，确保截到的是当前画面
        while (true) {
            val stale = runCatching { reader.acquireLatestImage() }.getOrNull() ?: break
            runCatching { stale.close() }
        }
        val deferred = CompletableDeferred<Image?>()
        pendingFrame = deferred
        val attached = runCatching { vd.setSurface(reader.surface) }.isSuccess
        if (!attached) {
            if (pendingFrame === deferred) pendingFrame = null
            return null
        }
        return try {
            withTimeoutOrNull(800L) { deferred.await() }
        } finally {
            runCatching { vd.setSurface(null) }
            if (pendingFrame === deferred) pendingFrame = null
        }
    }

    private fun copyImageToBitmap(image: Image): Bitmap? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            buffer.rewind()
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val padded = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888,
            )
            padded.copyPixelsFromBuffer(buffer)
            val full = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            if (full !== padded) padded.recycle()
            full
        } catch (_: Throwable) {
            null
        }
    }

    /** 释放 MediaProjection 会话（系统撤销或服务销毁时调用） */
    fun release(stopProjection: Boolean = true) {
        pendingFrame?.let { if (!it.isCompleted) it.complete(null) }
        pendingFrame = null
        val vd = virtualDisplay
        virtualDisplay = null
        val reader = imageReader
        imageReader = null
        val proj = projection
        projection = null
        runCatching { vd?.setSurface(null) }
        runCatching { vd?.release() }
        runCatching { reader?.close() }
        if (stopProjection) runCatching { proj?.stop() }
    }
}
