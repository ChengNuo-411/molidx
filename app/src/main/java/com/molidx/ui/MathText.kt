package com.molidx.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 轻量离线 LaTeX 渲染（不依赖 WebView/Katex）：
 * 支持 $$...$$ 分隔公式，以及 \frac、\sqrt、上下标、\left/\right、常见希腊字母与运算符、
 * \text/\mathrm、矩阵 pmatrix/bmatrix。
 * 文本中的数学公式统一被 $$...$$ 包裹后交给这里渲染。
 */
@Composable
fun MathRichText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF263238),
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 23.sp,
) {
    val parts = remember(text) { splitMathParts(text) }
    Column(modifier) {
        parts.forEach { part ->
            when (part) {
                is MathPart.Plain -> {
                    val t = part.text.trim('\n').replace("```", "").replace("**", "")
                    if (t.isNotBlank()) {
                        Text(
                            text = t,
                            color = color,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                        )
                    }
                }
                is MathPart.Formula -> {
                    MathFormula(part.latex, color, fontSize)
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

private sealed class MathPart {
    data class Plain(val text: String) : MathPart()
    data class Formula(val latex: String) : MathPart()
}

private fun splitMathParts(text: String): List<MathPart> {
    val out = mutableListOf<MathPart>()
    var i = 0
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) {
            out.add(MathPart.Plain(plain.toString()))
            plain.setLength(0)
        }
    }
    while (i < text.length) {
        val rest = text.substring(i)
        // 1) $$...$$
        if (rest.startsWith("$$")) {
            val end = text.indexOf("$$", i + 2)
            if (end > i + 2) {
                flush(); out.add(MathPart.Formula(text.substring(i + 2, end))); i = end + 2; continue
            }
        }
        // 2) \[...\] 或 \(...\)
        if (rest.startsWith("\\[") || rest.startsWith("\\(")) {
            val close = if (rest.startsWith("\\[")) "\\]" else "\\)"
            val openLen = 2
            val end = text.indexOf(close, i + openLen)
            if (end > i + openLen) {
                flush(); out.add(MathPart.Formula(text.substring(i + openLen, end))); i = end + 2; continue
            }
        }
        // 3) 单个 $...$（同一行内，避免把价格/普通美元符号误判）
        if (text[i] == '$' && (i == 0 || text[i - 1] != '\\')) {
            val end = text.indexOf('$', i + 1)
            if (end > i + 1) {
                val inner = text.substring(i + 1, end)
                if (!inner.contains('\n') && inner.isNotBlank()) {
                    flush(); out.add(MathPart.Formula(inner)); i = end + 1; continue
                }
            }
        }
        plain.append(text[i])
        i++
    }
    flush()
    return out
}

@Composable
private fun MathFormula(latex: String, color: Color, fontSize: TextUnit) {
    val density = LocalDensity.current
    val sizePx = with(density) { fontSize.toPx() }
    val box = remember(latex, sizePx) { MathLayout.render(latex, sizePx) }
    val argb = color.toArgb()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxWidth = constraints.maxWidth.toFloat()
        val scale = if (box.width > maxWidth && box.width > 0f) maxWidth / box.width else 1f
        val heightPx = (box.ascent + box.descent) * scale + sizePx * 0.2f
        val heightDp = with(density) { heightPx.toDp() }
        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            drawIntoCanvas { canvas ->
                val nc: Canvas = canvas.nativeCanvas
                val x = ((size.width - box.width * scale) / 2f).coerceAtLeast(0f)
                val y = box.ascent * scale + sizePx * 0.1f
                nc.save()
                nc.translate(x, y)
                nc.scale(scale, scale)
                box.draw(nc, 0f, 0f, argb)
                nc.restore()
            }
        }
    }
}

/** 布局盒：以基线为原点，测量宽、基线以上 ascent、基线以下 descent */
private class MBox(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val draw: (Canvas, Float, Float, Int) -> Unit,
)

private object MathLayout {
    fun render(latex: String, size: Float): MBox {
        return try {
            val parser = Parser(latex, size)
            val box = parser.parseRow(stopAtBrace = false)
            if (box.width <= 0f) textBox(latex, size, upright = false, color = 0) else box
        } catch (_: Throwable) {
            textBox(latex, size, upright = false, color = 0)
        }
    }

    fun paint(size: Float, upright: Boolean): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create("serif", if (upright) Typeface.NORMAL else Typeface.ITALIC)
    }

    fun textBox(text: String, size: Float, upright: Boolean, color: Int): MBox {
        val p = paint(size, upright)
        val fm = p.fontMetrics
        val w = p.measureText(text).coerceAtLeast(size * 0.2f)
        return MBox(w, -fm.ascent, fm.descent) { c, x, y, col ->
            p.color = if (col != 0) col else color
            c.drawText(text, x, y, p)
        }
    }

    private val commands: Map<String, String> = mapOf(
        "cdot" to "·", "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "neq" to "≠", "ne" to "≠",
        "approx" to "≈", "equiv" to "≡", "to" to "→", "rightarrow" to "→", "leftarrow" to "←",
        "Rightarrow" to "⇒", "infty" to "∞", "sum" to "∑", "prod" to "∏", "int" to "∫",
        "oint" to "∮", "partial" to "∂", "nabla" to "∇", "in" to "∈", "notin" to "∉",
        "subset" to "⊂", "subseteq" to "⊆", "cup" to "∪", "cap" to "∩", "forall" to "∀", "exists" to "∃",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
        "zeta" to "ζ", "eta" to "η", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
        "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
        "phi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω", "Gamma" to "Γ", "Delta" to "Δ",
        "Theta" to "Θ", "Lambda" to "Λ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Omega" to "Ω",
        "circ" to "°", "degree" to "°", "angle" to "∠", "perp" to "⊥", "parallel" to "∥",
        "ldots" to "…", "cdots" to "⋯", "dots" to "…", "prime" to "′", "therefore" to "∴",
        "because" to "∵", "overline" to "‾", "langle" to "⟨", "rangle" to "⟩", "lvert" to "|", "rvert" to "|",
    )

    private class Parser(private val src: String, private val size: Float) {
        private var pos = 0

        fun parseRow(stopAtBrace: Boolean): MBox {
            val items = mutableListOf<MBox>()
            while (pos < src.length) {
                skipSpaces()
                if (pos >= src.length) break
                val ch = src[pos]
                if (stopAtBrace && ch == '}') {
                    pos++
                    break
                }
                if (ch == '\\' && src.startsWith("\\right", pos)) {
                    // \right) 或 \right. ：包裹在 \left...\right 里的内容由 parseAtom 处理
                    break
                }
                if (ch == '^' || ch == '_') {
                    pos++
                    val arg = parseArg()
                    val base = items.removeLastOrNull() ?: textBox("", size, true, 0)
                    items.add(attachScript(base, arg, sup = ch == '^'))
                    continue
                }
                val atom = parseAtom()
                if (atom != null) items.add(atom)
            }
            return row(items)
        }

        private fun attachScript(base: MBox, arg: MBox, sup: Boolean): MBox {
            val baseNode = if (base is ScriptBox) base else null
            val script = baseNode ?: ScriptBox(base, null, null)
            val next = if (sup) ScriptBox(script.base, script.sup ?: arg, script.sub)
            else ScriptBox(script.base, script.sup, script.sub ?: arg)
            return next.layout(size)
        }

        private fun parseArg(): MBox {
            skipSpaces()
            if (pos >= src.length) return textBox("", size, true, 0)
            return when (src[pos]) {
                '{' -> {
                    pos++
                    parseRow(stopAtBrace = true) ?: textBox("", size, true, 0)
                }
                '\\' -> parseCommand() ?: textBox("", size, true, 0)
                else -> {
                    val c = src[pos].toString()
                    pos++
                    textBox(c, size, upright = !c[0].isLetter(), color = 0)
                }
            }
        }

        private fun parseAtom(): MBox? {
            val ch = src[pos]
            if (ch == '{') {
                pos++
                return parseRow(stopAtBrace = true)
            }
            if (ch == '\\') return parseCommand() ?: textBox("", size, true, 0)
            if (ch == '&') {
                pos++
                return null
            }
            if (ch == '\n') {
                pos++
                return null
            }
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos]
                if (c == '^' || c == '_' || c == '{' || c == '}' || c == '&' || c == '\\' || c.isWhitespace()) break
                sb.append(c)
                pos++
            }
            if (sb.isEmpty()) {
                pos++
                return null
            }
            val text = sb.toString()
            val upright = text.any { it.isDigit() } || text.any { !it.isLetter() }
            // 多字母变量名（如 sin、km）按正体逐字排列；单字母用斜体
            return if (text.length == 1) textBox(text, size, upright = !text[0].isLetter(), color = 0)
            else row(text.map { textBox(it.toString(), size, upright = upright || it.isLetter() && text.length > 1, color = 0) })
        }

        private fun parseCommand(): MBox? {
            pos++ // skip backslash
            if (pos >= src.length) return textBox("\\", size, true, 0)
            if (!src[pos].isLetter()) {
                val c = src[pos]; pos++
                return when (c) {
                    ',' -> spaceBox(0.17f)
                    ';' -> spaceBox(0.28f)
                    ':' -> spaceBox(0.22f)
                    '!' -> spaceBox(-0.1f)
                    ' ' -> spaceBox(0.25f)
                    '{', '}' -> textBox(c.toString(), size, true, 0)
                    '\\' -> null
                    else -> textBox(c.toString(), size, true, 0)
                }
            }
            val start = pos
            while (pos < src.length && src[pos].isLetter()) pos++
            val name = src.substring(start, pos)
            return when (name) {
                "frac", "dfrac", "tfrac" -> {
                    val num = parseArg()
                    val den = parseArg()
                    fracBox(num, den)
                }
                "sqrt" -> {
                    skipSpaces()
                    var index: MBox? = null
                    if (pos < src.length && src[pos] == '[') {
                        val end = src.indexOf(']', pos)
                        if (end > pos) {
                            val idxSrc = src.substring(pos + 1, end)
                            index = Parser(idxSrc, size * 0.62f).parseRow(false)
                            pos = end + 1
                        }
                    }
                    val body = parseArg()
                    sqrtBox(body, index)
                }
                "text", "textrm", "mathrm", "operatorname", "mathbf", "textbf" -> {
                    val raw = readRawGroup()
                    val upright = name != "mathbf" && name != "textbf"
                    if (name == "mathbf" || name == "textbf") boldTextBox(raw) else textBox(raw, size, upright, 0)
                }
                "left" -> {
                    skipSpaces()
                    if (pos < src.length) {
                        val open = delimiterAt()
                        val body = parseRow(stopAtBrace = false)
                        // parseRow 在 \right 前返回，吃掉 \right 与结束符
                        if (src.startsWith("\\right", pos)) {
                            pos += "\\right".length
                            skipSpaces()
                            if (pos < src.length) delimiterAt()
                        }
                        wrapDelim(body, open)
                    } else null
                }
                "right" -> {
                    skipSpaces()
                    if (pos < src.length) delimiterAt()
                    null
                }
                "begin" -> parseEnvironment()
                "end" -> {
                    readRawGroup()
                    null
                }
                "quad" -> spaceBox(1f)
                "qquad" -> spaceBox(2f)
                "displaystyle", "textstyle" -> null
                else -> {
                    val sym = commands[name]
                    if (sym != null) {
                        val italic = name.first().isLowerCase() && name.length > 1 &&
                            name in setOf("alpha", "beta", "gamma", "delta", "epsilon", "zeta", "eta", "theta",
                                "lambda", "mu", "nu", "xi", "pi", "rho", "sigma", "tau", "phi", "chi", "psi", "omega")
                        textBox(sym, size, upright = !italic, color = 0)
                    } else {
                        // 未知命令按正体文字原样输出，不丢内容
                        textBox(name, size, true, 0)
                    }
                }
            }
        }

        private fun delimiterAt(): String {
            skipSpaces()
            if (pos >= src.length) return ""
            return if (src[pos] == '\\') {
                pos += 1
                val s = pos
                while (pos < src.length && src[pos].isLetter()) pos++
                when (src.substring(s, pos)) {
                    "langle" -> "⟨"; "rangle" -> "⟩"; "lvert" -> "|"; "rvert" -> "|";
                    "{" -> "{"; "}" -> "}"; else -> ""
                }
            } else {
                val c = src[pos].toString(); pos++
                if (c == ".") "" else c
            }
        }

        private fun readRawGroup(): String {
            skipSpaces()
            if (pos >= src.length) return ""
            if (src[pos] != '{') {
                val c = src[pos].toString(); pos++; return c
            }
            var depth = 0
            val start = pos + 1
            while (pos < src.length) {
                when (src[pos]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            val out = src.substring(start, pos)
                            pos++
                            return out
                        }
                    }
                }
                pos++
            }
            return src.substring(start)
        }

        private fun parseEnvironment(): MBox? {
            val env = readRawGroup()
            val bodyStart = pos
            val endMarker = "\\end{$env}"
            val end = src.indexOf(endMarker, bodyStart)
            if (end < 0) return null
            val body = src.substring(bodyStart, end)
            pos = end + endMarker.length
            val rows = body.split("\\\\").map { it.trim() }.filter { it.isNotEmpty() }
            val cells = rows.map { r -> r.split("&").map { c -> Parser(c.trim(), size).parseRow(false) } }
            if (cells.isEmpty()) return null
            val cols = cells.maxOf { it.size }
            val colW = FloatArray(cols) { c ->
                cells.maxOfOrNull { row -> row.getOrNull(c)?.width ?: 0f } ?: 0f
            }
            val rowGap = size * 0.25f
            val rowH = cells.map { row -> row.maxOfOrNull { it.ascent + it.descent } ?: size }
            val matrixW = colW.sum() + (cols - 1) * size * 0.6f
            val matrixH = rowH.sum() + (cells.size - 1) * rowGap
            val bracketW = size * 0.4f
            val totalW = matrixW + bracketW * 2
            val asc = matrixH / 2 + size * 0.3f
            val desc = matrixH / 2 + size * 0.1f
            val box = MBox(totalW, asc, desc) { c, x, y, col ->
                val top = y - asc
                val bottom = y + desc
                val pw = 1.6f * size / 15f
                // 左右括号
                c.drawLine(x + bracketW * 0.25f, top, x + bracketW, top, paint(size, true).apply { color = col; strokeWidth = pw })
                c.drawLine(x + bracketW * 0.25f, top, x + bracketW * 0.25f, bottom, paint(size, true).apply { color = col; strokeWidth = pw })
                c.drawLine(x + bracketW * 0.25f, bottom, x + bracketW, bottom, paint(size, true).apply { color = col; strokeWidth = pw })
                c.drawLine(x + totalW - bracketW * 0.25f, top, x + totalW - bracketW, top, paint(size, true).apply { color = col; strokeWidth = pw })
                c.drawLine(x + totalW - bracketW * 0.25f, top, x + totalW - bracketW * 0.25f, bottom, paint(size, true).apply { color = col; strokeWidth = pw })
                c.drawLine(x + totalW - bracketW * 0.25f, bottom, x + totalW - bracketW, bottom, paint(size, true).apply { color = col; strokeWidth = pw })
                var cy = top
                cells.forEachIndexed { r, row ->
                    val rh = rowH[r]
                    var cx = x + bracketW
                    row.forEachIndexed { ci, cell ->
                        val cellAsc = (rh - (cell.ascent + cell.descent)) / 2 + cell.ascent
                        cell.draw(c, cx + (colW[ci] - cell.width) / 2f, cy + cellAsc, col)
                        cx += colW[ci] + size * 0.6f
                    }
                    cy += rh + rowGap
                }
            }
            return box
        }

        private fun spaceBox(em: Float): MBox = MBox(size * em, 0f, 0f) { _, _, _, _ -> }

        private fun row(items: List<MBox>): MBox {
            if (items.isEmpty()) return MBox(0f, 0f, 0f) { _, _, _, _ -> }
            if (items.size == 1) return items[0]
            var w = 0f
            var asc = 0f
            var desc = 0f
            items.forEach { w += it.width; asc = maxOf(asc, it.ascent); desc = maxOf(desc, it.descent) }
            return MBox(w, asc, desc) { c, x, y, col ->
                var cx = x
                items.forEach { b ->
                    b.draw(c, cx, y, col)
                    cx += b.width
                }
            }
        }

        private fun fracBox(num: MBox, den: MBox): MBox {
            val pad = size * 0.12f
            val gap = size * 0.16f
            val w = maxOf(num.width, den.width) + pad * 2
            val barY = -size * 0.28f
            val numBottom = barY - gap
            val denTop = barY + gap
            val asc = -(numBottom - (num.ascent + num.descent))
            val desc = denTop + (den.ascent + den.descent)
            val totalAsc = maxOf(asc, num.ascent) + size * 0.05f
            val totalDesc = maxOf(desc, den.descent) + size * 0.05f
            return MBox(w, totalAsc, totalDesc) { c, x, y, col ->
                val center = x + w / 2f
                val by = y + barY
                num.draw(c, center - num.width / 2f, by - gap - num.descent, col)
                den.draw(c, center - den.width / 2f, by + gap + den.ascent, col)
                val p = paint(size, true).apply { color = col; strokeWidth = size * 0.05f }
                c.drawLine(x + pad * 0.4f, by, x + w - pad * 0.4f, by, p)
            }
        }

        private fun sqrtBox(body: MBox, index: MBox?): MBox {
            val idxW = index?.width ?: 0f
            val signW = size * 0.72f
            val w = idxW + signW + body.width + size * 0.1f
            val asc = body.ascent + size * 0.28f
            val desc = body.descent + size * 0.06f
            return MBox(w, asc, desc) { c, x, y, col ->
                val p = paint(size, true).apply { color = col; strokeWidth = size * 0.055f; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
                val top = y - body.ascent - size * 0.16f
                val bottom = y + body.descent + size * 0.04f
                val xs = x + idxW
                val path = android.graphics.Path().apply {
                    moveTo(xs + signW * 0.08f, bottom - size * 0.25f)
                    lineTo(xs + signW * 0.28f, bottom - size * 0.15f)
                    lineTo(xs + signW * 0.52f, top)
                    lineTo(xs + signW + body.width + size * 0.05f, top)
                }
                c.drawPath(path, p)
                index?.let { it.draw(c, x, y - body.ascent * 0.55f, col) }
                body.draw(c, xs + signW, y, col)
            }
        }

        private fun wrapDelim(body: MBox, open: String): MBox {
            if (open.isEmpty()) return body
            val d = textBox(open, size * 1.15f, true, 0)
            return row(listOf(d, body))
        }

        private fun boldTextBox(text: String): MBox {
            val p = paint(size, true)
            p.typeface = Typeface.create("serif", Typeface.BOLD)
            val fm = p.fontMetrics
            return MBox(p.measureText(text), -fm.ascent, fm.descent) { c, x, y, col ->
                p.color = col
                c.drawText(text, x, y, p)
            }
        }

        private fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }

    /** 基 + 上标/下标（先占位，attachScript 时用 size 布局；这里按初始大小近似） */
    private class ScriptBox(val base: MBox, val sup: MBox?, val sub: MBox?) {
        fun layout(size: Float): MBox {
            val scale = 0.64f
            val supW = sup?.width?.times(scale) ?: 0f
            val subW = sub?.width?.times(scale) ?: 0f
            val scriptW = maxOf(supW, subW)
            val upShift = size * 0.42f
            val downShift = size * 0.22f
            val asc = maxOf(base.ascent, if (sup != null) upShift + sup.ascent * scale else 0f)
            val desc = maxOf(base.descent, if (sub != null) downShift + sub.descent * scale + sub.ascent * scale * 0.25f else 0f)
            return MBox(base.width + scriptW + size * 0.04f, asc, desc) { c, x, y, col ->
                base.draw(c, x, y, col)
                sup?.let {
                    c.save()
                    val sx = x + base.width + size * 0.02f
                    val sy = y - upShift
                    c.translate(sx, sy)
                    c.scale(scale, scale)
                    val sb = scaledBox(it, scale)
                    sb.drawScaled(c, 0f, 0f, col)
                    c.restore()
                }
                sub?.let {
                    c.save()
                    val sx = x + base.width + size * 0.02f
                    val sy = y + downShift
                    c.translate(sx, sy)
                    c.scale(scale, scale)
                    val sb = scaledBox(it, scale)
                    sb.drawScaled(c, 0f, 0f, col)
                    c.restore()
                }
            }
        }

        private fun scaledBox(b: MBox, s: Float): MBox = MBox(b.width * s, b.ascent * s, b.descent * s, b.draw)
        private fun MBox.drawScaled(c: Canvas, x: Float, y: Float, col: Int) = draw(c, x, y, col)
    }
}
