package com.molidx.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.molidx.shared.formatTokens

/** Presets apply directly. Editing a custom value must not commit intermediate keystrokes. */
@Composable
internal fun ContextSettings(contextK: Int, onApply: (Int) -> Unit) {
    var input by remember(contextK) { mutableStateOf(contextK.toString()) }
    val focus = LocalFocusManager.current
    fun applyK(k: Int) {
        input = k.toString()
        focus.clearFocus()
        onApply(k)
    }
    val parsed = input.takeIf { s -> s.all { it in '0'..'9' } }?.toIntOrNull()
    val valid = parsed != null && parsed in 16..1024
    val current = formatTokens(contextK * 1024)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(bi("全局对话上下文 · $current", "Global chat context · $current"),
            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = JasmineGreen)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(16, 128, 256, 1024).forEach { k ->
                OutlinedButton(
                    onClick = { applyK(k) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (contextK == k) JasmineMint else Color.Transparent,
                        contentColor = if (contextK == k) JasmineGreen else Color(0xFF5B776A),
                    ),
                ) { Text(formatTokens(k * 1024), fontSize = 13.sp) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, singleLine = true,
                modifier = Modifier.weight(1f), isError = !valid,
                label = { Text(bi("自定义（单位 K）", "Custom (K)")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Button(onClick = { if (parsed != null && valid) applyK(parsed) },
                enabled = valid && parsed != contextK,
                colors = ButtonDefaults.buttonColors(containerColor = JasmineGreen),
            ) { Text(bi("应用", "Apply")) }
        }
        if (!valid) {
            Text(bi("请输入 16 到 1024 之间的整数，不含单位。", "Enter a whole number from 16 to 1024 without a unit."),
                color = Color(0xFFC0392B), fontSize = 12.sp)
        }
        Text(bi("16K–1M，默认 256K。1K = 1024 tokens，1M = 1024K。已知模型上限时取较小值。",
            "16K–1M, default 256K. 1K = 1024 tokens; 1M = 1024K. The lower of this setting and the known model limit applies."),
            fontSize = 12.sp, color = Color(0xFF5B776A))
        Text(bi("设置立即适用于新旧会话。容量过小易略去早期对话；容量过大时，发给当前服务商的历史消息可能超过原版的 20 条，增加费用。请勤换会话。用量估算仅供参考，以服务商实际统计为准。",
            "Changes apply immediately to new and existing chats. Small windows can omit earlier messages. Large ones may send more history to your current provider than the old 20-message limit, increasing costs. Start new chats regularly. Usage is estimated; your provider’s count applies."),
            fontSize = 12.sp, color = Color(0xFF5B776A))
    }
}

/** A missing provider limit is unknown, not the configured chat budget. */
@Composable
internal fun ModelContextLabel(contextK: Int, tokens: Int?, forChat: Boolean = true) {
    val limit = tokens?.takeIf { it > 0 }
    val configured = contextK * 1024
    val lower = limit != null && limit < configured
    val value = limit?.let(::formatTokens) ?: bi("未知", "unknown")
    val label = bi("服务商上下文上限：$value", "Provider context limit: $value")
    val setting = formatTokens(configured)
    val text = when {
        !lower -> label
        forChat -> bi("⚠ $label，低于设置 $setting，对话按 $value 生效。",
            "⚠ $label, below your $setting setting. Chats use $value.")
        else -> bi("⚠ $label，低于对话设置 $setting。", "⚠ $label, below your $setting chat setting.")
    }
    Text(text, fontSize = 12.sp, color = if (lower) Color(0xFFC0392B) else Color(0xFF5B776A),
        fontWeight = if (lower) FontWeight.SemiBold else FontWeight.Normal)
}
