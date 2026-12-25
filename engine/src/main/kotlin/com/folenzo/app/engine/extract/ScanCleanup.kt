package com.folenzo.app.engine.extract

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
    class Result(val image: GrayImage, val angleDegrees: Double, val left: Int, val top: Int, val flattened: Boolean = false)

    fun clean(src: GrayImage): Result {
        // A photo of a page on a desk: pull the page's four corners out to a flat rectangle first,
        // while the desk is still darker than the paper (shadow clean-up would whiten it).
        val quad = pageCorners(src)
        val page = if (quad != null) warp(src, quad) else src
        val flat = stretch(flattenLight(page))
        val angle = skewAngle(flat)
        // skewAngle reports the tilt as rotate() would undo it: rotating by the found angle straightens the page.
        val straight = if (abs(angle) < 0.15) flat else rotate(flat, angle)
        val box = contentBox(straight)
        return Result(crop(straight, box), angle, box[0], box[1], quad != null)
    }

    /**
     * Corners of a photographed page (top-left, top-right, bottom-right, bottom-left as x,y pairs in [img]
     * pixels), or null when the image is already just the page. The page = the largest bright patch on a
     * clearly darker background, filling most of its own four-corner outline.
     */
    fun pageCorners(img: GrayImage): DoubleArray? {
        val k = maxOf(1, maxOf(img.width, img.height) / 320)
        val w = img.width / k; val h = img.height / k
        if (w < 40 || h < 40) return null
        // Closing (brightest then darkest nearby value) wipes text off the paper but keeps its outline.
        val small = spread(spread(IntArray(w * h) { img[(it % w) * k, (it / w) * k] }, w, h, 3, true), w, h, 3, false)
        val cut = otsu(small)
        val seen = IntArray(small.size) // 0 = unvisited, else component id
        var best = 0; var bestSize = 0
        val stack = IntArray(small.size)
        var id = 0
        for (start in small.indices) {
            if (seen[start] != 0 || small[start] <= cut) continue
            id++; var top = 0; var size = 0
            stack[top++] = start; seen[start] = id
            while (top > 0) {
                val p = stack[--top]; size++
                val x = p % w; val y = p / w
                if (x > 0 && seen[p - 1] == 0 && small[p - 1] > cut) { seen[p - 1] = id; stack[top++] = p - 1 }
                if (x < w - 1 && seen[p + 1] == 0 && small[p + 1] > cut) { seen[p + 1] = id; stack[top++] = p + 1 }
                if (y > 0 && seen[p - w] == 0 && small[p - w] > cut) { seen[p - w] = id; stack[top++] = p - w }
                if (y < h - 1 && seen[p + w] == 0 && small[p + w] > cut) { seen[p + w] = id; stack[top++] = p + w }
            }
            if (size > bestSize) { bestSize = size; best = id }
        }
        val share = bestSize.toDouble() / small.size
        if (share < 0.25 || share > 0.92) return null
        // A scan's paper runs to the edges; a photo has desk around most of the border.
        var edge = 0; var edgeIn = 0
        for (x in 0 until w) { edge += 2; if (seen[x] == best) edgeIn++; if (seen[(h - 1) * w + x] == best) edgeIn++ }
        for (y in 0 until h) { edge += 2; if (seen[y * w] == best) edgeIn++; if (seen[y * w + w - 1] == best) edgeIn++ }
        if (edgeIn > edge * 0.4) return null
        // Paper must be clearly brighter than what surrounds it.
        var inSum = 0L; var outSum = 0L; var outN = 0
        for (i in small.indices) if (seen[i] == best) inSum += small[i] else { outSum += small[i]; outN++ }
        if (outN == 0 || inSum / bestSize - outSum / outN < 40) return null
        // Corners = extremes of x+y and x-y over the patch.
        var tl = -1; var tr = -1; var br = -1; var bl = -1
        for (i in small.indices) {
            if (seen[i] != best) continue
            val x = i % w; val y = i / w
            fun sum(j: Int) = j % w + j / w
            fun diff(j: Int) = j % w - j / w
            if (tl < 0 || x + y < sum(tl)) tl = i
            if (br < 0 || x + y > sum(br)) br = i
            if (tr < 0 || x - y > diff(tr)) tr = i
            if (bl < 0 || x - y < diff(bl)) bl = i
        }
        val q = doubleArrayOf(
            (tl % w).toDouble(), (tl / w).toDouble(), (tr % w).toDouble(), (tr / w).toDouble(),
            (br % w).toDouble(), (br / w).toDouble(), (bl % w).toDouble(), (bl / w).toDouble(),
        )
        val area = abs(
            (q[0] * q[3] - q[2] * q[1]) + (q[2] * q[5] - q[4] * q[3]) + (q[4] * q[7] - q[6] * q[5]) + (q[6] * q[1] - q[0] * q[7]),
        ) / 2
        // A torn or odd-shaped patch (not a sheet) leaves much of its outline empty.
        if (area <= 0 || bestSize / area < 0.85) return null
        return DoubleArray(8) { q[it] * k + k / 2.0 }
    }

    /** Each value replaced by the largest ([max]) or smallest value within [r] pixels (square window). */
    private fun spread(px: IntArray, w: Int, h: Int, r: Int, max: Boolean): IntArray {
        val row = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = px[y * w + x]
            for (xx in maxOf(0, x - r)..minOf(w - 1, x + r)) { val c = px[y * w + xx]; if (if (max) c > v else c < v) v = c }
            row[y * w + x] = v
        }
        val out = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = row[y * w + x]
            for (yy in maxOf(0, y - r)..minOf(h - 1, y + r)) { val c = row[yy * w + x]; if (if (max) c > v else c < v) v = c }
            out[y * w + x] = v
        }
        return out
    }

    /** Maps the four-corner outline [quad] onto a flat rectangle as wide as [img], keeping the page's shape. */
    fun warp(img: GrayImage, quad: DoubleArray): GrayImage {
        fun len(a: Int, b: Int) = Math.hypot(quad[2 * a] - quad[2 * b], quad[2 * a + 1] - quad[2 * b + 1])
        val pw = (len(0, 1) + len(3, 2)) / 2; val ph = (len(0, 3) + len(1, 2)) / 2
        val outW = img.width
        val outH = (outW * ph / pw).roundToInt().coerceIn(1, img.height * 3)
        val m = homography(doubleArrayOf(0.0, 0.0, outW.toDouble(), 0.0, outW.toDouble(), outH.toDouble(), 0.0, outH.toDouble()), quad)
        val out = IntArray(outW * outH)
        for (v in 0 until outH) for (u in 0 until outW) {
            val d = m[6] * u + m[7] * v + 1.0
            val x = (m[0] * u + m[1] * v + m[2]) / d
            val y = (m[3] * u + m[4] * v + m[5]) / d
            out[v * outW + u] = sample(img, x, y)
        }
        return GrayImage(outW, outH, out)
    }

    /** Bilinear read; white outside the image. */
    private fun sample(img: GrayImage, x: Double, y: Double): Int {
        if (x < 0 || y < 0 || x > img.width - 1 || y > img.height - 1) return 255
        val x0 = x.toInt(); val y0 = y.toInt()
        val x1 = minOf(x0 + 1, img.width - 1); val y1 = minOf(y0 + 1, img.height - 1)
        val tx = x - x0; val ty = y - y0
        val top = img[x0, y0] * (1 - tx) + img[x1, y0] * tx
        val bottom = img[x0, y1] * (1 - tx) + img[x1, y1] * tx
        return (top * (1 - ty) + bottom * ty).roundToInt()
    }

    /** The 3x3 projective map (last entry 1) taking the 4 points [from] onto [to], each as x,y pairs. */
    internal fun homography(from: DoubleArray, to: DoubleArray): DoubleArray {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = from[2 * i]; val y = from[2 * i + 1]; val X = to[2 * i]; val Y = to[2 * i + 1]
            a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -x * X, -y * X, X)
            a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -x * Y, -y * Y, Y)
        }
        // Gaussian elimination with partial pivoting.
        for (c in 0 until 8) {
            val p = (c until 8).maxBy { abs(a[it][c]) }
            val t = a[c]; a[c] = a[p]; a[p] = t
            for (r in 0 until 8) if (r != c) {
                val f = a[r][c] / a[c][c]
                for (j in c..8) a[r][j] -= f * a[c][j]
            }
        }
        return DoubleArray(8) { a[it][8] / a[it][it] }
    }

    /** Brightness that best splits the pixels into two groups (Otsu's method). */
    internal fun otsu(px: IntArray): Int {
        val hist = IntArray(256); px.forEach { hist[it.coerceIn(0, 255)]++ }
        val total = px.size.toDouble()
        var sumAll = 0.0; for (i in 0..255) sumAll += i.toDouble() * hist[i]
        var wB = 0.0; var sumB = 0.0; var best = 0.0; var cut = 127
        for (t in 0..255) {
            wB += hist[t]; if (wB == 0.0) continue
            val wF = total - wB; if (wF == 0.0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB; val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; cut = t }
        }
        return cut
    }

    /**
     * Black-and-white page by local contrast: a pixel is ink when it is [share] darker than the mean of
     * its neighbourhood. Keeps faint or unevenly lit print that one global cut would lose. Used as a
     * second OCR try when the first read comes back unsure.
     */
    fun adaptiveThreshold(img: GrayImage, window: Int = maxOf(15, minOf(img.width, img.height) / 20) or 1, share: Double = 0.07): GrayImage {
        val w = img.width; val h = img.height
        val sum = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) { var row = 0L; for (x in 0 until w) { row += img[x, y]; sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row } }
        val r = window / 2
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val y0 = maxOf(0, y - r); val y1 = minOf(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - r); val x1 = minOf(w, x + r + 1)
                val n = (x1 - x0) * (y1 - y0)
                val s = sum[y1 * (w + 1) + x1] - sum[y0 * (w + 1) + x1] - sum[y1 * (w + 1) + x0] + sum[y0 * (w + 1) + x0]
                out[y * w + x] = if (img[x, y].toDouble() * n < s * (1 - share)) 0 else 255
            }
        }
        return GrayImage(w, h, out)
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
