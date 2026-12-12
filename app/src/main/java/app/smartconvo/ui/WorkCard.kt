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
 * The progress card shown while documents are added (upload, read pages, scan text, index) and while meaning
 * search is being prepared. One bar for the whole batch; the line under it says what is happening now;
 * Details lists the named steps of the current file and where every other file is.
 */
@Composable
internal fun WorkCard(vm: AppViewModel, modifier: Modifier = Modifier) {
    val batch = vm.imports.drop(vm.batchStart)
    val importing = batch.any { it.ok == null }
    val preparing = !importing && vm.searchStatus?.startsWith("Preparing") == true
    AnimatedVisibility(importing || preparing, modifier, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        var open by remember { mutableStateOf(false) }
        val current = batch.firstOrNull { it.ok == null }
        val stages = ImportStage.entries.size
        val target = if (importing) {
            batch.sumOf { s -> (if (s.ok != null) 1f else (s.stage.ordinal + s.step) / stages).toDouble() }.toFloat() / batch.size.coerceAtLeast(1)
        } else Regex("(\\d+) of (\\d+)").find(vm.searchStatus.orEmpty())?.destructured?.let { (a, b) -> a.toFloat() / b.toFloat().coerceAtLeast(1f) } ?: 0f
        val reduce = LocalReduceMotion.current
        val progress by animateFloatAsState(target.coerceIn(0.03f, 1f), if (reduce) snap<Float>() else tween<Float>(400), label = "work")
        val title = if (current != null) current.stage.working + "…" else "Preparing meaning search…"
        val now = when {
            current == null -> vm.searchStatus.orEmpty().substringAfter(": ", "").ifBlank { null }
            current.stepNote != null -> current.stepNote
            else -> "Step ${current.stage.ordinal + 1} of $stages"
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Bar).border(1.dp, Line, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics(mergeDescendants = true) { stateDescription = "${(target * 100).toInt()} percent" },
        ) {
            Text(title, fontSize = 15.sp, color = Muted)
            if (current != null) Text(
                displayTitle(current.name) + if (batch.size > 1) " · ${batch.indexOf(current) + 1} of ${batch.size}" else "",
                fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = Pill, trackColor = Card2, drawStopIndicator = {},
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(now.orEmpty(), fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
                if (importing) Row(
                    Modifier.clip(CircleShape).clickable { open = !open }
                        .semantics { role = Role.Button; contentDescription = if (open) "Hide details" else "Show details" }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Details", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp), tint = TextHi)
                }
            }
            AnimatedVisibility(open && importing) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    current?.let { c -> ImportStage.entries.forEach { s -> StepRow(s.title, stepState(c, s)) } }
                    val others = batch.filter { it !== current }
                    if (others.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        others.forEach { o ->
                            StepRow(displayTitle(o.name), when (o.ok) { true -> Step.DONE; false -> Step.FAILED; null -> Step.WAITING }, note = when (o.ok) {
                                true -> "Added"; false -> "Not added"; null -> "Waiting"
                            })
                        }
                    }
                }
            }
        }
    }
}

private enum class Step { DONE, NOW, WAITING, SKIPPED, FAILED }

/** Scanning happens only for pages without a text layer: once a file is past it without scanning, it shows as skipped. */
private fun stepState(c: ImportStatus, s: ImportStage): Step = when {
    s == c.stage -> Step.NOW
    s.ordinal < c.stage.ordinal -> if (s == ImportStage.SCAN && !c.scanned) Step.SKIPPED else Step.DONE
    else -> Step.WAITING
}

@Composable
private fun StepRow(label: String, state: Step, note: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(18.dp).clip(CircleShape).background(if (state == Step.DONE || state == Step.NOW) Pill else Card2),
            contentAlignment = Alignment.Center,
        ) {
            when (state) {
                Step.DONE -> Icon(Icons.Default.Check, null, Modifier.size(12.dp), tint = OnPill)
                Step.FAILED -> Icon(Icons.Default.Close, null, Modifier.size(12.dp), tint = Danger)
                Step.NOW -> Box(Modifier.size(6.dp).clip(CircleShape).background(OnPill))
                else -> {}
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            color = if (state == Step.WAITING || state == Step.SKIPPED) Muted else TextHi,
            fontWeight = if (state == Step.NOW) FontWeight.Medium else FontWeight.Normal,
        )
        val tail = note ?: when (state) { Step.SKIPPED -> "Not needed"; else -> null }
        tail?.let { Text(it, fontSize = 13.sp, color = Muted) }
    }
}
