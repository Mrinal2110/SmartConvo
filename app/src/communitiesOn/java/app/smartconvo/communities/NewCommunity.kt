package app.smartconvo.communities

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.KitChip
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.pressable

/** The kinds of community (Bru, 22 Dec), in the order they are offered. The first is the server's word, the last the row title in Discover. */
internal val COMMUNITY_KINDS = listOf(
    Triple("school", "School", "Schools"), Triple("coaching", "Coaching", "Coaching"), Triple("government", "Government", "Government"),
    Triple("company", "Company", "Companies"), Triple("residents", "Residents", "Residents"), Triple("society", "Society", "Societies"),
    Triple("club", "Club", "Clubs"), Triple("books", "Books", "Books"), Triple("other", "Other", "More communities"),
)
private val ROLES = listOf("Staff", "Member", "Reader")

/**
 * New community, in two short steps (design of 22 Dec). First its photo, name, kind and what it is about. Then who the
 * person is in it, an official link for the verified tick, what readers can do, and one promise. Posts never ask these again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreatePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    var picture by remember { mutableStateOf<ByteArray?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var ask by rememberSaveable { mutableStateOf(true) }
    var download by rememberSaveable { mutableStateOf(false) }
    var promise by rememberSaveable { mutableStateOf(false) }
    val requestId = rememberSaveable { java.util.UUID.randomUUID().toString() } // a second tap after a lost answer makes no second one
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(Unit) { count = runCatching { Api.communityCount() }.getOrNull() }
    LaunchedEffect(photo) {
        picture = photo?.let { uprightJpeg(context, it) }
        if (photo != null && picture == null) { error = "That picture couldn't be used."; photo = null }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) { error = null; photo = it } }
    val full = count?.let { (made, most) -> made >= most } == true
    BackHandler(step == 1 && !busy) { step = 0; error = null }

    fun next() {
        error = when {
            name.trim().length < 2 -> "Give it a name first"
            kind.isEmpty() -> "Pick a kind"
            else -> null
        }
        if (error == null) step = 1
    }
    fun create() {
        error = when {
            role.isEmpty() -> "Pick your role first"
            !promise -> "Tick the promise first"
            else -> null
        }
        if (error != null || busy) return
        scope.work({ busy = it }, { error = it }) {
            val c = Seen.keep(Api.create(name.trim(), about.trim(), kind, role, link.trim(), ask, download, requestId))
            picture?.let { p -> runCatching { Api.putPoster(c.id, p); Seen.keep(Api.community(c.id)) } } // it can be added on its page too
            PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_CREATE)
            host.back(); host.open("community", c.id)
        }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop("New community", { if (step == 1 && !busy) { step = 0; error = null } else host.back() }) {
            if (!full) Text("${step + 1} of 2", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(end = 12.dp))
        }
        if (full) {
            Text("You have made ${count?.first} of ${count?.second} communities. That is the most for one account for now.", fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i <= step) Pill else Card2)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ConfirmEmailBanner()
            if (step == 0) {
                Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bmp = remember(picture) { picture?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }
                    val wide = bmp != null && bmp.width > bmp.height * WIDE
                    Box(
                        Modifier.width(if (wide) 160.dp else 84.dp).aspectRatio(if (wide) 8f / 5f else 4f / 5f).clip(RoundedCornerShape(14.dp)).background(Card2)
                            .pressable(label = if (bmp == null) "Add a photo" else "Change the photo") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp != null) Image(bmp.asImageBitmap(), "The community's photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(painterResource(R.drawable.nk_plus), null, tint = Muted)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        QuietButton(if (bmp == null) "Add photo" else "Change") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        Text("Any shape. You can add it later.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                Overline("Name")
                KitField(name, { name = it.take(80); error = null }, "Name", labelled = true)
                Overline("Kind")
                Choices(COMMUNITY_KINDS.map { it.second }, COMMUNITY_KINDS.indexOfFirst { it.first == kind }) { kind = COMMUNITY_KINDS[it].first; error = null }
                Overline("About")
                KitField(about, { about = it.take(500) }, "About", minLines = 2, labelled = true)
            } else {
                Overline("Your role")
                Choices(ROLES, ROLES.indexOf(role)) { role = ROLES[it]; error = null }
                Overline("Official link")
                KitField(link, { link = it.take(200); error = null }, "Official link", labelled = true)
                Text("A website or an email. Only needed for the verified mark.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
                Overline("Readers can")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KitChip("Read", true) {} // always
                    KitChip("Ask", ask) { ask = !ask }
                    KitChip("Download", download) { download = !download }
                }
                Spacer(Modifier.height(14.dp))
                Promise(promise) { promise = it; error = null }
            }
        }
        Status(error, true)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step == 1) QuietButton("Back", enabled = !busy) { step = 0; error = null }
            PillButton(if (step == 0) "Next" else "Create", modifier = Modifier.weight(1f), visual = 48.dp, busy = busy, enabled = !busy && Dore.verified.value) { if (step == 0) next() else create() }
        }
    }
}

/** Chips that wrap onto more lines, one chosen (-1: none yet). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> KitChip(l, i == selected) { onSelect(i) } }
    }
}

/** Asked once for each community, not for each post. */
@Composable
internal fun Promise(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable { onChange(!on) }.semantics(mergeDescendants = true) { role = Role.Checkbox; stateDescription = if (on) "Ticked" else "Not ticked" }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("I'll post only documents I wrote or may share. People will rely on them.", fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.weight(1f))
        Checkbox(on, null, Modifier.padding(start = 12.dp), colors = CheckboxDefaults.colors(checkedColor = Pill, checkmarkColor = OnPill, uncheckedColor = Muted))
    }
}
