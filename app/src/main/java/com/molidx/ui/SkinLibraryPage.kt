package com.molidx.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.molidx.R
import com.molidx.data.*
import com.molidx.overlay.*
import java.io.File
import kotlinx.coroutines.*

private val commands = SkinCommands()

@Composable
internal fun SkinHint(text: String) {
    Text(text, fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SkinThumb(entry: SkinEntry, refresh: Int) {
    val image = when (entry.id) {
        SkinLibrary.BUILTIN_JASMINE -> R.drawable.skin_jasmine
        SkinLibrary.BUILTIN_CLASSIC -> R.drawable.skin_classic
        SkinLibrary.BUILTIN_LAYERED -> R.drawable.skin_layered
        SkinLibrary.BUILTIN_DEW -> R.drawable.skin_dew
        else -> null
    }
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(JasmineMint), contentAlignment = Alignment.Center) {
        if (image != null) Image(painterResource(image), null, Modifier.fillMaxSize())
        else {
            val dir = LocalContext.current.filesDir
            val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry.fileName, refresh) {
                value = withContext(Dispatchers.IO) {
                    val name = entry.fileName
                    if (!name.startsWith("pet-") || File(name).name != name) return@withContext null
                    val file = File(dir, "$name.png")
                    if (!file.isFile) return@withContext null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, opts)
                    if (opts.outWidth !in 1..512 || opts.outHeight !in 1..512) return@withContext null
                    opts.inJustDecodeBounds = false
                    opts.inSampleSize = 1
                    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 192) opts.inSampleSize *= 2
                    BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
                }
            }
            icon?.let { Image(it, null, Modifier.fillMaxSize()) }
                ?: Text(entry.name.take(1), color = JasmineGreen, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        }
    }
}

@Composable
private fun SkinRow(entry: SkinEntry, current: Boolean, refresh: Int, details: () -> Unit,
                    select: () -> Unit, favorite: (() -> Unit)? = null) {
    val available = !entry.requiresCore || CubismBackend.available
    Card(Modifier.fillMaxWidth().clickable(onClick = details)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkinThumb(entry, refresh)
            Column(Modifier.weight(1f)) {
                Text(entry.displayName(CubismBackend.available), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                SkinHint(when {
                    !available -> "已保留 · 需 Core 版"
                    current -> "使用中 · 点击查看详情"
                    entry.isBuiltin -> "内置 · 预览与详情"
                    else -> "Live2D · ${entry.sizeBytes / 1024} KiB"
                })
            }
            if (favorite != null) TextButton(onClick = favorite, modifier = Modifier.size(48.dp).semantics {
                contentDescription = if (entry.favorite) "取消收藏" else "收藏"
            },
                contentPadding = PaddingValues(0.dp)) {
                Text(if (entry.favorite) "★" else "☆", fontSize = 22.sp)
            }
            if (current || !available) TextButton(onClick = details) { Text("详情") }
            else OutlinedButton(onClick = select) { Text("使用") }
        }
    }
}

@Composable
internal fun SkinLibraryPage(library: SkinLibrary, store: SkinLibraryStore) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var builtin by remember { mutableStateOf(true) }
    var order by remember { mutableStateOf(SkinOrder.FAVORITES) }
    var page by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var quota by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(store.startupNotice.orEmpty()) }
    var checking by remember { mutableStateOf(false) }
    val current = library.entry(library.currentSkinId)
    val entries = remember(library.skins, builtin, order) { library.catalog(builtin, order) }
    val last = (entries.size - 1).coerceAtLeast(0) / SKINS_PER_PAGE
    val index = page.coerceAtMost(last)
    val used = store.usedBytes()
    fun use(entry: SkinEntry) = scope.launch {
        result = if (commands.run { store.select(entry.id) }) "已切换：${store.displayName(entry)}" else "切换失败，请检查文件或引擎。"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("当前使用", fontWeight = FontWeight.Bold)
        if (current != null) {
            val fallback = current.requiresCore && !CubismBackend.available
            val active = if (fallback) library.entry(SkinLibrary.BUILTIN_LAYERED) ?: current else current
            SkinRow(active, true, refresh, { selected = active.id }, {})
            if (fallback) SkinHint("已记住「${current.name}」。轻量版暂时使用动态露铃。")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (CubismBackend.available) ImportSkin(store) { result = it }
            TextButton(onClick = { quota = true }) { Text("调整配额") }
            if (CubismBackend.available) TextButton(enabled = !checking, onClick = {
                checking = true
                scope.launch {
                    try {
                        result = withContext(Dispatchers.IO) { SkinLoad.serialized { checkDewCore(context) } }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { result = "内置引擎自检失败，请检查安装包与设备兼容性。" }
                    catch (_: LinkageError) { result = "无法加载 Core，请使用 ARM64 设备。" }
                    finally { checking = false }
                }
            }) { Text(if (checking) "检查中…" else "内置引擎自检") }
        }
        SkinHint("已用 ${used / 1024} KiB · 剩余 ${(library.quotaBytes - used).coerceAtLeast(0) / MIB} MiB · 配额 ${library.quotaBytes / MIB} MiB")
        SkinHint(if (CubismBackend.available) "标准 Live2D ZIP，最大 32 MiB。导入通过试绘后自动切换。"
            else "轻量版保留外部皮肤。导入或运行外部 Live2D 需要 Core 版。")
        if (result.isNotBlank()) Text(result, fontSize = 13.sp, color = JasmineGreen)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(builtin, { builtin = true; page = 0 }, { Text("内置皮肤") })
            FilterChip(!builtin, { builtin = false; page = 0 }, { Text("我的皮肤 · ${library.skins.count { !it.isBuiltin }}") })
        }
        if (entries.isEmpty()) SkinHint("还没有自制皮肤。导入后可在此预览、收藏和分享。")
        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinOrder.entries.forEach { sort ->
                FilterChip(order == sort, { order = sort; page = 0 }, { Text(sort.label) })
            }
        }
        // The settings host already scrolls. Paging bounds thumbnail memory without an unbounded nested list.
        entries.drop(index * SKINS_PER_PAGE).take(SKINS_PER_PAGE).forEach { entry ->
            key(entry.id, entry.fileName) {
                SkinRow(entry, entry.id == library.currentSkinId, refresh, { selected = entry.id }, { use(entry) }) {
                    scope.launch { if (!commands.run { store.toggleFavorite(entry.id) }) result = "收藏保存失败。" }
                }
            }
        }
        if (last > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = index > 0, onClick = { page = index - 1 }) { Text("上一页") }
            Text("${index + 1} / ${last + 1}")
            TextButton(enabled = index < last, onClick = { page = index + 1 }) { Text("下一页") }
        }
        OutlinedButton(onClick = { selected = SkinLibrary.BUILTIN_JASMINE }, modifier = Modifier.fillMaxWidth()) {
            Text("小茉莉 · 试播新动作")
        }
    }
    selected?.let { id -> library.entry(id)?.let { entry ->
        key(id, entry.fileName) {
            SkinDetail(entry, library.currentSkinId == id, store, { refresh++ }, { selected = null })
        }
    } }
    if (quota) EditSkinText("调整配额（16–4096 MiB）", (library.quotaBytes / MIB).toString(), true, { quota = false }) {
        it.toIntOrNull()?.let(store::setQuotaMiB) == true
    }
}

@Composable
private fun EditSkinText(title: String, initial: String, numeric: Boolean, close: () -> Unit, save: (String) -> Boolean) {
    var text by remember { mutableStateOf(initial) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column {
            OutlinedTextField(text, { if (it.length <= 80) text = it; failed = false }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text))
            if (failed) SkinHint(if (numeric) "请检查额度范围，不能小于已用空间。" else "名称无效或保存失败。")
        }
    }, confirmButton = {
        TextButton(enabled = !saving && text.isNotBlank(), onClick = {
            val value = text.trim()
            saving = true
            scope.launch {
                if (commands.run { save(value) }) close() else failed = true
                saving = false
            }
        }) { Text("保存") }
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } })
}

@Composable
private fun SkinPreview(entry: SkinEntry) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.CREATED,
    )
    if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return
    var preview by remember { mutableStateOf<JasmineView?>(null) }
    var failed by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<PetMotion?>(null) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (failed) {
            SkinHint("预览加载失败，请执行皮肤自检。")
            return@Column
        }
        AndroidView(
            factory = { context ->
                JasmineView(context).apply {
                    onPreviewFailure = { failed = true }
                    selectSkin(entry.id != SkinLibrary.BUILTIN_CLASSIC, entry.renderModel)
                    petMode = true
                    preview = this
                }
            },
            onReset = null,
            onRelease = { it.petMode = false; it.onPreviewFailure = null; preview = null },
            modifier = Modifier.size(190.dp),
        )
        SkinHint("轻触或拖动试互动，不改变桌宠。")
        if (entry.id == SkinLibrary.BUILTIN_JASMINE) {
            PetMotion.entries.drop(5).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { motion ->
                        TextButton(onClick = { last = motion; preview?.previewMotion(motion) },
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 1.dp)) {
                            Text(motion.label, fontSize = 12.sp, fontWeight = if (motion == last) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkinDetail(entry: SkinEntry, current: Boolean, store: SkinLibraryStore, refresh: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val available = !entry.requiresCore || CubismBackend.available
    var showPreview by remember { mutableStateOf(available && entry.isBuiltin) }
    suspend fun checkSkin(openAfter: Boolean) {
        checking = true
        showPreview = false
        result = "正在检查此皮肤…"
        try {
            result = withContext(Dispatchers.IO) {
                SkinLoad.serialized {
                    val report = probeSkin(context, entry)
                    if (entry.requiresCore) store.refreshThumbnail(entry)
                    report
                }
            }
            refresh()
            showPreview = openAfter && available
        } catch (e: CancellationException) { throw e }
        catch (e: IllegalArgumentException) { result = e.message ?: "模型不兼容，请检查资源。" }
        catch (_: Exception) { result = "读取失败，请重新导入完整皮肤包。" }
        catch (_: LinkageError) { result = "无法加载 Core，请检查设备架构。" }
        finally { checking = false }
    }
    // Legacy archives have no PNG. Backfill only when explicitly opened, never while scrolling.
    LaunchedEffect(entry.fileName) {
        if (available && entry.requiresCore) {
            if (withContext(Dispatchers.IO) { File(context.filesDir, "${entry.fileName}.png").isFile }) {
                showPreview = true
            } else checkSkin(openAfter = true)
        }
    }
    AlertDialog(onDismissRequest = close, title = {
        Text(store.displayName(entry), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showPreview) SkinPreview(entry)
            if (!available) SkinHint("轻量版不能试绘外部模型，请使用 Core ARM64 版。")
            if (available && !showPreview && !checking) {
                TextButton(onClick = { showPreview = true }) { Text("重新预览") }
            }
            if (!entry.isBuiltin) {
                SkinHint("Live2D · ${entry.sizeBytes / 1024} KiB · ${entry.version.ifBlank { "未标注版本" }}")
                SkinHint("作者：${entry.author.ifBlank { "未标注" }}")
                if (entry.description.isNotBlank()) SkinHint(entry.description)
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(enabled = !checking, onClick = {
                    scope.launch { checkSkin(openAfter = false) }
                }) { Text(if (current) "当前皮肤自检" else "此皮肤自检") }
                if (!entry.isBuiltin) {
                    TextButton(onClick = { editing = true }) { Text("重命名") }
                    TextButton(enabled = !checking, onClick = { deleting = true }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            }
            if (result.isNotBlank()) SkinHint(result)
            if (!entry.isBuiltin) ExportSkin(entry)
        }
    }, confirmButton = {
        if (!current && available) TextButton(enabled = !checking, onClick = {
            scope.launch {
                if (commands.run { store.select(entry.id) }) close() else result = "无法切换，请检查模型文件。"
            }
        }) { Text("使用此皮肤") }
    }, dismissButton = { TextButton(onClick = close) { Text("关闭") } })
    if (editing) EditSkinText("重命名", entry.name, false, { editing = false }) { store.rename(entry.id, it) }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除皮肤？") }, text = {
        val fallback = if (current) "将切回「${SkinLibrary.JASMINE_NAME}」。" else ""
        Text("仅删除应用内「${entry.name}」副本，原文件不变。$fallback")
    }, confirmButton = {
        TextButton(onClick = {
            deleting = false
            scope.launch {
                if (commands.run { store.remove(entry.id) }) close() else result = "删除失败，已保留原皮肤。"
            }
        }) { Text("删除") }
    }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
}
