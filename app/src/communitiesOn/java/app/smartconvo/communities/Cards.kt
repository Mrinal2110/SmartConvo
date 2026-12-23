package app.smartconvo.communities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.ui.Colors
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Serif
import app.smartconvo.ui.ds
import app.smartconvo.ui.pressable

/*
 * A community is a card, like a note (round 4, 23 Dec): one of eight colours, one of nine drawn backgrounds, and its name
 * written on it. Nobody uploads a picture. The server keeps only the two words (api.py CARD_COLOURS and CARD_ART).
 */

/** What a community's owner chose for its card. */
data class CardLook(val colour: String = "stone", val art: String = "plain")

/** Each colour as a paper and an ink; in the dark they change places. */
internal val CARD_COLOURS = linkedMapOf(
    "rose" to (0xFFF6CDC9 to 0xFF64242A), "apricot" to (0xFFF8D6B6 to 0xFF64371A), "butter" to (0xFFF5E8A9 to 0xFF54440F), "leaf" to (0xFFD2E7BD to 0xFF2C4720),
    "sea" to (0xFFC1E3DB to 0xFF154A44), "sky" to (0xFFC8DDF0 to 0xFF1F4060), "lilac" to (0xFFDCCFF0 to 0xFF3F2D5C), "stone" to (0xFFE2DFD7 to 0xFF37383A),
)

/** The paper and the ink of a colour, for the look the app has now. */
internal fun cardInk(colour: String): Pair<Color, Color> {
    val (paper, ink) = CARD_COLOURS[colour] ?: CARD_COLOURS.getValue("stone")
    return if (Colors.p.dark) Color(ink) to Color(paper) else Color(paper) to Color(ink)
}

/** The backgrounds, drawn in a box of 200 by 116 whose bottom right corner sits in the card's. */
internal val CARD_ART = linkedMapOf(
    "plain" to "",
    "leaves" to "M150 110C146 78 124 62 96 60c2 30 22 48 54 50ZM150 110c-2-34 6-60 34-76 10 34-4 62-34 76ZM150 110 112 74M150 110l24-58M96 110c-4-18-16-28-34-30 2 18 14 28 34 30Z",
    "books" to "M70 110V52h16v58M86 110V40h20v70M106 110V58h14v52M126 110l14-62 17 4-13 58M166 110V46h18v64M70 64h16M86 54h20M86 60h20M166 60h18M166 96h18",
    "hills" to "M20 110 74 52l30 34 38-52 58 76M60 68l12 8 14-10M126 56l14 10 16-10M51 28a9 9 0 1 0 18 0a9 9 0 1 0 -18 0Z",
    "waves" to "M20 62q15-14 30 0t30 0 30 0 30 0 30 0 30 0M20 80q15-14 30 0t30 0 30 0 30 0 30 0 30 0M20 98q15-14 30 0t30 0 30 0 30 0 30 0 30 0",
    "sums" to "M88 50v24M76 62h24M128 40h24M168 56l18 18M186 56l-18 18M82 98h26M95 88h.1M95 108h.1M132 104l22-38 22 38ZM116 70h.1",
    "letters" to "M82 106 102 54l20 52M89 90h26M166 82a13 13 0 1 0 0 14M166 74v32M176 58h12M182 52v12",
    "town" to "M56 110V70h26v40M82 110V46l18-14 18 14v64M118 110V62h28v48M146 110V78h34v32M92 60h.1M108 60h.1M92 76h.1M108 76h.1M128 76h.1M136 76h.1M128 90h.1M136 90h.1M66 84h.1M72 84h.1M160 92h8",
    "stars" to "m154 34 6 15 16 1-12 10 4 16-14-9-14 9 4-16-12-10 16-1ZM98 68l4 9 10 1-8 6 3 10-9-6-9 6 3-10-8-6 10-1ZM182 88v12M176 94h12M118 40v8M114 44h8",
)
private const val ART_WIDE = 200f
private const val ART_HIGH = 116f

@Composable
private fun CardArt(art: String, ink: Color, modifier: Modifier = Modifier, alpha: Float = 0.26f) {
    val lines = CARD_ART[art].orEmpty()
    if (lines.isEmpty()) return
    val path = remember(art) { PathParser().parsePathString(lines).toPath() }
    Canvas(modifier) {
        val k = minOf(size.width / ART_WIDE, size.height / ART_HIGH)
        withTransform({ translate(size.width - ART_WIDE * k, size.height - ART_HIGH * k); scale(k, k, androidx.compose.ui.geometry.Offset.Zero) }) {
            drawPath(path, ink, alpha, Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The card, [high] tall. [over] is what stands on it besides the name and the line under it. */
@Composable
internal fun CommunityCard(
    look: CardLook, name: String, verified: Boolean, high: Dp, modifier: Modifier = Modifier, big: Boolean = false, line: String? = null,
    onOpen: (() -> Unit)? = null, over: @Composable BoxScope.(paper: Color, ink: Color) -> Unit = { _, _ -> },
) {
    val (paper, ink) = cardInk(look.colour)
    val shape = RoundedCornerShape(if (big) 20.dp else 18.dp)
    Box(modifier.fillMaxWidth().height(high).clip(shape).background(paper).then(if (onOpen == null) Modifier else Modifier.pressable(label = "Open $name", onClick = onOpen))) {
        CardArt(look.art, ink, Modifier.fillMaxSize())
        Column(Modifier.padding(horizontal = if (big) 18.dp else 14.dp, vertical = if (big) 16.dp else 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = if (big) 25.ds else 17.ds, lineHeight = if (big) 28.ds else 20.ds, color = ink,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 300.dp).then(if (big) Modifier.semantics { heading() } else Modifier),
                )
                Verified(verified)
            }
            if (line != null) Text(line, fontSize = 12.5.ds, lineHeight = 16.ds, color = ink.copy(alpha = 0.78f), modifier = Modifier.padding(top = 3.dp))
        }
        over(paper, ink)
    }
}

/** A community in a row: its first letter on its card's colour. */
@Composable
internal fun CommunityMark(c: Community, width: Int = 44) {
    val (paper, ink) = cardInk(c.card.colour)
    Box(Modifier.size(width.dp).clip(RoundedCornerShape(12.dp)).background(paper).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(initials(c.name, 1), fontSize = 18.ds, fontWeight = FontWeight.Bold, color = ink)
    }
}

/** The round face at the top of a post: a person's photo or their first letters, or a community's letter on its colour. */
@Composable
internal fun PostFace(p: Publication, size: Int = 40) {
    var picture by remember(p.communityId, p.photoAt) { mutableStateOf<ImageBitmap?>(null) }
    val px = with(LocalDensity.current) { size.dp.roundToPx() }
    val at = p.photoAt
    if (p.personal && at != null) LaunchedEffect(p.communityHandle, at) { picture = runCatching { Seen.face(p.communityHandle, at, px) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() }
    if (p.official) {
        // dore's own mark, or a plain circle on a post without a name.
        Box(Modifier.size(size.dp).clip(CircleShape).background(if (p.communityName.isBlank()) app.smartconvo.ui.Card2 else Color(0xFF0A0A0A)).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            if (p.communityName.isNotBlank()) app.smartconvo.ui.Monogram(size * 0.42f, color = Color.White, dot = Color.White)
        }
        return
    }
    val (paper, ink) = cardInk(p.card?.colour ?: colourOf(p.communityName))
    Box(Modifier.size(size.dp).clip(CircleShape).background(paper).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        val pic = picture
        if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(initials(p.communityName, if (p.personal) 2 else 1), fontSize = (size * 0.36f).ds, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, softWrap = false)
    }
}

/** The same colour for the same name, every time. */
internal fun colourOf(name: String): String = CARD_COLOURS.keys.toList().let { it[(name.fold(3) { a, c -> (a * 31 + c.code) % 997 }) % it.size] }

/** Colour and background, one of each. */
@Composable
internal fun CardPicker(look: CardLook, onChange: (CardLook) -> Unit) {
    Overline("Colour")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CARD_COLOURS.keys.forEach { k ->
            val (paper, ink) = cardInk(k)
            Box(
                Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(paper).border(1.dp, ink.copy(alpha = 0.2f), CircleShape)
                    .pressable(label = k) { onChange(look.copy(colour = k)) }.semantics { contentDescription = k; role = Role.RadioButton; selected = k == look.colour },
                contentAlignment = Alignment.Center,
            ) { if (k == look.colour) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(18.dp), tint = ink) }
        }
    }
    Overline("Background")
    val (paper, ink) = cardInk(look.colour)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CARD_ART.keys.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                three.forEach { k ->
                    val on = k == look.art
                    Box(
                        Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(14.dp)).background(paper).then(if (on) Modifier.border(2.5.dp, ink, RoundedCornerShape(14.dp)) else Modifier)
                            .pressable(label = k) { onChange(look.copy(art = k)) }.semantics { contentDescription = k; role = Role.RadioButton; selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        CardArt(k, ink, Modifier.fillMaxSize(), alpha = 0.5f)
                        if (CARD_ART[k].isNullOrEmpty()) Text("None", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = ink)
                    }
                }
            }
        }
    }
}
