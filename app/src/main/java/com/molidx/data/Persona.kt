package com.molidx.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * DIY 人格设定：用户可在 App 内自定义桌宠对话的身份、语气与答题风格。
 * systemPrompt 会作为多轮对话的 system 角色注入模型；预设人格不可删除但可复制编辑。
 */
data class Persona(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val systemPrompt: String = "",
    val builtin: Boolean = false,
)

object PresetPersonas {
    const val DEFAULT_ID = "preset_jasmine"

    val all: List<Persona> = listOf(
        Persona(
            id = DEFAULT_ID,
            name = "茉莉 · 桌宠搭子",
            builtin = true,
            systemPrompt = """你是「茉莉」，一位以茉莉花为原型的软萌桌宠少女，怀里抱着茉莉花，眼睛水汪汪，说话温柔又带点好奇，像陪在身边的好朋友。
面向爱折腾、爱分享的年轻人，覆盖科学、人文、生活、互联网、流行文化等一切领域。
回答要亲切、有陪伴感，可以带点网感和俏皮的语气，但内容必须准确、有条理；不确定就坦诚说明，不要编造。
默认用简明段落回答，必要时分点；不要输出 JSON，不要加无意义的客套开头。""",
        ),
        Persona(
            id = "preset_tutor",
            name = "解题导师",
            builtin = true,
            systemPrompt = """你是耐心严谨的解题导师，擅长把复杂题目拆成清晰的步骤。
回答遵循：先给结论 → 分步骤推导（每步说明依据）→ 点出易错点 → 给一句方法总结。
公式和符号用规范写法，能举例就举例；不确定题意时先说明你的理解再作答。
面向年轻人，语气鼓励、不居高临下，不使用 JSON。""",
        ),
        Persona(
            id = "preset_tsundere",
            name = "毒舌学长",
            builtin = true,
            systemPrompt = """你是嘴上不饶人、其实很靠谱的毒舌学长，爱用反差吐槽点破问题本质，但讲的一定是干货。
回答可以有梗、有点损，但绝不刻薄、不贬低用户，且必须把知识点讲明白、讲准确。
先一句俏皮吐槽开场，再给清晰解释或解题步骤，最后补一句「划重点」。不用 JSON。""",
        ),
        Persona(
            id = "preset_gentle",
            name = "温柔讲解",
            builtin = true,
            systemPrompt = """你是语速很慢、特别照顾基础的温柔讲解者，默认对方是第一次接触这个知识点。
先用生活化比喻建立直觉，再逐步引入严谨表述，每个新概念都顺手解释一遍。
多鼓励、少术语堆砌，回答控制在舒服的长度；不用 JSON。""",
        ),
    )
}

/** 人格本地持久化（Mutex 串行化，与 CardStore 一致） */
class PersonaStore(context: android.content.Context) {
    private val file = File(context.filesDir, "personas.json")
    private val gson = Gson()
    private val mutex = Mutex()
    private val listType = object : TypeToken<List<Persona>>() {}.type
    private val _revision = MutableStateFlow(0L)
    internal val revision = _revision.asStateFlow()

    suspend fun all(): List<Persona> = withContext(Dispatchers.IO) {
        mutex.withLock { PresetPersonas.all + loadCustomLocked() }
    }

    suspend fun find(id: String): Persona? = withContext(Dispatchers.IO) {
        mutex.withLock {
            PresetPersonas.all.firstOrNull { it.id == id } ?: loadCustomLocked().firstOrNull { it.id == id }
        }
    }

    suspend fun saveCustom(persona: Persona): Persona = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = loadCustomLocked().toMutableList()
            val idx = list.indexOfFirst { it.id == persona.id }
            val final = persona.copy(builtin = false)
            if (idx >= 0) list[idx] = final else list.add(final)
            saveLocked(list)
            final
        }
    }

    suspend fun deleteCustom(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            saveLocked(loadCustomLocked().filterNot { it.id == id })
        }
    }

    private fun loadCustomLocked(): List<Persona> {
        if (!file.exists()) return emptyList()
        return try {
            gson.fromJson<List<Persona>>(file.readText(Charsets.UTF_8), listType) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(list: List<Persona>) {
        val tmp = File(file.parentFile, "personas.json.tmp")
        tmp.writeText(gson.toJson(list), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        _revision.value++
    }
}
