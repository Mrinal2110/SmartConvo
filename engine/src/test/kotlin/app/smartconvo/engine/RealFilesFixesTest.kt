package app.smartconvo.engine

import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.suite.ConversationSuite
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Misses found on real student and résumé files (18 Dec), rebuilt here with made-up text. */
class RealFilesFixesTest {
    private fun ask(name: String, text: String, q: String): String =
        AnswerEngine(ConversationSuite.libraryOf(listOf(name to text.toByteArray()))).ask(q).display

    private val resume = """
        Arvind Bhaskar

        EXPERIENCE

        Northpeak Media Pvt. Ltd,
        Pune — Team Lead

        AUGUST 2019 - MAY 2023

        Led a team of twelve across three markets and trained new joiners on reporting tools every quarter.

        Bluegate Systems Pvt. Ltd,
        Pune — Sr. Associate

        JUNE 2018 - JULY 2019

        Handled reporting issues and kept the weekly metrics above target for the whole year.

        EDUCATION

        Lakeshore University, Ohio, US — Masters in Data Science

        JAN 2024 - DEC 2026

        Deccan Institute, Pune — Bachelors in Computer Science

        MAY 2011 - JUNE 2015

        Obtained a Bachelor's degree with good results, securing an overall percentage of 71.40%. Also completed a minor in business.
    """.trimIndent()

    @Test fun wrappedCompanyLineStaysWithItsJob() {
        assertTrue("Sr. Associate" in ask("cv.txt", resume, "What was his role at Bluegate?"))
        assertTrue("2018" in ask("cv.txt", resume, "When did he work at Bluegate?"))
    }

    @Test fun schoolBeforeDegreeAndScoreSentence() {
        assertTrue("Lakeshore University" in ask("cv.txt", resume, "Where is he doing his masters?"))
        assertTrue("71.40%" in ask("cv.txt", resume, "What was his bachelor's percentage?"))
    }

    private val syllabus = """
        Grading:
        Exam 1 ...............30% ➔ take-home exam
        Exam 2 ...............30% ➔ take-home exam
        Course Project ....... 10%

        Exam 1: The written exam will be emailed to you on Saturday by 6pm and is due the same day by 8pm.
    """.trimIndent()

    @Test fun dottedLeaderIsALabelAndValue() {
        val a = ask("syllabus.txt", syllabus, "How much is Exam 1 worth?")
        assertTrue("30%" in a && "emailed" !in a, a)
        assertTrue("10%" in ask("syllabus.txt", syllabus, "How much is the course project worth?"))
    }

    @Test fun hardWrappedTextIsNotOneGiantAnswer() {
        val lines = (1..30).map { i -> if (i == 17) "the unix program wc counts the words in a file and prints the total for each one" else "line $i says something ordinary about writing and counting words in general here" }
        val a = ask("notes.txt", lines.joinToString("\n"), "Which unix program counts words?")
        assertTrue("wc" in a, a)
        assertTrue(a.length < 400, "answer is the whole file: ${a.length} chars")
    }

    @Test fun statedCountBeatsAShortList() {
        val book = """
            Contents:
            Part I: The Questions
            Part II: The Answers

            This book of 1,001 practice problems will keep you busy for a while.
        """.trimIndent()
        val a = ask("book.txt", book, "How many practice problems are in the book?")
        assertTrue("1,001" in a, a)
        assertFalse(a.startsWith("2"), a)
    }

    @Test fun titleAndCourseComeFromTheTop() {
        val hw = "ABC 4120\n\nLINEAR METHODS FOR ANALYSTS\n\nHomework 2\n\nQ1. Find the inverse of the matrix below and check your answer by multiplying."
        assertTrue("ABC 4120" in ask("hw.txt", hw, "What course is this homework for?"))
        val proposal = "Name: Arvind Bhaskar\n\nProject Proposal: Reading Weather Patterns from Farm Logs\n\nWe collected logs from three farms over two seasons and compared them."
        assertTrue("Reading Weather Patterns" in ask("p.txt", proposal, "What is the project title?"))
    }

    @Test fun textbookFindsTheTextLine() {
        val s = "Course Outline\n\nText: Practical Statistics for Field Work, 4th edition, by R. Menon\n\nPrerequisite: an introductory statistics course."
        assertTrue("Practical Statistics" in ask("s.txt", s, "What is the textbook?"))
    }

    @Test fun dueTimeInTheNextSentenceIsShown() {
        val s = "Exam 2:\n\n(b) Written portion: The written exam will be emailed to you on Saturday by 6pm. The completed write-up will be due on the same day by 8:00pm. No computers are allowed."
        val a = ask("s.txt", s, "When is the Exam 2 written portion due?")
        assertTrue("8:00pm" in a, a)
    }

    @Test fun statisticUnderItsDescriptionIsFoundByNearbyWords() {
        val s = "71. The starting salaries (in dollars) of a random sample of 90 graduates were analyzed:\nMean: 31,250\nMedian: 29,800\n\n" +
            "911. Explain the answer.\n\nFor Company 1 the intercept is higher. Therefore, the starting salary is higher at Company 1."
        val a = ask("book.txt", s, "What is the mean starting salary?")
        assertTrue("31,250" in a, a)
    }

    @Test fun cutLineInAFileWithNoFullStopsIsFinished() {
        val lines = (1..12).map { "plain words about counting and typing on this line number $it without any stops at all" }.toMutableList()
        lines[5] = "to save the time often a rule of thumb for the average number of words per line was used such as 10 words per line"
        val a = ask("t.txt", lines.joinToString("\n"), "What was the rule of thumb for words per line?")
        assertTrue("10 words per line" in a, a)
    }
}
