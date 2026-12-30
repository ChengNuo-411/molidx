package com.molidx.overlay

/** A single projection shared by all meshes and masks for this model’s lifetime. */
internal class CoreViewport(
    neutralMeshes: List<FloatArray>,
    canvasWidth: Float,
    canvasHeight: Float,
    pixelsPerUnit: Float,
    bufferSide: Int,
) {
    private val middle = bufferSide * 0.5f
    private val centerX: Float
    private val centerY: Float
    private val scale: Float

    init {
        require(canvasWidth.isFinite() && canvasWidth > 0f && canvasHeight.isFinite() && canvasHeight > 0f)
        require(pixelsPerUnit.isFinite() && pixelsPerUnit > 0f && bufferSide > 0)
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.POSITIVE_INFINITY
        var top = Float.NEGATIVE_INFINITY
        for (vertices in neutralMeshes) {
            require(vertices.size % 2 == 0)
            for (i in vertices.indices step 2) {
                val x = vertices[i]
                val y = vertices[i + 1]
                require(x.isFinite() && y.isFinite())
                left = minOf(left, x)
                right = maxOf(right, x)
                bottom = minOf(bottom, y)
                top = maxOf(top, y)
            }
        }
        require(right > left && top > bottom) { "模型没有可见的初始网格" }
        // A PSD export can use the upper-left as (0,0), not the center. Measure
        // once in Core coordinates so turning or blinking never pans the camera.
        centerX = (left + right) * 0.5f
        centerY = (bottom + top) * 0.5f
        val canvasSpan = maxOf(canvasWidth, canvasHeight) / pixelsPerUnit
        scale = bufferSide * 0.90f / maxOf(canvasSpan, right - left, top - bottom)
        require(scale.isFinite() && scale > 0f)
    }

    fun project(src: FloatArray, dst: FloatArray) {
        for (i in src.indices step 2) {
            dst[i] = middle + (src[i] - centerX) * scale
            dst[i + 1] = middle - (src[i + 1] - centerY) * scale
        }
    }
}
