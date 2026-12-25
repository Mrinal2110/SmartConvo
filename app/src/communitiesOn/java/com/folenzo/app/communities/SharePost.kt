package com.folenzo.app.communities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.ds
import com.folenzo.app.BuildConfig
import com.folenzo.app.R
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Panel
import com.folenzo.app.ui.PanelButton
import com.folenzo.app.ui.PanelTitle
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.pressable

/** The page anyone can open for a post, on folenzo's own server. */
internal fun linkOf(p: Publication): String = BuildConfig.PUBLIC_URL.trimEnd('/') + "/p/" + p.id

/** The same for a person's page. */
internal fun linkOfPerson(username: String): String = BuildConfig.PUBLIC_URL.trimEnd('/') + "/u/" + username

/** Sends the link of a person's page to an app the reader picks. */
internal fun sharePerson(context: Context, username: String) {
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, linkOfPerson(username)), null)) }
}

/** A post opened from its link: Home shows it first. Anyone can write such a link, so only an id is taken from it. */
internal object Arrived {
    var post by mutableStateOf<String?>(null)
    /** Somebody's page. */
    var person by mutableStateOf<String?>(null)

    /** A comment, from its alert: what "read" opens, and the line of Activity to mark as read. */
    var comment by mutableStateOf<Pair<String, String?>?>(null)

    fun commentLink(post: String, passage: String?, notice: String?): Uri =
        Uri.Builder().scheme("folenzo").authority("comment").appendPath(post).appendQueryParameter("at", passage ?: WHOLE_POST).apply { notice?.let { appendQueryParameter("notice", it) } }.build()

    fun from(link: Uri): Boolean {
        if (link.scheme == "folenzo" && link.host == "comment") {
            val at = link.getQueryParameter("at")?.takeIf { PASSAGE.matches(it) } ?: WHOLE_POST
            link.lastPathSegment?.takeIf { ID.matches(it) }?.let { comment = "$it|${fileOfPassage(at)}|$at" to link.getQueryParameter("notice")?.takeIf { n -> n.length < 80 } }
            return true
        }
        if (link.scheme == "folenzo" && link.host == "person") { link.lastPathSegment?.takeIf { USERNAME.matches(it) }?.let { person = it }; return true }
        if (link.scheme != "folenzo" || link.host != "post") return false
        link.lastPathSegment?.takeIf { ID.matches(it) }?.let { post = it }
        return true
    }

    private val USERNAME = Regex("[a-z0-9_.]{3,30}")
    private val PASSAGE = Regex("[a-z0-9-]{1,40}")
    private val ID = Regex("[A-Za-z0-9_-]{8,64}")
}

/** Share a post: copy its link, send it to an app, or look at the page it opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharePanel(p: Publication, onClose: () -> Unit) {
    val context = LocalContext.current
    val link = linkOf(p)
    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 26.dp)) {
            PanelTitle("Share this post")
            Text(
                link.substringAfter("://"), fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi,
                modifier = Modifier.padding(top = 8.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Card2).padding(horizontal = 14.dp, vertical = 13.dp),
            )
            Text("Anyone can open it, even without the app.", fontSize = 14.ds, color = Muted)
            Row(Modifier.padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelButton("Copy link", main = true, Modifier.weight(1f).heightIn(min = 44.dp)) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Link to a post on ${com.folenzo.app.ui.Brand.name}", link))
                    onClose(); UndoNote.show("Link copied")
                }
                PanelButton("Send to an app", main = false, Modifier.weight(1f).heightIn(min = 44.dp)) {
                    onClose()
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable(label = "See the page it opens") {
                    onClose()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)) }.onFailure { UndoNote.show("This phone has no browser to show it") }
                }.semantics { role = Role.Button },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("See the page it opens", fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, modifier = Modifier.weight(1f))
                Icon(painterResource(R.drawable.nk_next), null, Modifier.size(20.dp), tint = Muted)
            }
        }
    }
}
