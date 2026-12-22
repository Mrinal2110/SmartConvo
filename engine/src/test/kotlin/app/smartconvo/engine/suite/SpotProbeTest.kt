package app.smartconvo.engine.suite

import app.smartconvo.engine.*
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.layout.SpanBoxes
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.Color
import java.io.*
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * What Spotlight would light for 346 questions on made-up PDFs. Not a pass or fail test: it writes log.tsv
 * and pictures to /tmp/spot for a person to read. It runs only when SPOT_PROBE is set:
 * SPOT_PROBE=1 ./gradlew :engine:test --tests '*SpotProbeTest'
 */
class SpotProbeTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata") }.first { it.isDirectory }
    private val out by lazy { File("/tmp/spot").apply { deleteRecursively(); mkdirs() } }
    private val log = StringBuilder("set\tfile\tquestion\toutcome\tkind\tpage\tnote\tspan\tlit\tanswer\n")
    private var n = 0

    private fun pdf(pages: List<List<String>>, rotate: Int = 0, crop: Boolean = false, size: Float = 12f, box: PDRectangle = PDRectangle.A4): ByteArray = PDDocument().use { d ->
        for (ls in pages) {
            val p = PDPage(box); d.addPage(p)
            if (crop) p.cropBox = PDRectangle(40f, 60f, 480f, 740f)
            PDPageContentStream(d, p).use { s ->
                if (rotate == 90) s.transform(org.apache.pdfbox.util.Matrix(0f, 1f, -1f, 0f, box.width, 0f))
                s.beginText(); s.setFont(PDType1Font.HELVETICA, size); s.setLeading(size * 1.5f); s.newLineAtOffset(70f, (if (rotate == 90) box.width else box.height) - 90f)
                for (l in ls) { s.showText(l); s.newLine() }; s.endText()
            }
            p.rotation = rotate
        }
        ByteArrayOutputStream().also { d.save(it) }.toByteArray()
    }

    private fun check(set: String, name: String, bytes: ByteArray, qs: List<Pair<String, String?>>, ocr: Boolean = false, draw: Boolean = false) {
        val lib = Library("personal", InMemoryStore())
        lib.add(Importer.extract(name, bytes, if (ocr) TesseractPdf else JvmPdfGlyphs))
        val doc = lib.documents.single()
        val e = AnswerEngine(lib, { LocalDate.of(2026, 12, 22) })
        val glyphs by lazy { JvmPdfGlyphs.read(bytes).glyphs!! }
        for ((q, expect) in qs) {
            e.newConversation()
            val a = e.ask(q)
            val marks = a.citations.filter { it.docId == doc.docId }.distinctBy { it.blockOrdinal to it.start }.map { it to doc.blocks[it.blockOrdinal] }
            val page = marks.firstOrNull { (c, b) -> (c.locator.page ?: b.locator.page) != null }?.let { (c, b) -> c.locator.page ?: b.locator.page }
            val on = marks.filter { (c, b) -> (c.locator.page ?: b.locator.page) == page && b.box != null }
            var exact = 0; var para = 0
            val g = page?.let { glyphs.getOrNull(it - 1)?.glyphs }.orEmpty()
            val boxes = on.flatMap { (c, b) ->
                val r = SpanBoxes.find(g, b.box!!, c.spanText)
                if (r != null) { exact++; r } else { para++; listOf(b.box!!) }
            }
            // The words really under the light, read back from the page.
            val lit = g.filter { x -> boxes.any { b -> val cx = x.x + x.w / 2; val cy = x.y - x.size * .3f; cx in b.x0..b.x1 && cy in b.y0..b.y1 } }.joinToString("") { it.text }
            val kind = when { page == null -> if (a.citations.isEmpty()) "NO-SOURCE" else "NO-PAGE"; on.isEmpty() -> "PAGE-BUT-NOTHING-LIT"; para == 0 -> "words"; exact == 0 -> "paragraph"; else -> "mixed" }
            val note = mutableListOf<String>()
            if (page != null) {
                val key = SpanBoxes.key(lit)
                if (!ocr) for ((c, _) in on) if (SpanBoxes.key(c.spanText) !in key && c.spanText.lines().any { SpanBoxes.key(it) !in key }) note += "span-not-under-light"
                val other = marks.filter { (c, b) -> (c.locator.page ?: b.locator.page) != page }; if (other.isNotEmpty()) note += "also on p" + other.map { it.first.locator.page }.distinct()
                if (marks.size > on.size + other.size) note += "${marks.size - on.size - other.size} without box"
                if (expect != null) { val ok = expect.split("&&").all { w -> w.split("||").any { a.display.contains(it.trim(), true) } }; if (!ok) note += "WRONG-ANSWER"
                    val inLit = expect.split("&&").any { w -> w.split("||").any { SpanBoxes.key(it) in key } }; if (!inLit) note += "expected-not-lit" }
                if (boxes.isNotEmpty()) { val h = boxes.maxOf { it.y1 } - boxes.minOf { it.y0 }; val W = glyphs[page - 1].width; val dp = h * 400f / W; if (dp > 78) note += "tall ${dp.toInt()}dp"
                    val k = 400f / W; val mid = (boxes.minOf { it.y0 } + boxes.maxOf { it.y1 }) / 2
                    val d = boxes.map { b -> kotlin.math.abs((b.y0 + b.y1) / 2 - mid) * k }
                    note += "band sharp=${d.count { it <= 39 }} faint=${d.count { it > 39 && it < 75 }} hidden=${d.count { it >= 75 }}" }
            }
            log.append(listOf(set, name, q, a.outcome, kind, page, note.joinToString(","), marks.joinToString(" | ") { it.first.spanText }.take(140), lit.take(120), a.display.take(140)).joinToString("\t") { it.toString().replace("\n", " / ").replace("\t", " ") }).append("\n")
            if (page != null && (draw || kind != "words" && n < 60)) runCatching {
                PDDocument.load(bytes).use { d ->
                    val img = PDFRenderer(d).renderImage(page - 1, 1.4f)
                    val gr = img.createGraphics(); val cb = d.getPage(page - 1).let { if (it.rotation % 180 != 0) it.cropBox.height to it.cropBox.width else it.cropBox.width to it.cropBox.height }
                    val sx = img.width / cb.first; val sy = img.height / cb.second
                    gr.color = Color(255, 190, 0, 110)
                    for (b in boxes) gr.fillRect(((b.x0 - 2) * sx).toInt(), ((b.y0 - 2) * sy).toInt(), ((b.x1 - b.x0 + 4) * sx).toInt(), ((b.y1 - b.y0 + 4) * sy).toInt())
                    ImageIO.write(img, "png", File(out, "%03d-%s-%s.png".format(n++, set, q.replace(Regex("[^A-Za-z0-9]+"), "-").take(40))))
                }
            }
        }
        File(out, "log.tsv").writeText(log.toString())
    }

    @Test fun probe() {
        if (System.getenv("SPOT_PROBE") == null) return
        val body = listOf("LEAVE POLICY", "", "Annual leave is 24 days a year. Sick leave needs a doctor's note", "only when it is longer than 3 days in a row. Unused annual leave", "can be carried over up to 10 days.", "", "The notice period is 60 days for all staff.")
        val qs = listOf<Pair<String, String?>>("When do I need a doctor's note for sick leave?" to "3 days", "What is the notice period?" to "60 days", "How many days of annual leave?" to "24")
        check("plain", "Leave.pdf", pdf(listOf(body)), qs, draw = true)
        check("cropped", "Leave.pdf", pdf(listOf(body), crop = true), qs, draw = true)
        check("turned", "Leave.pdf", pdf(listOf(body), rotate = 90), qs, draw = true)
        check("repeat", "Fees.pdf", pdf(listOf(listOf("FEES", "", "The late fee is 500 rupees. The desk is open until noon. The late fee is 500 rupees."))), listOf("What is the late fee?" to "500"), draw = true)
        check("long", "Manual.pdf", pdf((1..320).map { p -> if (p == 250) listOf("Warranty", "", "The pump warranty lasts 36 months from the date of purchase.") else listOf("Chapter note $p", "", "This page describes part number ${1000 + p} of the assembly in general words.") }), listOf("How long is the pump warranty?" to "36 months"), draw = true)
        check("under300", "Manual.pdf", pdf((1..290).map { p -> if (p == 250) listOf("Warranty", "", "The pump warranty lasts 36 months from the date of purchase.") else listOf("Chapter note $p", "", "This page describes part number ${1000 + p} of the assembly in general words.") }), listOf("How long is the pump warranty?" to "36 months"), draw = true)
        for (np in listOf(5, 60, 290)) {
            val b = pdf((1..np).map { p -> if (p == 3) listOf("Warranty", "", "The pump warranty lasts 36 months from the date of purchase.", "Keep the bill and show it when you ask for a repair.") else listOf("Part ${p * 7 % 101} care", "", listOf("Oil the hinge each week with a drop of light oil.", "Check the belt for cracks and replace it if worn.", "Store the tank in a dry room away from sunlight.", "Wipe the glass with a soft cloth after each use.")[p % 4], "Ask the dealer about item ${p * 31}.") })
            val l = Library("personal", InMemoryStore()); l.add(Importer.extract("M.pdf", b, JvmPdfGlyphs)); println("NP $np " + l.documents.single().blocks.filter { it.locator.page == 3 }.map { "${it.kind} ${it.box} ${it.text}" })
            check("pages$np", "Manual$np.pdf", b, listOf("How long is the pump warranty?" to "36 months"))
        }
        run { val b = pdf(listOf(body)); val l = Library("personal", InMemoryStore()); l.add(Importer.extract("M.pdf", b, ConversationSuite.JvmPdf)); println("NOGLYPH " + l.documents.single().blocks.map { "${it.kind} ${it.locator.page} ${it.box}" }) }
        for (f in listOf("Scanned-Receipt.pdf", "Scanned-Receipt-Tilted.pdf", "Scanned-Receipt-Photo.pdf")) check("scan", f, File(root, "scanned/$f").readBytes(), listOf("What is the total?" to null, "What is the date?" to null), ocr = true, draw = true)
        for (set in listOf("lookalike/questions.tsv", "lookalike/paraphrases.tsv")) {
            val by = LinkedHashMap<String, MutableList<Pair<String, String?>>>(); var file = ""
            for (l in File(root, set).readLines()) { if (l.startsWith("== ")) file = l.substringAfter("@", "").trim() else if (l.isNotBlank() && !l.startsWith("#") && file.endsWith(".pdf") && "," !in file) l.split("\t").let { if (it[0] != "followup" && it[0] != "follow-up") by.getOrPut(file) { mutableListOf() } += it[1] to it[2] } }
            for ((f, q) in by) check(set.substringAfter("/").substringBefore("."), f, File(root, "lookalike/$f").readBytes(), q.distinct())
        }
        val med = File(root, "medical-dev/questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split("\t") }.filter { it[2].endsWith(".pdf") }
        for ((f, r) in med.groupBy { it[2] }) check("medical", f, File(root, "medical-dev/$f").readBytes(), r.map { it[3] to it[4].takeIf { x -> x != "-" } })
    }
}
