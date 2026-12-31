package com.molidx.overlay

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

internal interface PetRenderer {
    fun draw(canvas: Canvas, w: Int, h: Int, pressed: Float, params: PetParameters)
    fun close() {}
}

/** Portable preview, interpolating sampled native canvas vertices with the original atlas. */
internal class MeshPet(assets: AssetManager, model: BuiltinModel) : PetRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pupilClip = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    private val layers: Array<Layer>
    private val size: Float
    private val isDew = model == BuiltinModel.DEW

    init {
        val doc = assets.open(model.mesh).bufferedReader().use { JSONObject(it.readText()) }
        size = doc.optInt("size", 1536).toFloat()
        require(size > 0f)
        val atlas = assets.open(doc.optString("atlas", model.defaultAtlas)).use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }
        val params = doc.getJSONArray("parameters")
        val keys = Array(params.length()) { Control.valueOf(params.getString(it)) }
        val list = doc.getJSONArray("layers")
        layers = Array(list.length()) { Layer(list.getJSONObject(it), atlas, keys, isDew) }
        if (layers.none { it.image === atlas }) atlas.recycle()
        // Jasmine masks are adjacent white/pupil pairs, unlike Dew’s shared eye layer.
        if (!isDew) for (i in layers.indices) {
            val mask = layers[i].mask ?: continue
            require(i > 0 && layers[i - 1].name == mask && layers[i - 1].mask == null)
            layers[i - 1].opensMask = true
        }
    }

    private class Delta(row: JSONArray, controls: Array<Control>) {
        val key = controls[row.getInt(0)]
        val at = row.getDouble(1).toFloat()
        val alpha = row.getDouble(2).toFloat()
        val offsets = row.getJSONArray(3).let { a -> FloatArray(a.length()) { a.getInt(it) * 0.1f } }
    }

    private class Layer(json: JSONObject, atlas: Bitmap, keys: Array<Control>, isDew: Boolean) {
        val name = json.getString("name")
        val mask = if (json.isNull("mask")) null else json.getString("mask").ifBlank { null }
        val clipped = if (isDew) name.startsWith("pupil_") else mask != null
        var opensMask = isDew && name == "white_L"
        val closesMask = if (isDew) name == "pupil_R" else clipped
        val columns = json.getJSONArray("grid").getInt(0)
        val rows = json.getJSONArray("grid").getInt(1)
        val image = json.getJSONArray("texture").let {
            Bitmap.createBitmap(atlas, it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3))
        }
        val base = json.getJSONArray("base").let { v -> FloatArray(v.length()) { v.getDouble(it).toFloat() } }
        val vertices = base.copyOf()
        val alpha = json.getDouble("alpha").toFloat()
        val deltas = json.getJSONArray("changes").let { a -> Array(a.length()) { Delta(a.getJSONArray(it), keys) } }
        val head = isDew && json.optBoolean("head", name !in setOf("body", "arm_L", "arm_R", "bell"))

        fun update(params: PetParameters): Int {
            base.copyInto(vertices)
            var opacity = alpha
            for (delta in deltas) {
                val weight = sampleWeight(delta.key, delta.at, params[delta.key])
                if (weight == 0f) continue
                opacity += delta.alpha * weight
                for (i in delta.offsets.indices) vertices[i] += weight * delta.offsets[i]
            }
            return (opacity.coerceIn(0f, 1f) * 255 + 0.5f).toInt()
        }
    }

    override fun draw(canvas: Canvas, w: Int, h: Int, pressed: Float, params: PetParameters) {
        val scale = min(w, h) * 0.97f * pressed / size
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-size / 2, -size / 2)
        // Jasmine already samples both rotations in canvas coordinates.
        if (isDew) canvas.rotate(params[Control.ParamBodyAngleZ] * 0.6f, 768f, 1296f)
        for (layer in layers) {
            if (layer.opensMask) {
                if (isDew) canvas.saveLayer(240f, 260f, 1320f, 1000f, null)
                else canvas.saveLayer(0f, 0f, size, size, null)
            }
            val alpha = layer.update(params)
            if (alpha > 0) {
                canvas.save()
                if (layer.head) canvas.rotate(params[Control.ParamAngleZ] * 0.7f, 768f, 880f)
                paint.alpha = alpha
                paint.xfermode = if (layer.clipped) pupilClip else null
                canvas.drawBitmapMesh(layer.image, layer.columns, layer.rows, layer.vertices, 0, null, 0, paint)
                canvas.restore()
            }
            if (layer.closesMask) canvas.restore()
        }
        canvas.restore()
    }
}
