package com.folenzo.app.engine.voice

/**
 * Units and common short forms said in full for the voice ("5,000 mAh" → "5,000 milliamp hours",
 * "w.e.f." → "with effect from"). Only after a number for units, so words that look like units
 * ("a", "m", "in") are never touched; unknown short forms are left exactly as written.
 */
object SpokenUnits {
    private val UNITS: List<Pair<String, String>> = listOf(
        "mAh" to "milliamp hours", "kWh" to "kilowatt hours", "GHz" to "gigahertz", "MHz" to "megahertz", "Hz" to "hertz",
        "kW" to "kilowatts", "W" to "watts", "V" to "volts", "mm" to "millimetres", "cm" to "centimetres", "km" to "kilometres",
        "kg" to "kilograms", "g" to "grams", "ml" to "millilitres", "L" to "litres", "GB" to "gigabytes", "TB" to "terabytes",
        "MB" to "megabytes", "MP" to "megapixels", "RPM" to "R P M", "nits" to "nits", "sq ft" to "square feet", "sq. ft." to "square feet",
        "°C" to "degrees Celsius", "°F" to "degrees Fahrenheit", "%" to "percent", "km/h" to "kilometres per hour", "inch" to "inch",
    )
    private val unitRe: List<Pair<Regex, String>> = UNITS.sortedByDescending { it.first.length }.map { (u, w) ->
        // Case matters for single letters (W, V, L, g); a number must come first.
        Regex("(?<=\\d)\\s?" + Regex.escape(u) + "(?![\\p{L}\\d])") to " $w"
    }
    private val WORDS: List<Pair<Regex, String>> = listOf(
        Regex("(?i)\\bw\\.\\s?e\\.\\s?f\\.?") to "with effect from",
        Regex("(?i)\\bp\\.\\s?a\\.") to "per annum",
        Regex("\\bQty\\b\\.?|\\bqty\\b\\.?") to "quantity",
        Regex("(?i)\\bapprox\\.") to "approximately",
        Regex("\\bDOB\\b") to "date of birth",
        Regex("\\bIP(\\d)(\\d)\\b") to "I P $1 $2",
        Regex("(?i)\\bincl\\.") to "including",
        Regex("(?i)\\bnos\\.") to "numbers",
    )

    fun expand(text: String): String {
        var t = text
        for ((re, to) in WORDS) t = re.replace(t, to)
        for ((re, to) in unitRe) t = re.replace(t, to)
        return t.replace(Regex(" {2,}"), " ")
    }
}
