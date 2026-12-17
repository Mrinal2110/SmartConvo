package app.smartconvo.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/* Ink on ivory, the DoRe token sheet (design/tokens.json). Gold marks only. */
class Pal(
    val bg: Color, val card: Color, val card2: Color, val text: Color, val muted: Color, val line: Color,
    val gold: Color, val goldText: Color, val danger: Color, val line2: Color,
)

val LightPal = Pal(Color(0xFFFAF8F3), Color(0xFFF3F0E8), Color(0xFFECE8DD), Color(0xFF1C1A17), Color(0xFF5E5D59),
    Color(0x141C1A17), Color(0xFFA8843A), Color(0xFF8A6A2B), Color(0xFFA8423D), Color(0xFF1C1A17))
val DarkPal = Pal(Color(0xFF141414), Color(0xFF1E1E1D), Color(0xFF2A2A28), Color(0xFFF2F0EA), Color(0xFF9A978F),
    Color(0x1AF2F0EA), Color(0xFFCDAE6E), Color(0xFFD8BC80), Color(0xFFE08A84), Color(0xFFF2F0EA))

object P { var p: Pal = LightPal }

val Wordmark = FontFamily(Font(R.font.wordmark, FontWeight.Normal))

@Composable
fun AdminTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) DarkPal else LightPal
    P.p = p
    val scheme = if (dark) darkColorScheme(
        primary = p.text, onPrimary = p.bg, background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text,
        surfaceVariant = p.card, onSurfaceVariant = p.muted, surfaceContainer = p.card, surfaceContainerHigh = p.card2,
        secondaryContainer = p.card2, onSecondaryContainer = p.text, outline = p.muted, outlineVariant = p.line, error = p.danger,
    ) else lightColorScheme(
        primary = p.text, onPrimary = p.bg, background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text,
        surfaceVariant = p.card, onSurfaceVariant = p.muted, surfaceContainer = p.card, surfaceContainerHigh = p.card2,
        secondaryContainer = p.card2, onSecondaryContainer = p.text, outline = p.muted, outlineVariant = p.line, error = p.danger,
    )
    val t = Typography()
    MaterialTheme(colorScheme = scheme, typography = t.copy(
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    ), content = content)
}

/** The lowercase "dore" wordmark in Carlito, with the small "admin" tag. */
@Composable
fun Brand(size: Int = 26) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("dore", style = TextStyle(fontFamily = Wordmark, fontSize = size.sp, color = P.p.text))
        Text("  admin", style = MaterialTheme.typography.labelMedium.copy(color = P.p.goldText, letterSpacing = 1.sp),
            modifier = Modifier.padding(bottom = (size / 6).dp))
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = P.p.card,
        border = BorderStroke(1.dp, P.p.line)) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun Eyebrow(text: String) {
    Text(text.uppercase(Locale.ROOT), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp, color = P.p.muted))
}

@Composable
fun Chip(text: String, strong: Boolean = false, danger: Boolean = false) {
    Box(Modifier.background(if (strong) P.p.text else P.p.card2, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall,
            color = when { strong -> P.p.bg; danger -> P.p.danger; else -> P.p.text })
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = P.p.text, strokeWidth = 2.dp)
    }
}

@Composable
fun ErrorBox(message: String, retry: (() -> Unit)?) {
    Panel {
        Text(message, color = P.p.danger, style = MaterialTheme.typography.bodyMedium)
        if (retry != null) TextButton(onClick = retry) { Text("Try again", color = P.p.text) }
    }
}

@Composable
fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
        Text(text, color = P.p.muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun RowGap(content: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }

/* Formatting. */
private val whenFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())
private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

fun whenText(iso: String?): String = iso?.let { s ->
    runCatching { whenFmt.format(Instant.parse(s).atZone(ZoneId.systemDefault())) }.getOrNull()
        ?: runCatching { whenFmt.format(java.time.OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault())) }.getOrNull()
        ?: s
} ?: "—"

fun dayText(iso: String?): String = iso?.let { runCatching { dayFmt.format(java.time.LocalDate.parse(it.take(10))) }.getOrDefault(it) } ?: "—"

fun count(v: Double?): String = when {
    v == null -> "—"
    v < 0 -> "<5"   // small groups are hidden by the server
    v >= 10_000 -> String.format(Locale.getDefault(), "%,.0f", v)
    v % 1.0 == 0.0 -> v.toLong().toString()
    else -> String.format(Locale.getDefault(), "%.1f", v)
}

fun pct(v: Double?): String = v?.let { String.format(Locale.getDefault(), "%.0f%%", it * 100) } ?: "—"

/** "+12% vs previous period", or null when there is nothing to compare. */
fun change(now: Double?, prev: Double?): String? {
    if (now == null || prev == null || now < 0 || prev <= 0) return null
    val d = (now - prev) / prev * 100
    return String.format(Locale.getDefault(), "%+.0f%% vs previous", d)
}

fun label(code: String): String = code.replace('_', ' ').replace('.', ' ').replaceFirstChar { it.uppercase() }
