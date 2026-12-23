package app.smartconvo.communities

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.engine.library.Hashtags
import app.smartconvo.ui.Bg
import app.smartconvo.ui.BookSerif
import app.smartconvo.ui.CircleButton
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Headline
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Line
import app.smartconvo.ui.LocalReduceMotion
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.TAB_HOME
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.UndoNote
import app.smartconvo.ui.ds
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The article being written. It stays when the page is left, and goes when it is posted or someone else signs in. */
internal object NewArticle {
    private var account: String? = null
    var title by mutableStateOf("")
    var body by mutableStateOf(TextFieldValue())
    var picture by mutableStateOf<ByteArray?>(null)
    var tags by mutableStateOf<List<String>>(emptyList())
    /** The hashtags the person typed: these lead, so they stand beside the post. */
    var own by mutableStateOf<List<String>>(emptyList())
    /** The ones they took out: they don't come back when the text is changed and looked at again. */
    var cut by mutableStateOf<List<String>>(emptyList())
    /** A community they run, or null for themselves. */
    var community by mutableStateOf<String?>(null)

    fun use(uid: String?) { if (uid != account) { account = uid; clear() } }
    fun clear() { title = ""; body = TextFieldValue(); picture = null; tags = emptyList(); own = emptyList(); cut = emptyList(); community = null }

    /** Puts pasted text at the cursor, as an article. The first heading becomes the title while there is none. */
    fun paste(raw: String) {
        var parts = ArticleText.read(raw)
        if (parts.isEmpty()) return
        if (title.isBlank() && body.text.isBlank() && parts.size > 1 && parts[0].heading && parts[0].text.length <= 120) { title = parts[0].text; parts = parts.drop(1) }
        val before = body.text.take(body.selection.min).trimEnd()
        val after = body.text.drop(body.selection.max).trimStart()
        val put = (if (before.isEmpty()) "" else before + "\n\n") + ArticleText.write(parts)
        body = TextFieldValue(put + if (after.isEmpty()) "" else "\n\n" + after, TextRange(put.length))
    }

    /** Makes the line with the cursor a heading, or ordinary text again. */
    fun heading() {
        val t = body.text
        val from = t.lastIndexOf('\n', (body.selection.min - 1).coerceAtLeast(0)).let { if (body.selection.min == 0) 0 else it + 1 }
        body = if (t.startsWith(MARK, from)) TextFieldValue(t.removeRange(from, from + MARK.length), TextRange((body.selection.min - MARK.length).coerceAtLeast(from)))
            else TextFieldValue(t.take(from) + MARK + t.drop(from), TextRange(body.selection.min + MARK.length))
    }

    const val MARK = "## "
}

/** Shows heading lines as headings while they are being written. The letters stay the same, so the cursor does too. */
private class HeadingLook(val ink: Color, val quiet: Color) : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString) = TransformedText(buildAnnotatedString {
        append(text.text)
        var at = 0
        text.text.split('\n').forEach { line ->
            if (line.startsWith(NewArticle.MARK)) {
                addStyle(SpanStyle(fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 23.ds, color = ink), at, at + line.length)
                addStyle(SpanStyle(color = quiet), at, at + NewArticle.MARK.length)
            }
            at += line.length + 1
        }
    }, OffsetMapping.Identity)
}

/**
 * New article (round 4): a title, the text, and a picture if they like. Preview shows it as readers will see it, with the
 * hashtags found in it, and posts it. Files are posted from My Space, where they already are. [arg]: a community to post as.
 */
@Composable
internal fun NewArticlePage(host: CommunitiesHost, arg: String) {
    val a = NewArticle
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var preview by remember { mutableStateOf<List<Para>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var mine by remember { mutableStateOf<List<Community>>(emptyList()) }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(arg) { if (arg.isNotBlank()) a.community = arg }
    LaunchedEffect(Unit) {
        if (!app.smartconvo.ui.PlanGate.communityLocked) mine = try { Api.following().second } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }
    LaunchedEffect(a.picture) { picture = a.picture?.let { b -> withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } } }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.work({}, { UndoNote.show(it) }) { a.picture = uprightJpeg(context, uri) ?: throw ApiError(0, "That picture couldn't be used.") }
    }

    var last by remember { mutableStateOf<List<Para>>(emptyList()) }
    preview?.let { last = it } // stays while Preview slides away
    val writing = rememberScrollState()
    app.smartconvo.ui.Steps(if (preview != null) 1 else 0, onBack = { preview = null }, canGoBack = !busy) { step ->
    if (step == 1) {
        val shown = last
        Column(Modifier.fillMaxSize().background(Bg).navigationBarsPadding().imePadding().padding(horizontal = 18.dp)) {
            KitTop("Preview", { if (!busy) preview = null }, edge = 18.dp)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val edge = RoundedCornerShape(18.dp)
                ArticlePreview(a.title.trim(), mine.firstOrNull { it.id == a.community }?.name ?: HomeCache.username?.let { "@$it" } ?: host.vm.displayName, shown, picture, Modifier.padding(top = 10.dp).fillMaxWidth().height(400.dp).clip(edge).border(1.dp, Line, edge))
                if (mine.isNotEmpty()) PostAs(mine, a.community) { if (!busy) a.community = it }
                TagsSection(a.tags, LocalReduceMotion.current, "text", onCut = { a.tags -= it; a.own -= it; a.cut += it }) { raw ->
                    val t = Hashtags.typed(raw)
                    if (t != null && t !in a.tags && a.tags.size < Hashtags.MAX_ON_POST) { a.tags += t; a.own += t; a.cut -= t }
                    t != null
                }
                Text("By posting you say this is yours to share.", fontSize = 13.ds, lineHeight = 18.ds, color = Muted, modifier = Modifier.padding(top = 18.dp, bottom = 14.dp))
            }
            PillButton(if (busy) "Posting" else "Post", modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), visual = 52.dp, busy = busy, enabled = !busy && Dore.verified.value) {
                focus.clearFocus()
                if (a.tags.isEmpty()) { UndoNote.show("Keep at least one hashtag"); return@PillButton }
                scope.work({ busy = it }, { UndoNote.show(it) }) {
                    val p = Seen.keep(Api.postArticle(a.community, a.title.trim(), ArticleText.write(shown), ArticleText.lead(shown), a.tags.sortedByDescending { it in a.own }, a.picture))
                    CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
                    a.clear()
                    Posting.out(p)
                    host.vm.pendingPlace = TAB_HOME
                }
            }
        }
        return@Steps
    }

    Column(Modifier.fillMaxSize().background(Bg).navigationBarsPadding().imePadding().padding(horizontal = 18.dp)) {
        KitTop("New article", { host.back() }, edge = 18.dp)
        Column(Modifier.weight(1f).verticalScroll(writing)) {
            ConfirmEmailBanner()
            Row(Modifier.heightIn(min = 44.dp).pressable(label = "Open My Space") { host.vm.pendingPlace = app.smartconvo.ui.TAB_SPACE }, verticalAlignment = Alignment.CenterVertically) {
                Text("Posting a file? ", fontSize = 13.5.ds, color = Muted)
                Text("Open My Space", fontSize = 13.5.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            }
            val big = TextStyle(fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 32.ds, lineHeight = 35.ds, color = TextHi)
            BasicTextField(
                a.title, { a.title = it.replace("\n", " ").take(120) }, Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = "Title" }, textStyle = big, cursorBrush = SolidColor(TextHi),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                decorationBox = { field -> Box { if (a.title.isEmpty()) Text("Title", style = big, color = Muted.copy(alpha = 0.75f)); field() } },
            )
            picture?.let { pic ->
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp))) {
                    Image(pic, "Your picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    CircleButton(R.drawable.nk_close, "Take out the picture", Modifier.align(Alignment.TopEnd).padding(10.dp), fill = ON_PICTURE, ink = Color.White) { a.picture = null }
                }
            }
            val book = TextStyle(fontFamily = BookSerif, fontSize = 18.ds, lineHeight = 27.ds, color = TextHi)
            BasicTextField(
                a.body, { a.body = it }, Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 20.dp).semantics { contentDescription = "Your text" }, textStyle = book, minLines = 8, cursorBrush = SolidColor(TextHi),
                visualTransformation = HeadingLook(TextHi, Muted), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { field -> Box { if (a.body.text.isEmpty()) Text("Write, or paste your text here", style = book, color = Muted); field() } },
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Tool(null, "Heading") { a.heading() }
            Tool(R.drawable.nk_plus, "Picture") { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Tool(R.drawable.nk_paste, "Paste") {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                if (clip.isNullOrBlank()) UndoNote.show("Nothing to paste. Copy some text first") else a.paste(clip)
            }
        }
        PillButton("Preview", modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp), visual = 52.dp) {
            val parts = ArticleText.read(a.body.text)
            when {
                parts.isEmpty() -> UndoNote.show("Write or paste something first")
                a.title.trim().length < 2 -> UndoNote.show("Give it a title first")
                ArticleText.write(parts).toByteArray().size > ArticleText.MAX -> UndoNote.show("This is too long. An article holds about 3,000 words")
                else -> {
                    focus.clearFocus(); UndoNote.clear()
                    a.tags = (a.own + Hashtags.pick(a.title, "", parts.joinToString(" ") { it.text }, emptyList(), Keywords::offered).filter { it !in a.cut }).distinct().take(Hashtags.MAX_ON_POST)
                    preview = parts
                }
            }
        }
    }
    }
}

/** The dark see-through circle behind a button on a picture. */
internal val ON_PICTURE = Color(0xB8141619)

@Composable
private fun Tool(icon: Int?, name: String, onClick: () -> Unit) = Row(
    Modifier.height(48.dp).pressable(label = name, onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
) {
    if (icon == null) Text("H", fontSize = 16.ds, fontWeight = FontWeight.Bold, color = TextHi) else Icon(painterResource(icon), null, Modifier.size(18.dp), tint = TextHi)
    Text(name, fontSize = 14.5.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
}

/** Under whose name it goes out: the person's own, or a community they run. */
@Composable
internal fun PostAs(mine: List<Community>, now: String?, onPick: (String?) -> Unit) {
    Text("Post as", fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
    Choices(listOf(HomeCache.username?.let { "@$it" } ?: "You") + mine.map { it.name }, mine.indexOfFirst { it.id == now } + 1) { onPick(mine.getOrNull(it - 1)?.id) }
}
