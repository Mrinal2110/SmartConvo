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

// DoRe token sheet (light): ivory canvas, ink about 16:1, warm greys, an 8% ink hairline, and gold for
// marks only (3.3:1); goldText (about 6:1) is the gold that may carry words.
val LightPalette = Palette(
    bg = Color(0xFFFAF8F3), card = Color(0xFFF3F0E8), card2 = Color(0xFFECE8DD), textHi = Color(0xFF1C1A17),
    muted = Color(0xFF5E5D59), bar = Color(0xFFFFFDF8), line = Color(0x141C1A17), pill = Color(0xFF1C1A17), onPill = Color(0xFFFAF8F3),
    yellow = Color(0xFFEADFC0), green = Color(0xFFD5E2D3), blue = Color(0xFFD6DEE8), pink = Color(0xFFEAD9D6),
    danger = Color(0xFFA8423D), gold = Color(0xFFA8843A), goldText = Color(0xFF8A6A2B), dark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF000000), card = Color(0xFF1E1E1D), card2 = Color(0xFF2A2A28), textHi = Color(0xFFF2F0EA),
    muted = Color(0xFF9A978F), bar = Color(0xFF000000), line = Color(0x1AF2F0EA), pill = Color(0xFFF2F0EA), onPill = Color(0xFF000000),
    yellow = Color(0xFFD9C48A), green = Color(0xFFA8C3AA), blue = Color(0xFFA9BBD3), pink = Color(0xFFD4B2AE),
    danger = Color(0xFFE08A84), gold = Color(0xFFCDAE6E), goldText = Color(0xFFD8BC80), dark = true,
)

/** The palette in use; set by [SmartConvoTheme] from the phone's light/dark setting (a change recreates the screen). */
internal object Colors { var p: Palette = LightPalette }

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

/** The wordmark: "dore", ink colour. [sizeSp] 26 in headers, 56 on sign-in. */
@androidx.compose.runtime.Composable
fun Wordmark(sizeSp: Float, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    androidx.compose.material3.Text(
        "dore", modifier.semantics { contentDescription = "dore" },
        style = androidx.compose.ui.text.TextStyle(fontFamily = WordmarkFont, fontSize = sizeSp.sp, lineHeight = (sizeSp * 1.2f).sp, color = TextHi),
    )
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
    Colors.p = palette
    CompositionLocalProvider(LocalReduceMotion provides reduce) {
        MaterialTheme(colorScheme = scheme(palette), shapes = shapes, typography = typography, content = content)
    }
}

/** Fade-and-rise entrance, staggered by [index] (60 ms apart). Skipped when motion is reduced. */
@Composable
fun Modifier.riseIn(index: Int): Modifier {
    if (LocalReduceMotion.current || index > 10) return this
    val p = remember { Animatable(0f) }
    val lift = with(LocalDensity.current) { 18.dp.toPx() }
    LaunchedEffect(Unit) {
        delay(80L + index * 60L)
        p.animateTo(1f, tween(520, easing = Smooth))
    }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * lift }
}

/** A full screen in the back stack (was a dialog): the page colour under it, back handled by the navigation. */
@androidx.compose.runtime.Composable
internal fun FullScreen(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Bg)) { content() }
}
