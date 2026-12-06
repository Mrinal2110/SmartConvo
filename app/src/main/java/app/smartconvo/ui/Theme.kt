package app.smartconvo.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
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

// Dark, layered palette with four bright accents for folders and file types.
val Bg = Color(0xFF121214)
val Card = Color(0xFF1F1F23)
val Card2 = Color(0xFF2A2A2E)
val TextHi = Color(0xFFFAFAFA)
val Muted = Color(0xFF8A8A93)
val Bar = Color(0xFF161618)
val Pill = Color(0xFFF4F4F5)
val OnPill = Color(0xFF111111)
val Yellow = Color(0xFFF7D64A)
val Green = Color(0xFF6EE7B7)
val Blue = Color(0xFF60A5FA)
val Pink = Color(0xFFF9A8D4)
val Danger = Color(0xFFFF6B6B)
val Accents = listOf(Yellow, Green, Blue, Pink)

/** Fast start, soft landing: the easing used for screen and row entrances. */
val Smooth = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val colors = darkColorScheme(
    primary = Pill, onPrimary = OnPill,
    primaryContainer = Card2, onPrimaryContainer = TextHi,
    secondary = Green, onSecondary = OnPill,
    secondaryContainer = Card2, onSecondaryContainer = TextHi,
    background = Bg, onBackground = TextHi,
    surface = Bg, onSurface = TextHi,
    surfaceVariant = Card, onSurfaceVariant = Muted,
    surfaceContainerLowest = Card, surfaceContainerLow = Card, surfaceContainer = Card,
    surfaceContainerHigh = Card, surfaceContainerHighest = Card2,
    outline = Card2, outlineVariant = Card2,
    error = Danger,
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
    CompositionLocalProvider(LocalReduceMotion provides reduce) {
        MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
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
