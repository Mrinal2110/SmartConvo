package app.smartconvo.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Typography
import app.smartconvo.R
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/* Values mirror design/tokens.json (the shared source for iOS and Windows). */
/** The app's colours: ink on a light ground, or light words on charcoal, with greys between. */
class Palette(
    val bg: Color, val card: Color, val card2: Color, val textHi: Color, val muted: Color, val bar: Color,
    val line: Color, val pill: Color, val onPill: Color, val yellow: Color, val green: Color, val blue: Color, val pink: Color,
    val danger: Color, val gold: Color, val goldText: Color, val dark: Boolean,
)

// shadcn/ui's neutral theme (Bru, 25 Dec; MIT, docs/third-party/shadcn-ui-MIT.txt), following the phone's light or dark. Colour comes from what people post, the logo's ice
// tip and the Google "G" on Sign in. [gold] marks what is chosen or live; it is the ink too, kept apart so one line can change it.
val LightPalette = Palette(
    bg = Color(0xFFFFFFFF), card = Color(0xFFFFFFFF), card2 = Color(0xFFF5F5F5), textHi = Color(0xFF0A0A0A),
    muted = Color(0xFF636363), bar = Color(0xFFFFFFFF), line = Color(0xFFE5E5E5), pill = Color(0xFF171717), onPill = Color(0xFFFAFAFA),
    yellow = Color(0xFFE4E4E7), green = Color(0xFFD4D4D8), blue = Color(0xFFE5E5E5), pink = Color(0xFFF4F4F5),
    danger = Color(0xFF0A0A0A), gold = Color(0xFF0A0A0A), goldText = Color(0xFF0A0A0A), dark = false,
)

/** The same theme's dark side (Bru, 25 Dec, in place of the warm charcoal of 22 Dec). */
val DarkPalette = Palette(
    bg = Color(0xFF0A0A0A), card = Color(0xFF171717), card2 = Color(0xFF262626), textHi = Color(0xFFFAFAFA),
    muted = Color(0xFFA1A1A1), bar = Color(0xFF0A0A0A), line = Color(0xFF2B2B2B), pill = Color(0xFFE5E5E5), onPill = Color(0xFF171717),
    yellow = Color(0xFFE4E4E7), green = Color(0xFFD4D4D8), blue = Color(0xFFE5E5E5), pink = Color(0xFFF4F4F5),
    danger = Color(0xFFFAFAFA), gold = Color(0xFFFAFAFA), goldText = Color(0xFFFAFAFA), dark = true,
)

/** Selection background: the active chip, the current place. Neutral grey in the monochrome look. */
val Tint get() = if (Colors.p.dark) Color(0xFF3A3A3A) else Color(0xFFE5E5E5)
/** The one red: Delete account, and Delete in a menu. Everything else is ink. */
val Red get() = if (Colors.p.dark) Color(0xFFFF6467) else Color(0xFFD40009)
/** What a text box is filled with, and its edge. */
val FieldFill get() = if (Colors.p.dark) Color(0xFF161616) else Colors.p.bg
val FieldLine get() = if (Colors.p.dark) Color(0xFF383838) else Colors.p.line
/** Confirmed information (the kit's "ok"). */
val Ok get() = Colors.p.textHi
/** The full stop of "dore.": the same ink as the letters in the monochrome look. */
val BrandDot get() = Colors.p.textHi
/** The letters of the logo: ink on light, white on dark. */
val BrandInk get() = Colors.p.textHi

/** The palette in use; set by [SmartConvoTheme] from the phone's light/dark setting (a change recreates the screen). */
/** The current palette. Snapshot state, so every screen (keyword chips, pills, head) redraws when the phone's theme flips. */
internal object Colors { var p: Palette by mutableStateOf(LightPalette) }

val Bg get() = Colors.p.bg
val Card get() = Colors.p.card
val Card2 get() = Colors.p.card2
val TextHi get() = Colors.p.textHi
val Muted get() = Colors.p.muted
val Bar get() = Colors.p.bar
/** Hairline borders on cards and the message box. */
val Line get() = Colors.p.line
val Pill get() = Colors.p.pill
val OnPill get() = Colors.p.onPill
/** Text and icons on an accent tile: dark in both themes, since accents are light pastels. */
val OnAccent = Color(0xFF111111)
val Yellow get() = Colors.p.yellow
val Green get() = Colors.p.green
val Blue get() = Colors.p.blue
val Danger get() = Colors.p.danger
/** Small marks: the current place, a live state. Ink, like the rest. */
val Gold get() = Colors.p.gold
/** The paper in the reader and the words on it. */
val ReaderPaper get() = if (Colors.p.dark) Color(0xFF171717) else Color(0xFFFFFFFF)
val ReaderText get() = Colors.p.textHi
/** A lit bulb (Useful). */
val Lit get() = Colors.p.textHi
/** The words on a bookmark whose file its maker removed. */
val Leaving get() = Colors.p.textHi
val GoldText get() = Colors.p.goldText

/** Fast start, soft landing: the easing used for screen and row entrances. */
val Smooth = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Motion tokens: exact durations, one curve per job, no overshoot. [LocalReduceMotion] turns them off. */
object Motion {
    const val PRESS = 90; const val OUT = 120; const val HOVER = 150; const val PANEL = 200
    const val INDICATOR = 240; const val SHEET = 300; const val IMAGE = 600
    /** Everyday UI changes (colour, size). */
    val Ui = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    /** Things arriving. */
    val Enter = Smooth
    /** Bottom sheets. */
    val Sheet = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    /** Something travelling from one place to another. */
    val Move = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
}

/** Press feedback: the control settles to 98.5% and 1 dp down while held, in [Motion.PRESS] ms. */
@Composable
fun Modifier.pressFeel(source: androidx.compose.foundation.interaction.InteractionSource): Modifier {
    if (LocalReduceMotion.current) return this
    val pressed by source.collectIsPressedAsState()
    val t by androidx.compose.animation.core.animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.PRESS, easing = Motion.Ui), label = "press")
    val down = with(LocalDensity.current) { 1.dp.toPx() }
    return graphicsLayer { val k = 1f - 0.015f * t; scaleX = k; scaleY = k; translationY = down * t }
}

/** A clickable with the press feel, for buttons, rows and tabs. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    return pressFeel(source).clickable(source, androidx.compose.material3.ripple(), enabled = enabled, onClickLabel = label, onClick = onClick)
}

private fun scheme(p: Palette) = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.pill, onPrimary = p.onPill,
    primaryContainer = p.card2, onPrimaryContainer = p.textHi,
    secondary = p.green, onSecondary = OnAccent,
    secondaryContainer = p.card2, onSecondaryContainer = p.textHi,
    background = p.bg, onBackground = p.textHi,
    surface = p.bg, onSurface = p.textHi,
    surfaceVariant = p.card, onSurfaceVariant = p.muted,
    surfaceContainerLowest = p.card, surfaceContainerLow = p.card, surfaceContainer = p.card,
    surfaceContainerHigh = p.card, surfaceContainerHighest = p.card2,
    outline = p.line, outlineVariant = p.line,
    error = p.danger,
)

/** Geist everywhere (round 1, Master 20 Dec; was Inter), SIL OFL, docs/third-party/Geist-OFL.txt; Vercel's Geist 1.900
 *  files (npm geist 1.10.0) subset to the characters the Inter files had (Latin, punctuation, arrows and ₹).
 *  Pacifico stays for the "dore" name only ([WordmarkFont]). */
private val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
    Font(R.font.geist_bold, FontWeight.Bold),
    Font(R.font.geist_italic, FontWeight.Normal, androidx.compose.ui.text.font.FontStyle.Italic),
)
/** Everything you read. */
val Sans = Geist
/** Headings, titles and buttons (kept under its old name so callers don't change): Geist too. */
val Serif = Geist

/** Post headlines and the names of files: Geist, as everything else (0.9.96; was Archivo). */
val Headline = Geist

/**
 * The Compact size (round 1, Master 20 Dec: "fonts look too big"): every sp size in the app is drawn at 92%, about
 * 1 sp smaller at body sizes and 2 sp at titles, on top of the phone's own font size setting.
 */
const val COMPACT_TEXT = 0.92f

/** A size exactly as the design (design/app) gives it. Use it on every screen drawn there; [COMPACT_TEXT] would make it 8% smaller. */
internal val Number.ds: androidx.compose.ui.unit.TextUnit get() = (toFloat() / COMPACT_TEXT).sp

/** Text to read: a document's pages and its passages. Source Serif 4 (SIL OFL, docs/third-party/SourceSerif4-OFL.txt), cut to
 *  the characters Geist has; other scripts come from the phone. */
val BookSerif = FontFamily(
    Font(R.font.source_serif_regular, FontWeight.Normal),
    Font(R.font.source_serif_semibold, FontWeight.SemiBold),
    Font(R.font.source_serif_bold, FontWeight.Bold),
)

/** [high]: the shadow under what floats over the page. A card on the page has a thin edge instead. */
internal fun Modifier.soft(shape: androidx.compose.ui.graphics.Shape, high: Boolean = false): Modifier {
    val dark = Colors.p.dark
    fun Modifier.drop(y: Int, blur: Int, spread: Int) = dropShadow(shape, androidx.compose.ui.graphics.shadow.Shadow(blur.dp, Color.Black, spread = spread.dp, offset = androidx.compose.ui.unit.DpOffset(0.dp, y.dp), alpha = if (dark) 0.5f else 0.1f))
    return if (high) drop(10, 15, -3).drop(4, 6, -4) else border(1.dp, Line, shape)
}

/** The letters of the "dore." logo (dore Glacier Identity, Wordmark-Blue.svg): the d carries an ice-blue glacier tip. */
private val BrandPaths = listOf(
    "M52 45C48 41 43 40 39 40C17 40 2 60 2 82C2 96 10 103 22 103Q35 103 45 91Q45 103 57 103Q69 103 78 91L75 87Q64 97 67 82L81 22L66 4L46 8L45 13Q60 13 57 25ZM50 53L43 83Q37 93 31 93C17 93 29 47 43 47Q48 47 50 53Z",
    "M105 40C83 40 69 56 69 77C69 94 80 103 98 103C120 103 135 86 135 66C135 49 123 40 105 40ZM108 46C119 46 108 97 97 97C85 97 96 46 108 46Z",
    "M130 47L131 42L164 40L161 56Q171 39 181 40C199 40 194 70 178 67Q171 65 172 56Q166 58 160 70L153 101L131 102L141 58Q144 47 130 47Z",
    "M208 77Q206 95 220 93Q229 92 238 83L242 87Q231 103 210 103C169 103 181 40 223 40C257 40 250 76 208 77ZM209 71C224 70 235 46 225 46Q216 46 209 71Z",
)
private const val ICE_TIP = "M66 4L81 22H62Z"
private const val MONO_D = "M52 45C48 41 43 40 39 40C17 40 2 60 2 82C2 96 10 103 22 103Q35 103 45 91Q45 103 57 103Q64 103 70 99L72 91Q64 94 67 82L81 22L66 4L46 8L45 13Q60 13 57 25ZM50 53L43 83Q37 93 31 93C17 93 29 47 43 47Q48 47 50 53Z"
private fun parse(d: String) = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath().apply { fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd }
private val IceTip by lazy { parse(ICE_TIP) }
private val MonoD by lazy { parse(MONO_D) }
/** Ice Blue, the glacier tip of the d (Glacier Identity). */
val IceBlue = Color(0xFF78CAFF)
private val BrandGlyphs by lazy {
    BrandPaths.map(::parse)
}

/**
 * The logo, "dore." (Morning Glacier): the letters in [color] and the full stop in [dot]. Drawn from the
 * brand's own paths so it is identical everywhere (Home, Talk, answers, sign-in, the dock). [heightDp] is
 * the height of the whole mark, ascender to baseline; the width follows (268 : 99).
 */
@androidx.compose.runtime.Composable
fun BrandMark(heightDp: Float, modifier: Modifier = Modifier, color: Color = BrandInk, dot: Color = BrandDot) {
    androidx.compose.foundation.Canvas(
        modifier.size((heightDp * 268f / 99f).dp, heightDp.dp).semantics { contentDescription = "dore" },
    ) {
        val k = size.height / 99f
        withTransform({ translate(-2f * k, -4f * k); scale(k, k, androidx.compose.ui.geometry.Offset.Zero) }) {
            for (g in BrandGlyphs) drawPath(g, color)
            drawPath(IceTip, IceBlue)
            drawCircle(dot, 12f, androidx.compose.ui.geometry.Offset(257f, 91f))
        }
    }
}

/** The "d." monogram (Glacier Identity) for compact places: the d with its ice tip, and the yellow full stop. */
@androidx.compose.runtime.Composable
fun Monogram(heightDp: Float, modifier: Modifier = Modifier, color: Color = BrandInk, dot: Color = BrandDot) {
    androidx.compose.foundation.Canvas(modifier.size((heightDp * 100f / 99f).dp, heightDp.dp).semantics { contentDescription = "dore" }) {
        val k = size.height / 99f
        withTransform({ translate(-2f * k, -4f * k); scale(k, k, androidx.compose.ui.geometry.Offset.Zero) }) {
            drawPath(MonoD, color); drawPath(IceTip, IceBlue)
            drawCircle(dot, 12f, androidx.compose.ui.geometry.Offset(90f, 91f))
        }
    }
}

/** The wordmark at a text size: [sizeSp] 26 in headers, 56 on sign-in (kept for callers sized in sp). */
@androidx.compose.runtime.Composable
fun Wordmark(sizeSp: Float, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, color: Color = BrandInk) {
    BrandMark(sizeSp * 0.95f, modifier, color)
}

/**
 * The text sizes, the same on every page (Mrinal, 24 Dec): 22 page and article titles and big numbers; 15 what you read, and the title
 * of a panel; 14 names, buttons, rows and fields; 13 counts, small buttons and chips; 12 details, times, places and hashtags. There
 * is no other size: SizesTest reads the code for one. Not text: the logo, letters in a round picture, small pictures of pages.
 */
object Type {
    /** Page titles. */
    val title = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 27.ds, letterSpacing = (-0.2).ds)
    /** The title of a panel that opens over a page. */
    val panel = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.ds, lineHeight = 20.ds)
    /** Labels over groups. */
    val overline = TextStyle(fontFamily = Sans, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.Medium, letterSpacing = 1.ds)
}

private val typography = run {
    // Tabular figures, so amounts and dates line up.
    fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Sans, fontWeight = weight, fontSize = size.ds, lineHeight = line.ds, fontFeatureSettings = "tnum")
    val big = text(22, 27, FontWeight.Bold)
    Typography(
        displayLarge = big, displayMedium = big, displaySmall = big, headlineLarge = big, headlineMedium = big, headlineSmall = big,
        titleLarge = big, titleMedium = text(15, 20, FontWeight.SemiBold), titleSmall = text(14, 19, FontWeight.SemiBold),
        bodyLarge = text(14, 20), bodyMedium = text(14, 20), bodySmall = text(12, 16),
        // Buttons read their label from labelLarge.
        labelLarge = text(14, 19, FontWeight.SemiBold), labelMedium = text(13, 18, FontWeight.Medium), labelSmall = text(12, 16, FontWeight.Medium),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(14.dp), // never above 14
)

/** True when the phone's animations are off (Settings › Accessibility › Remove animations). */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun SmartConvoTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduce = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val palette = if (dark) DarkPalette else LightPalette
    if (Colors.p !== palette) Colors.p = palette
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalReduceMotion provides reduce,
        LocalDensity provides androidx.compose.ui.unit.Density(density.density, density.fontScale * COMPACT_TEXT),
    ) {
        MaterialTheme(colorScheme = scheme(palette), shapes = shapes, typography = typography, content = content)
    }
}

/** Fade-and-rise entrance, staggered by [index] (40 ms apart, 320 ms each). Skipped when motion is reduced. */
@Composable
fun Modifier.riseIn(index: Int): Modifier {
    // Only the first time a row or page shows: scrolling back to it, or coming back to the page, finds it in place.
    var done by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val p = remember { Animatable(if (done) 1f else 0f) }
    if (LocalReduceMotion.current || index > 10) return this
    val lift = with(LocalDensity.current) { 18.dp.toPx() }
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        done = true
        delay(40L + index * 40L)
        p.animateTo(1f, tween(320, easing = Smooth))
    }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * lift }
}

/** A full screen in the back stack (was a dialog): the page colour under it, back handled by the navigation. */
@androidx.compose.runtime.Composable
internal fun FullScreen(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Bg)) { content() }
}
