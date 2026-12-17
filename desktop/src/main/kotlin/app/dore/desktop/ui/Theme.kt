package app.dore.desktop.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File

/**
 * dore's look on Windows, read at start-up from design/tokens.json: the same file Android's Theme.kt mirrors,
 * so the two apps can't drift apart. Ink on ivory, hairlines instead of shadows, gold for small marks only.
 */
class Palette(
    val bg: Color, val card: Color, val card2: Color, val textHi: Color, val muted: Color, val bar: Color,
    val line: Color, val pill: Color, val onPill: Color, val sand: Color, val sage: Color, val mist: Color, val clay: Color,
    val danger: Color, val gold: Color, val goldText: Color, val dark: Boolean,
)

object Tokens {
    private val json: JSONObject by lazy {
        JSONObject(Tokens::class.java.getResourceAsStream("/design/tokens.json")!!.use { it.readBytes().decodeToString() })
    }

    /** "#RRGGBB" or "#RRGGBBAA" (the tokens' order) to a Compose colour. */
    fun color(hex: String): Color {
        val h = hex.removePrefix("#")
        val rgb = h.substring(0, 6).toLong(16)
        val a = if (h.length == 8) h.substring(6, 8).toLong(16) else 0xFF
        return Color((a shl 24 or rgb).toInt())
    }

    private fun palette(name: String): Palette {
        val c = json.getJSONObject("color").getJSONObject(name)
        val acc = c.getJSONObject("accent")
        fun k(key: String) = color(c.getString(key))
        return Palette(
            bg = k("canvas"), card = k("surface"), card2 = k("surfaceRaised"), textHi = k("ink"), muted = k("inkMuted"), bar = k("bar"),
            line = k("hairline"), pill = k("primary"), onPill = k("onPrimary"),
            sand = color(acc.getString("sand")), sage = color(acc.getString("sage")), mist = color(acc.getString("mist")), clay = color(acc.getString("clay")),
            danger = k("danger"), gold = k("gold"), goldText = k("goldText"), dark = name == "dark",
        )
    }

    val light by lazy { palette("light") }
    val dark by lazy { palette("dark") }

    /** The bundled wordmark font's file name in the shared font folder, from font.wordmark.file. */
    fun wordmarkFile(): String? = json.optJSONObject("font")?.optJSONObject("wordmark")?.optString("file")?.substringAfterLast('/')?.ifBlank { null }

    fun motion(key: String): Int = json.getJSONObject("motion").getJSONObject("durationMs").getInt(key)
}

val LocalPalette = staticCompositionLocalOf { Tokens.light }
val P: Palette @Composable get() = LocalPalette.current

object Motion {
    val press get() = Tokens.motion("press")
    val hover get() = Tokens.motion("hover")
    val panel get() = Tokens.motion("panel")
    val Ui = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    val Enter = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
}

private fun fontBytes(path: String): ByteArray? = Tokens::class.java.getResourceAsStream("/font/$path")?.use { it.readBytes() }

private fun font(path: String, weight: FontWeight) = fontBytes(path)?.let { Font("dore-$path", it, weight) }

/** Inter for everything read and tapped; Instrument Serif for titles (both SIL OFL, shared with Android). */
val Sans: FontFamily by lazy {
    val fonts = listOfNotNull(
        font("inter_regular.ttf", FontWeight.Normal), font("inter_medium.ttf", FontWeight.Medium),
        font("inter_semibold.ttf", FontWeight.SemiBold), font("inter_semibold.ttf", FontWeight.Bold),
    )
    if (fonts.isEmpty()) FontFamily.SansSerif else FontFamily(fonts)
}
val Serif: FontFamily by lazy { font("display_serif.ttf", FontWeight.Normal)?.let { FontFamily(it) } ?: FontFamily.Serif }

/**
 * The wordmark: plain lowercase "dore" in Calibri. Calibri ships with Windows, so it is read from the system's
 * font folder (not bundled: its licence doesn't allow that). Elsewhere, or if it's missing, the wordmark font
 * named in design/tokens.json (font.wordmark.file, e.g. the OFL look-alike Carlito) is used, then Inter.
 */
val Wordmark: FontFamily by lazy {
    val windowsFonts = File(System.getenv("WINDIR") ?: "C:\\Windows", "Fonts")
    val calibri = File(windowsFonts, "calibri.ttf").takeIf { it.isFile }?.let { Font("dore-calibri", it.readBytes(), FontWeight.Normal) }
    val bundled = Tokens.wordmarkFile()?.let { font(it, FontWeight.Normal) }
    (calibri ?: bundled)?.let { FontFamily(it) } ?: Sans
}

object Type {
    val display get() = TextStyle(fontFamily = Serif, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.8).sp)
    val title get() = TextStyle(fontFamily = Serif, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp)
    val answer get() = TextStyle(fontFamily = Sans, fontSize = 17.sp, lineHeight = 26.sp)
    val body get() = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp)
    val overline get() = TextStyle(fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
    val wordmark get() = TextStyle(fontFamily = Wordmark, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp)
}

private fun scheme(p: Palette) = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.pill, onPrimary = p.onPill, primaryContainer = p.card2, onPrimaryContainer = p.textHi,
    secondary = p.sage, onSecondary = Color(0xFF111111), secondaryContainer = p.card2, onSecondaryContainer = p.textHi,
    background = p.bg, onBackground = p.textHi, surface = p.bg, onSurface = p.textHi,
    surfaceVariant = p.card, onSurfaceVariant = p.muted,
    surfaceContainerLowest = p.card, surfaceContainerLow = p.card, surfaceContainer = p.card,
    surfaceContainerHigh = p.card, surfaceContainerHighest = p.card2,
    outline = p.line, outlineVariant = p.line, error = p.danger,
)

private val typography by lazy {
    val t = Typography()
    fun TextStyle.sans() = copy(fontFamily = Sans, fontFeatureSettings = "tnum")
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
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun DoreTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) Tokens.dark else Tokens.light
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme(p), shapes = shapes, typography = typography, content = content)
    }
}
