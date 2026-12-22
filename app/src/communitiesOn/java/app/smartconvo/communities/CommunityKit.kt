package app.smartconvo.communities

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.BookSerif
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.Pill
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Tint
import app.smartconvo.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Community pieces from the kit (screens 07, 09, 11, 14): covers, rows, the verified mark and the moving
 * publish bar. Shared by every Community page.
 */

/** Publications and communities seen recently, so a page opens at once and refreshes behind. */
internal object Seen {
    val publications = mutableStateMapOf<String, Publication>()
    val communities = mutableStateMapOf<String, Community>()
    fun keep(p: Publication) = p.also { publications[it.id] = it }
    fun keepAll(ps: List<Publication>) = ps.onEach { publications[it.id] = it }
    fun keep(c: Community) = c.also { communities[it.id] = it }
    /** Signing out: the next person starts with nothing of this one's. */
    fun clear() { publications.clear(); communities.clear(); covers.evictAll() }

    /** A shown cover and whether it is the picture at its own full size (so a bigger tile can't get more out of it). */
    private class Shown(val image: ImageBitmap, val full: Boolean)

    /**
     * Covers already shown, shrunk to the size they were drawn at. Capped at an eighth of the app's memory, so a long
     * browse on a small phone drops the oldest instead of running out of memory.
     */
    private val covers = object : android.util.LruCache<String, Shown>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Shown) = value.image.asAndroidBitmap().byteCount
    }

    /** The cover, just big enough to fill a [widthPx] x [heightPx] tile. Downloads and decodes off the main thread. */
    suspend fun cover(id: String, widthPx: Int, heightPx: Int): ImageBitmap? = picture(id, widthPx, heightPx) { Api.cover(id) }

    /** A community's photo, the same way. [at] is when it was put up, so a new photo replaces the one kept here. */
    suspend fun poster(cid: String, at: String, widthPx: Int, heightPx: Int): ImageBitmap? = picture("$cid@$at", widthPx, heightPx) { Api.poster(cid) }

    /** A person's photo, the same way. */
    suspend fun photo(p: Photo, widthPx: Int, heightPx: Int): ImageBitmap? = picture("photo@${p.at}", widthPx, heightPx) { Api.picture(p.url) }

    private suspend fun picture(id: String, widthPx: Int, heightPx: Int, fetch: suspend () -> ByteArray?): ImageBitmap? {
        covers.get(id)?.let { if (it.full || (it.image.width >= widthPx && it.image.height >= heightPx)) return it.image }
        val bytes = fetch() ?: return null
        return withContext(Dispatchers.Default) {
            // Read the size first, then decode at the smallest halving that still fills the tile (it is cropped to fit).
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= widthPx && bounds.outHeight / (sample * 2) >= heightPx) sample *= 2
            // RGB_565: covers are opaque JPEGs, so half the memory of the default with no visible loss.
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { Shown(it.asImageBitmap(), full = sample == 1) }
        }?.also { covers.put(id, it) }?.image
    }
}

internal val CATEGORIES = listOf("book" to "Book", "notes" to "Notes", "notice" to "Notice", "form" to "Form", "other" to "Other")
internal fun categoryName(c: String) = CATEGORIES.firstOrNull { it.first == c }?.second ?: "Other"

/**
 * A publication's cover. The publisher's own picture when there is one; otherwise dore makes one from the
 * category, as the kit shows: the night desert for books, two circles for notes, bold strokes for notices,
 * ripples for forms. Title and label sit on it.
 */
@Composable
internal fun Cover(p: Publication, modifier: Modifier = Modifier, showTitle: Boolean = true, corner: Int = 12) {
    var picture by remember(p.id) { mutableStateOf<ImageBitmap?>(null) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(corner.dp)).clearAndSetSemantics {}) {
        // Only as many pixels as the tile shows (a 900 px cover in a 76 dp row was decoded whole before).
        val tileW = constraints.maxWidth.takeIf { it in 1 until Constraints.Infinity } ?: 600
        val tileH = constraints.maxHeight.takeIf { it in 1 until Constraints.Infinity } ?: 900
        if (p.hasCover) LaunchedEffect(p.id, tileW, tileH) { picture = runCatching { Seen.cover(p.id, tileW, tileH) }.getOrNull() }
        val w = maxWidth.value
        val pic = picture
        val ink: Color
        when {
            pic != null -> { Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); ink = Color.White }
            p.category == "book" -> {
                Image(painterResource(R.drawable.cover_night), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                ink = Color.White
            }
            else -> { GeneratedArt(p.category, Modifier.fillMaxSize()); ink = Color(0xFF25232B) }
        }
        if (pic != null || p.category == "book") Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
        if (showTitle) {
            Text(
                categoryName(p.category).uppercase(), color = ink.copy(alpha = 0.85f), fontSize = (w * 0.075f).coerceIn(8f, 12f).sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding((w * 0.08f).dp),
            )
            Text(
                p.title, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = (w * 0.13f).coerceIn(10f, 22f).sp, lineHeight = (w * 0.15f).coerceIn(12f, 25f).sp),
                modifier = Modifier.align(Alignment.BottomStart).padding((w * 0.08f).dp),
            )
        }
    }
}

@Composable
private fun GeneratedArt(category: String, modifier: Modifier) {
    val bg = when (category) { "notes" -> Color(0xFFEBCDB4); "notice" -> Color(0xFFE9DCC0); "form" -> Color(0xFFBFDAD6); else -> Color(0xFFDDE4EE) }
    Canvas(modifier.background(bg)) {
        val s = size.minDimension
        when (category) {
            "notes" -> {
                drawCircle(Color(0xFFB8432C), s * 0.22f, Offset(size.width * 0.38f, size.height * 0.42f))
                drawCircle(Color(0xFFF6DCA6), s * 0.22f, Offset(size.width * 0.62f, size.height * 0.42f))
            }
            "notice" -> {
                val bar = size.width * 0.1f
                for (i in 0 until 4) {
                    val x = size.width * (0.24f + i * 0.15f)
                    val p = Path().apply {
                        moveTo(x + bar * 0.8f, size.height * 0.28f); lineTo(x + bar * 1.8f, size.height * 0.28f)
                        lineTo(x + bar, size.height * 0.56f); lineTo(x, size.height * 0.56f); close()
                    }
                    drawPath(p, Color(0xFF2A2520))
                }
            }
            "form" -> for (i in 1..4) drawCircle(
                Color(0xFF2A3B3A), s * 0.16f * i, Offset(-s * 0.05f, size.height * 0.42f), style = Stroke(width = s * 0.05f),
            )
            else -> drawCircle(Color(0xFF6B7FA3), s * 0.24f, Offset(size.width * 0.5f, size.height * 0.4f))
        }
    }
}

/** The small verified mark beside a name. */
@Composable
internal fun Verified(on: Boolean) {
    if (!on) return
    Box(
        Modifier.padding(start = 4.dp).size(15.dp).clip(RoundedCornerShape(5.dp)).background(app.smartconvo.ui.Gold).semantics { contentDescription = "Verified" },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.nk_check), null, Modifier.size(10.dp), tint = if (app.smartconvo.ui.Colors.p.dark) app.smartconvo.ui.Bg else Color.White) }
}

/** Initials for an avatar (round 1, Master 20 Dec): the first letter of each word, up to 3 ("Pune City Library" = PCL). */
internal fun initials(name: String, max: Int = 3): String =
    name.split(Regex("[\\s_\\-]+")).mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }.take(max).joinToString("").uppercase().ifEmpty { "?" }

/** A round monogram: the name's initials (up to 3), smaller text for 2 or 3 letters. */
@Composable
internal fun Monogram(name: String, size: Int = 44) {
    val letters = initials(name)
    val scale = when (letters.length) { 1 -> 0.42f; 2 -> 0.36f; else -> 0.3f }
    Box(Modifier.size(size.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
        Text(letters, fontFamily = BookSerif, fontWeight = FontWeight.Bold, fontSize = (size * scale).sp, color = GoldText, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun CommunityRow(c: Community, note: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CommunityMark(c)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Verified(c.verified)
            }
            Text(note ?: count(c.followers, "follower"), fontSize = 14.sp, color = Muted, maxLines = 1)
        }
    }
}

/** A community's photo, small and tall, or the people icon while it has none. Never initials (Bru, 21 Dec). */
@Composable
internal fun CommunityMark(c: Community, width: Int = 42) {
    val at = c.posterAt
    if (at != null) Poster(c.id, at, Modifier.size(width.dp, (width * 5 / 4).dp), 10)
    else Box(Modifier.size(width.dp, (width * 5 / 4).dp).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.nk_people), null, Modifier.size((width / 2).dp), tint = Muted)
    }
}

/** One file of a post in a list: its type, name and a line of facts, and its bookmark. A tap opens the post. */
@Composable
internal fun FileLine(p: Publication, f: PostFile, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).pressable(label = "Open ${f.name}", onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            app.smartconvo.ui.TypeSquare(extOf(p.kind, f.mime))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(f.name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp, color = TextHi)
                Text(if (f.gone) GONE else note, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 1.dp))
            }
        }
        if (!f.gone) {
            val saved = Saves.has(p.id, f.index)
            app.smartconvo.ui.KitIconButton(if (saved) R.drawable.nk_save_on else R.drawable.nk_save, (if (saved) "Remove the bookmark on " else "Bookmark ") + f.name, size = 18) { Saves.toggle(p, f) }
        }
    }
}

/** A publication in a list: cover on the left, title and description beside it (kit 09). */
@Composable
internal fun PublicationRow(p: Publication, note: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(p, Modifier.width(76.dp).height(104.dp), showTitle = true, corner = 10)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (p.pinnedUntil != null) Text("PINNED", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GoldText, letterSpacing = 1.sp)
            Text(p.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = note ?: p.description.ifEmpty { "${p.communityName} · ${ago(p.publishedAt)}" }
            Text(line, fontSize = 14.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/**
 * Bru: while a publication uploads, the same slim moving bar as My Space, with no percentage. It moves on its
 * own (indeterminate) and says what is happening.
 */
@Composable
internal fun PublishBar(stage: PublishStage?, modifier: Modifier = Modifier) {
    if (stage == null) return
    val label = if (stage == PublishStage.UPLOADING) "Uploading" else "dore is preparing it for readers"
    Column(modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).semantics { contentDescription = label },
            color = Pill, trackColor = Card2,
        )
        Text(label, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}

/** "2h", "3 d", "12 Dec": how long ago, short. */
internal fun ago(iso: String?): String {
    val t = iso?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() } ?: return shortDate(iso)
    return app.smartconvo.ui.sayWhen(t.toEpochMilli())
}

internal fun count(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"

/** A rounded card on the raised colour with a hairline, for Activity and banners. */
@Composable
internal fun KitCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).padding(16.dp)) { content() }
}

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun Spinner() = Centered { androidx.compose.material3.CircularProgressIndicator(Modifier.size(26.dp), color = Pill, strokeWidth = 2.5.dp) }

/** An upload's hashtags on one line: the first 20 as #CamelCase, then "+N more". */
internal fun hashtagLine(tags: List<String>): String =
    tags.take(20).joinToString("  ") { app.smartconvo.ui.Keywords.tag(it) } + if (tags.size > 20) "  +${tags.size - 20} more" else ""

/** Fills the # list from the cloud once per run (Home, Community and its search all use it). */
internal suspend fun loadHashtags() {
    if (app.smartconvo.ui.Keywords.cloud != null) return
    runCatching { Api.hashtags() }.getOrNull()?.let { g -> app.smartconvo.ui.Keywords.cloud = g.map { it.kind to it.tags } }
}
