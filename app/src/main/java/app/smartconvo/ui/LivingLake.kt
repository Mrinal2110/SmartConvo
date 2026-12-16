package app.smartconvo.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas as ACanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * Living Glacier (Bru's package, Prototypes/Dore.html "lakeFrame"): the Home lake painted live. The painting
 * stays put; the clouds drift, sun rays and the haze breathe, mist rolls over the water, the lake ripples
 * toward the viewer, the canoe bobs with its reflection and ripples, glints and fireflies twinkle, birds cross
 * by day and stars, a shooting star and cabin lights show at night. One of the four scenes is chosen by the
 * phone's clock and changes with a soft cross-fade.
 *
 * Battery: everything heavy (the painting, masks, mist, canoe) is prepared once per scene off the main thread;
 * a frame is only a handful of bitmap draws. Frames are capped at about 30 a second, and drawing stops when
 * Home is not on screen, the app is in the background, Battery Saver is on, or animations are turned off
 * (then one still frame is shown). All coordinates are in the 390 x 505 Home illustration, as in the prototype.
 */

private const val W = 390f
private const val H = 505f

private val HORIZONS = floatArrayOf(341f, 333f, 333f, 332f)
private val BOATS = arrayOf(floatArrayOf(207f, 383f), floatArrayOf(162f, 384f), floatArrayOf(215f, 384f), floatArrayOf(149f, 384f))
private val LIGHTS = arrayOf(floatArrayOf(321f, 181f), floatArrayOf(266f, 48f), floatArrayOf(319f, 216f), floatArrayOf(257f, 60f))
private val RIDGES = arrayOf(
    floatArrayOf(0f, 69f, 29f, 55f, 43f, 62f, 54f, 57f, 80f, 77f, 104f, 71f, 119f, 84f, 140f, 110f, 155f, 117f, 175f, 108f, 195f, 124f, 213f, 145f, 233f, 140f, 269f, 159f, 298f, 178f, 343f, 181f, 390f, 164f),
    floatArrayOf(0f, 91f, 8f, 87f, 37f, 111f, 56f, 105f, 71f, 126f, 96f, 150f, 117f, 142f, 150f, 171f, 173f, 169f, 198f, 185f, 224f, 187f, 261f, 176f, 294f, 185f, 341f, 163f, 366f, 172f, 390f, 163f),
    floatArrayOf(0f, 109f, 29f, 98f, 46f, 104f, 54f, 102f, 81f, 124f, 99f, 119f, 136f, 162f, 162f, 153f, 185f, 176f, 229f, 187f, 254f, 200f, 304f, 216f, 350f, 216f, 390f, 202f),
    floatArrayOf(0f, 118f, 39f, 149f, 69f, 146f, 123f, 181f, 151f, 185f, 187f, 204f, 231f, 191f, 259f, 204f, 294f, 184f, 330f, 194f, 390f, 150f),
)
private val TINTS = intArrayOf(0xFFDC9C, 0xD5F9FF, 0xFF9044, 0xC6DFFF)
private val ART_X = floatArrayOf(195f, 152.1f, 195f, 136.5f)
private val WIND = floatArrayOf(.95f, 1.24f, .74f, .55f)
private val MIST_ALPHA = floatArrayOf(.55f, .20f, .21f, .19f)
private val GLINT = intArrayOf(0xFFEFBC, 0xF2FFFF, 0xFFBE5A, 0xFFE69B)
private val FIREFLIES = intArrayOf(33, 19, 34, 15)

/** The prototype's seeded noise (Park-Miller, seed 1487): 590 rows of 7, so the scene is the same every time. */
private val NOISE: Array<FloatArray> = run {
    var s = 1487L
    Array(590) { FloatArray(7) { s = s * 16807 % 2147483647; (s / 2147483647.0).toFloat() } }
}

private fun art(h: Int) = when (h) { 0 -> app.smartconvo.R.drawable.scene_morning; 1 -> app.smartconvo.R.drawable.scene_afternoon; 2 -> app.smartconvo.R.drawable.scene_evening; else -> app.smartconvo.R.drawable.scene_night }

/** Where the scene's quarter of lake.png lands (the prototype draws the whole 2 x 2 sheet at 1530 x 1020). */
private fun artRect(h: Int, dx: Float = 0f): RectF {
    val x = ART_X[h] - 378.75f - (if (h % 2 == 1) 7.57f else 0f) + dx
    val y = if (h > 1) -5.05f else 0f
    return RectF(x, y, x + 765.08f, y + 510.05f)
}

/** A 2x drawing surface in illustration units, like the prototype's surface(). */
private class Surface(w: Float, h: Float) {
    val bitmap: Bitmap = Bitmap.createBitmap((w * 2).toInt(), (h * 2).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = ACanvas(bitmap).apply { scale(2f, 2f) }
}

/** One radial glow sprite, tinted and stretched for every glow (stops as in the prototype: 1, .46 at .47, 0). */
private val GLOW: Bitmap by lazy {
    val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    ACanvas(b).drawCircle(64f, 64f, 64f, Paint().apply {
        shader = RadialGradient(64f, 64f, 64f, intArrayOf(-0x1, 0x75FFFFFF, 0x00FFFFFF), floatArrayOf(0f, .47f, 1f), Shader.TileMode.CLAMP)
    })
    b
}

private class Glower {
    private val paints = HashMap<Int, Paint>()
    private val dst = RectF()
    fun draw(c: ACanvas, x: Float, y: Float, w: Float, h: Float, rgb: Int, a: Float, mode: PorterDuff.Mode? = null) {
        if (a < .001f) return
        val p = paints.getOrPut(rgb * 4 + (mode?.ordinal ?: 0)) {
            Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(0xFF000000.toInt() or rgb, PorterDuff.Mode.SRC_IN)
                if (mode != null) xfermode = PorterDuffXfermode(mode)
            }
        }
        p.alpha = (a.coerceIn(0f, 1f) * 255).toInt()
        dst.set(x - w, y - h, x + w, y + h)
        c.drawBitmap(GLOW, null, dst, p)
    }
}

/** Everything a scene needs, prepared once (prepareLake in the prototype). */
private class Lake(val h: Int, val art: Bitmap, val base: Bitmap, val still: Bitmap, val sky: Bitmap, val mist: Bitmap, val boat: Bitmap) {
    val rays: List<Pair<Path, Paint>> = List(19) { j ->
        val (a, b, c, d) = NOISE[j].let { listOf(it[0], it[1], it[2], it[3]) }
        val len = 90 + b * 210
        val path = Path().apply { moveTo(0f, 0f); lineTo(len, -5 - d * 16); lineTo(len, 4 + d * 8); close() }
        val rgb = TINTS[h]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, len, 0f, intArrayOf(argb(.17f, rgb), argb(.105f, rgb), argb(0f, rgb)), floatArrayOf(0f, .32f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        path to paint
    }
}

private fun argb(a: Float, rgb: Int) = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or rgb

private fun prepareLake(context: android.content.Context, h: Int): Lake {
    val art = BitmapFactory.decodeResource(context.resources, art(h), BitmapFactory.Options().apply { inScaled = false })
    val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    val g = Surface(W, H)
    g.canvas.drawBitmap(art, null, artRect(h), bmp)
    // Replace the painted bird and meteor with moving ones: feather in samples of the nearby sky.
    fun skyPatch(cx: Float, cy: Float, r: Float, dy: Float) {
        val p = Surface(2 * r, 2 * r)
        p.canvas.drawBitmap(g.bitmap, null, RectF(-cx + r, -cy + r - dy, -cx + r + W, -cy + r - dy + H), bmp)
        p.canvas.drawRect(0f, 0f, 2 * r, 2 * r, Paint().apply {
            shader = RadialGradient(r, r, r, intArrayOf(-0x1000000, -0x1000000, 0), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        g.canvas.drawBitmap(p.bitmap, null, RectF(cx - r, cy - r, cx + r, cy + r), bmp)
    }
    if (h == 0) skyPatch(380f, 94f, 20f, -23f)
    if (h == 3) for (i in 0..16) skyPatch(44f + i * 5, 87f - i * 3.08f, 10f, 15f)
    val still = Surface(W, H).also { it.canvas.drawBitmap(g.bitmap, null, RectF(0f, 0f, W, H), bmp) }
    // The sky: above the ridge line, minus the sun and mountain edges, so moving paint stays in the clouds.
    val ridge = RIDGES[h]
    val (sx, sy) = LIGHTS[h].let { it[0] to it[1] }
    val mask = Surface(W, H)
    val maskPath = Path().apply {
        moveTo(-25f, -25f)
        var i = 0; while (i < ridge.size) { lineTo(ridge[i], ridge[i + 1] - 12); i += 2 }
        lineTo(420f, -25f); close()
    }
    mask.canvas.drawPath(maskPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -0x1000000; maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL) })
    Glower().draw(mask.canvas, sx, sy, 135f, 124f, 0, 1f, PorterDuff.Mode.DST_OUT)
    mask.canvas.drawRect(sx - 41, sy - 39, sx + 41, sy + 39, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
    val sky = Surface(W, H)
    sky.canvas.save()
    sky.canvas.clipPath(Path().apply {
        moveTo(0f, 0f); lineTo(W, 0f)
        var i = ridge.size - 2; while (i >= 0) { lineTo(ridge[i], ridge[i + 1] - 3); i -= 2 }
        close()
    })
    sky.canvas.drawBitmap(mask.bitmap, null, RectF(0f, 0f, W, H), bmp)
    sky.canvas.restore()
    mask.bitmap.recycle()
    // The mist plume that rolls over the water.
    val plume = Surface(440f, 78f)
    val glow = Glower()
    for (j in 0 until 125) {
        val n = NOISE[j + 16]
        glow.draw(plume.canvas, 45 + n[0] * 350, 43 + sin(n[0] * 11) * 5 + (n[1] - .5f) * 18, 15 + n[2] * 43, 4 + n[3] * 10,
            if (h == 2) 0xFF9989 else if (h == 3) 0x76AFDE else 0xFFF8E0, .06f + .15f * n[4])
    }
    // The canoe, cut out, and calm water painted behind its hull.
    val (bx, by) = BOATS[h].let { it[0] to it[1] }
    val boat = Surface(62f, 25f)
    boat.canvas.drawBitmap(g.bitmap, null, RectF(31 - bx, 14 - by, 31 - bx + W, 14 - by + H), bmp)
    for (j in -11 until 21) {
        val sy0 = ((by + j) * 2 + 57).toInt()
        g.canvas.drawBitmap(still.bitmap, Rect(((bx - 27) * 2).toInt(), sy0, ((bx - 27) * 2).toInt() + 108, sy0 + 2), RectF(bx - 27, by + j, bx + 27, by + j + 1), bmp)
    }
    boat.canvas.drawPath(
        Path().apply { moveTo(5f, 3f); lineTo(57f, 3f); lineTo(56f, 16f); lineTo(6f, 16f); close() },
        Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) },
    )
    return Lake(h, art, g.bitmap, still.bitmap, sky.bitmap, plume.bitmap, boat.bitmap)
}

/** Draws one frame of [lake] at time [t] seconds into [c], already scaled to illustration units. */
private class Painter {
    val glow = Glower()
    val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    val alphaBmp = Paint(Paint.FILTER_BITMAP_FLAG)
    val layerPaint = Paint()
    val dstIn = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    val sunErase = Paint().apply {
        shader = LinearGradient(263f, 0f, 324f, 0f, 0, -0x1000000, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE; xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
    val ripple = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = .75f }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val bird = Paint(Paint.ANTI_ALIAS_FLAG)
    val src = Rect(); val dst = RectF(); val path = Path()
    val lakeClip = Path()

    fun frame(c: ACanvas, L: Lake, t: Float) {
        val h = L.h
        val sx = LIGHTS[h][0]; val sy = LIGHTS[h][1]; val bx = BOATS[h][0]; val by = BOATS[h][1]; val edge = HORIZONS[h]
        dst.set(0f, 0f, W, H); c.drawBitmap(L.base, null, dst, bmp)
        if (h != 3) {
            // Clouds: the painting itself, drifting sideways, seen only through the sky mask.
            val dx = floatArrayOf(19f, 31f, 23f)[h] * sin(.133f * t - .54f)
            val save = c.saveLayer(0f, 0f, W, 240f, layerPaint)
            c.drawBitmap(L.art, null, artRect(h, dx), bmp)
            if (h == 0) c.drawRect(263f, 0f, W, 220f, sunErase)
            dst.set(0f, 0f, W, H); c.drawBitmap(L.sky, null, dst, dstIn)
            c.restoreToCount(save)
            // Sun rays and haze, added like light (screen).
            for (j in 0 until 19) {
                val n = NOISE[j]
                val angle = PI.toFloat() * (.07f + .86f * n[0]) + .04f * sin(t * .36f + j)
                val (p, paint) = L.rays[j]
                paint.alpha = ((.4f + .6f * sin(t * .67f + n[2] * 6).pow(2)) * (if (h == 1) .5f else 1f) * 255).toInt()
                c.save(); c.translate(sx, sy); c.rotate(Math.toDegrees(angle.toDouble()).toFloat()); c.drawPath(p, paint); c.restore()
            }
            glow.draw(c, sx, sy, 120f, 105f, TINTS[h], .13f + .1f * sin(t * .85f), PorterDuff.Mode.SCREEN)
            glow.draw(c, 170 + 145 * sin(t * .38f), 256 + cos(t * .34f) * 19, 157f, 68f, TINTS[h], .09f + .04f * cos(.67f * t), PorterDuff.Mode.SCREEN)
            fly(c, t, h)
        } else {
            starfield(c, t)
            glow.draw(c, 256f, 65f, 69f, 71f, 0xFFEBB7, .08f + .055f * sin(t * .83f))
        }
        val wind = WIND[h]
        for (j in 0 until 3) {
            val y = edge - 51 - j * 42 + sin(t * .5f + j) * 3
            alphaBmp.alpha = (MIST_ALPHA[h] * (1 - j * .18f) * 255).toInt()
            val x = -60 + 61 * sin(.28f * t + j * 2)
            dst.set(x, y, x + 500, y + 78); c.drawBitmap(L.mist, null, dst, alphaBmp)
        }
        // Wave trains, only on the lake; the movement grows toward the viewer.
        c.save()
        lakeClip.rewind(); lakeClip.moveTo(0f, edge); lakeClip.lineTo(W, edge); lakeClip.lineTo(W, 402f); lakeClip.lineTo(323f, 464f); lakeClip.lineTo(84f, 464f); lakeClip.lineTo(0f, 422f); lakeClip.close()
        c.clipPath(lakeClip)
        val rows = (464 - edge).toInt()
        for (i in 0 until rows) {
            val y = edge + i; val w = i / 130f; val phase = t * wind
            val u = (.32f + 1.55f * w) * (sin(.83f * i - phase * 3) + .55f * cos(i * .29f + phase * 2.3f) + .3f * cos(i * 1.43f - phase * 4))
            val v = (.2f + .82f * w) * sin(i * .51f - phase * 2.8f)
            val sy0 = ((y + v) * 2).toInt()
            src.set(0, sy0, 780, sy0 + 2); dst.set(u, y, u + W, y + 1.06f)
            c.drawBitmap(L.base, src, dst, bmp)
        }
        c.restore()
        // The canoe: its reflection wobbles, it drifts and bobs.
        val drift = 2.8f * sin(t * .75f) + .52f * cos(t * 1.45f); val bob = .95f * sin(t * 1.93f) + .49f * sin(t * 2.9f)
        for (i in 0 until 18) {
            val u = (.57f + i * .08f) * sin(t * 3.2f - i * 1.32f)
            val sy0 = ((by + 2 + i) * 2).toInt()
            src.set(((bx - 27) * 2).toInt(), sy0, ((bx - 27) * 2).toInt() + 108, sy0 + 2)
            dst.set(bx - 27 + u + drift, by + 1.6f + i + bob * .72f, bx + 27 + u + drift, by + 1.6f + i + bob * .72f + 1.2f)
            c.drawBitmap(L.still, src, dst, bmp)
        }
        c.save(); c.translate(bx + drift, by + bob); c.rotate(Math.toDegrees(.018 * sin(t * 1.77)).toFloat())
        dst.set(-31f, -14f, 31f, 11f); c.drawBitmap(L.boat, null, dst, bmp); c.restore()
        // Glints on the water: a path under the sun, and a few across the lake.
        for (j in 0 until 400) {
            val n = NOISE[j]; val depth = n[1] * n[1]; val y = edge + 2 + depth * 126
            val x = if (j < 260) sx + (n[0] + n[2] - 1) * (39 + depth * 67) else n[0] * W
            if (abs(x - bx) < 30 && abs(y - by) < 12) continue
            val z = t * wind * (2.2f + n[3] * 3.4f) + 2 * PI.toFloat() * n[4] + depth * 4
            val amp = (.5f + .5f * sin(z)).pow(5)
            if (amp < .025f) continue
            val xx = x + sin(z * .46f) * 3; val yy = y + sin(z * .68f) * (.4f + depth)
            line.color = argb(amp * (if (j < 260) .8f else .29f) * (1 - depth * .55f), if (j < 260) GLINT[h] else 0xD8EEFF)
            line.strokeWidth = .44f + n[6] * (.8f + depth)
            c.drawLine(xx, yy, xx + (.8f + n[5] * 8) * (.5f + depth) * (.45f + amp), yy, line)
            if (n[5] > .92f && j < 260) glow.draw(c, xx, yy, 7f, 3f, TINTS[h], .42f * amp, PorterDuff.Mode.SCREEN)
        }
        for (j in 0 until 4) {
            val v = (t * .33f + j / 4f) % 1f
            ripple.color = argb(.27f * sin(PI.toFloat() * v), 0xFFF6CD)
            val cx = bx + drift; val cy = by + 2 + v * 2; val rx = 19 + 23 * v; val ry = 1 + 5 * v
            dst.set(cx - rx, cy - ry, cx + rx, cy + ry); c.drawArc(dst, 2.29f, 176.5f, false, ripple)
        }
        // Cabin lights at evening and night, with their long reflections.
        val cabins = when (h) { 3 -> CABINS_NIGHT; 2 -> CABINS_EVENING; else -> EMPTY }
        var k = 0
        while (k < cabins.size) {
            val x = cabins[k]; val y = cabins[k + 1]; k += 2
            val flick = .6f + .2f * sin(t * 2 + x) + .18f * cos(t * .84f + x)
            glow.draw(c, x, y, 11f, 9f, 0xFFA12F, flick * .72f)
            for (i in 0 until 14) glow.draw(c, x + sin(i * 3 + t), edge + i * 2.6f, 3.4f, .84f, 0xFFBB4A, flick * .55f * sin(t * 1.6f + i).pow(2))
        }
        // Fireflies over the shore and water.
        for (j in 0 until FIREFLIES[h]) {
            val n = NOISE[j + 420]
            val pulse = (.5f + .5f * cos(t * (.88f + n[4]) + 2 * PI.toFloat() * n[5])).pow(2)
            val x = n[0] * W + 14 * sin(t * .61f + n[2] * 6) + 5 * cos(t * 1.22f + n[0] * 6); val y = 223 + n[1] * 183 + 9 * cos(t * .7f + n[3] * 6)
            val rgb = if (h >= 2) 0xFFD862 else 0xFFF7C4
            glow.draw(c, x, y, 4 + 4 * n[2], 4 + 4 * n[2], rgb, .38f * pulse)
            glow.draw(c, x, y, .9f + 1.3f * n[2], .9f + 1.3f * n[2], rgb, pulse)
        }
    }

    private fun fly(c: ACanvas, t: Float, h: Int) {
        val elapsed = (t + floatArrayOf(1.5f, 2.8f, 4f)[h]) % 22
        bird.color = if (h == 2) 0xD4381833.toInt() else 0xC7142734.toInt()
        for (j in 0 until (if (h == 1) 3 else 5)) {
            val a = NOISE[71 + j]; val row = ceil(j / 2f); val wing = if (j % 2 == 1) 1 else -1
            var x = elapsed * 26 - 38 - row * 19 + 3 * sin(t * .9f + j)
            val y = floatArrayOf(100f, 81f, 108f)[h] + wing * row * 9 - 26 * sin((x + 45) / 490 * PI.toFloat()) + 3 * sin(t * .95f + a[2] * 6)
            if (h == 2) x = W - x
            if (x < -11 || x > 401) continue
            val reach = (4.4f + 2 * a[0]) * (1 + .22f * cos(x / 101)); val flap = sin(t * (8.8f + a[2]) + j * 2.4f)
            val lift = reach * (.38f + .66f * flap * (.5f + .5f * sin(t * 1.9f + j * .73f)).pow(.55f))
            c.save(); c.translate(x, y); c.rotate(Math.toDegrees((.1 * sin(t * .88 + j) + .05)).toFloat())
            path.rewind(); path.moveTo(-reach, -lift); path.quadTo(-reach * .38f, -lift - .65f, 0f, -.5f)
            path.quadTo(reach * .38f, -lift - 1, reach, -lift - .4f)
            path.quadTo(reach * .42f, -lift + .6f, 0f, 1.15f); path.quadTo(-reach * .47f, -lift + .9f, -reach, -lift)
            c.drawPath(path, bird); c.restore()
        }
    }

    private fun starfield(c: ACanvas, t: Float) {
        for (i in 0 until 132) {
            val n = NOISE[i]; val x = n[0] * W; val y = n[1] * 172
            if (y > 108 + sin(x * .008f) * 58 || hypot(x - 256, y - 61) < 40) continue
            val pulse = (.5f + .5f * cos(2 * PI.toFloat() * n[3] + t * (1.1f + n[4] * 1.6f))).pow(6); val r = .3f + .75f * n[2]
            fill.color = argb(.19f + .8f * pulse, 0xE5F3FF)
            c.drawCircle(x, y, r, fill)
            if (n[2] > .7f) {
                glow.draw(c, x, y, 5f, 5f, 0xAADBFF, .65f * pulse)
                c.drawRect(x - .35f, y - 3 * pulse, x + .35f, y + 3 * pulse, fill); c.drawRect(x - 2 * pulse, y - .3f, x + 2 * pulse, y + .3f, fill)
            }
        }
        val f = ((t + 12.1f) % 15) / 1.6f
        if (f < 1) {
            val x = 193 - 169 * f; val y = 47 + 81 * f; val lum = sin(PI.toFloat() * f).pow(1.4f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(x, y, x + 76, y - 36, intArrayOf(0xFFFFFBEA.toInt(), 0xACCEEAFF.toInt(), 0x0097D7FF), floatArrayOf(0f, .22f, 1f), Shader.TileMode.CLAMP)
                strokeWidth = 1.25f; alpha = (lum * 255).toInt()
            }
            c.drawLine(x, y, x + 76, y - 36, p)
            glow.draw(c, x, y, 10f, 10f, 0xA5DAFF, .8f * lum); glow.draw(c, x, y, 3.2f, 3.2f, 0xFFFFEB, lum)
        }
    }

    companion object {
        val CABINS_NIGHT = floatArrayOf(11f, 300f, 50f, 294f, 78f, 304f, 314f, 310f, 354f, 302f, 377f, 297f)
        val CABINS_EVENING = floatArrayOf(55f, 318f, 75f, 320f)
        val EMPTY = FloatArray(0)
    }
}

/**
 * The Home panorama (Morning Glacier 01 with Living Glacier motion). [active] is false while Home is not the
 * screen in front (another tab, a page over it), which stops the frames.
 */
@Composable
internal fun Scene(hour: Hour, modifier: Modifier = Modifier, active: Boolean = true) {
    val context = LocalContext.current
    val reduce = LocalReduceMotion.current
    val h = hour.ordinal
    val lake by produceState<Lake?>(null, h) { value = withContext(Dispatchers.Default) { runCatching { prepareLake(context, h) }.getOrNull() } }
    // The scene shown before this one, faded out over 1.15 s when the hour changes.
    var previous by remember { mutableStateOf<Lake?>(null) }
    var shown by remember { mutableStateOf<Lake?>(null) }
    var changeAt by remember { mutableFloatStateOf(-10f) }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lake) {
        val l = lake ?: return@LaunchedEffect
        if (shown != null && shown !== l) { previous = shown; changeAt = t } else previous = null
        shown = l
    }
    val power = remember { context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(active, reduce, lake) {
        if (!active || reduce || lake == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                if (power?.isPowerSaveMode == true) { delay(2_000); last = 0L; continue }
                withFrameNanos { now ->
                    if (last == 0L) last = now
                    val dt = (now - last) / 1e9f
                    if (dt >= .030f) { t += min(.08f, dt); last = now } // about 30 frames a second
                }
            }
        }
    }
    val painter = remember { Painter() }
    val bg = Bg
    Box(modifier.clipToBounds().clearAndSetSemantics {}) {
        val current = shown
        if (current == null) {
            // While the scene is prepared (a moment, once): the still painting.
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(art(h)), null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else Canvas(Modifier.fillMaxSize()) {
            val time = t
            val k = max(size.width / W, size.height / H)
            drawIntoCanvas { cv ->
                val c = cv.nativeCanvas
                c.save()
                c.translate((size.width - W * k) / 2f, 0f); c.scale(k, k)
                painter.frame(c, current, time)
                val old = previous
                val since = time - changeAt
                if (old != null && since < 1.15f) {
                    val a = .5f + .5f * cos(PI.toFloat() * (since / 1.15f).coerceIn(0f, 1f))
                    val save = c.saveLayerAlpha(0f, 0f, W, H, (a * 255).toInt())
                    painter.frame(c, old, time)
                    c.restoreToCount(save)
                }
                c.restore()
            }
        }
        // A light shade under the status bar, the clear middle, and a soft fade into the page (.scene:after).
        Box(
            Modifier.fillMaxSize().drawWithContent {
                drawRect(Brush.verticalGradient(0f to Color(0x7A111620), 0.24f to Color.Transparent, 0.70f to Color.Transparent, 1f to bg))
            },
        )
    }
}
