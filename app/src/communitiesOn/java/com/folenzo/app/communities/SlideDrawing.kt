package com.folenzo.app.communities

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.TabStopSpan
import android.util.LruCache
import com.folenzo.app.engine.slides.Align
import com.folenzo.app.engine.slides.Anchor
import com.folenzo.app.engine.slides.Fill
import com.folenzo.app.engine.slides.Line
import com.folenzo.app.engine.slides.Outline
import com.folenzo.app.engine.slides.Para
import com.folenzo.app.engine.slides.Run
import com.folenzo.app.engine.slides.Shape
import com.folenzo.app.engine.slides.Slide
import com.folenzo.app.engine.slides.SlideDeck
import com.folenzo.app.engine.slides.Space
import com.folenzo.app.engine.slides.Table
import com.folenzo.app.engine.slides.TextBox
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The slides of a PowerPoint file, drawn on this phone the way their maker designed them. */
internal class SlidePages(private val deck: SlideDeck) : PagePictures {
    override val count = deck.count
    override val high = deck.height / deck.width
    private val turn = Mutex()
    @Volatile private var closed = false
    private val said = arrayOfNulls<String>(count)
    private val kept = object : LruCache<String, Bitmap>(KEPT) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    override fun words(index: Int): String? = said.getOrNull(index)

    override suspend fun page(index: Int, wide: Int): Bitmap? {
        val key = "$index@$wide"
        kept.get(key)?.let { return it }
        return withContext(Dispatchers.Default) {
            turn.withLock {
                if (closed) return@withLock null
                kept.get(key) ?: try { draw(index, wide).also { kept.put(key, it) } } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            }
        }
    }

    private fun draw(index: Int, wide: Int): Bitmap {
        val slide = deck.slide(index)
        said[index] = slide.words
        val picture = Bitmap.createBitmap(wide, (wide * high.coerceAtMost(6f)).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        picture.eraseColor(Color.WHITE)
        val k = wide / deck.width
        SlidePainter(Canvas(picture).apply { scale(k, k) }, k, images(slide, wide)).draw(slide, deck.width, deck.height)
        return picture
    }

    /** The slide's pictures, no bigger than they can be seen. One the phone can't read is null. */
    private fun images(slide: Slide, wide: Int): Map<String, Bitmap?> = deck.pictures(slide.pictures).mapValues { (_, bytes) ->
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 1; while (max(size.outWidth, size.outHeight) / (inSampleSize * 2) >= wide) inSampleSize *= 2 })
    }

    override fun close() { closed = true; kept.evictAll() }

    companion object {
        private const val KEPT = 48 shl 20
        private val ENDINGS = setOf("pptx", "ppsx")

        /** Null when it isn't a PowerPoint file, or one whose slides can't be found: its words are shown then. */
        fun of(ending: String, bytes: ByteArray): SlidePages? = if (ending !in ENDINGS && !(ending == "bin" && SlideDeck.looksLike(bytes))) null else try { SlidePages(SlideDeck.open(bytes)) } catch (_: Exception) { null }
    }
}

/** Draws one slide. The canvas counts in points; [k] is how many pixels one of them is. */
internal class SlidePainter(private val canvas: Canvas, private val k: Float, private val images: Map<String, Bitmap?>) {
    fun draw(slide: Slide, w: Float, h: Float) {
        slide.background?.let { fill(it, box(w, h), w, h, null) }
        for (s in slide.shapes) {
            val at = canvas.save()
            // One thing that can't be drawn never takes the rest of the slide with it.
            runCatching { shape(s) }
            canvas.restoreToCount(at)
        }
    }

    private fun box(w: Float, h: Float) = Path().apply { addRect(0f, 0f, w, h, Path.Direction.CW) }

    private fun shape(s: Shape) {
        canvas.translate(s.x, s.y)
        if (s.turn != 0f) canvas.rotate(s.turn, s.w / 2, s.h / 2)
        s.table?.let { table(it); return }
        if (s.outlines.isNotEmpty()) {
            canvas.save()
            canvas.scale(if (s.flipH) -1f else 1f, if (s.flipV) -1f else 1f, s.w / 2, s.h / 2)
            s.outlines.forEachIndexed { i, o ->
                val p = path(o)
                val f = s.fill
                if (f != null && o.filled) {
                    fill(f, p, s.w, s.h, s.shadow?.takeIf { i == 0 }?.let { Dark(it.color, it.blur, if (s.flipH) -it.dx else it.dx, if (s.flipV) -it.dy else it.dy) })
                    if (o.shade != 0f) canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (o.shade < 0) Color.argb((-o.shade * 255).toInt(), 0, 0, 0) else Color.argb((o.shade * 255).toInt(), 255, 255, 255) })
                }
                val l = s.line
                if (l != null && o.stroked) stroke(l, p, s.w, s.h)
            }
            canvas.restore()
        }
        s.text?.let { t ->
            if (s.flipV) canvas.rotate(180f, s.w / 2, s.h / 2)
            canvas.translate(s.textAt.l, s.textAt.t)
            text(t, s.textAt.r - s.textAt.l, s.textAt.b - s.textAt.t)
        }
    }

    private fun path(o: Outline) = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        var i = 0
        val p = o.points
        for (op in o.ops) when (op) {
            'M' -> { moveTo(p[i], p[i + 1]); i += 2 }
            'L' -> { lineTo(p[i], p[i + 1]); i += 2 }
            'C' -> { cubicTo(p[i], p[i + 1], p[i + 2], p[i + 3], p[i + 4], p[i + 5]); i += 6 }
            else -> close()
        }
    }

    // ------------------------------------------------------------------ colour

    private class Dark(val color: Int, val blur: Float, val dx: Float, val dy: Float)

    private fun paint(f: Fill, w: Float, h: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
        when (f) {
            is Fill.Solid -> color = f.color
            is Fill.Gradient -> {
                val colors = f.stops.map { it.second }.toIntArray(); val at = f.stops.map { it.first.coerceIn(0f, 1f) }.toFloatArray()
                shader = if (f.round) RadialGradient(w / 2, h / 2, (hypot(w, h) / 2).coerceAtLeast(0.1f), colors, at, Shader.TileMode.CLAMP) else {
                    val a = Math.toRadians(f.angle.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
                    val far = (abs(w * c) + abs(h * s)) / 2
                    LinearGradient(w / 2 - c * far, h / 2 - s * far, w / 2 + c * far, h / 2 + s * far, colors, at, Shader.TileMode.CLAMP)
                }
            }
            is Fill.Picture -> color = NO_PICTURE
        }
    }

    private fun fill(f: Fill, p: Path, w: Float, h: Float, dark: Dark?) {
        if (f is Fill.Picture) { picture(f, p, w, h, dark); return }
        val how = paint(f, w, h)
        val solid = (f as? Fill.Solid)?.color?.ushr(24) ?: 255
        if (dark != null && solid > 200) shade(p, dark)
        canvas.drawPath(p, how)
    }

    /** The shadow stands under the shape, so it is drawn first and the shape covers the rest. */
    private fun shade(p: Path, d: Dark) {
        val how = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = d.color; if (d.blur > 0.3f) maskFilter = android.graphics.BlurMaskFilter(d.blur / 2, android.graphics.BlurMaskFilter.Blur.NORMAL) }
        canvas.save(); canvas.translate(d.dx, d.dy); canvas.drawPath(p, how); canvas.restore()
    }

    private fun picture(f: Fill.Picture, p: Path, w: Float, h: Float, dark: Dark?) {
        val b = images[f.part]
        if (b == null) { canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NO_PICTURE }); return }
        if (dark != null && !b.hasAlpha() && f.alpha > 0.8f) shade(p, dark)
        val how = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { 
            alpha = (f.alpha * 255).roundToInt().coerceIn(0, 255)
            f.tones?.let { (dark, light) -> // from the dark colour to the light one, by how bright each point is
                val m = FloatArray(20)
                for ((row, shift) in listOf(16, 8, 0).withIndex()) { val a = dark ushr shift and 255; val b = light ushr shift and 255; for ((c, part) in listOf(0.299f, 0.587f, 0.114f).withIndex()) m[row * 5 + c] = (b - a) / 255f * part; m[row * 5 + 4] = a.toFloat() }
                m[18] = 1f
                colorFilter = android.graphics.ColorMatrixColorFilter(m)
            }
        }
        if (f.tile) {
            how.shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(0.75f, 0.75f) }) }
            canvas.drawPath(p, how)
            return
        }
        // Where the whole picture would be, so that the part left after cropping fills its place.
        val x0 = f.inset.l * w; val y0 = f.inset.t * h; val x1 = w - f.inset.r * w; val y1 = h - f.inset.b * h
        val cw = (1 - f.crop.l - f.crop.r).coerceAtLeast(0.001f); val ch = (1 - f.crop.t - f.crop.b).coerceAtLeast(0.001f)
        val fw = (x1 - x0) / cw; val fh = (y1 - y0) / ch
        val whole = RectF(x0 - f.crop.l * fw, y0 - f.crop.t * fh, x0 - f.crop.l * fw + fw, y0 - f.crop.t * fh + fh)
        val place = Matrix().apply { setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), whole, Matrix.ScaleToFit.FILL) }
        if (whole.left > 0.5f || whole.top > 0.5f || whole.right < w - 0.5f || whole.bottom < h - 0.5f) { canvas.save(); canvas.clipPath(p); canvas.drawBitmap(b, place, how); canvas.restore(); return }
        how.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) }
        canvas.drawPath(p, how)
    }

    private fun stroke(l: Line, p: Path, w: Float, h: Float) {
        val how = paint(l.fill, w.coerceAtLeast(1f), h.coerceAtLeast(1f)).apply {
            style = Paint.Style.STROKE
            strokeWidth = l.width.coerceAtLeast(0.8f / k)
            strokeJoin = Paint.Join.ROUND
            if (l.round) strokeCap = Paint.Cap.ROUND
            if (l.dash.isNotEmpty()) pathEffect = DashPathEffect(l.dash.toFloatArray(), 0f)
        }
        canvas.drawPath(p, how)
        if (l.head == null && l.tail == null) return
        val m = PathMeasure(p, false)
        val at = FloatArray(2); val way = FloatArray(2)
        fun tip(kind: String, start: Boolean) {
            if (!m.getPosTan(if (start) 0f else m.length, at, way)) return
            val s = max(l.width, 2f) * 3
            val a = Math.toDegrees(atan2(way[1], way[0]).toDouble()).toFloat() + if (start) 180f else 0f
            canvas.save(); canvas.translate(at[0], at[1]); canvas.rotate(a)
            val end = Path().apply { when (kind) {
                "oval" -> addOval(-s / 2, -s / 2, s / 2, s / 2, Path.Direction.CW)
                "diamond" -> { moveTo(-s / 2, 0f); lineTo(0f, -s / 2); lineTo(s / 2, 0f); lineTo(0f, s / 2); close() }
                "arrow" -> { moveTo(-s, -s / 2); lineTo(0f, 0f); lineTo(-s, s / 2) }
                "stealth" -> { moveTo(0f, 0f); lineTo(-s, -s / 2); lineTo(-s * 0.6f, 0f); lineTo(-s, s / 2); close() }
                else -> { moveTo(0f, 0f); lineTo(-s, -s / 2); lineTo(-s, s / 2); close() }
            } }
            canvas.drawPath(end, Paint(how).apply { pathEffect = null; if (kind != "arrow") style = Paint.Style.FILL })
            canvas.restore()
        }
        l.head?.let { tip(it, true) }
        while (m.nextContour()) Unit
        m.setPath(p, false)
        l.tail?.let { tip(it, false) }
    }

    // ------------------------------------------------------------------ words

    private class Laid(val layout: StaticLayout, val x: Float, val y: Float, val mark: StaticLayout?, val markX: Float)
    private class Written(val lines: List<Laid>, val high: Float)

    private fun text(t: TextBox, w: Float, h: Float) {
        if (t.turn != 0) {
            if (t.turn == 90) { canvas.translate(w, 0f); canvas.rotate(90f) } else { canvas.translate(0f, h); canvas.rotate(270f) }
            flat(t, h, w)
        } else flat(t, w, h)
    }

    private fun flat(t: TextBox, w: Float, h: Float) {
        val room = h - t.inset.t - t.inset.b
        val across = (w - t.inset.l - t.inset.r - (t.columns - 1) * t.between) / t.columns
        // The phone's letters can be a little wider than the maker's: a word that no longer fits its line isn't broken in two.
        var small = if (!t.wrap || across < 1) 1f else (across / longest(t)).let { if (it in 0.7f..1f) it * 0.98f else 1f }
        var laid = lay(t, w, small)
        if (t.columns > 1) { put(inColumns(laid, room, across + t.between, t.columns), t.inset.l, t.inset.t); return }
        if (t.shrink) while (laid.high > room + 1 && small > 0.4f && room > 4) { small -= 0.04f; laid = lay(t, w, small) }
        val y = when (t.anchor) { Anchor.TOP -> t.inset.t; Anchor.MIDDLE -> t.inset.t + (room - laid.high) / 2; Anchor.BOTTOM -> h - t.inset.b - laid.high }
        put(laid, t.inset.l, y)
    }

    /** The widest single word, with the space before its line. */
    private fun longest(t: TextBox): Float = t.paras.maxOf { p ->
        val from = max(p.left, p.left + p.indent)
        p.runs.maxOfOrNull { r -> val paint = TextPaint(PLAIN).also { Look(r, 1f).updateMeasureState(it) }; r.text.split(' ', '\n', '\t', '-', '/').maxOf { paint.measureText(it) } / FINE + from } ?: 0f
    }.coerceAtLeast(1f)

    /** Paragraphs one under another, going on at the top of the next column where one is full. */
    private fun inColumns(w: Written, room: Float, step: Float, columns: Int): Written {
        var column = 0; var top = 0f
        return Written(w.lines.map { p ->
            if (p.y - top + p.layout.height / FINE > room + 1 && p.y > top && column < columns - 1) { column++; top = p.y }
            Laid(p.layout, p.x + column * step, p.y - top, p.mark, p.markX)
        }, room)
    }

    private fun put(w: Written, x: Float, y: Float) {
        for (p in w.lines) {
            canvas.save()
            canvas.translate(x + p.x, y + p.y)
            canvas.scale(1 / FINE, 1 / FINE)
            p.layout.draw(canvas)
            p.mark?.let { canvas.translate(p.markX, (p.layout.getLineBaseline(0) - it.getLineBaseline(0)).toFloat()); it.draw(canvas) }
            canvas.restore()
        }
    }

    private fun lay(t: TextBox, w: Float, small: Float): Written {
        val room = ((w - t.inset.l - t.inset.r - (t.columns - 1) * t.between) / t.columns).coerceAtLeast(1f)
        val out = ArrayList<Laid>()
        var y = 0f
        t.paras.forEachIndexed { i, p ->
            val size = (p.runs.maxOfOrNull { it.size } ?: p.size) * small
            if (i > 0) y += gap(p.before, size, small)
            val body = SpannableStringBuilder()
            for (r in p.runs) { val at = body.length; body.append(r.text); body.setSpan(Look(r, small), at, body.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (body.isEmpty() || body.endsWith("\n")) { val at = body.length; body.append("\u200B"); body.setSpan(Look(Run("", p.size, 0, ""), small), at, body.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            val mark = p.bullet?.let { b -> val s = Look(Run(b.text, b.size, b.color, b.font), small); val c = SpannableStringBuilder(b.text).apply { setSpan(s, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                StaticLayout.Builder.obtain(c, 0, c.length, TextPaint(PLAIN), 1000 * FINE.toInt()).setIncludePad(false).build() }
            val from = (p.left + p.indent).coerceAtLeast(0f) * FINE
            val first = if (mark == null) from else max(p.left * FINE, from + mark.getLineWidth(0) + size * 0.15f * FINE)
            body.setSpan(LeadingMarginSpan.Standard(first.roundToInt(), (p.left * FINE).roundToInt()), 0, body.length, Spanned.SPAN_PARAGRAPH)
            body.setSpan(High(p, small), 0, body.length, Spanned.SPAN_PARAGRAPH)
            if ('\t' in body) for (n in 1..20) body.setSpan(TabStopSpan.Standard((n * 72 * FINE).toInt()), 0, body.length, Spanned.SPAN_PARAGRAPH)
            val paint = TextPaint(PLAIN).apply { textSize = size * FINE }
            val need = if (t.wrap) room else Layout.getDesiredWidth(body, paint) / FINE + first / FINE + 1
            val align = when (p.align) { Align.CENTER -> Layout.Alignment.ALIGN_CENTER; Align.END -> if (p.rtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE; else -> if (p.rtl && p.align == Align.START) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL }
            val layout = StaticLayout.Builder.obtain(body, 0, body.length, paint, (need * FINE).toInt().coerceAtLeast(1)).setIncludePad(false).setAlignment(align)
                .setTextDirection(if (p.rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .apply { if (p.align == Align.JUSTIFY) setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD) }.build()
            val x = if (t.wrap) 0f else when (p.align) { Align.CENTER -> (room - need) / 2; Align.END -> room - need; else -> if (t.centered) (room - need) / 2 else 0f }
            // With centred words the bullet goes along with them.
            val shift = if (p.align == Align.START || p.align == Align.JUSTIFY) 0f else layout.getLineLeft(0) - first
            out += Laid(layout, x, y, mark, if (p.rtl && mark != null) layout.width - from - mark.getLineWidth(0) else from + shift.coerceAtLeast(0f))
            y += layout.height / FINE
            if (i < t.paras.size - 1) y += gap(p.after, size, small)
        }
        return Written(out, y)
    }

    private fun gap(s: Space, size: Float, small: Float) = s.points?.times(small) ?: ((s.part ?: 0f) * size * LINE)

    /** How one stretch of words looks. */
    private class Look(private val r: Run, private val small: Float) : MetricAffectingSpan() {
        override fun updateMeasureState(p: TextPaint) = apply(p)
        override fun updateDrawState(p: TextPaint) { apply(p); p.color = r.color; p.isUnderlineText = r.underline; p.isStrikeThruText = r.strike }
        private fun apply(p: TextPaint) {
            val size = r.size * small * FINE
            p.textSize = if (r.raise != 0f) size * 0.66f else size
            if (r.raise != 0f) p.baselineShift -= (size * r.raise).roundToInt()
            val f = SlideFonts.of(r.font, r.bold, r.italic)
            p.typeface = f.face
            p.textScaleX = f.wide
            p.letterSpacing = if (r.size > 0) r.spacing / r.size else 0f
        }
    }

    /** PowerPoint counts a line as 1.2 times its biggest letters, whatever the font. */
    private class High(private val p: Para, private val small: Float) : LineHeightSpan {
        override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
            var at = 0; var biggest = 0f
            for (r in p.runs) { if (at < end && at + r.text.length > start) biggest = max(biggest, r.size); at += r.text.length }
            if (biggest == 0f) biggest = p.size
            val high = p.line.points?.let { it * small } ?: (biggest * small * LINE * (p.line.part ?: 1f))
            fm.descent = (biggest * small * 0.25f * FINE).roundToInt()
            fm.ascent = fm.descent - (high * FINE).roundToInt()
            fm.top = fm.ascent; fm.bottom = fm.descent
        }
    }

    // ------------------------------------------------------------------ tables

    private fun table(t: Table) {
        val x = FloatArray(t.columns.size + 1); t.columns.forEachIndexed { i, w -> x[i + 1] = x[i] + w }
        fun across(c: Int, cell: Table.Cell) = x[(c + cell.wide).coerceAtMost(t.columns.size)] - x[c.coerceAtMost(t.columns.size)]
        // A row grows when its words need more room.
        val y = FloatArray(t.rows.size + 1)
        t.rows.forEachIndexed { r, row ->
            val need = row.cells.mapIndexed { c, cell -> if (cell.hidden || cell.high > 1 || cell.text == null || cell.text!!.turn != 0) 0f else cell.text!!.let { lay(it, across(c, cell), 1f).high + it.inset.t + it.inset.b } }.maxOrNull() ?: 0f
            y[r + 1] = y[r] + max(row.height, need)
        }
        fun each(what: (Table.Cell, Float, Float, Float, Float) -> Unit) = t.rows.forEachIndexed { r, row -> row.cells.forEachIndexed { c, cell -> if (!cell.hidden && c < t.columns.size) what(cell, x[c], y[r], across(c, cell), y[(r + cell.high).coerceAtMost(t.rows.size)] - y[r]) } }
        each { cell, cx, cy, w, h -> cell.fill?.let { canvas.save(); canvas.translate(cx, cy); fill(it, box(w, h), w, h, null); canvas.restore() } }
        each { cell, cx, cy, w, h ->
            fun edge(l: Line?, x0: Float, y0: Float, x1: Float, y1: Float) { if (l != null) stroke(l, Path().apply { moveTo(x0, y0); lineTo(x1, y1) }, w, h) }
            canvas.save(); canvas.translate(cx, cy)
            edge(cell.left, 0f, 0f, 0f, h); edge(cell.top, 0f, 0f, w, 0f); edge(cell.right, w, 0f, w, h); edge(cell.bottom, 0f, h, w, h)
            cell.text?.let { text(it, w, h) }
            canvas.restore()
        }
    }

    private companion object {
        /** Words are laid out this much bigger than a point, because Android rounds every line to whole numbers. */
        const val FINE = 8f
        const val LINE = 1.2f
        const val NO_PICTURE = 0xFFE9EBEE.toInt()
        val PLAIN = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
    }
}

/**
 * The phone's own letters in place of the maker's font, which isn't on the phone. They are made as wide as the real ones
 * are on average, so lines end about where they should.
 */
internal object SlideFonts {
    class Font(val face: Typeface, val wide: Float)
    private val made = java.util.concurrent.ConcurrentHashMap<String, Font>()

    fun of(name: String, bold: Boolean, italic: Boolean): Font = made.getOrPut("$name|$bold|$italic") {
        val n = name.lowercase()
        fun any(vararg s: String) = s.any { it in n }
        val sort = when {
            any("courier", "consolas", "mono", "menlo", "lucida console") -> "monospace"
            any("sans") -> "sans-serif"
            any("times", "georgia", "garamond", "cambria", "serif", "palatino", "baskerville", "bodoni", "didot", "bookman", "book antiqua", "century schoolbook", "playfair", "merriweather", "lora", "constantia", "rockwell", "slab", "caslon", "minion", "roman") -> "serif"
            any("comic", "segoe print", "ink free", "bradley", "chalk") -> "casual"
            any("script", "brush", "pacifico", "handwriting", "lucida calligraphy", "dancing") -> "cursive"
            else -> "sans-serif"
        }
        val family = if (sort != "sans-serif") sort else when {
            any("condensed", "narrow", "impact", "oswald", "bebas", "haettenschweiler", "league gothic") -> "sans-serif-condensed"
            any("black", "heavy", "extrabold") -> "sans-serif-black"
            any("semibold", "demibold", "medium", " demi") -> "sans-serif-medium"
            any("light", "thin") -> "sans-serif-light"
            else -> sort
        }
        val wide = when {
            family == "sans-serif-condensed" || sort == "casual" || sort == "cursive" -> 1f
            any("calibri", "carlito", "corbel", "candara", "gill sans") -> 0.92f
            any("verdana", "tahoma") -> if ("verdana" in n) 1.14f else 1f
            any("montserrat", "poppins", "century gothic", "raleway", "gotham", "lexend") -> 1.1f
            any("arial", "helvetica", "liberation sans", "open sans", "noto sans", "segoe", "aptos", "inter") -> 1f
            any("garamond") -> 0.8f
            any("times", "liberation serif", "baskerville", "roman") -> 0.84f
            any("cambria", "constantia") -> 0.92f
            else -> 1f
        }
        Font(Typeface.create(family, (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)), wide)
    }
}
