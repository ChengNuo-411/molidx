package com.molidx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.molidx.capture.CropMode
import com.molidx.data.SettingsStore
import com.molidx.shared.ApiProtocol
import com.molidx.shared.Card
import com.molidx.shared.LlmClient
import com.molidx.shared.Prompts
import com.molidx.shared.ProviderPresets
import kotlinx.coroutines.launch

/** 权限引导：悬浮窗 / 无障碍 / 截屏授权 / API Key */
@Composable
fun PermissionGuide(
    overlayGranted: Boolean,
    a11yGranted: Boolean,
    captureGranted: Boolean,
    apiKeySet: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestA11y: () -> Unit,
    onRequestCapture: () -> Unit,
    onToggleOverlay: () -> Unit,
    overlayRunning: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = JasmineMint),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("启动准备", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
            Spacer(Modifier.height(8.dp))
            PermissionRow("悬浮窗权限", overlayGranted, onRequestOverlay)
            PermissionRow("无障碍取词", a11yGranted, onRequestA11y)
            PermissionRow("截屏授权（双击框选用）", captureGranted, onRequestCapture)
            PermissionRow("模型 API Key", apiKeySet, null)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onToggleOverlay,
                enabled = overlayGranted,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen),
            ) { Text(if (overlayRunning) "停止茉莉花浮窗" else "启动茉莉花浮窗") }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("$label  ${if (granted) "✅" else "未开启"}", fontSize = 13.sp, color = Color(0xFF1B3A2F))
        if (onClick != null && !granted) {
            OutlinedButton(onClick = onClick, modifier = Modifier.height(32.dp)) { Text("去开启", fontSize = 12.sp) }
        }
    }
}

/** 卡片库：本地词汇收集册 */
@Composable
fun CardLibraryScreen(
    cards: List<Card>,
    onOpen: (Card) -> Unit,
    onDelete: (Card) -> Unit,
) {
    if (cards.isEmpty()) {
        Text("还没有收藏卡片。选中任意文字或截屏，让茉莉花给你解释吧～", color = Color(0xFF5B776A), fontSize = 14.sp)
        return
    }
    // 外层 MainActivity 已是 verticalScroll：不能再嵌套 LazyColumn（无限高度约束会崩溃）
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { card ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                onClick = { onOpen(card) },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(card.term, fontWeight = FontWeight.Bold, color = JasmineGreen, fontSize = 16.sp)
                        Text(card.plain.take(48), fontSize = 12.sp, color = Color(0xFF5B776A), maxLines = 1)
                    }
                    OutlinedButton(onClick = { onDelete(card) }, modifier = Modifier.height(32.dp)) {
                        Text("删除", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/** 复习页：SM-2 手动复习（7B 无定时提醒），评分防重入 */
@Composable
fun ReviewScreen(
    due: List<Card>,
    onRate: (Card, Int) -> Unit,
) {
    if (due.isEmpty()) {
        Text("今天没有待复习的卡片，去发现新词吧 ✨", color = Color(0xFF5B776A), fontSize = 14.sp)
        return
    }
    val card = due.first()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("待复习 ${due.size} 张", fontWeight = FontWeight.Bold, color = JasmineGreen)
        ExplanationCard(card = card, isSaved = true, onSave = {}, onUnsave = {}, onAgain = {}, onQueryTerm = {}, onShare = {})
        Text("回忆后在下方评分（0 忘记 · 5 很熟）", fontSize = 12.sp, color = Color(0xFF5B776A))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..5).forEach { q ->
                Button(
                    onClick = { onRate(card, q) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen),
                ) { Text("$q", fontSize = 13.sp) }
            }
        }
    }
}

/** 设置页：服务商 / 协议 / API 配置、模型管理、交互说明与玩法开关 */
@Composable
fun SettingsScreen(
    settingsStore: SettingsStore,
    onApiKeyChange: (String) -> Boolean,
    onOpenSystemSettings: () -> Unit,
) {
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val hasApiKey by settingsStore.hasApiKey.collectAsStateWithLifecycle()
    val keyInput = remember { mutableStateOf("") }
    val keyState = keyInput.value
    var saveStatus by remember { mutableStateOf<String?>(null) }
    var saveOk by remember { mutableStateOf<Boolean?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var fetching by remember { mutableStateOf(false) }
    var fetchMsg by remember { mutableStateOf<String?>(null) }
    val preset = ProviderPresets.find(settings.providerId)
    val candidates = remember(settings.fetchedModels, preset.id) {
        ProviderPresets.candidates(preset.id, settings.fetchedModels)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("模型服务商")
        ChipRow(
            labels = ProviderPresets.all.map { it.name },
            selected = preset.name,
            onPick = { name ->
                val p = ProviderPresets.all.first { it.name == name }
                // 每个服务商独立保存/恢复协议、地址、对话模型、视觉模型与 Key，互不串用
                settingsStore.selectProvider(p.id)
                keyInput.value = ""
                saveStatus = null
                saveOk = null
                fetchMsg = null
            },
        )
        SectionTitle("接口协议")
        ChipRow(
            labels = ApiProtocol.entries.map { it.label },
            selected = ApiProtocol.fromId(settings.apiProtocol).label,
            onPick = { label ->
                val proto = ApiProtocol.entries.first { it.label == label }
                settingsStore.update { it.copy(apiProtocol = proto.name) }
            },
        )
        OutlinedTextField(
            value = settings.apiBase,
            onValueChange = { v -> settingsStore.update { it.copy(apiBase = v) } },
            label = { Text("API Base 地址") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = keyState,
            onValueChange = { keyInput.value = it },
            label = { Text("API Key（仅本地加密保存）") },
            placeholder = { Text(preset.keyHint, fontSize = 12.sp) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val err = settingsStore.validateApiKey(keyState)
                if (err != null) {
                    saveStatus = err
                    saveOk = false
                } else {
                    val ok = onApiKeyChange(keyState)
                    saveStatus = if (ok) "API Key 已保存" else "保存失败，请重试"
                    saveOk = ok
                    if (ok) keyInput.value = ""
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen)) { Text("保存 API Key") }
            OutlinedButton(
                onClick = {
                    val typed = keyInput.value.trim()
                    val key = typed.ifBlank { settingsStore.apiKey() }
                    val err = settingsStore.validateApiKey(key)
                    if (err != null) {
                        fetchMsg = if (typed.isBlank()) "请先填写并保存 API Key" else err
                    } else {
                        if (typed.isNotBlank()) {
                            val saved = onApiKeyChange(typed)
                            if (!saved) {
                                fetchMsg = "API Key 保存失败，请重试"
                                return@OutlinedButton
                            }
                            keyInput.value = ""
                            saveStatus = "API Key 已保存"
                            saveOk = true
                        }
                        fetching = true
                        fetchMsg = null
                        scope.launch {
                            when (val r = LlmClient.listModels(
                                ApiProtocol.fromId(settings.apiProtocol), settings.apiBase, key,
                            )) {
                                is LlmClient.ModelsResult.Ok -> {
                                    var pickedMain = ""
                                    var pickedVision = ""
                                    settingsStore.update { cur ->
                                        val main = ProviderPresets.pickModel(cur.providerId, cur.model, r.models)
                                        val vision = if (cur.visionModel.isBlank()) "" else {
                                            ProviderPresets.pickModel(cur.providerId, cur.visionModel, r.models)
                                        }
                                        pickedMain = main
                                        pickedVision = vision
                                        cur.copy(fetchedModels = r.models, model = main, visionModel = vision)
                                    }
                                    fetchMsg = "已获取 ${r.models.size} 个可用模型，已配对模型：$pickedMain" +
                                        if (pickedVision.isNotBlank() && pickedVision != pickedMain) " / 视觉：$pickedVision" else ""
                                }
                                is LlmClient.ModelsResult.Err -> fetchMsg = r.message
                            }
                            fetching = false
                        }
                    }
                },
                enabled = !fetching,
            ) { Text(if (fetching) "获取中…" else "获取模型列表") }
        }
        if (hasApiKey) {
            Text("API Key 已配置（出于安全不回显）", fontSize = 12.sp, color = JasmineGreen)
        } else {
            Text("尚未配置 API Key", fontSize = 12.sp, color = Color(0xFF8A9A93))
        }
        saveStatus?.let {
            Text(it, fontSize = 12.sp, color = if (saveOk == true) JasmineGreen else Color(0xFFC0392B))
        }
        fetchMsg?.let { Text(it, fontSize = 12.sp, color = Color(0xFF5B776A)) }

        SectionTitle("模型")
        OutlinedTextField(
            value = settings.model,
            onValueChange = { v -> settingsStore.update { it.copy(model = v.trim()) } },
            label = { Text("对话 / 查词 / 解题模型") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        if (candidates.isNotEmpty()) {
            ChipRow(
                labels = candidates,
                selected = settings.model,
                onPick = { name -> settingsStore.update { it.copy(model = name) } },
            )
        }
        OutlinedTextField(
            value = settings.visionModel,
            onValueChange = { v -> settingsStore.update { it.copy(visionModel = v.trim()) } },
            label = { Text("解题视觉模型（留空则使用上面的模型）") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        if (candidates.isNotEmpty()) {
            ChipRow(
                labels = candidates,
                selected = settings.visionModel,
                onPick = { name -> settingsStore.update { it.copy(visionModel = name) } },
            )
        }
        Text("模型芯片优先显示服务商「获取模型列表」返回的真实模型；未获取时显示预设。DeepSeek 官方可用模型为 deepseek-flash（多模态）与 deepseek-v4-pro；旧版失效模型名会自动迁移到 deepseek-flash。截图解题需选择支持图片输入的多模态模型。",
            fontSize = 11.sp, color = Color(0xFF8A9A93))
        SectionTitle("思考强度")
        ChipRow(
            labels = Prompts.THINKING_LEVELS.map { Prompts.thinkingLabel(it) },
            selected = Prompts.thinkingLabel(settings.thinkingMode),
            onPick = { label ->
                val id = Prompts.THINKING_LEVELS.firstOrNull { Prompts.thinkingLabel(it) == label }
                if (id != null) settingsStore.update { it.copy(thinkingMode = id) }
            },
        )
        Text(
            "${Prompts.thinkingHint(settings.thinkingMode)} 自动档：解题用高档，查词和日常聊天用低档；关闭档最快但复杂题准确率会下降，高档最稳但更慢。",
            fontSize = 11.sp, color = Color(0xFF6B877A),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val ok = settingsStore.saveCurrentProfile()
                saveStatus = if (ok) "已保存当前服务商的模型配置（${preset.name}）" else "保存失败，请重试"
                saveOk = ok
            }) { Text("保存模型配置") }
            Text("已选服务商：${preset.name}", fontSize = 11.sp, color = Color(0xFF6B877A))
        }

        SectionTitle("框选截图方式")
        ChipRow(
            labels = CropMode.entries.map { it.label },
            selected = CropMode.fromId(settings.cropMode).label,
            onPick = { label ->
                val m = CropMode.entries.first { it.label == label }
                settingsStore.update { it.copy(cropMode = m.id) }
            },
        )
        Text(
            "${CropMode.fromId(settings.cropMode).label}：${CropMode.fromId(settings.cropMode).hint}。选好区域后可拖动选区调整位置，双击选区弹出确定 / 取消，确定后选择「解题」或「查词」。",
            fontSize = 11.sp, color = Color(0xFF6B877A),
        )

        SectionTitle("交互说明")
        Text("单击茉莉花 → 小茉莉桌宠对话；双击 → 截屏框选查词 / 解题；长按 → 进入隐身模式。隐身模式为锁定态：单击、双击无效，只有长按才能退出。",
            fontSize = 12.sp, color = Color(0xFF5B776A))

        SectionTitle("浮窗透明度")
        SliderRow("茉莉浮窗（花 / 桌宠 / 隐身）", settings.jasmineAlpha) { v ->
            settingsStore.update { it.copy(jasmineAlpha = v) }
        }
        SliderRow("弹出界面（对话 / 结果 / 候选词）", settings.panelAlpha) { v ->
            settingsStore.update { it.copy(panelAlpha = v) }
        }

        SwitchRow("夜间深色模式", settings.darkMode) {
            settingsStore.update { it.copy(darkMode = it.darkMode.not()) }
        }
        SwitchRow("一键分享释义卡", settings.shareCardEnabled) {
            settingsStore.update { it.copy(shareCardEnabled = it.shareCardEnabled.not()) }
        }
        SwitchRow("本地词汇收集册", settings.localCollectionEnabled) {
            settingsStore.update { it.copy(localCollectionEnabled = it.localCollectionEnabled.not()) }
        }

        OutlinedButton(onClick = onOpenSystemSettings) { Text("系统无障碍设置") }
        OutlinedButton(onClick = {
            val trace = com.molidx.overlay.OverlayTrace.snapshot()
            if (trace.isBlank()) {
                android.widget.Toast.makeText(context, "暂无浮窗日志，请先在桌面操作茉莉花", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("molidx-overlay-trace", trace))
                android.widget.Toast.makeText(context, "浮窗诊断日志已复制", android.widget.Toast.LENGTH_SHORT).show()
            }
        }) { Text("复制浮窗诊断日志") }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
}

@Composable
private fun ChipRow(labels: List<String>, selected: String?, onPick: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEach { label ->
            val sel = label == selected
            OutlinedButton(
                onClick = { onPick(label) },
                modifier = Modifier.height(34.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (sel) JasmineMint else Color.Transparent,
                    contentColor = if (sel) JasmineGreen else Color(0xFF5B776A),
                ),
            ) { Text(label, fontSize = 11.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, fontSize = 13.sp, color = Color(0xFF1B3A2F), modifier = Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", fontSize = 12.sp, color = Color(0xFF5B776A))
        }
        Slider(
            value = value,
            onValueChange = { onChange(it.coerceIn(0.25f, 1f)) },
            valueRange = 0.25f..1f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.sp, color = Color(0xFF1B3A2F), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onChange() })
    }
}
