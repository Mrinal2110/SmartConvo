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
}
