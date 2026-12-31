package com.molidx.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.molidx.overlay.BuiltinModel
import com.molidx.shared.ApiProtocol
import com.molidx.shared.LlmClient
import com.molidx.shared.Prompts
import com.molidx.shared.ProviderPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** 本地设置（与扩展 DEFAULT_SETTINGS 对齐；去掉定时提醒，按 7B 定稿） */
data class Settings(
    val model: String = Prompts.DEFAULT_MODEL,
    val domain: String = "通用百科",
    val selectionEnabled: Boolean = true,
    val autoPopupOnSelection: Boolean = false, // 默认关闭；用户在截图方式中确认后才自动解释选区。
    val darkMode: Boolean = false,
    val jasmineThemeColor: Int = ThemeDefaults.JASMINE_GREEN,
    val shareCardEnabled: Boolean = true,
    val localCollectionEnabled: Boolean = true,
    // 新交互：DIY 人格 + 视觉模型解题（解题选 B）
    val activePersonaId: String = PresetPersonas.DEFAULT_ID,
    val visionModel: String = Prompts.DEFAULT_VISION_MODEL,
    // 多服务商 / 多协议（参考 AstrBot 的模型 provider 方案）
    val providerId: String = "deepseek",
    val apiProtocol: String = ApiProtocol.OPENAI.name,
    val apiBase: String = Prompts.API_BASE,
    val fetchedModels: List<String> = emptyList(),
    /** 框选截图方式：drag 拖动框选 / two 两点截图 / three 三点截图 */
    val cropMode: String = "drag",
    /** 茉莉浮窗（花 / 桌宠 / 隐身轮廓）整体不透明度，0.25~1.0 */
    val jasmineAlpha: Float = 1f,
    /** 弹出面板（对话 / 结果 / 候选词 / 人格选择）整体不透明度，0.25~1.0 */
    val panelAlpha: Float = 1f,
    /** 模型思考强度：auto / off / low / high / max */
    val thinkingMode: String = Prompts.THINKING_AUTO,
    // ---------- App 界面外观 ----------
    /** 界面主色（ARGB） */
    val uiThemeColor: Int = ThemeDefaults.JASMINE_GREEN,
    /** 浮窗主色（ARGB）；overlayFollowUiColor=true 时跟随界面 */
    val overlayThemeColor: Int = ThemeDefaults.JASMINE_GREEN,
    val overlayFollowUiColor: Boolean = true,
    val uiFontScale: Float = 1f,
    val uiFontWeight: Int = 400,
    val uiFontFamily: String = "default",
    /** 界面与浮窗共用的语言：zh / en */
    val language: String = "zh",
    /** 用户选择的 App 背景图路径（应用私有目录），空=默认 */
    val uiBackground: String = "",
    // ---------- 浮窗外观 ----------
    val overlayFontScale: Float = 1f,
    val overlayFontWeight: Int = 400,
    val overlayFontFamily: String = "default",
    /** 浮窗（对话/结果/候选/人格）背景图路径 */
    val overlayBackground: String = "",
    /** 茉莉花 / 小茉莉尺寸倍率 0.65~1.5 */
    val jasmineSize: Float = 1f,
    /** 浮窗面板尺寸倍率 0.8~1.25 */
    val panelSize: Float = 1f,
    /** 兼容字段：false=初代，true+空=分层露铃，true+jasmine/dew=内置模型，true+pet-*.zip=外部模型。 */
    val dynamicSkin: Boolean = true,
    val petModel: String = BuiltinModel.JASMINE.key,
    val importedPet: String = "",
) {
    /** 实际生效的浮窗主色：默认跟随界面色，用户单独指定后以浮窗设置为准 */
    val effectiveOverlayColor: Int
        get() = if (overlayFollowUiColor) uiThemeColor else overlayThemeColor
}

/** 单个服务商独立保存的模型配置（API Key 单独存于加密存储，不进 JSON） */
private data class ProviderProfile(
    val apiProtocol: String,
    val apiBase: String,
    val model: String,
    val visionModel: String,
    val fetchedModels: List<String>,
) {
    fun toJson(): String = JSONObject()
        .put("apiProtocol", apiProtocol)
        .put("apiBase", apiBase)
        .put("model", model)
        .put("visionModel", visionModel)
        .put("fetchedModels", JSONArray(fetchedModels))
        .toString()

    companion object {
        fun fromJson(raw: String): ProviderProfile? = runCatching {
            val o = JSONObject(raw)
            val models = o.optJSONArray("fetchedModels") ?: JSONArray()
            ProviderProfile(
                apiProtocol = o.optString("apiProtocol", ApiProtocol.OPENAI.name),
                apiBase = o.optString("apiBase", ""),
                model = o.optString("model", ""),
                visionModel = o.optString("visionModel", ""),
                fetchedModels = (0 until models.length()).mapNotNull { i ->
                    models.optString(i, "").trim().takeIf { it.isNotEmpty() }
                }.distinct(),
            )
        }.getOrNull()
    }
}

/**
 * 设置与 API Key 存储：API Key 放 EncryptedSharedPreferences（Keystore 加密），不回显。
 * 每个服务商分别保存 API Key / 协议 / Base / 对话模型 / 视觉模型 / 模型列表，
 * 切换服务商时自动恢复，不会串用其他服务商的模型，也不用重新填写配置。
 */
class SettingsStore(context: Context) {
    private val fallbackPrefs: SharedPreferences =
        context.getSharedPreferences("molidx_secure_prefs_fallback", Context.MODE_PRIVATE)

    private var encPrefs: SharedPreferences = run {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "molidx_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Throwable) {
            // 极少数设备 Keystore 异常时退化为普通 SharedPreferences（仅原型容错）
            fallbackPrefs
        }
    }

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _hasApiKey = MutableStateFlow(hasKeyFor(_settings.value.providerId))
    /** 供 UI 响应式显示当前服务商「API Key 是否已配置」，不暴露 Key 本身 */
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private fun readRawString(key: String): String {
        val v = runCatching { encPrefs.getString(key, "") }.getOrNull()
        if (!v.isNullOrBlank()) return v.trim()
        return runCatching { fallbackPrefs.getString(key, "") }.getOrNull()?.trim() ?: ""
    }

    private fun writeRawString(key: String, value: String): Boolean {
        val encOk = try {
            encPrefs.edit().putString(key, value).commit()
        } catch (_: Throwable) {
            false
        }
        if (encOk) return true
        return try {
            val fallbackOk = fallbackPrefs.edit().putString(key, value).commit()
            if (fallbackOk) encPrefs = fallbackPrefs
            fallbackOk
        } catch (_: Throwable) {
            false
        }
    }

    private fun readApiKeyFor(providerId: String): String {
        val scoped = readRawString("provider_key_$providerId")
        if (scoped.isNotBlank()) return normalizeApiKey(scoped)
        // 兼容旧版：只有全局 apiKey 时归属当前服务商
        if (providerId == _settings.value.providerId) {
            val legacy = readRawString("apiKey")
            if (legacy.isNotBlank()) return normalizeApiKey(legacy)
        }
        return ""
    }

    private fun readApiKey(): String = readApiKeyFor(_settings.value.providerId)

    fun apiKey(): String = normalizeApiKey(readApiKey())

    fun apiKeyFor(providerId: String): String = normalizeApiKey(readApiKeyFor(providerId))

    /** 去掉首尾空白和内部换行/空格（复制 Key 时误带的换行也能自动修正） */
    fun normalizeApiKey(raw: String): String = LlmClient.normalizeKey(raw)

    /** 返回 null 表示格式正确，否则返回给用户看的错误提示（兼容各服务商 Key 格式） */
    fun validateApiKey(raw: String): String? = LlmClient.keyError(raw)

    fun hasKeyFor(providerId: String): Boolean {
        val k = normalizeApiKey(readApiKeyFor(providerId))
        return k.isNotEmpty() && validateApiKey(k) == null
    }

    /** 保存当前服务商的 API Key，成功返回 true（加密存储失败时自动退化到普通 SharedPreferences） */
    fun setApiKey(key: String): Boolean {
        val v = normalizeApiKey(key)
        if (validateApiKey(v) != null) return false
        val providerId = _settings.value.providerId
        val scopedOk = writeRawString("provider_key_$providerId", v)
        if (!scopedOk) return false
        // 全局键保留兼容，同时便于旧代码读取
        writeRawString("apiKey", v)
        _hasApiKey.value = true
        return true
    }

    fun current(): Settings = _settings.value

    /** 保存当前服务商的模型配置（显式“保存”按钮调用） */
    fun saveCurrentProfile(): Boolean {
        val s = _settings.value
        return writeProfile(s)
    }

    private fun writeProfile(s: Settings): Boolean {
        val profile = ProviderProfile(
            apiProtocol = s.apiProtocol,
            apiBase = s.apiBase,
            model = s.model,
            visionModel = s.visionModel,
            fetchedModels = s.fetchedModels,
        )
        return writeRawString("provider_profile_${s.providerId}", profile.toJson())
    }

    private fun loadProfile(providerId: String): ProviderProfile? {
        val raw = readRawString("provider_profile_$providerId")
        if (raw.isBlank()) return null
        return ProviderProfile.fromJson(raw)
    }

    /**
     * 切换服务商：先把当前服务商配置写入其专属档案，再恢复目标服务商已保存的配置；
     * 没有档案时使用该服务商 preset 的默认协议 / Base / 模型，避免模型串到别的服务商。
     */
    fun selectProvider(providerId: String) {
        val cur = _settings.value
        if (cur.providerId == providerId) return
        writeProfile(cur)
        val preset = ProviderPresets.find(providerId)
        val defaultModel = preset.suggestedModels.firstOrNull() ?: cur.model
        val profile = loadProfile(providerId) ?: ProviderProfile(
            apiProtocol = preset.protocol.name,
            apiBase = preset.apiBase,
            model = defaultModel,
            visionModel = preset.suggestedModels.firstOrNull() ?: defaultModel,
            fetchedModels = emptyList(),
        )
        val next = cur.copy(
            providerId = providerId,
            apiProtocol = profile.apiProtocol,
            apiBase = profile.apiBase,
            model = ProviderPresets.normalizeModel(providerId, profile.model.ifBlank { defaultModel }),
            visionModel = ProviderPresets.normalizeModel(
                providerId,
                profile.visionModel.ifBlank { profile.model.ifBlank { defaultModel } },
            ),
            fetchedModels = profile.fetchedModels,
        )
        writeRawString("apiKey", readApiKeyFor(providerId))
        persist(next)
        _settings.value = next
        _hasApiKey.value = hasKeyFor(providerId)
    }

    fun update(transform: (Settings) -> Settings) {
        val prev = _settings.value
        val next0 = transform(prev)
        val next = if (next0.providerId == prev.providerId) {
            next0.copy(
                model = ProviderPresets.normalizeModel(next0.providerId, next0.model),
                visionModel = ProviderPresets.normalizeModel(next0.providerId, next0.visionModel),
                jasmineAlpha = next0.jasmineAlpha.coerceIn(0.25f, 1f),
                panelAlpha = next0.panelAlpha.coerceIn(0.25f, 1f),
                thinkingMode = Prompts.normalizeThinking(next0.thinkingMode),
                uiFontScale = next0.uiFontScale.coerceIn(0.85f, 1.3f),
                overlayFontScale = next0.overlayFontScale.coerceIn(0.85f, 1.3f),
                uiFontWeight = next0.uiFontWeight.takeIf { it in listOf(400, 500, 600, 700) } ?: 400,
                overlayFontWeight = next0.overlayFontWeight.takeIf { it in listOf(400, 500, 600, 700) } ?: 400,
                uiFontFamily = next0.uiFontFamily.takeIf { it in setOf("default", "serif", "mono", "cursive") } ?: "default",
                overlayFontFamily = next0.overlayFontFamily.takeIf { it in setOf("default", "serif", "mono", "cursive") } ?: "default",
                language = if (next0.language == "en") "en" else "zh",
                jasmineSize = next0.jasmineSize.coerceIn(0.65f, 1.5f),
                panelSize = next0.panelSize.coerceIn(0.8f, 1.25f),
            )
        } else next0
        if (next.providerId != prev.providerId) {
            // 兜底：通过 update 改 providerId 时，也按 selectProvider 的语义迁移配置
            _settings.value = next.copy(providerId = prev.providerId)
            selectProvider(next.providerId)
            return
        }
        writeProfile(next)
        persist(next)
        _settings.value = next
    }

    private fun persist(next: Settings) {
        encPrefs.edit()
            .putString("model", next.model)
            .putString("domain", next.domain)
            .putBoolean("selectionEnabled", next.selectionEnabled)
            .putBoolean("autoPopupOnSelection", next.autoPopupOnSelection)
            .putBoolean("darkMode", next.darkMode)
            .putInt("jasmineThemeColor", next.jasmineThemeColor)
            .putBoolean("shareCardEnabled", next.shareCardEnabled)
            .putBoolean("localCollectionEnabled", next.localCollectionEnabled)
            .putString("activePersonaId", next.activePersonaId)
            .putString("visionModel", next.visionModel)
            .putString("providerId", next.providerId)
            .putString("apiProtocol", next.apiProtocol)
            .putString("apiBase", next.apiBase)
            .putString("visionApiBase", next.apiBase)
            .putString("cropMode", next.cropMode)
            .putFloat("jasmineAlpha", next.jasmineAlpha.coerceIn(0.25f, 1f))
            .putFloat("panelAlpha", next.panelAlpha.coerceIn(0.25f, 1f))
            .putString("thinkingMode", Prompts.normalizeThinking(next.thinkingMode))
            .putInt("uiThemeColor", next.uiThemeColor)
            .putInt("overlayThemeColor", next.overlayThemeColor)
            .putBoolean("overlayFollowUiColor", next.overlayFollowUiColor)
            .putFloat("uiFontScale", next.uiFontScale)
            .putInt("uiFontWeight", next.uiFontWeight)
            .putString("uiFontFamily", next.uiFontFamily)
            .putString("language", next.language)
            .putString("uiBackground", next.uiBackground)
            .putFloat("overlayFontScale", next.overlayFontScale)
            .putInt("overlayFontWeight", next.overlayFontWeight)
            .putString("overlayFontFamily", next.overlayFontFamily)
            .putString("overlayBackground", next.overlayBackground)
            .putFloat("jasmineSize", next.jasmineSize)
            .putFloat("panelSize", next.panelSize)
            .putBoolean("dynamicSkin", next.dynamicSkin)
            .putString("petModel", next.petModel)
            .putString("importedPet", next.importedPet)
            .putString("fetchedModels", next.fetchedModels.joinToString("\n"))
            .apply()
    }

    private fun loadThemeColor(key: String): Int {
        val stored = encPrefs.getInt(key, ThemeDefaults.JASMINE_GREEN)
        val color = ThemeDefaults.migrateColor(stored)
        if (color != stored) encPrefs.edit().putInt(key, color).apply()
        return color
    }

    private fun loadSettings(): Settings {
        // 旧版本写过 deepseek-chat / deepseek-reasoner / deepseek-vl2；
        // 当前默认 deepseek-flash（DeepSeek-V4.1-Flash，原生多模态，速度更快），自动迁移旧默认值。
        val providerId = encPrefs.getString("providerId", "deepseek")?.takeIf { it.isNotBlank() } ?: "deepseek"
        val rawModel = encPrefs.getString("model", Prompts.DEFAULT_MODEL) ?: Prompts.DEFAULT_MODEL
        val model = ProviderPresets.normalizeModel(
            providerId,
            if (rawModel.isBlank()) Prompts.DEFAULT_MODEL else rawModel,
        )
        val rawVision = encPrefs.getString("visionModel", Prompts.DEFAULT_VISION_MODEL)
            ?: Prompts.DEFAULT_VISION_MODEL
        val visionModel = ProviderPresets.normalizeModel(
            providerId,
            if (rawVision.isBlank()) Prompts.DEFAULT_VISION_MODEL else rawVision,
        )
        val apiProtocol = encPrefs.getString("apiProtocol", ApiProtocol.OPENAI.name)
            ?.takeIf { it.isNotBlank() } ?: ApiProtocol.OPENAI.name
        val legacyBase = encPrefs.getString("visionApiBase", Prompts.API_BASE) ?: Prompts.API_BASE
        val apiBase = encPrefs.getString("apiBase", legacyBase)?.takeIf { it.isNotBlank() } ?: Prompts.API_BASE
        val fetchedModels = encPrefs.getString("fetchedModels", "")
            ?.split('\n')?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
        val cropMode = encPrefs.getString("cropMode", "drag")?.takeIf {
            it == "drag" || it == "two" || it == "three"
        } ?: "drag"
        if (model != rawModel || visionModel != rawVision) {
            encPrefs.edit().putString("model", model).putString("visionModel", visionModel).apply()
        }
        // 旧版全局 apiKey 迁移到当前服务商专属键
        val legacyKey = runCatching { encPrefs.getString("apiKey", "") }.getOrNull().orEmpty().trim()
        val scopedKey = runCatching { encPrefs.getString("provider_key_$providerId", "") }.getOrNull().orEmpty().trim()
        if (scopedKey.isBlank() && legacyKey.isNotBlank()) {
            writeRawString("provider_key_$providerId", legacyKey)
        }
        return Settings(
            model = model,
            domain = encPrefs.getString("domain", "通用百科") ?: "通用百科",
            selectionEnabled = encPrefs.getBoolean("selectionEnabled", true),
            autoPopupOnSelection = encPrefs.getBoolean("autoPopupOnSelection", false),
            darkMode = encPrefs.getBoolean("darkMode", false),
            jasmineThemeColor = loadThemeColor("jasmineThemeColor"),
            shareCardEnabled = encPrefs.getBoolean("shareCardEnabled", true),
            localCollectionEnabled = encPrefs.getBoolean("localCollectionEnabled", true),
            activePersonaId = encPrefs.getString("activePersonaId", PresetPersonas.DEFAULT_ID)
                ?: PresetPersonas.DEFAULT_ID,
            visionModel = visionModel,
            providerId = providerId,
            apiProtocol = apiProtocol,
            apiBase = apiBase,
            fetchedModels = fetchedModels,
            cropMode = cropMode,
            jasmineAlpha = encPrefs.getFloat("jasmineAlpha", 1f).coerceIn(0.25f, 1f),
            panelAlpha = encPrefs.getFloat("panelAlpha", 1f).coerceIn(0.25f, 1f),
            thinkingMode = Prompts.normalizeThinking(encPrefs.getString("thinkingMode", Prompts.THINKING_AUTO)),
            uiThemeColor = loadThemeColor("uiThemeColor"),
            overlayThemeColor = loadThemeColor("overlayThemeColor"),
            overlayFollowUiColor = encPrefs.getBoolean("overlayFollowUiColor", true),
            uiFontScale = encPrefs.getFloat("uiFontScale", 1f).coerceIn(0.85f, 1.3f),
            uiFontWeight = encPrefs.getInt("uiFontWeight", 400),
            uiFontFamily = encPrefs.getString("uiFontFamily", "default") ?: "default",
            language = if (encPrefs.getString("language", "zh") == "en") "en" else "zh",
            uiBackground = encPrefs.getString("uiBackground", "") ?: "",
            overlayFontScale = encPrefs.getFloat("overlayFontScale", 1f).coerceIn(0.85f, 1.3f),
            overlayFontWeight = encPrefs.getInt("overlayFontWeight", 400),
            overlayFontFamily = encPrefs.getString("overlayFontFamily", "default") ?: "default",
            overlayBackground = encPrefs.getString("overlayBackground", "") ?: "",
            jasmineSize = encPrefs.getFloat("jasmineSize", 1f).coerceIn(0.65f, 1.5f),
            panelSize = encPrefs.getFloat("panelSize", 1f).coerceIn(0.8f, 1.25f),
            dynamicSkin = encPrefs.getBoolean("dynamicSkin", true),
            // 旧版只有 dynamicSkin=true 而没有 petModel 时使用的是分层露铃。
            petModel = encPrefs.getString("petModel", null)
                ?: if (encPrefs.contains("dynamicSkin")) "" else BuiltinModel.JASMINE.key,
            importedPet = encPrefs.getString("importedPet", "").orEmpty(),
        )
    }
}
