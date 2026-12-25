package com.folenzo.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * The dock's drop of water (Bru, 22 Dec). Between two places it is two bodies of water with a neck between them: the
 * one being left empties and lags behind, the one ahead fills, and the neck thins and lets go into the new drop. It
 * follows the page under the finger, both ways, so it has no timing of its own.
 *
 * [t] is how far it is from the slot [from] (0) to the slot [to] (1), each a left and a right edge. [squash] is the
 * soft wobble after it lands: above 0 flatter and wider, below 0 taller and narrower.
 */
internal fun Path.waterDrop(from: ClosedFloatingPointRange<Float>, to: ClosedFloatingPointRange<Float>, t: Float, height: Float, squash: Float = 0f) {
    reset()
    val full = height / 2f
    val cy = full
    if (t <= 0.001f || t >= 0.999f) {
        val s = if (t < 0.5f) from else to
        val wide = squash * full * 0.5f; val flat = squash * full * 0.5f
        addRoundRect(RoundRect(Rect(s.start - wide, flat, s.endInclusive + wide, height - flat), CornerRadius(full - flat)))
        return
    }
    val moved = t * t * (3f - 2f * t)
    val behind = t * t * t
    val ahead = 1f - (1f - t) * (1f - t) * (1f - t)
    fun mid(s: ClosedFloatingPointRange<Float>) = (s.start + s.endInclusive) / 2f
    fun flatPart(s: ClosedFloatingPointRange<Float>) = ((s.endInclusive - s.start) / 2f - full).coerceAtLeast(0f)
    val way = mid(to) - mid(from)
    // Each body: its middle, its radius and half of its straight part.
    val x1 = mid(from) + way * behind; val r1 = full * (1f - 0.5f * moved); val w1 = flatPart(from) * (1f - moved)
    val x2 = mid(from) + way * ahead; val r2 = full * (0.5f + 0.5f * moved); val w2 = flatPart(to) * moved
    // Joined one by one, so where they lie over each other stays water and never a hole.
    join { body(x1, cy, r1, w1) }
    join { body(x2, cy, r2, w2) }
    neck(Offset(x1 + w1, cy), r1, Offset(x2 - w2, cy), r2)
}

private fun Path.join(part: Path.() -> Unit) { op(this, Path().apply(part), androidx.compose.ui.graphics.PathOperation.Union) }

private fun Path.body(x: Float, y: Float, r: Float, w: Float) = addRoundRect(RoundRect(Rect(x - w - r, y - r, x + w + r, y + r), CornerRadius(r)))

/** The skin between two round bodies, curved inward the way water holds on to itself. */
private fun Path.neck(a: Offset, ra: Float, b: Offset, rb: Float) {
    val d = hypot(b.x - a.x, b.y - a.y)
    if (d <= abs(ra - rb) + 0.01f) return // one holds the other
    var u1 = 0f; var u2 = 0f
    if (d < ra + rb) {
        u1 = acos(((ra * ra + d * d - rb * rb) / (2f * ra * d)).coerceIn(-1f, 1f))
        u2 = acos(((rb * rb + d * d - ra * ra) / (2f * rb * d)).coerceIn(-1f, 1f))
    }
    val pi = PI.toFloat()
    val way = atan2(b.y - a.y, b.x - a.x)
    val lean = acos(((ra - rb) / d).coerceIn(-1f, 1f))
    val hold = 0.5f
    val a1 = way + u1 + (lean - u1) * hold; val a2 = way - u1 - (lean - u1) * hold
    val b1 = way + pi - u2 - (pi - u2 - lean) * hold; val b2 = way - pi + u2 + (pi - u2 - lean) * hold
    fun at(c: Offset, angle: Float, r: Float) = Offset(c.x + cos(angle) * r, c.y + sin(angle) * r)
    val p1a = at(a, a1, ra); val p2a = at(a, a2, ra); val p1b = at(b, b1, rb); val p2b = at(b, b2, rb)
    val pull = min(hold * 2.4f, hypot(p1a.x - p1b.x, p1a.y - p1b.y) / (ra + rb)) * min(1f, d * 2f / (ra + rb))
    val h1a = at(p1a, a1 - pi / 2f, ra * pull); val h2a = at(p2a, a2 + pi / 2f, ra * pull)
    val h1b = at(p1b, b1 + pi / 2f, rb * pull); val h2b = at(p2b, b2 - pi / 2f, rb * pull)
    join {
        moveTo(p1a.x, p1a.y); cubicTo(h1a.x, h1a.y, h1b.x, h1b.y, p1b.x, p1b.y)
        lineTo(p2b.x, p2b.y); cubicTo(h2b.x, h2b.y, h2a.x, h2a.y, p2a.x, p2a.y); close()
    }
}
