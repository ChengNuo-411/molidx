package com.molidx.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.molidx.data.SkinEntry
import com.molidx.data.SkinInstallResult
import com.molidx.data.SkinLibraryStore
import com.molidx.overlay.SkinLoad
import com.molidx.overlay.exportSkin
import com.molidx.overlay.stageModel
import java.io.File
import kotlinx.coroutines.*

private data class PendingSkin(val stage: String, val previous: SkinEntry)

@Composable
internal fun ImportSkin(store: SkinLibraryStore, report: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<PendingSkin?>(null) }
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(store) {
        onDispose { pending?.let { store.discardStage(it.stage) } }
    }

    fun install(uri: Uri? = null, replace: Boolean = false) {
        if (busy) return
        val previous = pending
        pending = null
        busy = true
        scope.launch {
            var stage = previous?.stage
            try {
                if (uri != null) {
                    report("正在校验并试绘，完成前不会切换皮肤。")
                    withContext(Dispatchers.IO) {
                        SkinLoad.serialized { stage = stageModel(context, uri) }
                    }
                }
                val name = requireNotNull(stage)
                ensureActive()
                val result = withContext(Dispatchers.IO) {
                    store.installStagedModel(name, replaceId = previous?.previous?.id?.takeIf { replace },
                        saveAsNew = previous != null && !replace)
                }
                report(when (result) {
                    is SkinInstallResult.Added -> "已安装并切换：${result.entry.name}"
                    is SkinInstallResult.Duplicate -> "内容相同，已保留原皮肤：${result.entry.name}"
                    is SkinInstallResult.Failed -> result.message
                    is SkinInstallResult.Conflict -> {
                        pending = PendingSkin(name, result.entry)
                        stage = null
                        "请选择如何处理同一标识的皮肤。"
                    }
                })
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                report(e.message ?: "模型格式不兼容，请检查清单和纹理。")
            } catch (_: Exception) {
                report("无法读取模型，请检查 ZIP、可用空间和文件访问权限。")
            } catch (_: LinkageError) {
                report("Core 无法加载，请检查是否为 ARM64 设备。")
            } finally {
                stage?.let { store.discardStage(it) }
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) install(uri)
    }
    OutlinedButton(enabled = !busy, onClick = {
        picker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
    }) { Text(if (busy) "处理中…" else "导入 Live2D ZIP") }
    pending?.let { conflict ->
        fun discard() {
            store.discardStage(conflict.stage)
            pending = null
            report("已取消，原皮肤未改变。")
        }
        AlertDialog(
            onDismissRequest = ::discard,
            title = { Text("已安装相同标识的皮肤") },
            text = { Text("「${conflict.previous.name}」与新包标识相同。更新会替换应用里的旧副本，另存则保留两款。") },
            confirmButton = { TextButton(onClick = { install(replace = true) }) { Text("更新") } },
            dismissButton = { Row {
                TextButton(onClick = ::discard) { Text("取消") }
                TextButton(onClick = { install() }) { Text("另存") }
            } },
        )
    }
}

private fun prepareShare(context: Context, entry: SkinEntry): File {
    require(!entry.isBuiltin && entry.fileName.startsWith("pet-") && File(entry.fileName).name == entry.fileName)
    val dir = File(context.cacheDir, "skin-share").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    dir.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
    val file = File.createTempFile("skin-", ".zip", dir)
    try {
        file.outputStream().buffered().use { exportSkin(File(context.filesDir, entry.fileName), it, entry) }
        return file
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}

@Composable
internal fun ExportSkin(entry: SkinEntry) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    fun export(target: Uri?) {
        if (busy) return
        busy = true
        scope.launch {
            var temp: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val file = prepareShare(context, entry)
                    temp = file
                    if (target != null) {
                        requireNotNull(context.contentResolver.openOutputStream(target, "wt")).use { out ->
                            file.inputStream().use { it.copyTo(out) }
                        }
                    }
                }
                if (target == null) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.skinshare", requireNotNull(temp))
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("skin", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "分享皮肤"))
                    temp = null // The recipient opens this file after the chooser returns.
                    note = "已打开系统分享面板。"
                } else note = "已导出皮肤 ZIP。"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                note = "导出失败，请检查模型资源和目标位置。"
            } finally {
                temp?.delete()
                busy = false
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        if (it != null) export(it)
    }
    Column {
        SkinHint("只导出皮肤资源和公开资料，不含聊天和设置。请确认有权分享。")
        Row {
            TextButton(enabled = !busy, onClick = {
                save.launch(entry.name.filter { it.isLetterOrDigit() || it in "-_ " }.take(60).ifBlank { "skin" } + ".zip")
            }) { Text("导出 ZIP") }
            TextButton(enabled = !busy, onClick = { export(null) }) { Text("分享") }
        }
        if (busy || note.isNotEmpty()) SkinHint(if (busy) "正在生成皮肤包…" else note)
    }
}
