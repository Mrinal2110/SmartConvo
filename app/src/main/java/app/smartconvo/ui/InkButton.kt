package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * The AI ink button's settings from Console (cloud config/ink_button), sent by the cloud only to DoRe admins and the
 * usernames Console lists. Null means the button is hidden.
 */
data class InkSettings(
    val style: String = "ink", val liteOnLowEnd: Boolean = true, val openMs: Int = 520, val closeMs: Int = 340,
    val easing: List<Float> = listOf(0.16f, 1f, 0.3f, 1f), val lobes: Int = 6, val ampDp: Int = 16, val roughDp: Int = 5,
    val swirl: Float = 0.6f, val points: Int = 32, val sizeDp: Int = 50, val marginDp: Int = 12, val label: String = "AI",
    val revealAt: Int = 70, val fadeMs: Int = 180, val scrambleOn: Boolean = true, val scrambleMs: Int = 70,
)

/** Filled by Home (communities source set) from /app/look; builds without communities never show the button. */
internal object InkGate { var settings by mutableStateOf<InkSettings?>(null) }

/**
 * The AI ink button (Master, 20 Dec; design "Ink button studio"): bottom left on the dock row, the mirror of the +.
 * A tap floods the screen in ink from the button (the opposite of the phone's theme), then a placeholder screen shows,
 * because what it opens is not decided yet. Tap it again or press back to close. Low-RAM phones get the clean circle;
 * with the phone's animations off, the ink only fades.
 */
@Composable
internal fun InkButton(s: InkSettings, show: Boolean) {
    val reduce = LocalReduceMotion.current
    val context = LocalContext.current
    val lowEnd = remember { (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true }
    val style = if (lowEnd && s.liteOnLowEnd) "circle" else s.style
    val scope = rememberCoroutineScope()
    val p = remember { Animatable(0f) }
    var open by remember { mutableStateOf(false) }
    var centre by remember { mutableStateOf(Offset.Zero) }
    val easing = remember(s.easing) { s.easing.let { CubicBezierEasing(it[0], it[1], it[2], it[3]) } }
    fun go(to: Boolean) {
        open = to
        scope.launch {
            val dist = abs((if (to) 1f else 0f) - p.value)
            val ms = ((if (to) s.openMs else s.closeMs) * dist * (if (reduce) 0.5f else 1f)).toInt().coerceAtLeast(60)
            p.animateTo(if (to) 1f else 0f, tween(ms, easing = if (reduce) LinearEasing else easing))
        }
    }
    BackHandler(open) { go(false) }
    if (!show && p.value > 0f) { open = false; scope.launch { p.snapTo(0f) } }
    val ink = TextHi
    val paper = Bg
    Box(Modifier.fillMaxSize()) {
        if (p.value > 0.0005f) {
            // Over the page while the ink is out: it takes every tap, so nothing behind it can be pressed.
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { go(false) })
            Canvas(Modifier.fillMaxSize()) {
                val v = p.value
                if (v >= 0.9995f || reduce) { drawRect(ink, alpha = if (reduce) v else 1f); return@Canvas }
                val amp = if (style == "circle") 0f else s.ampDp.dp.toPx() * (if (style == "drops") 0.5f else 1f)
                val rough = if (style == "circle") 0f else s.roughDp.dp.toPx()
                val o = centre
                val maxR = maxOf(hypot(o.x, o.y), hypot(size.width - o.x, o.y), hypot(o.x, size.height - o.y), hypot(size.width - o.x, size.height - o.y)) + amp + rough + 4f
                val base = v * maxR
                if (style == "circle") { drawCircle(ink, base, o); return@Canvas }
                val env = sin(v * PI).toFloat()
                val sw = s.swirl * v
                val n = s.points
                val xs = FloatArray(n); val ys = FloatArray(n)
                for (i in 0 until n) {
                    val th = i.toFloat() / n * 2f * PI.toFloat()
                    val a = th + sw
                    val r = max(0f, base + (sin(a * s.lobes) * amp + cos(a * (s.lobes * 2 + 1) - sw * 1.4f) * rough) * env)
                    xs[i] = o.x + cos(th) * r; ys[i] = o.y + sin(th) * r
                }
                // Quadratic curves through the midpoints, so 32 points look smooth.
                val path = Path().apply {
                    moveTo((xs[n - 1] + xs[0]) / 2, (ys[n - 1] + ys[0]) / 2)
                    for (i in 0 until n) {
                        val j = (i + 1) % n
                        quadraticTo(xs[i], ys[i], (xs[i] + xs[j]) / 2, (ys[i] + ys[j]) / 2)
                    }
                    close()
                }
                drawPath(path, ink)
                if (style == "drops" && v < 0.92f) for (k in 0 until 7) {
                    val a = (k + 0.37f) / 7f * 2f * PI.toFloat() + sin(k * 2.3f) * 0.35f + sw
                    val lead = 1.06f + 0.1f * abs(sin(k * 3.1f))
                    val dr = (3f + 5f * abs(sin(k * 12.9f))) * env * (1f - v * 0.6f) * density
                    if (dr >= 0.6f) drawCircle(ink, dr, Offset(o.x + cos(a) * base * lead, o.y + sin(a) * base * lead))
                }
            }
            // The opened screen: a placeholder until Master picks what the button opens.
            val shown by animateFloatAsState(if (open && p.value * 100 >= s.revealAt - 0.01f) 1f else 0f, tween(if (reduce) 0 else s.fadeMs), label = "inkContent")
            if (shown > 0f) Column(Modifier.fillMaxSize().alpha(shown).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("dore AI", color = paper, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Scramble("Coming soon", run = shown > 0f, still = reduce || !s.scrambleOn, stepMs = s.scrambleMs, color = paper.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp))
            }
        }
        if (show) {
            val inverted = p.value >= 0.12f
            Box(
                Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = s.marginDp.dp, bottom = 14.dp).size(s.sizeDp.dp)
                    .onGloballyPositioned { c -> c.boundsInRoot().let { b -> centre = b.center } }
                    .shadow(14.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
                    .clip(CircleShape).background(if (inverted) paper else ink)
                    .pressable(label = if (open) "Close dore AI" else "Open dore AI") { go(!open) },
                contentAlignment = Alignment.Center,
            ) {
                Text(s.label.ifBlank { "AI" }, color = if (inverted) ink else paper, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                    fontSize = (s.sizeDp * 0.28f).coerceAtLeast(12f).sp, maxLines = 1)
            }
        }
    }
}

private const val GLYPHS = "ABCDEFGHJKLMNPQRSTUVWXYZ0123456789#%&*+=/<>?"

/** Scramble decode: every letter cycles random glyphs, then settles left to right. Monospace so nothing shifts. */
@Composable
private fun Scramble(text: String, run: Boolean, still: Boolean, stepMs: Int, color: Color, modifier: Modifier = Modifier) {
    var shown by remember(text) { mutableStateOf(if (still) text else "") }
    LaunchedEffect(text, run, still) {
        if (!run || still) { shown = text; return@LaunchedEffect }
        val start = withFrameMillis { it }
        val step = stepMs.coerceAtLeast(1).toLong()
        val total = 160L + text.length * step // a short wait, then one letter settles every stepMs (Console, default 70)
        var last = -1L
        while (true) {
            val t = withFrameMillis { it } - start
            if (t >= total) break
            val tick = t / 45 // swap glyphs about 22 times a second, not every frame
            if (tick == last) continue
            last = tick
            val settled = ((t - 160) / step).toInt()
            shown = buildString {
                text.forEachIndexed { i, c ->
                    append(if (c == ' ' || i < settled) c else GLYPHS[(((tick * 31 + i * 17) xor (i * 7919L)) and 0x7fffffff).toInt() % GLYPHS.length])
                }
            }
        }
        shown = text
    }
    Text(shown, color = color, fontFamily = FontFamily.Monospace, fontSize = 16.sp, letterSpacing = 2.sp, maxLines = 1,
        textAlign = TextAlign.Center, modifier = modifier)
}
