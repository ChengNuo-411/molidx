package com.molidx.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** 一条本地对话消息；mode 区分桌宠陪聊 / 查词 / 解题，便于 App 内回看 */
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String = "user", // user | assistant
    val content: String = "",
    val mode: String = "pet", // pet | word | solve
    val personaId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

/** 一个本地会话（桌宠对话与浮窗问答都落盘，关掉浮窗不丢） */
data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "和茉莉的对话",
    val personaId: String = PresetPersonas.DEFAULT_ID,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 本地对话存储：JSON 持久化 + Mutex 串行化，浮窗与 App 共享同一份数据 */
class ChatStore(context: android.content.Context) {
    private val file = File(context.filesDir, "chats.json")
    private val gson = Gson()
    private val mutex = Mutex()
    private val listType = object : TypeToken<List<ChatSession>>() {}.type

    suspend fun sessions(): List<ChatSession> = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked().sortedByDescending { it.updatedAt } }
    }

    suspend fun session(id: String): ChatSession? = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked().firstOrNull { it.id == id } }
    }

    suspend fun activeOrDefault(activeId: String?): ChatSession = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked()
            list.firstOrNull { it.id == activeId }
                ?: list.maxByOrNull { it.updatedAt }
                ?: ChatSession().also { saveLocked(list + it) }
        }
    }

    /** 追加一条消息并更新会话标题（首条用户消息作为标题） */
    suspend fun append(sessionId: String, message: ChatMessage): ChatSession = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().toMutableList()
            val idx = list.indexOfFirst { it.id == sessionId }
            val base = if (idx >= 0) list[idx] else ChatSession(id = sessionId)
            val msgs = base.messages + message
            val title = if (base.title == "和茉莉的对话" && message.role == "user" && message.content.isNotBlank()) {
                message.content.trim().take(18)
            } else base.title
            val updated = base.copy(title = title, messages = msgs, updatedAt = System.currentTimeMillis())
            if (idx >= 0) list[idx] = updated else list.add(updated)
            saveLocked(list)
            updated
        }
    }

    suspend fun create(personaId: String): ChatSession = withContext(Dispatchers.IO) {
        mutex.withLock {
            val s = ChatSession(personaId = personaId)
            saveLocked(loadLocked() + s)
            s
        }
    }

    suspend fun delete(sessionId: String) = withContext(Dispatchers.IO) {
        mutex.withLock { saveLocked(loadLocked().filterNot { it.id == sessionId }) }
    }

    suspend fun clearMessages(sessionId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().toMutableList()
            val idx = list.indexOfFirst { it.id == sessionId }
            if (idx >= 0) {
                list[idx] = list[idx].copy(messages = emptyList(), updatedAt = System.currentTimeMillis())
                saveLocked(list)
            }
        }
    }

    private fun loadLocked(): List<ChatSession> {
        if (!file.exists()) return emptyList()
        return try {
            gson.fromJson<List<ChatSession>>(file.readText(Charsets.UTF_8), listType) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(sessions: List<ChatSession>) {
        val tmp = File(file.parentFile, "chats.json.tmp")
        tmp.writeText(gson.toJson(sessions), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
