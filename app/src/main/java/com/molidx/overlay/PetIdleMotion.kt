package com.molidx.overlay

import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * 茉莉幼女的待机动作，与 res/drawable-nodpi/ic_pet_*.jpg 表情差分一一对应。
 * 设计成一条有「因果」的小叙事：发呆 → 随机打哈欠/揉眼睛/轻哼歌曲，
 * 轻哼期间若被用户发现（点她、发消息、换人设）→ 立刻害羞脸红、举花遮脸。
 */
enum class PetMotion(
    val line: String,        // 动作台词（空串表示不显示气泡）
    val holdMs: Long,        // 动作持续时长
    val sway: Float,         // 左右轻摆角度（度）
    val breath: Float,       // 呼吸缩放幅度
    val sleepy: Boolean,     // 困倦：上浮 zzz
    val notes: Boolean,      // 哼歌：飘出音符
    val blush: Boolean,      // 害羞：脸颊红晕光
) {
    IDLE("", 0L, 0f, 0.06f, false, false, false),
    YAWN("哈啊…有点困了…", 3400L, 0.6f, 0.02f, true, false, false),
    RUB_EYES("唔…眼睛痒痒的", 3100L, 1.6f, 0.04f, false, false, false),
    HUMMING("♪～ ♪～", 5400L, 4.2f, 0.05f, false, true, false),
    SHY("诶！被、被听到了…", 3800L, 1.0f, 0.03f, false, false, true),
}

@Stable
class PetIdleController {
    private val _motion = MutableStateFlow(PetMotion.IDLE)
    val motion: StateFlow<PetMotion> = _motion.asStateFlow()

    private val noticed = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                // 安静发呆 3.2~6.4s，再随机挑一个小动作
                delay(3200L + Random.nextLong(3200L))
                val next = when (Random.nextInt(10)) {
                    0, 1, 2 -> PetMotion.YAWN
                    3, 4, 5 -> PetMotion.RUB_EYES
                    else -> PetMotion.HUMMING // 4/10，最容易被撞见
                }
                _motion.value = next

                if (next == PetMotion.HUMMING) {
                    // 哼歌期间被用户「发现」→ 立刻害羞脸红
                    val caught = withTimeoutOrNull(next.holdMs) { noticed.receive() }
                    if (caught != null) {
                        _motion.value = PetMotion.SHY
                        delay(PetMotion.SHY.holdMs)
                    }
                } else {
                    delay(next.holdMs)
                }

                if (_motion.value != PetMotion.IDLE) _motion.value = PetMotion.IDLE
            }
        }
    }

    /** 用户与桌宠互动 = 被发现了；只在轻哼歌曲时触发害羞，避免平时乱脸红。 */
    fun notice() {
        if (_motion.value == PetMotion.HUMMING) noticed.trySend(Unit)
    }

    fun stop() {
        job?.cancel()
        job = null
        _motion.value = PetMotion.IDLE
        noticed.tryReceive() // A previous interaction must not interrupt the next humming clip.
    }
}
