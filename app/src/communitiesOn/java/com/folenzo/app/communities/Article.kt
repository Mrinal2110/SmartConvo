package com.folenzo.app.communities

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.BAR_GAP
import com.folenzo.app.ui.BAR_HEIGHT
import com.folenzo.app.ui.BAR_INSET
import com.folenzo.app.ui.BackButton
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.BookSerif
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.Headline
import com.folenzo.app.ui.KitIconButton
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.PillButton
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable
import kotlinx.coroutines.launch

/** Behind an article's picture, and the light words on it. */
private val NIGHT = Color(0xFF101113)
private val GLASS = Color(0x47FFFFFF)

/** What a written post is called: an article, or a community's notice. */
private fun kindOf(p: Publication) = if (p.category == "notice") "Notice" else "Article"

/** The picture of a written post, once it is here. */
@Composable
private fun rememberPicture(p: Publication, high: Dp): ImageBitmap? {
    val density = LocalDensity.current
    val wide = LocalConfiguration.current.screenWidthDp.dp
    var picture by remember(p.id) { mutableStateOf<ImageBitmap?>(null) }
    if (p.hasCover) LaunchedEffect(p.id) {
        picture = try { Seen.cover(p.id, with(density) { wide.roundToPx() }, with(density) { high.roundToPx() }) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }
    return picture
}

/** The big block of an article: what it is, how long it takes, and its title, over the picture when there is one. */
@Composable
private fun Block(kind: String, minutes: Int?, title: String, picture: ImageBitmap?, dark: Boolean, top: Dp, high: Dp, foot: @Composable (ink: Color) -> Unit) {
    val ink = if (dark) Color.White else TextHi
    Box(Modifier.fillMaxWidth().heightIn(min = high).background(if (dark) NIGHT else Card2.copy(alpha = 0.6f).compositeOver(Bg)), contentAlignment = Alignment.BottomStart) {
        if (dark) {
            picture?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            // The words stay readable over any picture.
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x59080909), 0.35f to Color(0x59080909), 0.75f to Color(0xD9080909), 1f to Color(0xEB080909))))
        }
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = top, bottom = 20.dp)) {
            Text(listOfNotNull(kind, minutes?.let { "$it min read" }).joinToString(" · "), fontSize = 12.ds, lineHeight = 18.ds, fontWeight = FontWeight.Medium, color = ink.copy(alpha = 0.8f))
            Text(
                title, fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 27.ds, color = ink, maxLines = 6, overflow = TextOverflow.Ellipsis,
                style = TextStyle(lineBreak = LineBreak.Heading), modifier = Modifier.padding(top = 8.dp).semantics { heading() },
            )
            foot(ink)
        }
    }
}

/** An article on Home: its picture, title and first words. A tap opens it. */
@Composable
internal fun ArticlePoster(p: Publication, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val high = if (p.hasCover) 260.dp else 0.dp
    Box(modifier.clip(RoundedCornerShape(14.dp)).then(if (p.hasCover) Modifier else Modifier.border(1.dp, Line, RoundedCornerShape(14.dp))).pressable(label = "Read ${p.title}", onClick = onOpen)) {
        Block(kindOf(p), minutesOf(p), p.title, rememberPicture(p, high), p.hasCover, top = 22.dp, high = high) { ink ->
            if (p.description.isNotBlank()) Text(p.description, fontFamily = BookSerif, fontSize = 14.ds, lineHeight = 20.ds, color = ink.copy(alpha = 0.94f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** From its size: the text itself comes when it is opened. English runs at about six letters a word, with the space. */
internal fun minutesOf(p: Publication): Int = ArticleText.minutes((p.size / 6).toInt())

/** The paragraphs and headings, on the page or in the preview. */
private fun LazyListScope.words(parts: List<Para>, talk: ((Int) -> Int)? = null, onTalk: (Int) -> Unit = {}) = itemsIndexed(parts) { i, part ->
    if (part.heading) Text(part.text, fontFamily = Headline, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 25.ds, color = TextHi, modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = if (i == 0) 0.dp else 18.dp, bottom = 10.dp).semantics { heading() })
    else if (talk == null) Text(part.text, fontFamily = BookSerif, fontSize = 15.ds, lineHeight = 23.ds, color = TextHi, modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp))
    // Room on the right for the mark, so it never lies on a word.
    else Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, bottom = 8.dp).clip(RoundedCornerShape(6.dp)).pressable(label = "Comments on this paragraph") { onTalk(i) }) {
        Text(part.text, fontFamily = BookSerif, fontSize = 15.ds, lineHeight = 23.ds, color = TextHi, modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 26.dp, top = 5.dp, bottom = 5.dp))
        ParagraphMark(talk(i), Modifier.align(Alignment.BottomEnd).padding(bottom = 5.dp, end = 2.dp))
    }
}

/** An article as readers see it, before it is posted. */
@Composable
internal fun ArticlePreview(title: String, byline: String, parts: List<Para>, picture: ImageBitmap?, modifier: Modifier = Modifier) {
    LazyColumn(modifier.background(Bg)) {
        item {
            Block("Article", ArticleText.minutes(ArticleText.words(parts)), title, picture, picture != null, top = 40.dp, high = if (picture != null) 320.dp else 0.dp) { ink ->
                Text(byline, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = ink, modifier = Modifier.padding(top = 16.dp))
            }
        }
        item { Box(Modifier.height(24.dp)) }
        words(parts)
    }
}

/**
 * The page of an article (round 4): the picture and title fill the top, then the text as in a book. The bar over it is
 * clear until the title has scrolled away; then it shows the title, or the headings of a long article, which lead to
 * their place.
 */
@Composable
internal fun ArticleView(post: Publication, open: (route: String, arg: String) -> Unit, onClose: () -> Unit, passage: String? = null) {
    val p = Seen.publications[post.id] ?: post
    val scope = rememberCoroutineScope()
    val still = LocalReduceMotion.current
    var parts by remember(p.id) { mutableStateOf<List<Para>?>(null) }
    var error by remember(p.id) { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var talking by remember { mutableStateOf(passage == WHOLE_POST && p.allowDiscussions) }
    val talks = remember(p.id) { mutableStateMapOf<String, Int>() }
    var paragraph by remember(p.id) { mutableStateOf<Int?>(null) }
    if (p.allowDiscussions) LaunchedEffect(p.id) { runCatching { talks.putAll(Api.passages(p.id)) } }
    LaunchedEffect(p.id, tries) {
        error = null
        try { parts = ArticleText.read(Api.download(p).decodeToString()); runCatching { Api.view(p.id, 0) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = (e as? ApiError)?.message ?: "Can't reach ${com.folenzo.app.ui.Brand.name} right now. Check your connection." }
    }

    val list = rememberLazyListState()
    val density = LocalDensity.current
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barPx = with(density) { (status + BAR_HEIGHT).toPx() }
    // The bar turns solid once the block with the title has gone under it.
    val solid by remember(barPx) { derivedStateOf { list.firstVisibleItemIndex > 0 || (list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { it.size > 0 && it.offset + it.size < barPx + 46 } ?: false) } }
    val glass = p.hasCover && !solid
    LightStatusIcons(glass)
    val text = parts.orEmpty()
    // A line of Activity opens the article at its paragraph, with the comments up.
    LaunchedEffect(parts == null, passage) {
        val i = text.indices.firstOrNull { !text[it].heading && paraId(it) == passage } ?: return@LaunchedEffect
        list.scrollToItem(i + LEAD, -barPx.toInt() - 40)
        paragraph = i
    }
    val rail = remember(text) { if (ArticleText.hasBar(text)) text.withIndex().filter { it.value.heading }.map { it.index } else emptyList() }

    Box(Modifier.fillMaxSize().background(Bg).semantics { paneTitle = p.title }) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 40.dp + foot)) {
            item(key = "top") {
                Block(kindOf(p), parts?.let { ArticleText.minutes(ArticleText.words(it)) } ?: minutesOf(p), p.title, rememberPicture(p, 460.dp), p.hasCover, top = status + BAR_HEIGHT + 34.dp, high = if (p.hasCover) 460.dp else 0.dp) { ink ->
                    Row(Modifier.padding(top = 10.dp).pressable(label = "Open ${p.byline}") { if (p.personal) open("person", p.communityHandle) else open("community", p.communityId) }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.byline, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = ink)
                        Verified(p.verified)
                    }
                }
            }
            item(key = "gap") { if (p.allowDiscussions && parts != null) ParagraphTip(Modifier.padding(start = 18.dp, top = 19.dp, bottom = 9.dp)) else Box(Modifier.height(26.dp)) }
            words(text, if (p.allowDiscussions) ({ talks[paraId(it)] ?: 0 }) else null) { paragraph = it }
            if (parts == null) item(key = "wait") { Column(Modifier.padding(horizontal = 18.dp)) { val e = error; if (e == null) Spinner() else { Status(e, true); PillButton("Try again") { tries++ } } } }
            else if (p.allowDiscussions) item(key = "talk") { CommentsLine(p, Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) { talking = true } }
        }
        Row(
            Modifier.fillMaxWidth().background(if (solid) Bg else Color.Transparent).padding(top = status).height(BAR_HEIGHT).padding(horizontal = BAR_INSET), verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClose, fill = if (glass) GLASS else Bg, tint = if (glass) Color.White else TextHi)
            Box(Modifier.weight(1f).padding(horizontal = BAR_GAP)) {
                if (solid && rail.isEmpty()) Text(p.title, fontSize = 15.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else if (solid) {
                    val now by remember(rail) { derivedStateOf { val at = list.firstVisibleItemIndex - LEAD; rail.lastOrNull { it <= at + 1 } ?: rail.first() } }
                    val slide = rememberScrollState()
                    Row(Modifier.horizontalScroll(slide), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        rail.forEach { i ->
                            val on = i == now
                            Box(Modifier.height(44.dp).pressable(label = "Go to ${text[i].text}") { scope.launch { if (still) list.scrollToItem(i + LEAD, -barPx.toInt()) else list.animateScrollToItem(i + LEAD, -barPx.toInt()) } }.semantics { selected = on }, contentAlignment = Alignment.Center) {
                                Text(text[i].text.let { if (it.length > 28) it.take(27).trimEnd() + "…" else it }, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = if (on) TextHi else Muted, maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (!mine(p)) {
                val saved = Saves.hasAll(p)
                KitIconButton(if (saved) R.drawable.nk_save_on else R.drawable.nk_save, if (saved) "Remove the bookmark" else "Bookmark", tint = if (glass) Color.White else TextHi, size = 19) { Saves.toggleAll(p) }
            }
        }
    }
    if (talking) CommentsPanel(p) { talking = false }
    paragraph?.let { i -> text.getOrNull(i) }?.let { part ->
        val id = paraId(paragraph!!)
        ParagraphTalk(p, id, part.text, onCount = { talks[id] = it }, onPerson = { paragraph = null; open("person", it) }) { paragraph = null }
    }
}

/** A paragraph's id in the cloud, by its place among the paragraphs and headings. "b0" is the whole post. */
internal fun paraId(i: Int) = "b${i + 1}"

/** Rows before the text: the title block and the space under it. */
private const val LEAD = 2

/** "3 comments" with an arrow: the way to a post's comments from the opened post. */
@Composable
internal fun CommentsLine(p: Publication, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val n = PostActs.commentsOn(p)
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).pressable(label = "Open the comments", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(20.dp), tint = TextHi)
            Rolling(if (n == 0) "Comments" else count(n, "comment"), FIGURES.copy(fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi), Modifier.weight(1f).padding(start = 12.dp), key = "line:${p.id}")
            Icon(painterResource(R.drawable.nk_next), null, Modifier.size(18.dp), tint = Muted)
        }
    }
}

/** The clock and battery in white while a dark picture is behind them. */
@Composable
private fun LightStatusIcons(on: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(on) {
        val window = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val was = bars?.isAppearanceLightStatusBars
        if (on) bars?.isAppearanceLightStatusBars = false
        onDispose { if (on && was != null) bars.isAppearanceLightStatusBars = was }
    }
}
