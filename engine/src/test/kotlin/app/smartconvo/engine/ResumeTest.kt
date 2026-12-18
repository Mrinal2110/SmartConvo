package app.smartconvo.engine

import app.smartconvo.engine.extract.PdfPages
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Regression tests from a real phone session with a résumé PDF. The fixture is the page text
 * PDFBox 2.0.27 produces with sortByPosition (as PdfBoxTextSource does), contact line redacted.
 */
class ResumeTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val pages = (1..3).map { javaClass.getResource("/resume/page$it.txt")!!.readText() }

    private fun engine(pageTexts: List<String> = pages): AnswerEngine {
        val l = Library("personal", InMemoryStore())
        assertIs<CommitResult.Committed>(l.add(PdfPages.build("MM - D&A 7.1 (1).pdf", pageTexts)))
        return AnswerEngine(l, today = { today })
    }

    /** The same text as an earlier import stored it: each page one run-on paragraph. */
    private fun legacyEngine(): AnswerEngine = engine(pages.map { p -> p.lines().joinToString(" ") { it.trim() } })

    private fun AnswerEngine.say(q: String) = ask(q).display

    private fun assertHas(answer: String, vararg parts: String) =
        parts.forEach { assertTrue(answer.contains(it), "expected “$it” in: $answer") }

    @Test fun `year inside a job's date range names the employer`() {
        val e = engine()
        assertHas(e.say("where did arvind work in 2020"), "Northpeak Media", "Aug 2019 – Mar 2023")
        assertHas(e.say("where did arvind work in 2018"), "Tellwave Systems", "Brookline Retail")
        assertHas(e.say("what was he doing in 2016"), "Lotus Lane Solutions")
        assertHas(e.say("where did arvind work in 2012"), "None of the dated entries", "2012", "Jan 2015")
    }

    @Test fun `when did X work at an employer gives the dates`() {
        val e = engine()
        val a = e.ask("when did arvind work in northpeak")
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertHas(a.display, "Northpeak Media", "Aug 2019 to Mar 2023")
        assertFalse(a.display.contains("Analytics Tools"))
        assertHas(e.say("when did arvind work at Brookline Retail"), "Feb 2017 to May 2018")
        assertHas(e.say("how long did arvind work at northpeak?"), "3 years and 7 months")
        assertHas(e.say("when did arvind work at Microsoft"), "I don't see Microsoft", "Northpeak Media (2019 to 2023)")
    }

    @Test fun `list questions get a short list, details only when asked`() {
        val e = engine()
        val a = e.say("where has he worked?").let { e.newConversation(); e.say("where has arvind worked?") }
        assertHas(a, "Northpeak Media (2019 to 2023)", "Brookline Retail (2017 to 2018)", "Lotus Lane Solutions (2015 to 2016)", "(2025 to now)")
        assertFalse(a.contains("Senior Analytics Lead"), a) // job titles only when asked
        assertTrue(a.length <= 260, "too long (${a.length}): $a")
    }

    @Test fun `follow ups restate or challenge the previous question`() {
        val e = engine()
        e.ask("when did arvind work in northpeak")
        val asked = e.say("i asked when?")
        assertHas(asked, "Aug 2019 to Mar 2023")
        assertFalse(asked.contains("couldn't find an asked"))
        assertHas(e.say("there are no dates?"), "Aug 2019", "Mar 2023")
    }

    @Test fun `current role and what is he doing now`() {
        val e = engine()
        assertHas(e.say("what's is ARVIND role?"), "Senior Data & Analytics at Udaya Foundation (USA)", "Jul 2025")
        assertHas(e.say("currently what is he doing?"), "Udaya Foundation", "currently")
        assertHas(e.say("where is he working now?"), "Udaya Foundation")
        val role = e.ask("what's is ARVIND role?")
        assertTrue(role.display.length < 160, "short answer expected: ${role.display}")
    }

    @Test fun `tell me about gives the profile summary`() {
        val e = engine()
        val a = e.ask("tell me about arvind")
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertHas(a.display, "Data & Analytics professional with 10+ years", "Current role: Senior Data & Analytics at Udaya Foundation (USA)")
        assertTrue(a.display.length < 500, a.display)
    }

    @Test fun `work history lists entries newest first`() {
        val a = engine().say("where did arvind work?")
        assertHas(a, "Udaya", "Brightcup", "Northpeak Media", "Tellwave Systems", "Brookline Retail")
        assertTrue(a.indexOf("Udaya") < a.indexOf("Northpeak Media") && a.indexOf("Northpeak Media") < a.indexOf("Brookline Retail"))
    }

    @Test fun `pdf job lines are cited on their own`() {
        val a = engine().ask("when did arvind work in northpeak")
        assertEquals("Senior Analytics Lead (Product & Data Analytics) | Northpeak Media [Aug 2019 – Mar 2023]", a.citations.single().blockText.trim())
    }

    @Test fun `section questions return the section, not its bare title`() {
        val e = engine()
        e.ask("tell me about arvind")
        assertHas(e.say("where did he study?"), "Coastal Plains University", "Krishna Valley University")
        assertHas(e.say("what are his skills?"), "GA4", "SQL")
        assertFalse(e.say("what is his education").contains("“EDUCATION”"))
        // A section heading must not steal the conversation's subject.
        assertHas(e.say("when did he work at Brightcup"), "Arvind was", "Mar 2023 to Oct 2023")
    }

    @Test fun `leftover words never become a fake field name`() {
        val e = engine()
        e.ask("tell me about arvind")
        for (q in listOf("blah blah?", "what about the zebra crossing", "i asked nothing")) {
            val a = e.say(q)
            assertFalse(Regex("couldn't find an? (blah|zebra|nothing|asked)").containsMatchIn(a), a)
        }
    }

    @Test fun `documents imported before the extractor change still answer`() {
        val e = legacyEngine()
        assertHas(e.say("where did arvind work in 2020"), "Senior Analytics Lead (Product & Data Analytics) at Northpeak Media")
        assertHas(e.say("when did arvind work in northpeak"), "Aug 2019 to Mar 2023")
        assertHas(e.say("where did he work in 2015"), "E-Commerce Development Intern", "Lotus Lane Solutions")
        assertHas(e.say("currently what is he doing?"), "Senior Data & Analytics at Udaya Foundation (USA)")
        assertHas(e.say("tell me about arvind"), "Data & Analytics professional with 10+ years")
    }
}

