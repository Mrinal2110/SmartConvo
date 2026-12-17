package app.smartconvo.engine.qa

import kotlin.test.Test
import kotlin.test.assertEquals

class PhrasesTest {
    private val vocab = mapOf("study" to 3, "studied" to 1, "day" to 9, "pass" to 9, "where" to 2, "hyderabad" to 2, "present" to 1)

    @Test fun english() {
        assertEquals("how many seats the cafe has", Phrases.normalize("hey, can you tell me how many seats the cafe has"))
        assertEquals("how much is the day pass?", Phrases.normalize("day pass price?"))
        assertEquals("how much is the gst?", Phrases.normalize("gst amount"))
        assertEquals("when will it open", Phrases.normalize("when's it opening"))
        assertEquals("who do I contact about leave questions", Phrases.normalize("i'd like to know who to contact about leave questions"))
        assertEquals("what is the total due", Phrases.normalize("how much do i owe"))
        assertEquals("when does the policy take effect", Phrases.normalize("when does the policy start"))
        assertEquals("what is the rent?", Phrases.normalize("what is the rent?"))
    }

    @Test fun hinglish() {
        assertEquals("how much is day pass?", Phrases.normalize("day pass kitne ka hai?"))
        assertEquals("how much sick leave do I get?", Phrases.normalize("sick leave kitni milti hai?"))
        assertEquals("when is the payment due?", Phrases.normalize("payment kab tak karni hai"))
        assertEquals("what are his skills?", Phrases.normalize("uski skills kya hai"))
        assertEquals("where is café?", Phrases.normalize("café kahan hai"))
        assertEquals("how do I leave apply?", Phrases.normalize("leave apply kaise kare"))
    }

    @Test fun typos() {
        assertEquals("where did he study?", Typos.fix("wher did he studdy?", vocab))
        assertEquals("how much is a day pass", Typos.fix("how much is a dya pass", vocab))
        assertEquals("10 percent of 49560", Typos.fix("10 percent of 49560", vocab))
        assertEquals("Mrinal", Typos.fix("Mrinal", vocab))
    }
}
