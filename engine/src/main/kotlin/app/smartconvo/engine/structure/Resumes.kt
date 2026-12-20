package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Timeline
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * A résumé read into records: the person, jobs (role, company, dates, points), education (degree, field,
 * school, years), skills and projects. Built from the document's blocks in reading order, so a job's points
 * are the bullets under its title line, and "|" only ever separates fields (it never reaches an answer).
 */
data class Resume(
    val doc: DocumentRevision,
    val name: String?,
    val nameBlock: Block?,
    val location: String?,
    val contactBlock: Block?,
    val jobs: List<Job>,
    val education: List<Study>,
    val skills: List<String>,
    val skillBlocks: List<Block>,
    val projects: List<Project>,
    /** "6+ years" as the résumé itself states it, if it does. */
    val statedYears: String?,
    val statedBlock: Block?,
    /** Other headed sections (certifications, languages, awards…): heading → items, with their blocks. */
    val others: Map<String, Pair<List<String>, List<Block>>> = emptyMap(),
) {
    data class Job(
        val role: String?, val company: String?, val start: YearMonth, val end: YearMonth?, val rangeText: String,
        val points: List<String>, val block: Block, val pointBlocks: List<Block>,
    ) {
        val intern: Boolean get() = INTERN.containsMatchIn(role.orEmpty())
        fun endOr(today: YearMonth): YearMonth = end ?: today
        /** Months worked, counting the first and last month. */
        fun months(today: YearMonth): Int = ChronoUnit.MONTHS.between(start, endOr(today)).toInt().coerceAtLeast(1)
        fun label(): String = listOfNotNull(role, company).joinToString(" at ").ifEmpty { rangeText }
    }

    data class Study(val degree: String, val field: String?, val school: String?, val years: String?, val endYear: Int?, val block: Block, val level: Level, val score: String? = null) {
        enum class Level { DOCTORATE, MASTERS, BACHELORS, DIPLOMA, SCHOOL, OTHER }
        fun label(): String = degree + (field?.let { " in $it" } ?: "")
    }

    data class Project(val title: String, val status: String?, val points: List<String>, val block: Block)

    fun isResume(): Boolean = jobs.size + education.size >= 2

    companion object {
        private val INTERN = Regex("(?i)\\b(intern|internship|trainee|apprentice)\\b")
        private val cache = java.util.WeakHashMap<DocumentRevision, Resume>()

        fun of(doc: DocumentRevision): Resume = synchronized(cache) { cache.getOrPut(doc) { Reader(doc).read() } }
    }
}

/** Reads one document into a [Resume]. */
private class Reader(val doc: DocumentRevision) {
    private enum class Part { TOP, SUMMARY, JOBS, EDUCATION, SKILLS, PROJECTS, OTHER }

    fun read(): Resume {
        val blocks = doc.blocks.filter { it.kind != BlockKind.FURNITURE && it.text.isNotBlank() }
        var part = Part.TOP
        var name: String? = null; var nameBlock: Block? = null
        var location: String? = null; var contactBlock: Block? = null
        var stated: String? = null; var statedBlock: Block? = null
        val jobs = mutableListOf<Resume.Job>()
        val studies = mutableListOf<Resume.Study>()
        val skills = mutableListOf<String>(); val skillBlocks = mutableListOf<Block>()
        val projects = mutableListOf<Resume.Project>()
        var openJob: Resume.Job? = null
        val others = linkedMapOf<String, Pair<List<String>, List<Block>>>()
        var otherHeading: String? = null
        var openProject: Resume.Project? = null
        var pendingTitle: Pair<String, Block>? = null // a job title on its own line, waiting for its dates
        var plainTail = false // the open job's last point was a short unmarked line: maybe the next job's title

        fun closeJob() { openJob?.let { jobs += it }; openJob = null }
        fun closeProject() { openProject?.let { projects += it }; openProject = null }
        fun startJob(m: MatchResult, raw: String, b: Block, before: String) {
            closeJob()
            val (start, end) = Timeline.parse(m) ?: return
            val title = before.ifEmpty { pendingTitle!!.first }
            // The rest of the date's line may name the company; following lines are the job's points.
            val lineEnd = raw.indexOf('\n', m.range.last + 1).let { if (it < 0) raw.length else it }
            val after = trimTitle(raw.substring(m.range.last + 1, lineEnd))
            val (role, company) = roleAndCompany(title, after)
            val rest = raw.substring(lineEnd)
            val points = if (rest.isBlank()) emptyList() else Clean.addPoints(emptyList(), rest)
            openJob = Resume.Job(role, company, start, end, Timeline.pretty(m), points, b, if (points.isEmpty()) emptyList() else listOf(b))
            pendingTitle = null
        }

        for (b in blocks) {
            val raw = Clean.text(b.text)
            val tail = plainTail; plainTail = false
            val sec = sectionOf(raw)
            if (sec != null) { closeJob(); closeProject(); pendingTitle = null; part = sec; otherHeading = if (sec == Part.OTHER) raw.trim().trimEnd(':').trim().lowercase() else null; continue }
            run {
                if (stated == null) STATED.find(raw)?.let { stated = it.groupValues[1].replace(" ", "") + " years"; statedBlock = b }
                when (part) {
                    Part.TOP, Part.SUMMARY -> {
                        if (name == null && part == Part.TOP && looksLikeName(raw)) { name = Clean.name(raw); nameBlock = b }
                        else if (contactBlock == null && CONTACT.containsMatchIn(raw)) { contactBlock = b; location = locationIn(raw) }
                    }
                    Part.JOBS -> {
                        val m = Timeline.RANGE.find(raw)
                        val before = m?.let { raw.substring(0, it.range.first) }?.let(::trimTitle).orEmpty()
                        val isPoint = (ListMarkers.of(raw.trimStart()) != null || raw.trimStart().startsWith("o ")) && !(m != null && before.isEmpty())
                        when {
                            m != null && !isPoint && before.isEmpty() && pendingTitle == null && tail && openJob != null -> {
                                // "Associate PM, Tidewater Bank" then "03/2021 to 06/2025": the short line taken as a
                                // point of the job above is really this job's title.
                                val j = openJob!!
                                pendingTitle = Clean.title(j.pointBlocks.last().text) to j.pointBlocks.last()
                                openJob = j.copy(points = j.points.dropLast(1), pointBlocks = j.pointBlocks.dropLast(1))
                                startJob(m, raw, b, before)
                            }
                            m != null && !isPoint && (before.any { it.isLetter() } || pendingTitle != null) -> startJob(m, raw, b, before)
                            openJob != null && (isPoint || openJob!!.points.isNotEmpty() || raw.length > 60) -> {
                                val j = openJob!!
                                openJob = j.copy(points = Clean.addPoints(j.points, raw), pointBlocks = j.pointBlocks + b)
                                plainTail = !isPoint && raw.length <= 80 && raw.trim().lines().size <= 2 // a wrapped "Company,\nCity — Role" line too
                                return@run
                            }
                            openJob != null && openJob!!.company == null && raw.length <= 60 && !isPoint -> {
                                openJob = openJob!!.copy(company = Clean.title(raw))
                            }
                            !isPoint && raw.length <= 80 && raw.any { it.isLetter() } -> { closeJob(); pendingTitle = Clean.title(raw) to b }
                            else -> openJob?.let { j -> openJob = j.copy(points = Clean.addPoints(j.points, raw), pointBlocks = j.pointBlocks + b) }
                        }
                    }
                    Part.EDUCATION -> studies += studiesIn(raw, b, studies)
                    Part.SKILLS -> { skills += Clean.items(raw); skillBlocks += b }
                    Part.PROJECTS -> {
                        val isPoint = ListMarkers.of(raw.trimStart()) != null || raw.trimStart().startsWith("o ")
                        val onlyStatus = STATUS.find(raw)?.takeIf { raw.replace(STATUS, "").isBlank() }
                        if (onlyStatus != null && openProject != null) { openProject = openProject!!.copy(status = onlyStatus.groupValues[1]); return@run }
                        if (!isPoint && raw.length <= 90) {
                            closeProject()
                            val status = STATUS.find(raw)?.groupValues?.get(1)
                            openProject = Resume.Project(Clean.title(raw.replace(STATUS, " ").replace(Timeline.RANGE, " ").substringBefore('|')), status, emptyList(), b)
                        } else openProject?.let { p -> openProject = p.copy(points = p.points + Clean.points(raw)) }
                    }
                    Part.OTHER -> otherHeading?.let { h ->
                        val (items, bs) = others[h] ?: (emptyList<String>() to emptyList())
                        val add = raw.lines().flatMap { l -> if ('|' in l || l.count { it == ',' } >= 2) Clean.items(l) else Clean.points(l) }.map { it.trim() }.filter { it.any(Char::isLetter) }
                        others[h] = (items + add) to (bs + b)
                    }
                }
            }
        }
        closeJob(); closeProject()
        return Resume(doc, name, nameBlock, location, contactBlock, jobs, studies, skills.distinctBy { it.lowercase() }, skillBlocks, projects, stated, statedBlock, others)
    }

    private fun sectionOf(raw: String): Part? {
        val t = raw.trim().trimEnd(':').trim()
        if (t.length > 40) return null
        return SECTIONS.entries.firstOrNull { (re, _) -> re.matches(t) }?.value
    }

    private fun looksLikeName(t: String): Boolean {
        val s = t.trim()
        val words = s.split(Regex("\\s+"))
        return words.size in 2..4 && s.none { it.isDigit() } && '@' !in s && '|' !in s &&
            words.all { w -> w.first().isUpperCase() } && sectionOf(s) == null
    }

    private fun locationIn(t: String): String? = t.split(Regex("\\s*[|•·]\\s*|\\s{2,}"))
        .map { it.trim() }
        .firstOrNull { p -> p.isNotEmpty() && !ROLE_WORDS.containsMatchIn(p) && p.none { it.isDigit() } && '@' !in p && !Regex("(?i)linkedin|github|www\\.|https?:|\\.com|\\.in\\b").containsMatchIn(p) && p.count { it.isLetter() } >= 3 }

    /** "Senior Data Analyst | Kestrel Retail" → role, company. A part with role words is the role. */
    private fun roleAndCompany(title: String, after: String): Pair<String?, String?> {
        val parts = title.split(Regex("\\s*[|\\t·]\\s*|\\s+(?:at|@)\\s+|\\s+[–—-]\\s+|,\\s+|\\s{2,}")).map { Clean.title(it) }.filter { it.isNotEmpty() }
        val extra = Clean.title(after).takeIf { it.any(Char::isLetter) }
        if (parts.size >= 2) {
            val r = parts.indexOfFirst { ROLE_WORDS.containsMatchIn(it) }.takeIf { it >= 0 } ?: 0
            val company = parts.filterIndexed { i, _ -> i != r }.first()
            return parts[r] to company
        }
        val only = parts.firstOrNull() ?: return null to extra
        // "Lead Engineer Harbourline Systems" (tabs lost): split after the last role word before a capitalised name.
        if (extra == null) ROLE_WORDS.findAll(only).lastOrNull()?.let { rm ->
            val tailName = only.substring(rm.range.last + 1).trim()
            if (tailName.isNotEmpty() && tailName.first().isUpperCase() && rm.range.first > 0 || tailName.split(' ').size >= 2 && tailName.first().isUpperCase())
                return only.substring(0, rm.range.last + 1).trim() to tailName
        }
        return if (ROLE_WORDS.containsMatchIn(only)) only to extra else (extra?.takeIf { ROLE_WORDS.containsMatchIn(it) } to only)
    }

    /**
     * Degree lines in one block, even when several were glued together: "Lakeshore University, Canada
     * Bachelor of Technology | Computer Science Deccan Institute …". Text before the first degree belongs
     * to the previous entry (its school).
     */
    private fun studiesIn(raw: String, b: Block, sofar: MutableList<Resume.Study>): List<Resume.Study> {
        val starts = DEGREE.findAll(raw).map { it.range.first }.toList()
        val out = mutableListOf<Resume.Study>()
        val head = raw.substring(0, starts.firstOrNull() ?: raw.length).trim()
        var headSchool: String? = null
        // Lines under a degree that only add to it: its dates ("JAN 2024 - DEC 2026") or its result ("Overall percentage of 70.92%").
        // A sentence about the degree above ("Obtained a Bachelor's degree …, overall percentage of 70.92%") is its result, not a new degree.
        if (sofar.isNotEmpty() && (starts.isEmpty() || (raw.length > 80 && Timeline.RANGE.find(raw) == null && YEAR.find(raw) == null))) {
            val last = sofar.last()
            SCORE.find(raw)?.let { m -> if (last.score == null) { sofar[sofar.size - 1] = last.copy(score = m.groupValues[1].trim()) }; return emptyList() }
        }
        if (starts.isEmpty() && sofar.isNotEmpty()) {
            val last = sofar.last()
            val range = Timeline.RANGE.find(raw) ?: YEAR_RANGE.find(raw)
            if (range != null && raw.replace(range.value, "").count { it.isLetter() } <= 3) {
                if (last.years == null) sofar[sofar.size - 1] = last.copy(years = Clean.range(range.value), endYear = YEAR.findAll(range.value).lastOrNull()?.value?.toInt())
                return emptyList()
            }
        }
        if (head.isNotEmpty() && starts.isNotEmpty() && SCHOOL.containsMatchIn(head) && (sofar.isEmpty() || sofar.last().school != null)) {
            // "University Of West Florida, Florida, US — Masters in Data Science": the school leads its own degree.
            headSchool = Clean.title(head.trimEnd('—', '–', '-', ',', ' '))
        } else if (head.isNotEmpty() && sofar.isNotEmpty() && sofar.last().school == null && SCHOOL.containsMatchIn(head)) {
            sofar[sofar.size - 1] = sofar.last().copy(school = Clean.title(head))
        } else if (head.isNotEmpty() && starts.isEmpty() && sofar.isNotEmpty() && sofar.last().school == null && head.length <= 80) {
            sofar[sofar.size - 1] = sofar.last().copy(school = Clean.title(head))
        }
        for ((i, s) in starts.withIndex()) {
            var seg = raw.substring(s, starts.getOrNull(i + 1) ?: raw.length).trim()
            val range = Timeline.RANGE.find(seg)
            val yearM = range ?: YEAR.findAll(seg).lastOrNull()
            val years = yearM?.let { Clean.range(it.value) }
            val endYear = yearM?.let { YEAR.findAll(it.value).lastOrNull()?.value?.toInt() }
            if (yearM != null) seg = (seg.substring(0, yearM.range.first) + " " + seg.substring(yearM.range.last + 1)).trim()
            val pieces = seg.split(Regex("\\s*[|,\\n]\\s*|\\s+[–—-]\\s+|\\s+in\\s+(?=[A-Z])")).map { Clean.title(it) }.filter { it.isNotEmpty() }
            var degree = pieces.first()
            var field: String? = null
            // "B.E. Computer Science", "M.B.A. (Marketing)": the abbreviation is the degree, the rest its field.
            DEGREE.find(degree)?.takeIf { it.range.first == 0 && level(it.value) != Resume.Study.Level.SCHOOL && !Regex("\\p{L}{4,}").containsMatchIn(it.value) }?.let { dm ->
                val cut = dm.range.last + 1 + (if (degree.getOrNull(dm.range.last + 1) == '.') 1 else 0)
                val tailField = degree.substring(cut).trim().trim('(', ')', ',', '.', ' ').trim()
                if (tailField.isNotEmpty() && tailField.any(Char::isLetter) && !Regex("(?i)^(?:of|in)\\b").containsMatchIn(tailField)) {
                    degree = degree.substring(0, cut).trim(); field = tailField
                }
            }
            var school: String? = (if (i == 0) headSchool else null) ?: pieces.drop(1).firstOrNull { SCHOOL.containsMatchIn(it) }
            val rest = pieces.drop(1).filter { it != school }.toMutableList()
            // "Bachelor of Science in Computer Science" written in one piece.
            Regex("^(.+?)\\s+in\\s+(.+)$").find(degree)?.let { m ->
                if (!SCHOOL.containsMatchIn(m.groupValues[2])) { rest.add(0, m.groupValues[2]); degree = m.groupValues[1] }
            }
            if (rest.isNotEmpty() && field == null) {
                val f = rest.removeAt(0)
                // A school name glued after the field: "Computer Science Deccan Institute of Technology".
                val sm = SCHOOL_WORD.find(f)
                if (sm != null && school == null) {
                    val cut = splitFieldSchool(f, sm.range.first)
                    field = f.substring(0, cut).trim().ifEmpty { null }; school = f.substring(cut).trim()
                } else field = f
            }
            if (school == null && rest.isNotEmpty()) school = rest.joinToString(", ")
            else if (school != null && rest.isNotEmpty() && rest.none { SCHOOL.containsMatchIn(it) }) school = (listOf(school) + rest).joinToString(", ")
            out += Resume.Study(degree, field, school, years, endYear, b, level(degree))
        }
        return out
    }

    /** Where a school name starts inside "Computer Science Deccan Institute …": after the last field word. */
    private fun splitFieldSchool(f: String, schoolWordAt: Int): Int {
        val words = Regex("\\S+").findAll(f.substring(0, schoolWordAt)).toList()
        val lastField = words.indexOfLast { it.value.lowercase().trim(',', '.') in FIELD_END }
        return if (lastField >= 0) words[lastField].range.last + 1 else 0
    }

    private fun level(d: String): Resume.Study.Level {
        // "M.B.A.", "B.Sc.", "B.E." read like "mba", "bsc", "be".
        val s = d.lowercase().replace(".", "")
        return when {
            Regex("ph\\.?d|doctor").containsMatchIn(s) -> Resume.Study.Level.DOCTORATE
            Regex("master|\\bm\\.?\\s?(?:sc|tech|s|a|e|com|ba|phil)\\b|\\bmba\\b|\\bmca\\b|post ?graduate").containsMatchIn(s) -> Resume.Study.Level.MASTERS
            Regex("bachelor|\\bb\\.?\\s?(?:sc|tech|s|a|e|com|ba|ca|eng)\\b|\\bbba\\b|\\bbca\\b|undergraduate|graduat").containsMatchIn(s) -> Resume.Study.Level.BACHELORS
            Regex("diploma|associate").containsMatchIn(s) -> Resume.Study.Level.DIPLOMA
            Regex("class|grade|12th|10th|hsc|ssc|high school|secondary|intermediate|cbse|icse").containsMatchIn(s) -> Resume.Study.Level.SCHOOL
            else -> Resume.Study.Level.OTHER
        }
    }

    private fun trimTitle(s: String) = Clean.balance(s.replace('\u00a0', ' ').trim().trim('|', ',', ';', ':', '–', '—', '-', ' ')).trim().trim('[', ']', '|', ',', ';', ':', '–', '—', '-', ' ').trim()

    companion object {
        private val SECTIONS: Map<Regex, Part> = linkedMapOf(
            Regex("(?i)(?:professional |career |executive )?(?:summary|profile|objective|about me)") to Part.SUMMARY,
            Regex("(?i)(?:professional |work |relevant |employment |career )?(?:experience|history|employment)(?: history)?|work") to Part.JOBS,
            Regex("(?i)(?:education|academics?|academic (?:background|qualifications?|details)|qualifications?|educational (?:background|qualifications?))") to Part.EDUCATION,
            Regex("(?i)(?:technical |key |core |professional )?(?:skills|competencies|expertise|tools|technologies|skills & tools|tools & technologies)(?: & tools| and tools)?") to Part.SKILLS,
            Regex("(?i)(?:academic |personal |key |selected |side |other |notable |major )?projects?") to Part.PROJECTS,
            Regex("(?i)certifications?|awards?|achievements?|languages?|interests?|hobbies|references?|publications?|volunteering|activities|courses?|training") to Part.OTHER,
        )
        val ROLE_WORDS = Regex("(?i)\\b(analyst|engineer|manager|developer|intern|consultant|lead|designer|scientist|associate|director|officer|executive|specialist|architect|administrator|assistant|head|founder|teacher|lecturer|professor|accountant|coordinator|supervisor|technician|programmer|tester|trainee|representative|advisor|adviser|researcher|writer|editor|clerk|operator|owner|partner|president|vp|cto|ceo|cfo|agent|nurse|doctor|pharmacist|sales|marketing)\\b")
        val DEGREE = Regex("(?i)\\b(?:master(?:'s)?(?: of| in)?|bachelor(?:'s)?(?: of| in)?|ph\\.?\\s?d\\.?|doctor(?:ate)? of|diploma(?: in)?|associate(?:'s)? degree|associate (?:of|in) (?:arts|science|applied science)|m\\.\\s?s\\.?(?=\\s*[:,])|b\\.\\s?s\\.?(?=\\s*[:,])|post ?graduate diploma|m\\.?\\s?b\\.?\\s?a\\b|b\\.?\\s?tech\\b|m\\.?\\s?tech\\b|b\\.?\\s?sc\\b|m\\.?\\s?sc\\b|b\\.?\\s?com\\b|m\\.?\\s?com\\b|b\\.?\\s?e\\.(?=\\s)|m\\.?\\s?e\\.(?=\\s)|b\\.?\\s?a\\.(?=\\s)|m\\.?\\s?a\\.(?=\\s)|bca\\b|mca\\b|bba\\b|class (?:x|xii|10|12)\\b|12th\\b|10th\\b|hsc\\b|ssc\\b|high school|higher secondary|senior secondary|intermediate education|secondary education)")
        private val SCHOOL_WORD = Regex("\\b(University|College|Institute|School|Academy|Polytechnic|Vidyalaya|IIT|NIT|IIM|IIIT)\\b")
        val SCHOOL = Regex("(?i)\\b(university|college|institute|school|academy|polytechnic|vidyalaya|iit|nit|iim|iiit)\\b")
        private val FIELD_END = setOf("science", "sciences", "engineering", "technology", "arts", "commerce", "analytics", "management", "administration",
            "studies", "economics", "mathematics", "maths", "physics", "chemistry", "biology", "design", "finance", "accounting", "marketing",
            "statistics", "law", "medicine", "pharmacy", "education", "psychology", "history", "english", "literature", "applications", "systems", "communication", "electronics")
        private val YEAR = Regex("\\b(?:19|20)\\d{2}\\b")
        /** A degree's result: "Overall percentage of 70.92%", "CGPA: 8.4/10", "GPA 3.7". */
        private val SCORE = Regex("(?i)\\b(?:percentage|cgpa|gpa|grade|marks|score|aggregate)\\b[^\\d\\n]{0,20}(\\d{1,3}(?:\\.\\d+)?\\s*(?:%|/\\s*\\d+(?:\\.\\d+)?)?)")
        private val YEAR_RANGE = Regex("\\b(?:19|20)\\d{2}\\s*[-–—]\\s*(?:19|20)\\d{2}\\b")
        private val STATUS = Regex("(?i)[\\[(]\\s*(in development|in progress|ongoing|completed|wip|planned)\\s*[\\])]")
        private val STATED = Regex("(?i)\\b(\\d{1,2}\\s?\\+?)\\s*(?:years?|yrs?)\\b(?:\\s+of)?(?:\\s+\\w+){0,3}?\\s+experience")
        private val CONTACT = Regex("@|\\+?\\d[\\d ()-]{7,}\\d|linkedin|github", RegexOption.IGNORE_CASE)
    }
}

/** Text clean-up for answers: no list markers, separators, stray brackets or invisible characters. */
internal object Clean {
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u2060\\uFEFF\\u00AD]")

    fun text(s: String): String = INVISIBLE.replace(s, "").replace(' ', ' ')

    /** A title or name: markers, "|", unmatched brackets and trailing punctuation removed. */
    fun title(s: String): String {
        var t = text(s).replace(Regex("\\s*\\|\\s*"), ", ").replace(Regex("\\s+"), " ").trim()
        t = ListMarkers.clean(t).trim()
        t = balance(t).replace(Regex("[\\[(]\\s*[\\])]"), " ").replace(Regex("\\s+"), " ").trim(' ', ',', ';', ':', '–', '—', '-', '·', '•')
        return t
    }

    /** "ARJUN MEHTA" → "Arjun Mehta"; mixed case is kept. */
    fun name(s: String): String {
        val t = title(s)
        return if (t.none { it.isLowerCase() }) t.split(' ').joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } } else t
    }

    /** Drops brackets that have no partner: "Present]" → "Present", "(USA)" stays. */
    fun balance(s: String): String {
        val sb = StringBuilder(s)
        for ((open, close) in listOf('[' to ']', '(' to ')', '{' to '}')) {
            var depth = 0
            val drop = mutableListOf<Int>()
            for (i in sb.indices) when (sb[i]) {
                open -> depth++
                close -> if (depth == 0) drop += i else depth--
            }
            if (depth > 0) { var d = depth; for (i in sb.indices.reversed()) if (sb[i] == open && d > 0) { drop += i; d-- } }
            for (i in drop.sortedDescending()) sb.deleteCharAt(i)
        }
        return sb.toString().replace(Regex("\\s+"), " ")
    }

    /** "[Aug 2023 – Present]" → "Aug 2023 – Present". */
    fun range(s: String): String = s.trim().trim('[', ']', '(', ')').replace(Regex("\\s*(?:-|–|—|to)\\s*"), " – ").trim()

    /**
     * Bullet points in a block: "• Built X: o Power BI o SQL" → ["Built X: Power BI, SQL"]. A main point and
     * its sub-points stay one point, sub-points joined with commas.
     */
    fun points(s: String): List<String> {
        // Line-start "*", "-", "‣" or "1." marks a point too, in plain-text CVs.
        val t = text(s).replace(Regex("(?m)^\\s*(?:[*‣○◆-]|\\d{1,2}[.)])\\s+"), "• ").trim().removePrefix("o ").trim()
        val mains = t.split(Regex("\\s*[•●▪■◦‣➢➤►▶✓✔\\uF0B7\\uF0A7\\uF076\\uF0D8\\uF0FC]\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        return mains.map { m ->
            val subs = m.split(Regex("\\s+o\\s+(?=[A-Z0-9(])|\\s+[-–]\\s+(?=[A-Z])")).map { title(it) }.filter { it.isNotEmpty() }
            // A piece that splits into nothing ("o" or "-" alone in running text) stays as it was.
            if (subs.isEmpty()) m.trim() else if (subs.size == 1) subs[0] else subs[0].trimEnd(':') + ": " + subs.drop(1).joinToString(if (subs.drop(1).any { it.length > 40 }) "; " else ", ")
        }.map { it.trimEnd('.') }.filter { it.any(Char::isLetter) }
    }

    /** Adds a block's points to a job's: a block of sub-points ("o Ran …") finishes a point that ended with ":". */
    fun addPoints(have: List<String>, raw: String): List<String> {
        val add = points(raw)
        if (add.isEmpty()) return have
        val last = have.lastOrNull()
        return if (last != null && last.endsWith(":") && text(raw).trimStart().startsWith("o ")) have.dropLast(1) + (last + " " + add.joinToString("; ")) + emptyList()
        else have + add
    }

    /** Splits on separators outside brackets: "Python (pandas, automation), SQL" → 2 items. */
    fun splitOutside(s: String, seps: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var depth = 0
        for (ch in s) {
            when {
                ch == '(' || ch == '[' -> { depth++; cur.append(ch) }
                ch == ')' || ch == ']' -> { depth = (depth - 1).coerceAtLeast(0); cur.append(ch) }
                depth == 0 && ch in seps -> { out += cur.toString(); cur.clear() }
                else -> cur.append(ch)
            }
        }
        out += cur.toString()
        return out
    }

    /** A point shortened for a reply: its first clause, cut at a word boundary near [max] characters. */
    fun brief(p: String, max: Int = 110): String {
        if (p.length <= max) return p
        val cut = p.lastIndexOf(' ', max).coerceAtLeast(max / 2)
        return p.substring(0, cut).trimEnd(',', ';', ':', '—', '-', ' ') + "…"
    }

    /** A list of short items separated by "|", commas, bullets or line breaks. */
    fun items(s: String): List<String> {
        val t = text(s).lines().joinToString("|") { it.replace(Regex("^[^:]{1,30}:\\s*"), "") } // "Languages: Python, SQL"
        return splitOutside(t.replace(Regex("\\s+o\\s+(?=[A-Z])"), "|"), "|,;•·●▪\n").map { title(it) }
            .filter { it.isNotEmpty() && it.length <= 40 && it.any(Char::isLetter) }
    }
}

/** Questions about a résumé: who, where, jobs, dates, durations, education, skills and projects. */
class ResumeQuestions(private val today: () -> YearMonth = { YearMonth.now() }) {
    private var lastJob: Resume.Job? = null
    private var lastStudy: Resume.Study? = null

    fun reset() { lastJob = null; lastStudy = null }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val r = docs.map { Resume.of(it) }.firstOrNull { it.isResume() } ?: return null
        val s = q.lowercase().replace('’', '\'').trim().trimEnd('?', '.', '!').trim()
        // With other documents in the chat, answer only when the question is about the person or the résumé.
        if (docs.size > 1 && !aboutResume(r, s)) return null
        val now = today()
        val job = jobNamed(r, s)
        if (job != null) lastJob = job
        val there = THERE.containsMatchIn(s)
        val target = job ?: (if (there) lastJob else null)

        // Dated job questions (when, current role, list, a year, "how long at Google", "before that") stay with the
        // timeline reader, which keeps the conversation's place; this covers what it can't.
        if (VERIFY.containsMatchIn(s)) return null
        if ((TOTAL.containsMatchIn(s) && target == null) || (HOW_LONG.containsMatchIn(s) && target == null && WORKED.containsMatchIn(s) && YEAR_IN.find(s) == null)) return total(r, now)
        if (target != null) {
            when {
                HOW_LONG.containsMatchIn(s) -> return say("${span(target.months(now))} at ${target.company ?: target.label()} (${dates(target)}).", r, target.block)
                    .copy(outcome = app.smartconvo.engine.Outcome.CALCULATED, calculation = listOf("${dates(target)} = ${span(target.months(now))}"))
                TOOLS.containsMatchIn(s) -> toolsAt(target)?.let { return say(it, r, target.block, target.pointBlocks) }
                ROLE_AT.containsMatchIn(s) && target.role != null && target.company != null ->
                    return say("${target.role} at ${target.company} (${dates(target)}).", r, target.block)
                DID.containsMatchIn(s) -> if (target.points.isNotEmpty()) return say("At ${target.company ?: target.label()}: ${joinPoints(target.points, 3)}.", r, target.block, target.pointBlocks)
            }
        }
        val jobs = r.jobs.sortedByDescending { it.start }
        if (FIRST_JOB.containsMatchIn(s) && jobs.isNotEmpty()) {
            val first = jobs.last(); lastJob = first
            return say("${first.label()}, ${dates(first)}.", r, first.block)
        }

        // Education.
        val level = levelAsked(s)
        if (level != null || EDU.containsMatchIn(s)) {
            val studies = r.education
            if (studies.isEmpty()) return null
            val pick = when {
                level != null -> studies.firstOrNull { it.level == level } ?: return say("I don't see a ${LEVEL_WORD[level]} degree in the résumé. It lists ${studies.joinToString("; ") { it.label() }}.", r, studies.first().block)
                there && lastStudy != null -> lastStudy
                else -> null
            }
            if (pick != null) {
                lastStudy = pick
                return when {
                    SCORE_Q.containsMatchIn(s) -> say(pick.score?.let { "${pick.label()}: $it." } ?: "The résumé gives no result for the ${pick.label()}.", r, pick.block)
                    WHERE_STUDY.containsMatchIn(s) -> say(pick.school?.let { "$it." } ?: "The résumé doesn't name the school for the ${pick.label()}.", r, pick.block)
                    WHEN.containsMatchIn(s) || FINISH.containsMatchIn(s) -> say(pick.years?.let { y -> "${pick.label()}: $y." } ?: "The résumé gives no dates for the ${pick.label()}.", r, pick.block)
                    else -> say(study(pick) + ".", r, pick.block)
                }
            }
            lastStudy = studies.first()
            return say(studies.joinToString("; ") { study(it) } + ".", r, *studies.map { it.block }.toTypedArray())
        }

        // Skills.
        val known = KNOWS.find(s)?.groupValues?.get(1)?.trim()
        if (known != null) {
            val hitSkill = r.skills.firstOrNull { it.lowercase() == known || it.lowercase().contains(known) }
            val hitJob = r.jobs.firstOrNull { j -> j.points.any { it.lowercase().contains(known) } }
            if (hitSkill != null || hitJob != null) {
                val where = listOfNotNull(hitSkill?.let { "it's listed under skills" }, hitJob?.let { "used at ${it.company ?: it.label()}" }).joinToString(" and ")
                return say("Yes, ${originalCase(r, known, hitSkill)}: $where.", r, *(r.skillBlocks + listOfNotNull(hitJob?.block)).toTypedArray())
            }
            if (r.skills.isNotEmpty()) return say("I don't see ${known} in the résumé.", r, *r.skillBlocks.toTypedArray())
        }
        // Certifications, languages, awards…: the section the question names.
        r.others.entries.firstOrNull { (h, v) -> v.first.isNotEmpty() && OTHER_STEMS.any { st -> st in h && st in s } }?.let { (_, v) ->
            val items = v.first.distinctBy { it.lowercase() }
            val list = if (items.size == 1) items[0] else items.take(6).dropLast(1).joinToString(", ") + " and " + items.take(6).last()
            return say("$list.", r, *v.second.toTypedArray())
        }
        if (SKILLS.containsMatchIn(s) && r.skills.isNotEmpty() && target == null) {
            val shown = r.skills.take(8)
            val more = r.skills.size - shown.size
            val list = if (more > 0) shown.joinToString(", ") + " and $more more" else shown.dropLast(1).joinToString(", ") + (if (shown.size > 1) " and " else "") + shown.last()
            return say("$list.", r, *r.skillBlocks.toTypedArray())
        }
        if (PROJECTS.containsMatchIn(s) && r.projects.isNotEmpty()) {
            val list = r.projects.joinToString("; ") { p -> p.title + (p.status?.let { " (${it.lowercase()})" } ?: "") }
            return say("$list.", r, *r.projects.map { it.block }.toTypedArray())
        }

        // The person.
        if (WHOSE.containsMatchIn(s) && r.name != null) return say("${r.name}.", r, r.nameBlock!!)
        if (WHERE_BASED.containsMatchIn(s) && r.location != null) return say("${r.location}.", r, r.contactBlock!!)
        return null
    }

    private fun aboutResume(r: Resume, s: String): Boolean {
        if (PERSON_CUE.containsMatchIn(s)) return true
        val names = listOfNotNull(r.name) .flatMap { it.lowercase().split(' ') }.filter { it.length >= 3 }
        if (names.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(s) }) return true
        return jobNamed(r, s) != null
    }

    private fun total(r: Resume, now: YearMonth): AnswerRecord? {
        val jobs = r.jobs.sortedBy { it.start }
        if (jobs.isEmpty()) return null
        // Merge overlapping jobs so months are not counted twice; note breaks longer than three months.
        var months = 0
        var curS = jobs.first().start; var curE = jobs.first().endOr(now)
        val gaps = mutableListOf<String>()
        for (j in jobs.drop(1)) {
            // A gap of one month (notice period, a date written loosely) still counts as continuous work.
            if (j.start.isAfter(curE.plusMonths(2))) {
                months += ChronoUnit.MONTHS.between(curS, curE).toInt()
                val gap = ChronoUnit.MONTHS.between(curE, j.start).toInt() - 1
                if (gap > 3) gaps += "${span(gap)} between ${point(curE)} and ${point(j.start)}"
                curS = j.start; curE = j.endOr(now)
            } else if (j.endOr(now).isAfter(curE)) curE = j.endOr(now)
        }
        months += ChronoUnit.MONTHS.between(curS, curE).toInt()
        val interns = jobs.filter { it.intern }
        val parts = mutableListOf("About ${span(months)} of work in total, ${point(jobs.first().start)} to ${if (jobs.any { it.end == null }) "now" else point(jobs.maxOf { it.endOr(now) })}")
        if (interns.isNotEmpty()) parts[0] += ", including ${if (interns.size == 1) "a ${spanAdj(interns[0].months(now))} internship" else "${interns.size} internships"}"
        var text = parts[0] + "."
        if (gaps.isNotEmpty()) text += " There's a break of ${gaps.joinToString(" and ")}."
        r.statedYears?.let { text += " The résumé itself says $it." }
        val blocks = jobs.map { it.block } + listOfNotNull(r.statedBlock)
        val working = jobs.map { "${it.company ?: it.label()}: ${dates(it)} = ${span(it.months(now))}" } + "Overlaps counted once; total ${span(months)}"
        return say(text, r, *blocks.toTypedArray()).copy(outcome = app.smartconvo.engine.Outcome.CALCULATED, calculation = working)
    }

    private fun toolsAt(j: Resume.Job): String? {
        val tooly = j.points.filter { TOOL_LINE.containsMatchIn(it) }
        val chosen = tooly.ifEmpty { return null }
        val items = chosen.joinToString(", ") { it.substringAfter(':', it).trim() }
        return "At ${j.company ?: j.label()}: $items."
    }

    private fun jobNamed(r: Resume, s: String): Resume.Job? = r.jobs.maxByOrNull { j ->
        val names = listOfNotNull(j.company, j.role).map { it.lowercase() }
        names.maxOfOrNull { n -> if (s.contains(n)) 100 + n.length else n.split(' ').count { w -> w.length >= 4 && Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(s) } * 10 } ?: 0
    }?.takeIf { j ->
        val names = listOfNotNull(j.company, j.role).map { it.lowercase() }
        names.any { n -> s.contains(n) || n.split(' ').any { w -> w.length >= 4 && w !in COMMON && Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(s) } }
    }

    private fun levelAsked(s: String): Resume.Study.Level? = when {
        Regex("\\b(ph\\.?d|doctorate)\\b").containsMatchIn(s) -> Resume.Study.Level.DOCTORATE
        Regex("\\b(masters?|master's|post ?grad\\w*|mba|m\\.?\\s?tech|m\\.?\\s?sc|pg)\\b").containsMatchIn(s) -> Resume.Study.Level.MASTERS
        Regex("\\b(bachelors?|bachelor's|under ?grad\\w*|graduation|b\\.?\\s?tech|b\\.?\\s?sc|b\\.?\\s?e|b\\.?\\s?com|ug|college degree)\\b").containsMatchIn(s) -> Resume.Study.Level.BACHELORS
        Regex("\\b(diploma)\\b").containsMatchIn(s) -> Resume.Study.Level.DIPLOMA
        Regex("\\b(school|12th|10th|class (?:x|xii|10|12)|hsc|ssc|intermediate|inter|secondary)\\b").containsMatchIn(s) && !Regex("\\bschool(ing)? (name|for)\\b").containsMatchIn(s) -> Resume.Study.Level.SCHOOL
        else -> null
    }

    private fun originalCase(r: Resume, word: String, skill: String?): String =
        skill?.takeIf { it.equals(word, true) } ?: Regex("(?i)\\b${Regex.escape(word)}\\b").find(r.doc.blocks.joinToString(" ") { it.text })?.value ?: word

    private fun study(st: Resume.Study): String = st.label() + listOfNotNull(st.school, st.years?.let { "($it)" }).let { if (it.isEmpty()) "" else ", " + it.joinToString(" ") }

    private fun dates(j: Resume.Job) = "${point(j.start)} – ${j.end?.let(::point) ?: "now"}"

    private fun point(y: YearMonth) = y.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) + " " + y.year

    private fun joinPoints(points: List<String>, max: Int): String {
        val shown = points.take(max).map { Clean.brief(it) }
        return shown.joinToString("; ") + if (points.size > max) "; and ${points.size - max} more" else ""
    }

    private fun say(text: String, r: Resume, vararg blocks: Block): AnswerRecord =
        answered(text, blocks.distinctBy { it.ordinal }.map { cite(r.doc, it) })

    private fun say(text: String, r: Resume, main: Block, more: List<Block>): AnswerRecord = say(text, r, main, *more.toTypedArray())

    companion object {
        fun span(months: Int): String {
            val y = months / 12; val m = months % 12
            return listOfNotNull(y.takeIf { it > 0 }?.let { "$it year" + if (it > 1) "s" else "" }, m.takeIf { it > 0 }?.let { "$it month" + if (it > 1) "s" else "" })
                .joinToString(" and ").ifEmpty { "less than a month" }
        }
        /** "5-month", "1-year" for use before a noun. */
        fun spanAdj(months: Int): String = if (months % 12 == 0 && months > 0) "${months / 12}-year" else if (months < 12) "$months-month" else span(months)
        private fun count(n: Int, w: String) = (listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten").getOrNull(n) ?: "$n") + " $w" + if (n == 1) "" else "s"

        private val LEVEL_WORD = mapOf(
            Resume.Study.Level.DOCTORATE to "doctorate", Resume.Study.Level.MASTERS to "master's", Resume.Study.Level.BACHELORS to "bachelor's",
            Resume.Study.Level.DIPLOMA to "diploma", Resume.Study.Level.SCHOOL to "school", Resume.Study.Level.OTHER to "",
        )
        private val COMMON = setOf("data", "senior", "junior", "lead", "analyst", "engineer", "manager", "developer", "intern", "the", "services", "solutions", "private", "limited", "india")
        private val THERE = Regex("\\b(there|that (?:job|role|company|place|one|degree|course)|this (?:job|role|company|degree))\\b")
        private val PERSON_CUE = Regex("\\b(he|she|his|her|him|hers|candidate|applicant|resume|résumé|cv|profile)\\b")
        private val VERIFY = Regex("^(?:is it (?:true|correct|right)|is that (?:true|right)|did|was|were|has|have|had)\\b")
        private val YEAR_IN = Regex("\\b(?:19|20)\\d{2}\\b")
        private val HOW_LONG = Regex("\\bhow (?:long|many (?:years|months))\\b|\\bduration\\b|\\bhow much (?:time|experience)\\b|\\byears? of experience\\b|\\btenure\\b")
        private val TOTAL = Regex("\\b(total|overall|whole|entire)\\b.*\\b(experience|work|career)\\b|\\b(?:work|working|job|professional|career|industry) experience\\b|\\bexperience (?:duration|in years)\\b|\\bhow (?:experienced|senior)\\b|\\bhow many years (?:has|have|did|of)\\b")
        private val WORKED = Regex("\\b(work(?:ed|ing)?|employed|career|experience)\\b")
        private val TOOLS = Regex("\\b(tools?|tech(?:nologies|nology| stack)?|software|stack|languages?)\\b")
        private val TOOL_LINE = Regex("(?i)\\b(tools?|tech(?:nologies|nology| stack)?|software|stack|languages?|using|used)\\b")
        /** "What was his role / position / designation at X": the title, not the duties. */
        private val ROLE_AT = Regex("(?i)\\b(?:role|position|designation|title|post)\\b")
        private val DID = Regex("\\b(what did|what was (?:his|her|their|the) (?:work|job|role|responsibilit)|responsibilit|duties|achievements?|worked on|work on|do at|did at|accomplish)")
        private val WHEN = Regex("\\b(when|which year|what year|dates?|period|from when)\\b")
        private val ROLE = Regex("\\b(role|position|title|designation|job)\\b")
        private val CURRENT = Regex("\\b(current(?:ly)?|now|present(?:ly)?|these days|at the moment|latest|recent)\\b.*\\b(work|job|role|company|employer|position|designation|title|doing)\\b|\\b(?:where|who) does .* work\\b|\\bwhere (?:is|are) (?:he|she|they) working\\b|\\bcurrent (?:role|job|company|employer|position)\\b")
        private val FIRST_JOB = Regex("\\b(first|earliest|oldest)\\s+(?:job|role|company|employer|position|work)\\b|\\bwhere did (?:he|she|they) start (?:his|her|their)? ?career\\b")
        private val EDU = Regex("\\b(education|educated|qualifications?|degrees?|studied|study|studies|university|college|academic)\\b")
        private val SCORE_Q = Regex("(?i)\\b(?:percentage|percent|cgpa|gpa|grade|marks|score)\\b")
        private val WHERE_STUDY = Regex("\\b(where|which (?:college|university|school|institute)|college|university|institute|school name)\\b")
        private val FINISH = Regex("\\b(finish(?:ed)?|complete(?:d)?|graduat(?:e|ed)|pass(?:ed)? out)\\b")
        private val KNOWS = Regex("^(?:does|do|can|is|has)\\s+(?:he|she|they|the candidate|the person|the applicant)\\s+(?:know|use|have(?: experience (?:in|with))?|work(?:ed)? (?:with|on)|familiar with|skilled in|good at)\\s+(.+)$")
        private val SKILLS = Regex("\\b(skills?|skillset|skill set|technologies|tech stack|tools|competenc\\w+|expertise|good at|strengths?)\\b")
        private val PROJECTS = Regex("\\bprojects?\\b")
        private val OTHER_STEMS = listOf("certif", "language", "award", "achievement", "interest", "hobb", "publication", "course", "training", "volunteer", "reference")
        private val WHOSE = Regex("\\b(whose (?:resume|cv|profile)|who is (?:this|the (?:candidate|person|applicant))|(?:candidate|applicant|person)'?s? name|name of the (?:candidate|person|applicant)|who wrote this)\\b|^(?:what is )?(?:his|her|their|the) name$|^name$")
        private val WHERE_BASED = Regex("\\b(where (?:is|does) (?:he|she|they|the candidate|the person) (?:based|live|from|stay|located)|where (?:is|are) (?:he|she|they) from|location|based (?:in|out of)|city|hometown)\\b")
    }
}
