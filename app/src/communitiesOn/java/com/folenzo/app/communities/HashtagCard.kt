package com.folenzo.app.communities

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Card
import com.folenzo.app.ui.DOCK_HIGH
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.soft
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.dockFoot
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable

/*
 * What a tap on a post's hashtag opens (Bru, 25 Dec): a card just above the bar with the hashtag's posts of this week, Follow,
 * and "Show only these posts". A thumb that lands on a hashtag while scrolling changes nothing: a scroll or a tap anywhere
 * else closes the card.
 */

/** Which hashtag the card is about, and the post it was tapped on. */
internal class AboutTag {
    var tag by mutableStateOf<String?>(null)
        private set
    var post: String? = null
        private set
    /** Where the card stands on the screen. */
    var at = Rect.Zero

    fun open(tag: String, post: String) { this.post = post; this.tag = tag }
    fun close() { tag = null }
}

/** Closes the card with a touch anywhere else, which then does nothing more unless it scrolls. A scroll that starts on the card closes it too. */
@Composable
internal fun Modifier.closes(about: AboutTag): Modifier {
    var here by remember { mutableStateOf(Offset.Zero) }
    if (about.tag == null) return this.onGloballyPositioned { here = it.boundsInRoot().topLeft }
    return this.onGloballyPositioned { here = it.boundsInRoot().topLeft }.pointerInput(about) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val onCard = about.at.contains(down.position + here)
            if (!onCard) about.close()
            var moved = false
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!moved && (c.position - down.position).getDistance() > viewConfiguration.touchSlop) { moved = true; about.close() }
                if (!c.pressed) { if (!onCard && !moved) c.consume(); break }
            }
        }
    }
}

/** The card itself, above the bar. [onOnly]: show only the posts with this hashtag. */
@Composable
internal fun HashtagCard(about: AboutTag, vm: AppViewModel, modifier: Modifier = Modifier, onOnly: (String, String) -> Unit) {
    val still = LocalReduceMotion.current
    var last by remember { mutableStateOf("") } // kept while the card leaves
    about.tag?.let { last = it }
    LaunchedEffect(about.tag != null) { if (about.tag != null) HashtagNumbers.refresh() }
    AnimatedVisibility(
        about.tag != null, modifier.padding(horizontal = 12.dp).padding(bottom = dockFoot() + DOCK_HIGH + 10.dp),
        enter = if (still) fadeIn(tween(0)) else fadeIn(tween(200)) + slideInVertically(tween(200, easing = SoftOut)) { it / 8 },
        exit = if (still) fadeOut(tween(0)) else fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 14 },
    ) {
        val name = Keywords.tag(last)
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth().onGloballyPositioned { about.at = it.boundsInRoot() }.soft(shape, high = true).clip(shape).background(Card).border(1.dp, Line, shape)
                .semantics { paneTitle = name; liveRegion = LiveRegionMode.Polite }.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (HashtagNumbers.known) thisWeek(HashtagNumbers.all[last.lowercase()]) else "One moment", fontSize = 13.ds, lineHeight = 18.ds, color = Muted, maxLines = 1)
                }
                val on = last.lowercase() in vm.keywords
                Box(
                    Modifier.height(44.dp).faced(false).pressable(label = if (on) "Stop following $name" else "Follow $name") { follow(vm, last.lowercase(), !on) }.semantics { role = Role.Button }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (on) "Following" else "Follow", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = if (on) Muted else TextHi) }
            }
            SheetButton("Show only these posts", true, Modifier.fillMaxWidth()) { val post = about.post.orEmpty(); about.close(); onOnly(last, post) }
        }
    }
}

/** "12 posts this week". */
internal fun thisWeek(n: TagNumbers?): String = (n?.week?.sum() ?: 0).let { if (it == 0) "No new posts this week" else "${shortCount(it)} ${if (it == 1) "post" else "posts"} this week" }

/** Follows a hashtag or stops: Home keeps at least [Keywords.LEAST] and at most [Keywords.MAX]. Returns whether it changed. */
internal fun follow(vm: AppViewModel, tag: String, on: Boolean): Boolean {
    val mine = vm.keywords
    when {
        on && tag in mine || !on && tag !in mine -> return false
        on && mine.size >= Keywords.MAX -> { UndoNote.show("You can have up to ${Keywords.MAX} on your Home"); return false }
        !on && mine.size <= Keywords.LEAST -> { UndoNote.show("Home needs at least ${Keywords.LEAST}. Add another one first."); return false }
    }
    vm.updateKeywords(if (on) mine + tag else mine - tag)
    return true
}
