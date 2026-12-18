package app.smartconvo.communities

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.smartconvo.ui.Card
import app.smartconvo.ui.Colors
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Where the 3D deck is: [index] 0 = the first card in front, 1.5 = halfway between the second and third. */
internal class DeckState {
    val index = Animatable(0f)
    /** The last finger direction: > 0 going forward (the head hides), < 0 going back (it returns). */
    var dir by mutableFloatStateOf(0f)
    /** The focused card's key (tap = focus, prototype): it comes forward and stays; a scroll releases it. */
    var focused by mutableStateOf<Any?>(null)
    /** How far the page is pulled down at the top (px), for the "Pull to refresh" pill. */
    var pull by mutableFloatStateOf(0f)
    /** Each card's smoothed place (index minus deck position), so cards behind trail the front one (Calm feel). */
    val rel = mutableStateMapOf<Int, Float>()
}

/**
 * The 3D deck from the HTML prototype (whole-app/app.src.html, animate()): the front card sits under the head,
 * the next [DeckLook.behind] cards wait behind it as tilted, smaller, darker strips, and a swipe up sends the front
 * card flying off the top while the next one comes forward. Every number comes from DoRe Console (App look).
 * Only the cards near the front are composed, and the motion runs in the draw phase (no recomposition per frame).
 */
@Composable
internal fun Deck3D(
    state: DeckState, count: Int, keyOf: (Int) -> Any, look: DeckLook, topPx: Float, bottomPx: Float,
    onPull: (() -> Unit)?, modifier: Modifier = Modifier, item: @Composable (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val d = LocalDensity.current
    val pxPerCard = with(d) { 170.dp.toPx() } * 100f / look.speedPct.coerceAtLeast(10)
    val heights = remember { mutableStateMapOf<Any, Int>() }
    var pull: Float
        get() = state.pull
        set(v) { state.pull = v }
    val pullMax = with(d) { 90.dp.toPx() }
    val pullGo = with(d) { look.pullDp.dp.toPx() }
    val last = (count - 1).coerceAtLeast(0).toFloat()
    val drag = rememberDraggableState { dy ->
        if (onPull != null && state.index.value <= 0.001f && (dy > 0f || pull > 0f)) {
            pull = (pull + dy * 0.5f).coerceIn(0f, pullMax)
        } else {
            state.dir = -dy
            scope.launch { state.index.snapTo((state.index.value - dy / pxPerCard).coerceIn(0f, last)) }
        }
    }
    BoxWithConstraints(
        modifier.fillMaxSize().draggable(
            drag, Orientation.Vertical,
            onDragStarted = { state.index.stop(); state.focused = null },
            onDragStopped = { v ->
                if (pull > 0f) {
                    if (pull >= pullGo) onPull?.invoke()
                    androidx.compose.animation.core.animate(pull, 0f) { x, _ -> pull = x }
                    return@draggable
                }
                val vIdx = -v / pxPerCard * look.flingPct / 100f
                state.index.updateBounds(0f, last)
                if (look.snap) {
                    val target = (state.index.value + vIdx * 0.25f).roundToInt().toFloat().coerceIn(0f, last)
                    state.index.animateTo(target, if (look.snapMs > 0) tween(look.snapMs) else spring(stiffness = Spring.StiffnessLow), vIdx)
                } else {
                    state.index.animateDecay(vIdx, exponentialDecay(frictionMultiplier = 1.6f))
                }
            },
        ),
    ) {
        val vpH = constraints.maxHeight.toFloat() - bottomPx
        val behind = look.behind.coerceIn(1, 8)
        val window by remember(count, behind) {
            derivedStateOf {
                val i = state.index.value
                floor(i - 1.2f).toInt().coerceAtLeast(0) to ceil(i + behind + 0.9f).toInt().coerceAtMost(count - 1)
            }
        }
        val dark = Colors.p.dark
        val minStrip = with(d) { look.stripDp.dp.toPx() }
        val gap8 = with(d) { 8.dp.toPx() }
        val step6 = with(d) { 6.dp.toPx() }
        val awayPx = with(d) { look.awayDp.dp.toPx() }
        val fallbackH = with(d) { 230.dp.toPx() }
        val corner = with(d) { look.cornerDp.dp.toPx() }

        // Where card [i] sits right now. Same maths as the prototype, in pixels.
        fun place(i: Int, k: Any): FloatArray {
            val top = topPx + pull
            val idx = state.index.value
            val rel = state.rel[i] ?: (i - idx)
            val front = keyOf(floor(idx).toInt().coerceIn(0, max(0, count - 1)))
            val bigH = min((heights[front] ?: fallbackH.toInt()).toFloat(), (vpH - topPx) * look.frontHeightPct / 100f)
            val strip = max(minStrip, (vpH - topPx - bigH - gap8) / behind)
            val h = (heights[k] ?: fallbackH.toInt()).toFloat()
            val out = FloatArray(5) // y, rotationX, scale, alpha, dim
            if (state.focused == k) {
                // The focused card comes forward in the middle, flat and bright.
                out[0] = max(top, (vpH - h) / 2f + step6 * 3f); out[1] = 0f; out[2] = 1f; out[3] = 1f; out[4] = 0f
                return out
            }
            if (rel >= 0f) {
                var scale = max(0.8f, 1f - rel * look.backShrink10 / 1000f)
                scale *= 900f / (900f + rel * look.depth) // further back looks smaller (no real z in Compose)
                val bottom = top + bigH + rel * strip
                var y = if (rel < 1f) top + rel * (bottom - h - top) else bottom - h
                y = max(y, top + rel * step6)
                out[0] = y
                out[1] = max(-look.maxTilt.toFloat(), -rel * look.tilt10 / 10f)
                out[2] = scale
                out[3] = if (rel > behind) max(0f, 1f - (rel - behind) * 1.2f) else 1f
                val most = look.dimPct / 100f
                out[4] = if (dark) min(most, rel * 0.1f) else min(most / 3f, rel * 0.035f)
            } else {
                val a = -rel
                out[0] = top - a * awayPx
                out[1] = a * look.awayTilt10 / 10f
                out[2] = 1f + a * look.awayGrow10 / 1000f
                out[3] = max(0f, 1f - a * look.awayFadePct / 100f)
                out[4] = 0f
            }
            return out
        }

        // Cards behind follow the front one with a little delay (prototype F.follow); 100% = no delay.
        val follow = look.followPct / 100f
        LaunchedEffect(follow, count) {
            state.rel.clear()
            while (true) {
                withFrameNanos { }
                val i0 = state.index.value
                val (a, b) = window
                if (count == 0) continue
                for (i in a..b) {
                    val target = i - i0
                    val cur = state.rel[i]
                    val next = when {
                        cur == null || follow >= 1f -> target
                        else -> {
                            val k = if (target <= 0f) 0.5f else follow / (1f + 0.55f * target)
                            val n = cur + (target - cur) * k
                            if (kotlin.math.abs(n - target) < 0.0005f) target else n
                        }
                    }
                    if (next != cur) state.rel[i] = next
                }
            }
        }
        val (from, to) = window
        if (count > 0) for (i in from..to) {
            val k = keyOf(i)
            key(k) {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = look.sideDp.dp)
                        .zIndex(if (state.focused == k) 1f else -i.toFloat()) // the front card (lowest index) on top; a focused card above all
                        .onSizeChanged { heights[k] = it.height }
                        .graphicsLayer {
                            val p = place(i, k)
                            translationY = p[0]; rotationX = p[1]; scaleX = p[2]; scaleY = p[2]; alpha = p[3]
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            cameraDistance = 14f * density
                        }
                        .drawWithContent {
                            drawContent()
                            val dim = place(i, k)[4]
                            if (dim > 0.004f) drawRoundRect(Color.Black.copy(alpha = dim), cornerRadius = CornerRadius(corner, corner))
                        },
                ) { item(i) }
            }
        }
    }
}

/**
 * The reader's keywords floating at both edges of Home (prototype #kw-overlay): soft and blurred, and the ones
 * the front card mentions light up. Touches pass through to the cards.
 */
@Composable
internal fun KeywordChips(picked: List<String>, lit: Set<String>, topPx: Float, bottomPx: Float, modifier: Modifier = Modifier, look: DeckLook = DeckLook()) {
    if (picked.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxSize()) {
        val d = LocalDensity.current
        val h = constraints.maxHeight - topPx - bottomPx
        if (h <= 0f) return@BoxWithConstraints
        val left = picked.take(picked.size / 2)
        val right = picked.drop(left.size)
        for ((list, isLeft) in listOf(left to true, right to false)) list.forEachIndexed { idx, kw ->
            val step = 92f / max(list.size, 1)
            val pct = if (isLeft) 3f + idx * step + (if (idx % 2 == 1) step * 0.38f else 0f)
                else 2f + idx * step + (if (idx % 2 == 1) 0f else step * 0.38f)
            val y = with(d) { (topPx + h * pct / 100f).toDp() }
            val x = (4 + (if (isLeft) idx % 2 else (idx + 1) % 2) * 14).dp
            val on = kw.lowercase() in lit
            key(kw, isLeft) {
                Text(
                    kw, fontSize = look.chipSp.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
                    color = if (on) OnPill else Muted, maxLines = 1, softWrap = false,
                    modifier = Modifier.align(if (isLeft) Alignment.TopStart else Alignment.TopEnd)
                        .offset(x = if (isLeft) x else -x, y = y)
                        .graphicsLayer { val s = if (on) look.chipLitScale / 100f else 1f; scaleX = s; scaleY = s }
                        .then(if (on) Modifier else Modifier.blur((look.chipBlur10 / 10f).dp).alpha(look.chipOpacity / 100f))
                        .background(if (on) GoldText else Card, RoundedCornerShape(6.dp))
                        .border(1.dp, if (on) GoldText else Line, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
