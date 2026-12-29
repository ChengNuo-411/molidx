package com.molidx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.molidx.data.ChatSession
import com.molidx.data.ChatStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 本地对话记录：浮窗里的桌宠对话、查词、解题都落盘于此，可回看与清理 */
@Composable
fun ChatHistoryScreen(
    chatStore: ChatStore,
    scope: CoroutineScope,
) {
    var sessions by remember { mutableStateOf(emptyList<ChatSession>()) }
    var expanded by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        sessions = chatStore.sessions()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("本地对话记录", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
        Text("所有对话只存在本机，不上传服务器。", fontSize = 12.sp, color = Color(0xFF5B776A))
        if (sessions.isEmpty()) {
            Text("还没有对话。点一下桌面上的茉莉花开始聊天吧～", fontSize = 13.sp, color = Color(0xFF5B776A))
        }
        // 外层 MainActivity 已是 verticalScroll：不能再嵌套 LazyColumn（无限高度约束会崩溃）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sessions.forEach { s ->
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row {
                            Text(s.title, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                color = JasmineGreen, modifier = Modifier.weight(1f))
                            Text("${s.messages.size} 条", fontSize = 11.sp, color = Color(0xFF5B776A))
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { expanded = if (expanded == s.id) null else s.id },
                                modifier = Modifier.height(30.dp)) {
                                Text(if (expanded == s.id) "收起" else "查看", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = {
                                scope.launch(Dispatchers.IO) {
                                    chatStore.delete(s.id)
                                    sessions = chatStore.sessions()
                                }
                            }, modifier = Modifier.height(30.dp)) { Text("删除会话", fontSize = 11.sp) }
                        }
                        if (expanded == s.id) {
                            Spacer(Modifier.height(8.dp))
                            s.messages.forEach { m ->
                                Text(
                                    "${if (m.role == "user") "我" else "茉莉"}：${m.content}",
                                    fontSize = 12.sp, color = Color(0xFF1B3A2F),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
