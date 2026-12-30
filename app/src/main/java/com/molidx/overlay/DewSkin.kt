package com.molidx.overlay

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import com.molidx.R
import kotlin.math.min

/** Artwork coordinates refer to the 512 × 512 art/dew.svg canvas, not screen pixels. */
internal class DewSkin(resources: Resources) {
    val rig = PetRig()
    private val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val blush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x72ff7080 }
    private class Layer(resources: Resources, id: Int, val x: Float, val y: Float) {
        val image = BitmapFactory.decodeResource(resources, id)
    }

    private val tail = Layer(resources, R.drawable.dew_tail, 22f, 116f)
    private val body = Layer(resources, R.drawable.dew_body, 144f, 280f)
    private val arm = Layer(resources, R.drawable.dew_arm, 134f, 303f)
    private val bell = Layer(resources, R.drawable.dew_bell, 232f, 326f)
    private val sprout = Layer(resources, R.drawable.dew_sprout, 205f, 3f)
    private val head = Layer(resources, R.drawable.dew_head, 89f, 43f)
    private val eye = Layer(resources, R.drawable.dew_eye, 148f, 182f)
    private val closed = Layer(resources, R.drawable.dew_closed, 152f, 210f)
    private val smile = Layer(resources, R.drawable.dew_smile, 230f, 255f)
    private val mouth = Layer(resources, R.drawable.dew_mouth, 230f, 248f)
    private val fringe = Layer(resources, R.drawable.dew_fringe, 80f, 38f)
    private val flower = Layer(resources, R.drawable.dew_flower, 284f, 46f)

    private fun Canvas.layer(part: Layer) = drawBitmap(part.image, part.x, part.y, ink)
    private inline fun Canvas.transformed(block: Canvas.() -> Unit) {
        save()
        block()
        restore()
    }

    private inline fun Canvas.pair(block: Canvas.(Float) -> Unit) {
        block(1f)
        transformed {
            scale(-1f, 1f, 256f, 256f)
            block(-1f)
        }
    }

    fun draw(canvas: Canvas, w: Int, h: Int, pressed: Float, motion: PetMotion, now: Long) = with(canvas) {
        rig.update(now, motion)
        val k = min(w, h) / 512f * 0.92f * pressed
        // View size can differ from the backing canvas for a Compose preview.
        save()
        translate(w / 2f, h / 2f)
        scale(k, k)
        translate(-256f, -256f)
        val rise = -5f * rig.breath + 9f * rig.bounce
        val drift = (1.2f * rig.tilt + 9f * rig.sway).coerceIn(-13f, 13f)
        transformed {
            translate(0f, rise)
            rotate(rig.tilt, 256f, 281f)
            pair { side ->
                transformed {
                    rotate(side * drift + 4f * rig.breath, 127f, 155f)
                    layer(tail)
                }
            }
        }
        transformed {
            scale(1f + rig.breath * 0.012f, 1f - rise / 180f, 256f, 472f)
            layer(body)
            if (rig.rubbing == 0f) arms()
            transformed {
                rotate(drift * 1.5f, 256f, 330f)
                layer(bell)
            }
        }
        translate(0f, rise)
        rotate(rig.tilt, 256f, 281f)
        transformed {
            rotate(-drift * 0.7f + rig.breath * 5f, 255f, 60f)
            layer(sprout)
        }
        layer(head)
        pair {
            if (rig.eyes < 0.16f) layer(closed) else transformed {
                scale(1f, rig.eyes, 198f, 228f)
                layer(eye)
            }
            if (motion.blush && !rig.speaking) drawOval(146f, 246f, 202f, 270f, blush)
        }
        if (rig.mouth < 0.12f) layer(smile) else transformed {
            scale(0.85f + rig.mouth * 0.15f, rig.mouth, 256f, 265f)
            layer(mouth)
        }
        transformed {
            rotate(rig.sway * 2.8f, 256f, 86f)
            layer(fringe)
            rotate(drift * 0.48f, 350f, 108f)
            layer(flower)
        }
        if (rig.rubbing > 0f) arms()
        restore()
    }

    private fun Canvas.arms() = pair {
        transformed {
            rotate(4f * rig.breath + 140f * rig.rubbing, 202f, 315f)
            layer(arm)
        }
    }
}
