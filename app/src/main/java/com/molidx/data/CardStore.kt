package com.molidx.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.molidx.shared.Card
import com.molidx.shared.Srs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 卡片库：本地 JSON 文件持久化（原型阶段；正式版可迁 Room）。
 * 所有读-改-写都经 Mutex 串行化，规避扩展审查中发现的「无锁丢更新」隐患。
 */
class CardStore(context: Context) {
    private val file = File(context.filesDir, "cards.json")
    private val gson = Gson()
    private val mutex = Mutex()

    private data class Envelope(val cards: List<Card> = emptyList())
    private val envelopeType = object : TypeToken<Envelope>() {}.type

    suspend fun all(): List<Card> = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked() }
    }

    suspend fun findByTerm(term: String): Card? = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked().firstOrNull { it.term == term.trim() } }
    }

    /** 收藏一张卡片；同术语已存在则直接返回已有卡片 */
    suspend fun add(card: Card): Pair<Card, Boolean> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().toMutableList()
            val existing = list.firstOrNull { it.term == card.term }
            if (existing != null) existing to false
            else {
                list.add(card)
                saveLocked(list)
                card to true
            }
        }
    }

    suspend fun update(card: Card): Card = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().toMutableList()
            val idx = list.indexOfFirst { it.id == card.id }
            if (idx >= 0) list[idx] = card else list.add(card)
            saveLocked(list)
            card
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().filterNot { it.id == id }
            saveLocked(list)
        }
    }

    suspend fun deleteByTerm(term: String): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked()
            val kept = list.filterNot { it.term == term.trim() }
            saveLocked(kept)
            list.size - kept.size
        }
    }

    suspend fun dueToday(limit: Int = Srs.REVIEW_DAILY_LIMIT): List<Card> =
        Srs.dueToday(all(), limit = limit)

    /** 导入卡片（合并去重，按 term） */
    suspend fun merge(imported: List<Card>): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadLocked().toMutableList()
            val terms = list.map { it.term }.toSet()
            var added = 0
            for (c in imported) {
                if (c.term !in terms) {
                    list.add(c)
                    added++
                }
            }
            saveLocked(list)
            added
        }
    }

    private fun loadLocked(): List<Card> {
        if (!file.exists()) return emptyList()
        return try {
            val env = gson.fromJson<Envelope>(file.readText(Charsets.UTF_8), envelopeType)
            env?.cards ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(cards: List<Card>) {
        val tmp = File(file.parentFile, "cards.json.tmp")
        tmp.writeText(gson.toJson(Envelope(cards)), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
