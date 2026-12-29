package com.molidx

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.molidx.a11y.MolidxAccessibilityService
import com.molidx.capture.CaptureAuthorization
import com.molidx.capture.CaptureService
import com.molidx.overlay.JasmineOverlayService
import com.molidx.shared.Card
import com.molidx.ui.CardLibraryScreen
import com.molidx.ui.ChatHistoryScreen
import com.molidx.ui.ExplanationCard
import com.molidx.ui.JasmineGreen
import com.molidx.ui.JasmineMint
import com.molidx.ui.PermissionGuide
import com.molidx.ui.PersonaScreen
import com.molidx.ui.ReviewScreen
import com.molidx.ui.SettingsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var capturePermissionLauncher: ActivityResultLauncher<Intent>
    private lateinit var notificationLauncher: ActivityResultLauncher<String>
    private var ocrTerms = mutableStateListOf<String>()
    private val resumeSignal = MutableStateFlow(0)
    private var captureAutoStartOnGrant = false
    private val ocrSignal = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleOcrTermsIntent(intent)
        val container = MainApp.container(this)
        val bus = container.bus
        val store = container.cardStore
        val coordinator = (application as MainApp).coordinator

        capturePermissionLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                if (res.resultCode == RESULT_OK && res.data != null) {
                    val auto = captureAutoStartOnGrant
                    captureAutoStartOnGrant = false
                    CaptureService.submitAuthorization(this, res.resultCode, res.data!!, auto)
                }
            }
        notificationLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

        // 订阅跨模块事件：Toast / 截屏授权请求 / OCR 术语列表
        lifecycleScope.launch {
            bus.events.collect { event ->
                when (event) {
                    is AppBus.Event.Toast -> Toast.makeText(this@MainActivity, event.message, Toast.LENGTH_SHORT).show()
                    is AppBus.Event.OcrTerms -> {
                        ocrTerms.clear()
                        ocrTerms.addAll(event.terms)
                        Toast.makeText(this@MainActivity, "识别到 ${event.terms.size} 个词，点下方词条解释", Toast.LENGTH_SHORT).show()
                    }
                    else -> Unit
                }
            }
        }

        requestNotificationPermissionIfNeeded()

        setContent {
            val overlayRunning by bus.overlayRunning.collectAsStateWithLifecycle()
            val currentCard by bus.currentCard.collectAsStateWithLifecycle()
            resumeSignal.collectAsStateWithLifecycle().value // 从系统设置返回时触发权限状态刷新
            val ocrTick by ocrSignal.collectAsStateWithLifecycle()
            var cards by remember { mutableStateOf(emptyList<Card>()) }
            var due by remember { mutableStateOf(emptyList<Card>()) }
            var tab by remember { mutableIntStateOf(0) }

            fun refresh() {
                lifecycleScope.launch {
                    cards = store.all()
                    due = store.dueToday()
                }
            }
            androidx.compose.runtime.LaunchedEffect(Unit) { refresh() }
            androidx.compose.runtime.LaunchedEffect(ocrTick) { if (ocrTick > 0) tab = 0 }

            MaterialTheme {
                Scaffold(
                    topBar = {
                        Column(Modifier.background(JasmineMint).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("molidx · 茉莉花", color = JasmineGreen,
                                style = MaterialTheme.typography.titleLarge)
                            Text("桌宠陪聊 · 浮窗查词解题 · 全在浮窗内", color = Color(0xFF5B776A),
                                style = MaterialTheme.typography.bodySmall)
                            TabRow(selectedTabIndex = tab, containerColor = JasmineMint, contentColor = JasmineGreen) {
                                listOf("解释", "人格", "对话", "卡片库", "复习", "设置").forEachIndexed { idx, title ->
                                    Tab(selected = tab == idx, onClick = { tab = idx; refresh() },
                                        text = { Text(title) })
                                }
                            }
                        }
                    },
                ) { pad ->
                    Column(
                        Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
                    ) {
                        PermissionGuide(
                            overlayGranted = JasmineOverlayService.hasPermission(this@MainActivity),
                            a11yGranted = MolidxAccessibilityService.isEnabled(this@MainActivity),
                            captureGranted = CaptureAuthorization.readyFlow.collectAsStateWithLifecycle().value,
                            apiKeySet = container.settings.hasApiKey.collectAsStateWithLifecycle().value,
                            onRequestOverlay = { requestOverlayPermission() },
                            onRequestA11y = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            onRequestCapture = { requestCapturePermission(autoStart = false) },
                            onToggleOverlay = {
                                if (overlayRunning) JasmineOverlayService.stop(this@MainActivity)
                                else JasmineOverlayService.start(this@MainActivity)
                            },
                            overlayRunning = overlayRunning,
                        )
                        Spacer(Modifier.height(14.dp))

                        val curSettings by container.settings.settings.collectAsStateWithLifecycle()
                        when (tab) {
                            0 -> ExplainTab(
                                currentCard = currentCard,
                                ocrTerms = ocrTerms,
                                cards = cards,
                                onSave = { c -> lifecycleScope.launch { store.add(c); bus.setCurrentCard(c); refresh() } },
                                onUnsave = { c -> lifecycleScope.launch { store.deleteByTerm(c.term); refresh() } },
                                onAgain = { c -> bus.emit(AppBus.Event.ExplainRequest(c.term, null)) },
                                onQuery = { term -> bus.emit(AppBus.Event.ExplainRequest(term, null)) },
                                onShare = { c -> shareCard(c) },
                            )
                            1 -> PersonaScreen(
                                personaStore = container.personas,
                                activePersonaId = curSettings.activePersonaId,
                                onSelect = { id -> container.settings.update { it.copy(activePersonaId = id) } },
                                scope = lifecycleScope,
                            )
                            2 -> ChatHistoryScreen(chatStore = container.chats, scope = lifecycleScope)
                            3 -> CardLibraryScreen(
                                cards = cards,
                                onOpen = { c -> bus.setCurrentCard(c); tab = 0 },
                                onDelete = { c -> lifecycleScope.launch { store.delete(c.id); refresh() } },
                            )
                            4 -> ReviewScreen(due = due, onRate = { c, q ->
                                lifecycleScope.launch { coordinator.rate(c, q); refresh() }
                            })
                            5 -> SettingsScreen(
                                settingsStore = container.settings,
                                onApiKeyChange = { key -> container.settings.setApiKey(key) },
                                onOpenSystemSettings = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOcrTermsIntent(intent)
    }

    /** 截屏 OCR 完成后服务会带词条列表拉起本界面 */
    private fun handleOcrTermsIntent(intent: Intent?) {
        val terms = intent?.getStringArrayExtra(EXTRA_OCR_TERMS) ?: return
        ocrTerms.clear()
        ocrTerms.addAll(terms)
        ocrSignal.value += 1
        intent.removeExtra(EXTRA_OCR_TERMS)
    }

    override fun onResume() {
        super.onResume()
        resumeSignal.value += 1 // 从系统设置页返回时刷新权限显示
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }

    private fun requestCapturePermission(autoStart: Boolean = false) {
        captureAutoStartOnGrant = autoStart
        val intent = CaptureService.ensureIntent(this)
        capturePermissionLauncher.launch(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val EXTRA_OCR_TERMS = "com.molidx.extra.OCR_TERMS"
    }

    private fun shareCard(card: Card) {
        val text = "${card.term}（${card.termEn}）\n\n【大白话】${card.plain}\n【严谨定义】${card.rigorous}" +
            if (card.example.isNotBlank()) "\n【举个栗子】${card.example}" else ""
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "分享释义卡"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExplainTab(
    currentCard: Card?,
    ocrTerms: List<String>,
    cards: List<Card>,
    onSave: (Card) -> Unit,
    onUnsave: (Card) -> Unit,
    onAgain: (Card) -> Unit,
    onQuery: (String) -> Unit,
    onShare: (Card) -> Unit,
) {
    if (currentCard != null) {
        val saved = cards.any { it.term == currentCard.term }
        ExplanationCard(
            card = currentCard,
            isSaved = saved,
            onSave = onSave,
            onUnsave = onUnsave,
            onAgain = onAgain,
            onQueryTerm = onQuery,
            onShare = onShare,
        )
    } else {
        Text("单点茉莉花 → 幼女桌宠陪聊；双击茉莉花 → 框选后弹「查词 / 解题」水滴，全部在浮窗内完成。也可在下方试一个词：",
            fontSize = 14.sp, color = Color(0xFF5B776A))
    }
    if (ocrTerms.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Text("截屏识别结果（点词解释）：", color = JasmineGreen, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            ocrTerms.forEach { term ->
                androidx.compose.material3.AssistChip(onClick = { onQuery(term) }, label = { Text(term) })
            }
        }
    }
}
