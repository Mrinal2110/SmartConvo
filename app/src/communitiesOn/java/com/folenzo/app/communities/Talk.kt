package com.folenzo.app.communities

import com.folenzo.app.ui.Rolling
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.BookSerif
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CircleButton
import com.folenzo.app.ui.Danger
import com.folenzo.app.ui.FieldFill
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.MoreButton
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Panel
import com.folenzo.app.ui.PanelTitle
import com.folenzo.app.ui.Sans
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.launch

/*
 * Comments on a paragraph of a posted article or file (Master, 24 Dec: "must have"). Every comment can be answered, so
 * they go on as a chain. The comments of the whole post stay a plain list ([CommentsPanel]). Files in My Space have none.
 */

/** Where a comment stands in the chain: how far it steps in (at most twice), and who it answers when it no longer steps. */
internal data class Linked(val d: Discussion, val step: Int, val to: String?)

/** The deepest a reply steps in. After that replies stay in line, so a long chain never runs out of room. */
private const val STEPS = 2

/**
 * [all] in reading order: each comment, then everything under it. A deleted comment keeps its place only while something
 * under it still stands. [gone] holds the ones deleted on this phone a moment ago.
 */
internal fun chain(all: List<Discussion>, gone: Set<String> = emptySet()): List<Linked> {
    val ids = all.mapTo(HashSet()) { it.id }
    val under = all.groupBy { d -> d.replyTo?.takeIf { it in ids } }
    val out = ArrayList<Linked>()
    fun add(d: Discussion, depth: Int, up: Discussion?) {
        val at = out.size
        val dead = d.deleted || d.id in gone
        out += Linked(if (dead) d.copy(deleted = true) else d, depth.coerceAtMost(STEPS), up?.takeIf { depth > STEPS && !(it.deleted || it.id in gone) }?.name)
        under[d.id].orEmpty().forEach { add(it, depth + 1, d) }
        if (dead && out.size == at + 1) out.removeAt(at)
    }
    under[null].orEmpty().forEach { add(it, 0, null) }
    return out
}

/** Says once at the top of the text that paragraphs can be talked about. */
@Composable
internal fun ParagraphTip(modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(14.dp), tint = Muted)
    Text("Tap any paragraph to talk about it", fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(start = 6.dp))
}

/** The small mark beside a paragraph people talked about. */
@Composable
internal fun ParagraphMark(n: Int, modifier: Modifier = Modifier) {
    if (n <= 0) return
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = count(n, "comment") }, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(14.dp), tint = Muted)
        Rolling(n, FIGURES.copy(fontSize = 12.ds, lineHeight = 15.ds, fontWeight = FontWeight.SemiBold, color = Muted), Modifier.padding(start = 2.dp))
    }
}

/**
 * The comments on one paragraph: its words, the chain, and the box to write in. [onCount] hears how many there are now,
 * for the mark beside the paragraph. [onPerson] opens the page of who wrote one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ParagraphTalk(p: Publication, passage: String, words: String, onCount: (Int) -> Unit, onPerson: ((String) -> Unit)?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var all by remember(passage) { mutableStateOf<List<Discussion>?>(null) }
    var gone by remember(passage) { mutableStateOf<Set<String>>(emptySet()) }
    var to by remember(passage) { mutableStateOf<Discussion?>(null) }
    var lit by remember(passage) { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(passage) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf<Discussion?>(null) }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val rows = remember(all, gone) { chain(all.orEmpty(), gone) }
    val n = rows.count { !it.d.deleted }
    fun load() = scope.work({}, { error = it }) { error = null; all = Api.discussions(p.id, passage, chain = true); onCount(chain(all.orEmpty(), gone).count { !it.d.deleted }) }
    LaunchedEffect(passage) { if (p.allowDiscussions) load() }

    /** One more or one fewer, here, beside the paragraph and in the post's own number. */
    fun changed(by: Int) { onCount(chain(all.orEmpty(), gone).count { !it.d.deleted }); PostActs.comments[p.id] = (PostActs.commentsOn(p) + by).coerceAtLeast(0) }
    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || busy) return
        val answered = to
        scope.work({ busy = it }, { error = it }) {
            val d = Api.discuss(p.id, passage, words, words.take(40) + if (words.length > 40) "…" else "", text, answered?.id)
            draft = ""; error = null; to = null
            all = all.orEmpty() + d
            changed(1)
            lit = d.id
            chain(all.orEmpty(), gone).indexOfFirst { it.d.id == d.id }.takeIf { it >= 0 }?.let { list.animateScrollToItem(it) }
        }
    }
    fun delete(d: Discussion) {
        gone = gone + d.id
        if (to?.id == d.id) to = null
        changed(-1)
        PostActs.deleteComment(d.id) { gone = gone - d.id; changed(1) }
    }

    reporting?.let { d -> ReportSheet("comment", d.id, d.name, onAway = {
        val theirs = all.orEmpty().filter { it.name == d.name && it.id !in gone && !it.deleted }.map { it.id }
        gone = gone + theirs
        if (to?.id in theirs) to = null
        changed(-theirs.size)
    }) { reporting = null } }
    Panel(onDismissRequest = onClose) {
        val high = (LocalConfiguration.current.screenHeightDp * 0.8f).coerceAtMost(600f).dp - 30.dp // the grip above it
        Column(Modifier.fillMaxWidth().height(high).imePadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelTitle(if (n > 0) count(n, "comment") else if (all == null && error == null && p.allowDiscussions) "Comments" else if (p.allowDiscussions) "Be the first to comment" else "Comments are off", Modifier.weight(1f))
                MoreButton(R.drawable.nk_close, "Close comments", onClick = onClose)
            }
            val bar = TextHi
            Text(
                words, fontFamily = BookSerif, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 6.dp).drawBehind { drawRect(bar, Offset.Zero, Size(2.5.dp.toPx(), size.height)) }.padding(start = 12.dp),
            )
            if (!p.allowDiscussions) {
                Text("${p.byline} turned comments off for this post.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(18.dp))
                return@Column
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp)) {
                if (all == null && error == null) item(key = "wait") { Spinner() }
                items(rows, key = { it.d.id }) { r ->
                    Comment(r, if (r.d.publisher && !p.personal) p.byline else r.d.name, lit == r.d.id, { lit = null }, Modifier.animateItem(),
                        onPerson = r.d.name.removePrefix("@").takeIf { r.d.name.startsWith("@") && onPerson != null }?.let { who -> { onPerson?.invoke(who) } },
                        onReply = { to = r.d; lit = r.d.id; runCatching { focus.requestFocus() }; scope.launch { list.animateScrollToItem(rows.indexOf(r).coerceAtLeast(0)) } },
                        onDelete = { delete(r.d) }, onReport = { reporting = r.d })
                }
                error?.let { e -> item(key = "err") { Text(e, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(vertical = 8.dp).then(if (all == null) Modifier.pressable(label = "Try again") { load() } else Modifier)) } }
            }
            to?.let { t ->
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Replying to ${t.name}", fontSize = 13.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(Modifier.heightIn(min = 40.dp).pressable(label = "Cancel the reply") { to = null }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Text("Cancel", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                    }
                }
            }
            Hairline()
            val hint = if (to == null) "Add a comment" else "Write a reply"
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).edged(22.dp, FieldFill).padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text(hint, fontSize = 14.ds, color = Muted)
                    BasicTextField(
                        draft, { draft = it.take(LONGEST_COMMENT) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint }, maxLines = 5,
                        textStyle = TextStyle(fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, fontFamily = Sans), cursorBrush = SolidColor(TextHi),
                    )
                }
                Spacer(Modifier.width(8.dp))
                CircleButton(R.drawable.nk_up, "Send", enabled = draft.isNotBlank() && !busy) { send() }
            }
        }
    }
}

/** One comment. The lines on its left say which comments it stands under; [lit] shows for a moment which one is meant. */
@Composable
private fun Comment(r: Linked, name: String, lit: Boolean, unlit: () -> Unit, modifier: Modifier, onPerson: (() -> Unit)?, onReply: () -> Unit, onDelete: () -> Unit, onReport: () -> Unit) {
    val d = r.d
    val line = TextHi.copy(alpha = 0.2f)
    val glow = remember { Animatable(Color.Transparent) }
    val still = LocalReduceMotion.current
    val tint = Card2
    LaunchedEffect(lit) {
        if (!lit) return@LaunchedEffect
        glow.snapTo(tint)
        glow.animateTo(tint.copy(alpha = 0f), tween(if (still) 1600 else 1400, delayMillis = 200))
        unlit()
    }
    Column(
        modifier.fillMaxWidth().drawBehind {
            repeat(r.step) { i -> drawRect(line, Offset((8 + i * 23.5f).dp.toPx(), 0f), Size(1.5.dp.toPx(), size.height)) }
        }.padding(start = (r.step * 23.5f).dp).background(glow.value, RoundedCornerShape(10.dp)).padding(top = 10.dp),
    ) {
        if (d.deleted) { Text("Comment deleted", fontSize = 13.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(bottom = 8.dp)); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Text(name, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (onPerson == null) Modifier else Modifier.pressable(label = "Open $name", onClick = onPerson))
            }
            Text(ago(d.createdAt), fontSize = 12.ds, color = Muted, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
        }
        r.to?.let { Text("to $it", fontSize = 12.ds, lineHeight = 16.ds, color = Muted) }
        Text(d.text, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Small("Reply", "Reply to $name", onReply)
            if (!d.mine) Small("Report", "Report the comment of $name", onReport)
            if (d.canDelete) Small("Delete", if (d.mine) "Delete your comment" else "Delete the comment of $name", onDelete)
        }
    }
}

@Composable
private fun Small(text: String, label: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 36.dp).pressable(label = label, onClick = onClick), contentAlignment = Alignment.Center) {
    Text(text, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = Muted)
}
