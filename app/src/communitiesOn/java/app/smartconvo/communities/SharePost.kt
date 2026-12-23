package app.smartconvo.communities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.unit.sp
import app.smartconvo.BuildConfig
import app.smartconvo.R
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Panel
import app.smartconvo.ui.Pill
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.UndoNote
import app.smartconvo.ui.pressable

/** The page anyone can open for a post, on dore's own server. */
internal fun linkOf(p: Publication): String = BuildConfig.DORE_API_URL.trimEnd('/') + "/p/" + p.id

/** A post opened from its link: Home shows it first. Anyone can write such a link, so only an id is taken from it. */
internal object Arrived {
    var post by mutableStateOf<String?>(null)

    fun from(link: Uri): Boolean {
        if (link.scheme != "dore" || link.host != "post") return false
        link.lastPathSegment?.takeIf { ID.matches(it) }?.let { post = it }
        return true
    }

    private val ID = Regex("[A-Za-z0-9_-]{8,64}")
}

/** Share a post: copy its link, send it to an app, or look at the page it opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharePanel(p: Publication, onClose: () -> Unit) {
    val context = LocalContext.current
    val link = linkOf(p)
    Panel(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text("Share this post", style = Type.title)
            Text(
                link.substringAfter("://"), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextHi,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card2).padding(horizontal = 14.dp, vertical = 13.dp),
            )
            Text("Anyone can open it, even without the app.", fontSize = 14.sp, color = Muted)
            Row(Modifier.padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Choice("Copy link", main = true) {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Link to a post on dore", link))
                    onClose(); UndoNote.show("Link copied")
                }
                Choice("Send to an app", main = false) {
                    onClose()
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)) }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).pressable(label = "See the page it opens") {
                    onClose()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)) }.onFailure { UndoNote.show("This phone has no browser to show it") }
                }.semantics { role = Role.Button },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("See the page it opens", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f))
                Icon(painterResource(R.drawable.nk_next), null, Modifier.size(20.dp), tint = Muted)
            }
        }
    }
}

@Composable
private fun RowScope.Choice(text: String, main: Boolean, onClick: () -> Unit) = Box(
    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(if (main) Pill else Card2).pressable(label = text, onClick = onClick).semantics { role = Role.Button },
    contentAlignment = Alignment.Center,
) { Text(text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = if (main) OnPill else TextHi) }
