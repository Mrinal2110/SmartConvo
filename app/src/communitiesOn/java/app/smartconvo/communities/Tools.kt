package app.smartconvo.communities

/**
 * The tools a page in the box may ask for (Bru, 23 December: ten common ones for general use). Each version of them works,
 * because what a page gets is the very file it names. Any other address is refused, and its maker is told before posting.
 * To add a tool, add a line; to take one out, delete it.
 */
internal enum class Tool(
    val shown: String, val does: String,
    /** Its names on npm, which jsDelivr, unpkg and esm.sh use. */
    val npm: Set<String> = emptySet(),
    /** Its names on cdnjs. */
    val cdnjs: Set<String> = emptySet(),
    /** Sites that hold nothing but this tool, with where on them. */
    val own: List<String> = emptyList(),
) {
    TAILWIND("Tailwind CSS", "styling and layout", setOf("tailwindcss", "@tailwindcss/browser"), setOf("tailwindcss"), listOf("cdn.tailwindcss.com/")),
    FONTS("Google Fonts", "typefaces", own = listOf("fonts.googleapis.com/", "fonts.gstatic.com/")),
    FONT_AWESOME("Font Awesome", "icons", setOf("@fortawesome/fontawesome-free", "font-awesome"), setOf("font-awesome"), listOf("use.fontawesome.com/releases/")),
    LUCIDE("Lucide", "icons", setOf("lucide", "lucide-static"), setOf("lucide")),
    JQUERY("jQuery", "buttons, menus and small effects", setOf("jquery"), setOf("jquery"), listOf("code.jquery.com/jquery-")),
    REACT("React", "small apps", setOf("react", "react-dom", "scheduler", "@babel/standalone", "babel-standalone"), setOf("react", "react-dom", "babel-standalone")),
    THREE("Three.js", "3D scenes and games", setOf("three"), setOf("three.js")),
    GSAP("GSAP", "animation", setOf("gsap"), setOf("gsap")),
    CHART("Chart.js", "charts", setOf("chart.js"), setOf("chart.js")),
    P5("p5.js", "drawing, art and sound", setOf("p5"), setOf("p5.js"));

    companion object {
        /** The tool an address belongs to, or null. */
        fun at(address: String): Tool? {
            if (!address.startsWith("https://")) return null
            val a = address.removePrefix("https://").substringBefore('#').substringBefore('?').let { if ('/' in it) it else "$it/" }
            val host = a.substringBefore('/').lowercase()
            val path = a.substringAfter('/')
            if ('%' in path && ENCODED.containsMatchIn(path) || path.split('/').any { it == ".." } || '\\' in path) return null
            val npm = when (host) {
                "cdn.jsdelivr.net" -> if (path.startsWith("npm/")) path.removePrefix("npm/") else return null
                "unpkg.com", "esm.sh" -> path
                "cdnjs.cloudflare.com" -> return path.takeIf { it.startsWith("ajax/libs/") }?.removePrefix("ajax/libs/")?.substringBefore('/')?.lowercase()?.let { n -> entries.firstOrNull { n in it.cdnjs } }
                else -> return entries.firstOrNull { t -> t.own.any { "$host/$path".startsWith(it) } }
            }
            val parts = npm.split('/')
            val name = if (npm.startsWith("@")) parts.take(2).joinToString("/") { it } else parts[0]
            return name.let { if (it.startsWith("@")) "@" + it.drop(1).substringBefore('@') else it.substringBefore('@') }.let { n -> entries.firstOrNull { n in it.npm } }
        }
        /** A slash or a dot written another way could lead out of the tool's own place. */
        private val ENCODED = Regex("%(?:2e|2f|5c|25)", RegexOption.IGNORE_CASE)
    }
}
