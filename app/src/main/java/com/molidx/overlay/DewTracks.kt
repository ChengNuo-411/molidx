package com.molidx.overlay

import org.json.JSONArray
import org.json.JSONObject

/** 30 fps samples. Hello once, then Idle. Original Dew files omit the frame counts. */
internal class DewTracks(json: String) {
    private val ids: IntArray
    private val frames: Array<FloatArray>
    private val intro: Int
    private val loop: Int
    private var start = -1L
    private val actions: Map<String, Array<FloatArray>>
    private var previous = PetMotion.IDLE
    private var active: Playback? = null
    private var outgoing: Playback? = null
    private var changedAt = 0L
    private var lastSpoken = -1000L

    init {
        val obj = JSONObject(json)
        val names = obj.getJSONArray("ids")
        ids = IntArray(names.length()) { Control.valueOf(names.getString(it)).ordinal }
        val rows = obj.getJSONArray("frames")
        intro = obj.optInt("intro", 60)
        loop = obj.optInt("loop", 120)
        require(intro >= 0 && loop > 0 && rows.length() - intro == loop)
        frames = decode(rows)
        val clips = obj.optJSONObject("actions")
        actions = if (clips == null) emptyMap() else clips.keys().asSequence().associateWith {
            decode(clips.getJSONArray(it))
        }
    }

    private fun decode(rows: JSONArray): Array<FloatArray> {
        require(rows.length() > 0)
        return Array(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            require(row.length() == ids.size)
            FloatArray(ids.size) { row.getDouble(it).toFloat() }
        }
    }

    fun wink(now: Long) {
        val clip = actions["WINK"] ?: return
        if (previous == PetMotion.IDLE && active?.alive(now) != true) {
            active = Playback(clip, now, clip.size * 1000L / 30)
        }
    }

    // A moving outgoing pose avoids freezing the character during an interruption.
    private class Playback(val clip: Array<FloatArray>, val start: Long, val duration: Long) {
        fun alive(now: Long) = now - start in 0 until duration
    }

    fun apply(now: Long, params: PetParameters, weight: Float, motion: PetMotion = PetMotion.IDLE, speaking: Boolean = false) {
        if (start < 0) start = now
        val tick = (now - start).coerceAtLeast(0) * 30
        val index = tick / 1000
        val i = if (index < intro) index.toInt() else intro + ((index - intro) % loop).toInt()
        val next = if (i == frames.lastIndex) intro else i + 1
        val t = (tick % 1000) * 0.001f
        if (actions.isEmpty()) {
            // Dew uses procedural gestures and a weighted idle track.
            if (!speaking) blend(params, frames[i], frames[next], t, weight)
            return
        }

        val mouth = params[Control.ParamMouthOpenY]
        val form = params[Control.ParamMouthForm]
        // Always sample the same running idle clock underneath gestures. Never fade
        // through the unrelated procedural pose, even when a reply starts mid-action.
        blend(params, frames[i], frames[next], t, 1f)
        bridgeRest(params, index, i, t)
        if (motion != previous) {
            previous = motion
            outgoing = active?.takeIf { it.alive(now) }
            changedAt = now
            active = actions[motion.name]?.let { Playback(it, now, motion.holdMs) }
        }
        val tail = outgoing
        if (tail != null) {
            val fade = 1f - ease(now - changedAt, 320f)
            if (fade > 0f && tail.alive(now)) sample(tail, now, params, fade) else outgoing = null
        }
        val current = active
        if (current != null) {
            if (current.alive(now)) sample(current, now, params, 1f) else active = null
        }
        params.addJasmineMotion()
        if (speaking) {
            lastSpoken = now
            params.values[Control.ParamMouthOpenY.ordinal] = mouth
            params.values[Control.ParamMouthForm.ordinal] = form
        } else if (now - lastSpoken < 160L) {
            params.values[Control.ParamMouthOpenY.ordinal] *= ease(now - lastSpoken, 160f)
        }
    }

    // Hello and Idle both ease to the exact same still pose. Round off that stop
    // with a short quadratic bridge, retaining the original clock and loop duration.
    private fun bridgeRest(params: PetParameters, index: Long, i: Int, fraction: Float) {
        val span = 12 // samples on each side of the seam, at 30 fps
        if (intro < span || loop <= 2 * span) return
        val offset = if (i >= frames.size - span) i - frames.size else i - intro
        if (offset !in -span until span) return
        val before = if (index < intro + span) intro - span else frames.size - span
        val a = frames[before]
        val rest = frames[intro]
        val b = frames[intro + span]
        val t = 0.5f + (offset + fraction) / (2f * span)
        val s = 1f - t
        val weight = 16f * s * s * t * t // zero slope at both outer edges
        for (j in ids.indices) {
            val key = ids[j]
            val curve = rest[j] + s * s * (a[j] - rest[j]) + t * t * (b[j] - rest[j])
            params.values[key] += (curve - params.values[key]) * weight
        }
    }

    private fun sample(play: Playback, now: Long, params: PetParameters, weight: Float) {
        val elapsed = now - play.start
        val frame = elapsed.toFloat() * play.clip.lastIndex / play.duration
        val i = frame.toInt()
        val fade = ease(elapsed, 320f) * ease(play.duration - elapsed, 420f)
        blend(params, play.clip[i], play.clip[minOf(i + 1, play.clip.lastIndex)], frame - i, fade * weight)
    }

    private fun ease(ms: Long, duration: Float): Float {
        val t = (ms / duration).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun blend(params: PetParameters, from: FloatArray, to: FloatArray, t: Float, weight: Float) {
        for (j in ids.indices) {
            val target = from[j] + (to[j] - from[j]) * t
            val key = ids[j]
            params.values[key] += (target - params.values[key]) * weight
        }
    }
}
