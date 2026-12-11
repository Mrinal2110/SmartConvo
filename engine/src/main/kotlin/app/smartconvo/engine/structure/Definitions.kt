package app.smartconvo.engine.structure

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Text

/** A defined term: '(e) "employee" means …'. [meaningStart] is where the meaning starts in the block text. */
data class Definition(val term: String, val key: String, val doc: DocumentRevision, val block: Block, val meaningStart: Int)

object Definitions {
    private val DEFINES = Regex(
        "[\"“'‘]([^\"”'’]{2,50})[\"”'’]+\\s*,?\\s*(?:in relation to [^,]{2,80},\\s*)?(?:means|shall mean|includes|shall include|shall be deemed to (?:consist of|include)|refers to|is defined as)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun of(docs: List<DocumentRevision>): List<Definition> = docs.flatMap { d ->
        d.blocks.filter { it.kind != BlockKind.FURNITURE && it.kind != BlockKind.CELL }.mapNotNull { b ->
            val m = DEFINES.find(b.text)?.takeIf { it.range.first < 40 } ?: return@mapNotNull null
            val term = m.groupValues[1].trim()
            Definition(term, Text.tokens(term).joinToString(" "), d, b, m.range.last + 1)
        }
    }
}
