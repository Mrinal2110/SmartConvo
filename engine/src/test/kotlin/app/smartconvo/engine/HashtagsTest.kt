package app.smartconvo.engine

import app.smartconvo.engine.library.Hashtags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HashtagsTest {
    @Test fun aShortListALongerOneAndNoRepeats() {
        assertTrue(Hashtags.groups.sumOf { it.second.size } in 30..50)
        assertTrue(Hashtags.all.size in 950..1100, "${Hashtags.all.size}")
        assertEquals(Hashtags.all.distinct(), Hashtags.all)
        assertEquals(listOf("Kinds of work", "Subjects", "Made with"), Hashtags.groups.map { it.first })
    }

    @Test fun theNameAndTheDescriptionDecide() {
        assertEquals("stories", Hashtags.suggest("The_Lake_House", "A short story about two brothers").first())
        assertEquals("poems", Hashtags.suggest("monsoon poems", "").first())
        assertEquals("comics", Hashtags.suggest("page 1", "A comic about a lost dog").first())
        assertTrue("maths" in Hashtags.suggest("Algebra revision", ""))
        assertEquals("study notes", Hashtags.suggest("Class 10", "My study notes for the exam").first())
        assertEquals("money", Hashtags.suggest("Household budget", "").first())
    }

    @Test fun theLongerListCountsWhenTheFileIsAboutItAndTheDarkOneIsOff() {
        assertTrue("cricket" in Hashtags.suggest("Cricket scorebook", ""))
        assertTrue("cricket" in Hashtags.suggest("Letter", "", "cricket ".repeat(9)))
        assertTrue("cricket" !in Hashtags.suggest("Letter", "", "cricket ".repeat(4) + "We met on Sunday. ".repeat(40)))
        assertTrue("cricket" !in Hashtags.suggest("Letter", "", "cricket ".repeat(6) + "We met on Sunday. ".repeat(400)))
        assertEquals(listOf("kabaddi", "sports"), Hashtags.suggest("Kabaddi rules", ""))
        assertEquals(listOf("letters"), Hashtags.suggest("Letter", "", "See https://a.example/one.html and two.html. ".repeat(9)))
        assertTrue("murder" !in Hashtags.all && "murder" !in Hashtags.suggest("Murder", "murder"))
    }

    @Test fun aFileTypeSpeaksForItself() {
        assertEquals("web pages", Hashtags.suggest("index", "", extension = "html").first())
        assertTrue(Hashtags.suggest("index", "", extension = "py").containsAll(listOf("python", "code")))
    }

    @Test fun oneWordInALongFileIsNotEnough() {
        assertEquals(emptyList(), Hashtags.suggest("Untitled", "", "We walked to the school and went home."))
        assertEquals(listOf("farming"), Hashtags.suggest("Untitled", "", "The crop was good. The farmer sold the crop. Irrigation helped."))
    }

    @Test fun aPostGetsUpToEightAndNoFiller() {
        val rain = Hashtags.pick("Rain rules", "How our house keeps dry", "The bucket stands by the door. Empty the bucket.", listOf("docx"))
        assertEquals(listOf("bucket", "rain", "rules", "house"), rain)
        assertEquals(listOf("pictures"), Hashtags.pick("1", "", "", listOf("jpg")))
        assertEquals(listOf("technology", "code", "web pages"), Hashtags.pick("index", "", "", listOf("html", "css", "js")))
        assertEquals(listOf("technology", "code", "python"), Hashtags.pick("x", "", "", listOf("py")))
        assertEquals(emptyList(), Hashtags.pick("", "", "", listOf("zip")))
        val full = Hashtags.pick("Guide", "python game code tutorial quiz recipe travel art book story poem", "", listOf("pdf"))
        assertEquals(Hashtags.PICKED, full.size, "$full")
        for (post in listOf(rain, full)) assertEquals(post, post.map { Hashtags.typed(it) })
        assertTrue("rain" !in Hashtags.pick("Rain rules", "", "", listOf("docx")) { it != "rain" })
        assertTrue("murder" !in Hashtags.pick("Murder", "murder", "murder murder", listOf("txt")))
    }

    @Test fun peopleTypeTheirOwn() {
        assertEquals("ravi comics", Hashtags.typed("#RaviComics"))
        assertEquals("study notes", Hashtags.typed("study-note"))
        assertEquals("cafe days", Hashtags.typed("Café days"))
        for (bad in listOf("", "#", "a", "2026", "one two three four", "नमस्ते", "serial killer", "what?")) assertEquals(null, Hashtags.typed(bad), bad)
    }

    @Test fun neverMoreThanAskedAndOnlyFromTheList() {
        val got = Hashtags.suggest("Guide", "python game code tutorial quiz recipe travel art book story poem")
        assertEquals(Hashtags.SUGGESTED, got.size)
        assertTrue(Hashtags.all.containsAll(got))
    }

    @Test fun wordsThatMeanAHashtagGiveIt() {
        for (t in listOf("#Tech", "technical", "technologies", "Technology")) assertEquals("technology", Hashtags.typed(t))
        assertEquals("study notes", Hashtags.typed("studynotes"))
        assertEquals("technology", Hashtags.main("tech"))
        assertEquals("ravi comics", Hashtags.main("ravi comics"))
    }

    /** The cloud runs the same examples (cloud/tests/test_hashtags.py). */
    @Test fun theAppAndThePanelPickTheSame() {
        val all = javaClass.getResource("/hashtags-examples.txt")!!.readText().split("\n=== ").drop(1)
        assertTrue(all.size > 9)
        for (one in all) {
            val (kind, title, about, want) = one.substringBefore('\n').split('|').map { it.trim() }
            val content = one.substringAfter('\n')
            val text = if (kind in setOf("html", "js", "py")) Hashtags.sayings(content, kind) else content
            assertEquals(want, Hashtags.pick(title, about, text, listOf(kind)).joinToString(", "), title)
        }
    }
}
