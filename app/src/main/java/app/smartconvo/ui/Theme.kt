package app.smartconvo.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Typography
import app.smartconvo.R
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The app's colours: ink on ivory. Warm neutrals, one ink main button, hairline borders instead of shadows,
 * and quiet, desaturated accents (sand, sage, mist, clay) so nothing shouts. [gold] is the one jewel tone,
 * kept for small marks only (the current place, a live state). Light is the default; dark is a deep ink.
 * Accent tiles (stacks, file types) carry dark text in both.
 */
class Palette(
    val bg: Color, val card: Color, val card2: Color, val textHi: Color, val muted: Color, val bar: Color,
    val line: Color, val pill: Color, val onPill: Color, val yellow: Color, val green: Color, val blue: Color, val pink: Color,
    val danger: Color, val gold: Color, val dark: Boolean,
)

val LightPalette = Palette(
    bg = Color(0xFFF7F5F0), card = Color(0xFFEFECE5), card2 = Color(0xFFE5E1D7), textHi = Color(0xFF17161A),
    muted = Color(0xFF6B6860), bar = Color(0xFFFFFFFF), line = Color(0x1F17161A), pill = Color(0xFF17161A), onPill = Color(0xFFF7F5F0),
    yellow = Color(0xFFEADFC0), green = Color(0xFFD5E2D3), blue = Color(0xFFD6DEE8), pink = Color(0xFFEAD9D6),
    danger = Color(0xFFA8423D), gold = Color(0xFF9C7A3C), dark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF141414), card = Color(0xFF1E1E1D), card2 = Color(0xFF2A2A28), textHi = Color(0xFFF2F0EA),
    muted = Color(0xFF9A978F), bar = Color(0xFF1E1E1D), line = Color(0x1FF2F0EA), pill = Color(0xFFF2F0EA), onPill = Color(0xFF141414),
    yellow = Color(0xFFD9C48A), green = Color(0xFFA8C3AA), blue = Color(0xFFA9BBD3), pink = Color(0xFFD4B2AE),
    danger = Color(0xFFE08A84), gold = Color(0xFFCDAE6E), dark = true,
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
val Accents get() = listOf(Yellow, Green, Blue, Pink)

/** Fast start, soft landing: the easing used for screen and row entrances. */
val Smooth = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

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

/** Text: Inter for everything you read and tap; Instrument Serif only for titles, so the app reads like a
 *  well-set book rather than a form. Both are SIL OFL fonts bundled in res/font (licences in docs/third-party). */
val Sans = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold),
)
val Serif = FontFamily(Font(R.font.display_serif, FontWeight.Normal))

/** The few text sizes the app uses, by role. */
object Type {
    /** Screen titles and the greeting: serif, large, slightly tight. */
    val display = TextStyle(fontFamily = Serif, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.3).sp)
    /** Sheet and page titles. */
    val title = TextStyle(fontFamily = Serif, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp)
    /** Small caps-style labels over groups ("RECENT", "STACKS"). */
    val overline = TextStyle(fontFamily = Sans, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp)
}

private val typography = Typography().let { t ->
    fun TextStyle.sans() = copy(fontFamily = Sans)
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = Serif), displayMedium = t.displayMedium.copy(fontFamily = Serif),
        displaySmall = t.displaySmall.copy(fontFamily = Serif), headlineLarge = t.headlineLarge.copy(fontFamily = Serif),
        headlineMedium = t.headlineMedium.copy(fontFamily = Serif), headlineSmall = t.headlineSmall.copy(fontFamily = Serif),
        titleLarge = t.titleLarge.sans(), titleMedium = t.titleMedium.sans(), titleSmall = t.titleSmall.sans(),
        bodyLarge = t.bodyLarge.sans(), bodyMedium = t.bodyMedium.sans(), bodySmall = t.bodySmall.sans(),
        labelLarge = t.labelLarge.sans(), labelMedium = t.labelMedium.sans(), labelSmall = t.labelSmall.sans(),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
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
