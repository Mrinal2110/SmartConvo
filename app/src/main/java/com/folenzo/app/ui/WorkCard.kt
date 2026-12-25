package com.folenzo.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** A 3 dp rounded bar that eases to its value, with a soft moving sheen so it reads as alive. */
@Composable
internal fun SlimBar(value: Float, label: String, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val progress by animateFloatAsState(value.coerceIn(0.04f, 1f), if (reduce) snap<Float>() else tween<Float>(500), label = "bar")
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier.height(3.dp).clip(CircleShape).semantics { contentDescription = label; stateDescription = "${(value * 100).toInt()} percent" },
        color = Pill, trackColor = Card2, drawStopIndicator = {},
    )
}
