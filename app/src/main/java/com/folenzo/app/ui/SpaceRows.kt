package com.folenzo.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import kotlinx.coroutines.launch

/**
 * One of the person's own files that isn't a document folenzo reads: a picture, a web page, code, or anything else, kept just
 * as it is. [type] is for its tile ("HTML"), [what] says it in words ("Web page").
 */
data class SpaceItem(val id: String, val name: String, val type: String, val what: String, val at: Long,
    /** It runs: it stands under Code pins. */ val pin: Boolean = false,
    /** Its code can be changed here. */ val words: Boolean = false,
    val changedAt: Long = 0)

/** Which of My Space's tabs is open: 0 Files, 1 Code pins, 2 Bookmarks, 3 Articles. What was just added opens its own. */
internal object SpaceTab { var now by androidx.compose.runtime.mutableIntStateOf(0) }

/** What My Space says about who can see one of the person's own files. */
internal fun standing(posted: Boolean) = if (posted) "Posted. Anyone can open it." else "Private. Only on this phone."

/** The label on a row: who can see the file, or that it is somebody else's. */
internal enum class Mark(val icon: Int, val word: String) {
    PRIVATE(R.drawable.nk_lock, "Private"), POSTED(R.drawable.nk_globe, "Posted"), BOOKMARK(R.drawable.nk_save_on, "Bookmark"), LEAVING(R.drawable.nk_clock, "Leaving")
}

/** A label and, beside it, [line] cut to what fits. [word] says something else than the label's own. */
@Composable
internal fun MarkLine(mark: Mark, word: String?, line: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp)) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
        val posted = mark == Mark.POSTED
        val ink = if (posted) OnPill else TextHi
        Row(
            Modifier.clip(shape).background(if (posted) Pill else if (mark == Mark.PRIVATE) Card2 else Color.Transparent).border(1.dp, if (posted) Pill else if (mark == Mark.LEAVING) TextHi else Line, shape).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        ) {
            Icon(painterResource(mark.icon), null, Modifier.size(12.dp), tint = ink)
            Text(word ?: mark.word, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
        }
        Text(line, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

/** A file in My Space that isn't one of folenzo's documents: the person's own, or one they bookmarked. [selected]: several are being chosen, and this one is or isn't. */
@Composable
internal fun SpaceRow(name: String, type: String, kind: Mark, line: String, modifier: Modifier = Modifier, mark: String? = null, selected: Boolean? = null, onClick: () -> Unit, menu: @Composable (open: Boolean, onClose: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val leaving = kind == Mark.LEAVING
    Row(
        modifier.fillMaxWidth().heightIn(min = 66.dp).pressable(label = "Open $name", onClick = onClick).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeSquare(type, Modifier.alpha(if (leaving) 0.55f else 1f))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 18.ds, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MarkLine(kind, mark, line)
        }
        if (selected != null) SelectBox(selected) else Box { MoreButton(R.drawable.nk_more, "Options for $name") { open = true }; menu(open) { open = false } }
    }
}

/** The square at the end of a row while several are chosen. */
@Composable
internal fun SelectBox(on: Boolean) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    Box(
        Modifier.padding(end = 12.dp).size(22.dp).clip(shape).background(if (on) Pill else Color.Transparent).border(1.dp, if (on) Pill else Muted, shape).semantics { contentDescription = if (on) "Selected" else "Not selected" },
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(14.dp), tint = OnPill) }
}

internal class RowAction(val icon: Int, val label: String, val run: () -> Unit)

/** The menu behind a file's three dots: what it is and who sees it, then what can be done with it. Delete works only while it is held. */
@Composable
internal fun RowMenu(open: Boolean, onClose: () -> Unit, name: String, what: String, seen: String?, actions: List<RowAction>, onHeldDelete: (() -> Unit)? = null) {
    KitMenu(open, onClose, modifier = Modifier.widthIn(min = 220.dp, max = 290.dp)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp).semantics(mergeDescendants = true) {}) {
            Text(name, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(what, fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 2.dp))
            if (seen != null) Text(seen, fontSize = 12.ds, lineHeight = 17.ds, color = Muted)
        }
        HorizontalDivider(thickness = 1.dp, color = Line)
        actions.forEach { a ->
            DropdownMenuItem(
                { Text(a.label, fontSize = 14.ds, color = TextHi) }, { onClose(); a.run() },
                leadingIcon = { Icon(painterResource(a.icon), null, Modifier.size(18.dp), tint = Muted) },
            )
        }
        if (onHeldDelete != null) HoldRow("Delete", name) { onClose(); onHeldDelete() }
    }
}

/** Fills with red while it is held and acts when it is full. Letting go early only says to hold longer. A screen reader taps it. */
@Composable
private fun HoldRow(label: String, name: String, onHeld: () -> Unit) {
    val fill = remember { Animatable(0f) }
    var says by remember { mutableStateOf(label) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val act by rememberUpdatedState(onHeld)
    val ink = Red
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).drawBehind { drawRect(ink.copy(alpha = 0.18f), size = Size(size.width * fill.value, size.height)) }
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Hold to ${label.lowercase()} $name"; onClick(label) { act(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    says = "Keep holding"
                    var done = false
                    val run = scope.launch {
                        fill.animateTo(1f, tween(MotionGate.settings.deleteHoldMs, easing = LinearEasing))
                        done = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        act()
                    }
                    waitForUpOrCancellation()
                    if (!done) { run.cancel(); says = "Hold longer"; scope.launch { fill.animateTo(0f, tween(200)) } }
                }
            }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.nk_trash), null, Modifier.size(18.dp), tint = ink)
        Text(says, fontSize = 14.ds, color = ink, modifier = Modifier.padding(start = 15.dp))
    }
}
