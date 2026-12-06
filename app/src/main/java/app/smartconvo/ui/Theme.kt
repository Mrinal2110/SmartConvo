package app.smartconvo.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Calm, light palette: one indigo accent on soft grey-blue surfaces. */
val Indigo = Color(0xFF4353C8)
val Ink = Color(0xFF1B1F33)
val Muted = Color(0xFF6B7085)
val Danger = Color(0xFFC62828)

private val colors = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E6FF),
    onPrimaryContainer = Color(0xFF16205E),
    secondary = Color(0xFF2E7D6B),
    secondaryContainer = Color(0xFFE6EAFA),
    onSecondaryContainer = Color(0xFF1E2457),
    background = Color(0xFFF6F7FB),
    onBackground = Ink,
    surface = Color(0xFFF6F7FB),
    onSurface = Ink,
    surfaceVariant = Color(0xFFEDEFF6),
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFBFE),
    surfaceContainer = Color(0xFFF1F2F8),
    surfaceContainerHigh = Color(0xFFEDEFF6),
    surfaceContainerHighest = Color(0xFFE6E8F1),
    outline = Color(0xFFC9CDDB),
    outlineVariant = Color(0xFFE1E4EE),
    error = Danger,
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SmartConvoTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
