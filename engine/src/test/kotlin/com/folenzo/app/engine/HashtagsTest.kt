package com.folenzo.app.engine

import com.folenzo.app.engine.library.Hashtags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HashtagsTest {
    @Test fun aShortListALongerOneAndNoRepeats() {
        assertTrue(Hashtags.groups.sumOf { it.second.size } in 30..50)
        assertTrue(Hashtags.all.size in 950..1100, "${Hashtags.all.size}")
        assertEquals(Hashtags.all.distinct(), Hashtags.all)
        assertEquals(listOf("Kinds of post", "Kinds of work", "Subjects", "Made with"), Hashtags.groups.map { it.first })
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

    @Test fun aPostGetsUpToSevenOfTheListAndNoFiller() {
        assertEquals(emptyList(), Hashtags.pick("Rain rules", "How our house keeps dry", "The bucket stands by the door. Empty the bucket.", listOf("docx")))
        assertEquals(listOf("cricket", "sports"), Hashtags.pick("", "", "Cricket on Sunday\nWe played cricket by the lake until it was dark.", listOf("article")))
        assertEquals(listOf("technology", "code", "web pages"), Hashtags.pick("index", "", "", listOf("html", "css", "js")))
        assertEquals(listOf("technology", "code", "python"), Hashtags.pick("x", "", "", listOf("py")))
        assertEquals(emptyList(), Hashtags.pick("", "", "", listOf("zip")))
        val full = Hashtags.pick("Guide", "python game code tutorial quiz recipe travel art book story poem", "", listOf("pdf"))
        assertEquals(Hashtags.PICKED, full.size, "$full")
        assertTrue(Hashtags.all.containsAll(full))
        assertEquals(full, full.map { Hashtags.typed(it) })
        assertEquals(listOf("sports"), Hashtags.pick("Cricket", "", "", listOf("docx"), { it != "cricket" }))
        assertEquals(listOf("bees", "farming"), Hashtags.pick("", "", "Bees at work\nThe bees came back in the evening, all of them.", listOf("pdf"), added = mapOf("bees" to "Farming and nature")))
        assertTrue("murder" !in Hashtags.pick("Murder", "murder", "murder murder", listOf("txt")))
    }

    /** The cloud puts these on a post by itself, so nothing here picks them. */
    @Test fun whatAPostIsIsNeverPicked() {
        assertEquals("article", Hashtags.typed("#Articles")); assertEquals("code pin", Hashtags.typed("#CodePin"))
        assertTrue(Hashtags.KINDS.none { it in Hashtags.pick("Article", "An article and a code pin", "Article on articles\nThis article is an article about a code pin.", listOf("article")) })
        assertTrue(Hashtags.KINDS.none { it in Hashtags.suggest("Article", "code pin", "article article article article article") })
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
}
