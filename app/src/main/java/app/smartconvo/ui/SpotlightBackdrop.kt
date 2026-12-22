package app.smartconvo.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.smartconvo.data.PdfBoxTextSource
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Box as PageBox
import app.smartconvo.engine.layout.SpanBoxes
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Spotlight (0.9.5 experiment rules, Bru 18 Dec 2026): in a single PDF's chat, the cited page fills the chat edge to
 * edge behind the conversation. All of it is soft except a sharp band around the cited passage. The highlighter sits
 * on the answer's own sentence, line by line ([SpanBoxes]), or on the whole paragraph when the words can't be found
 * (gold, 45% multiply; a dashed outline when dore is not sure). The chat text sits on top.
 *
 * - The page is sized once from the chat's full height (the caller passes [stageHeightPx]), so the keyboard opening
 *   never resizes or moves it: nothing shakes. With the keyboard open the page glides up so the passage sits at
 *   [KEYBOARD_Y] instead of [RESTING_Y] of the stage, and stays in view.
 * - Only a citation that still matches the file is lit. An answer with no source leaves the page dim and unmarked.
 * - PDFs with a kept original only ([spotlightPossible]). Other files never try: their chats show page, paragraph and
 *   line under each answer instead.
 * - The blur is a small render scaled up, so it looks the same on Android 8 as on 12 and later.
 */
internal const val RESTING_Y = 0.27f
internal const val KEYBOARD_Y = 0.11f
/** Half the height of the sharp band around the passage. */
internal val SPOT_HALF_BAND = 39.dp

/** Whether this file can have a Spotlight at all: a PDF whose original is kept on the phone. */
internal fun spotlightPossible(vm: AppViewModel, docId: String): Boolean {
    val doc = vm.document(docId) ?: return false
    return doc.format == DocFormat.PDF && vm.originals.has(docId)
}

/** Whether [answer] lights a passage: a fresh citation in [docId] with a place on a page. Very long PDFs have pages without places. */
internal fun spotlightLit(vm: AppViewModel, docId: String, answer: AnswerRecord?): Boolean =
    answer != null && hasPlace(SourceJump.marks(vm, answer, docId))

/** Whether any of [marks] has a place on a page to light. */
internal fun hasPlace(marks: List<SourceJump.Mark>): Boolean = marks.any { it.page != null && it.box != null }

/**
 * The middle of what the sharp band shows, in page points. All of [boxes] when they fit in [band]; otherwise the first
 * one, which the answer cites first, with the neighbours that still fit, so the band never falls between two quotes.
 */
internal fun spotCentre(boxes: List<PageBox>, band: Float): Float? {
    val first = boxes.firstOrNull() ?: return null
    var top = first.y0; var bottom = first.y1
    for (b in boxes.drop(1).sortedBy { abs((it.y0 + it.y1) - (first.y0 + first.y1)) }) {
        val t = minOf(top, b.y0); val e = maxOf(bottom, b.y1)
        if (e - t > band) break
        top = t; bottom = e
    }
    return (top + bottom) / 2f
}

@Composable
internal fun SpotlightBackdrop(vm: AppViewModel, docId: String, answer: AnswerRecord?, keyboard: Boolean, stageHeightPx: Int, visible: Boolean = true, modifier: Modifier = Modifier) {
    val doc = vm.document(docId) ?: return
    if (!spotlightPossible(vm, docId) || stageHeightPx <= 0) return
    val pages by produceState<PdfPages?>(null, docId, doc.revision) {
        value = withContext(Dispatchers.IO) { runCatching { vm.originals.viewCopy(docId, doc.name)?.let { PdfPages(it) } }.getOrNull() }
    }
    // Close the page reader this effect was started with. Reading `pages` inside onDispose would close the new one:
    // when the reader arrives the key changes, the old effect is disposed, and `pages` already holds the new reader.
    DisposableEffect(pages) { val held = pages; onDispose { held?.close() } }
    val p = pages ?: return

    val marks = remember(answer, doc.revision) { answer?.let { SourceJump.marks(vm, it, docId) }.orEmpty() }
    val first = marks.firstOrNull { it.page != null && it.box != null } ?: marks.firstOrNull { it.page != null }
    val page = first?.page
    val onPage = marks.filter { it.page == page && it.box != null }
    val unsure = answer?.confidence == Confidence.UNSURE
    val lit = page != null && page in 1..p.count && onPage.isNotEmpty()
    // The answer's own sentence, line by line, found again on the page; the whole paragraph when it can't be.
    val boxes by produceState<List<PageBox>?>(null, answer, doc.revision, page) {
        value = if (page == null || onPage.isEmpty()) null else withContext(Dispatchers.IO) {
            val glyphs = vm.originals.read(docId)?.let { PdfBoxTextSource.pageGlyphs(it, page) }
            onPage.flatMap { m ->
                val text = doc.blocks.getOrNull(m.ordinal)?.text
                val span = text?.takeIf { m.start >= 0 && m.end <= it.length && m.end > m.start }?.substring(m.start, m.end)
                (if (glyphs != null && span != null) SpanBoxes.find(glyphs, m.box!!, span) else null) ?: listOf(m.box!!)
            }
        }
    }
    val lightBoxes = boxes ?: onPage.mapNotNull { it.box }

    val reduce = LocalReduceMotion.current
    val alpha by animateFloatAsState(if (!visible) 0f else if (lit) 1f else 0.35f, if (reduce) tween(0) else tween(350), label = "spot")
    val yFraction by animateFloatAsState(if (keyboard) KEYBOARD_Y else RESTING_Y, if (reduce) tween(0) else tween(300, easing = FastOutSlowInEasing), label = "spotY")

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val stagePx = stageHeightPx.toFloat()
        val stageH = with(density) { stagePx.toDp() }
        // Where on the page (0..1 of its height) the passage's middle is; the top of the page when nothing is lit.
        val idx = ((page ?: 1) - 1).coerceIn(0, p.count - 1)
        val pageHpx = wPx / p.ratios[idx]
        val band = with(density) { (SPOT_HALF_BAND * 2).toPx() } * p.heights[idx] / pageHpx
        val centre = spotCentre(lightBoxes, band)?.let { it / p.heights[idx] }
        val target = if (centre == null) 0f else stagePx * (if (keyboard) KEYBOARD_Y else RESTING_Y) - centre * pageHpx
        val y = remember(docId) { Animatable(target) }
        LaunchedEffect(target) { if (reduce) y.snapTo(target) else y.animateTo(target, tween(if (keyboard) 300 else 450, easing = FastOutSlowInEasing)) }

        val soft by produceState<Bitmap?>(null, idx, wPx) { value = withContext(Dispatchers.IO) { p.render(idx, (wPx / 4).toInt()) } }
        val sharp by produceState<Bitmap?>(null, idx, wPx, lit) { value = if (lit) withContext(Dispatchers.IO) { p.render(idx, wPx.toInt()) } else null }
        val bg = Bg
        val pageMod = Modifier.fillMaxWidth().height(with(density) { pageHpx.toDp() }).graphicsLayer { translationY = y.value }

        Box(Modifier.testTag("spotlight-stage").fillMaxWidth().height(stageH).clipToBounds().graphicsLayer { this.alpha = alpha }) {
            soft?.let { Image(it.asImageBitmap(), null, pageMod.testTag("spotlight-soft"), contentScale = ContentScale.FillBounds) }
            // The sharp band: the full-resolution page, faded out above and below the passage.
            if (lit && centre != null) sharp?.let { bmp ->
                val half = with(density) { SPOT_HALF_BAND.toPx() }; val outer = with(density) { 75.dp.toPx() }
                Box(
                    Modifier.fillMaxWidth().height(stageH).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
                        val mid = stagePx * yFraction
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent, ((mid - outer) / size.height).coerceIn(0f, 1f) to Color.Transparent,
                                ((mid - half) / size.height).coerceIn(0f, 1f) to Color.Black, ((mid + half) / size.height).coerceIn(0f, 1f) to Color.Black,
                                ((mid + outer) / size.height).coerceIn(0f, 1f) to Color.Transparent, 1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                ) {
                    Image(bmp.asImageBitmap(), null, pageMod, contentScale = ContentScale.FillBounds)
                    Canvas(pageMod) {
                        val pad = 3.dp.toPx()
                        for (b in lightBoxes) {
                            val r = SourceJump.onPage(b, p.widths[idx], p.heights[idx], size.width, size.height)
                            val tl = Offset(r[0] - pad, r[1] - pad); val sz = Size(r[2] - r[0] + 2 * pad, r[3] - r[1] + 2 * pad)
                            if (unsure) drawRoundRect(Gold, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
                            else drawRoundRect(Gold.copy(alpha = 0.45f), tl, sz, CornerRadius(4.dp.toPx()), blendMode = BlendMode.Multiply)
                        }
                    }
                }
            }
            // The shade: keeps the chat readable in both themes, darkest at the bottom where the newest messages sit.
            Canvas(Modifier.fillMaxWidth().height(stageH)) {
                val s = stagePx; val spot = s * yFraction
                drawRect(Brush.verticalGradient(
                    0f to bg.copy(alpha = 0.55f), (spot / s * 0.5f) to bg.copy(alpha = 0.10f), (spot / s) to bg.copy(alpha = 0.05f),
                    ((spot + s) / 2f / s) to bg.copy(alpha = 0.75f), 1f to bg,
                ))
            }
        }
    }
}
