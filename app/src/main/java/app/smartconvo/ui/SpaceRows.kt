package app.smartconvo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import kotlinx.coroutines.launch

/**
 * One of the person's own files that isn't a document dore reads: a picture, a web page, code, or anything else, kept just
 * as it is. [type] is for its tile ("HTML"), [what] says it in words ("Web page").
 */
data class SpaceItem(val id: String, val name: String, val type: String, val what: String, val at: Long)

/** What My Space says about who can see one of the person's own files. */
internal fun standing(posted: Boolean) = if (posted) "Posted. Anyone can open it." else "Only you can see this."

/** A file in My Space that isn't one of dore's documents: the person's own, or one they bookmarked ([bookmark]). [leaving]: its maker
 *  removed it, and [line] says how long it stays in the list. */
@Composable
internal fun SpaceRow(name: String, type: String, line: String, bookmark: Boolean, modifier: Modifier = Modifier, leaving: Boolean = false, onClick: () -> Unit, menu: @Composable (open: Boolean, onClose: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(18.dp)).pressable(label = "Open $name", onClick = onClick).padding(end = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeSquare(type, Modifier.alpha(if (leaving) 0.55f else 1f))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.5.ds, lineHeight = 19.ds, color = if (leaving) TextHi.copy(alpha = 0.55f) else TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (bookmark) Icon(painterResource(R.drawable.nk_save_on), null, Modifier.padding(end = 4.dp).size(12.dp), tint = Muted)
                Text(line, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = if (leaving) FontWeight.Medium else FontWeight.Normal, color = if (leaving) Leaving else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box { KitIconButton(R.drawable.nk_more, "Options for $name", size = 20) { open = true }; menu(open) { open = false } }
    }
}

internal class RowAction(val icon: Int, val label: String, val run: () -> Unit)

/** The menu behind a file's three dots: what it is and who sees it, then what can be done with it. Delete works only while it is held. */
@Composable
internal fun RowMenu(open: Boolean, onClose: () -> Unit, name: String, what: String, seen: String?, actions: List<RowAction>, onHeldDelete: (() -> Unit)? = null) {
    DropdownMenu(open, onClose, containerColor = Card, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(min = 220.dp, max = 290.dp)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp).semantics(mergeDescendants = true) {}) {
            Text(name, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(what, fontSize = 12.5.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(top = 2.dp))
            if (seen != null) Text(seen, fontSize = 12.5.ds, lineHeight = 18.ds, color = Muted)
        }
        HorizontalDivider(thickness = 0.5.dp, color = Line)
        actions.forEach { a ->
            DropdownMenuItem(
                { Text(a.label, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi) }, { onClose(); a.run() },
                leadingIcon = { Icon(painterResource(a.icon), null, Modifier.size(20.dp), tint = TextHi) },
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
    val ink = if (fill.value > 0.5f) Color.White else TextHi
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).drawBehind { drawRect(HOLD_RED, size = Size(size.width * fill.value, size.height)) }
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
        Icon(painterResource(R.drawable.nk_trash), null, Modifier.size(20.dp), tint = ink)
        Text(says, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = ink, modifier = Modifier.padding(start = 15.dp))
    }
}
