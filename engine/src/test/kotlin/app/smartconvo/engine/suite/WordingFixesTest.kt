package app.smartconvo.engine.suite

import app.smartconvo.engine.qa.AnswerEngine
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Wrong or missing answers found by a check with fresh, unseen wordings (Dec 2026), on made-up look-alike
 * documents plus a made-up payslip. Each one must keep its right answer.
 */
class WordingFixesTest {
    private val cases = listOf(
        Triple("Lease-Maple-Court.pdf", "what if I pay rent late", "10 %"), // the signature table's IP addresses are not money
        Triple("Offer-Letter-Harborline.pdf", "who is my manager", "Tomas Lindqvist"),
        Triple("Offer-Letter-Harborline.pdf", "who is the supervisor", "Tomas Lindqvist"),
        Triple("Statement-Mar-24-wallet.pdf", "what's left in the account", "17,488"),
        Triple("Statement-Apr-24-bank.pdf", "how much money do I have now", "55,463"),
        Triple("Invoice-QX42ZP7B.pdf", "who is this bill from", "Nimbus Cloud"),
        Triple("Invoice-QX42ZP7B.pdf", "when do I have to pay by", "March 15, 2026"),
        Triple("Payslip-Nov-2026.txt", "in hand salary", "58,850"),
        Triple("Payslip-Nov-2026.txt", "take home pay", "58,850"),
        Triple("Payslip-Nov-2026.txt", "salary kitna hai", "58,850"),
        Triple("Payslip-Nov-2026.txt", "gross salary", "70,100"),
        Triple("Payslip-Nov-2026.txt", "HRA", "16,000"),
        Triple("Payslip-Nov-2026.txt", "pf deduction", "4,800"),
    )

    @Test fun `fresh wordings keep their right answers`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "testdata/lookalike").isDirectory }
        val files = File(root, "testdata/lookalike").listFiles { f -> f.extension == "pdf" }!!.sortedBy { it.name }.map { it.name to it.readBytes() } +
            File(root, "testdata/payslip").listFiles()!!.map { it.name to it.readBytes() }
        val engine = AnswerEngine(ConversationSuite.libraryOf(files, layout = true), { LocalDate.of(2026, 12, 15) })
        val wrong = cases.mapNotNull { (doc, q, want) ->
            engine.setScope(engine.library.documents.filter { it.name == doc }.map { it.docId }.toSet())
            engine.newConversation()
            val a = engine.ask(q).display
            if (a.contains(want, ignoreCase = true)) null else "$q -> $a"
        }
        assertEquals(emptyList(), wrong)
    }
}
