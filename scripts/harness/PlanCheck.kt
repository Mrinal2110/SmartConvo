import app.smartconvo.engine.plan.QuestionPlan
import java.io.File

/** Type accuracy of [QuestionPlan] against hand labels. Args: label files (5-column: the type is the 3rd
 *  column in labelled-200.tsv, the 2nd in a questions.tsv). Prints accuracy and every miss. */
fun main(args: Array<String>) {
    val map = mapOf("calc" to "calculate", "yesno" to "yes_no")
    var n = 0; var ok = 0
    val miss = StringBuilder(); val per = sortedMapOf<String, IntArray>()
    for (a in args) {
        val f = File(a); val labelled = f.name.startsWith("labelled")
        for (l in f.readLines()) {
            if (l.isBlank() || l.startsWith("#")) continue
            val p = l.split('\t'); if (p.size < 5) continue
            val want = (if (labelled) p[2] else p[1]).let { map[it] ?: it }
            val q = p[3]
            val got = QuestionPlan.of(q)
            val hit = got.op.name.lowercase() == want
            n++; if (hit) ok++
            per.getOrPut(want) { IntArray(2) }.also { it[0]++; if (hit) it[1]++ }
            if (!hit) miss.append("  want $want got $got | $q\n")
        }
    }
    println("PLAN type accuracy $ok/$n"); per.forEach { (k, v) -> println("  %-10s %d/%d".format(k, v[1], v[0])) }
    print(miss)
}
