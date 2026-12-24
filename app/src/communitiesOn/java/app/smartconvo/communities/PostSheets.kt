package app.smartconvo.communities

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CircleButton
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Panel
import app.smartconvo.ui.PanelTitle
import app.smartconvo.ui.Sans
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.UNDO_MS
import app.smartconvo.ui.UndoNote
import app.smartconvo.ui.ds
import app.smartconvo.ui.pressable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * What a post's row opens on Home (round 4, 23 Dec): its comments, and behind the three dots Report for someone else's
 * post and Delete for my own.
 */

/** A post's plain comments all hang on its first passage, the one every post has. */
internal const val WHOLE_POST = "b0"
internal const val LONGEST_COMMENT = 500

/** What this person did to posts that isn't in the posts themselves yet: comments added, posts reported and posts deleted. */
internal object PostActs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** How many comments a post has, where this phone knows it better than the post it was given. */
    val comments = mutableStateMapOf<String, Int>()
    fun commentsOn(p: Publication): Int = comments[p.id] ?: p.discussions

    /** Deleted a moment ago: they leave every list at once, and the server hears of it when Undo is over. */
    val deleted = mutableStateListOf<String>()

    fun delete(p: Publication) {
        if (p.id in deleted) return
        deleted += p.id
        val job = scope.launch {
            delay(UNDO_MS)
            try { Api.withdraw(p.id) } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e is ApiError && e.code == 404) return@launch // it is gone already
                deleted -= p.id
                UndoNote.show((e as? ApiError)?.message ?: "Couldn't delete the post. Try again")
            }
        }
        UndoNote.show("Post deleted") { job.cancel(); deleted -= p.id }
    }

    /** Sends [act] when Undo is over, unless [undo] was tapped first. */
    fun later(text: String, undo: () -> Unit, failed: (String) -> Unit, act: suspend () -> Unit) {
        val job = scope.launch {
            delay(UNDO_MS)
            try { act() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (!(e is ApiError && e.code == 404)) failed((e as? ApiError)?.message ?: "Can't reach dore right now. Try again.") }
        }
        UndoNote.show(text) { job.cancel(); undo() }
    }

    private fun prefs(context: Context) = HomeCache.prefs(context)
    var reported by mutableStateOf<Set<String>?>(null)
    fun isReported(context: Context, id: String): Boolean = id in (reported ?: prefs(context).getStringSet("reported", emptySet()).orEmpty().also { reported = it })
    fun keepReported(context: Context, id: String) {
        val all = (reported ?: prefs(context).getStringSet("reported", emptySet()).orEmpty()) + id
        reported = all
        prefs(context).edit().putStringSet("reported", all).apply()
    }

    fun forget() { comments.clear(); reported = null }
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
        DropdownMenu(open, { open = false }, containerColor = Card, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(min = 200.dp, max = 280.dp)) {
            @Composable
            fun Note(title: String, text: String) = Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(title, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                Text(text, fontSize = 12.ds, lineHeight = 17.ds, color = Muted, modifier = Modifier.padding(top = 2.dp))
            }
            if (mine(p)) {
                Note("Your post", "Your file stays in My Space. People who bookmarked it see for 24 hours that it was removed.")
                Hairline()
                DropdownMenuItem({ Text("Delete post", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi) }, { open = false; PostActs.delete(p) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_trash), null, Modifier.size(20.dp), tint = TextHi) })
            } else if (PostActs.isReported(context, p.id)) Note("Reported", "Our team will look at it.")
            else DropdownMenuItem({ Text("Report", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi) }, { open = false; onReport() },
                leadingIcon = { Icon(painterResource(R.drawable.nk_flag), null, Modifier.size(20.dp), tint = TextHi) })
        }
    }
}

/** What can be wrong with a post, and the server's word for it. */
internal val REPORT_REASONS = listOf(
    "Spam" to "spam", "Abuse or hate" to "abuse", "Private information" to "privacy", "Copied work" to "copyright",
    "Pretending to be someone else" to "impersonation", "Something else" to "other",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportPost(p: Publication, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)) {
            PanelTitle("Report this post")
            Text("What is wrong with it? ${p.byline} is not told who reported it.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
            REPORT_REASONS.forEachIndexed { i, (words, code) ->
                if (i > 0) Hairline()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 50.dp).pressable(label = words, enabled = !busy) {
                        scope.work({ busy = it }, { error = it }) {
                            Api.report("publication", p.id, code)
                            PostActs.keepReported(context, p.id)
                            onClose(); UndoNote.show("Reported. Our team will look at it")
                        }
                    }.semantics { role = Role.Button },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(words, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
                }
            }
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
                CircleButton(R.drawable.nk_close, "Close comments", fill = Card2, ink = TextHi, onClick = onClose)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                if (all == null && error == null) item(key = "wait") { Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), color = TextHi, strokeWidth = 2.5.dp) } }
                if (all != null && shown.isEmpty()) item(key = "none") { Text("No comments yet. Write the first one.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(top = 14.dp)) }
                items(shown, key = { it.id }) { d ->
                    Column(Modifier.animateItem().padding(vertical = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, fontSize = 13.ds, lineHeight = 18.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                            Text(ago(d.createdAt), fontSize = 12.ds, color = Muted, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            if (d.canDelete) Box(
                                Modifier.heightIn(min = 32.dp).pressable(label = if (d.mine) "Delete your comment" else "Delete the comment of ${d.name}") {
                                    gone = gone + d.id; counted()
                                    PostActs.later("Comment deleted", undo = { gone = gone - d.id; counted() }, failed = { gone = gone - d.id; counted(); UndoNote.show(it) }) { Api.deleteDiscussion(d.id) }
                                }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center,
                            ) { Text("Delete", fontSize = 12.ds, color = Muted) }
                        }
                        if (d.quote.isNotBlank()) Text("“${d.quote.trim()}”", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                        Text(d.text, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.padding(top = 1.dp))
                    }
                }
                error?.let { e -> item(key = "err") { Text(e, fontSize = 13.ds, color = app.smartconvo.ui.Danger, modifier = Modifier.padding(vertical = 8.dp).then(if (all == null) Modifier.pressable(label = "Try again") { error = null; load() } else Modifier)) } }
            }
            Hairline()
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(Card2).padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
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
}
