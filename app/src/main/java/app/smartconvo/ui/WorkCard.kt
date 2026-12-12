package app.smartconvo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * While documents are added: one slim animated bar for the whole batch, nothing else (no step labels). The file is
 * usable as soon as its text is in; scanned pages carry on in the background with a bar on the document's own row.
 */
@Composable
internal fun WorkCard(vm: AppViewModel, modifier: Modifier = Modifier) {
    val batch = vm.imports.drop(vm.batchStart)
    val importing = batch.any { it.ok == null }
    val preparing = !importing && vm.searchStatus?.startsWith("Preparing") == true
    // The bar's slot is always there, so nothing below it moves when it appears or goes.
    Box(modifier.fillMaxWidth().height(11.dp)) { AnimatedVisibility(importing || preparing, Modifier.fillMaxWidth(), enter = fadeIn(), exit = fadeOut()) {
        val stages = ImportStage.entries.size
        val target = if (importing) {
            batch.sumOf { s -> (if (s.ok != null) 1f else (s.stage.ordinal + s.step) / stages).toDouble() }.toFloat() / batch.size.coerceAtLeast(1)
        } else Regex("(\\d+) of (\\d+)").find(vm.searchStatus.orEmpty())?.destructured?.let { (a, b) -> a.toFloat() / b.toFloat().coerceAtLeast(1f) } ?: 0f
        SlimBar(target, if (importing) "Adding documents" else "Preparing meaning search", Modifier.fillMaxWidth().padding(vertical = 4.dp))
    } }
}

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
