package com.folenzo.app.communities

import com.folenzo.app.ui.ds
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
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.RowsCard
import com.folenzo.app.ui.pressable

/** One line of Activity. [Notice.title] is the file's name. */
internal fun noticeText(n: Notice): String = when (n.kind) {
    "new_comment" -> if (n.count > 1) "${n.count} new comments on ${n.title}" else "New comment on ${n.title}"
    "useful" -> if (n.count > 1) "${n.count} people found ${n.title} useful" else "Someone found ${n.title} useful"
    "new_follower" -> if (n.count > 1) "${n.count} people subscribed to you" else if (n.who != null) "${n.who.second} subscribed to you" else "You have a new subscriber"
    "comment_reply" -> "Someone answered you on ${n.title}"
    "post_approved" -> "${n.title} is checked and now live"
    "post_refused" -> "${n.title} was checked and not posted"
    "staff_urgent" -> "Something was reported. Decide in the panel within 48 hours"
    else -> "Reply about ${n.title}"
}

/** What a line opens: the page and its argument, or null when there is nothing to open. */
internal fun noticeTarget(n: Notice): Pair<String, String>? = when (n.kind) {
    "new_comment", "comment_reply" -> n.publicationId?.let { "read" to "$it|${fileOfPassage(n.passage.orEmpty())}|${n.passage.orEmpty()}" }
    "useful", "post_approved" -> n.publicationId?.let { "publication" to it }
    "new_follower" -> n.who?.let { "person" to it.first } ?: ("profile" to "")
    else -> null
}

/**
 * Activity (Bru, 22 Dec: it is not messages, so not "Inbox"): comments on what you posted, answers
 * to your comments, and new subscribers: one by name, more than one as a number. Only people who can have any see the bell and the row that open it.
 */
@Composable
internal fun ActivityPage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        scope.work({ busy = it }, { error = it }) {
            lines = Api.inbox().items
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp)) {
        item { KitTop("Activity", host.back) }
        if (busy && lines.isEmpty()) item { Spinner() }
        if (!busy && error == null && lines.isEmpty()) item { Status("Nothing yet. Comments on your posts and new subscribers show up here.") }
        if (lines.isNotEmpty()) item {
            RowsCard(Modifier.padding(top = 14.dp)) { lines.forEach { n ->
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
            } }
        }
        item { Status(error, true) }
    }
}
