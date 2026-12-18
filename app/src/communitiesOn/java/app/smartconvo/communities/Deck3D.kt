package app.smartconvo.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlin.math.pow
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class DeckIndex {
    var value by mutableFloatStateOf(0f)
    fun snapTo(v: Float) { value = v }
}

/** Where the 3D deck is: [index] 0 = the first card in front, 1.5 = halfway between the second and third. */
internal class DeckState {
    /** Where the deck is (cards). Moved by the frame loop in [Deck3D], prototype style: momentum, friction, then it settles. */
    val index = DeckIndex()
    /** Cards per frame (60 fps), like the prototype's velocity. A swipe adds to it; friction takes it away. */
    var velocity = 0f
    var touching = false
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
    val d = LocalDensity.current
    // While the finger is down the front card follows it 1:1 (one card = the fly-away distance; Console "speed"
    // scales it). On release the card keeps the finger's speed ("fling" scales it, at most 0.22 cards a frame),
    // friction 0.9 a frame takes it away, then the deck settles on the nearest card. (Bru, phone test 18 Dec:
    // the old touch model moved cards ~1.6x faster than the finger and bunched them up.)
    val pxPerCard = with(d) { look.awayDp.dp.toPx() } * 100f / look.speedPct.coerceAtLeast(10)
    val maxV = 0.22f * look.flingPct / 100f
    val heights = remember { mutableStateMapOf<Any, Int>() }
    val pullMax = with(d) { 90.dp.toPx() }
    val pullGo = with(d) { look.pullDp.dp.toPx() }
    val last = (count - 1).coerceAtLeast(0).toFloat()
    val drag = rememberDraggableState { dy ->
        if (onPull != null && state.index.value <= 0.001f && (dy > 0f || state.pull > 0f)) {
            state.pull = (state.pull + dy * 0.5f).coerceIn(0f, pullMax)
        } else {
            state.focused = null
            state.velocity = 0f
            if (dy != 0f) state.dir = if (dy < 0f) 1f else -1f
            state.index.value = (state.index.value - dy / pxPerCard).coerceIn(0f, last)
        }
    }
    BoxWithConstraints(
        // A tap on the empty deck releases a focused card (prototype viewport click).
        modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.focused = null } }.draggable(
            drag, Orientation.Vertical,
            onDragStarted = { state.touching = true; state.focused = null },
            onDragStopped = { v ->
                state.touching = false
                // px/s from the finger -> cards per frame at 60 fps
                state.velocity = (-v / pxPerCard / 60f * look.flingPct / 100f).coerceIn(-maxV, maxV)
                if (state.pull > 0f) {
                    if (state.pull >= pullGo) onPull?.invoke()
                    androidx.compose.animation.core.animate(state.pull, 0f) { x, _ -> state.pull = x }
                    return@draggable
                }
                state.touching = false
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
            val top = topPx + state.pull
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
                val tilt = max(-look.maxTilt.toFloat(), -rel * look.tilt10 / 10f)
                out[1] = if (look.lean == "forward") -tilt else tilt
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
        LaunchedEffect(follow, count, look) {
            state.rel.clear()
            var prev = 0L
            while (true) {
                val now = withFrameNanos { it }
                val f = if (prev == 0L) 1f else ((now - prev) / 16_666_667f).coerceIn(0f, 3f) // frames at 60 fps
                prev = now
                // Momentum, friction, then settle on the nearest card (prototype animate()). Nothing stops half-way.
                var v = if (state.touching) 0f else state.velocity.coerceIn(-maxV, maxV) * 0.9f.pow(f)
                if (kotlin.math.abs(v) < 0.001f) v = 0f
                var idx = state.index.value + v * f
                if (!state.touching && kotlin.math.abs(v) < 0.03f) {
                    val g = idx.roundToInt().toFloat()
                    val rate = if (look.snapMs > 0) 1f - kotlin.math.exp(-f * 16.67f * 3f / look.snapMs) else 1f - 0.88f.pow(f)
                    idx += (g - idx) * rate
                    if (kotlin.math.abs(g - idx) < 0.002f) idx = g
                }
                if (idx < 0f) { idx = 0f; v = 0f }
                if (idx > last) { idx = last; v = 0f }
                state.velocity = v
                if (!state.touching) { if (v < -0.004f) state.dir = -1f else if (v > 0.004f) state.dir = 1f }
                if (idx != state.index.value) state.index.value = idx
                val i0 = idx
                val (a, b) = window
                if (count == 0) continue
                for (i in a..b) {
                    val target = i - i0
                    val cur = state.rel[i]
                    val next = when {
                        cur == null || follow >= 1f -> target
                        else -> {
                            // Cards behind trail a little, the same at 60 and 120 Hz; a gentler fall-off than the
                            // prototype's so they don't bunch up and then slide off together.
                            val k1 = if (target <= 0f) 0.5f else follow / (1f + 0.2f * target)
                            val k = 1f - (1f - k1).pow(f)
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
                        .then(if (state.focused != null && state.focused != k) Modifier.blur(5.dp) else Modifier)
                        .graphicsLayer {
                            val p = place(i, k)
                            val others = state.focused != null && state.focused != k
                            val z = look.zoomPct / 100f
                            // Zoom grows or shrinks each card but keeps its top edge where it was.
                            val hk = (heights[k] ?: 0).toFloat()
                            translationY = p[0] + hk * p[2] * (z - 1f); rotationX = p[1]; scaleX = p[2] * z; scaleY = p[2] * z; alpha = if (others) 0.16f else p[3]
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            cameraDistance = look.camera * density
                        }
                        .drawWithContent {
                            drawContent()
                            val dim = if (state.focused != null && state.focused != k) 0.65f else place(i, k)[4]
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
                // Modifier.blur only works on Android 12+; older phones get the same soft look from a blurred text shadow.
                val oldBlur = !on && android.os.Build.VERSION.SDK_INT < 31
                Text(
                    kw, fontSize = look.chipSp.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
                    color = if (on) OnPill else if (oldBlur) Color.Transparent else Muted, maxLines = 1, softWrap = false,
                    style = if (oldBlur) androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Muted, androidx.compose.ui.geometry.Offset.Zero, look.chipBlur10 / 10f * 3f + 4f)) else androidx.compose.ui.text.TextStyle.Default,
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
