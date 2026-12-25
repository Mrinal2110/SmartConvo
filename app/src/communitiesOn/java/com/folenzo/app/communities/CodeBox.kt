package com.folenzo.app.communities

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** A file as it was given, with its place in the folder it came from. */
internal class Loose(val path: String, val bytes: ByteArray) {
    val name get() = path.substringAfterLast('/')
    val ending get() = name.substringAfterLast('.', "").lowercase()
    val text by lazy { bytes.decodeToString().removePrefix("\uFEFF") }
}

/** What the one code box makes of whatever was pasted or added. */
internal sealed interface Boxed {
    /** One file that runs. [taken]: the given files that are now part of it. */
    class Runs(val name: String, val ending: String, val bytes: ByteArray, val taken: Set<Loose>) : Boxed
    /** Only words, no code. */
    class Words(val text: String) : Boxed
    /** It can't run in folenzo, and why, in one sentence. */
    class Cannot(val why: String) : Boxed
}

/**
 * The one code box: code pasted, a file, several files, a folder or a zip. Nobody is asked what kind of code it is or
 * which file opens first; both are worked out here. Nothing is run here.
 */
internal object CodeBox {
    val SERVER get() = "This code needs its own server to run, and ${com.folenzo.app.ui.Brand.name} doesn't have one for it. Web pages, games and apps that run in a browser work here."
    const val UNBUILT = "This is an unfinished project. Build it first, then add its \"dist\" or \"build\" folder."
    const val PART = "This is one part of a bigger project, so it can't run alone. Add the finished web page instead."
    const val BIG = "This folder is too big. All its files together can be up to 18 MB."
    val NOTHING get() = "There is no code here that ${com.folenzo.app.ui.Brand.name} can run. It runs web pages, JavaScript, React and Python."
    val PYTHONS get() = "Several Python files can't work together in ${com.folenzo.app.ui.Brand.name} yet. Put the code in one file."

    private val PAGES = setOf("html", "htm")
    private val PARTS = setOf("jsx", "tsx")
    private val CODE = PAGES + PARTS + setOf("js", "mjs", "ts", "py")
    private val JUNK = Regex("(?:^|/)(?:node_modules|__macosx|__pycache__|\\.[^/]+|thumbs\\.db|desktop\\.ini)(?:/|$)|\\.map$", RegexOption.IGNORE_CASE)
    /** Folders where a finished project ends up. */
    private val FINISHED = listOf("dist", "build", "out")

    fun isCode(ending: String) = ending in CODE

    // ---- pasted

    fun pasted(raw: String): Boxed {
        val code = unfenced(raw.trim())
        return when (kindOf(code)) {
            "html" -> of(listOf(Loose("index.html", code.toByteArray())))
            "tsx" -> of(listOf(Loose("app.tsx", code.toByteArray())))
            "py" -> of(listOf(Loose("main.py", code.toByteArray())))
            "js" -> of(listOf(Loose("main.js", code.toByteArray())))
            else -> Boxed.Words(code)
        }
    }

    /** Answers copied from an AI chat come with ``` lines around each file. */
    private fun unfenced(text: String): String {
        val parts = FENCE.findAll(text).map { it.groupValues[1].lowercase() to it.groupValues[2] }.toList()
        if (parts.isEmpty()) return text
        if (parts.size == 1) return parts[0].second.trim()
        val page = parts.firstOrNull { it.first in PAGES || kindOf(it.second) == "html" } ?: return parts.maxBy { it.second.length }.second.trim()
        return buildString {
            append(page.second.trim())
            (parts - page).forEach { (kind, code) ->
                if (kind == "css") append("\n<style>\n").append(code).append("</style>")
                if (kind == "js" || kind == "javascript") append("\n<script>\n").append(code).append("</script>")
            }
        }
    }

    internal fun kindOf(code: String): String {
        val start = code.trimStart()
        if (HTML_START.containsMatchIn(start)) return "html"
        if (JSX.containsMatchIn(code) && REACT.containsMatchIn(code)) return "tsx"
        val python = PYTHON.findAll(code).count()
        val script = SCRIPT.findAll(code).count()
        return when {
            python > 0 && python >= script -> "py"
            script > 0 -> "js"
            HTML.containsMatchIn(code) -> "html"
            else -> "txt"
        }
    }

    // ---- files

    /** The files of a zip, or null when it isn't one or holds too much. */
    fun unzip(zip: ByteArray): List<Loose>? = runCatching {
        val out = ArrayList<Loose>()
        var room = OwnFiles.MOST_BYTES
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory || skipped(e.name)) continue
                if (out.size >= OwnFiles.MOST_FILES) return null
                val b = z.upTo(room) ?: return null
                room -= b.size
                out += Loose(e.name.replace('\\', '/').trimStart('/'), b)
            }
        }
        out.ifEmpty { null }
    }.getOrNull()

    fun skipped(path: String) = JUNK.containsMatchIn(path)

    fun of(given: List<Loose>): Boxed {
        var files = given.filterNot { skipped(it.path) }
        files.map { it.path.substringBefore('/', "") }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() }?.let { top -> files = files.map { Loose(it.path.removePrefix("$top/"), it.bytes) } }
        val back = given.filterNot { skipped(it.path) }.zip(files).associate { (a, b) -> b to a }
        fun runs(name: String, ending: String, bytes: ByteArray, taken: Collection<Loose>) = Boxed.Runs(name.ifBlank { "Code" }, ending, bytes, taken.mapNotNull { back[it] }.toSet())

        val project = files.any { it.name == "package.json" }
        if (project) FINISHED.firstOrNull { d -> files.any { it.path == "$d/index.html" } }?.let { d -> files = files.filter { it.path.startsWith("$d/") } }

        val pages = files.filter { it.ending in PAGES }
        if (pages.isNotEmpty()) {
            val page = first(pages)
            if (unbuilt(page.text)) return Boxed.Cannot(UNBUILT)
            val root = page.path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val own = LinkedHashMap<String, ByteArray>()
            // A file above the page's own folder is found from the top.
            files.filter { it !== page }.sortedByDescending { it.path.startsWith(root) }.forEach { own.putIfAbsent(it.path.removePrefix(root), it.bytes) }
            if (own.size > OwnFiles.MOST_FILES || own.values.sumOf { it.size.toLong() } > OwnFiles.MOST_BYTES) return Boxed.Cannot(BIG)
            val name = page.name.substringBeforeLast('.').let { n -> if (n.equals("index", true)) TITLE.find(page.text)?.groupValues?.get(1)?.trim().orEmpty() else n }
            return runs(name, "html", OwnFiles(own).into(page.text.toByteArray()), files)
        }

        val parts = files.filter { it.ending in PARTS }
        val scripts = files.filter { it.ending == "js" || it.ending == "mjs" }
        val pythons = files.filter { it.ending == "py" }
        val styles = files.filter { it.ending == "css" }
        val rest = files.filter { it.ending !in CODE && it.ending != "css" }
        fun held(vararg not: Loose) = OwnFiles((rest + scripts - not.toSet()).associate { it.path to it.bytes })
        return when {
            project -> Boxed.Cannot(if (scripts.any { SERVED.containsMatchIn(it.text) }) SERVER else UNBUILT)
            parts.size > 1 -> Boxed.Cannot(UNBUILT)
            parts.size == 1 -> {
                val p = parts[0]
                if (NEARBY.containsMatchIn(p.text)) Boxed.Cannot(PART)
                else runs(p.name.substringBeforeLast('.'), "html", held().into(reactPage(p.text, styles).toByteArray()), files)
            }
            pythons.isNotEmpty() -> {
                val main = pythons.singleOrNull() ?: return Boxed.Cannot(PYTHONS)
                if (PY_SERVED.containsMatchIn(main.text)) Boxed.Cannot(SERVER) else runs(main.name.substringBeforeLast('.'), "py", main.bytes, listOf(main))
            }
            scripts.isNotEmpty() -> {
                if (scripts.any { SERVED.containsMatchIn(it.text) }) return Boxed.Cannot(SERVER)
                val main = scripts.firstOrNull { it.name.lowercase() in setOf("main.js", "index.js", "app.js", "script.js", "sketch.js", "game.js") } ?: scripts.minBy { it.path }
                if (JSX.containsMatchIn(main.text) && REACT.containsMatchIn(main.text) && !NEARBY.containsMatchIn(main.text)) runs(main.name.substringBeforeLast('.'), "html", held(main).into(reactPage(main.text, styles).toByteArray()), files)
                else runs(main.name.substringBeforeLast('.'), "html", held(main).into(scriptPage(main.text, styles).toByteArray()), files)
            }
            files.any { it.ending == "ts" } -> Boxed.Cannot(UNBUILT)
            else -> Boxed.Cannot(NOTHING)
        }
    }

    /** The page that opens first: index.html nearest the top, else the one the others lead to least. */
    private fun first(pages: List<Loose>): Loose {
        fun depth(f: Loose) = f.path.count { it == '/' }
        pages.filter { it.name.equals("index.html", true) || it.name.equals("index.htm", true) }.minByOrNull(::depth)?.let { return it }
        return pages.minWith(compareBy({ p -> pages.count { it !== p && p.name in it.text } }, ::depth, { it.path.lowercase() }))
    }

    private fun unbuilt(page: String) = SCRIPT_TAG.findAll(page).any { m ->
        val from = Gatherer.attribute(m.value, "src").orEmpty().substringBefore('?').lowercase()
        (from.endsWith(".tsx") || from.endsWith(".ts") || from.endsWith(".jsx")) && Gatherer.attribute(m.value, "type") != "text/babel"
    }

    private fun sheets(styles: List<Loose>) = styles.joinToString("") { "<style>${it.text.replace("</style", "<\\/style", true)}</style>\n" }

    private const val HEAD = "<!doctype html>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"

    /** A script on its own gets a page to run in, and p5.js when it is a sketch. */
    private fun scriptPage(code: String, styles: List<Loose>): String {
        val sketch = SKETCH.containsMatchIn(code)
        val module = Regex("(?m)^\\s*(?:import\\b[^(]|export\\b)").containsMatchIn(code)
        return HEAD + sheets(styles) + "<body>\n" + (if (sketch) "<script src=\"https://cdn.jsdelivr.net/npm/p5@1.11.0/lib/p5.min.js\"></script>\n" else "") +
            (if (module) names(code, emptyMap()) else "") + "<script${if (module) " type=\"module\"" else ""}>\n" + code.replace(SHEET, "").replace("</script", "<\\/script", true) + "\n</script>\n"
    }

    /**
     * Short names of libraries in the code ("recharts") lead to a site that has them ready for a browser. "standalone": as one
     * file, because a library in its parts can be more files than a post holds.
     */
    private fun names(code: String, known: Map<String, String>): String {
        val all = LinkedHashMap(known)
        BARE.findAll(code).map { it.groupValues[1] }.filter { it !in all }.forEach { all[it] = "https://esm.sh/$it?standalone&external=react,react-dom" }
        return "<script type=\"importmap\">" + org.json.JSONObject().put("imports", org.json.JSONObject(all as Map<*, *>)) + "</script>\n"
    }

    /** One React part, as AI chats write them, with the page and the tools it takes for granted. */
    private fun reactPage(code: String, styles: List<Loose>): String = HEAD + "<script src=\"https://cdn.tailwindcss.com\"></script>\n<script src=\"https://unpkg.com/@babel/standalone@7.26.4/babel.min.js\"></script>\n" +
        names(code, linkedMapOf(
            "react" to "https://esm.sh/react@18.3.1", "react/jsx-runtime" to "https://esm.sh/react@18.3.1/jsx-runtime?external=react",
            "react-dom" to "https://esm.sh/react-dom@18.3.1?external=react", "react-dom/client" to "https://esm.sh/react-dom@18.3.1/client?external=react",
        )) + sheets(styles) + "<body>\n<div id=\"root\"></div>\n<script type=\"text/plain\" id=\"folenzo-code\">\n" + code.replace(SHEET, "").replace("</script", "<\\/script", true) + "\n</script>\n<script>$MOUNT</script>\n"

    private const val MOUNT = "(()=>{const code=document.getElementById('folenzo-code').textContent;" +
        "const shown=({types:t})=>{const put=x=>t.expressionStatement(t.assignmentExpression('=',t.memberExpression(t.identifier('window'),t.identifier('folenzoApp')),x));" +
        "return{visitor:{ExportDefaultDeclaration(p){const d=p.node.declaration;if(d.id)p.replaceWithMultiple([d,put(t.cloneNode(d.id))]);else p.replaceWith(put(t.toExpression(d)))}," +
        "ExportNamedDeclaration(p){if(p.node.declaration)p.replaceWith(p.node.declaration);else if(!p.node.source)p.remove()}}}};" +
        "const made=Babel.transform(code,{filename:'app.tsx',plugins:[shown],presets:[['react',{runtime:'automatic'}],['typescript',{allExtensions:true,isTSX:true}]]}).code;" +
        "const s=document.createElement('script');s.type='module';s.textContent=made+" +
        "\"\\n;{const c=window.folenzoApp||(typeof App!=='undefined'?App:null);if(c)Promise.all([import('react'),import('react-dom/client')]).then(([r,d])=>d.createRoot(document.getElementById('root')).render(r.createElement(c)))}\";" +
        "s.onerror=()=>console.error('A library this code uses could not be loaded');document.body.append(s)})()"

    private val FENCE = Regex("```([\\w+-]*)[^\\n]*\\n([\\s\\S]*?)```")
    private val HTML_START = Regex("^(?:<!doctype|<\\?xml|<!--|<(?:html|head|body|script|style|meta|title|link|div|main|section|canvas|svg|button|h1|p)\\b)", RegexOption.IGNORE_CASE)
    private val HTML = Regex("</(?:html|body|div|script|style|p|h1|h2|button|canvas|svg|span|ul|table)>", RegexOption.IGNORE_CASE)
    private val JSX = Regex("(?:return|=>|render\\(|\\()\\s*\\(?\\s*<(?:[A-Za-z][\\w.]*[\\s/>]|>)")
    private val REACT = Regex("from\\s+[\"']react|\\bReact\\.|\\buse(?:State|Effect|Ref|Memo|Callback)\\b|export\\s+default|className=|function\\s+App\\b")
    private val PYTHON = Regex("(?m)^\\s*(?:def \\w+\\(.*\\).*:|class \\w+.*:|from [\\w.]+ import .+|import [\\w., ]+|print\\(.*\\)|(?:for|while|if|elif|with|try|else|except)\\b[^{]*:|@\\w+.*)\\s*(?:#.*)?$")
    private val SCRIPT = Regex("(?m)^\\s*(?:const|let|var)\\s+[\\w\$\\[{]|\\bfunction\\b\\s*\\w*\\(|=>|\\bdocument\\.|\\bwindow\\.|\\bconsole\\.|;\\s*$|^\\s*import\\b.*[\"'];?\\s*$")
    private val SCRIPT_TAG = Regex("<script\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>", RegexOption.IGNORE_CASE)
    private val TITLE = Regex("<title[^>]*>([^<]{1,60})", RegexOption.IGNORE_CASE)
    private val SKETCH = Regex("function\\s+setup\\s*\\([\\s\\S]*\\bcreateCanvas\\s*\\(")
    private val SERVED = Regex("require\\(\\s*[\"'](?:express|http|https|fs|net|child_process|koa|fastify|mongoose|pg|mysql2?|discord\\.js|socket\\.io)[\"']|from\\s+[\"'](?:express|node:[\\w/]+|http|fs|koa|fastify|mongoose|pg)[\"']")
    private val PY_SERVED = Regex("(?m)^\\s*(?:from|import)\\s+(?:flask|django|fastapi|uvicorn|streamlit|gradio|aiohttp|bottle|tornado|socketserver|http\\.server|discord|telegram)\\b")
    /** A style sheet asked for from a script. Its rules are already in the page. */
    private val SHEET = Regex("(?m)^\\s*import\\s+[\"'][^\"']+\\.s?css[\"'];?")
    /** Imports of the project's other files. */
    private val NEARBY = Regex("(?:from|import)\\s*\\(?\\s*[\"'](?:\\.{1,2}/|@/|~/)(?![^\"']*\\.(?:css|scss)[\"'])")
    private val BARE = Regex("(?m)(?:^|[;\\s])(?:import|export)\\b[^\"'`;]*?[\"']((?:@[\\w-]+/)?[A-Za-z][\\w.-]*(?:/[\\w./-]+)?)[\"']")
}
