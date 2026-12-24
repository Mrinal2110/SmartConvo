package app.smartconvo.communities

import app.smartconvo.ui.ds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/** One line of Activity. [Notice.title] is the file's name, or the community's for questions about a community. */
internal fun noticeText(n: Notice): String = when (n.kind) {
    "new_comment" -> if (n.count > 1) "${n.count} new comments on ${n.title}" else "New comment on ${n.title}"
    "useful" -> if (n.count > 1) "${n.count} people found ${n.title} useful" else "Someone found ${n.title} useful"
    "new_follower" -> if (n.count > 1) "${n.count} new followers" else "You have a new follower"
    "comment_reply" -> "Someone answered you on ${n.title}"
    "new_question" -> "Someone asked about ${n.title}"
    "question_answer" -> "${n.title} answered your question"
    "new_note" -> "New question on ${n.title}"
    "post_approved" -> "${n.title} is checked and now live"
    "post_refused" -> "${n.title} was checked and not posted"
    else -> "Reply about ${n.title}"
}

/** What a line opens: the page and its argument, or null when the answer is on this page already. */
internal fun noticeTarget(n: Notice): Pair<String, String>? = when (n.kind) {
    "new_comment", "comment_reply" -> n.publicationId?.let { "read" to "$it|${fileOfPassage(n.passage.orEmpty())}|${n.passage.orEmpty()}" }
    "new_question", "question_answer" -> "community" to "${n.communityId}|questions"
    "new_note" -> "notes" to n.communityId
    "useful", "post_approved" -> n.publicationId?.let { "publication" to it }
    "new_follower" -> "people" to "1"
    else -> null
}

/**
 * Activity (Bru, 22 Dec: it is not messages, so not "Inbox"): comments and questions on what you posted, and answers to
 * what you asked. Only people who can have any see the bell and the row that open it.
 */
@Composable
internal fun ActivityPage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var questions by remember { mutableStateOf<List<Note>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        scope.work({ busy = it }, { error = it }) {
            lines = Api.inbox().items
            questions = runCatching { Api.myQuestions() }.getOrDefault(emptyList())
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp)) {
        item { KitTop("Activity", host.back) }
        if (busy && lines.isEmpty() && questions.isEmpty()) item { Spinner() }
        if (!busy && error == null && lines.isEmpty() && questions.isEmpty()) item { Status("Nothing yet. Comments on your posts and answers to your questions show up here.") }
        items(lines, key = { "i" + it.id }) { n ->
            Column {
                Row(
                    Modifier.fillMaxWidth().pressable {
                        if (!n.read) { lines = lines.map { if (it.id == n.id) it.copy(read = true) else it }; scope.work({}, {}) { Api.readNotice(n.id) } }
                        noticeTarget(n)?.let { (route, arg) -> host.open(route, arg) }
                    }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(noticeText(n), fontSize = 14.ds, lineHeight = 19.ds, fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold, color = TextHi)
                        Text(ago(n.createdAt), fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (!n.read) { Spacer(Modifier.width(12.dp)); Box(Modifier.size(8.dp).clip(CircleShape).background(Pill)) }
                }
                Hairline()
            }
        }
        if (questions.isNotEmpty()) item { Overline("Questions you sent") }
        items(questions, key = { "q" + it.id }) { NoteCard(it) }
        item { Status(error, true) }
    }
}
