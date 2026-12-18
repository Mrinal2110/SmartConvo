package app.smartconvo.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
/**
 * The app's colours: ink on ivory. Warm neutrals, one ink main button, hairline borders instead of shadows,
 * and quiet, desaturated accents (sand, sage, mist, clay) so nothing shouts. [gold] is the one jewel tone,
 * kept for small marks only (the current place, a live state). Light is the default; dark is a deep ink.
 * Accent tiles (stacks, file types) carry dark text in both.
 */
class Palette(
    val bg: Color, val card: Color, val card2: Color, val textHi: Color, val muted: Color, val bar: Color,
    val line: Color, val pill: Color, val onPill: Color, val yellow: Color, val green: Color, val blue: Color, val pink: Color,
    val danger: Color, val gold: Color, val goldText: Color, val dark: Boolean,
)

// Monochrome (0.9.5 experiment, Bru 18 Dec 2026): ink on white in light, white on black in dark, following the
// phone. One accent = the ink itself (black button in light, white in dark). Colour is kept only where it carries
// meaning: file-type tags and the Spotlight highlighter ([gold], the blue from Morning Glacier), so a lit passage
// still reads as "the source" at a glance. Values mirror the HTML experiment (experiments/whole-app/app.src.html).
val LightPalette = Palette(
    bg = Color(0xFFFAFAFA), card = Color(0xFFFFFFFF), card2 = Color(0xFFF0F0F1), textHi = Color(0xFF0A0A0A),
    muted = Color(0xFF6B7280), bar = Color(0xFFFAFAFA), line = Color(0xFFE0E0E2), pill = Color(0xFF0A0A0A), onPill = Color(0xFFFFFFFF),
    yellow = Color(0xFFB2DAFA), green = Color(0xFF90DFCE), blue = Color(0xFFC6BAFA), pink = Color(0xFFFFC1C9),
    danger = Color(0xFFB3261E), gold = Color(0xFF005EA8), goldText = Color(0xFF005EA8), dark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF000000), card = Color(0xFF121212), card2 = Color(0xFF1A1A1A), textHi = Color(0xFFF5F5F5),
    muted = Color(0xFFA1A1AA), bar = Color(0xFF000000), line = Color(0xFF262626), pill = Color(0xFFF5F5F5), onPill = Color(0xFF000000),
    yellow = Color(0xFFB2DAFA), green = Color(0xFF90DFCE), blue = Color(0xFFC6BAFA), pink = Color(0xFFFFC1C9),
    danger = Color(0xFFFFAAA0), gold = Color(0xFF78CAFF), goldText = Color(0xFF78CAFF), dark = true,
)

/** Selection background: the active chip, the current place. Neutral grey in the monochrome look. */
val Tint get() = if (Colors.p.dark) Color(0xFF27272A) else Color(0xFFE4E4E7)
/** Confirmed information (the kit's "ok"). */
val Ok get() = if (Colors.p.dark) Color(0xFF90DFCE) else Color(0xFF1E7A4F)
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
val Pink get() = Colors.p.pink
val Danger get() = Colors.p.danger
/** The one jewel tone: small marks only (the current place, a live state). Never a fill behind text. */
val Gold get() = Colors.p.gold
/** Gold that may carry words (passes WCAG AA on the canvas). Keep gold to 5% of a screen or less. */
val GoldText get() = Colors.p.goldText
val Accents get() = listOf(Yellow, Green, Blue, Pink)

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

/** Three faces, all SIL OFL (Bru, 2026-12-15; licences in docs/third-party; files subset to Latin and ₹):
 *  Carlito, the free metric match for Calibri, for everything you read ([Sans]); Nunito for headings, titles
 *  and buttons ([Serif], kept under its old name); Pacifico for the "dore" name only ([WordmarkFont]).
 *  Carlito has two weights, so Medium reads as Regular and SemiBold as Bold. */
val Sans = FontFamily(
    Font(R.font.carlito_regular, FontWeight.Normal),
    Font(R.font.carlito_regular, FontWeight.Medium),
    Font(R.font.carlito_bold, FontWeight.SemiBold),
    Font(R.font.carlito_bold, FontWeight.Bold),
    Font(R.font.carlito_italic, FontWeight.Normal, androidx.compose.ui.text.font.FontStyle.Italic),
)
/** Headings, titles and buttons: Nunito, rounded, in its 500 to 700 weights. */
val Serif = FontFamily(
    Font(R.font.nunito_medium, FontWeight.Normal),
    Font(R.font.nunito_medium, FontWeight.Medium),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
)

/**
 * The name only: lowercase "dore" in Pacifico (SIL OFL, docs/third-party/Pacifico-OFL.txt), subset to
 * printable ASCII. Brand name and logo only, never body text. design/tokens.json font.wordmark.
 */
val WordmarkFont = FontFamily(Font(R.font.wordmark, FontWeight.Normal))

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

/** The few text sizes the app uses, by role. */
object Type {
    // Scale (sp): 12 · 14 · 16 · 20 · 28 · 40 · 56. Body leading 1.5, display 1.1 to 1.2.
    /** Screen titles and the greeting: Nunito Bold, large. */
    val display = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp)
    /** Sheet and page titles. */
    val title = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp)
    /** Small caps labels over groups ("RECENT", "STACKS"): tracked out (+0.08 em). */
    val overline = TextStyle(fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
}

private val typography = Typography().let { t ->
    // Tabular figures, so amounts and dates line up.
    fun TextStyle.sans() = copy(fontFamily = Sans, fontFeatureSettings = "tnum")
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = Serif), displayMedium = t.displayMedium.copy(fontFamily = Serif),
        displaySmall = t.displaySmall.copy(fontFamily = Serif), headlineLarge = t.headlineLarge.copy(fontFamily = Serif),
        headlineMedium = t.headlineMedium.copy(fontFamily = Serif), headlineSmall = t.headlineSmall.copy(fontFamily = Serif),
        titleLarge = t.titleLarge.copy(fontFamily = Serif, fontWeight = FontWeight.Bold), titleMedium = t.titleMedium.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold), titleSmall = t.titleSmall.sans(),
        bodyLarge = t.bodyLarge.sans(), bodyMedium = t.bodyMedium.sans(), bodySmall = t.bodySmall.sans(),
        // Buttons read their label from labelLarge.
        labelLarge = t.labelLarge.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold), labelMedium = t.labelMedium.sans(), labelSmall = t.labelSmall.sans(),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(24.dp), // never above 24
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
    CompositionLocalProvider(LocalReduceMotion provides reduce) {
        MaterialTheme(colorScheme = scheme(palette), shapes = shapes, typography = typography, content = content)
    }
}

/** Fade-and-rise entrance, staggered by [index] (40 ms apart, 320 ms each). Skipped when motion is reduced. */
@Composable
fun Modifier.riseIn(index: Int): Modifier {
    if (LocalReduceMotion.current || index > 10) return this
    val p = remember { Animatable(0f) }
    val lift = with(LocalDensity.current) { 18.dp.toPx() }
    LaunchedEffect(Unit) {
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
