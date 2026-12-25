package com.folenzo.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

/** Launch black from Bru's folenzo-Launch artwork (design-inputs/launch). */
val LaunchBlack = Color(0xFF0C0C0E)

/**
 * While the app opens: the name in its own letters, with the 2.4 s loop of the "folenzo." launch art. Its eyes sat in the letters d and o,
 * which another name doesn't have, so the name itself glances left and right and blinks. Still when reduce motion is on.
 */
@Composable
fun LaunchMark(modifier: Modifier = Modifier, color: Color = Color.White) {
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
    BrandMark(
        44f, modifier.graphicsLayer { if (!still) { translationX = x / 2f * density; translationY = y / 2f * density; scaleX = sx; scaleY = sy } }, color,
    )
}
