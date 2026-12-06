package app.smartconvo.engine.rephrase

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

/**
 * Applies the same fact guard to rewrites made outside the app (scripts/rephraser_t5_screen.py), so
 * models we don't run in Kotlin are judged by the same rule. -Psmartconvo.rephraser.external=<tsv>.
 */
class RephraseGuardExternalTest {
    @Test fun `guard external rewrites`() {
        val ext = System.getProperty("smartconvo.rephraser.external").orEmpty().let(::File)
        val cases = File(System.getProperty("smartconvo.rephraser.out") ?: "build/rephrase", "cases.tsv")
        assumeTrue(ext.isFile && cases.isFile, "no external rewrites")
        val byId = cases.readLines().drop(1).filter { it.isNotBlank() }.associate { l -> l.split('\t').let { it[0] to it } }
        var ok = 0; var n = 0
        val sb = StringBuilder("## External rewrites: ${ext.nameWithoutExtension}\n\n| # | Question | Answer | Rewrite | Guard | ms |\n|---|---|---|---|---|---|\n")
        for (line in ext.readLines().filter { it.isNotBlank() }) {
            val (id, text, ms) = line.split('\t')
            val c = byId[id] ?: continue
            val v = FactGuard.check(text, c[1], c[2], listOf(c[2], c[3]))
            n++; if (v == FactGuard.Verdict.Ok) ok++
            val res = if (v is FactGuard.Verdict.Rejected) "fallback: ${v.reason}" else "ok"
            sb.append("| $id | ${c[1]} | ${c[2].replace("|", "\\|")} | ${text.replace("|", "\\|")} | $res | $ms |\n")
        }
        sb.insert(sb.indexOf("\n\n") + 2, "Eligible $n · passed guard $ok · fell back ${n - ok}\n\n")
        File(cases.parentFile, "${ext.nameWithoutExtension}.md").writeText(sb.toString())
        println(sb)
    }
}
