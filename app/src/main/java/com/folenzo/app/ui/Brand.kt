package com.folenzo.app.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The app's name and logo, in one place. Admins change them in the panel (App > Name and logo). The server sends them with Home's
 * look, and the phone keeps them, so they are right without internet and before anyone signs in. A phone that never heard from the
 * server shows the ones built in here, the same as cloud/smartcloud/communities/brand.py.
 *
 * Two drawings (Bru, 25 Dec): [symbol] is the app's icon and stands only where the icon is shown; [word] is the name in its own
 * letters, for the top of the pages. Without a [word] the name is plain text.
 *
 * What Android itself shows (the name and icon on the home screen, the notification icon) comes with the build: strings.xml,
 * mipmap/ic_app, drawable/ic_notification.
 */
object Brand {
    /** A name with its drawings as the server writes them: the size, and the outline. */
    data class Look(val name: String, val view: String, val path: String, val wordView: String, val wordPath: String)

    /** A drawing ready to be drawn: its outline, where it starts and how big it is. */
    class Logo(val path: Path, val x: Float, val y: Float, val width: Float, val height: Float)

    internal val BUILT_IN = Look(
        "folenzo", "0 0 96 96",
        "M7.98 10.69L19.34 10.69L19.34 0L66.51 0L88.02 21.35L88.02 85.39L76.7 85.39L76.7 96L7.98 96ZM13.37 16L19.34 16L19.34 28.02L24.64 28.02L24.64 5.22L62.69 5.22L62.69 25.28L82.67 25.28L82.67 80L24.64 80L24.64 73.45L19.34 73.45L19.34 85.39L71.4 85.39L71.4 90.69L13.37 90.69ZM68.08 8.95L79.19 19.9L68.08 19.9ZM19.34 32L54.2 32L46.49 39.96L27.88 39.96L27.88 48L39.98 48L35.92 52.23L39.73 55.96L27.88 55.96L27.88 69.39L19.34 69.39ZM50.84 42.86L53.41 45.6L46.78 52.23L53.41 58.86L50.84 61.68L41.47 52.23ZM61.37 39.67L65.22 39.67L57.97 64.75L54.2 64.75ZM68.46 42.86L77.95 52.23L68.46 61.68L65.97 58.86L72.56 52.23L65.97 45.6Z",
        "0 0 407.41 96",
        "M9.89 15.9L25.41 0L25.41 15.9ZM25.41 0L39.55 0L39.55 12.89L31.42 12.89ZM9.89 15.9L25.41 28.79L39.05 28.79L39.05 40.43L25.41 40.43L25.41 94.12L9.89 94.12L9.89 40.43L0 40.43L0 28.79L9.89 28.79ZM75.54 27.04C94.03 27.04 108.02 41.17 108.02 61.71C108.02 81.67 94.03 95.87 75.54 95.87C56.54 95.87 42.81 81.67 42.81 61.71C42.81 41.17 56.54 27.04 75.54 27.04ZM75.54 39.3C87.22 39.3 91.99 50.62 91.99 61.52C91.99 72.41 87.22 83.55 75.54 83.55C63.04 83.55 58.7 72.41 58.7 61.52C58.7 50.62 63.04 39.3 75.54 39.3ZM117.53 15.9L133.17 0.13L133.17 15.9ZM117.53 15.9L133.17 28.79L133.17 94.12L117.53 94.12ZM206.14 65.52L158.77 65.52C159.58 76.54 164.9 83.73 177.73 83.73C183.18 83.73 187.62 79.42 190.06 75.16L204.83 75.16C201.51 88.37 190.12 95.87 175.1 95.87C159.08 95.87 143.06 84.23 143.06 61.83C143.06 39.24 159.08 27.04 173.98 27.04C193.5 27.04 206.14 39.24 206.14 65.52ZM158.77 55.2L190 55.2C189.56 46.25 184.62 38.99 174.92 38.99C164.9 38.99 160.21 46.25 158.77 55.2ZM215.66 28.79L230.8 28.79L230.8 38.49C236.06 30.1 243.94 27.04 250.45 27.04C263.53 27.04 273.17 34.61 273.17 51.5L273.17 94.12L257.71 94.12L257.71 53.32C257.71 46.69 253.71 40.37 246.32 40.37C237.25 40.37 231.24 46.31 231.24 57.2L231.24 94.12L215.66 94.12ZM285.25 28.79L335.56 28.79L335.56 40.8L301.71 81.23L337.06 81.23L337.06 94.12L282.87 94.12L282.87 82.36L317.04 41.43L285.25 41.43ZM375.24 27.04C393.23 27.04 407.41 40.92 407.41 61.71C407.41 81.61 393.23 96 375.24 96C356.12 96 342.2 81.61 342.2 61.71C342.2 40.92 356.12 27.04 375.24 27.04ZM375.24 39.24C386.3 39.24 391.51 50.37 391.51 61.64C391.51 72.54 386.3 83.55 375.24 83.55C362.68 83.55 358.03 72.54 358.03 61.64C358.03 50.37 362.68 39.24 375.24 39.24Z",
    )

    var name by mutableStateOf(BUILT_IN.name); private set
    var symbol by mutableStateOf(read(BUILT_IN.view, BUILT_IN.path)!!); private set
    var word by mutableStateOf(read(BUILT_IN.wordView, BUILT_IN.wordPath)); private set
    private var app: Context? = null
    private val prefs get() = app?.getSharedPreferences("brand", Context.MODE_PRIVATE)

    fun init(context: Context) {
        app = context.applicationContext
        prefs?.run { show(Look(getString("name", null) ?: return, getString("view", null) ?: return, getString("path", null) ?: return, getString("word_view", "")!!, getString("word_path", "")!!)) }
    }

    /** What the server says now. Something this phone can't show changes nothing. */
    fun take(l: Look) {
        if (show(l)) prefs?.edit()?.putString("name", l.name)?.putString("view", l.view)?.putString("path", l.path)?.putString("word_view", l.wordView)?.putString("word_path", l.wordPath)?.apply()
    }

    private fun show(l: Look): Boolean {
        if (l.name.isBlank() || l.name.length > 20) return false
        val s = read(l.view, l.path) ?: return false
        name = l.name; symbol = s
        word = read(l.wordView, l.wordPath)
        return true
    }

    private fun read(view: String, path: String): Logo? = if (path.length > 12_000) null else runCatching {
        val (x, y, w, h) = view.split(" ").map { it.toFloat() }
        val p = PathParser().parsePathString(path).toPath().apply { fillType = PathFillType.EvenOdd }
        Logo(p, x, y, w, h).takeIf { w > 0 && h > 0 && !p.getBounds().isEmpty }
    }.getOrNull()
}

/** A drawing as large as fits, in the middle. */
private fun DrawScope.draw(l: Brand.Logo, color: Color) {
    val k = minOf(size.width / l.width, size.height / l.height)
    withTransform({ translate((size.width - l.width * k) / 2f, (size.height - l.height * k) / 2f); scale(k, k, Offset.Zero); translate(-l.x, -l.y) }) { drawPath(l.path, color) }
}

/** The app's icon, drawn: only where the app shows its own icon. */
@Composable
fun BrandSymbol(sizeDp: Float, color: Color, modifier: Modifier = Modifier) {
    val l = Brand.symbol
    Canvas(modifier.size(sizeDp.dp)) { draw(l, color) }
}

/**
 * The name in its own letters, black or white with the theme, [heightDp] tall from the top of the f to the foot of the letters. It gets
 * smaller where there is less room. Without a drawing it is plain text. [says]: what a screen reader says.
 */
@Composable
fun BrandMark(heightDp: Float, modifier: Modifier = Modifier, color: Color = TextHi, says: String = Brand.name) {
    val l = Brand.word
    val named = modifier.semantics { contentDescription = says }
    if (l != null) Canvas(named.height(heightDp.dp).aspectRatio(l.width / l.height, matchHeightConstraintsFirst = true)) { draw(l, color) }
    else BasicText(
        Brand.name, named, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, color = color, letterSpacing = (-0.03f).em),
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = (heightDp * 1.05f).sp, stepSize = 1.sp),
    )
}

/** The name at the top of Home, You and Community (Bru, 25 Dec). [place]: the page, for a screen reader. */
@Composable
internal fun BrandTitle(place: String?, modifier: Modifier = Modifier) =
    BrandMark(22f, modifier.semantics { heading() }, says = listOfNotNull(Brand.name, place).joinToString(", "))
