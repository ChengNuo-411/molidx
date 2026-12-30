package com.molidx.data

internal object ThemeDefaults {
    const val JASMINE_GREEN: Int = 0xFF2F8F6A.toInt()

    // 旧版本把默认 RGB 当作 ARGB 保存，只有这个值缺失了预期的不透明通道。
    fun migrateColor(argb: Int): Int = if (argb == 0x002F8F6A) JASMINE_GREEN else argb
}
