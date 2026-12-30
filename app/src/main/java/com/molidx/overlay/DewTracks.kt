package com.molidx.overlay

import org.json.JSONObject

/** 30 fps samples from Dew.can3 plus native solver outputs. Hello once, then Idle. */
internal class DewTracks(json: String) {
    private val ids: IntArray
    private val frames: Array<FloatArray>
    private var start = -1L

    init {
        val obj = JSONObject(json)
        val names = obj.getJSONArray("ids")
        ids = IntArray(names.length()) { Control.valueOf(names.getString(it)).ordinal }
        val rows = obj.getJSONArray("frames")
        require(rows.length() == 180)
        frames = Array(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            FloatArray(ids.size) { row.getDouble(it).toFloat() }
        }
    }

    fun apply(now: Long, params: PetParameters, weight: Float) {
        if (start < 0) start = now
        val tick = (now - start).coerceAtLeast(0) * 30
        val index = tick / 1000
        val i = if (index < 60) index.toInt() else 60 + ((index - 60) % 120).toInt()
        val t = (tick % 1000) * 0.001f
        val from = frames[i]
        val to = frames[if (i == frames.lastIndex) 60 else i + 1]
        for (j in ids.indices) {
            val target = from[j] + (to[j] - from[j]) * t
            val key = ids[j]
            params.values[key] += (target - params.values[key]) * weight
        }
    }
}
