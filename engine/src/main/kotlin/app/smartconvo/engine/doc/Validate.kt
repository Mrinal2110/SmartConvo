package app.smartconvo.engine.doc

import app.smartconvo.engine.BlockKind

/**
 * The rules every DoRe document keeps, whichever reader made it. Import checks it, and tests run it on
 * every sample and look-alike document. An empty list means the document is well formed.
 */
object Validate {
    fun problems(doc: DoreDoc): List<String> = buildList {
        val n = doc.blocks.size
        if (n == 0) add("no blocks")
        doc.blocks.forEachIndexed { i, node ->
            val b = node.block
            fun bad(what: String) = add("block $i: $what")
            if (b.ordinal != i) bad("id ${b.ordinal} out of order")
            if (b.text.isBlank()) bad("empty text")
            if (b.text.any { it == '\u0000' || it == '�' }) bad("broken characters")
            b.locator.page?.let { p -> if (p < 1 || doc.pageCount != null && p > doc.pageCount) bad("page $p outside 1..${doc.pageCount}") }
            b.box?.let { x -> if (x.x0 > x.x1 || x.y0 > x.y1) bad("box corners swapped") }
            for (f in b.fields) if (f.start < 0 || f.end > b.text.length || f.start >= f.end) bad("field span ${f.start}..${f.end} outside text")
            if (b.kind == BlockKind.CELL && (b.locator.table == null || b.locator.row == null || b.locator.column == null)) bad("table cell without table/row/column")
            if (node.type == NodeType.HEADING && (node.level == null || node.level !in 1..9)) bad("heading without level")
            if (node.type != NodeType.HEADING && b.level != null) bad("level on a non-heading")
            b.confidence?.let { c -> if (c !in 0f..1f) bad("confidence $c outside 0..1") }
            if (node.type == NodeType.LIST_ITEM && node.list == null) bad("list item without marker")
            node.part?.let { k -> if (k !in doc.outline.indices || doc.outline[k].titleBlock > i) bad("part $k does not contain it") }
        }
        doc.outline.forEachIndexed { k, o ->
            if (o.titleBlock !in 0 until n) add("part $k: title block ${o.titleBlock} missing")
            if (!o.body.isEmpty() && (o.body.first < 0 || o.body.last >= n)) add("part $k: body ${o.body} outside blocks")
            if (o.parent >= k) add("part $k: parent ${o.parent} after it")
            if (o.parent >= 0 && doc.outline[o.parent].level >= o.level) add("part $k: parent is not higher")
        }
        doc.tables.forEach { t ->
            for (r in t.rows) for (c in r.cells) if (c != null && (c !in 0 until n || doc.blocks[c].block.kind != BlockKind.CELL)) add("table ${t.id}: cell $c is not a table cell")
        }
        doc.lists.forEachIndexed { k, l ->
            for (it in l.items) if (it !in 0 until n || doc.blocks[it].type != NodeType.LIST_ITEM) add("list $k: item $it is not a list item")
        }
        doc.pages.forEachIndexed { k, p -> if (p.page != k + 1) add("page entry $k says ${p.page}") }
    }
}
