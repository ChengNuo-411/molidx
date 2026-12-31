package com.molidx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.molidx.data.Persona
import com.molidx.data.PersonaStore
import com.molidx.data.PresetPersonas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// 只翻译内置人格的展示文案，不改名称、提示词或模型请求。
internal fun Persona.displayName(): String {
    if (!builtin) return name
    return when (id) {
        PresetPersonas.DEFAULT_ID -> bi(name, "Jasmine · Desktop buddy")
        "preset_tutor" -> bi(name, "Problem-solving tutor")
        "preset_tsundere" -> bi(name, "Witty mentor")
        "preset_gentle" -> bi(name, "Gentle guide")
        else -> name
    }
}

private fun Persona.preview(): String {
    val original = systemPrompt.take(56) + if (systemPrompt.length > 56) "…" else ""
    if (!builtin) return original
    return when (id) {
        PresetPersonas.DEFAULT_ID -> bi(original, "A warm, curious friend who loves a good chat.")
        "preset_tutor" -> bi(original, "Works through each step and flags common mistakes.")
        "preset_tsundere" -> bi(original, "Opens with a joke, then gets straight to the point.")
        "preset_gentle" -> bi(original, "Starts with everyday examples and explains each new idea.")
        else -> original
    }
}

/**
 * 人格设定页：用户 DIY 自定义茉莉桌宠的身份、语气与答题风格。
 * 预设人格可直接选用；自定义人格可新建/编辑/删除，systemPrompt 注入单点对话。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonaScreen(
    personaStore: PersonaStore,
    activePersonaId: String,
    onSelect: (String) -> Unit,
    scope: CoroutineScope,
) {
    var personas by remember { mutableStateOf(emptyList<Persona>()) }
    var editing by remember { mutableStateOf<Persona?>(null) }
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<(() -> String)?>(null) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        personas = personaStore.all()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(bi("人格设定 · DIY 你的茉莉", "Personas · Customize Jasmine"),
            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
        Text(
            bi("选定的人设决定「单点茉莉花」展开对话时的身份、语气与答题风格。",
                "The persona you choose sets Jasmine’s role, tone and style when you tap the flower to chat."),
            fontSize = 12.sp, color = Color(0xFF5B776A),
        )

        // 外层 MainActivity 已是 verticalScroll：不能再嵌套 LazyColumn（无限高度约束会崩溃）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            personas.forEach { p ->
                val active = p.id == activePersonaId
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (active) JasmineMint else Color.White,
                    ),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.displayName() + (if (active) bi("  · 使用中", "  · In use") else ""),
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp, color = JasmineGreen,
                                )
                                Text(
                                    p.preview(), overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp, color = Color(0xFF5B776A), maxLines = 2,
                                )
                            }
                            Button(
                                onClick = { onSelect(p.id) },
                                enabled = !active,
                                modifier = Modifier.height(32.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen),
                            ) { Text(if (active) bi("当前", "Active") else bi("选用", "Use"), fontSize = 11.sp) }
                        }
                        if (!p.builtin) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    editing = p; name = p.name; prompt = p.systemPrompt
                                }, modifier = Modifier.height(30.dp)) { Text(bi("编辑", "Edit"), fontSize = 11.sp) }
                                OutlinedButton(onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        personaStore.deleteCustom(p.id)
                                        personas = personaStore.all()
                                    }
                                }, modifier = Modifier.height(30.dp)) { Text(tr("删除"), fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = { editing = Persona(); name = ""; prompt = "" },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(bi("+ 新建自定义人格", "+ Create a custom persona")) }

        editing?.let { target ->
            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (target.name.isEmpty()) bi("新建人格", "New persona") else bi("编辑人格", "Edit persona"),
                        fontWeight = FontWeight.Bold, color = JasmineGreen)
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        label = { Text(bi("人设名称", "Persona name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it },
                        label = { Text(bi("人格设定（system prompt）", "Persona instructions (system prompt)")) },
                        minLines = 4, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (name.isBlank() || prompt.isBlank()) {
                                status = { bi("名称和人格设定都要填写", "Enter a name and persona instructions.") }
                            } else {
                                val final = target.copy(name = name.trim(), systemPrompt = prompt.trim())
                                scope.launch(Dispatchers.IO) {
                                    val saved = personaStore.saveCustom(final)
                                    personas = personaStore.all()
                                    onSelect(saved.id)
                                }
                                editing = null
                                status = { bi("已保存并启用「${final.name}」", "Saved and activated “${final.name}”.") }
                            }
                        }, colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen)) { Text(bi("保存并启用", "Save and use")) }
                        OutlinedButton(onClick = { editing = null }) { Text(tr("取消")) }
                    }
                }
            }
        }
        status?.let { Text(it(), fontSize = 12.sp, color = JasmineGreen) }
    }
}
