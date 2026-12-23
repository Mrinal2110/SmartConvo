package app.smartconvo.communities

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.PostHashtags
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi

/**
 * New post (design of 22 Dec): a description, its files, the hashtags people find it by, and which community when there is more than one. The
 * titles come from the files' names, and what readers may do comes from the community. [arg] is the community id,
 * optionally followed by "|doc=<id>" to share a file from My Space or "|draft=<id>" to finish an upload that stopped.
 * Notices, text updates and My Space files whose original isn't kept still use the older [PublishPage].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewPostPage(host: CommunitiesHost, arg: String) {
    val parts = arg.split('|')
    val fromDoc = parts.firstOrNull { it.startsWith("doc=") }?.removePrefix("doc=")
    val fromDraft = parts.firstOrNull { it.startsWith("draft=") }?.removePrefix("draft=")?.let { Seen.publications[it] }
    var older by remember { mutableStateOf("notice" in parts || fromDraft?.kind == "text") }
    if (older) { PublishPage(host, arg); return }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf<List<Community>>(emptyList()) }
    var cid by rememberSaveable { mutableStateOf(fromDraft?.communityId ?: parts.first()) }
    var description by rememberSaveable { mutableStateOf(fromDraft?.description.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var files by remember { mutableStateOf<List<Picked>>(emptyList()) }
    var promise by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<PublishProgress?>(null) }
    var done by remember { mutableStateOf<Publication?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val current = mine.firstOrNull { it.id == cid }

    LaunchedEffect(Unit) {
        try {
            mine = Api.following().second
            if (mine.none { it.id == cid }) cid = mine.firstOrNull()?.id.orEmpty()
            if (mine.isEmpty()) { host.back(); host.open("create", "") }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { error = "Can't reach dore right now. Check your connection." }
    }
    LaunchedEffect(fromDoc) {
        val d = fromDoc?.let { host.vm.document(it) } ?: return@LaunchedEffect
        pickedFromSpace(host.vm, d)?.let { files = listOf(it) } ?: run { older = true }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val room = Api.MAX_FILES - files.size
        error = if (uris.size > room) "A post holds up to ${Api.MAX_FILES} files." else null
        scope.work({ reading = it }, { error = it }) {
            for (uri in uris.take(room)) try { files = files + pickedFrom(context, uri) } catch (e: ApiError) { error = e.message }
        }
    }

    fun post() {
        val c = current ?: return
        error = when {
            files.isEmpty() -> "Add a file first"
            tags.isEmpty() -> "Tap at least one hashtag"
            !c.promised && !promise -> "Tick the promise first"
            else -> null
        }
        if (error != null || sending) return
        sending = true
        scope.work({ if (!it) { sending = false; progress = null } }, { error = it }) {
            if (!c.promised) runCatching { Api.promise(c.id) }.onSuccess { p -> mine = mine.map { if (it.id == p.id) it.copy(promised = true) else it } }
            val main = files.first()
            val p = Api.publishFiles(
                c.id, titleOf(main.name), files.map { PickedFile(titleOf(it.name), it.mime, it.bytes) },
                PublishOptions(description = description.trim(), pages = main.pages, contents = main.contents, allowSaving = null, hashtags = tags),
            ) { progress = it }
            Seen.keep(p)
            fromDraft?.let { d -> runCatching { Api.withdraw(d.id) }; Seen.publications.remove(d.id) }
            CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
            done = p
        }
    }
    BackHandler(sending) { leaving = true }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop(if (done != null) "Posted" else "New post", { if (sending) leaving = true else host.back() }, subtitle = current?.name.takeIf { mine.size == 1 })
        val out = done
        if (out != null) { Posted(out, current?.name.orEmpty(), Modifier.weight(1f)); Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuietButton("Done") { host.back() }
            PillButton("View post", modifier = Modifier.weight(1f), visual = 48.dp) { host.back(); host.open("publication", out.id) }
        }; return@Column }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ConfirmEmailBanner()
            if (fromDraft != null) Text("Choose the files again to finish this post.", fontSize = 15.sp, color = Muted)
            if (mine.size > 1) {
                Overline("Post to")
                Choices(mine.map { it.name }, mine.indexOfFirst { it.id == cid }) { if (!sending) cid = mine[it].id }
            }
            Overline("Description")
            KitField(description, { description = it.take(600) }, "Description", minLines = 3, enabled = !sending, labelled = true)
            Overline("Files")
            files.forEachIndexed { i, f ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 44.dp, height = 28.dp).clip(RoundedCornerShape(7.dp)).background(Card2), contentAlignment = Alignment.Center) {
                        Text(extOf("file", f.mime), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(titleOf(f.name), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
                        Text(listOfNotNull(f.pages?.let { if (it == 1) "1 page" else "$it pages" }, sizeLabel(f.bytes.size.toLong())).joinToString(" · "), fontSize = 13.sp, color = Muted)
                    }
                    if (!sending) {
                        if (i > 0) KitIconButton(R.drawable.nk_up, "Move ${f.name} up", size = 18) { files = files.toMutableList().apply { add(i - 1, removeAt(i)) } }
                        KitIconButton(R.drawable.nk_close, "Take out ${f.name}", size = 18) { files = files.filterIndexed { j, _ -> j != i } }
                    }
                }
            }
            if (!sending && files.size < Api.MAX_FILES) QuietButton(if (reading) "Reading the file" else "Add file", icon = R.drawable.nk_file, enabled = !reading) { picker.launch(PUBLISH_MIMES) }
            if (files.isNotEmpty() && !sending) {
                val suggested = remember(description, files) { suggestTags("", description, files) }
                PostHashtags(suggested, tags) { tags = it; error = null }
            }
            if (current != null && !current.promised) { Spacer(Modifier.height(14.dp)); Promise(promise) { promise = it; error = null } }
            progress?.let { Sending(it) }
        }
        Status(error, true)
        PillButton("Post", modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), visual = 48.dp, busy = sending,
            enabled = !sending && !reading && current != null && Dore.verified.value) { post() }
    }
    if (leaving && sending) AlertDialog(
        onDismissRequest = { leaving = false }, containerColor = Card,
        title = { Text("Stop uploading?") }, text = { Text("The files that were sent are removed.", color = Muted) },
        confirmButton = { TextButton(onClick = { host.back() }) { Text("Stop", color = Danger) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Keep going", color = TextHi) } },
    )
}

/** "term_2-timetable.pdf" is shown as "term 2-timetable", as the cloud does it. */
internal fun titleOf(name: String): String = name.substringBeforeLast('.').ifBlank { name }.replace('_', ' ').trim().take(140).let { if (it.length < 2) "File $it".trim() else it }

/** How much has really left the phone; then the cloud reads the files and no number is known. */
@Composable
private fun Sending(p: PublishProgress) {
    val up = p.stage == PublishStage.UPLOADING
    val percent = (p.sent * 100).toInt()
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Text(
            if (!up) "Reading the ${if (p.files == 1) "file" else "files"}" else if (p.files == 1) "Uploading, $percent%" else "Uploading file ${p.file} of ${p.files}, $percent%",
            fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        )
        val bar = Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(CircleShape)
        if (up) LinearProgressIndicator({ p.sent }, bar, color = Pill, trackColor = Card2, drawStopIndicator = {}) else LinearProgressIndicator(bar, color = Pill, trackColor = Card2)
    }
}

/** The post is up: its hashtags come in one by one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Posted(p: Publication, community: String, modifier: Modifier) {
    val still = app.smartconvo.ui.LocalReduceMotion.current
    var shown by remember { mutableIntStateOf(if (still) p.hashtags.size else 0) }
    LaunchedEffect(p.id) { while (shown < p.hashtags.size) { kotlinx.coroutines.delay(160); shown++ } }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(p.description.ifBlank { p.title }, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 27.sp, modifier = Modifier.padding(top = 12.dp))
        Text("In ${p.communityName.ifBlank { community }}", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        if (p.hashtags.isNotEmpty()) {
            Overline("Hashtags")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                p.hashtags.take(shown).forEach { Text(Keywords.tag(it), fontSize = 15.sp) }
            }
        }
    }
}
