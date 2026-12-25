package com.folenzo.app.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.folenzo.app.ui.Headline
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import kotlinx.coroutines.delay

/*
 * A person's own name, which types their @username in its place and goes back (0.9.96). It starts with the whole name there,
 * changes one short text, never moves the page around it, and waits quietly between two turns.
 */

private const val TYPE_MS = 65L
private const val ERASE_MS = 40L
private const val GAP_MS = 260L
private const val FIRST_MS = 3_000L

/** The seconds between two turns, always from 3 to 60. */
internal fun nameHold(seconds: Int): Long = seconds.coerceIn(3, 60) * 1_000L

/** What a reader sees as one letter, so a letter with its marks or an emoji is never cut in half. */
internal fun lettersOf(s: String): List<String> {
    val cut = java.text.BreakIterator.getCharacterInstance().apply { setText(s) }; val out = ArrayList<String>(); var from = cut.first()
    while (true) { val to = cut.next(); if (to == java.text.BreakIterator.DONE) return out; out += s.substring(from, to); from = to }
}

@Composable
internal fun NameLine(name: String, user: String, hold: Int, awake: () -> Boolean, modifier: Modifier = Modifier) {
    val both = remember(name, user) { listOf(lettersOf(name), lettersOf(user)) }
    var which by remember(both) { mutableIntStateOf(0) }
    var long by remember(both) { mutableIntStateOf(both[0].size) }
    var cursor by remember(both) { mutableStateOf(false) }
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val up by rememberUpdatedState(awake)
    fun seen() = up() && at[0]?.takeIf { it.isAttached }?.boundsInWindow()?.let { it.height > 1 && it.width > 1 } == true
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(both, hold) {
        var first = true
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Left in the middle of a word: it stands whole again before anything else.
            long = both[which].size; cursor = false
            while (true) {
                delay(if (first) FIRST_MS else nameHold(hold))
                if (!seen()) continue
                first = false; cursor = true
                var gone = false
                while (long > 0) { if (!seen()) { gone = true; break }; long--; delay(ERASE_MS) }
                if (!gone) { delay(GAP_MS); which = 1 - which; while (long < both[which].size) { if (!seen()) break; long++; delay(TYPE_MS) } }
                long = both[which].size
                repeat(3) { cursor = false; delay(400); cursor = true; delay(400) }
                cursor = false
            }
        }
    }
    val measure = rememberTextMeasurer(); val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().height(with(density) { 27.ds.toDp() }).onGloballyPositioned { at[0] = it }.clearAndSetSemantics { text = AnnotatedString("$name, $user"); heading() }, contentAlignment = Alignment.CenterStart) {
        // Both have to fit: 22, else 15, else three dots.
        val room = constraints.maxWidth
        val big = remember(both, room, density) { listOf(name, user).all { measure.measure(it, TextStyle(fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 22.ds), maxLines = 1, softWrap = false).size.width + with(density) { 5.dp.roundToPx() } <= room } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            HushText(both[which].take(long).joinToString(""), Modifier.weight(1f, fill = false), color = TextHi, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = if (big) 22.ds else 15.ds, lineHeight = 27.ds, textDirection = TextDirection.Content))
            Box(Modifier.padding(start = 2.dp).width(2.dp).height(if (big) 21.dp else 15.dp).background(if (cursor) TextHi else androidx.compose.ui.graphics.Color.Transparent))
        }
    }
}
