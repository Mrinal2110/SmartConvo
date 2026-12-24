package app.smartconvo.communities

import app.smartconvo.ui.ds
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.KitChips
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitToggle
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Segmented
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val PUBLISH_MIMES = arrayOf(
    "application/pdf", "text/plain", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
)

/**
 * A file chosen to publish, read on the phone first so readers get its pages and contents. [text]: the start of its words,
 * for suggesting hashtags. [spaceId]: the My Space file it is; null when it came straight from the phone.
 */
internal class Picked(
    val name: String, val mime: String, val bytes: ByteArray, val pages: Int?, val contents: List<Pair<String, Int?>>, val text: String = "",
    val spaceId: String? = null,
) {
    val ending get() = endingOf(mime).let { if (it == "bin") name.substringAfterLast('.', "").lowercase().take(5).ifEmpty { "file" } else it }
}

private const val FILE_MAX = 25 * 1024 * 1024

/** What a document says, all of it unless it is very long, without the lines that repeat at the top and foot of its pages. */
private fun startOf(blocks: List<app.smartconvo.engine.Block>) = buildString {
    for (b in blocks) { if (length > 200_000) break; if (b.kind != app.smartconvo.engine.BlockKind.FURNITURE) append(b.text).append("\n") }
}

/** Hashtags that fit what is being posted. */
internal fun suggestTags(title: String, description: String, files: List<Picked>): List<String> = app.smartconvo.engine.library.Hashtags.pick(
    (listOf(title) + files.map { titleOf(it.name) }).joinToString(" . "), description, files.joinToString("\n") { it.text }, files.map { it.ending }, app.smartconvo.ui.Keywords::offered, app.smartconvo.ui.Keywords.added,
)

private fun headings(blocks: List<app.smartconvo.engine.Block>): List<Pair<String, Int?>> =
    blocks.filter { it.kind == app.smartconvo.engine.BlockKind.HEADING && (it.level ?: 1) <= 2 && it.text.length in 3..90 }
        .map { it.text.trim() to it.locator.page }.distinctBy { it.first }.take(60)

/** A file from the phone, read here first: one dore can't read is refused, with the reason, before it is uploaded. */
internal suspend fun pickedFrom(context: android.content.Context, uri: android.net.Uri): Picked {
    val cr = context.contentResolver
    val mime = cr.getType(uri) ?: "application/octet-stream"
    val name = cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "file"
    if (mime !in PUBLISH_MIMES) throw ApiError(0, "$name: choose a PDF, Word or text file.")
    val bytes = bytesOf(context, uri, name)
    val doc = withContext(Dispatchers.Default) {
        runCatching {
            app.smartconvo.engine.extract.Importer.extract(
                name, bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
            )
        }.getOrNull()
    }
    if (doc == null || doc.blocks.isEmpty()) throw ApiError(0, "dore couldn't read any text in $name.")
    return Picked(name, mime, bytes, doc.pageCount, headings(doc.blocks), startOf(doc.blocks))
}

/** At most [FILE_MAX] of it is ever read, so a huge file can't fill the phone's memory. */
private suspend fun bytesOf(context: android.content.Context, uri: android.net.Uri, name: String): ByteArray {
    val bytes = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val part = ByteArray(64 * 1024)
                while (out.size() <= FILE_MAX) { val n = input.read(part); if (n < 0) break; out.write(part, 0, n) }
                out.toByteArray()
            }
        }.getOrNull()
    } ?: throw ApiError(0, "$name couldn't be opened.")
    if (bytes.size > FILE_MAX) throw ApiError(0, "Files can be up to 25 MB")
    if (bytes.isEmpty()) throw ApiError(0, "$name is empty.")
    return bytes
}

/** Endings of things that install or run on a phone or computer. The cloud refuses them too, whatever they are called. */
private val PROGRAMS = setOf("apk", "apks", "xapk", "aab", "exe", "msi", "bat", "cmd", "com", "scr", "ps1", "vbs", "jar", "dex", "so", "dll", "elf", "sh", "app", "dmg", "deb", "rpm", "iso", "docm", "xlsm", "pptm")

/** The type of a file by its ending, as the cloud's own list (rules.MIME) has it. Phones often don't know code files. */
internal fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> "application/pdf"; "txt" -> "text/plain"; "md" -> "text/markdown"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "pptx" -> PPTX; "ppsx" -> PPSX
    "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"
    "html", "htm" -> "text/html"; "css" -> "text/css"; "js" -> "text/javascript"; "py" -> "text/x-python"; "json" -> "application/json"
    else -> "application/octet-stream"
}

/** Any file from the phone, for a post or for My Space. */
internal suspend fun anyFileFrom(context: android.content.Context, uri: android.net.Uri): Picked {
    val cr = context.contentResolver
    val given = withContext(Dispatchers.IO) {
        runCatching { cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
    } ?: "File"
    // A photo shared without an ending still says what it is.
    val type = mimeOf(given).let { m -> if (m == "application/octet-stream") cr.getType(uri)?.takeIf { endingOf(it) != "bin" } ?: m else m }
    if (given.substringAfterLast('.', "").lowercase() in PROGRAMS) throw ApiError(0, "Apps and programs can't be posted.")
    return looked(given, type, bytesOf(context, uri, given))
}

/** Reads what a document says, for its pages and hashtags. One that can't be read can still be posted. */
internal suspend fun looked(name: String, mime: String, bytes: ByteArray, spaceId: String? = null): Picked {
    if (runsCode(endingOf(mime))) return Picked(name, mime, bytes, null, emptyList(), withContext(Dispatchers.Default) { app.smartconvo.engine.library.Hashtags.saidInCode(bytes.decodeToString(), endingOf(mime)) }, spaceId)
    val doc = if (endingOf(mime) !in setOf("pdf", "docx", "pptx", "ppsx", "txt", "md")) null else withContext(Dispatchers.Default) {
        runCatching {
            app.smartconvo.engine.extract.Importer.extract(
                if (endingOf(mime) == "md") "$name.txt" else nameWithExt(titleOf(name), mime), bytes, app.smartconvo.engine.extract.PdfTextSource { b -> app.smartconvo.data.PdfBoxTextSource().read(b) },
            )
        }.getOrNull()
    }
    return Picked(name, mime, bytes, doc?.pageCount, headings(doc?.blocks.orEmpty()), startOf(doc?.blocks.orEmpty()), spaceId)
}

/** A My Space file as it was added, or null when the original isn't kept or can't be posted. */
internal suspend fun pickedFromSpace(vm: app.smartconvo.ui.AppViewModel, d: app.smartconvo.engine.DocumentRevision): Picked? {
    val mime = when (d.format) {
        app.smartconvo.engine.DocFormat.PDF -> "application/pdf"; app.smartconvo.engine.DocFormat.TXT -> "text/plain"
        app.smartconvo.engine.DocFormat.DOCX -> PUBLISH_MIMES[2]; else -> return null
    }
    val bytes = withContext(Dispatchers.IO) { runCatching { vm.originals.read(d.docId) }.getOrNull() }
    return if (bytes == null || bytes.size > FILE_MAX) null else Picked(d.name, mime, bytes, d.pageCount, headings(d.blocks), startOf(d.blocks), d.docId)
}

/**
 * Kit 10 (book, notes, form, other) and 16 (notice): New publication. Optional cover, category, title,
 * description, then a file or text. A notice posts as the community with no rights checkbox and can notify
 * followers and stay pinned. While it goes up: the slim moving bar, no percentage (Bru).
 * [arg] is the community id, optionally followed by "|notice", "|doc=<id>" to share a file from My Space, or
 * "|draft=<id>" to finish an upload that stopped half-way (the draft's details are filled in; its file is chosen
 * again, because a half-made draft never holds a complete file; the old draft is removed once this one is out).
 */
@Composable
internal fun PublishPage(host: CommunitiesHost, arg: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var communities by remember { mutableStateOf<List<Community>>(emptyList()) }
    var cid by remember { mutableStateOf(arg.substringBefore('|')) }
    val fromDoc = arg.split('|').firstOrNull { it.startsWith("doc=") }?.removePrefix("doc=")
    val fromDraft = arg.split('|').firstOrNull { it.startsWith("draft=") }?.removePrefix("draft=")?.let { Seen.publications[it] }
    var category by remember { mutableIntStateOf(if (arg.endsWith("|notice")) 2 else 0) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var mode by remember { mutableIntStateOf(if (arg.endsWith("|notice")) 1 else 0) }
    var text by remember { mutableStateOf("") }
    // A post holds 1 to Api.MAX_FILES files (Master, 20 Dec); the first is the main file (cover, contents, pages).
    var files by remember { mutableStateOf<List<Picked>>(emptyList()) }
    val file = files.firstOrNull()
    var cover by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var rights by remember { mutableStateOf(false) }
    var allowSaving by remember { mutableStateOf(true) }
    var discussions by remember { mutableStateOf(true) }
    var notify by remember { mutableStateOf(true) }
    var pin by remember { mutableStateOf(true) }
    var stage by remember { mutableStateOf<PublishStage?>(null) }
    var progress by remember { mutableStateOf<PublishProgress?>(null) }
    var reading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<Publication?>(null) }
    val notice = CATEGORIES[category].first == "notice"
    val pinUntil = remember { java.time.LocalDate.now().plusDays(14) }

    LaunchedEffect(fromDraft?.id) {
        val d = fromDraft ?: return@LaunchedEffect
        cid = d.communityId
        title = d.title
        description = d.description
        category = CATEGORIES.indexOfFirst { it.first == d.category }.coerceAtLeast(0)
        allowSaving = d.allowSaving
        discussions = d.allowDiscussions
        mode = if (d.kind == "text") 1 else 0
    }
    LaunchedEffect(fromDoc) {
        // Share to Community from a file's menu: the original file when it is kept, else the text dore read.
        val d = fromDoc?.let { host.vm.document(it) } ?: return@LaunchedEffect
        title = host.vm.titleOf(d.docId).take(140)
        val original = pickedFromSpace(host.vm, d)
        if (original != null) {
            files = listOf(original); mode = 0
        } else {
            text = d.blocks.joinToString("\n\n") { it.text }.take(20_000); mode = 1
        }
    }
    LaunchedEffect(Unit) {
        runCatching { Api.following().second }.onSuccess { owned ->
            communities = owned
            if (cid.isEmpty()) cid = owned.firstOrNull()?.id.orEmpty()
            if (owned.isEmpty()) { host.back(); host.open("create", "") }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val room = Api.MAX_FILES - files.size
        val take = uris.take(room)
        error = if (uris.size > room) "A post holds up to ${Api.MAX_FILES} files. The first ${take.size} you chose were added." else null
        reading = true
        scope.work({}, { error = it; reading = false }) {
            for (uri in take) {
                val f = try { pickedFrom(context, uri) } catch (e: ApiError) { error = e.message; continue }
                files = (files + f).take(Api.MAX_FILES)
                if (title.isBlank()) title = f.name.substringBeforeLast('.').replace('_', ' ').take(140)
            }
            reading = false
        }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        val small = bytes?.let { shrinkCover(it) }
        if (small == null) error = "That picture couldn't be used." else cover = small to "image/jpeg"
    }

    val current = communities.firstOrNull { it.id == cid }
    val hasContent = if (mode == 0) file != null else text.isNotBlank()
    // Set the moment Publish is tapped, before the upload reports progress, so a quick double tap can't upload twice.
    var sending by remember { mutableStateOf(false) }
    val ready = cid.isNotEmpty() && title.trim().length >= 2 && hasContent && (notice || rights) && stage == null && !sending && Dore.verified.value

    // The paper-plane drawer (round 1): one flight per screen; a failure stays in the drawer with the next step.
    var flying by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    fun upload() {
        val opts = PublishOptions(
                category = CATEGORIES[category].first, description = description.trim(), pages = file?.pages,
                contents = file?.contents.orEmpty(), allowSaving = allowSaving, allowDiscussions = discussions && !notice,
                notify = notify, pinUntil = if (notice && pin) pinUntil.toString() else null, cover = cover,
                hashtags = tags,
            )
            if (sending) return
            sending = true; error = null; failure = null; flying = true
            scope.work({ if (!it) { stage = null; progress = null; sending = false } }, { failure = it }) {
                val p = if (mode == 0 && files.isNotEmpty())
                    Api.publishFiles(cid, title.trim(), files.map { PickedFile(it.name, it.mime, it.bytes) }, opts) { progress = it; stage = it.stage }
                else Api.publishText(cid, title.trim(), text.trim(), opts) { stage = it }
                Seen.keep(p)
                // Finished from an unfinished upload: the old half-made draft goes.
                fromDraft?.let { d -> runCatching { Api.withdraw(d.id) }; Seen.publications.remove(d.id) }
                CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
                done = p
            }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            KitTop(if (notice) "New notice" else "Upload a file", host.back) {
                if (done == null) PillButton("Upload", enabled = ready, visual = 38.dp, busy = sending) { upload() }
            }
        }
        val published = done
        if (published != null) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(published, Modifier.width(150.dp).height(214.dp))
                Text("Uploaded to ${published.byline.ifEmpty { current?.name.orEmpty() }}", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.ds, modifier = Modifier.padding(top = 18.dp), textAlign = TextAlign.Center)
                Text(if (notify) "Followers see it under Community > Following and get a notification. Home shows it to people whose hashtags match."
                    else "Followers see it under Community > Following. Home shows it to people whose hashtags match.", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                if (published.hashtags.isNotEmpty()) Text(hashtagLine(published.hashtags), fontSize = 12.ds, color = GoldText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                Row(Modifier.padding(top = 18.dp)) {
                    QuietButton("Done") { host.back() }
                    Spacer(Modifier.width(10.dp))
                    PillButton("View it") { host.back(); host.open("publication", published.id) }
                }
            }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp)) {
            ConfirmEmailBanner()
            if (fromDraft != null) Text(
                "Finishing \u201c${fromDraft.title}\u201d, which didn't finish uploading. Its details are filled in. " +
                    if (fromDraft.kind == "text") "Paste the text again, then upload." else "Choose the file again, then upload.",
                fontSize = 12.ds, color = Muted, lineHeight = 17.ds, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            if (communities.size > 1) {
                Overline("Upload to")
                KitChips(communities.map { it.name }, communities.indexOfFirst { it.id == cid }.coerceAtLeast(0)) { cid = communities[it].id }
            }
            if (!notice) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val dash = GoldText
                Box(
                    Modifier.width(76.dp).height(100.dp).clip(RoundedCornerShape(12.dp)).background(Card)
                        .drawBehind {
                            drawRoundRect(dash.copy(alpha = 0.7f), cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                        }
                        .pressable(label = "Add a cover") { coverPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center,
                ) {
                    val c = cover
                    if (c != null) {
                        val bmp = remember(c) { android.graphics.BitmapFactory.decodeByteArray(c.first, 0, c.first.size)?.asImageBitmap() }
                        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(R.drawable.nk_plus), null, Modifier.size(18.dp), tint = GoldText)
                        Text("Add cover\n(optional)", fontSize = 12.ds, color = GoldText, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 14.ds)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    if (cover == null) "Optional cover. Skip it and dore makes one from the title and category." else "Tap the cover to change it.",
                    fontSize = 12.ds, color = Muted, lineHeight = 17.ds,
                )
            }
            Overline("Category")
            KitChips(CATEGORIES.map { it.second }, category) { category = it; if (CATEGORIES[it].first == "notice" && file == null) mode = 1 }
            Overline("Title")
            KitField(title, { title = it.take(140) }, if (notice) "Holiday notice" else "The title readers see")
            Overline("Description")
            KitField(description, { description = it.take(600) }, "One or two lines about it", minLines = 2)
            val suggested = remember(title, description, files) { suggestTags(title, description, files) }
            app.smartconvo.ui.PostHashtags(suggested, tags) { tags = it }
            Overline("Content")
            Segmented(listOf("Upload a file", "Write or paste text"), mode, { mode = it }, Modifier)
            Spacer(Modifier.height(10.dp))
            if (mode == 0) {
                files.forEachIndexed { i, f ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(Card).border(0.5.dp, Line, RoundedCornerShape(14.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Card2), contentAlignment = Alignment.Center) {
                            Text(f.name.substringAfterLast('.', "file").uppercase().take(4), fontSize = 12.ds, fontWeight = FontWeight.Bold, color = TextHi)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(if (i == 0 && files.size > 1) "main file" else null, f.pages?.let { "$it pages" }, sizeLabel(f.bytes.size.toLong()), "checked")
                                .joinToString(" · "), fontSize = 12.ds, color = Muted)
                        }
                        Text("Remove", color = GoldText, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.pressable(label = "Remove ${f.name}") { files = files.filterIndexed { j, _ -> j != i } }.padding(8.dp))
                    }
                }
                if (files.size < Api.MAX_FILES) QuietButton(
                    when { reading -> "Reading the file"; files.isEmpty() -> "Choose files (up to ${Api.MAX_FILES})"; else -> "Add another file (${files.size} of ${Api.MAX_FILES})" },
                    Modifier.fillMaxWidth(), icon = R.drawable.nk_file, enabled = !reading,
                ) { picker.launch(PUBLISH_MIMES) }
            } else KitField(text, { text = it.take(20_000) }, if (notice) "The school will stay closed on…" else "Write or paste the text", minLines = 5)
            Spacer(Modifier.height(12.dp))
            if (notice) {
                Text(
                    "Sending as ${current?.name ?: "your community"}. No rights checkbox for notices.",
                    fontSize = 12.ds, color = Muted, modifier = Modifier.padding(bottom = 6.dp),
                )
            } else Row(Modifier.fillMaxWidth().pressable { rights = !rights }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rights, { rights = it }, colors = CheckboxDefaults.colors(checkedColor = Pill, checkmarkColor = OnPill, uncheckedColor = Muted))
                Text(if (CATEGORIES[category].first == "book") "I wrote this book, or I have permission to share it" else "I made this, or I have permission to share it", fontSize = 14.ds)
            }
            KitToggle("Notify all followers now", notify) { notify = it }
            if (notice) KitToggle("Pin to the top until ${pinUntil.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))}", pin) { pin = it }
            KitToggle("Readers can save a copy offline", allowSaving) { allowSaving = it }
            if (!notice) KitToggle("Allow discussions on passages", discussions) { discussions = it }
            Status(error, true)
        }
    }
    val pg = progress
    val words = tags.ifEmpty { listOf(CATEGORIES[category].second) }
    app.smartconvo.ui.UploadDrawer(
        if (!flying) null else app.smartconvo.ui.Flight(
            title = if (mode == 0 && files.size > 1) "Uploading ${files.size} files" else title.trim(),
            step = if (stage == PublishStage.PREPARING) "dore is preparing it for readers" else "Uploading",
            file = pg?.file ?: 1, files = pg?.files ?: 1,
            progress = when { done != null -> 1f; pg == null -> 0f; pg.stage == PublishStage.PREPARING -> 0.9f; else -> (pg.file - 1f) / pg.files * 0.85f + 0.05f },
            words = words, failure = failure, finished = done != null, tags = done?.hashtags.orEmpty(),
            primary = "Try again" to { upload() },
            secondary = if (mode == 0) "Choose another file" to { failure = null; flying = false; files = emptyList(); picker.launch(PUBLISH_MIMES) }
                else "Close" to { failure = null; flying = false },
        ),
        Modifier.align(Alignment.TopCenter),
    ) { flying = false; failure = null }
    }
}

/** Covers go up as a JPEG of at most 900 px on the long side (the server takes 1.5 MB). */
private fun shrinkCover(bytes: ByteArray): ByteArray? {
    val src = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val k = 900f / maxOf(src.width, src.height)
    val bmp = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
    return java.io.ByteArrayOutputStream().use { out -> bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray() }
}

internal fun sizeLabel(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}
