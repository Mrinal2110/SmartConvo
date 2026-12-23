package app.smartconvo.engine

import app.smartconvo.engine.library.Hashtags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Hashtags come from what is inside a post, not from its name (Mrinal, 23 Dec). */
class ContentTagsTest {
    private val solar = """<!doctype html><html><head><title>Orbit</title><style>.planet{color:red;border-radius:50%}</style></head><body><h1>Solar system explorer</h1>
        <p>Drag to turn the planets. Tap a planet to read about its gravity.</p><button aria-label="Slow the orbit down">Slow</button><canvas id="c"></canvas>
        <script>// Every planet keeps its real distance from the sun
        const planetData=[{n:'Saturn has bright rings'},{n:'Jupiter has the most gravity'}]; function drawPlanetOrbit(ctxValue){ctxValue.fillStyle='#ffaa00';el.innerHTML=`<b>Planets and gravity</b>`}
        </script></body></html>"""

    @Test fun codeIsReadForWhatItSays() {
        val said = Hashtags.saidInCode(solar, "html")
        for (w in listOf("Solar system explorer", "real distance from the sun", "Saturn has bright rings", "Slow the orbit down", "Planets and gravity")) assertTrue(w in said, "$w in $said")
        for (w in listOf("drawPlanetOrbit", "fillStyle", "ffaa00", "border-radius", "ctxValue")) assertTrue(w !in said, "$w in $said")
        assertTrue("Guess the number" in Hashtags.saidInCode("import random\n# Guess the number\nprint('Too low, try again')\n", "py"))
    }

    @Test fun aCodePinIsTechnologyAndCodeAndWhatIsInIt() {
        val got = Hashtags.pick("x", "", Hashtags.saidInCode(solar, "html"), listOf("html"))
        assertEquals(listOf("technology", "code"), got.take(2)); assertTrue(got.size in 5..8, "$got")
        assertTrue("planets" in got && "gravity" in got, "$got")
        assertEquals(listOf("technology", "code"), Hashtags.pick("x", "", "", listOf("py")).take(2))
    }

    @Test fun theContentLeadsAndTheNameOnlyAdds() {
        val text = "Bees visit flowers for nectar. Pollination happens when bees carry pollen from flower to flower. Without bees, pollination stops and orchards lose their fruit. " +
            "Farmers keep hives beside orchards. A hive needs water and shade. Pollination feeds us."
        val got = Hashtags.pick("Untitled", "", text, listOf("pdf"))
        assertTrue(listOf("bees", "pollination", "orchards").all { it in got }, "$got"); assertTrue(got.size >= 5, "$got")
        val named = Hashtags.pick("Garden talk", "", text, listOf("pdf"))
        assertTrue(named.indexOf("bees") in 0 until named.indexOf("garden").let { if (it < 0) 9 else it }, "$named")
    }

    @Test fun wordsThatGoTogetherStayTogether() {
        val got = Hashtags.pick("", "", "The water cycle has four steps. Rain is part of the water cycle. The water cycle never ends.", listOf("txt"))
        assertTrue("water cycle" in got, "$got")
    }

    @Test fun techIsTechnology() {
        for (w in listOf("tech", "#Tech", "Technology", "technologies", "technical")) assertEquals("technology", Hashtags.typed(w), w)
        assertEquals("code", Hashtags.typed("coding")); assertEquals("ai", Hashtags.typed("ArtificialIntelligence")); assertEquals("web pages", Hashtags.typed("website"))
    }

    /** The cloud runs the same examples (cloud/tests/test_hashtags.py). */
    @Test fun theAppAndThePanelPickTheSame() {
        val all = javaClass.getResource("/hashtags-examples.txt")!!.readText().split("\n=== ").drop(1)
        assertTrue(all.size > 9)
        for (one in all) {
            val (kind, title, about, want) = one.substringBefore('\n').split('|').map { it.trim() }
            val content = one.substringAfter('\n')
            val text = if (kind in setOf("html", "js", "py")) Hashtags.saidInCode(content, kind) else content
            assertEquals(want, Hashtags.pick(title, about, text, listOf(kind)).joinToString(", "), title)
        }
    }
}
