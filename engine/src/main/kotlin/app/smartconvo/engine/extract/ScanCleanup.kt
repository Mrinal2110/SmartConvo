package app.smartconvo.engine.extract

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** A greyscale image, one value per pixel from 0 (black) to 255 (white), row by row. */
class GrayImage(val width: Int, val height: Int, val px: IntArray) {
    init { require(px.size == width * height) }
    operator fun get(x: Int, y: Int) = px[y * width + x]
    /** Share of pixels that look like ink. */
    fun inkShare(): Double = px.count { it < INK }.toDouble() / px.size.coerceAtLeast(1)
    companion object { const val INK = 128 }
}

/**
 * Light clean-up of a scanned or photographed page before OCR, with plain image maths (no model):
 * evens out shadows and uneven light, stretches contrast, straightens a tilted page and crops to the
 * text. The result keeps the offsets needed to place recognised words back on the page.
 */
object ScanCleanup {
    /** [image] is the cleaned page; a pixel (x, y) in it is (x + left, y + top) in the straightened page. */
    class Result(val image: GrayImage, val angleDegrees: Double, val left: Int, val top: Int)

    fun clean(src: GrayImage): Result {
        val flat = stretch(flattenLight(src))
        val angle = skewAngle(flat)
        // skewAngle reports the tilt as rotate() would undo it: rotating by the found angle straightens the page.
        val straight = if (abs(angle) < 0.15) flat else rotate(flat, angle)
        val box = contentBox(straight)
        return Result(crop(straight, box), angle, box[0], box[1])
    }

    /**
     * Divides each pixel by the local paper brightness, so shadows and a dim corner turn white while ink
     * stays dark. Paper brightness = a bright percentile in coarse cells, smoothly interpolated.
     */
    fun flattenLight(img: GrayImage, cell: Int = 48): GrayImage {
        val cw = (img.width + cell - 1) / cell
        val ch = (img.height + cell - 1) / cell
        val bg = FloatArray(cw * ch)
        val hist = IntArray(256)
        for (cy in 0 until ch) for (cx in 0 until cw) {
            hist.fill(0)
            var n = 0
            for (y in cy * cell until minOf(img.height, (cy + 1) * cell)) for (x in cx * cell until minOf(img.width, (cx + 1) * cell)) { hist[img[x, y]]++; n++ }
            // 90th percentile: paper, even in a cell that is mostly text.
            var acc = 0; var v = 255
            for (i in 0..255) { acc += hist[i]; if (acc >= n * 0.9) { v = i; break } }
            bg[cy * cw + cx] = v.coerceAtLeast(40).toFloat()
        }
        val out = IntArray(img.px.size)
        for (y in 0 until img.height) {
            val fy = ((y + 0.5f) / cell - 0.5f).coerceIn(0f, (ch - 1).toFloat())
            val y0 = fy.toInt(); val y1 = minOf(y0 + 1, ch - 1); val ty = fy - y0
            for (x in 0 until img.width) {
                val fx = ((x + 0.5f) / cell - 0.5f).coerceIn(0f, (cw - 1).toFloat())
                val x0 = fx.toInt(); val x1 = minOf(x0 + 1, cw - 1); val tx = fx - x0
                val b = (bg[y0 * cw + x0] * (1 - tx) + bg[y0 * cw + x1] * tx) * (1 - ty) +
                    (bg[y1 * cw + x0] * (1 - tx) + bg[y1 * cw + x1] * tx) * ty
                out[y * img.width + x] = (img[x, y] * 255f / b).roundToInt().coerceIn(0, 255)
            }
        }
        return GrayImage(img.width, img.height, out)
    }

    /** Maps the 1st..99th percentile of brightness to the full range, so faint print gets dark. */
    fun stretch(img: GrayImage): GrayImage {
        val hist = IntArray(256)
        img.px.forEach { hist[it]++ }
        fun pct(p: Double): Int { var acc = 0; for (i in 0..255) { acc += hist[i]; if (acc >= img.px.size * p) return i }; return 255 }
        val lo = pct(0.01); val hi = pct(0.99)
        if (hi - lo < 30) return img
        return GrayImage(img.width, img.height, IntArray(img.px.size) { ((img.px[it] - lo) * 255 / (hi - lo)).coerceIn(0, 255) })
    }

    /**
     * Tilt of the text lines in degrees (positive = lines run downhill to the right). Tries small angles
     * on a reduced image and keeps the one whose row profile is sharpest: straight lines leave empty rows
     * between them.
     */
    fun skewAngle(img: GrayImage, maxDegrees: Double = 8.0): Double {
        val step = maxOf(1, maxOf(img.width, img.height) / 700)
        val pts = ArrayList<Long>()
        for (y in 0 until img.height step step) for (x in 0 until img.width step step) if (img[x, y] < GrayImage.INK) pts += (x.toLong() shl 32) or y.toLong()
        if (pts.size < 50) return 0.0
        fun score(deg: Double): Double {
            val t = tan(Math.toRadians(deg))
            val rows = HashMap<Int, Int>()
            for (p in pts) {
                val x = (p shr 32).toInt(); val y = (p and 0xffffffffL).toInt()
                val r = ((y - x * t) / step).roundToInt()
                rows[r] = (rows[r] ?: 0) + 1
            }
            return rows.values.sumOf { it.toDouble() * it }
        }
        var best = 0.0; var bestScore = score(0.0)
        var a = -maxDegrees
        while (a <= maxDegrees + 1e-9) { val s = score(a); if (s > bestScore * 1.0005) { best = a; bestScore = s }; a += 0.5 }
        var fine = best - 0.5
        val center = best
        while (fine <= center + 0.5 + 1e-9) { val s = score(fine); if (s > bestScore) { best = fine; bestScore = s }; fine += 0.1 }
        return (best * 10).roundToInt() / 10.0
    }

    /** Rotates around the centre by [degrees] (counter-clockwise positive), filling with white. */
    fun rotate(img: GrayImage, degrees: Double): GrayImage {
        val r = Math.toRadians(degrees)
        val c = cos(r); val s = sin(r)
        val cx = img.width / 2.0; val cy = img.height / 2.0
        val out = IntArray(img.px.size)
        for (y in 0 until img.height) for (x in 0 until img.width) {
            val dx = x - cx; val dy = y - cy
            val sx = (cx + dx * c - dy * s).roundToInt()
            val sy = (cy + dx * s + dy * c).roundToInt()
            out[y * img.width + x] = if (sx in 0 until img.width && sy in 0 until img.height) img[sx, sy] else 255
        }
        return GrayImage(img.width, img.height, out)
    }

    /** [left, top, right, bottom) of the text, with a margin; dark borders (table edge, desk) are ignored. */
    fun contentBox(img: GrayImage, margin: Int = 12): IntArray {
        fun inkRow(y: Int): Boolean { var n = 0; for (x in 0 until img.width) if (img[x, y] < GrayImage.INK) n++; return n in 1..(img.width * 0.6).toInt() }
        fun inkCol(x: Int): Boolean { var n = 0; for (y in 0 until img.height) if (img[x, y] < GrayImage.INK) n++; return n in 1..(img.height * 0.6).toInt() }
        val top = (0 until img.height).firstOrNull(::inkRow) ?: return intArrayOf(0, 0, img.width, img.height)
        val bottom = (img.height - 1 downTo 0).first(::inkRow)
        val left = (0 until img.width).first(::inkCol)
        val right = (img.width - 1 downTo 0).first(::inkCol)
        return intArrayOf(
            (left - margin).coerceAtLeast(0), (top - margin).coerceAtLeast(0),
            (right + margin + 1).coerceAtMost(img.width), (bottom + margin + 1).coerceAtMost(img.height),
        )
    }

    fun crop(img: GrayImage, box: IntArray): GrayImage {
        val (l, t, r, b) = box.toList()
        if (l == 0 && t == 0 && r == img.width && b == img.height) return img
        val w = r - l; val h = b - t
        return GrayImage(w, h, IntArray(w * h) { img[l + it % w, t + it / w] })
    }
}
