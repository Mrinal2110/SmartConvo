package app.smartconvo.ui

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Box
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Confidence
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.Origin

/**
 * Spotlight, step 1: tapping an answer's source opens the file at the cited passage with the passage marked,
 * so the answer can be seen in the file itself.
 *
 * Only a citation that still matches the file is marked: its revision must be the current one and the quoted
 * characters must still be there. Otherwise nothing is lit and the caller says the file changed.
 */
internal object SourceJump {

    /** One place to mark: the block, the exact characters, and the block's box on its PDF page when known. */
    data class Mark(val ordinal: Int, val start: Int, val end: Int, val page: Int?, val box: Box?, val scanned: Boolean)

    /** Citations of [a] in [docId] that still match the current file, in answer order. */
    fun marks(vm: AppViewModel, a: AnswerRecord, docId: String): List<Mark> {
        val doc = vm.document(docId) ?: return emptyList()
        return a.citations.filter { it.docId == docId && fresh(vm, it) }.distinctBy { it.blockOrdinal to it.start }.mapNotNull { c ->
            val b = doc.blocks.getOrNull(c.blockOrdinal) ?: return@mapNotNull null
            Mark(c.blockOrdinal, c.start, c.end, c.locator.page ?: b.locator.page, b.box, b.origin != Origin.TYPED)
        }
    }

    /** True when the quoted words are still at the cited place in the current revision. */
    fun fresh(vm: AppViewModel, c: Citation): Boolean {
        return matches(vm.blockText(c.docId, c.revision, c.blockOrdinal), c)
    }

    /** [now] is the cited block's current text (null when the revision was replaced or removed). */
    fun matches(now: String?, c: Citation): Boolean {
        if (now == null || c.start < 0 || c.end < c.start || c.end > now.length || c.end > c.blockText.length) return false
        return now.substring(c.start, c.end) == c.spanText
    }

    /** A cited [box] in page points as a rectangle on a page drawn [w] by [h] pixels: left, top, right, bottom. */
    fun onPage(box: Box, pageW: Float, pageH: Float, w: Float, h: Float): FloatArray {
        val sx = w / pageW; val sy = h / pageH
        return floatArrayOf((box.x0 * sx).coerceIn(0f, w), (box.y0 * sy).coerceIn(0f, h), (box.x1 * sx).coerceIn(0f, w), (box.y1 * sy).coerceIn(0f, h))
    }

    /**
     * Where the first (or [pick]ed) source of [a] opens, or null when it no longer matches the file.
     * A kept PDF opens on its page with every cited passage on it marked; any other file opens in dore's
     * text view at the exact words, so the place is never lost to another app.
     */
    fun dest(vm: AppViewModel, a: AnswerRecord, pick: Citation? = null): Dest? {
        val c = pick ?: a.citations.firstOrNull() ?: return null
        if (!fresh(vm, c)) return null
        val doc = vm.document(c.docId) ?: return null
        val unsure = a.confidence == Confidence.UNSURE
        return if (doc.format == DocFormat.PDF && vm.originals.has(c.docId)) {
            val marks = marks(vm, a, c.docId)
            Dest.FileView(c.docId, page = c.locator.page ?: doc.blocks.getOrNull(c.blockOrdinal)?.locator?.page, marks = marks.map { it.ordinal }, unsure = unsure)
        } else {
            Dest.WhatDoreRead(c.docId, c.blockOrdinal, start = c.start, end = c.end)
        }
    }

    /** Where a single cited block (a key fact) opens: its PDF page with the block marked, or the text view at it. */
    fun block(vm: AppViewModel, docId: String, ordinal: Int?): Dest {
        val doc = vm.document(docId)
        val b = ordinal?.let { doc?.blocks?.getOrNull(it) }
        return when {
            doc?.format == DocFormat.PDF && vm.originals.has(docId) -> Dest.FileView(docId, page = b?.locator?.page, marks = listOfNotNull(b?.ordinal))
            vm.originals.has(docId) && b == null -> Dest.FileView(docId)
            else -> Dest.WhatDoreRead(docId, ordinal)
        }
    }

    /** Opens the source, or says why it can't be shown as proof. */
    fun open(vm: AppViewModel, nav: Navigator, context: android.content.Context, a: AnswerRecord, pick: Citation? = null) {
        val c = pick ?: a.citations.firstOrNull() ?: return
        val d = dest(vm, a, pick)
        if (d != null) { nav.push(d); return }
        android.widget.Toast.makeText(context, "This file changed since this answer. Ask again to see the current page.", android.widget.Toast.LENGTH_LONG).show()
        vm.track(app.smartconvo.communities.Event.SOURCE_CHANGED)
        // Still let them look at the file, unmarked.
        if (vm.document(c.docId) != null) nav.push(if (vm.originals.has(c.docId)) Dest.FileView(c.docId) else Dest.WhatDoreRead(c.docId))
    }
}
