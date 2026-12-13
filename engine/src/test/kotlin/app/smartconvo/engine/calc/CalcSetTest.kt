package app.smartconvo.engine.calc

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** testdata/calc/questions.tsv: sums, fractions, unit conversions, equations and word formulas ("-" = must not answer). */
class CalcSetTest {
    private val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "testdata/calc/questions.tsv") }.first { it.isFile }

    @Test fun `calculator set`() {
        val rows = file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val failed = mutableListOf<String>()
        for ((kind, q, expect) in rows) {
            val got = Calculator.answer(q)
            val shown = got?.let { it.display + " " + it.calculation.joinToString(" ") }
            val ok = if (expect == "-") got == null else shown != null &&
                expect.split("||").any { alt -> alt.split("&&").all { shown.contains(it.trim(), ignoreCase = true) } }
            println("CALC ${if (ok) "PASS" else "FAIL"} | $kind | $q | ${shown ?: "(no answer)"}")
            if (!ok) failed += "$q -> $shown"
        }
        println("CALC set: ${rows.size - failed.size}/${rows.size} passed")
        assertEquals(emptyList(), failed)
    }
}
