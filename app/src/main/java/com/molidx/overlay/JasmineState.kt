package com.molidx.overlay

/** 茉莉花浮窗状态（全浮窗交互：小茉莉桌宠对话 / 双按钮 / 截屏框选 / 隐身轮廓） */
enum class JasmineState {
    DEFAULT,    // 默认态：玉瓣实心，可拖动吸边
    PET_CHAT,   // 小茉莉形态：茉莉花原位变身为小茉莉，可对话（DIY 人格，本地存储）
    DROPLETS,   // 双击框选后：弹出「查词」「解题」两个按钮
    CAPTURE,    // 双击：全屏半透明蒙层拖框
    GHOST,      // 隐身态：仅留极淡轮廓，仍可单击/双击/长按
}

/** 手势仲裁结果 */
enum class Gesture {
    SINGLE_TAP,
    DOUBLE_TAP,
    LONG_PRESS,
    DRAG,
}

/** 水滴模式 */
enum class DropletMode { WORD, SOLVE }

/**
 * 纯函数状态转移：
 * - 长按：GHOST → DEFAULT；其他态 → GHOST（小茉莉形态下长按 = 退出小茉莉并进入隐身）
 * - 双击：进入 CAPTURE（框选）
 * - 单击：DEFAULT / GHOST → PET_CHAT（花原位变为小茉莉）；PET_CHAT 单击由服务层切换对话窗口显隐；
 *   DROPLETS 单击取消回 DEFAULT；CAPTURE→DEFAULT
 * - 框选完成：CAPTURE → DROPLETS；选定水滴 / 取消：→ 按来源恢复
 */
object JasmineStateMachine {
    fun transition(state: JasmineState, gesture: Gesture): JasmineState = when (gesture) {
        Gesture.LONG_PRESS -> if (state == JasmineState.GHOST) JasmineState.DEFAULT else JasmineState.GHOST
        Gesture.DOUBLE_TAP -> JasmineState.CAPTURE
        Gesture.SINGLE_TAP -> when (state) {
            JasmineState.DEFAULT, JasmineState.GHOST -> JasmineState.PET_CHAT
            JasmineState.PET_CHAT -> JasmineState.PET_CHAT
            JasmineState.DROPLETS, JasmineState.CAPTURE -> JasmineState.DEFAULT
        }
        Gesture.DRAG -> state
    }

    fun onRegionSelected() = JasmineState.DROPLETS
    fun finishCapture() = JasmineState.DEFAULT
    fun closePetChat() = JasmineState.DEFAULT
}
