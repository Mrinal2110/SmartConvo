package app.smartconvo.communities

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Line
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.Serif
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/** What a photo gives its page: the picture, and its own color for the one button (null without a photo). */
internal class Portrait(val picture: ImageBitmap?, val tint: Color?)

/** Loads [photo] once, big enough for the page, with the color its button takes. */
@Composable
internal fun rememberPortrait(photo: Photo?): Portrait {
    var out by remember(photo?.at) { mutableStateOf(Portrait(null, null)) }
    val px = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * androidx.compose.ui.platform.LocalDensity.current.density).toInt()
    LaunchedEffect(photo?.at, px) {
        val p = photo?.let { runCatching { Seen.photo(it, px, px) }.getOrNull() }
        out = Portrait(p, p?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { colorOf(it) } })
    }
    return out
}

/** The photo's strongest color, kept between too dark and too pale to read a label on; null for a gray photo. */
internal fun colorOf(picture: ImageBitmap): Color? {
    val small = android.graphics.Bitmap.createScaledBitmap(picture.asAndroidBitmap(), 24, 24, true)
    val hues = FloatArray(12); val sat = FloatArray(12); val light = FloatArray(12); val hueSum = FloatArray(12)
    val hsv = FloatArray(3)
    for (y in 0 until 24) for (x in 0 until 24) {
        android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
        val w = hsv[1] * hsv[2]
        if (w < 0.12f) continue
        val i = (hsv[0] / 30f).toInt().coerceIn(0, 11)
        hues[i] += w; hueSum[i] += hsv[0] * w; sat[i] += hsv[1] * w; light[i] += hsv[2] * w
    }
    val i = hues.indices.maxBy { hues[it] }
    if (hues[i] < 6f) return null
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hueSum[i] / hues[i], (sat[i] / hues[i]).coerceIn(0.35f, 0.75f), (light[i] / hues[i]).coerceIn(0.6f, 0.88f))))
}

/**
 * The top of a profile. With a photo: one large picture with nothing on it, then the name. On scroll the photo stays
 * behind, blurs and fades while the name comes up. Without one: a plain block with the person icon and the name in it.
 * [pencil] is the button in the corner on your own page.
 */
@Composable
internal fun ProfileTop(name: String, username: String?, portrait: Portrait, hasPhoto: Boolean, list: LazyListState, pencil: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth()) {
        if (hasPhoto) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val side = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
                val gone by remember(side) { derivedStateOf { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / side).coerceIn(0f, 1f) } }
                val still = app.smartconvo.ui.LocalReduceMotion.current
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .graphicsLayer { if (!still) translationY = gone * side * 0.55f; alpha = 1f - gone }
                        .then(if (gone > 0.02f && !still) Modifier.blur((22 * gone).dp) else Modifier)
                        .clip(RoundedCornerShape(18.dp)).background(Card2),
                ) { portrait.picture?.let { Image(it, "Photo of $name", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                pencil?.let { Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { it() } }
            }
            Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.7).sp, color = TextHi, modifier = Modifier.padding(top = 14.dp))
            username?.let { Text("@$it", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 2.dp)) }
        } else Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card2)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.nk_person), null, Modifier.size(60.dp), tint = Muted)
                Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.7).sp, textAlign = TextAlign.Center, color = TextHi, modifier = Modifier.padding(top = 14.dp))
                username?.let { Text("@$it", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 4.dp)) }
            }
            pencil?.let { Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { it() } }
        }
    }
}

/** One line about the person, then the place and since when. */
@Composable
internal fun ProfileLines(bio: String, place: String, since: String?) {
    if (bio.isNotBlank()) Text(bio, fontSize = 17.sp, lineHeight = 24.sp, color = TextHi, modifier = Modifier.padding(top = 14.dp))
    val from = since?.let { sinceWhen(it) }
    val line = when { place.isNotBlank() && from != null -> "$place, since $from"; place.isNotBlank() -> place; from != null -> "Since $from"; else -> null }
    line?.let { Text(it, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp)) }
}

/** "July", or "July 2025" when it wasn't this year. */
internal fun sinceWhen(iso: String): String? = runCatching {
    val day = java.time.OffsetDateTime.parse(iso)
    day.format(java.time.format.DateTimeFormatter.ofPattern(if (day.year == java.time.LocalDate.now().year) "MMMM" else "MMMM yyyy", java.util.Locale.ENGLISH))
}.getOrNull()

/** The bar over a profile: the name settles in it once the big one has scrolled away. */
@Composable
internal fun ProfileBar(name: String, list: LazyListState, hasPhoto: Boolean, back: () -> Unit, end: @Composable RowScope.() -> Unit) {
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { (if (hasPhoto) 330 else 190).dp.toPx() }
    val up by remember(far) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > far } }
    val k by androidx.compose.animation.core.animateFloatAsState(if (up) 1f else 0f, androidx.compose.animation.core.tween(if (app.smartconvo.ui.LocalReduceMotion.current) 0 else 200), label = "name")
    Row(
        Modifier.fillMaxWidth().background(app.smartconvo.ui.Bg).padding(horizontal = app.smartconvo.ui.BAR_INSET).height(app.smartconvo.ui.BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        app.smartconvo.ui.BackButton(back)
        Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextHi, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp).graphicsLayer { alpha = k; translationY = (1f - k) * 12.dp.toPx() })
        end()
    }
}

/** Three large numbers side by side; one with an action opens its list. */
@Composable
internal fun ThreeNumbers(rows: List<Triple<String, String, (() -> Unit)?>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { (n, label, open) ->
            Column(Modifier.weight(1f).then(if (open == null) Modifier else Modifier.pressable(label = "$n $label", onClick = open)).heightIn(min = 48.dp)) {
                Text(n, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = TextHi)
                Text(label, fontSize = 13.sp, lineHeight = 16.sp, color = Muted)
            }
        }
    }
}

/** The same totals split between the two places a file can be. */
@Composable
internal fun WhereTheyAre(space: Totals, community: Totals) {
    Column(Modifier.fillMaxWidth()) {
        TableLine("", "My Space", "Community", head = true)
        listOf(Triple("Files", space.files.toLong(), community.files.toLong()), Triple("Pages", space.pages.toLong(), community.pages.toLong()), Triple("Words", space.words, community.words),
            Triple("Pictures", space.pictures.toLong(), community.pictures.toLong()), Triple("Tables", space.tables.toLong(), community.tables.toLong()), Triple("Topics", space.topics.toLong(), community.topics.toLong()),
        ).forEach { (label, a, b) -> TableLine(label, number(a), number(b)) }
    }
}

@Composable
private fun TableLine(label: String, a: String, b: String, head: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = if (head) 4.dp else 8.dp).then(Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = TextHi, modifier = Modifier.weight(1f))
        listOf(a, b).forEach { Text(it, fontSize = if (head) 13.sp else 14.sp, fontWeight = if (head) FontWeight.Normal else FontWeight.SemiBold, color = if (head) Muted else TextHi, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
    }
}

/** How many files there are of each kind, as bars against all of them. */
@Composable
internal fun KindBars(kinds: List<Pair<String, Int>>, all: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        kinds.forEach { (label, n) ->
            Column {
                Row { Text(label, fontSize = 13.sp, color = TextHi, modifier = Modifier.weight(1f)); Text("$n", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextHi) }
                Box(Modifier.padding(top = 5.dp).fillMaxWidth((n.toFloat() / all.coerceAtLeast(1)).coerceIn(0.03f, 1f)).height(4.dp).clip(CircleShape).background(Pill))
            }
        }
    }
}

/** The one button of a profile on a plain card above the page. It takes the photo's color once there is a photo. */
@Composable
internal fun ProfileStrip(note: String, button: String, tint: Color?, modifier: Modifier = Modifier, enabled: Boolean = true, quiet: Boolean = false, onClick: () -> Unit) {
    val fill = when { quiet || !enabled -> Card2; tint != null -> tint; else -> Pill }
    val on = when { quiet -> TextHi; !enabled -> Muted; tint != null -> if (tint.luminance() > 0.3f) Color(0xFF1C1B1A) else Color.White; else -> OnPill }
    Row(
        modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(note, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.weight(1f).padding(start = 10.dp))
        Spacer(Modifier.size(10.dp))
        Box(
            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(fill).pressable(label = button, enabled = enabled, onClick = onClick).padding(horizontal = 22.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) { Text(button, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = on) }
    }
}
