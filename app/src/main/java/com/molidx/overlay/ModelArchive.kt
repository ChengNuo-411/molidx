package com.molidx.overlay

import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/** Read by name, never unpack a user archive into the filesystem. */
internal class ModelArchive(file: File) : java.io.Closeable {
    private val zip = ZipFile(file)
    val moc: String
    val textures: List<String>

    init {
        try {
            require(file.length() in 1..32L * 1024 * 1024 && zip.size() in 1..256)
            val names = zip.entries().asSequence().map { it.name }.toList()
            require(names.toSet().size == names.size)
            val manifest = names.single { it.endsWith(".model3.json") && !it.startsWith("__MACOSX/") }
            val prefix = manifest.dropLast(manifest.substringAfterLast('/').length)
            val root = JSONObject(read(manifest, 256 * 1024).toString(Charsets.UTF_8))
            require(root.getInt("Version") == 3)
            val refs = root.getJSONObject("FileReferences")
            moc = prefix + refs.getString("Moc")
            require(moc.endsWith(".moc3"))
            val files = refs.getJSONArray("Textures")
            require(files.length() in 1..4)
            textures = List(files.length()) { prefix + files.getString(it) }
            require(textures.all { it.endsWith(".png", true) })
            for (path in textures + moc) {
                require(path in names && path.split('/').none { it == ".." || it.isEmpty() })
            }
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    fun read(path: String, limit: Int = 12 * 1024 * 1024): ByteArray {
        val entry = requireNotNull(zip.getEntry(path))
        require(entry.size in 1..limit.toLong())
        return zip.getInputStream(entry).use { input ->
            val bytes = ByteArray(entry.size.toInt())
            java.io.DataInputStream(input).readFully(bytes)
            require(input.read() == -1)
            bytes
        }
    }

    override fun close() = zip.close()
}
