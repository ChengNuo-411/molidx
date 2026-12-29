package com.molidx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.molidx.data.Persona
import com.molidx.data.PersonaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 人格设定页：用户 DIY 自定义茉莉桌宠的身份、语气与答题风格。
 * 预设人格可直接选用；自定义人格可新建/编辑/删除，systemPrompt 注入单点对话。
 */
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
    var status by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        personas = personaStore.all()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("人格设定 · DIY 你的茉莉", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
        Text("选定的人设决定「单点茉莉花」展开对话时的身份、语气与答题风格。",
            fontSize = 12.sp, color = Color(0xFF5B776A))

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
                                    p.name + (if (active) "  · 使用中" else ""),
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp, color = JasmineGreen,
                                )
                                Text(
                                    p.systemPrompt.take(56) + if (p.systemPrompt.length > 56) "…" else "",
                                    fontSize = 11.sp, color = Color(0xFF5B776A), maxLines = 2,
                                )
                            }
                            Button(
                                onClick = { onSelect(p.id) },
                                enabled = !active,
                                modifier = Modifier.height(32.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen),
                            ) { Text(if (active) "当前" else "选用", fontSize = 11.sp) }
                        }
                        if (!p.builtin) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    editing = p; name = p.name; prompt = p.systemPrompt
                                }, modifier = Modifier.height(30.dp)) { Text("编辑", fontSize = 11.sp) }
                                OutlinedButton(onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        personaStore.deleteCustom(p.id)
                                        personas = personaStore.all()
                                    }
                                }, modifier = Modifier.height(30.dp)) { Text("删除", fontSize = 11.sp) }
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
        ) { Text("+ 新建自定义人格") }

        editing?.let { target ->
            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (target.name.isEmpty()) "新建人格" else "编辑人格", fontWeight = FontWeight.Bold, color = JasmineGreen)
                    OutlinedTextField(value = name, onValueChange = { name = it },
                        label = { Text("人设名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = prompt, onValueChange = { prompt = it },
                        label = { Text("人格设定（system prompt）") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (name.isBlank() || prompt.isBlank()) {
                                status = "名称和人格设定都要填写"
                            } else {
                                val final = target.copy(name = name.trim(), systemPrompt = prompt.trim())
                                scope.launch(Dispatchers.IO) {
                                    val saved = personaStore.saveCustom(final)
                                    personas = personaStore.all()
                                    onSelect(saved.id)
                                }
                                editing = null
                                status = "已保存并启用「${name.trim()}」"
                            }
                        }, colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen)) { Text("保存并启用") }
                        OutlinedButton(onClick = { editing = null }) { Text("取消") }
                    }
                }
            }
        }
        status?.let { Text(it, fontSize = 12.sp, color = JasmineGreen) }
    }
}
