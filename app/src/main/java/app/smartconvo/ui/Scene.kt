package app.smartconvo.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import java.util.Calendar

/** The four panoramas of Bru's Nocturne kit (Assets/Art/lake.png, split into quarters), by the phone's clock. */
internal enum class Hour(val art: Int, val bias: Float, val driftMs: Int, val greeting: String) {
    MORNING(R.drawable.scene_morning, 0f, 22_000, "Good morning"),
    AFTERNOON(R.drawable.scene_afternoon, -0.22f, 16_000, "Good afternoon"),
    EVENING(R.drawable.scene_evening, 0f, 22_000, "Good evening"),
    NIGHT(R.drawable.scene_night, -0.3f, 22_000, "Good night"),
    ;
    companion object {
        fun now(): Hour = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> MORNING; in 12..16 -> AFTERNOON; in 17..20 -> EVENING; else -> NIGHT
        }
    }
}

/**
 * Home's panorama (kit screen 01): the lake, canoe and mountains stay still; only the sky drifts about 19 units
 * over 16 to 22 seconds, easing in and out, and the picture fades softly into the page at the bottom. Reduce
 * motion freezes it. Decorative: screen readers skip it.
 */
@Composable
internal fun Scene(hour: Hour, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val drift = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "sky")
        val v by t.animateFloat(-0.5f, 0.5f, infiniteRepeatable(tween(hour.driftMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "drift")
        v
    }
    val px = with(LocalDensity.current) { 19.dp.toPx() }
    val bg = Bg
    val align = remember(hour) { BiasAlignment(hour.bias, 0f) }
    Box(modifier.clipToBounds().clearAndSetSemantics {}) {
        val art = painterResource(hour.art)
        Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = align)
        // The sky only: the same picture, a little larger, shifted sideways and masked to the top third.
        if (!reduce) Image(
            art, null,
            Modifier.fillMaxSize()
                .graphicsLayer { translationX = drift * px; scaleX = 1.06f; scaleY = 1.06f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f); compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.26f to Color.Black, 0.42f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
            contentScale = ContentScale.Crop, alignment = align,
        )
        // Kit: a light shade under the status bar, clear middle, and a soft fade into the page.
        Box(
            Modifier.fillMaxSize().drawWithContent {
                drawRect(Brush.verticalGradient(0f to Color(0x7A111620), 0.24f to Color.Transparent, 0.70f to Color.Transparent, 1f to bg))
            },
        )
    }
}
