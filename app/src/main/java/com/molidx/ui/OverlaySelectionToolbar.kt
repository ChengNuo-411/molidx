package com.molidx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 浮窗（Service 的 WindowManager 窗口）里没有 Activity 的 ActionMode，
 * Compose 默认的系统文本选择工具栏不会显示；这里用 Compose 自己画一个
 * 「复制 / 全选 / 剪切 / 粘贴」小条，确保浮窗内选中文字后一定能复制。
 */
private class OverlayToolbarState {
    var visible by mutableStateOf(false)
    var rect by mutableStateOf(Rect.Zero)
    var onCopy by mutableStateOf<(() -> Unit)?>(null)
    var onPaste by mutableStateOf<(() -> Unit)?>(null)
    var onCut by mutableStateOf<(() -> Unit)?>(null)
    var onSelectAll by mutableStateOf<(() -> Unit)?>(null)

    fun hide() {
        visible = false
        onCopy = null
        onPaste = null
        onCut = null
        onSelectAll = null
    }
}

private class OverlayTextToolbar(private val state: OverlayToolbarState) : TextToolbar {
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        state.rect = rect
        state.onCopy = onCopyRequested
        state.onPaste = onPasteRequested
        state.onCut = onCutRequested
        state.onSelectAll = onSelectAllRequested
        state.visible = true
    }

    override fun hide() = state.hide()

    override val status: TextToolbarStatus
        get() = if (state.visible) TextToolbarStatus.Shown else TextToolbarStatus.Hidden
}

@Composable
fun OverlaySelectionToolbar(content: @Composable () -> Unit) {
    val state = remember { OverlayToolbarState() }
    val toolbar = remember { OverlayTextToolbar(state) }
    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            content()
            if (state.visible) {
                val density = LocalDensity.current
                val left = with(density) { state.rect.left.toDp() }
                val top = with(density) { state.rect.top.toDp() }
                val x = left.coerceIn(4.dp, (maxWidth - 132.dp).coerceAtLeast(4.dp))
                val y = (top - 48.dp).coerceIn(4.dp, (maxHeight - 40.dp).coerceAtLeast(4.dp))
                Row(
                    modifier = Modifier
                        .offset(x = x, y = y)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xF21B2B25))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.onCopy != null) {
                        ToolbarAction("复制") { state.onCopy?.invoke(); state.hide() }
                    }
                    if (state.onSelectAll != null) {
                        // 全选会更新选区和复制回调，不能再清掉新菜单。
                        ToolbarAction("全选") { state.onSelectAll?.invoke() }
                    }
                    if (state.onCut != null) {
                        ToolbarAction("剪切") { state.onCut?.invoke(); state.hide() }
                    }
                    if (state.onPaste != null) {
                        ToolbarAction("粘贴") { state.onPaste?.invoke(); state.hide() }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}
