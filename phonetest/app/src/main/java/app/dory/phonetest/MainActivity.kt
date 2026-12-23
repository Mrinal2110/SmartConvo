package app.dory.phonetest

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.animation.doOnEnd
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.concurrent.thread

/** A list of files; each opens as details, a preview, full screen and a download, as in the 0.9.95 design. */
class MainActivity : ComponentActivity() {
    class Item(val name: String, val about: String, val runToTheEnd: Boolean = false, val load: () -> ByteArray)
    class Result(var millis: Long? = null, var fine: Boolean? = null, var note: String? = null, var alarms: Set<String> = emptySet())

    val items = listOf(
        sample("The-cat-minds-the-shop.pdf", "A comic in a PDF, three pages."),
        sample("Two-boats.jpg", "A painting. You should see all of it."),
        sample("Invoice-INV-2026-0417.docx", "A Word file with a table."),
        sample("Split-the-bill.html", "A small tool. Change the numbers, then go full screen: they should stay."),
        sample("Rain.html", "An animation. Is it smooth? Tap it to make ripples."),
        sample("Wide-page.html", "A page made for a computer. You should see all of it."),
        sample("Rangoli.py", "Python code that draws a rangoli."),
        sample("Safety-check.html", "A page that tries to get out. Every line should say Blocked.", runToTheEnd = true),
        sample("Break-in.html", "Hostile code after the phone's files. The app should close it and say why."),
        sample("Never-stops.html", "A page that gets stuck on purpose. The app should close it."),
    ).toMutableList()
    val results = LinkedHashMap<String, Result>()

    /** What is open now: a [SealedWeb], [PdfPages], [Picture] or a message. */
    var content: View? = null
        private set
    var isFull = false
        private set

    private lateinit var root: FrameLayout
    private var detail: FrameLayout? = null
    private lateinit var column: LinearLayout
    private lateinit var slot: View
    private lateinit var stage: FrameLayout
    private lateinit var bar: LinearLayout
    private var open: Item? = null
    private var bytes: ByteArray? = null

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = if (isFull) full(false) else closeFile()
    }
    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addPicked) }
    private val saveAs = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = bytes
        if (uri != null && data != null) contentResolver.openOutputStream(uri)?.use { it.write(data) }
    }

    private fun sample(name: String, about: String, runToTheEnd: Boolean = false) = Item(name, about, runToTheEnd) { assets.open("s/$name").use { it.readBytes() } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
        onBackPressedDispatcher.addCallback(this, back)
        list()
    }

    override fun onStart() { super.onStart(); (content as? SealedWeb)?.sleep(false) }
    override fun onStop() { (content as? SealedWeb)?.sleep(true); super.onStop() }

    // ---- the list

    private fun list() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(28)) }
        col.addView(text("Dory phone test", 24f, bold = true))
        col.addView(text("Open each file, look at the preview, go full screen and come back. Then tell me if it looks right.", 15f, GREY), gap(6))
        for (item in items) {
            val r = results[item.name]
            val mark = when { r?.fine == true -> "Looks right"; r?.fine == false -> "Something's off"; r != null -> "Opened"; else -> "" }
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = round(CARD); setPadding(dp(16), dp(13), dp(16), dp(13))
                addView(text(item.name, 16f, bold = true))
                addView(text(item.about, 14f, GREY))
                if (mark.isNotEmpty()) addView(text(mark, 13f, if (r?.fine == false) RED else BLUE, bold = true))
                setOnClickListener { openFile(item) }
            }, gap(10))
        }
        col.addView(button("Open a file from your phone", false) { pick.launch(arrayOf("*/*")) }, gap(18))
        col.addView(button("Send the results", true) { sendResults() }, gap(10))
        root.removeAllViews()
        root.addView(ScrollView(this).apply { addView(col) }, MATCH_PARENT, MATCH_PARENT)
    }

    private fun addPicked(uri: Uri) {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "My file"
        val item = Item(name, "Your own file.") { contentResolver.openInputStream(uri)!!.use(::upTo25MB) }
        items.removeAll { it.name == name }
        items.add(0, item)
        list()
        openFile(item)
    }

    /** Dory's own limit. A huge file is refused before it fills the memory. */
    private fun upTo25MB(from: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val part = ByteArray(1 shl 16)
        while (true) {
            val n = from.read(part)
            if (n < 0) return out.toByteArray()
            out.write(part, 0, n)
            require(out.size() <= 25 shl 20) { "It is bigger than 25 MB." }
        }
    }

    // ---- one file

    fun openFile(item: Item) {
        open = item
        bytes = null
        val result = results.getOrPut(item.name) { Result() }.apply { note = null }
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(8), dp(6), 0)
            addView(text(item.name, 18f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(tap("Close") { closeFile() })
        })
        val facts = text("Opening", 14f, GREY).apply { setPadding(dp(18), 0, dp(18), dp(12)) }
        column.addView(facts)
        slot = View(this)
        column.addView(slot, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        column.addView(row(button("Full screen", false) { full(true) }, button("Download", true) { download() }))
        column.addView(row(button("Looks right", false) { result.fine = true; closeFile() }, button("Something's off", false) { result.fine = false; closeFile() }).apply { setPadding(dp(18), 0, dp(18), dp(14)) })
        stage = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE; setBackgroundColor(Color.WHITE)
            addView(tap("Back") { full(false) })
            addView(text(item.name, 15f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(tap("Download") { download() })
        }
        val d = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            addView(column, MATCH_PARENT, MATCH_PARENT)
            addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, 0))
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, dp(BAR)))
            isClickable = true
        }
        detail = d
        isFull = false
        root.addView(d, MATCH_PARENT, MATCH_PARENT)
        // The preview sits exactly over its gap in the column, and follows it when the keyboard or a turn moves it.
        slot.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (t != ot || b != ob) stage.post { place() } }
        d.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) stage.post { place() } }
        back.isEnabled = true
        val began = SystemClock.elapsedRealtime()
        fun opened(kind: String, millis: Long) { result.millis = millis; facts.text = "$kind, opened in ${"%.1f".format(millis / 1000f)} seconds" }
        fun sorry(why: String) { result.note = why; facts.text = why; show(text(why, 16f).apply { gravity = Gravity.CENTER; setPadding(dp(30), dp(30), dp(30), dp(30)) }) }
        thread {
            val made = runCatching {
                val data = item.load()
                val ext = item.name.substringAfterLast('.', "").lowercase()
                val html = when {
                    ext == "pdf" || ext in Picture.ENDINGS -> null
                    ext == "py" -> assets.open("python.html").use { it.readBytes() }.decodeToString()
                        .replace("/*SRC*/\"\"", JSONObject.quote(data.decodeToString()).replace("<", "\\u003c")).toByteArray()
                    ext == "html" || ext == "htm" -> data
                    ext == "js" -> ("<!doctype html><meta charset=\"utf-8\"><body><script>" + data.decodeToString() + "</script>").toByteArray()
                    else -> ReadingPage.of(item.name, data).toByteArray()
                }
                val pdf = if (ext == "pdf") File(cacheDir, "open.pdf").apply { writeBytes(data) } else null
                Triple(data, html, pdf)
            }
            runOnUiThread {
                if (open !== item || detail !== d) return@runOnUiThread
                val (data, html, pdf) = made.getOrElse { sorry("This file couldn't be opened. ${it.message.orEmpty()}"); return@runOnUiThread }
                bytes = data
                val code = kind(item.name) != "Document"
                if (html != null && code && !SealedWeb.canRunCode) sorry(TOO_OLD)
                else if (html != null) {
                    lateinit var web: SealedWeb
                    web = SealedWeb(this, html, code, !item.runToTheEnd, { opened(kind(item.name), SystemClock.elapsedRealtime() - began) }, { if (content === web) { result.alarms = web.alarms; sorry(it) } })
                    show(web)
                } else if (pdf == null) runCatching { Picture(this, data) }.onSuccess {
                    show(it)
                    it.post { opened("Picture", SystemClock.elapsedRealtime() - began) }
                }.onFailure { sorry("This picture couldn't be opened. ${it.message.orEmpty()}") }
                else runCatching { PdfPages(this, pdf) }.onSuccess {
                    show(it)
                    it.post { opened(if (it.count == 1) "PDF, 1 page" else "PDF, ${it.count} pages", SystemClock.elapsedRealtime() - began) }
                }.onFailure { sorry("This PDF couldn't be opened. ${it.message.orEmpty()}") }
            }
        }
    }

    private fun kind(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "py" -> "Python"; "html", "htm", "js" -> "Web page"; else -> "Document"
    }

    private fun show(v: View) {
        closeContent()
        content = v
        stage.addView(v, MATCH_PARENT, MATCH_PARENT)
    }

    private fun closeContent() {
        when (val c = content) {
            is SealedWeb -> { open?.let { results[it.name]?.alarms = c.alarms }; c.firstError?.let { e -> open?.let { results[it.name]?.run { if (note == null) note = "Its own code said: $e" } } }; c.close() }
            is PdfPages -> c.close()
        }
        (content?.parent as? FrameLayout)?.removeView(content)
        content = null
    }

    fun closeFile() {
        closeContent()
        open = null; detail = null; isFull = false
        back.isEnabled = false
        list()
    }

    private fun place() {
        val d = detail ?: return
        val p = stage.layoutParams as FrameLayout.LayoutParams
        val top = if (isFull) dp(BAR) else slot.top
        val high = if (isFull) d.height - dp(BAR) else slot.height
        if (p.topMargin != top || p.height != high) { p.topMargin = top; p.height = high; stage.layoutParams = p }
    }

    /**
     * The same view grows and shrinks, so nothing restarts and the reader's place is kept. It takes its big size at once
     * and is uncovered by the animation, because a page that changes size on every frame would stutter.
     */
    fun full(on: Boolean) {
        val d = detail ?: return
        if (isFull == on || content == null) return
        isFull = on
        val move = (slot.top - dp(BAR)).toFloat()
        val small = slot.height
        val big = d.height - dp(BAR)
        fun at(f: Float) {
            stage.translationY = move * (1 - f)
            stage.clipBounds = Rect(0, 0, d.width, (small + (big - small) * f).toInt())
            column.alpha = 1 - f
            bar.alpha = f
        }
        if (on) place()
        bar.visibility = View.VISIBLE
        at(if (on) 0f else 1f)
        ValueAnimator.ofFloat(if (on) 0f else 1f, if (on) 1f else 0f).apply {
            duration = 300
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { at(it.animatedValue as Float) }
            doOnEnd {
                stage.translationY = 0f
                stage.clipBounds = null
                column.visibility = if (on) View.INVISIBLE else View.VISIBLE
                if (!on) { bar.visibility = View.GONE; place() }
            }
            if (!on) column.visibility = View.VISIBLE
            start()
        }
    }

    // ---- download and results

    private fun download() {
        val item = open ?: return
        val data = bytes ?: return
        if (Build.VERSION.SDK_INT < 29) { saveAs.launch(item.name); return }
        val saved = runCatching {
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, item.name) })!!
            contentResolver.openOutputStream(uri)!!.use { it.write(data) }
        }.isSuccess
        Toast.makeText(this, if (saved) "Saved in your phone's Downloads" else "Couldn't save it", Toast.LENGTH_SHORT).show()
    }

    fun resultText(): String = buildString {
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        appendLine("Dory phone test")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${"%.1f".format(memory.totalMem / 1e9)} GB memory")
        appendLine("Web viewer ${WebView.getCurrentWebViewPackage()?.versionName ?: "unknown"}")
        for ((name, r) in results) {
            append(name).append(": ").append(when (r.fine) { true -> "looks right"; false -> "SOMETHING'S OFF"; null -> "not judged" })
            r.millis?.let { append(", ${it} ms") }
            r.note?.let { append(", $it") }
            if (r.alarms.isNotEmpty()) append(", ALARM: ").append(r.alarms.joinToString("; "))
            appendLine()
        }
    }

    private fun sendResults() {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, resultText()), "Send the results"))
    }

    // ---- small helpers

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun gap(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(16).toFloat() }

    private fun text(s: String, size: Float, color: Int = INK, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun tap(s: String, go: () -> Unit) = text(s, 15f, BLUE, bold = true).apply {
        minHeight = dp(48); gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0); setOnClickListener { go() }
    }

    private fun button(s: String, strong: Boolean, go: () -> Unit) = text(s, 15f, if (strong) Color.WHITE else INK, bold = true).apply {
        minHeight = dp(48); gravity = Gravity.CENTER; background = round(if (strong) INK else CARD); setOnClickListener { go() }
    }

    private fun row(a: View, b: View) = LinearLayout(this).apply {
        setPadding(dp(18), dp(12), dp(18), dp(10))
        addView(a, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
    }

    companion object {
        const val BAR = 52
        const val TOO_OLD = "This phone's web viewer is too old to run this safely. Update \"Android System WebView\" in the Play Store, then try again."
        const val INK = 0xFF16181B.toInt()
        const val GREY = 0xFF5B6169.toInt()
        const val CARD = 0xFFF0F2F4.toInt()
        const val BLUE = 0xFF0B5CAD.toInt()
        const val RED = 0xFFB3261E.toInt()
    }
}
