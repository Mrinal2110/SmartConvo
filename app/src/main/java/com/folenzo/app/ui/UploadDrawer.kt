package com.folenzo.app.ui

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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * What one upload flight shows (round 1, CHANGES.md items 12 and 13). One flight per screen; the owner builds it from
 * its own progress (My Space imports or a Community upload) and clears it when the flight is over.
 *
 * [step] says what is happening ("Copying in", "Reading the pages", "Uploading") beside the percentage. [words] drift by: on Community the chosen category's keywords, on My Space the person's own hashtags; never words read
 * from the file (Master, 20 Dec). [failure] turns the drawer into the plain failure state: one line and up to two
 * buttons, and a tucked drawer reopens by itself. [finished]: the bar fills and the drawer closes.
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

/** "45%", and 100% only when it really is done. */
private fun percent(f: Flight): String = "${if (f.finished) 100 else (f.progress * 100).toInt().coerceIn(0, 99)}%"

/**
 * The upload drawer (Bru, 21 Dec: no paper plane; hashtags going by, the percentage, then done). An ink drawer at the top of the screen; it never tucks by itself. After 2 s a Hide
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
    LaunchedEffect(flight?.title, running) { canHide = false; if (running) { delay(MotionGate.settings.hideBtnMs.toLong()); canHide = true } }
    // A failure, or anything folenzo needs from the person, is asked in the open drawer.
    LaunchedEffect(flight?.failure) { if (flight?.failure != null) tucked = false }
    // Finished: it says Done at 100% for a moment, then closes.
    LaunchedEffect(flight?.finished) { if (flight?.finished == true) { if (!reduce) delay(MotionGate.settings.planeCloseMs.toLong()); tucked = false; onGone() } }
    LaunchedEffect(flight == null) { if (flight == null) tucked = false }

    val ink = Card // what it is made of, and the words on it
    val paper = TextHi
    val failed = flight?.failure != null
    // Failed (Master, 20 Dec): the message and its buttons stay until the person taps a button or anywhere on the screen.
    Box(modifier.then(if (failed) Modifier.fillMaxSize() else Modifier.fillMaxWidth())) {
    if (failed) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { tucked = false; onGone() } })
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            flight != null && !tucked,
            enter = if (reduce) fadeIn() else slideInVertically(tween(320, easing = Smooth)) { -it } + fadeIn(),
            exit = if (reduce) fadeOut() else slideOutVertically(tween(260)) { -it } + fadeOut(),
        ) {
            val f = flight ?: return@AnimatedVisibility
            Column(
                Modifier.padding(horizontal = 10.dp).fillMaxWidth().padding(top = 6.dp).soft(RoundedCornerShape(12.dp), high = true).clip(RoundedCornerShape(12.dp))
                    .background(ink).border(1.dp, Line, RoundedCornerShape(12.dp))
                    .pointerInput(running) {
                        var pulled = 0f
                        detectVerticalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled < -40f && running) tucked = true }) { _, dy -> pulled += dy }
                    }
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = paper, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                f.failure != null -> f.failure
                                f.finished -> if (f.files > 1) "All ${f.files} in" else "Done"
                                f.files > 1 -> "${f.file} of ${f.files} · ${f.step}"
                                else -> f.step
                            },
                            color = Muted, fontSize = 12.ds, lineHeight = 17.ds,
                        )
                    }
                    if (f.failure == null) Text(percent(f), color = paper, fontWeight = FontWeight.Bold, fontSize = 15.ds)
                    if (canHide && running) Text(
                        "Hide", color = paper, fontWeight = FontWeight.SemiBold, fontSize = 13.ds,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).pressable(label = "Hide the upload") { tucked = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                if (f.failure == null) {
                    DriftingTags(f.words, paper, reduce)
                    val shown by animateFloatAsState(f.progress.coerceIn(0.04f, 1f), if (reduce) snap<Float>() else tween<Float>(500), label = "flight")
                    LinearProgressIndicator(
                        progress = { shown }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).semantics { contentDescription = f.step },
                        color = Pill, trackColor = Card2, drawStopIndicator = {},
                    )
                }
                if (f.failure != null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    f.secondary?.let { (label, go) -> DrawerButton(label, primary = false, onClick = go) }
                    Spacer(Modifier.width(8.dp))
                    f.primary?.let { (label, go) -> DrawerButton(label, primary = true, onClick = go) }
                }
            }
        }
        // Tucked: a small pill at the top with the count; tap to reopen.
        AnimatedVisibility(flight != null && tucked, enter = fadeIn(), exit = fadeOut()) {
            val f = flight ?: return@AnimatedVisibility
            Row(
                Modifier.padding(top = 6.dp).soft(CircleShape, high = true).clip(CircleShape).background(ink).border(1.dp, Line, CircleShape).pressable(label = "Show the upload") { tucked = false }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (f.files > 1) "${f.file} of ${f.files} · ${percent(f)}" else percent(f), color = paper, fontSize = 12.ds, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    }
}

/** The hashtags drifting by from right to left on one line, each as wide as its word, with the ends fading into the drawer. */
@Composable
private fun DriftingTags(words: List<String>, paper: androidx.compose.ui.graphics.Color, reduce: Boolean) {
    val shown = words.distinct().take(12)
    if (shown.isEmpty()) return
    val line: @Composable () -> Unit = {
        Row { shown.forEach { w -> Text(Keywords.tag(w), color = paper.copy(alpha = 0.6f), fontSize = 13.ds, maxLines = 1, softWrap = false, modifier = Modifier.padding(end = 18.dp)) } }
    }
    if (reduce) { Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).clipToBounds()) { line() }; return }
    val t = rememberInfiniteTransition(label = "drift").animateFloat(0f, 1f, infiniteRepeatable(tween(MotionGate.settings.tagDriftS * 1000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    // Two copies side by side, moved by exactly one copy's width, so the loop has no seam.
    Box(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).clipToBounds()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(0f to androidx.compose.ui.graphics.Color.Transparent, 0.08f to androidx.compose.ui.graphics.Color.Black,
                        0.92f to androidx.compose.ui.graphics.Color.Black, 1f to androidx.compose.ui.graphics.Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            },
    ) {
        Layout({ line(); line(); line() }) { found, limits ->
            val each = found.map { it.measure(androidx.compose.ui.unit.Constraints()) }
            val w = each[0].width.coerceAtLeast(1)
            layout(limits.maxWidth, each[0].height) { each.forEachIndexed { i, p -> p.placeWithLayer((i * w), 0) { translationX = -t.value * w } } }
        }
    }
}

@Composable
private fun DrawerButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (primary) OnPill else TextHi, fontWeight = FontWeight.Medium, fontSize = 13.ds,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (primary) Pill else quietFill()).border(1.dp, if (primary) Pill else Line, RoundedCornerShape(8.dp))
            .pressable(label = label, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
