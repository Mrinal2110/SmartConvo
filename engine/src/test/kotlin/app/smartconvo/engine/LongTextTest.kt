package app.smartconvo.engine

import app.smartconvo.engine.eval.AccuracyCheck
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.Typos
import app.smartconvo.engine.structure.Clean
import app.smartconvo.engine.suite.ConversationSuite
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Crashes and memory found by asking questions on a very long novel (18 Dec), rebuilt with made-up text. */
class LongTextTest {
    /** Made-up story text with stray "o" and "-" pieces, like a PDF novel's broken lines. */
    private fun story(paragraphs: Int, seed: Int = 3): String {
        val r = Random(seed)
        val names = listOf("Arin", "Mela", "Toven", "Sorra")
        val words = "the of and to a in was he she it river city ship storm night letter door road house king guard captain market".split(" ")
        return (1..paragraphs).joinToString("\n\n") { i ->
            (if (i % 40 == 1) "CHAPTER ${i / 40 + 1}\n\n" else "") +
                (1..4).joinToString(" ") { names[r.nextInt(names.size)] + " " + (1..r.nextInt(8, 20)).joinToString(" ") { words[r.nextInt(words.size)] } + if (r.nextInt(3) == 0) ". o - " else ". " }
        }
    }

    @Test fun `bullet pieces that split into nothing don't crash the résumé reader`() {
        for (s in listOf("o", "• o •", "-", "• - • o", "o - o", "Story text. o - ")) Clean.points(s)
        val e = AnswerEngine(ConversationSuite.libraryOf(listOf("Story.txt" to story(200).toByteArray())))
        for (q in listOf("What was his job?", "Where did he work?", "What was her designation?")) {
            val a = e.ask(q)
            assertTrue(a.display.isNotBlank(), q)
        }
    }

    @Test fun `typos are still fixed in a document with a very large vocabulary`() {
        val r = Random(5)
        val syl = listOf("ka", "ro", "mi", "tel", "an", "sor", "vi", "dun", "el", "pra", "go", "ith")
        val vocab = HashMap<String, Int>()
        while (vocab.size < 8_000) vocab[(1..r.nextInt(3, 6)).joinToString("") { syl[r.nextInt(syl.size)] }] = 1
        vocab["warranty"] = 5
        vocab["period"] = 5
        assertEquals("what is the warranty period", Typos.fix("what is the warrenty period", vocab))
    }

    @Test fun `the same word is kept once in the search index`() {
        val l = ConversationSuite.libraryOf(listOf("Story.txt" to story(60).toByteArray()))
        val rivers = l.index.passages.flatMap { p -> p.tokens.filter { it == "river" } }
        assertTrue(rivers.size > 10)
        assertTrue(rivers.all { it === rivers.first() }, "every passage should point at one copy of the word")
    }

    @Test fun `a refused file gives its reason in the accuracy check`() {
        val (qs, _) = AccuracyCheck.parse("Huge-Novel.pdf\tWho is the captain?\tcaptain")
        val note = "Huge-Novel.pdf could not be imported: The file is larger than 50 MB and cannot be imported."
        val r = AccuracyCheck.run(ConversationSuite.libraryOf(emptyList()), qs, listOf(note)).results.single()
        assertEquals(note, r.problem)
    }
}
