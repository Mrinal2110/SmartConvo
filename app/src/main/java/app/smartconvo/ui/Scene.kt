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

