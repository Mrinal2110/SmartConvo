package app.smartconvo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * What one upload flight shows (round 1, CHANGES.md items 12 and 13). One flight per screen; the owner builds it from
 * its own progress (My Space imports or a Community upload) and clears it when the flight is over.
 *
 * [step] is plain step text, never a percentage ("Copying in", "Reading the pages", "Uploading"). [words] drift past
 * the plane: on Community the chosen category's keywords, on My Space the person's own hashtags; never words read
 * from the file (Master, 20 Dec). [failure] turns the drawer into the plain failure state: one line and up to two
 * buttons, and a tucked drawer reopens by itself. [finished] shows the tick and [tags], then the drawer closes.
 */
internal data class Flight(
    val title: String,
    val step: String,
    val file: Int = 1,
    val files: Int = 1,
    val progress: Float = 0f,
    val words: List<String> = emptyList(),
    val failure: String? = null,
    val finished: Boolean = false,
    val tags: List<String> = emptyList(),
    val primary: Pair<String, () -> Unit>? = null,
    val secondary: Pair<String, () -> Unit>? = null,
)

/**
 * The paper-plane upload drawer. An ink drawer at the top of the screen; it never tucks by itself. After 2 s a Hide
 * button appears (or swipe up) and it shrinks to a small pill at the top; tap the pill to reopen. Only the drawer (or
 * the pill when tucked) takes taps. Reduced motion: no drift, bob or loop, the drawer only fades.
 */
@Composable
internal fun UploadDrawer(flight: Flight?, modifier: Modifier = Modifier, onGone: () -> Unit) {
    val reduce = LocalReduceMotion.current
    var tucked by remember { mutableStateOf(false) }
    var canHide by remember { mutableStateOf(false) }
    val running = flight != null && flight.failure == null && !flight.finished
    // Hide shows only when the upload is still running after 2 s, so short uploads never show it.
    LaunchedEffect(flight?.title, running) { canHide = false; if (running) { delay(2_000); canHide = true } }
    // A failure, or anything dore needs from the person, is asked in the open drawer.
    LaunchedEffect(flight?.failure) { if (flight?.failure != null) tucked = false }
    // Finished: the tick and the picked hashtags show for a moment, then the drawer goes up.
    LaunchedEffect(flight?.finished) { if (flight?.finished == true) { delay(if (flight.tags.isEmpty()) 1_100 else 2_000); tucked = false; onGone() } }
    LaunchedEffect(flight == null) { if (flight == null) tucked = false }

    val ink = TextHi
    val paper = Bg
    Box(modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            flight != null && !tucked,
            enter = if (reduce) fadeIn() else slideInVertically(tween(320, easing = Smooth)) { -it } + fadeIn(),
            exit = if (reduce) fadeOut() else slideOutVertically(tween(260)) { -it } + fadeOut(),
        ) {
            val f = flight ?: return@AnimatedVisibility
            Column(
                Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp, topStart = 14.dp, topEnd = 14.dp))
                    .background(ink)
                    .pointerInput(running) {
                        var pulled = 0f
                        detectVerticalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled < -40f && running) tucked = true }) { _, dy -> pulled += dy }
                    }
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = paper, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                f.failure != null -> f.failure
                                f.finished -> if (f.files > 1) "All ${f.files} in" else "Done"
                                f.files > 1 -> "${f.file} of ${f.files} · ${f.step}"
                                else -> f.step
                            },
                            color = paper.copy(alpha = 0.72f), fontSize = 13.sp, lineHeight = 18.sp,
                        )
                    }
                    if (canHide && running) Text(
                        "Hide", color = paper, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).pressable(label = "Hide the upload") { tucked = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    if (f.finished) Tick(paper)
                }
                if (f.failure == null && !f.finished) {
                    Flightpath(f.progress, f.words, paper, reduce)
                    val shown by animateFloatAsState(f.progress.coerceIn(0.04f, 1f), if (reduce) snap<Float>() else tween<Float>(500), label = "flight")
                    LinearProgressIndicator(
                        progress = { shown }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).semantics { contentDescription = f.step },
                        color = paper, trackColor = paper.copy(alpha = 0.18f), drawStopIndicator = {},
                    )
                }
                if (f.finished && f.tags.isNotEmpty()) Text(
                    f.tags.take(6).joinToString("  ") { Keywords.tag(it) }, color = paper.copy(alpha = 0.85f), fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                )
                if (f.failure != null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    f.secondary?.let { (label, go) -> DrawerButton(label, paper, ink, primary = false, onClick = go) }
                    Spacer(Modifier.width(8.dp))
                    f.primary?.let { (label, go) -> DrawerButton(label, paper, ink, primary = true, onClick = go) }
                }
            }
        }
        // Tucked: a small pill at the top with the count; tap to reopen.
        AnimatedVisibility(flight != null && tucked, enter = fadeIn(), exit = fadeOut()) {
            val f = flight ?: return@AnimatedVisibility
            Row(
                Modifier.padding(top = 6.dp).clip(CircleShape).background(ink).pressable(label = "Show the upload") { tucked = false }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Plane(paper, Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (f.files > 1) "${f.file} of ${f.files}" else f.step, color = paper, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** The plane crossing left to right, easing toward the real progress, with the words drifting past in three depths. */
@Composable
private fun Flightpath(progress: Float, words: List<String>, paper: androidx.compose.ui.graphics.Color, reduce: Boolean) {
    val at by animateFloatAsState(progress.coerceIn(0f, 1f), if (reduce) snap<Float>() else tween<Float>(900, easing = Smooth), label = "plane")
    val drift = if (reduce) null else rememberInfiniteTransition(label = "drift")
    val t = drift?.animateFloat(0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val bob = drift?.animateFloat(-1f, 1f, infiniteRepeatable(tween(1_400), RepeatMode.Reverse), label = "bob")
    Box(Modifier.fillMaxWidth().height(54.dp)) {
        if (t != null && words.isNotEmpty()) {
            val shown = words.distinct().take(9)
            shown.forEachIndexed { i, w ->
                val depth = i % 3
                val speed = 1f + depth * 0.6f
                val x = 1f - ((t.value * speed + i / shown.size.toFloat()) % 1f)
                Text(
                    Keywords.tag(w), color = paper.copy(alpha = 0.18f + depth * 0.14f), fontSize = (11 + depth * 2).sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(top = (6 + depth * 14).dp)
                        .layoutFraction(x),
                )
            }
        }
        Plane(
            paper,
            Modifier.align(Alignment.CenterStart).size(22.dp).layoutFraction(at * 0.9f, dy = (bob?.value ?: 0f) * 3f),
        )
    }
}

/** Places a child at a fraction of the parent's width (and a small vertical nudge in dp). */
private fun Modifier.layoutFraction(fraction: Float, dy: Float = 0f): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val p = measurable.measure(constraints.copy(minWidth = 0))
        layout(p.width, p.height) {
            val parent = constraints.maxWidth.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: p.width
            p.place(((parent - p.width) * fraction).toInt(), (dy * density).toInt())
        }
    },
)

@Composable
private fun Plane(color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val body = Path().apply { moveTo(0f, h * 0.45f); lineTo(w, 0f); lineTo(w * 0.62f, h); lineTo(w * 0.42f, h * 0.62f); close() }
        drawPath(body, color)
        drawLine(color.copy(alpha = 0.5f), Offset(w * 0.42f, h * 0.62f), Offset(w, 0f), strokeWidth = 1.2f)
    }
}

@Composable
private fun Tick(color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(22.dp)) {
        val p = Path().apply { moveTo(size.width * 0.18f, size.height * 0.54f); lineTo(size.width * 0.42f, size.height * 0.76f); lineTo(size.width * 0.84f, size.height * 0.26f) }
        drawPath(p, color, style = Stroke(width = 2.4.dp.toPx()))
    }
}

@Composable
private fun DrawerButton(label: String, paper: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color, primary: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (primary) ink else paper, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (primary) paper else paper.copy(alpha = 0.12f))
            .pressable(label = label, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
