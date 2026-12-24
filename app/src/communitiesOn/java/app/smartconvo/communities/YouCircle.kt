package app.smartconvo.communities

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.Line
import app.smartconvo.ui.LocalReduceMotion
import app.smartconvo.ui.Motion
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.bleed
import app.smartconvo.ui.ds
import app.smartconvo.ui.pressable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.drop

/** Digits of one width, so a number that counts up doesn't shake. */
internal val FIGURES = TextStyle(fontFamily = app.smartconvo.ui.Sans, fontFeatureSettings = "tnum")

/** A number that counts to its new value. */
@Composable
internal fun rolling(n: Int): Int {
    val v by animateIntAsState(n, tween(if (LocalReduceMotion.current) 0 else 420, easing = { 1f - (1f - it) * (1f - it) * (1f - it) }), label = "number")
    return v
}

/** A small label with a down arrow that opens a menu: "Choose numbers", "Seen against last week". */
@Composable
private fun MenuLabel(strong: String?, text: String, label: String, modifier: Modifier = Modifier, menu: @Composable (close: () -> Unit) -> Unit, open: Boolean, onOpen: (Boolean) -> Unit) {
    Box(modifier) {
        Row(Modifier.height(44.dp).pressable(label = label) { onOpen(true) }.semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (strong != null) Text(strong, fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            Text(text, fontSize = 13.ds, color = Muted)
            Icon(painterResource(R.drawable.nk_down), null, Modifier.size(14.dp), tint = Muted)
        }
        DropdownMenu(open, { onOpen(false) }, containerColor = Card, shape = RoundedCornerShape(18.dp)) { menu { onOpen(false) } }
    }
}

@Composable
private fun MenuHead(title: String, line: String) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp)) {
    Text(title, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
    Text(line, fontSize = 12.ds, color = Muted)
}

@Composable
private fun MenuPick(label: String, on: Boolean, one: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.width(212.dp).height(44.dp).pressable(label = label, onClick = onClick).semantics { role = if (one) Role.RadioButton else Role.Checkbox; selected = on }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.ds, color = TextHi, modifier = Modifier.weight(1f))
        if (on) Icon(painterResource(R.drawable.nk_check), null, Modifier.size(18.dp), tint = TextHi)
    }
}

private const val FAN_MS = 360
private const val LINE_MS = 6

/**
 * The picked hashtag as a small picture: each number has its own fan of lines, and a bigger number has longer lines. It is
 * not a whole that fills up. Tapping it chooses the numbers; sliding across it goes to the next hashtag.
 */
@Composable
internal fun Circle(all: List<HashtagScore>, at: Int, can: List<Count>, chosen: Set<Count>, onChosen: (Set<Count>) -> Unit, onSlide: (Int) -> Unit) {
    val shown = can.filter { it in chosen }.ifEmpty { can.take(1) }
    val h = all[at]
    val numbers = shown.map { it.of(h) }
    val best = remember(all, shown) { all.maxOf { x -> shown.maxOf { it.of(x) } } }
    var open by remember { mutableStateOf(false) }
    val tag = Keywords.tag(h.tag)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tag, fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        MenuLabel(null, "Choose numbers", "Choose what the circle shows", open = open, onOpen = { open = it }, menu = {
            MenuHead("Show in the circle", "Tick what you want to see")
            can.forEach { c ->
                MenuPick(c.short, c in shown, one = false) {
                    if (c !in shown) onChosen((shown + c).toSet())
                    else if (shown.size == 1) app.smartconvo.ui.UndoNote.show("Keep at least one number")
                    else onChosen((shown - c).toSet())
                }
            }
        })
    }

    val reduce = LocalReduceMotion.current
    val target = reach(numbers, best)
    val clock = remember(shown) { Animatable(0f) }
    var from by remember(shown) { mutableStateOf(target) }
    var to by remember(shown) { mutableStateOf(target) }
    val per = 72 / shown.size
    val lines = if (shown.size == 1) 72 else per - 2
    val whole = (FAN_MS + LINE_MS * lines).toFloat()
    fun long(i: Int, line: Int): Float = from[i] + (to[i] - from[i]) * Motion.Ui.transform(((clock.value - line * LINE_MS) / FAN_MS).coerceIn(0f, 1f))
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = to.indices.map { long(it, lines / 2) }
        clock.snapTo(0f)
        to = target
        if (reduce) clock.snapTo(whole) else clock.animateTo(whole, tween(whole.toInt(), easing = LinearEasing))
    }
    val slide by rememberUpdatedState(onSlide)
    val ink = TextHi; val ring = Line
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp).height(150.dp)
            .pointerInput(Unit) {
                var x = 0f
                detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (abs(x) >= 36.dp.toPx()) slide(if (x < 0) 1 else -1) }) { c, d -> c.consume(); x += d }
            }
            .pressable(label = "Choose what the circle shows") { open = true }
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "$tag: " + shown.indices.joinToString(", ") { "${shown[it].short.lowercase()} ${number(numbers[it].toLong())}" } + ". Choose what the circle shows"
                onClick { open = true; true }
            },
    ) {
        Canvas(Modifier.size(150.dp).align(Alignment.Center)) {
            val u = size.width / 180f
            val mid = Offset(90 * u, 90 * u)
            drawCircle(ring, 17 * u, mid, style = Stroke(1.5f * u))
            shown.indices.forEach { i ->
                val centre = (i + 0.5f) * 360f / shown.size
                repeat(lines) { j ->
                    val a = (centre + (j - (lines - 1) / 2f) * 5f) * PI.toFloat() / 180f
                    val s = long(i, j)
                    if (s > 0f) { // from the ring outwards
                        val way = Offset(sin(a), -cos(a))
                        drawLine(ink, mid + way * (24 * u), mid + way * ((24 + 64 * s) * u), 2 * u, StrokeCap.Round)
                    }
                }
            }
        }
        // Each name stands beside its fan, on the side the fan points to.
        val half = maxWidth / 2 - 76.dp
        shown.forEachIndexed { i, c ->
            val a = (i + 0.5) * 2 * PI / shown.size
            val right = sin(a) > -0.01
            Column(
                Modifier.align(if (right) Alignment.TopEnd else Alignment.TopStart).offset(y = (75 - cos(a) * 52 - 18).dp).width(half),
                horizontalAlignment = if (right) Alignment.Start else Alignment.End,
            ) {
                Text(shortNumber(rolling(numbers[i])), style = FIGURES, fontSize = 15.ds, lineHeight = 20.ds, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, softWrap = false)
                Text(c.short, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, softWrap = false, textAlign = if (right) TextAlign.Start else TextAlign.End)
            }
        }
    }
}

private val BLOCK = 128.dp

/** What isn't used by the row stays here, so the end of the hashtags doesn't pull the next place in. */
private val KeepSideways = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(available.x, 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(available.x, 0f)
}

/** The hashtags side by side, each with how one number changed against last week. The one in the middle is picked; a tap opens its posts. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Blocks(all: List<HashtagScore>, at: Int, can: List<Count>, count: Count, onCount: (Count) -> Unit, left: androidx.compose.ui.unit.Dp, onPick: (Int) -> Unit, onOpen: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = if (count in can) count else can.first()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        MenuLabel(shown.long, "against last week", "Choose what the hashtags show", open = open, onOpen = { open = it }, menu = { close ->
            MenuHead("Show on the hashtags", "Change against last week")
            can.forEach { c -> MenuPick(c.long, c == shown, one = true) { close(); onCount(c) } }
        })
    }
    val list = rememberLazyListState(at)
    val reduce = LocalReduceMotion.current
    val picked by rememberUpdatedState(at)
    val pick by rememberUpdatedState(onPick)
    var going by remember { mutableStateOf(false) } // moving by itself to one picked elsewhere
    LaunchedEffect(at, all.size) {
        if (middle(list) == at) return@LaunchedEffect
        going = true
        try { if (reduce) list.scrollToItem(at) else list.animateScrollToItem(at) } finally { going = false }
    }
    LaunchedEffect(list) { snapshotFlow { middle(list) }.drop(1).collect { m -> if (!going && m >= 0 && m != picked) pick(m) } }
    BoxWithConstraints(Modifier.fillMaxWidth().bleed(left)) {
        val side = (maxWidth - BLOCK) / 2
        LazyRow(
            state = list, contentPadding = PaddingValues(start = side, end = side, top = 6.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Center),
            modifier = Modifier.fillMaxWidth().nestedScroll(KeepSideways)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val f = 26.dp.toPx() / size.width
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) {
            itemsIndexed(all, key = { _, h -> h.tag }) { i, h -> Block(h, shown, i == at) { onOpen(i) } }
        }
    }
}

private fun middle(list: androidx.compose.foundation.lazy.LazyListState): Int {
    val i = list.layoutInfo
    val m = (i.viewportStartOffset + i.viewportEndOffset) / 2
    return i.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - m) }?.index ?: -1
}

@Composable
private fun Block(h: HashtagScore, count: Count, on: Boolean, onOpen: () -> Unit) {
    val ms = if (LocalReduceMotion.current) 0 else 180
    val fill by animateColorAsState(if (on) Pill else Card2, tween(ms), label = "fill")
    val ink by animateColorAsState(if (on) OnPill else TextHi, tween(ms), label = "ink")
    val tag = Keywords.tag(h.tag)
    val (now, last) = h.week(count)
    val c = changeOf(now, last)
    Box(
        Modifier.width(BLOCK).height(64.dp).clip(RoundedCornerShape(16.dp)).background(fill).pressable(label = "Open your posts in $tag", onClick = onOpen)
            .clearAndSetSemantics { role = Role.Button; selected = on; contentDescription = "$tag, ${count.long.lowercase()} ${c.says}. Open your posts"; onClick { onOpen(); true } }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column {
            Text(tag, fontSize = 13.ds, lineHeight = 17.ds, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (c.way != 0) Arrow(ink, up = c.way > 0)
                Text(c.text, style = FIGURES, fontSize = 22.ds, lineHeight = 26.ds, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, softWrap = false)
            }
        }
        Icon(painterResource(R.drawable.nk_next), null, Modifier.align(Alignment.TopEnd).padding(top = 13.dp).size(12.dp).alpha(0.7f), tint = ink)
    }
}

@Composable
private fun Arrow(ink: Color, up: Boolean) = Canvas(Modifier.size(15.dp).rotate(if (up) 0f else 180f)) {
    val u = size.width / 12
    val w = 1.7f * u
    drawLine(ink, Offset(6 * u, 10.5f * u), Offset(6 * u, 2 * u), w, StrokeCap.Round)
    drawLine(ink, Offset(2.5f * u, 5.5f * u), Offset(6 * u, 2 * u), w, StrokeCap.Round)
    drawLine(ink, Offset(9.5f * u, 5.5f * u), Offset(6 * u, 2 * u), w, StrokeCap.Round)
}
