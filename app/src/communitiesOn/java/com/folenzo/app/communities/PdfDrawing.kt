package com.folenzo.app.communities

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Draws somebody else's PDF in a process of its own that Android gives no rights: no internet, no files, nothing of this
 * app. A PDF made to attack the drawing code gets stuck there. It is handed one open file to read and a pipe to write the
 * finished picture to.
 */
class PdfDrawing : Service() {
    private val lock = Any()
    private var open: PdfRenderer? = null

    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                OPEN -> synchronized(lock) {
                    runCatching { open?.close() }
                    open = null
                    val file = data.readFileDescriptor()
                    val pdf = try { PdfRenderer(file) } catch (e: Exception) { file.close(); reply?.writeInt(if (e is SecurityException) LOCKED else BROKEN); return true }
                    open = pdf
                    reply?.writeInt(pdf.pageCount)
                }
                DRAW -> {
                    val index = data.readInt()
                    val wide = data.readInt()
                    val pipe = data.readFileDescriptor()
                    synchronized(lock) { ParcelFileDescriptor.AutoCloseOutputStream(pipe).use { out -> runCatching { draw(index, wide, DataOutputStream(out)) } } }
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    private fun draw(index: Int, wide: Int, out: DataOutputStream) {
        val pdf = open ?: return
        pdf.openPage(index).use { page ->
            val (w, h) = sizeOf(wide, page.width, page.height)
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            picture.eraseColor(Color.WHITE)
            page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val bytes = ByteBuffer.allocate(picture.byteCount)
            picture.copyPixelsToBuffer(bytes)
            picture.recycle()
            out.writeInt(w); out.writeInt(h)
            out.write(bytes.array())
        }
    }

    override fun onDestroy() {
        synchronized(lock) { runCatching { open?.close() }; open = null }
        super.onDestroy()
    }

    companion object {
        const val OPEN = 1
        const val DRAW = 2
        const val LOCKED = -1
        const val BROKEN = -2
        private const val TALLEST = 6

        /** [wide] pixels across, and as tall as the page asks, up to [TALLEST] times that: a page can claim any shape. */
        fun sizeOf(wide: Int, pageWidth: Int, pageHeight: Int): Pair<Int, Int> =
            wide to (wide.toLong() * pageHeight.coerceAtLeast(1) / pageWidth.coerceAtLeast(1)).coerceIn(1, wide.toLong() * TALLEST).toInt()
    }
}

/** The pages of something drawn as pictures. */
internal interface PagePictures {
    val count: Int
    /** How high a page is next to its width, when it has a shape of its own; null for paper. */
    val high: Float? get() = null
    /** What is written on a page that has been drawn, for a screen reader. */
    fun words(index: Int): String? = null
    /** The page [wide] pixels across, or null when it can't be drawn. */
    suspend fun page(index: Int, wide: Int): Bitmap?
    fun close()
}

/** The app's side of [PdfDrawing]: one open PDF. */
internal class SealedPdf private constructor(private val context: Context, private val file: File) : PagePictures, ServiceConnection {
    override var count = 0
        private set
    private val connected = CompletableDeferred<IBinder?>()
    private val turn = Mutex()
    private val closed = AtomicBoolean()
    private val kept = object : LruCache<String, Bitmap>(KEPT) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    override fun onServiceConnected(name: ComponentName, service: IBinder) { connected.complete(service) }
    override fun onServiceDisconnected(name: ComponentName) = Unit // the calls that follow fail and say so
    override fun onNullBinding(name: ComponentName) { connected.complete(null) }

    private suspend fun start() = withContext(Dispatchers.IO) {
        if (!context.bindService(Intent(context, PdfDrawing::class.java), this@SealedPdf, Context.BIND_AUTO_CREATE)) throw ApiError(0, CANT)
        val service = withTimeoutOrNull(START_MS) { connected.await() } ?: throw ApiError(0, CANT)
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                data.writeFileDescriptor(fd.fileDescriptor)
                service.transact(PdfDrawing.OPEN, data, reply, 0)
            }
            count = reply.readInt()
        } finally { data.recycle(); reply.recycle() }
        if (count == PdfDrawing.LOCKED) throw ApiError(0, "This PDF needs a password, so it can't be shown here.")
        if (count <= 0) throw ApiError(0, CANT)
    }

    override suspend fun page(index: Int, wide: Int): Bitmap? {
        val key = "$index@$wide"
        kept.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            turn.withLock {
                if (closed.get()) return@withLock null
                kept.get(key) ?: runCatching { ask(index, wide) }.getOrNull()?.also { kept.put(key, it) }
            }
        }
    }

    /** One page through a pipe. A page that takes too long is given up: closing the pipe ends the wait. */
    private suspend fun ask(index: Int, wide: Int): Bitmap? {
        val service = connected.await() ?: return null
        val (read, write) = ParcelFileDescriptor.createPipe()
        val data = Parcel.obtain()
        try {
            data.writeInt(index); data.writeInt(wide); data.writeFileDescriptor(write.fileDescriptor)
            service.transact(PdfDrawing.DRAW, data, null, IBinder.FLAG_ONEWAY)
        } finally { data.recycle(); write.close() }
        return withTimeoutOrNull(DRAW_MS) {
            suspendCancellableCoroutine { wait ->
                wait.invokeOnCancellation { runCatching { read.close() } }
                kotlin.concurrent.thread(name = "pdf page") {
                    val picture = runCatching {
                        DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(read).buffered(1 shl 16)).use { from ->
                            val w = from.readInt(); val h = from.readInt()
                            // The other process may be under attack, so what it says is checked too.
                            require(w == wide && h in 1..wide * 6)
                            val bytes = ByteArray(w * h * 4)
                            from.readFully(bytes)
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(bytes)) }
                        }
                    }.getOrNull()
                    wait.resume(picture)
                }
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { context.unbindService(this) }
        kept.evictAll()
        file.delete()
    }

    companion object {
        private const val KEPT = 48 shl 20
        private const val START_MS = 10_000L
        private const val DRAW_MS = 15_000L
        const val CANT = "This PDF couldn't be opened."

        /** Tests only: a PDF without the other process. */
        @Volatile var fake: ((ByteArray) -> PagePictures)? = null

        suspend fun open(context: Context, bytes: ByteArray): PagePictures {
            fake?.let { return it(bytes) }
            val app = context.applicationContext
            val file = withContext(Dispatchers.IO) { File(app.cacheDir, "pdf-${UUID.randomUUID()}").apply { writeBytes(bytes) } }
            val pdf = SealedPdf(app, file)
            try { pdf.start() } catch (e: Throwable) { pdf.close(); throw if (e is ApiError || e is kotlinx.coroutines.CancellationException) e else ApiError(0, CANT) }
            return pdf
        }

        /** Copies left behind when the app was closed while one was open. */
        fun sweep(context: Context) { context.cacheDir.listFiles { f -> f.name.startsWith("pdf-") }?.forEach { it.delete() } }
    }
}
