package com.folenzo.app.communities

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.ds
import com.folenzo.app.R
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.KitIconButton
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.RowAction
import com.folenzo.app.ui.RowMenu
import com.folenzo.app.ui.SpaceEdit
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.hoursLeft
import com.folenzo.app.ui.standing
import kotlinx.coroutines.withTimeoutOrNull

/** "Web page", "Python", "Picture": what a file kept as it is, is. */
internal fun kindWords(ending: String, size: Long): String = when {
    ending == "py" -> "Python"
    ending == "html" || ending == "htm" || ending == "js" -> "Web page"
    isPicture(ending) -> "Picture"
    else -> homeSize(size)
}

internal val SpaceFile.ending get() = endingOf(mime).let { if (it == "bin") name.substringAfterLast('.', "").lowercase().take(5) else it }

/**
 * A My Space file as a page of its own, on the whole screen: a web page or code to use, a picture to look at. [arg] is one of
 * the person's own files, or "post|file" for one they bookmarked.
 */
@Composable
internal fun SpaceFilePage(host: CommunitiesHost, arg: String) {
    LaunchedEffect(arg) { com.folenzo.app.ui.SpaceApps.opened(arg) }
    if ('|' in arg) { BookmarkedPage(host, arg); return }
    val f = SpaceFiles.find(arg)
    // Deleted here, or this account's list isn't there.
    if (f == null) { LaunchedEffect(arg) { host.back() }; return }
    val posted = f.id in Posted.of
    FilePage("${f.id}${f.changed}", f.id, titleOf(f.name), f.ending, if (posted) "Posted" else "Private", host.back, supplies = { Suppliers.gather(host.vm.getApplication(), it) }, bytes = { SpaceFiles.read(f.id) ?: throw ApiError(0, OpenedFile.CANT) }) { open, close ->
        RowMenu(open, close, titleOf(f.name), "${f.ending.uppercase()}, ${kindWords(f.ending, f.size).lowercase()}", standing(posted), listOfNotNull(
            if (CommunitiesEntry.canEdit(f)) RowAction(R.drawable.nk_rename, "Edit code") { SpaceEdit.start(host.vm, f.id) } else null,
            if (!posted && CommunitiesEntry.canPost) RowAction(R.drawable.nk_up, "Post") { host.open("publish", "|space=${f.id}") } else null,
        ), onHeldDelete = { CommunitiesEntry.deleteSpaceFile(f.id) })
    }
}

@Composable
private fun BookmarkedPage(host: CommunitiesHost, arg: String) {
    val pid = arg.substringBefore('|')
    val at = arg.substringAfter('|').toIntOrNull() ?: 0
    val row = remember(arg) { Saves.rows.firstOrNull { it.id == arg } }
    val kept = SpaceFiles.forFile(pid, at)
    val ending = kept?.ending ?: row?.type?.lowercase().orEmpty()
    // A document opens to be read, with its comments. Anything else is shown as it is.
    if (kept == null && !runsCode(ending) && !isPicture(ending)) { ReadPage(host, arg); return }
    val name = row?.name ?: kept?.name.orEmpty()
    val from = row?.let { CommunitiesEntry.fromOf(it) }.orEmpty()
    val context = LocalContext.current
    var reporting by remember { mutableStateOf(false) }
    // Its maker removed it while this page was open, or before.
    val now = Saves.rows.firstOrNull { it.id == arg } ?: row
    var code by remember { mutableStateOf<ByteArray?>(null) }
    var reading by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = reading) { reading = false }
    if (reporting) ReportSheet("publication", pid, from.ifEmpty { null }, { PostActs.keepReported(context, pid) }, onAway = host.back) { reporting = false }
    val line = now?.until?.let { listOf(if (now.newId != null) "Changed by its maker" else "Deleted by its maker", hoursLeft(it - System.currentTimeMillis())) } ?: listOf("Bookmarked", from)
    FilePage(arg, arg, name, ending, line.filter { it.isNotBlank() }.joinToString(" · "), host.back,
        onAttempt = { Alarm.ring(pid, at, it) },
        supplies = { page -> FileBytes.supplies(host.vm.getApplication(), pid, at, page) },
        over = { if (reading) CodeText(ending, code?.decodeToString()?.removePrefix("\uFEFF")) },
        bytes = {
            (kept?.let { SpaceFiles.read(it.id) } ?: if (row?.until != null) lastDay(arg) ?: throw ApiError(404, GONE) else {
                try {
                    val p = Seen.publications[pid] ?: Seen.keep(Api.publication(pid))
                    FileBytes.of(host, p, filesOf(p).firstOrNull { it.index == at && !it.gone } ?: throw ApiError(404, GONE)).also { runCatching { Api.view(pid, at, used = runsCode(ending)) } }
                } catch (e: ApiError) { if (e.code != 404 && e.code != 410) throw e; lastDay(arg) ?: throw e
                } catch (e: java.io.IOException) { AppData.code(arg) ?: throw e }
            }).also { code = it }
        },
    ) { open, close ->
        RowMenu(open, close, name, "${ending.uppercase()}, ${kindWords(ending, kept?.size ?: 0).lowercase()}", if (from.isEmpty()) null else "Bookmarked from $from", listOfNotNull(
            if (CommunitiesEntry.canDownload(arg)) RowAction(R.drawable.nk_download, "Download") { CommunitiesEntry.download(host.vm, arg) } else null,
            if (runsCode(ending) && code != null) RowAction(R.drawable.nk_code, if (reading) "Hide code" else "Show code") { reading = !reading } else null,
            now?.newId?.let { new -> RowAction(R.drawable.nk_file, "Open the new one") { host.back(); host.open("publication", new) } },
            RowAction(R.drawable.nk_flag, "Report") { reporting = true },
            RowAction(R.drawable.nk_save_on, "Remove bookmark") { host.back(); CommunitiesEntry.unsave(arg) },
        ))
    }
}

/**
 * An app the cloud no longer has. Its maker removed it: the copy on this phone runs until its day is over. The list is asked
 * for first, so one that folenzo took down doesn't open. Null when it is gone.
 */
internal suspend fun lastDay(id: String): ByteArray? {
    withTimeoutOrNull(ASK_FOR) { Saves.refresh().join() }
    val until = Saves.rows.firstOrNull { it.id == id }?.until ?: return null
    if (until <= System.currentTimeMillis()) return null
    return AppData.code(id) ?: throw ApiError(0, "Its maker deleted it, and this phone has no copy.")
}
private const val ASK_FOR = 4_000L

@Composable
private fun FilePage(
    key: String, memory: String, name: String, ending: String, line: String, back: () -> Unit, onAttempt: (String) -> Unit = {}, supplies: suspend (ByteArray) -> Supplies, bytes: suspend () -> ByteArray, over: @Composable () -> Unit = {},
    menu: @Composable (open: Boolean, onClose: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(0)
    val file = remember(key) { OpenedFile(key, ending, memory, onAttempt) }
    var options by remember { mutableStateOf(false) }
    LaunchedEffect(file) { file.open(context, measurer, density, supplies, bytes) }
    DisposableEffect(file) { onDispose { file.close() } }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            KitIconButton(R.drawable.nk_back, "Back", size = 20, onClick = back)
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 15.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (line.startsWith("Bookmarked")) Icon(painterResource(R.drawable.nk_save_on), null, Modifier.padding(end = 4.dp).size(12.dp), tint = Muted)
                    Text(line, fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box { KitIconButton(R.drawable.nk_more, "Options for $name", size = 20) { options = true }; menu(options) { options = false } }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { FileStage(file, 1f, maxWidth, maxHeight, name, Modifier.fillMaxSize()); over() }
        if (file.pageCount > 1) Text("${file.pager.currentPage + 1} of ${file.pageCount}", fontSize = 12.ds, color = Muted, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp))
    }
}

/** The code box's preview: what was made, running in the same sealed box as any opened file. */
@Composable
internal fun CodePreview(made: MadeCode, onProblem: (String) -> Unit, onBrought: (Supplies) -> Unit, onRefused: (String) -> Unit) {
    val file = remember(made) { OpenedFile("preview", made.ending).also { it.onCodeError = onProblem; it.onRefused = onRefused } }
    PreviewStage(file, made.bytes, onBrought)
}

/** What pasted text or code makes, before it is kept. Code runs in the same sealed box as any opened file. */
@Composable
internal fun PastePreview(ending: String, body: String, onProblem: (String) -> Unit) {
    val file = remember(ending, body) { OpenedFile("preview", ending).also { it.onCodeError = onProblem } }
    PreviewStage(file, remember(file) { body.toByteArray() })
}

@Composable
private fun PreviewStage(file: OpenedFile, bytes: ByteArray, onBrought: (Supplies) -> Unit = {}) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(0)
    LaunchedEffect(file) { file.open(context, measurer, density, { p -> Suppliers.gather(context, p).also(onBrought) }) { bytes } }
    DisposableEffect(file) { onDispose { file.close() } }
    BoxWithConstraints(Modifier.fillMaxSize()) { FileStage(file, if (file.live) 1f else 0f, maxWidth, maxHeight, if (file.live) "Your code" else "Your text", Modifier.fillMaxSize().padding(vertical = if (file.live) 0.dp else 4.dp)) }
}
