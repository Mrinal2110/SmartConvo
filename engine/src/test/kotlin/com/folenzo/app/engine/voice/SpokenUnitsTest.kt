package com.folenzo.app.engine.voice

import kotlin.test.Test
import kotlin.test.assertEquals

class SpokenUnitsTest {
    @Test fun `units after numbers are said in full`() {
        assertEquals("The capacity is 5,000 milliamp hours.", SpokenUnits.expand("The capacity is 5,000 mAh."))
        assertEquals("It weighs 0.198 kilograms and is 7.9 millimetres thick.", SpokenUnits.expand("It weighs 0.198 kg and is 7.9 mm thick."))
        assertEquals("15 centimetres by 10 centimetres", SpokenUnits.expand("15 cm by 10 cm"))
        assertEquals("120 hertz, 2.8 gigahertz, 45 watts", SpokenUnits.expand("120 Hz, 2.8 GHz, 45 W"))
        assertEquals("36 percent per annum", SpokenUnits.expand("36% p.a."))
    }

    @Test fun `short forms are expanded and unknown ones left alone`() {
        assertEquals("Late fee applies with effect from 1 April 2026.", SpokenUnits.expand("Late fee applies w.e.f. 1 April 2026."))
        assertEquals("Rated I P 6 8.", SpokenUnits.expand("Rated IP68."))
        assertEquals("The XQR charge is waived.", SpokenUnits.expand("The XQR charge is waived."))
        assertEquals("It supports 5G and Wi-Fi.", SpokenUnits.expand("It supports 5G and Wi-Fi."))
        assertEquals("Plan A costs more.", SpokenUnits.expand("Plan A costs more."))
    }
}
