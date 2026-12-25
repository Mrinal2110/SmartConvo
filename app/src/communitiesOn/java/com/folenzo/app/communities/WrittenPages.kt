package com.folenzo.app.communities

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.ui.BookSerif

/** The size every page is laid out at, in dp. It is shown smaller or bigger than this, never laid out again. */
internal const val PAGE_W = 320f
internal const val PAGE_H = 427f

/** One laid-out page: what to draw on it, and its words for a screen reader. */
internal class WrittenPage(private val marks: List<DrawScope.() -> Unit>, val words: String) {
    fun drawOn(scope: DrawScope) = marks.forEach { scope.it() }
}

/**
 * Lays a Word, text or sheet file out as pages of paper, in the order folenzo's own reader found its text. The measuring is
 * done once at [PAGE_W], so a page looks the same small and full screen. [emit] gets each page as soon as it is ready.
 */
internal class PageMaker(private val measurer: TextMeasurer, private val density: Density, private val emit: (WrittenPage) -> Unit) {
    private val px = density.density
    private val ink = Color(0xFF16181B)
    private val line = Color(0xFFDFE2E5)
    private val left = 24 * px
    private val wide = (PAGE_W - 48) * px
    private val top = 26 * px
    private val bottom = (PAGE_H - 24) * px

    private var marks = mutableListOf<DrawScope.() -> Unit>()
    private var words = StringBuilder()
    private var y = top

    fun make(blocks: List<Block>) {
        for (piece in pieces(blocks)) when (piece) {
            is Piece.Passage -> if (piece.block.kind == BlockKind.HEADING) heading(piece.block.text.trim()) else flow(piece.block.text.trim(), BODY, 9 * px)
            is Piece.Table -> table(piece)
        }
        finish()
    }

    private fun finish() {
        if (marks.isEmpty()) return
        emit(WrittenPage(marks, words.toString().trim()))
        marks = mutableListOf(); words = StringBuilder(); y = top
    }

    private fun measure(text: String, style: TextStyle, width: Float) =
        measurer.measure(text, style, constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)), density = density, skipCache = true)

    private fun heading(text: String) {
        // A heading never stands alone at the foot of a page.
        if (y > top && y + measure(text, HEAD, wide).size.height + 50 * px > bottom) finish()
        flow(text, HEAD, 10 * px)
    }

    /** Text that runs on to the next page where this one ends, between two lines. */
    private fun flow(text: String, style: TextStyle, after: Float) {
        var rest = text
        while (rest.isNotEmpty()) {
            val laid = measure(rest, style, wide)
            val fits = (0 until laid.lineCount).count { y + laid.getLineBottom(it) <= bottom }
            if (fits == 0) { if (y == top) { put(laid, rest); finish(); return }; finish(); continue }
            if (fits == laid.lineCount) { put(laid, rest); y += laid.size.height + after; return }
            val cut = laid.getLineEnd(fits - 1)
            val part = rest.substring(0, cut).trimEnd()
            put(measure(part, style, wide), part)
            rest = rest.substring(cut).trimStart()
            finish()
        }
    }

    private fun put(laid: TextLayoutResult, text: String) {
        val at = Offset(left, y)
        marks += { drawText(laid, topLeft = at) }
        words.append(text).append('\n')
    }

    /** A table is made smaller to fit the page; columns that still don't fit follow on pages of their own, as when printing. */
    private fun table(t: Piece.Table) {
        val cols = t.rows.maxOf { it.size }
        val room = (PAGE_W - 32) * px
        val natural = List(cols) { c -> t.rows.take(200).maxOf { row -> measure(row.getOrElse(c) { "" }, CELL, 150 * px).size.width.toFloat() }.coerceAtLeast(12 * px) + 17 * px }
        val small = (room / natural.sum()).coerceIn(SMALLEST, 1f)
        val groups = mutableListOf<MutableList<Int>>()
        var used = Float.MAX_VALUE
        natural.forEachIndexed { c, w -> if (used + w * small > room + 1) { groups += mutableListOf<Int>(); used = 0f }; groups.last() += c; used += w * small }
        groups.forEachIndexed { g, columns ->
            if (g > 0) finish()
            val spare = if (groups.size == 1) (room / (natural.sum() * small)).coerceAtLeast(1f) else 1f
            rows(t, columns, columns.map { natural[it] * small * spare }, small)
        }
        y += 14 * px
    }

    private fun rows(t: Piece.Table, columns: List<Int>, widths: List<Float>, small: Float) {
        val x0 = 16 * px
        val padX = 8 * px * small; val padY = 7 * px * small
        t.rows.forEachIndexed { r, row ->
            val head = r < t.head
            val total = row.firstOrNull()?.trim().equals("total", true)
            val style = CELL.copy(fontSize = CELL.fontSize * small, lineHeight = CELL.lineHeight * small, fontWeight = if (head) FontWeight.SemiBold else if (total) FontWeight.Bold else null)
            val laid = columns.mapIndexed { i, c ->
                val text = row.getOrElse(c) { "" }
                val w = (widths[i] - 2 * padX).coerceAtLeast(1f)
                measurer.measure(text, if (NUMBER.matches(text.trim())) style.copy(textAlign = TextAlign.End) else style, constraints = Constraints.fixedWidth(w.toInt().coerceAtLeast(1)), density = density, skipCache = true)
            }
            val high = laid.maxOf { it.size.height } + 2 * padY
            if (y + high > bottom && y > top) finish()
            val from = y
            marks += {
                var x = x0
                laid.forEachIndexed { i, cell ->
                    if (head || total) drawRect(if (head) Color(0xFFEEF1F3) else Color(0xFFF7F8F9), Offset(x, from), Size(widths[i], high))
                    drawRect(line, Offset(x, from), Size(widths[i], high), style = Stroke(1 * px))
                    drawText(cell, topLeft = Offset(x + padX, from + padY))
                    x += widths[i]
                }
            }
            words.append(columns.joinToString(", ") { row.getOrElse(it) { "" } }).append('\n')
            y += high
        }
    }

    private val HEAD = TextStyle(color = ink, fontFamily = BookSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp)
    private val BODY = TextStyle(color = ink, fontFamily = BookSerif, fontSize = 14.sp, lineHeight = 21.sp)
    private val CELL = TextStyle(color = ink, fontFamily = com.folenzo.app.ui.Serif, fontSize = 14.sp, lineHeight = 19.sp)

    private companion object {
        const val SMALLEST = 0.55f
        val NUMBER = Regex("[-+(]?[₹$€£]?\\s?[\\d,]+(\\.\\d+)?\\s?%?\\)?")
    }
}
