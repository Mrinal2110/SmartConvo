package app.smartconvo.engine.qa

import app.smartconvo.engine.*
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.index.Text

/** Quote nearby qualifications verbatim. Never join unrelated sections, table cells or pages. */
internal object PassageProof {
    private val qualifier = Regex(
        """\b(only|unless|except(?:ion[s]?|ed)?|excluding|excluded|subject to|provided that|however|does not apply|not covered|not eligible|must first|conditional on)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val continuation = Regex(
        """^(?:this|that|it|these|those|the benefit|the coverage|coverage|however|only|unless|except(?:ion[s]?)?|excluding|subject to|provided that|but)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun includeConditions(answer: AnswerRecord, index: LibraryIndex): AnswerRecord {
        if (answer.outcome != Outcome.ANSWERED || answer.isIdentifier) return answer
        val source = answer.citations.singleOrNull() ?: return answer
        val doc = index.docById[source.docId] ?: return answer
        val block = doc.blocks[source.blockOrdinal]
        if (block.kind == BlockKind.CELL || block.kind == BlockKind.HEADING) return answer
        val topic = Text.contentTokens(source.spanText).toSet() - setOf("covered", "allowed", "available")
        val extra = mutableListOf<Citation>()
        for (i in block.ordinal..minOf(block.ordinal + 2, doc.blocks.lastIndex)) {
            val b = doc.blocks[i]
            if (b.kind == BlockKind.CELL || b.kind == BlockKind.HEADING ||
                b.locator.page != block.locator.page || b.locator.heading != block.locator.heading) break
            // The next numbered part of an act ("6. Eviction.—…") is another section, not a condition on this one.
            if (i > block.ordinal && app.smartconvo.engine.structure.Outline.BARE_ACT.containsMatchIn(b.text)) break
            val from = if (i == block.ordinal) source.end else 0
            val rest = b.text.substring(from)
            for (range in Text.sentences(rest)) {
                val sentence = rest.substring(range)
                val related = continuation.containsMatchIn(sentence) ||
                    Text.contentTokens(sentence).any { it in topic }
                if (!related) return append(answer, extra)
                if (!qualifier.containsMatchIn(sentence) || extra.size == 2) return append(answer, extra)
                extra += Citation(doc.docId, doc.revision, doc.name, i, b.locator,
                    from + range.first, from + range.last + 1, b.text)
            }
        }
        return append(answer, extra)
    }

    private fun append(answer: AnswerRecord, extra: List<Citation>): AnswerRecord {
        if (extra.isEmpty()) return answer
        return answer.copy(
            display = answer.display + extra.joinToString("") { " “${it.spanText}”" },
            citations = answer.citations + extra,
        )
    }
}
