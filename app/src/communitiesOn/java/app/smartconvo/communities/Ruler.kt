package app.smartconvo.communities

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.ui.Bg
import app.smartconvo.ui.DOCK_HIGH
import app.smartconvo.ui.LocalReduceMotion
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.dockFoot
import app.smartconvo.ui.pressable
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.launch

/** What the finger gets at the right edge, and how much of it the page leaves free. */
internal val RULER = 44.dp
internal val RULER_DRAWN = 34.dp

/** How far down [this] is, from 0 to 1. */
private val ScrollState.at: Float get() = if (maxValue in 5 until Int.MAX_VALUE) value / maxValue.toFloat() else 0f

/**
 * The ruler at the right edge of Community (Master, 24 Dec): it says how far down the page is, and a finger on it moves the
 * page. The page glides to the finger and never jumps. At its foot stand the two pages, which change only with a tap.
 */
@Composable
internal fun Ruler(scroll: ScrollState, place: Int, onPlace: (Int) -> Unit, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    var at by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) } // a finger is on it, or the page is still gliding to where it was
    var down by remember { mutableStateOf(false) }
    var to by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(scroll, held) {
        if (held) return@LaunchedEffect
        // Another page: the marks run to its place first.
        val from = at
        if (!reduce && abs(from - scroll.at) > 0.002f) Animatable(0f).animateTo(1f, tween(260, easing = { 1f - (1f - it) * (1f - it) * (1f - it) })) { at = from + (scroll.at - from) * value }
        snapshotFlow { scroll.at }.collect { at = it }
    }
    LaunchedEffect(held, scroll) {
        if (!held) return@LaunchedEffect
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val ms = if (last == 0L) 16f else ((now - last) / 1e6f).coerceAtMost(48f)
            last = now
            val gap = to - at
            val there = reduce || abs(gap) < 0.0006f
            at = if (there) to else at + gap * (1f - exp(-ms / 70f))
            if (scroll.maxValue > 4) scroll.scrollTo((at * scroll.maxValue).toInt())
            if (there && !down) { held = false; break }
        }
    }
    val ink = TextHi
    Box(
        modifier.width(RULER).fillMaxHeight().systemGestureExclusion()
            .pointerInput(scroll) {
                val edge = 14.dp.toPx(); val slop = 6.dp.toPx()
                fun part(y: Float) = ((y - edge) / (size.height - 2 * edge)).coerceIn(0f, 1f)
                awaitEachGesture {
                    val first = awaitFirstDown() // a tap on one of the two pages is taken already
                    first.consume()
                    var moved = false
                    down = true
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        if (!moved && abs(c.position.y - first.position.y) > slop) moved = true
                        if (moved) { to = part(c.position.y); held = true }
                        c.consume()
                        if (!c.pressed) { if (!moved) { to = part(first.position.y); held = true }; break }
                    }
                    down = false
                }
            }
            .semantics {
                contentDescription = "How far down the page you are"
                progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                setProgress { v -> scope.launch { scroll.scrollTo((v.coerceIn(0f, 1f) * scroll.maxValue).toInt()) }; true }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val u = 1.dp.toPx()
            val y0 = 14 * u + at * (size.height - 28 * u)
            var i = 0
            var y = 6 * u
            while (y < size.height) {
                val near = ((y - y0) / (15 * u)).let { exp(-it * it) }
                val big = i % 4 == 0
                val faint = if (big) 0.34f else 0.2f
                val long = ((if (big) 6f else 3f) + (if (big) 5f else 7f) * near) * u
                drawRect(ink, Offset(size.width - long, y), Size(long, (1f + 0.2f * near) * u), alpha = faint + (0.8f - faint) * near)
                i++; y += 8 * u
            }
        }
        // The lower one stands level with the bar at the bottom.
        Column(Modifier.align(Alignment.BottomEnd).padding(bottom = dockFoot() + (DOCK_HIGH - RULER) / 2).selectableGroup()) {
            PlaceButton(R.drawable.nk_person, "You", place == 0) { onPlace(0) }
            PlaceButton(R.drawable.nk_person_check, "Subs, who you subscribe to", place == 1) { onPlace(1) }
        }
    }
}

@Composable
private fun PlaceButton(icon: Int, label: String, on: Boolean, onClick: () -> Unit) {
    val ms = if (LocalReduceMotion.current) 0 else 180
    val fill by animateColorAsState(if (on) Pill else Bg, tween(ms), label = "fill")
    val line by animateColorAsState(if (on) Pill else Muted, tween(ms), label = "line")
    val ink by animateColorAsState(if (on) OnPill else TextHi, tween(ms), label = "ink")
    Box(
        Modifier.size(RULER).clip(CircleShape).pressable(label = label, onClick = onClick).semantics { contentDescription = label; role = Role.Tab; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(RULER_DRAWN).clip(CircleShape).background(fill).border(1.dp, line, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = ink)
        }
    }
}
