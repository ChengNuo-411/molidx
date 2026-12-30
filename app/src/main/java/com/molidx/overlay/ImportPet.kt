package com.molidx.overlay

import android.content.Context
import android.net.Uri
import java.io.File

/** Copy to a staging ZIP. The old selection is untouched if copying or validation fails. */
internal fun stageModel(context: Context, uri: Uri): String {
    val file = File.createTempFile("pet-staging-", ".zip", context.filesDir)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { out ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 32L * 1024 * 1024)
                    out.write(buffer, 0, count)
                }
            }
        }
        requireNotNull(CubismBackend.load(context, file.name)).close()
        return file.name
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}
