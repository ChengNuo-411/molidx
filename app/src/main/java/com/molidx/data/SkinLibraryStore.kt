package com.molidx.data

import android.content.Context
import android.os.StatFs
import com.molidx.overlay.BuiltinModel
import com.molidx.overlay.CubismBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class SkinEntry(
    val id: String,
    val name: String,
    val type: String,
    val renderModel: String,
    val fileName: String = "",
    val thumbnailPath: String = "",
    val sizeBytes: Long = 0L,
    val importedAt: Long = 0L,
    val favorite: Boolean = false,
    val author: String = "",
    val version: String = "",
    val description: String = "",
    val contentHash: String = "",
    val packageId: String = "",
) {
    val isBuiltin: Boolean get() = type == TYPE_BUILTIN
    val requiresCore: Boolean get() = type == TYPE_LIVE2D

    // 内置名随版本更新，不能用旧库存中缓存的名称判断皮肤身份。
    fun displayName(coreAvailable: Boolean): String = when (id) {
        SkinLibrary.BUILTIN_JASMINE -> SkinLibrary.JASMINE_NAME
        SkinLibrary.BUILTIN_CLASSIC -> SkinLibrary.CLASSIC_NAME
        SkinLibrary.BUILTIN_DEW -> if (coreAvailable) "Live2D · 露铃" else "网格 · 露铃"
        else -> name
    }

    companion object { const val TYPE_BUILTIN = "builtin"; const val TYPE_LIVE2D = "live2d" }
}

data class SkinLibrary(
    val schemaVersion: Int = CURRENT_SCHEMA,
    val currentSkinId: String = BUILTIN_JASMINE,
    val skins: List<SkinEntry> = emptyList(),
    val quotaBytes: Long = DEFAULT_QUOTA_BYTES,
    val legacyMigrationComplete: Boolean = false,
) {
    fun entry(id: String): SkinEntry? = skins.firstOrNull { it.id == id }

    internal fun withoutImport(id: String): SkinLibrary {
        require(entry(id)?.isBuiltin == false)
        return copy(
            currentSkinId = if (currentSkinId == id) BUILTIN_JASMINE else currentSkinId,
            skins = skins.filterNot { it.id == id },
        )
    }

    internal fun applyTo(old: Settings, coreAvailable: Boolean): Settings {
        val requested = entry(currentSkinId) ?: entry(BUILTIN_JASMINE)!!
        val effective = if (requested.requiresCore && !coreAvailable) entry(BUILTIN_LAYERED)!! else requested
        return old.copy(
            dynamicSkin = effective.id != BUILTIN_CLASSIC,
            petModel = effective.renderModel,
            importedPet = requested.fileName.takeIf { requested.requiresCore } ?: old.importedPet,
        )
    }

    companion object {
        const val CURRENT_SCHEMA = 2
        const val BUILTIN_JASMINE = "builtin:jasmine-model"
        const val JASMINE_NAME = "Live2D · 小茉莉"
        const val BUILTIN_CLASSIC = "builtin:classic"
        const val CLASSIC_NAME = "经典·小茉莉--初代皮肤"
        const val BUILTIN_LAYERED = "builtin:dew-layered"
        const val BUILTIN_DEW = "builtin:dew-model"
        const val DEFAULT_QUOTA_BYTES = 512L * 1024 * 1024
    }
}

internal object SkinLibraryCodec {
    fun encode(library: SkinLibrary): String {
        val skins = JSONArray()
        library.skins.forEach { skin -> skins.put(JSONObject().apply {
            put("id", skin.id); put("name", skin.name); put("type", skin.type)
            put("renderModel", skin.renderModel); put("fileName", skin.fileName)
            put("thumbnailPath", skin.thumbnailPath); put("sizeBytes", skin.sizeBytes)
            put("importedAt", skin.importedAt); put("favorite", skin.favorite)
            put("author", skin.author); put("version", skin.version)
            put("description", skin.description); put("contentHash", skin.contentHash)
            put("packageId", skin.packageId)
        }) }
        return JSONObject().apply {
            put("schemaVersion", library.schemaVersion); put("currentSkinId", library.currentSkinId)
            put("quotaBytes", library.quotaBytes); put("legacyMigrationComplete", library.legacyMigrationComplete)
            put("skins", skins)
        }.toString()
    }

    fun decode(raw: String): SkinLibrary = runCatching {
        val root = JSONObject(raw); val array = root.optJSONArray("skins") ?: JSONArray()
        val skins = (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optString("id", "").trim(); if (id.isBlank()) return@mapNotNull null
            SkinEntry(
                id = id, name = o.optString("name", "未命名皮肤"),
                type = o.optString("type", SkinEntry.TYPE_LIVE2D),
                renderModel = o.optString("renderModel", o.optString("fileName", "")),
                fileName = o.optString("fileName", ""), thumbnailPath = o.optString("thumbnailPath", ""),
                sizeBytes = o.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                importedAt = o.optLong("importedAt", 0L).coerceAtLeast(0L), favorite = o.optBoolean("favorite", false),
                author = o.optString("author", ""), version = o.optString("version", ""),
                description = o.optString("description", ""), contentHash = o.optString("contentHash", ""),
                packageId = o.optString("packageId", ""),
            )
        }.distinctBy { it.id }
        SkinLibrary(
            schemaVersion = root.optInt("schemaVersion", 1).coerceAtLeast(1),
            currentSkinId = root.optString("currentSkinId", ""), skins = skins,
            quotaBytes = root.optLong("quotaBytes", SkinLibrary.DEFAULT_QUOTA_BYTES).coerceIn(16L * 1024 * 1024, 4L * 1024 * 1024 * 1024),
            legacyMigrationComplete = root.optBoolean("legacyMigrationComplete", false),
        )
    }.getOrElse { SkinLibrary(currentSkinId = "") }
}

sealed class SkinInstallResult {
    data class Added(val entry: SkinEntry) : SkinInstallResult()
    data class Duplicate(val entry: SkinEntry) : SkinInstallResult()
    data class Failed(val message: String) : SkinInstallResult()
}

/** Persistent inventory separate from API/chat settings. */
class SkinLibraryStore(
    context: Context,
    private val settingsStore: SettingsStore,
    private val coreAvailable: Boolean = CubismBackend.available,
) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val libraryFile = File(appContext.filesDir, "skin-library.json")
    private val _library = MutableStateFlow(loadAndMigrate())
    val library: StateFlow<SkinLibrary> = _library.asStateFlow()

    init { cleanupStagingFiles(); applyCurrentToSettings(_library.value) }
    fun current(): SkinLibrary = _library.value

    fun select(id: String): Boolean = synchronized(lock) {
        val current = _library.value; val entry = current.entry(id) ?: return false
        if (!entry.isBuiltin && !hasModelFile(entry)) return false
        val next = current.copy(currentSkinId = id); if (!persist(next)) return false
        _library.value = next; applyCurrentToSettings(next); true
    }

    fun rename(id: String, name: String): Boolean = synchronized(lock) {
        val clean = name.trim().take(80); if (clean.isBlank()) return false
        val current = _library.value; val entry = current.entry(id) ?: return false
        if (entry.isBuiltin) return false
        val next = current.copy(skins = current.skins.map { if (it.id == id) it.copy(name = clean) else it })
        if (!persist(next)) return false; _library.value = next; true
    }

    fun toggleFavorite(id: String): Boolean = synchronized(lock) {
        val current = _library.value; if (current.entry(id)?.isBuiltin != false) return false
        val next = current.copy(skins = current.skins.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
        if (!persist(next)) return false; _library.value = next; true
    }

    fun remove(id: String): Boolean = synchronized(lock) {
        val current = _library.value; val entry = current.entry(id) ?: return false
        if (entry.isBuiltin) return false
        val next = current.withoutImport(id)
        if (!persist(next)) return false
        val file = File(appContext.filesDir, entry.fileName)
        if (entry.fileName.isNotBlank() && file.exists() && !file.delete()) { persist(current); return false }
        _library.value = next; if (current.currentSkinId == id) applyCurrentToSettings(next); true
    }

    /** Commit a validated staging ZIP without changing the old selection on failure. */
    fun installStagedModel(stagingFileName: String, displayName: String = "导入模型"): SkinInstallResult = synchronized(lock) {
        val staging = File(appContext.filesDir, stagingFileName)
        if (!isStagingName(stagingFileName) || !staging.isFile) return SkinInstallResult.Failed("临时模型不存在")
        val size = staging.length(); if (size <= 0L) { staging.delete(); return SkinInstallResult.Failed("模型文件为空") }
        val hash = sha256(staging); val current = _library.value
        val duplicate = current.skins.firstOrNull { it.requiresCore && it.contentHash == hash }
        if (duplicate != null) { staging.delete(); return SkinInstallResult.Duplicate(duplicate) }
        val used = current.skins.filter { !it.isBuiltin }.sumOf { it.sizeBytes }
        if (used + size > current.quotaBytes) { staging.delete(); return SkinInstallResult.Failed("皮肤库已达到 ${current.quotaBytes / (1024 * 1024)} MiB 配额，请先清理不用的皮肤") }
        val free = runCatching { StatFs(appContext.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (free < size + 1024L * 1024) { staging.delete(); return SkinInstallResult.Failed("设备可用空间不足，未改变现有皮肤") }
        val finalName = "pet-${UUID.randomUUID()}.zip"; val target = File(appContext.filesDir, finalName)
        if (!staging.renameTo(target)) { staging.delete(); return SkinInstallResult.Failed("无法保存模型副本，未改变现有皮肤") }
        val entry = SkinEntry(
            id = "skin:$hash", name = displayName.ifBlank { "导入模型" }, type = SkinEntry.TYPE_LIVE2D,
            renderModel = finalName, fileName = finalName, sizeBytes = size, importedAt = System.currentTimeMillis(),
            contentHash = hash, description = "由 molidx 皮肤库导入的 Live2D ZIP",
        )
        val next = current.copy(skins = current.skins + entry, currentSkinId = entry.id)
        if (!persist(next)) { target.delete(); return SkinInstallResult.Failed("皮肤索引保存失败，未改变现有皮肤") }
        _library.value = next; applyCurrentToSettings(next); SkinInstallResult.Added(entry)
    }

    fun usedBytes(): Long = _library.value.skins.filter { !it.isBuiltin }.sumOf { it.sizeBytes }
    fun displayName(entry: SkinEntry): String = entry.displayName(coreAvailable)

    private fun loadAndMigrate(): SkinLibrary = synchronized(lock) {
        val raw = if (libraryFile.isFile) runCatching { libraryFile.readText() }.getOrNull() else null
        val loaded = raw?.let { SkinLibraryCodec.decode(it) }
        val next = migrateSkinLibrary(loaded, settingsStore.current(), appContext.filesDir)
        if (loaded != next) persist(next)
        next
    }

    private fun applyCurrentToSettings(library: SkinLibrary) {
        settingsStore.update { old -> library.applyTo(old, coreAvailable) }
    }

    private fun hasModelFile(entry: SkinEntry): Boolean = entry.fileName.isNotBlank() && isLegacyModelName(entry.fileName) && File(appContext.filesDir, entry.fileName).isFile
    private fun persist(library: SkinLibrary): Boolean {
        val parent = libraryFile.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, libraryFile.name + ".tmp")
        return runCatching { tmp.writeText(SkinLibraryCodec.encode(library)); if (!tmp.renameTo(libraryFile)) { libraryFile.delete(); require(tmp.renameTo(libraryFile)) }; true }.getOrElse { tmp.delete(); false }
    }
    private fun cleanupStagingFiles() { appContext.filesDir.listFiles()?.filter { isStagingName(it.name) }?.forEach { it.delete() } }
    private fun isStagingName(name: String): Boolean = name.startsWith("pet-staging-") && name.endsWith(".zip")
}

/** If the inventory is missing, read the legacy selection before applying any defaults. */
internal fun migrateSkinLibrary(saved: SkinLibrary?, legacy: Settings, filesDir: File): SkinLibrary {
    val loaded = saved ?: SkinLibrary()
    val builtins = listOf(
        SkinEntry(SkinLibrary.BUILTIN_JASMINE, SkinLibrary.JASMINE_NAME, SkinEntry.TYPE_BUILTIN, BuiltinModel.JASMINE.key),
        SkinEntry(SkinLibrary.BUILTIN_DEW, "Live2D · 露铃", SkinEntry.TYPE_BUILTIN, BuiltinModel.DEW.key),
        SkinEntry(SkinLibrary.BUILTIN_LAYERED, "动态 · 露铃", SkinEntry.TYPE_BUILTIN, ""),
        SkinEntry(SkinLibrary.BUILTIN_CLASSIC, SkinLibrary.CLASSIC_NAME, SkinEntry.TYPE_BUILTIN, ""),
    )
    val skins = (builtins + loaded.skins).distinctBy { it.id }.toMutableList()
    if (!loaded.legacyMigrationComplete) {
        // Some versions persisted only petModel. Prefer the active filename if both ZIPs match.
        for (name in listOf(legacy.petModel, legacy.importedPet).distinct().filter(::isLegacyModelName)) {
            val file = File(filesDir, name)
            if (!file.isFile) continue
            val hash = sha256(file)
            if (skins.none { it.contentHash == hash || it.fileName == name }) skins += SkinEntry(
                id = "skin:$hash", name = "导入模型", type = SkinEntry.TYPE_LIVE2D,
                renderModel = name, fileName = name, sizeBytes = file.length(),
                importedAt = file.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
                contentHash = hash, description = "从旧版本导入模型设置迁移",
            )
        }
    }
    val selected = saved?.currentSkinId?.takeIf { id -> skins.any { it.id == id } }
    val current = when {
        // Only v1 classic was the former default. A v2 classic is an explicit choice.
        selected == SkinLibrary.BUILTIN_CLASSIC && loaded.schemaVersion < 2 -> SkinLibrary.BUILTIN_JASMINE
        selected != null -> selected
        !legacy.dynamicSkin -> SkinLibrary.BUILTIN_JASMINE
        legacy.petModel.isBlank() -> SkinLibrary.BUILTIN_LAYERED
        else -> skins.firstOrNull { it.renderModel == legacy.petModel }?.id ?: SkinLibrary.BUILTIN_LAYERED
    }
    return loaded.copy(
        schemaVersion = maxOf(loaded.schemaVersion, SkinLibrary.CURRENT_SCHEMA),
        currentSkinId = current, skins = skins, legacyMigrationComplete = true,
    )
}

private fun isLegacyModelName(name: String): Boolean = name.startsWith("pet-") && name.endsWith(".zip") && File(name).name == name && !name.contains('/') && !name.contains('\\')
private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> val buffer = ByteArray(64 * 1024); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
