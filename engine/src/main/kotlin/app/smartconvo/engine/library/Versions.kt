package app.smartconvo.engine.library

import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision

/**
 * Tells when two documents are versions of the same thing ("Leave Policy 2023" and "Leave Policy 2025",
 * "Old Shop Notice" and "Shop Notice", "Rent agreement v2") and which one is newer. Used so a newer version
 * answers instead of a "your documents don't agree" question; the older value is still mentioned.
 * Only clear signals count: a later year, a higher version number, or old/new words. Otherwise: no order.
 */
object Versions {
    private val YEAR = Regex("\\b(19[5-9]\\d|20\\d\\d)\\b")
    private val VERSION = Regex("\\b(?:v|ver|version|rev|revision)\\s*\\.?\\s*(\\d{1,3})\\b", RegexOption.IGNORE_CASE)
    private val OLD = Regex("\\b(?:old|older|previous|prev|outdated|superseded|archived?|former)\\b", RegexOption.IGNORE_CASE)
    private val NEW = Regex("\\b(?:new|newer|latest|revised|updated|current|amended|final)\\b", RegexOption.IGNORE_CASE)
    private val NOISE = setOf("copy", "draft", "final", "the", "of", "and", "doc", "document", "file", "scan", "scanned", "pdf")

    /** Words that name the document, without years, versions and old/new words. */
    fun family(d: DocumentRevision): Set<String> = words(titleText(d))

    private fun titleText(d: DocumentRevision): String {
        val name = d.name.substringBeforeLast('.')
        val heading = d.blocks.firstOrNull { it.kind == BlockKind.HEADING || it.kind == BlockKind.LINE || it.kind == BlockKind.PARAGRAPH }
            ?.text?.lineSequence()?.firstOrNull()?.takeIf { it.length <= 60 }.orEmpty()
        return "$name $heading"
    }

    private fun words(s: String): Set<String> =
        s.lowercase().replace(YEAR, " ").replace(VERSION, " ").replace(OLD, " ").replace(NEW, " ")
            .split(Regex("[^\\p{L}]+")).filter { it.length > 1 && it !in NOISE }.map { it.removeSuffix("s") }.toSet()

    fun sameFamily(a: DocumentRevision, b: DocumentRevision): Boolean {
        val fa = family(a); val fb = family(b)
        if (fa.isEmpty() || fb.isEmpty()) return false
        val inter = fa.intersect(fb).size.toDouble()
        return inter / minOf(fa.size, fb.size) >= 0.75
    }

    /** A number that grows with newness, or null when the document carries no signal. */
    private fun rank(d: DocumentRevision): Triple<Int?, Int?, Int> {
        val t = titleText(d)
        val year = YEAR.findAll(t).map { it.value.toInt() }.maxOrNull()
        val ver = VERSION.find(t)?.groupValues?.get(1)?.toInt()
        val word = when { OLD.containsMatchIn(t) -> -1; NEW.containsMatchIn(t) -> 1; else -> 0 }
        return Triple(year, ver, word)
    }

    /** The newer of two versions of one document, or null when they are not versions or the order is unclear. */
    fun newer(a: DocumentRevision, b: DocumentRevision): DocumentRevision? {
        if (a.docId == b.docId || !sameFamily(a, b)) return null
        val (ya, va, wa) = rank(a); val (yb, vb, wb) = rank(b)
        if (ya != null && yb != null && ya != yb) return if (ya > yb) a else b
        if (va != null && vb != null && va != vb) return if (va > vb) a else b
        if (va != null && vb == null && wb <= 0) return a
        if (vb != null && va == null && wa <= 0) return b
        if (wa != wb) return if (wa > wb) a else b
        return null
    }

    /** The one newest document among [docs] when every other one is an older version of it; else null. */
    fun newest(docs: Collection<DocumentRevision>): DocumentRevision? {
        val list = docs.distinctBy { it.docId }
        if (list.size < 2) return null
        val top = list.firstOrNull { cand -> list.all { it.docId == cand.docId || newer(cand, it)?.docId == cand.docId } }
        return top
    }
}
