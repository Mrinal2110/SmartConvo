package app.smartconvo.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Words an adult reads in a minute, for the reading time in a file's details. */
internal const val WORDS_A_MINUTE = 200

/**
 * Copies of files being brought to this phone. They run here and not in the sheet that started them, so closing the
 * sheet doesn't stop one half-way. Keys are "post|file".
 */
internal object Downloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val running = mutableStateMapOf<String, Boolean>()
    val problems = mutableStateMapOf<String, String>()

    fun start(vm: AppViewModel, p: Publication, f: PostFile) {
        val key = "${p.id}|${f.index}"
        if (key in running) return
        running[key] = true
        problems.remove(key)
        scope.launch {
            try {
                val done: (String?) -> Unit = { docId ->
                    running.remove(key)
                    if (docId == null) problems[key] = "This file couldn't be kept on this phone."
                    else Links.save(Link(p.id, docId, p.sha256, f.name, p.communityName, f.index))
                }
                if (p.kind == "text") vm.importText(p.title, Api.download(p).decodeToString(), done)
                else Api.downloadFile(p, f.index).let { vm.importBytes(nameWithExt(it.name, it.mime), it.bytes, done) }
            } catch (e: Exception) {
                running.remove(key)
                problems[key] = (e as? ApiError)?.message ?: "Can't reach DoRe right now. Check your connection and try again."
            }
        }
    }
}

/** What stands in place of a file's facts once the person who posted it deleted it. */
internal const val GONE = "No longer available"

/** For the community's admin: takes one file out of the post for everyone. It can't be undone, so it asks first. */
@Composable
private fun DeleteFile(p: Publication, f: PostFile) {
    var asking by remember(p.id, f.index) { mutableStateOf(false) }
    var busy by remember(p.id, f.index) { mutableStateOf(false) }
    var error by remember(p.id, f.index) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Box(Modifier.padding(top = 8.dp).height(48.dp).pressable(label = "Delete this file", enabled = !busy) { asking = true }, contentAlignment = Alignment.CenterStart) {
        Text(if (busy) "Deleting" else "Delete this file", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Danger)
    }
    error?.let { Text(it, fontSize = 13.sp, color = Danger) }
    if (asking) androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = false }, containerColor = app.smartconvo.ui.Card,
        title = { Text("Delete ${f.name}?") },
        text = { Text("The post and its comments stay. The file leaves everyone's My Space, and nobody can open or download it. Copies already on someone's phone stay there.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                asking = false; busy = true; error = null
                scope.launch {
                    try { Api.deleteFile(p.id, f.index) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { error = (e as? ApiError)?.message ?: "Can't reach dore right now. Try again." }
                    busy = false
                }
            }) { Text("Delete", color = Danger) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { asking = false }) { Text("Keep") } },
    )
}

/**
 * A post's files. Each has its own bookmark, and the one picked shows its details: how many people opened it, comments,
 * words, reading time and keywords, then Read, Save, and Download only when the owner allows it. [start] is picked first.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PostFiles(host: CommunitiesHost, p: Publication, modifier: Modifier = Modifier, start: Int = 0, onRead: (Int) -> Unit) {
    @Suppress("NAME_SHADOWING") val p = Seen.publications[p.id] ?: p // the newest known, so a file deleted here shows as gone at once
    val files = filesOf(p)
    var at by remember(p.id, start) { mutableIntStateOf(start) }
    val f = files.firstOrNull { it.index == at } ?: files.first()
    Column(modifier.fillMaxWidth()) {
        // Several files: one strip to swipe through, the picked one filled. Under it, the picked file's own card.
        if (files.size > 1) androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files.size, key = { files[it].index }) { i ->
                val x = files[i]
                val on = x.index == f.index
                Column(
                    Modifier.width(150.dp).heightIn(min = 72.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Pill else Card2)
                        .pressable(label = "Details of ${x.name}") { at = x.index }.semantics { selected = on }.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(extOf(p.kind, x.mime), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (on) OnPill.copy(alpha = 0.7f) else Muted)
                    Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp, color = if (on) OnPill else TextHi, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.smartconvo.ui.TypeSquare(extOf(p.kind, f.mime), 40.dp, 46.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(f.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp, color = TextHi)
                Text(if (f.gone) GONE else homeSize(f.size), fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        val admin = Seen.communities[p.communityId]?.isAdmin == true
        if (f.gone) {
            Text("The person who posted this file deleted it. The post and its comments stay.", fontSize = 14.sp, lineHeight = 20.sp, color = Muted, modifier = Modifier.padding(top = 14.dp))
            return@Column
        }
        val look = HomeCache.look ?: HomeLook()
        ThreeNumbers(listOfNotNull(
            f.pages?.let { Triple(number(it.toLong()), if (it == 1) "page" else "pages", null) },
            if (look.showOpened) Triple(number(f.views.toLong()), if (f.views == 1) "person opened it" else "people opened it", null) else null,
            Triple(number(f.comments.toLong()), if (f.comments == 1) "comment" else "comments", null),
        ), Modifier.padding(top = 16.dp))
        val small = listOfNotNull(
            f.words?.let { "Words" to number(it.toLong()) },
            f.words?.let { "To read" to "${((it + WORDS_A_MINUTE - 1) / WORDS_A_MINUTE).coerceAtLeast(1)} min" },
            f.tables?.let { "Tables" to if (it == 0) "None" else "$it" }, f.pictures?.let { "Pictures" to if (it == 0) "None" else "$it" },
            if (admin) "Saved by" to if (f.saves == 1) "1 person" else "${f.saves} people" else null, // only on your own files
        )
        small.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) -> Column(Modifier.weight(1f)) { Text(label, fontSize = 12.sp, color = Muted); Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi) } }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        if (look.showFileKeywords && f.keywords.isNotEmpty()) FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            f.keywords.take(5).forEach { Text(it, fontSize = 13.sp, color = TextHi, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Card2).padding(horizontal = 10.dp, vertical = 6.dp)) }
        }
        val key = "${p.id}|${f.index}"
        val running = key in Downloads.running
        val onPhone = Links.forFile(p.id, f.index)?.let { host.vm.document(it.docId) } != null
        val saved = Saves.has(p.id, f.index)
        if (running) LinearProgressIndicator(Modifier.padding(top = 12.dp).fillMaxWidth().height(3.dp).clip(CircleShape), color = Pill, trackColor = Card2)
        Downloads.problems[key]?.let { Text(it, fontSize = 13.sp, color = Danger, modifier = Modifier.padding(top = 8.dp)) }
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Read", primary = false, modifier = Modifier.weight(1f)) { onRead(f.index) }
            SheetButton(if (saved) "Saved" else "Save", primary = !saved, modifier = Modifier.weight(1f)) { Saves.toggle(p, f) }
            // Not there at all when the owner keeps the file online only.
            if (p.allowSaving) SheetButton(if (onPhone) "On phone" else if (running) "Getting it" else "Download", primary = false, modifier = Modifier.weight(1f)) {
                if (!onPhone) Downloads.start(host.vm, p, f)
            }
        }
        if (admin) DeleteFile(p, f)
    }
}

/** What a page that opens one file needs: the post, the file's text, and what went wrong. */
private class OpenFile(arg: String) {
    val pid = arg.substringBefore('|')
    val file = arg.split('|').getOrNull(1)?.toIntOrNull() ?: 0
    /** The passage a line of Activity is about: the reader opens there with its comments up. */
    val passage = arg.split('|').getOrNull(2)?.ifBlank { null }
    var post by mutableStateOf(Seen.publications[pid])
    var doc by mutableStateOf<Pair<DocumentRevision, AnswerEngine>?>(null)
    var error by mutableStateOf<String?>(null)
    var tries by mutableIntStateOf(0)

    val name get() = post?.let { p -> filesOf(p).firstOrNull { it.index == file }?.name ?: p.title }.orEmpty()

    suspend fun load() {
        error = null
        try {
            val p = Seen.keep(Api.publication(pid)).also { post = it }
            doc = openInMemory(p, file)
            runCatching { Api.view(pid, file) }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: ApiError) { error = if (e.code == 404) "This file isn't there any more." else e.message
        } catch (e: app.smartconvo.engine.extract.ImportException) { error = e.message ?: "This file couldn't be read."
        } catch (_: Exception) { error = "Can't reach DoRe right now. Check your connection." }
    }
}

@Composable
private fun rememberOpenFile(arg: String): OpenFile {
    val o = remember(arg) { OpenFile(arg) }
    LaunchedEffect(o, o.tries) { if (o.doc == null) o.load() }
    return o
}

@Composable
private fun Opening(o: OpenFile, back: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop(o.name, back)
        if (o.error == null) Spinner() else { Status(o.error, true); PillButton("Try again") { o.tries++ } }
    }
}

/** The reader for one file of a post, by "post|file". The file is read in memory and nothing is kept on the phone. */
@Composable
internal fun ReadPage(host: CommunitiesHost, arg: String) {
    val o = rememberOpenFile(arg)
    val p = o.post
    val doc = o.doc?.first
    if (p == null || doc == null) Opening(o, host.back) else Reader(p, o.file, doc, 0, host.back, o.passage)
}

/**
 * A bookmarked file opened from My Space, by "post|file": its chat, as for any My Space file, with Read at the top.
 * dore answers from the copy in memory. When the owner doesn't allow asking, it opens in the reader instead.
 */
@Composable
internal fun SavedFilePage(host: CommunitiesHost, arg: String) {
    val o = rememberOpenFile(arg)
    val p = o.post
    val open = o.doc
    var privately by remember { mutableStateOf<String?>(null) }
    if (p == null || open == null) { Opening(o, host.back); return }
    if (!p.allowAsk) { Reader(p, o.file, open.first, 0, host.back); return }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            KitTop(o.name, host.back, subtitle = p.communityName) { KitIconButton(R.drawable.nk_read, "Read") { host.open("read", arg) } }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
            AskInMemory(p, open.first, open.second) { privately = it }
        }
    }
    privately?.let { q -> AskPublisherDialog(Link(p.id, "", p.sha256, p.title, p.communityName), q) { privately = null } }
}
