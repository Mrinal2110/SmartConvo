package app.smartconvo.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Launch black from Bru's dore-Launch artwork (design-inputs/launch). */
val LaunchBlack = Color(0xFF0C0C0E)

private val LETTERS = listOf(
    0f to "M68 50V10Q68 6 72 6H101Q105 6 105 10V136H70V124Q59 139 40 139C14 139 0 118 0 89C0 58 19 37 44 37Q60 37 68 50Z",
    3f to "M160 37C193 37 212 58 212 88C212 118 191 139 159 139C126 139 107 118 107 88C107 58 128 37 160 37Z",
    6f to "M216 40H251V59Q260 36 285 38L285 73C261 71 253 82 253 103V136H216Z",
    9f to "M386 96H321Q323 114 341 114Q353 114 360 104L385 116Q371 139 338 139C304 139 284 119 284 88C284 59 305 37 337 37Q389 37 386 96ZM321 77H352Q351 61 337 61Q324 61 321 77Z",
)

/**
 * The launch wordmark "dore." with eyes that glance left, right and blink, drawn from design-inputs/launch/dore.svg
 * (450 x 149, skewed -8 degrees) with the same 2.4 s loop. The pupils cut through the white letters. Still when
 * reduce motion is on.
 */
@Composable
fun LaunchMark(modifier: Modifier = Modifier, color: Color = Color.White) {
    val paths = remember {
        LETTERS.map { (dx, d) ->
            PathParser().parsePathString(d).toPath().apply { fillType = PathFillType.EvenOdd; translate(Offset(dx, 0f)) }
        }
    }
    val still = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "eyes")
    val ease = CubicBezierEasing(.38f, 0f, .22f, 1f)
    val spec = { values: List<Pair<Float, Float>> ->
        infiniteRepeatable<Float>(keyframes {
            durationMillis = 2400
            values.forEach { (at, v) -> v at (at * 2400).toInt() using ease }
        }, RepeatMode.Restart)
    }
    val x by t.animateFloat(0f, 0f, spec(listOf(0f to 0f, .07f to 0f, .14f to -12f, .27f to -12f, .38f to 11f, .53f to 11f, .62f to 0f, 1f to 0f)), label = "x")
    val y by t.animateFloat(0f, 0f, spec(listOf(0f to 0f, .07f to 0f, .14f to -2f, .27f to -2f, .38f to -3f, .53f to -3f, .62f to 0f, .67f to 0f, .71f to 3f, .77f to 0f, 1f to 0f)), label = "y")
    val sy by t.animateFloat(1f, 1f, spec(listOf(0f to 1f, .67f to 1f, .71f to .095f, .77f to 1f, 1f to 1f)), label = "blink")
    val sx by t.animateFloat(1f, 1f, spec(listOf(0f to 1f, .67f to 1f, .71f to 1.11f, .77f to 1f, 1f to 1f)), label = "blinkw")
    Canvas(
        modifier.aspectRatio(450f / 149f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .semantics { contentDescription = "dore" },
    ) {
        val k = size.width / 450f
        scale(k, k, pivot = Offset.Zero) {
            withTransform({
                translate(20f, 0f)
                transform(Matrix().apply { values[Matrix.SkewX] = -0.1405f }) // skewX(-8deg): tan(-8deg)
            }) {
                paths.forEach { drawPath(it, color) }
                drawCircle(color, radius = 19f, center = Offset(420f, 119f)) // the full stop
                listOf(57f, 167f).forEach { cx ->
                    val px = if (still) 0f else x; val py = if (still) 0f else y
                    val w = 25f * (if (still) 1f else sx); val h = 48f * (if (still) 1f else sy)
                    drawRoundRect(
                        Color.Black, topLeft = Offset(cx + px - w / 2f + 0.5f, 88f + py - h / 2f), size = Size(w, h),
                        cornerRadius = CornerRadius(12.5f * (w / 25f), minOf(12.5f, h / 2f)), blendMode = BlendMode.Clear,
                    )
                }
            }
        }
    }
}
