package app.smartconvo.engine.knowledge

/**
 * The engine's word knowledge as versioned data files (knowledge/manifest.json lists them): synonym groups,
 * concept cues for everyday questions, answer types with the units each one allows, and the limits of the
 * recovery step. Bundled in the app; a later update pack can ship the same files in the same format.
 */
class Knowledge(
    val packVersion: Int,
    val synonyms: List<SynonymGroup>,
    val phrases: List<Pair<String, String>>,
    val concepts: List<Concept>,
    val answerTypes: List<AnswerType>,
    val recovery: RecoverySettings,
    val units: List<UnitDef> = emptyList(),
    val formulas: List<Formula> = emptyList(),
) {
    /** A unit: its dimension ("length"), how many base units it holds (exact, "1/100"), the words for it, and how to print it. */
    data class UnitDef(val name: String, val dim: String, val factor: String, val aliases: List<String>, val show: String)
    /** A product formula: constant = product of var^power ("speed × distance⁻¹ × time = 1"); [needs] words must appear in the question. */
    data class Formula(val name: String, val needs: List<String>, val constant: String, val vars: List<FormulaVar>)
    data class FormulaVar(val name: String, val dim: String, val unit: String, val power: Int, val asks: List<String>)
    data class SynonymGroup(val name: String, val words: List<String>)
    /** Everyday wording ("bus stops suddenly", "we jerk forward") pointing at the terms a textbook uses. */
    data class Concept(val name: String, val cues: List<String>, val terms: List<String>)
    /** What kind of value a question wants ("battery capacity" → mAh, Ah or Wh; never W). */
    data class AnswerType(val name: String, val asks: List<String>, val units: List<String>, val rejectUnits: List<String>)
    data class RecoverySettings(val maxRetries: Int, val nearbyBlocks: Int, val minScore: Double, val keywordWeight: Double, val meaningWeight: Double)

    companion object {
        private const val DIR = "knowledge/"

        private fun resource(name: String): String? =
            Knowledge::class.java.classLoader!!.getResourceAsStream(DIR + name)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }

        @Volatile private var downloaded: Map<String, String>? = null

        /**
         * The knowledge the engine uses: the bundled packs, with the files of a downloaded, already verified word
         * pack (see KnowledgePack) in their place when the app handed one over before the engine's first question.
         * A pack that fails to load is ignored.
         */
        val bundled: Knowledge by lazy {
            val d = downloaded
            (if (d != null) runCatching { load { name -> d[name] ?: resource(name) } }.getOrNull() else null) ?: load(::resource)
        }

        /** Use a verified downloaded pack (file name to text). Only takes effect before the engine's first use. */
        fun useDownloaded(files: Map<String, String>) { downloaded = files }

        /** Reads a pack through [read] (file name → text, or null when missing). Unknown keys are ignored. */
        fun load(read: (String) -> String?): Knowledge {
            fun obj(name: String): Map<String, Any?> = (read(name)?.let { Json.parse(it) } as? Map<*, *>)?.mapKeys { it.key.toString() } ?: emptyMap()
            val manifest = obj("manifest.json")
            val syn = obj("synonyms.json")
            val con = obj("concepts.json")
            val types = obj("answer_types.json")
            val rec = obj("recovery.json")
            val units = obj("units.json")
            val formulas = obj("formulas.json")
            val weights = rec["weights"] as? Map<*, *> ?: emptyMap<String, Any?>()
            return Knowledge(
                packVersion = (manifest["pack_version"] as? Double)?.toInt() ?: 0,
                synonyms = list(syn["groups"]).map { g -> SynonymGroup(str(g, "name"), strings(g, "words")) },
                phrases = list(syn["phrases"]).map { p -> str(p, "from") to str(p, "to") },
                concepts = list(con["concepts"]).map { c -> Concept(str(c, "name"), strings(c, "cues"), strings(c, "terms")) },
                answerTypes = list(types["types"]).map { t -> AnswerType(str(t, "name"), strings(t, "asks"), strings(t, "units"), strings(t, "reject_units")) },
                recovery = RecoverySettings(
                    maxRetries = (rec["max_retries"] as? Double)?.toInt() ?: 2,
                    nearbyBlocks = (rec["nearby_blocks"] as? Double)?.toInt() ?: 2,
                    minScore = rec["min_score"] as? Double ?: 0.33,
                    keywordWeight = weights["keyword"] as? Double ?: 0.5,
                    meaningWeight = weights["meaning"] as? Double ?: 0.5,
                ),
                units = list(units["units"]).map { u -> UnitDef(str(u, "name"), str(u, "dim"), str(u, "factor"), strings(u, "aliases"), str(u, "show")) },
                formulas = list(formulas["formulas"]).map { f ->
                    Formula(str(f, "name"), strings(f, "needs"), str(f, "constant"), list(f["vars"]).map { v ->
                        FormulaVar(str(v, "name"), str(v, "dim"), str(v, "unit"), (v["power"] as? Double)?.toInt() ?: 1, strings(v, "asks"))
                    })
                },
            )
        }

        private fun list(v: Any?): List<Map<*, *>> = (v as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
        private fun str(m: Map<*, *>, k: String): String = m[k] as? String ?: ""
        private fun strings(m: Map<*, *>, k: String): List<String> = (m[k] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    }
}
