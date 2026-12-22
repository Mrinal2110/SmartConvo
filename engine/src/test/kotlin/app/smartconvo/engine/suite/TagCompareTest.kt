package app.smartconvo.engine.suite

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Chat with a tag (testdata/tag-compare, made up): files of the same kind together. A question that several files
 * answer must get every file's answer, each cited; a question that names one file must get only that one.
 */
class TagCompareTest {
    private fun dir(name: String) = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/$name") }.first { it.isDirectory }

    @Test fun `every file in the tag is used`() = run("tag-compare", mapOf(
        "rent" to listOf("Rent-Indiranagar.pdf", "Rent-Whitefield.pdf"),
        "offer" to listOf("Offer-Harbour.txt", "Offer-Quill.txt", "Offer-Zenith.txt"),
        "mixed" to listOf("Offer-Zenith.txt", "Rent-Indiranagar.pdf"),
    ))

    @Test fun `every file in the tag is used, on files the rules were not written for`() = run("tag-compare-heldout", mapOf(
        "lease" to listOf("scan_0012.pdf", "scan_0044.pdf"),
        "invoice" to listOf("Invoice-March.pdf", "Invoice-April.pdf"),
        "handbook" to listOf("Handbook-Alder.docx", "Handbook-Birch.docx"),
    ))

    @Test fun `follow-ups and other kinds of file`() = run("tag-compare-blind", mapOf(
        "cover" to listOf("Shield-Plan.docx", "Carefirst-Plan.docx"),
        "quote" to listOf("Quote-Bansal.pdf", "Quote-Deccan.pdf", "Quote-Vertex.pdf"),
        "pay" to listOf("Payslip-Aug.pdf", "Payslip-Sep.pdf"),
        "rent" to listOf("House-A.txt", "House-B.txt"),
    ))

    @Test fun `more kinds of file, unseen`() = run("tag-compare-blind2", mapOf(
        "school" to listOf("Sunrise-School.docx", "Riverbank-School.docx"),
        "loan" to listOf("Loan-Northfield.pdf", "Loan-Eastgate.pdf"),
        "phone" to listOf("Aero-5.pdf", "Bolt-X.pdf", "Cedar-Mini.pdf"),
        "gym" to listOf("Gym-Ironworks.txt", "Gym-Pulse.txt"),
    ))

    @Test fun `halls, broadband, bills and CVs, unseen`() = run("tag-compare-blind3", mapOf(
        "hall" to listOf("Lotus-Hall.pdf", "Garden-Hall.pdf"),
        "net" to listOf("Fibrely.docx", "Netnest.docx"),
        "power" to listOf("Power-June.pdf", "Power-July.pdf"),
        "cv" to listOf("CV-Neel.txt", "CV-Pia.txt"),
    ))

    @Test fun `meal plans and repair bills`() = run("tag-compare-meals", mapOf(
        "meals" to listOf("Annapurna-Meals.docx", "Tiffin-Tree.docx"),
        "repair" to listOf("Repair-March.docx", "Repair-August.docx"),
    ))

    private fun run(set: String, tags: Map<String, List<String>>) {
        val dir = dir(set)
        val failed = mutableListOf<String>()
        // The order files were added in must not matter: each question is asked with the files both ways round.
        for (reversed in listOf(false, true)) {
            val names = tags.values.flatten().distinct().sorted().let { if (reversed) it.reversed() else it }
            val library = ConversationSuite.libraryOf(names.map { it to File(dir, it).readBytes() })
            val engine = AnswerEngine(library, { LocalDate.of(2026, 12, 21) })
            for (row in File(dir, "questions.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }) {
                val files = tags.getValue(row[0])
                engine.setScope(library.documents.filter { it.name in files }.map { it.docId }.toSet())
                engine.newConversation()
                // "first question >> follow-up": the last answer is checked.
                val a = row[1].split(" >> ").map { engine.ask(it) }.last()
                val cited = a.citations.map { it.docName }.toSet()
                val want = when (row[3]) { "both", "all" -> files.toSet(); "" -> emptySet(); else -> row[3].split(',').toSet() }
                val ok = if (row[2] == "-") a.outcome == Outcome.MISSING
                else a.outcome != Outcome.MISSING && row[2].split("||").any { alt ->
                    alt.split("&&").all { if (it.startsWith("!")) !a.display.contains(it.drop(1), true) else a.display.contains(it, true) }
                } && cited.containsAll(want)
                val honest = row.getOrNull(4) == "known miss" && a.outcome in setOf(Outcome.MISSING, Outcome.CLARIFICATION)
                println("TAG $set ${if (ok) "PASS" else "FAIL"} ${if (reversed) "B" else "A"} | ${row[0]} | ${row[1]} | ${a.outcome} | ${a.display.replace("\n", " / ")} | ${a.citations.joinToString("; ") { it.label() }} | ${engine.lastRoute}")
                if (!ok && !honest) failed += "${row[0]}: ${row[1]} -> ${a.display}"
            }
        }
        assertEquals(emptyList(), failed)
    }
}
