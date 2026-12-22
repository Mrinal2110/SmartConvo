package app.smartconvo.communities

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Hairline
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitIconButton
import app.smartconvo.ui.KitTabs
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Overline
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.QuietButton
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Above this width to height, a community's photo goes across the top; otherwise the name sits to its right. */
private const val WIDE = 1.15f
private const val POSTER_PX = 1600

/** What a community's page last showed, so going back to it finds the same tab at the same place at once. */
private class PageData {
    var posts: List<Publication>? = null
    var drafts: List<Publication> = emptyList()
    var stats: CommunityStats? = null
    var doubts: List<Doubt>? = null
    var questions: List<CommunityQuestion>? = null
}

private val pages = object : LinkedHashMap<String, PageData>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, PageData>) = size > 12
}

/**
 * One community: its photo, name and numbers, follow, then three tabs. Files: its posts, pinned first. Doubts: what
 * readers asked about a file. Questions: what people ask about the community itself. The owner and admins answer both
 * here; everyone else sees "Waiting for an answer".
 */
@Composable
internal fun CommunityPage(host: CommunitiesHost, id: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val kept = remember(id) { pages.getOrPut(id) { PageData() } }
    var c by remember { mutableStateOf(Seen.communities[id]) }
    var pubs by remember { mutableStateOf(kept.posts) }
    var drafts by remember { mutableStateOf(kept.drafts) }
    var stats by remember { mutableStateOf(kept.stats) }
    var doubts by remember { mutableStateOf(kept.doubts) }
    var questions by remember { mutableStateOf(kept.questions) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf<Publication?>(null) }
    val list = rememberLazyListState()
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Everything is asked at once: one wait on a slow network, not several in a row. The numbers may fail on their own.
    fun load() = scope.work({ busy = it }, { error = it }) {
        coroutineScope {
            val posts = async { Api.publications(id) }
            launch { runCatching { Api.stats(id) }.onSuccess { stats = it; kept.stats = it } }
            c = Seen.keep(Api.community(id))
            posts.await().let { pubs = Seen.keepAll(it.first); drafts = Seen.keepAll(it.second); kept.posts = it.first; kept.drafts = it.second }
        }
    }
    LaunchedEffect(id) { load(); CommunitiesEntry.event(Event.COMMUNITY_OPEN) }
    LaunchedEffect(id, tab) {
        scope.work({}, { error = it }) {
            if (tab == 1) { doubts = Api.doubts(id); kept.doubts = doubts }
            if (tab == 2) { questions = Api.questions(id); kept.questions = questions }
        }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.work({ busy = it }, { error = it }) {
            val jpeg = uprightJpeg(context, uri) ?: throw ApiError(0, "That picture couldn't be used.")
            Api.putPoster(id, jpeg)
            c = Seen.keep(Api.community(id))
        }
    }

    val cur = c
    LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
        item(key = "top") {
            KitTop("", host.back) {
                if (cur != null) Box {
                    KitIconButton(R.drawable.nk_more, "More") { menu = true }
                    DropdownMenu(menu, { menu = false }, containerColor = Card) {
                        if (cur.isAdmin) {
                            DropdownMenuItem({ Text(if (cur.posterAt == null) "Add a photo" else "Change photo") }, {
                                menu = false; photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                            if (cur.posterAt != null) DropdownMenuItem({ Text("Remove photo", color = Danger) }, {
                                menu = false
                                scope.work({ busy = it }, { error = it }) { Api.dropPoster(id); c = Seen.keep(Api.community(id)) }
                            })
                            DropdownMenuItem({ Text("Post a notice") }, { menu = false; host.open("publish", cur.id + "|notice") })
                            DropdownMenuItem({ Text("Private questions") }, { menu = false; host.open("notes", cur.id) })
                        } else DropdownMenuItem({ Text("Report") }, { menu = false; reporting = true })
                    }
                }
            }
        }
        if (cur != null) item(key = "head") {
            Header(cur)
            if (cur.description.isNotEmpty()) Text(cur.description, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp))
            Numbers(stats ?: CommunityStats(cur.publications, cur.followers, -1, -1))
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    cur.isAdmin -> PillButton("Post files", androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.nk_plus), visual = 38.dp) { host.open("publish", cur.id) }
                    // Also when its posts come through the person who owns it: stopping here leaves that person followed.
                    cur.following || cur.throughPerson -> QuietButton("Following", icon = R.drawable.nk_check) {
                        scope.work({ busy = it }, { error = it }) { PushTokens.subscribe(Api.unfollow(cur.id), false); load() }
                    }
                    else -> PillButton("Follow") {
                        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        scope.work({ busy = it }, { error = it }) {
                            PushTokens.subscribe(Api.follow(cur.id), true); PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW); load()
                        }
                    }
                }
            }
            KitTabs(listOf("Files", "Doubts", "Questions"), tab, even = true) { tab = it; error = null }
        }
        if (error != null) item(key = "error") { Status(error, true) }
        if (busy && cur == null) item(key = "wait") { Spinner() }
        if (cur != null) when (tab) {
            0 -> {
                if (drafts.isNotEmpty()) {
                    item { Overline("Didn't finish uploading") }
                    items(drafts, key = { "d" + it.id }) { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Tap to finish it: the publish page opens with its details filled in.
                            Box(Modifier.weight(1f)) { PublicationRow(p, note = "Tap to finish") { host.open("publish", "${p.communityId}|draft=${p.id}") } }
                            TextButton(onClick = { withdrawing = p }) { Text("Discard", color = Danger) }
                        }
                    }
                }
                val posts = pubs
                if (posts == null) { if (busy) item { Spinner() } }
                else if (posts.isEmpty()) item { Status("No files yet.") }
                items(posts.orEmpty(), key = { "p" + it.id }) { p ->
                    val many = filesOf(p).size
                    PublicationRow(p, note = listOfNotNull(if (many > 1) "$many files" else categoryName(p.category), ago(p.publishedAt)).joinToString(" · ")) { host.open("publication", p.id) }
                }
            }
            1 -> {
                val rows = doubts
                if (rows == null) { if (error == null) item { Spinner() } }
                else if (rows.isEmpty()) item { Status("No doubts yet. Readers ask them beside a passage while reading a file.") }
                items(rows.orEmpty(), key = { "q" + it.id }) { d ->
                    Asked(d.name, d.createdAt, d.text, d.answer, canAnswer = cur.isAdmin && d.answer == null, about = d.fileName,
                        onAbout = { host.open("read", "${d.publicationId}|${fileOfPassage(d.passage)}") }) { text ->
                        Api.discuss(d.publicationId, d.passage, "", "", text, replyTo = d.id)
                        doubts = rows?.map { if (it.id == d.id) it.copy(answer = text) else it }; kept.doubts = doubts
                    }
                }
            }
            else -> {
                if (!cur.isAdmin) item(key = "ask") {
                    Composer("Ask ${cur.name}", "Ask") { text -> questions = listOf(Api.askCommunity(id, text)) + questions.orEmpty(); kept.questions = questions }
                }
                val rows = questions
                if (rows == null) { if (error == null) item { Spinner() } }
                else if (rows.isEmpty()) item { Status(if (cur.isAdmin) "No questions yet. They show up here when someone asks about ${cur.name}." else "No questions yet.") }
                items(rows.orEmpty(), key = { "c" + it.id }) { q ->
                    Asked(q.name, q.createdAt, q.text, q.answer, canAnswer = cur.isAdmin && q.answer == null,
                        onDelete = if (q.mine || cur.isAdmin) ({
                            scope.work({}, { error = it }) { Api.deleteQuestion(q.id); questions = questions?.filterNot { it.id == q.id }; kept.questions = questions }
                        }) else null) { text ->
                        val done = Api.answerQuestion(q.id, text)
                        questions = questions?.map { if (it.id == q.id) done else it }; kept.questions = questions
                    }
                }
            }
        }
    }
    withdrawing?.let { post ->
        AlertDialog(
            onDismissRequest = { withdrawing = null },
            title = { Text("Remove “${post.title}”?") },
            text = { Text("It leaves feeds and can't be opened again. Copies readers saved can remain.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { withdrawing = null; scope.work({ busy = it }, { error = it }) { Api.withdraw(post.id); load() } }) { Text("Remove", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { withdrawing = null }) { Text("Cancel", color = TextHi) } },
        )
    }
    if (reporting && cur != null) ReportDialog("community", cur.id) { reporting = false }
}

/** The file a passage id points into: "b4" is in the main file, "f2-b4" in the second extra one. */
internal fun fileOfPassage(passage: String): Int = Regex("^f([1-9])-").find(passage)?.groupValues?.get(1)?.toInt() ?: 0

/** The photo in one of two shapes: wide across the top (8:5), or tall at the left (4:5) with the name at its right. */
@Composable
private fun Header(c: Community) {
    val name = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, style = Type.title, modifier = Modifier.weight(1f, fill = false))
            Verified(c.verified)
        }
    }
    val at = c.posterAt
    when {
        at == null -> Row(verticalAlignment = Alignment.CenterVertically) { Monogram(c.name, 64); Spacer(Modifier.width(16.dp)); Box(Modifier.weight(1f)) { name() } }
        (c.posterRatio ?: 1f) > WIDE -> Column { Poster(c.id, at, Modifier.fillMaxWidth().aspectRatio(8f / 5f)); Spacer(Modifier.padding(top = 14.dp)); name() }
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            Poster(c.id, at, Modifier.width(128.dp).aspectRatio(4f / 5f)); Spacer(Modifier.width(16.dp)); Box(Modifier.weight(1f)) { name() }
        }
    }
}

@Composable
private fun Poster(cid: String, at: String, modifier: Modifier) {
    var picture by remember(cid, at) { mutableStateOf<ImageBitmap?>(null) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(18.dp)).background(Card2)) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        LaunchedEffect(cid, at, w, h) { picture = runCatching { Seen.poster(cid, at, w, h) }.getOrNull() }
        picture?.let { Image(it, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Files, followers, useful and doubts. A number the cloud didn't give (-1) is left out. */
@Composable
private fun Numbers(s: CommunityStats) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf("Files" to s.documents, "Followers" to s.followers, "Useful" to s.useful, "Doubts" to s.doubts).filter { it.second >= 0 }.forEach { (label, n) ->
            Column {
                Text("%,d".format(n), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextHi)
                Text(label, fontSize = 13.sp, color = Muted)
            }
        }
    }
}

/** A doubt or a question with its answer; whoever may answer gets a box under it. */
@Composable
private fun Asked(
    name: String, at: String?, text: String, answer: String?, canAnswer: Boolean, about: String? = null, onAbout: () -> Unit = {},
    onDelete: (() -> Unit)? = null, send: suspend (String) -> Unit,
) {
    var answering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        if (!about.isNullOrBlank()) Text(about, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.pressable(label = "Read $about", onClick = onAbout).padding(bottom = 4.dp))
        Text(text, fontSize = 16.sp, lineHeight = 23.sp, color = TextHi)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$name · ${ago(at)}", fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
            if (canAnswer && !answering) Text("Answer", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.pressable(label = "Answer") { answering = true }.padding(12.dp))
            if (onDelete != null) Text("Delete", fontSize = 14.sp, color = Muted, modifier = Modifier.pressable(label = "Delete", onClick = onDelete).padding(12.dp))
        }
        if (answer != null) Text(answer, fontSize = 15.sp, lineHeight = 22.sp, color = TextHi,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(Card2).padding(12.dp))
        else if (answering) Composer("Your answer", "Send") { send(it); answering = false }
        else if (!canAnswer) Text("Waiting for an answer", fontSize = 14.sp, color = Muted)
        Hairline(Modifier.padding(top = 14.dp))
    }
}

/** A box and its button. What was typed stays when sending fails. */
@Composable
private fun Composer(hint: String, action: String, send: suspend (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        KitField(text, { text = it.take(600) }, hint, minLines = 2)
        Status(error, true)
        Box(Modifier.padding(top = 8.dp)) {
            PillButton(action, enabled = !busy && text.trim().length >= 3, visual = 38.dp, busy = busy) {
                error = null
                scope.work({ busy = it }, { error = it }) { send(text.trim()); text = "" }
            }
        }
    }
}

/** The picked picture as the cloud wants it: turned the right way up, at most [POSTER_PX] on its long side, a JPEG. */
private suspend fun uprightJpeg(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE // it is read back to write the JPEG
            val k = POSTER_PX.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        } else oldPhonePicture(context, uri)
        bmp?.let { b -> java.io.ByteArrayOutputStream().use { out -> b.compress(Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray() } }
    }.getOrNull()
}

/** Android 8 has no ImageDecoder, so the camera's rotation is applied by hand. */
private fun oldPhonePicture(context: Context, uri: Uri): Bitmap? {
    fun <T> open(use: (java.io.InputStream) -> T): T? = context.contentResolver.openInputStream(uri)?.use(use)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > POSTER_PX) sample *= 2
    val bmp = open { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val turn = when (runCatching { open { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0) } }.getOrNull()) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return bmp
    }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
}
