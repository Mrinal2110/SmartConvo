package com.folenzo.app.communities

import com.folenzo.app.ui.FolderFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What becomes of pasted text, and what the poster and the bar of headings show. */
class ArticleTextTest {
    @Test fun headingsComeAlongAndSignsGo() {
        val parts = ArticleText.read("# Why sleep\n\nIt is **not** a [luxury](https://x.y).\n\n**What helps**\n- a dark room\n- the same hour\n\n---\n\n`Rest` well.")
        assertEquals(listOf(Para(true, "Why sleep"), Para(false, "It is not a luxury."), Para(true, "What helps"), Para(false, "• a dark room"), Para(false, "• the same hour"), Para(false, "Rest well.")), parts)
        assertEquals(parts, ArticleText.read(ArticleText.write(parts))) // what is posted reads back the same
    }

    @Test fun linesCutByAnEmailComeTogether() {
        val line = "This line was cut by an email program at about sixty letters"
        assertEquals(1, ArticleText.read("$line\n$line\nand ends.").size)
        assertEquals(3, ArticleText.read("Milk\nBread\nEggs").size)
    }

    @Test fun leadMinutesAndBar() {
        val long = Para(false, List(120) { "word" }.joinToString(" "))
        assertEquals("Hello.", ArticleText.lead(listOf(Para(true, "Title"), Para(false, "Hello."))))
        assertTrue(ArticleText.lead(listOf(long)).length <= 241)
        assertEquals(1, ArticleText.minutes(20)); assertEquals(3, ArticleText.minutes(600))
        assertTrue(ArticleText.hasBar(listOf(Para(true, "A"), long, Para(true, "B"), long)))
        assertFalse(ArticleText.hasBar(listOf(Para(true, "A"), long, long)))
    }

    @Test fun headingButtonTurnsALineAndBack() {
        NewArticle.clear()
        NewArticle.body = androidx.compose.ui.text.input.TextFieldValue("One\nTwo", androidx.compose.ui.text.TextRange(5))
        NewArticle.heading(); assertEquals("One\n## Two", NewArticle.body.text)
        NewArticle.heading(); assertEquals("One\nTwo", NewArticle.body.text); assertEquals(5, NewArticle.body.selection.min)
        NewArticle.clear(); NewArticle.paste("# My title\n\nFirst words."); assertEquals("My title", NewArticle.title); assertEquals("First words.", NewArticle.body.text)
        NewArticle.clear()
    }
}
