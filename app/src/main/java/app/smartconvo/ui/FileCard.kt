package app.smartconvo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.engine.DocumentRevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Delete filling up while it is held: the one red in the app, as drawn in the design. */
private val HOLD_RED = Color(0xFFB4473F)

/** Counted once for each file and kept while the app runs, so a card opens with its numbers in place. */
private val counted = java.util.concurrent.ConcurrentHashMap<String, FileNumbers>()

/**
 * A file's details inside its opened My Space row (Bru, 22 Dec): facts that fit any kind of file, never what is written
 * in it, then Chat, Read, Add tag and Delete side by side. The space for the numbers is there before they are counted,
 * so the card grows once.
 */
@Composable
internal fun FileDetails(vm: AppViewModel, d: DocumentRevision, asked: Int, onChat: () -> Unit, onRead: () -> Unit, onTag: () -> Unit, onDelete: () -> Unit) {
    var n by remember(d.key) { mutableStateOf(counted[d.key]) }
    LaunchedEffect(d.key) { if (n == null) n = withContext(Dispatchers.Default) { CountFile.of(d, vm.originals) }.also { counted[d.key] = it } }
    val f = n
    fun num(v: Int?) = v?.let { "%,d".format(it) } ?: "\u2026"
    val sheet = formatTag(d.format).startsWith("X") || formatTag(d.format) == "ODS"
    Column(Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 6.dp, bottom = 13.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Big(num(f?.words), "words")
            Big(d.pageCount?.toString() ?: "1", if (sheet) (if (d.pageCount == 1) "sheet" else "sheets") else if ((d.pageCount ?: 1) == 1) "page" else "pages")
            Big(f?.let { "${it.minutes} min" } ?: "\u2026", "to read")
        }
        val bars = f?.bars.orEmpty()
        if (f == null || bars.size > 1) {
            val most = (bars.maxOrNull() ?: 1).coerceAtLeast(1)
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).height(46.dp).semantics(mergeDescendants = true) { contentDescription = "Words on each part of the file" },
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom,
            ) { bars.forEach { b -> Box(Modifier.weight(1f).fillMaxHeight((b.toFloat() / most).coerceIn(0.05f, 1f)).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(TextHi)) } }
            Text(if ((d.pageCount ?: 1) in 2..bars.size) (if (sheet) "Words on each sheet" else "Words on each page") else "Words on each part", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
        val tag = vm.stacksOf(d.docId).firstOrNull()?.name
        listOf(
            "Letters" to num(f?.letters),
            if (sheet) "Rows" to num(f?.rows) else "Paragraphs" to num(f?.paragraphs),
            (if (sheet) "Words a sheet" else "Words a page") to num(f?.let { it.words / (d.pageCount ?: 1).coerceAtLeast(1) }),
            "Tables" to (f?.let { if (it.tables == 0) "None" else "${it.tables}" } ?: "\u2026"),
            "Pictures" to (f?.let { if (it.pictures == 0) "None" else "${it.pictures}" } ?: "\u2026"),
            "Topics" to num(f?.topics),
            "Top word" to (f?.let { it.topWord?.let { w -> "\u201C$w\u201D" } ?: "None" } ?: "\u2026"),
            "Used" to (f?.let { if (it.topWord == null) "None" else "${it.topUses} times" } ?: "\u2026"),
            "Longest part" to (f?.let { it.longest?.let { p -> if (sheet) "sheet $p" else "page $p" } ?: "The only one" } ?: "\u2026"),
            "Made as" to (f?.let { when { it.scanned == 0 -> "Typed"; it.scanned >= (d.pageCount ?: 1) -> "Scanned"; else -> "${it.scanned} scanned" } } ?: "\u2026"),
            "Tag" to (tag?.let { "#$it" } ?: "None"),
            "Asked" to when (asked) { 0 -> "Not yet"; 1 -> "1 time"; else -> "$asked times" },
            "Added" to sayDay(d.importedAtMillis),
            "Type" to formatTag(d.format),
        ).chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, fontSize = 12.sp, color = Muted)
                        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) } // the last row keeps the same three columns
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardButton(R.drawable.nk_chat, "Chat", main = true, onClick = onChat)
            CardButton(R.drawable.nk_read, "Read", onClick = onRead)
            CardButton(R.drawable.nk_tag, "Add tag", onClick = onTag)
            HoldButton(R.drawable.nk_trash, "Delete", onDelete)
        }
    }
}

@Composable
private fun RowScope.Big(value: String, label: String) {
    Column(Modifier.weight(1f)) {
        Text(value, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TextHi, maxLines = 1)
        Text(label, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun RowScope.CardButton(icon: Int, label: String, main: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(15.dp)).background(if (main) Pill else Card2).pressable(label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(22.dp), tint = if (main) OnPill else TextHi) }
}

/**
 * Works only while it is held: it fills from the left for as long as the console says, then acts. Letting go early says
 * so and nothing happens. A screen reader can't hold, so for it this is a plain button (there is an Undo either way).
 */
@Composable
internal fun RowScope.HoldButton(icon: Int, label: String, onHeld: () -> Unit) {
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val act by rememberUpdatedState(onHeld)
    Box(
        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(15.dp)).background(Card2)
            .drawBehind { drawRect(HOLD_RED, size = Size(size.width * fill.value, size.height)) }
            .semantics { role = Role.Button; contentDescription = "Hold to ${label.lowercase()}"; onClick(label) { act(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    var done = false
                    val run = scope.launch {
                        fill.animateTo(1f, tween(MotionGate.settings.deleteHoldMs, easing = LinearEasing))
                        done = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        act()
                    }
                    waitForUpOrCancellation()
                    if (!done) {
                        run.cancel()
                        scope.launch { fill.animateTo(0f, tween(200)) }
                        UndoNote.show("Keep holding to ${label.lowercase()}")
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(22.dp), tint = if (fill.value > 0.5f) Color.White else TextHi) }
}
