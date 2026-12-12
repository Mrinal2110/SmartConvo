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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The app's colours. Light is the default look: white space, soft grey surfaces and a dark accent for the
 * main action. Dark follows the phone's setting. Accent tiles (folders, file types) carry dark text in both.
 */
class Palette(
    val bg: Color, val card: Color, val card2: Color, val textHi: Color, val muted: Color, val bar: Color,
    val pill: Color, val onPill: Color, val yellow: Color, val green: Color, val blue: Color, val pink: Color,
    val danger: Color, val dark: Boolean,
)

val LightPalette = Palette(
    bg = Color(0xFFFFFFFF), card = Color(0xFFF4F4F5), card2 = Color(0xFFEDEDEF), textHi = Color(0xFF111113),
    muted = Color(0xFF8E8E93), bar = Color(0xFFFFFFFF), pill = Color(0xFF1C1C1E), onPill = Color(0xFFFFFFFF),
    yellow = Color(0xFFF6E3A1), green = Color(0xFFC3E9D7), blue = Color(0xFFCADCF6), pink = Color(0xFFF5D3E3),
    danger = Color(0xFFE5484D), dark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF121214), card = Color(0xFF1F1F23), card2 = Color(0xFF2A2A2E), textHi = Color(0xFFFAFAFA),
    muted = Color(0xFF8A8A93), bar = Color(0xFF161618), pill = Color(0xFFF4F4F5), onPill = Color(0xFF111111),
    yellow = Color(0xFFF1D97C), green = Color(0xFF8FDDBF), blue = Color(0xFF8DB8F2), pink = Color(0xFFF2B8D5),
    danger = Color(0xFFFF6B6B), dark = true,
)

/** The palette in use; set by [SmartConvoTheme] from the phone's light/dark setting (a change recreates the screen). */
internal object Colors { var p: Palette = LightPalette }

val Bg get() = Colors.p.bg
val Card get() = Colors.p.card
val Card2 get() = Colors.p.card2
val TextHi get() = Colors.p.textHi
val Muted get() = Colors.p.muted
val Bar get() = Colors.p.bar
val Pill get() = Colors.p.pill
val OnPill get() = Colors.p.onPill
/** Text and icons on an accent tile: dark in both themes, since accents are light pastels. */
val OnAccent = Color(0xFF111111)
val Yellow get() = Colors.p.yellow
val Green get() = Colors.p.green
val Blue get() = Colors.p.blue
val Pink get() = Colors.p.pink
val Danger get() = Colors.p.danger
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
    outline = p.card2, outlineVariant = p.card2,
    error = p.danger,
)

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
fun SmartConvoTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduce = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val palette = if (isSystemInDarkTheme()) DarkPalette else LightPalette
    Colors.p = palette
    CompositionLocalProvider(LocalReduceMotion provides reduce) {
        MaterialTheme(colorScheme = scheme(palette), shapes = shapes, content = content)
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
