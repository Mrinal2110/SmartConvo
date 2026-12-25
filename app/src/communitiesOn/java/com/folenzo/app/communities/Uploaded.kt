package com.folenzo.app.communities

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Colors
import com.folenzo.app.ui.LocalReduceMotion
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Backgrounds an admin uploaded (panel: Backgrounds). They are plain pictures and silent videos, the same for everybody, so
 * nothing of them is run and nothing of the person is told. A phone fetches the one for its light or dark look once and
 * keeps it as long as it is in use.
 */

/** One uploaded background: its light and its dark file, known by their SHA-256. */
data class Uploaded(val id: String, val moving: Boolean, val light: String, val dark: String) {
    fun sha(night: Boolean) = if (night) dark else light
}

/** An uploaded background in its place. [fade]: how strong it is, 1 = as it was drawn. */
data class PicLook(val file: Uploaded, val moves: Boolean, val fade: Float)

internal object BackFiles {
    private const val MOST = 8 * 1024 * 1024 + 1024
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val asked = HashSet<String>()
    /** Counts up when a file has come. */
    var came by mutableStateOf(0); private set

    private fun dir(c: Context) = File(c.filesDir, "backgrounds")
    fun file(c: Context, sha: String): File? = File(dir(c), sha).takeIf { it.isFile }

    /** Fetches what [look] shows in this light, and lets go of what nobody sees any more. */
    fun prepare(c: Context, look: BackLook, night: Boolean) {
        val app = c.applicationContext
        scope.launch {
            val used = listOfNotNull(look.youPic, look.globePic, look.space).map { it.file }
            dir(app).listFiles()?.filter { f -> val sha = f.name.removeSuffix(".part"); used.none { sha == it.light || sha == it.dark } }?.forEach { it.delete() }
            used.distinct().forEach { runCatching { fetch(app, it, night) } }
        }
    }

    suspend fun fetch(c: Context, u: Uploaded, night: Boolean) = withContext(Dispatchers.IO) {
        val sha = u.sha(night)
        if (file(c, sha) != null || !synchronized(asked) { asked.add(sha) }) return@withContext
        try {
            val bytes = Api.background(u.id, night)
            if (bytes.size > MOST || MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } != sha) return@withContext
            val d = dir(c).apply { mkdirs() }
            val part = File(d, "$sha.part"); part.writeBytes(bytes)
            if (part.renameTo(File(d, sha))) came++
        } catch (e: CancellationException) { throw e } catch (_: Exception) { // the page stays plain, and the next look asks again
        } finally { synchronized(asked) { asked.remove(sha) } }
    }
}

/** An uploaded background behind a page: faded, paler still behind the page's words, and moving only while [awake]. */
@Composable
internal fun PictureBehind(p: PicLook, scroll: ScrollState?, hush: Hush?, awake: () -> Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current; val night = Colors.p.dark; val sha = p.file.sha(night)
    LaunchedEffect(sha) { BackFiles.fetch(context, p.file, night) }
    val file = remember(sha, BackFiles.came) { BackFiles.file(context, sha) } ?: return
    Box(modifier.clipToBounds()) {
        if (p.file.moving) Film(file, p.fade, p.moves && !LocalReduceMotion.current, awake) else Still(file, p.fade)
        if (hush != null && scroll != null) Veil(hush, scroll, awake)
    }
}

@Composable
private fun Still(file: File, fade: Float) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        val picture by produceState<ImageBitmap?>(null, file, size) { if (size.width > 0 && size.height > 0) value = withContext(Dispatchers.Default) { small(file, size) } }
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = fade) }
    }
}

/** At the smallest halving that still fills [size]. */
internal fun small(file: File, size: IntSize): ImageBitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, o)
    var by = 1
    while (o.outWidth / (by * 2) >= size.width && o.outHeight / (by * 2) >= size.height) by *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = by })?.asImageBitmap()
}

/** The page's own color behind its words, soft at the edges, so an uploaded background never makes them hard to read. */
@Composable
private fun Veil(hush: Hush, scroll: ScrollState, awake: () -> Boolean) {
    val up by rememberUpdatedState(awake); val u = LocalDensity.current.density
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var words by remember { mutableStateOf<List<Hush.Box>>(emptyList()) }
    LaunchedEffect(hush, u) {
        snapshotFlow { up() }.collectLatest { on ->
            while (on) {
                hush.look(at[0], u, scroll.value / u)
                // A frame of glass has its own fill, so only the words outside and inside it are covered.
                if (hush.boxes.size != words.size || hush.boxes.indices.any { i -> hush.boxes[i].let { a -> words[i].let { b -> kotlin.math.abs(a.l - b.l) + kotlin.math.abs(a.t - b.t) + kotlin.math.abs(a.r - b.r) + kotlin.math.abs(a.b - b.b) > 0.5f } } }) words = hush.boxes
                delay(300)
            }
        }
    }
    val paper = Bg
    Canvas(Modifier.fillMaxSize().onGloballyPositioned { at[0] = it }) {
        val top = scroll.value / u
        for (w in words) {
            val y = if (w.fixed) 0f else top
            if ((w.b - y) * u < -40f || (w.t - y) * u > size.height + 40f) continue
            for (k in 3 downTo 0) {
                val out = 2f + k * 4f
                drawRoundRect(paper.copy(alpha = 0.34f), Offset((w.l - out) * u, (w.t - y - out) * u), Size((w.r - w.l + 2 * out) * u, (w.b - w.t + 2 * out) * u), CornerRadius((4f + out) * u))
            }
        }
    }
}

@Composable
private fun Film(file: File, fade: Float, moves: Boolean, awake: () -> Boolean) {
    val up by rememberUpdatedState(awake); val go by rememberUpdatedState(moves)
    val context = LocalContext.current
    val view = remember(file) { FilmView(context, file) }
    LaunchedEffect(view) { snapshotFlow { go && up() }.collect { view.play(it) } }
    androidx.compose.runtime.key(view) { AndroidView({ view }, Modifier.fillMaxSize(), onRelease = { it.close() }) { it.alpha = fade } }
}

/** The phone's own player, without sound, over and over. Stopped it shows its first picture. */
private class FilmView(context: Context, private val file: File) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var ready = false
    private var wanted = false
    private var seen = true
    private var wide = 0; private var high = 0

    init {
        isOpaque = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        surfaceTextureListener = this
    }

    fun play(on: Boolean) { wanted = on; follow() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); seen = visibility == View.VISIBLE; follow() }

    private fun follow() {
        val p = player?.takeIf { ready } ?: return
        runCatching { if (wanted && seen) { if (!p.isPlaying) p.start() } else if (p.isPlaying) p.pause() }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        close()
        val s = Surface(st); surface = s
        val p = MediaPlayer(); player = p
        try {
            p.setDataSource(file.path); p.setSurface(s); p.setVolume(0f, 0f); p.isLooping = true
            p.setOnVideoSizeChangedListener { _, vw, vh -> wide = vw; high = vh; fill() }
            p.setOnPreparedListener { ready = true; it.seekTo(0); follow() }
            p.setOnErrorListener { _, _, _ -> close(); alpha = 0f; true } // the page stays plain
            p.prepareAsync()
        } catch (_: Exception) { close() }
    }

    /** Fills the page and cuts off what is too much, like the still ones. */
    private fun fill() {
        if (wide == 0 || high == 0 || width == 0 || height == 0) return
        val by = maxOf(width / wide.toFloat(), height / high.toFloat())
        setTransform(Matrix().apply { setScale(wide * by / width, high * by / height, width / 2f, height / 2f) })
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fill()
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { close(); return true }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    fun close() { ready = false; player?.release(); player = null; surface?.release(); surface = null }
}
