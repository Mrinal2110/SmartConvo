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
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Spotlight, step 2: in a single file's chat, the cited page sits behind the conversation. The page is soft,
 * one band around the cited passage is sharp, and the passage is marked in gold (an amber dashed outline when
 * dore is not sure). Everything comes from the answer's own citations and the file kept on the phone.
 *
 * - The page area is 70%, 54% then 36% of the chat as questions pile up, and the passage sits 46% down it.
 * - Only a citation that still matches the file is lit. An answer with no source (missing, a question back,
 *   unsupported) or a changed file leaves the page dim and unmarked: no light without proof.
 * - Hidden while the keyboard is open, and while reduce motion is on it moves without animation.
 * - Kept PDFs only: other formats keep the source card and the text view from step 1.
 * - The blur is a small render scaled up, so it looks the same on Android 8 as on 12 and later.
 */
@Composable
internal fun SpotlightBackdrop(vm: AppViewModel, docId: String, answer: AnswerRecord?, turns: Int, hidden: Boolean, modifier: Modifier = Modifier) {
    val doc = vm.document(docId) ?: return
    if (doc.format != DocFormat.PDF || !vm.originals.has(docId)) return
    val pages by produceState<PdfPages?>(null, docId, doc.revision) {
        value = withContext(Dispatchers.IO) { runCatching { vm.originals.viewCopy(docId, doc.name)?.let { PdfPages(it) } }.getOrNull() }
    }
    DisposableEffect(pages) { onDispose { pages?.close() } }
    val p = pages ?: return

    val marks = remember(answer, doc.revision) { answer?.let { SourceJump.marks(vm, it, docId) }.orEmpty() }
    val first = marks.firstOrNull { it.page != null }
    val page = first?.page
    val onPage = marks.filter { it.page == page && it.box != null }
    val unsure = answer?.confidence == Confidence.UNSURE
    val lit = page != null && page in 1..p.count

    val reduce = LocalReduceMotion.current
    val fraction = when { turns <= 1 -> 0.70f; turns == 2 -> 0.54f; else -> 0.36f }
    val shownFraction by animateFloatAsState(fraction, if (reduce) tween(0) else tween(500), label = "stage")
    val alpha by animateFloatAsState(if (hidden) 0f else if (lit) 1f else 0.35f, if (reduce) tween(0) else tween(350), label = "spot")
    if (alpha == 0f && hidden) return

    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val stageH = maxHeight * shownFraction
        val stagePx = with(density) { stageH.toPx() }
        // Where on the page (0..1 of its height) the passage's middle is; the top of the page when nothing is lit.
        val idx = ((page ?: 1) - 1).coerceIn(0, p.count - 1)
        val pageHpx = wPx / p.ratios[idx]
        val centre = onPage.mapNotNull { it.box }.let { bs -> if (bs.isEmpty()) null else ((bs.minOf { it.y0 } + bs.maxOf { it.y1 }) / 2f) / p.heights[idx] }
        val target = if (centre == null) 0f else stagePx * 0.46f - centre * pageHpx
        val y = remember(docId) { Animatable(target) }
        LaunchedEffect(target) { if (reduce) y.snapTo(target) else y.animateTo(target, tween(700, easing = FastOutSlowInEasing)) }

        val soft by produceState<Bitmap?>(null, idx, wPx) { value = withContext(Dispatchers.IO) { p.render(idx, (wPx / 4).toInt()) } }
        val sharp by produceState<Bitmap?>(null, idx, wPx, lit) { value = if (lit) withContext(Dispatchers.IO) { p.render(idx, wPx.toInt()) } else null }
        val bg = Bg
        val pageMod = Modifier.fillMaxWidth().height(with(density) { pageHpx.toDp() }).graphicsLayer { translationY = y.value }

        Box(Modifier.fillMaxWidth().height(stageH).clipToBounds().graphicsLayer { this.alpha = alpha }) {
            soft?.let { Image(it.asImageBitmap(), null, pageMod, contentScale = ContentScale.FillBounds) }
            // The sharp band: the full-resolution page, faded out above and below the passage.
            if (lit && centre != null) sharp?.let { bmp ->
                val mid = stagePx * 0.46f
                val half = with(density) { 39.dp.toPx() }; val outer = with(density) { 75.dp.toPx() }
                Box(
                    Modifier.fillMaxWidth().height(stageH).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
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
                        for (m in onPage) {
                            val r = SourceJump.onPage(m.box!!, p.widths[idx], p.heights[idx], size.width, size.height)
                            val tl = Offset(r[0] - pad, r[1] - pad); val sz = Size(r[2] - r[0] + 2 * pad, r[3] - r[1] + 2 * pad)
                            if (unsure) drawRoundRect(Gold, tl, sz, CornerRadius(4.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
                            else drawRoundRect(Gold.copy(alpha = 0.45f), tl, sz, CornerRadius(4.dp.toPx()), blendMode = BlendMode.Multiply)
                        }
                    }
                }
            }
            // The shade: keeps the chat readable in both themes, darkest where the answers sit.
            Canvas(Modifier.fillMaxWidth().height(stageH)) {
                val s = stagePx; val spot = s * 0.46f
                drawRect(Brush.verticalGradient(
                    0f to bg.copy(alpha = 0.55f), (spot / s * 0.5f) to bg.copy(alpha = 0.10f), (spot / s) to bg.copy(alpha = 0.05f),
                    ((spot + s) / 2f / s) to bg.copy(alpha = 0.75f), 1f to bg,
                ))
            }
        }
    }
}
