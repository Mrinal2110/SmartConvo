package app.smartconvo.engine.extract

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

class ScanCleanupTest {
    /** A made-up page: white paper with dark text-like bars on regular lines. */
    private fun page(w: Int = 900, h: Int = 1200): GrayImage {
        val px = IntArray(w * h) { 235 }
        var y = 120
        while (y < h - 120) {
            var x = 100
            while (x < w - 120) { val len = 30 + (x * 7 + y) % 60; for (yy in y until y + 14) for (xx in x until minOf(x + len, w - 100)) px[yy * w + xx] = 40; x += len + 18 }
            y += 40
        }
        return GrayImage(w, h, px)
    }

    private fun tilt(img: GrayImage, deg: Double): GrayImage = ScanCleanup.rotate(img, deg)

    @Test fun findsTheTiltOfAPage() {
        for (deg in listOf(-4.0, -1.5, 2.0, 5.0)) {
            // rotate() turns counter-clockwise; lines then run uphill, i.e. a negative skew.
            val found = ScanCleanup.skewAngle(tilt(page(), deg))
            assertTrue(abs(found + deg) <= 0.3, "tilt $deg found $found")
        }
        assertTrue(abs(ScanCleanup.skewAngle(page())) <= 0.2)
    }

    @Test fun evensOutAShadow() {
        val p = page()
        // Darken the right half gradually, as a phone's shadow would.
        val shaded = GrayImage(p.width, p.height, IntArray(p.px.size) { val x = it % p.width; (p.px[it] * (1.0 - 0.6 * x / p.width)).roundToInt() })
        val flat = ScanCleanup.stretch(ScanCleanup.flattenLight(shaded))
        // Paper on the shaded side is white again; ink is still ink.
        val paper = flat[p.width - 105, 60]
        val ink = flat[110, 125]
        assertTrue(paper > 220 && ink < 100, "paper=$paper ink=$ink")
        assertTrue(shaded[p.width - 105, 60] < 128, "test shadow should be dark before clean-up")
    }

    @Test fun cropsToTheTextAndStraightens() {
        val r = ScanCleanup.clean(tilt(page(), 3.0))
        assertTrue(abs(r.angleDegrees + 3.0) <= 0.3, "angle ${r.angleDegrees}")
        // The cleaned page is level again.
        assertTrue(abs(ScanCleanup.skewAngle(r.image)) <= 0.3, "still tilted: ${ScanCleanup.skewAngle(r.image)}")
        assertTrue(r.left > 20 && r.top > 40 && r.image.width < 900 && r.image.height < 1200, "crop ${r.left},${r.top} ${r.image.width}x${r.image.height}")
    }

    /** The made-up page photographed at an angle on a dark desk: its corners pulled inward unevenly. */
    private fun photo(): Pair<GrayImage, DoubleArray> {
        val p = page()
        val w = 1100; val h = 1400
        val quad = doubleArrayOf(180.0, 120.0, 960.0, 170.0, 1010.0, 1290.0, 120.0, 1220.0)
        // Inverse map: photo pixel -> page pixel.
        val m = ScanCleanup.homography(quad, doubleArrayOf(0.0, 0.0, p.width.toDouble(), 0.0, p.width.toDouble(), p.height.toDouble(), 0.0, p.height.toDouble()))
        val px = IntArray(w * h) { i ->
            val x = (i % w).toDouble(); val y = (i / w).toDouble()
            val d = m[6] * x + m[7] * y + 1
            val u = ((m[0] * x + m[1] * y + m[2]) / d).roundToInt(); val v = ((m[3] * x + m[4] * y + m[5]) / d).roundToInt()
            if (u in 0 until p.width && v in 0 until p.height) p[u, v] else 60 // desk
        }
        return GrayImage(w, h, px) to quad
    }

    @Test fun findsThePageCornersInAPhoto() {
        val (img, quad) = photo()
        val found = ScanCleanup.pageCorners(img)
        assertTrue(found != null, "no page found")
        for (i in 0 until 8) assertTrue(abs(found!![i] - quad[i]) <= 12, "corner value $i: ${found[i]} vs ${quad[i]}")
        // A plain scan (page fills the image) is left alone.
        assertTrue(ScanCleanup.pageCorners(page()) == null)
    }

    @Test fun flattensAPhotographedPage() {
        val (img, _) = photo()
        val r = ScanCleanup.clean(img)
        assertTrue(r.flattened)
        // Text lines are level again and the page keeps its proportions (3:4).
        assertTrue(abs(ScanCleanup.skewAngle(r.image)) <= 0.3, "still tilted: ${ScanCleanup.skewAngle(r.image)}")
        val warped = ScanCleanup.warp(img, ScanCleanup.pageCorners(img)!!)
        assertTrue(abs(warped.height.toDouble() / warped.width - 1200.0 / 900) < 0.08, "shape ${warped.width}x${warped.height}")
        // Rows between text lines come out empty: the desk is gone and lines are straight.
        val ink = (0 until r.image.height).map { y -> (0 until r.image.width).count { x -> r.image[x, y] < GrayImage.INK } }
        assertTrue(ink.count { it == 0 } > r.image.height / 4, "few empty rows")
    }

    @Test fun adaptiveThresholdKeepsFaintPrint() {
        val p = page()
        // Faint print (ink 200 on paper 235) under a strong gradient: one global cut loses it.
        val faint = GrayImage(p.width, p.height, IntArray(p.px.size) { val x = it % p.width; val base = if (p.px[it] < 128) 200 else 235; (base * (1.0 - 0.5 * x / p.width)).roundToInt() })
        val bw = ScanCleanup.adaptiveThreshold(faint)
        assertTrue(bw[110, 125] == 0 && bw[p.width - 130, 125 + 40 * 0] < 256)
        assertTrue(bw[p.width / 2, 60] == 255 && bw[p.width - 105, 60] == 255, "paper turned black")
        // Ink on the dark side is still found.
        val y = 125; val inkRight = (p.width / 2 until p.width - 100).count { bw[it, y] == 0 && p[it, y] < 128 }
        val trueInk = (p.width / 2 until p.width - 100).count { p[it, y] < 128 }
        assertTrue(inkRight > trueInk * 0.7, "ink kept $inkRight of $trueInk")
    }
}
