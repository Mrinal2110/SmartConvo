package com.folenzo.app.communities

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.CircleButton
import com.folenzo.app.ui.FieldFill
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.KitMenu
import com.folenzo.app.ui.MoreButton
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Panel
import com.folenzo.app.ui.PanelTitle
import com.folenzo.app.ui.Red
import com.folenzo.app.ui.Sans
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.pressable

/*
 * What a post's row opens on Home (round 4, 23 Dec): its comments, and behind the three dots Report for someone else's
 * post and Delete for my own.
 */

/** A post's plain comments all hang on its first passage, the one every post has. */
internal const val WHOLE_POST = "b0"
internal const val LONGEST_COMMENT = 500

/** What this person did to posts that isn't in the posts themselves yet: comments added, posts reported and posts deleted. */
internal object PostActs {
    /** How many comments a post has, where this phone knows it better than the post it was given. */
    val comments = mutableStateMapOf<String, Int>()
    fun commentsOn(p: Publication): Int = comments[p.id] ?: p.discussions

    /** Deleted a moment ago: they leave every list at once, and the server hears of it when Undo is over. */
    val deleted = mutableStateListOf<String>()

    fun delete(p: Publication) {
        if (p.id in deleted) return
        deleted += p.id
        Removals.start(Removals.Kind.POST, p.id, "Post deleted") { deleted -= p.id }
    }

    /** Somebody was blocked or let back in: their posts leave the lists already on the screen, or come back to them. */
    fun blocked(username: String, on: Boolean) {
        val theirs = Seen.publications.values.filter { it.personal && it.communityHandle == username }.map { it.id }
        if (on) deleted += theirs.filter { it !in deleted } else deleted -= theirs.toSet()
    }

    private val reportedAt = HashMap<String, Long>()

    /** After a report: its post, and what else of that person is on the screen, leaves the lists at once. */
    fun away(post: String?, username: String?) {
        val theirs = Seen.publications.values.filter { it.personal && username != null && it.communityHandle == username }.map { it.id } + listOfNotNull(post)
        val now = android.os.SystemClock.elapsedRealtime()
        theirs.filter { it !in deleted }.forEach { deleted += it; reportedAt[it] = now }
    }

    /** Home has a fresh list, and the server leaves out who is still away: what it does send may show again. */
    fun fresh() {
        val old = android.os.SystemClock.elapsedRealtime() - 60_000
        reportedAt.filterValues { it < old }.keys.toList().forEach { deleted -= it; reportedAt -= it }
    }

    /** Deletes a comment when Undo is over. [back] puts it in its place again: Undo was tapped, or the server refused. */
    fun deleteComment(id: String, back: () -> Unit) = Removals.start(Removals.Kind.COMMENT, id, "Comment deleted", back)

    private fun prefs(context: Context) = HomeCache.prefs(context)
    var reported by mutableStateOf<Set<String>?>(null)
    fun isReported(context: Context, id: String): Boolean = id in (reported ?: prefs(context).getStringSet("reported", emptySet()).orEmpty().also { reported = it })
    fun keepReported(context: Context, id: String) {
        val all = (reported ?: prefs(context).getStringSet("reported", emptySet()).orEmpty()) + id
        reported = all
        prefs(context).edit().putStringSet("reported", all).apply()
    }

    fun forget() { comments.clear(); reported = null; deleted -= reportedAt.keys; reportedAt.clear() }
}

/** Whether this post is mine to delete: on my own page, or in a community I run. */
internal fun mine(p: Publication): Boolean =
    if (p.personal) p.communityHandle.isNotBlank() && p.communityHandle == HomeCache.username else Seen.communities[p.communityId]?.isAdmin == true

/** The three dots of a post: quiet, no circle, with the menu that opens under them. */
@Composable
internal fun PostDots(p: Publication, onReport: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        Box(
            Modifier.size(40.dp, 44.dp).pressable(label = "Options for ${p.title}") { open = true }.semantics { contentDescription = "Options"; role = Role.Button },
            contentAlignment = Alignment.CenterEnd,
        ) { Icon(painterResource(R.drawable.nk_more), null, Modifier.size(18.dp), tint = Muted) }
        KitMenu(open, { open = false }, modifier = Modifier.widthIn(min = 200.dp, max = 280.dp)) {
            @Composable
            fun Note(title: String, text: String) = Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(title, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                Text(text, fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 2.dp))
            }
            if (mine(p)) {
                Note("Your post", "Your file stays in My Space. People who bookmarked it see for 24 hours that it was removed.")
                Hairline()
                DropdownMenuItem({ Text("Delete post", fontSize = 14.ds, color = Red) }, { open = false; PostActs.delete(p) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_trash), null, Modifier.size(18.dp), tint = Red) })
            } else if (PostActs.isReported(context, p.id)) Note("Reported", "Our team will look at it.")
            else DropdownMenuItem({ Text("Report", fontSize = 14.ds, color = TextHi) }, { open = false; onReport() },
                leadingIcon = { Icon(painterResource(R.drawable.nk_flag), null, Modifier.size(18.dp), tint = Muted) })
        }
    }
}

/** What can be wrong, and the server's word for it. The two that matter most are looked at within 48 hours. */
private val REPORT_REASONS = listOf(
    "Nude or sexual, shown without agreement" to "intimate", "Harms a child" to "minor", "Abuse or hate" to "abuse", "Spam or scam" to "spam",
    "Private information" to "privacy", "Copied work" to "copyright", "Pretending to be someone else" to "impersonation", "Something else" to "other",
)
private val REPORT_WORDS = mapOf("publication" to "this post", "comment" to "this comment", "person" to "this person", "photo" to "this photo", "community" to "this community")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportPost(p: Publication, onAway: () -> Unit = {}, onClose: () -> Unit) {
    val context = LocalContext.current
    ReportSheet("publication", p.id, p.byline, { PostActs.keepReported(context, p.id) }, onAway, onClose)
}

/**
 * Reports a post, a comment, a person, their photo or a community. [who] made it, when that can be said. Then it says that they
 * are out of sight until our team decides (Bru, 25 Dec), and offers to block them for good. [onAway] hears of it at the end,
 * so what is under the sheet doesn't go while it is read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportSheet(target: String, id: String, who: String?, onSent: () -> Unit = {}, onAway: () -> Unit = {}, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var done by remember { mutableStateOf<Reported?>(null) }
    fun finish() {
        onClose()
        done?.let { HomeCache.prefs(context).edit().remove("feed").apply(); PostActs.away(id.takeIf { target == "publication" }, it.username); onAway() }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Panel(onDismissRequest = ::finish, grip = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)) {
            done?.let { d ->
                val them = d.username?.let { "@$it" }
                PanelTitle("Reported")
                Text("You won't see ${them ?: "whoever posted this"} until our team decides. They are not told.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                Status(error, true)
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (d.username != null) com.folenzo.app.ui.PanelButton("Block for good", main = false, Modifier.weight(1f), enabled = !busy) {
                        scope.work({ busy = it }, { error = it }) { Api.block(d.username, true); finish(); UndoNote.show("$them is blocked. Settings has the list") }
                    }
                    com.folenzo.app.ui.PanelButton("Done", main = true, Modifier.weight(1f), enabled = !busy) { finish() }
                }
                return@Column
            }
            PanelTitle("Report ${REPORT_WORDS.getValue(target)}")
            Text("What is wrong? ${who ?: "Whoever it is about"} is not told who reported it.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
            val reasons = if (target == "person") listOf("Is under 18" to "underage") + REPORT_REASONS else REPORT_REASONS
            Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState())) { reasons.forEachIndexed { i, (words, code) ->
                if (i > 0) Hairline()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 50.dp).pressable(label = words, enabled = !busy) {
                        scope.work({ busy = it }, { error = it }) {
                            val sent = Api.report(target, id, code)
                            onSent()
                            if (sent.away) done = sent else { onClose(); UndoNote.show("Reported. Our team will look at it") }
                        }
                    }.semantics { role = Role.Button },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(words, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
                }
            } }
            Status(error, true)
        }
    }
}

/**
 * All of a post's comments, newest last: who, when and what they wrote. One written on a paragraph shows that paragraph's first
 * words. Replies are written there ([ParagraphTalk]), not here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentsPanel(p: Publication, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<Discussion>?>(null) }
    var gone by remember { mutableStateOf<Set<String>>(emptySet()) }
    var draft by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf<Discussion?>(null) }
    val list = rememberLazyListState()
    val shown = all.orEmpty().filter { it.id !in gone }
    fun counted() { PostActs.comments[p.id] = all.orEmpty().count { it.id !in gone } }
    fun load() = scope.work({}, { error = it }) { all = Api.discussions(p.id).sortedBy { it.createdAt.orEmpty() }; error = null; counted() }
    LaunchedEffect(p.id) { load() }
    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || busy) return
        scope.work({ busy = it }, { error = it }) {
            val d = Api.discuss(p.id, WHOLE_POST, "", "", text)
            draft = ""; error = null
            all = all.orEmpty() + d
            counted()
            list.animateScrollToItem((all.orEmpty().count { it.id !in gone } - 1).coerceAtLeast(0))
        }
    }
    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.76f).imePadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelTitle(if (shown.isEmpty()) "Comments" else count(shown.size, "comment"), Modifier.weight(1f))
                MoreButton(R.drawable.nk_close, "Close comments", onClick = onClose)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                if (all == null && error == null) item(key = "wait") { Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), color = TextHi, strokeWidth = 2.5.dp) } }
                if (all != null && shown.isEmpty()) item(key = "none") { Text("No comments yet. Write the first one.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(top = 14.dp)) }
                items(shown, key = { it.id }) { d ->
                    Column(Modifier.animateItem().padding(vertical = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, fontSize = 13.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                            Text(ago(d.createdAt), fontSize = 12.ds, color = Muted, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            if (!d.mine) Box(Modifier.heightIn(min = 32.dp).pressable(label = "Report the comment of ${d.name}") { reporting = d }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                Text("Report", fontSize = 12.ds, color = Muted)
                            }
                            if (d.canDelete) Box(
                                Modifier.heightIn(min = 32.dp).pressable(label = if (d.mine) "Delete your comment" else "Delete the comment of ${d.name}") {
                                    gone = gone + d.id; counted()
                                    PostActs.deleteComment(d.id) { gone = gone - d.id; counted() }
                                }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center,
                            ) { Text("Delete", fontSize = 12.ds, color = Muted) }
                        }
                        if (d.quote.isNotBlank()) Text("“${d.quote.trim()}”", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                        Text(d.text, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.padding(top = 1.dp))
                    }
                }
                error?.let { e -> item(key = "err") { Text(e, fontSize = 13.ds, color = com.folenzo.app.ui.Danger, modifier = Modifier.padding(vertical = 8.dp).then(if (all == null) Modifier.pressable(label = "Try again") { error = null; load() } else Modifier)) } }
            }
            Hairline()
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).edged(22.dp, FieldFill).padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text("Add a comment", fontSize = 14.ds, color = Muted)
                    BasicTextField(
                        draft, { draft = it.take(LONGEST_COMMENT) }, Modifier.fillMaxWidth().semantics { contentDescription = "Add a comment" }, maxLines = 5,
                        textStyle = TextStyle(fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, fontFamily = Sans), cursorBrush = SolidColor(TextHi),
                    )
                }
                Box(Modifier.width(8.dp))
                CircleButton(R.drawable.nk_up, "Send", enabled = draft.isNotBlank() && !busy) { send() }
            }
        }
    }
    reporting?.let { d -> ReportSheet("comment", d.id, d.name, onAway = { gone = gone + all.orEmpty().filter { it.name == d.name }.map { it.id }; counted() }) { reporting = null } }
}
