package com.molidx.overlay

/** Only packaged models can resolve paths against the APK assets. */
internal enum class BuiltinModel(val key: String, val stem: String) {
    DEW("dew", "Dew"),
    JASMINE("jasmine", "Jasmine");

    val manifest = "$stem.model3.json"
    val mesh = "$key-mesh.json"
    val tracks = "$key-tracks.json"
    val defaultAtlas = "$stem.2048/texture_00.png"

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key }
    }
}
