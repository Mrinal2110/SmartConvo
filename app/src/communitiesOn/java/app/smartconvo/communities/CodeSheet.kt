package app.smartconvo.communities

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.ui.Bg
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CircleButton
import app.smartconvo.ui.Danger
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Panel
import app.smartconvo.ui.PanelButton
import app.smartconvo.ui.PanelTitle
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.UndoNote
import app.smartconvo.ui.ds
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What was made in the box: a file that runs, or a note when only words were pasted. */
internal data class MadeCode(val name: String, val ending: String, val bytes: ByteArray)

/**
 * The one code box. Code is pasted into it, or a file, several files, a folder or a zip is added; all of it acts as one.
 * Preview runs it in the same box, as everybody will see it, and says in one sentence what can't work. The × goes back one
 * step: from the preview to what was put in, then to an empty box. Post is [onPost]; [onKeep] keeps it in My Space for
 * someone who can't post yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CodeSheet(onClose: () -> Unit, onKeep: ((MadeCode) -> Unit)?, onPost: (MadeCode) -> Unit, canPost: Boolean = true, title: String = "Add code") {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var body by rememberSaveable { mutableStateOf("") }
    var added by remember { mutableStateOf<List<Loose>>(emptyList()) }
    var made by remember { mutableStateOf<MadeCode?>(null) }
    var why by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var brought by remember { mutableStateOf(Supplies.NONE) }
    val refused = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(made) { made?.let { name = it.name.take(60) } }

    fun changed() { made = null; why = null; problem = null; brought = Supplies.NONE; refused.clear() }
    fun preview() {
        focus.clearFocus(); changed()
        if (body.isBlank() && added.isEmpty()) { UndoNote.show("Paste your code or add it first"); return }
        scope.work({ busy = it }, { why = it }) {
            when (val b = withContext(Dispatchers.Default) { if (added.isEmpty()) CodeBox.pasted(body) else CodeBox.of(added) }) {
                is Boxed.Runs -> made = MadeCode(b.name, b.ending, b.bytes)
                is Boxed.Words -> made = MadeCode(b.text.lineSequence().first().take(40).ifBlank { "Note" }, "txt", b.text.toByteArray())
                is Boxed.Cannot -> why = b.why
            }
        }
    }
    fun take(read: suspend () -> List<Loose>) = scope.work({ busy = it }, { why = it }) {
        changed()
        added = read()
        body = ""
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) take { looseFrom(context, uris) } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) take { looseIn(context, uri) } }

    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
            Row(Modifier.height(app.smartconvo.ui.BAR_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                app.smartconvo.ui.BackButton(onClose)
                PanelTitle(title, Modifier.padding(start = app.smartconvo.ui.BAR_GAP))
            }
            val edge = RoundedCornerShape(20.dp)
            val shown = made
            Box(Modifier.fillMaxWidth().padding(top = 4.dp).weight(1f).clip(edge).background(if (shown == null) Bg else Card2).border(1.dp, Line, edge)) {
                when {
                    shown != null -> CodePreview(shown, onProblem = { problem = it }, onBrought = { brought = it }, onRefused = { if (it !in refused) refused += it })
                    busy -> Text("Reading your code", Modifier.align(Alignment.Center), fontSize = 15.ds, color = Muted)
                    added.isNotEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 68.dp, top = 16.dp, bottom = 16.dp)) {
                        added.take(12).forEach { Text(it.path, fontSize = 15.ds, lineHeight = 25.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (added.size > 12) Text("and ${added.size - 12} more", fontSize = 15.ds, lineHeight = 25.ds, color = Muted)
                    }
                    else -> BasicTextField(
                        body, { body = it; changed() }, Modifier.fillMaxSize().semantics { contentDescription = "Your code" },
                        textStyle = TextStyle(color = TextHi, fontSize = 13.5.ds, lineHeight = 21.ds, fontFamily = FontFamily.Monospace), cursorBrush = SolidColor(TextHi),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                        decorationBox = { field -> Box(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 70.dp)) {
                            if (body.isEmpty()) Text("Paste your code here, or add your files or folder", fontSize = 13.5.ds, lineHeight = 21.ds, fontFamily = FontFamily.Monospace, color = Muted)
                            field()
                        } },
                    )
                }
                if (shown != null || added.isNotEmpty() && !busy) CircleButton(R.drawable.nk_close, "Take it out", Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    if (shown == null) added = emptyList()
                    changed()
                }
                if (shown == null && !busy && added.isEmpty()) Box(Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
                    CircleButton(R.drawable.nk_plus, "Choose from this phone") { focus.clearFocus(); menu = true }
                    // Android has one screen for choosing files and another for choosing a folder.
                    DropdownMenu(menu, { menu = false }, containerColor = Card, shape = RoundedCornerShape(18.dp)) {
                        @Composable fun row(text: String, icon: Int, go: () -> Unit) = DropdownMenuItem(
                            { Text(text, fontSize = 15.ds, fontWeight = FontWeight.Medium, color = TextHi) }, { menu = false; go() }, leadingIcon = { Icon(painterResource(icon), null, Modifier.size(20.dp), tint = TextHi) })
                        row("Files", R.drawable.nk_file) { files.launch(arrayOf("*/*")) }
                        row("Folder", R.drawable.nk_folder) { folder.launch(null) }
                    }
                }
            }
            if (shown != null) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    name, { name = it.take(60) }, Modifier.weight(1f).semantics { contentDescription = "Name" }, singleLine = true,
                    textStyle = TextStyle(color = TextHi, fontSize = 17.ds, fontWeight = FontWeight.SemiBold, fontFamily = app.smartconvo.ui.Sans), cursorBrush = SolidColor(TextHi),
                    decorationBox = { field -> Box { if (name.isEmpty()) Text("Name", fontSize = 17.ds, color = Muted); field() } },
                )
                Text(if (added.size > 1) "${added.size} files, one piece" else if (shown.ending == "txt") "Text" else "Running", fontSize = 13.ds, color = Muted, modifier = Modifier.padding(start = 12.dp))
            }
            @Composable fun say(text: String, bad: Boolean) =
                Text(text, fontSize = 13.ds, lineHeight = 18.ds, color = if (bad) Danger else Muted, modifier = Modifier.padding(top = if (shown == null) 10.dp else 0.dp).semantics { liveRegion = LiveRegionMode.Polite })
            why?.let { say(it, true) }
            if (shown != null) {
                val gap = wontWork(brought, refused)
                if (gap != null) say(gap, false) else problem?.let { say("The code has a problem: ${it.take(160)}", true) }
            }
            if (shown == null) PanelButton("Preview", main = true, Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 52.dp), enabled = !busy && (body.isNotBlank() || added.isNotEmpty())) { preview() }
            else PanelButton(if (canPost || onKeep == null) "Post" else "Keep in My Space", main = true, Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 52.dp)) {
                val named = shown.copy(name = name.trim())
                if (named.name.isEmpty()) UndoNote.show("Give it a name first") else if (canPost || onKeep == null) onPost(named) else onKeep(named)
            }
        }
    }
}

/** One sentence on what the maker's code asks for and won't get in dore, or null. */
internal fun wontWork(s: Supplies, refused: List<String> = emptyList()): String? {
    fun site(a: String) = if (a.startsWith("/")) null else a.substringAfter("://").substringBefore('/').substringBefore('?').removePrefix("www.")
    val live = s.live.ifEmpty { refused.filter { r -> s.missing.none { it == r } } }
    if (live.isNotEmpty()) {
        val from = live.mapNotNull(::site).distinct()
        return if (from.isEmpty()) "This code asks its own server for something each time it runs. dore's box has no internet, so that part won't work."
        else "This code asks ${from.take(2).joinToString(" and ")} for something each time it runs. dore's box has no internet, so that part won't work."
    }
    if (s.missing.isEmpty()) return null
    val names = s.missing.map { a -> a.substringBefore('?').trimEnd('/').substringAfterLast('/').ifEmpty { site(a).orEmpty() }.take(40) }.distinct()
    return "dore couldn't get ${names.take(2).joinToString(" and ")}" + (if (names.size > 2) " and ${names.size - 2} more" else "") + ", so that part won't show."
}

/** The files a person picked. A zip is opened. */
private suspend fun looseFrom(context: Context, uris: List<Uri>): List<Loose> = withContext(Dispatchers.IO) {
    val out = ArrayList<Loose>()
    var room = OwnFiles.MOST_BYTES
    for (uri in uris.take(OwnFiles.MOST_FILES)) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
        val b = bytesAt(context, uri, room)
        if (name.endsWith(".zip", true)) { out += CodeBox.unzip(b) ?: throw ApiError(0, "This zip couldn't be opened, or it holds more than 18 MB."); continue }
        room -= b.size
        out += Loose(name, b)
    }
    out
}

/** Everything in a folder and the folders in it, but not what tools leave behind. */
private suspend fun looseIn(context: Context, tree: Uri): List<Loose> = withContext(Dispatchers.IO) {
    val out = ArrayList<Loose>()
    var room = OwnFiles.MOST_BYTES
    fun walk(id: String, at: String, deep: Int) {
        val kids = ArrayList<Triple<String, String, Boolean>>()
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null,
        )?.use { c -> while (c.moveToNext()) kids += Triple(c.getString(0), c.getString(1).orEmpty(), c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) }
        for ((kid, name, isFolder) in kids) {
            val path = at + name
            if (CodeBox.skipped(path)) continue
            if (isFolder) { if (deep < 8) walk(kid, "$path/", deep + 1); continue }
            if (out.size >= OwnFiles.MOST_FILES) throw ApiError(0, "A folder can hold up to ${OwnFiles.MOST_FILES} files.")
            val b = bytesAt(context, DocumentsContract.buildDocumentUriUsingTree(tree, kid), room)
            room -= b.size
            out += Loose(path, b)
        }
    }
    walk(DocumentsContract.getTreeDocumentId(tree), "", 0)
    out.ifEmpty { throw ApiError(0, "This folder is empty.") }
}

private fun bytesAt(context: Context, uri: Uri, room: Int): ByteArray =
    (runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() ?: throw ApiError(0, "A file couldn't be opened.")).use { it.upTo(room) } ?: throw ApiError(0, CodeBox.BIG)
