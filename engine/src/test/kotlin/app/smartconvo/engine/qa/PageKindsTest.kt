package app.smartconvo.engine.qa

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.SourceLocator
import app.smartconvo.engine.structure.PageKinds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Made-up pages shaped like what phone OCR gives for a brochure's plot plan, map and text pages. */
class PageKindsTest {
    private fun page(vararg lines: String) = lines.mapIndexed { i, t -> Block(i, BlockKind.PARAGRAPH, t, SourceLocator(page = 1, paragraph = i)) }

    @Test fun `a plot plan full of dimensions is a plan page`() {
        val p = page("36 32-9\" 40", "32", "51-7\" Sp.Yds Sq.Yds ROAD 32-g\"", "40 32-9\"", "WIDE 40", "Sq.Yds", "Sq.Yds", "40 ROAD b' Sq|Yds Sq.Yds",
            "ROAD", "WIDE", "122 36 360\" 360 x 550\"", "PROPOSED PROPOSED 329\" 32x 9\" 32-9\"", "80-11\" Tank SqYs 32-9 40'", "A 32-9", "Garbeae o14 40 S4-9 32-g 38-8 32-9\"",
            "40' 71-g -3* 32-9\" 44-8 49-10", "OPEN SPACE 30'-0\" WIDE")
        assertEquals(PageKinds.Kind.PLAN, PageKinds.kindOf(p))
    }

    @Test fun `a location map of place names is a map page`() {
        val p = page("MAP", "Railway Stat", "Kees", "Meridian School", "Infosys Campus", "Singapore", "Keesar", "Pocharam Branch", "Township", "Ramanthapur Road",
            "Hyderabad-Warangal Highway 163", "Uppal", "ORR", "Uppal Metro Station", "Asian Mukta Cinemas", "EXIT-9", "MJR Square", "Layout", "Shamshabad", "Airport",
            "Ghatkesar", "Medipally", "Boduppal")
        assertEquals(PageKinds.Kind.MAP, PageKinds.kindOf(p))
    }

    @Test fun `a page of sentences stays text`() {
        val p = page("LOCATION HIGHLIGHTS", "Ghatkesar-Outer Ring Road Growth Corridor Connected to Hyderabad-Warangal National Highway Ghatkesar Municipal Limits, Very Near to:",
            "1. Schools & Colleges; 2. Multiplex Malls; 3. Hospitals", "4. Railway Station; 5. Software Companies", "VENTURE HIGHLIGHTS",
            "Connecting Road 200 Feet. Standard Internal CC Roads 40, 60, and 100 Feet. Underground Electrical Cabling Water Lines with OHSR or GLSR 6 feet Height Granite wall round around the Project",
            "Children Play Area", "LED Street Lights", "Under Ground Drainage", "Avenue Plantation on all Roads")
        assertNull(PageKinds.kindOf(p))
    }

    @Test fun `garbled OCR lines are spotted and real short lines are kept`() {
        assertTrue(PageKinds.garbled("LOCAT (No I tt O o Sc Nale]"))
        assertTrue(PageKinds.garbled("AirpPor"))
        assertTrue(PageKinds.garbled("3 W 0 I ' DE"))
        for (ok in listOf("Gym", "Page 3", "Plot No. 158, Prashasan Nagar", "Swimming Pool", "RERA No.: P02200003681", "Survey Nos. 506/P, 527/P 543/3", "Rs 1,530.00", "I am in"))
            assertFalse(PageKinds.garbled(ok), ok)
    }
}
