package app.smartconvo.communities

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.smartconvo.R
import app.smartconvo.ui.LocalReduceMotion
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** One file: where it lies on a phone 390 wide, its width, and how far it is turned. */
private class Drifting(val picture: Int, val x: Float, val y: Float, val width: Float, val turn: Float) {
    val height = width * 1.334f
    var push by mutableStateOf(Offset.Zero) // away from the finger
}

/** Sign in: five files drift slowly above the words and lean away from a finger. Drawn for dore; none is anybody's. */
@Composable
internal fun DriftingFiles(scale: Float, modifier: Modifier = Modifier) {
    val files = remember {
        listOf(
            Drifting(R.drawable.card_boat, 26f, 74f, 112f, -9f), Drifting(R.drawable.card_cat, 226f, 58f, 120f, 7f),
            Drifting(R.drawable.card_tea, 128f, 206f, 116f, 3f), Drifting(R.drawable.card_seven, 20f, 268f, 88f, 11f),
            Drifting(R.drawable.card_rings, 270f, 250f, 94f, -7f),
        )
    }
    var finger by remember { mutableStateOf<Offset?>(null) } // in the same points as the files
    var seconds by remember { mutableFloatStateOf(0f) }
    val still = LocalReduceMotion.current
    if (!still) LaunchedEffect(files) {
        val start = withFrameNanos { it }
        var last = start
        while (true) withFrameNanos { now ->
            val step = 1f - exp(-6f * ((now - last) / 1e9f).coerceIn(0f, 0.05f))
            last = now
            seconds = (now - start) / 1e9f
            for (f in files) f.push += (f.awayFrom(finger) - f.push) * step
        }
    }
    Box(
        modifier.clearAndSetSemantics {}.then(
            if (still) Modifier else Modifier.pointerInput(scale) {
                awaitEachGesture {
                    val unit = scale * density
                    finger = awaitFirstDown(requireUnconsumed = false).position / unit
                    do { val e = awaitPointerEvent(); e.changes.firstOrNull { it.pressed }?.let { finger = it.position / unit } } while (e.changes.any { it.pressed })
                    finger = null
                }
            },
        ),
    ) {
        files.forEachIndexed { i, f ->
            val shape = RoundedCornerShape((9 * scale).dp)
            Image(
                painterResource(f.picture), null, contentScale = ContentScale.Crop,
                modifier = Modifier.offset((f.x * scale).dp, (f.y * scale).dp).size((f.width * scale).dp, (f.height * scale).dp).graphicsLayer {
                    val angle = seconds * 0.42f + i * 1.9f
                    val ease = (seconds / 1.5f).coerceAtMost(1f)
                    translationX = (f.push.x + sin(angle) * 5f * ease) * scale * density
                    translationY = (f.push.y + sin(angle * 0.8f + 1f) * 7f * ease) * scale * density
                    rotationZ = f.turn + sin(angle * 0.7f + i) * 1.8f * ease + f.push.x * 0.09f
                    shadowElevation = 10.dp.toPx(); this.shape = shape; clip = true
                }.border(1.dp, Color.Black.copy(alpha = 0.08f), shape),
            )
        }
    }
}

private fun Drifting.awayFrom(finger: Offset?): Offset {
    if (finger == null) return Offset.Zero
    val gap = Offset(x + width / 2, y + height / 2) - finger
    val far = hypot(gap.x, gap.y).coerceAtLeast(1f)
    return gap / far * ((1f - far / 190f).coerceAtLeast(0f) * 34f)
}
