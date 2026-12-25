package com.folenzo.app.engine.slides

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** The theme's colours, and the changes a slide asks for on them (lighter, darker, see-through). */
internal class SlideColors(private val scheme: Map<String, Int>, private val map: Map<String, String>) {
    fun named(name: String): Int? = scheme[map[name] ?: name] ?: scheme[ALIAS[name] ?: name]
    fun with(other: Map<String, Int>) = SlideColors(scheme + other, map)
    fun mapped(over: Map<String, String>) = SlideColors(scheme, over)

    /** The colour written inside [n]. [own] is what "the shape's own colour" means in a theme's style. */
    fun of(n: Node?, own: Int? = null): Int? {
        return one(n?.children?.firstOrNull { it.name in KINDS } ?: return null, own)
    }

    /** The colour [c] itself is. */
    fun one(c: Node, own: Int? = null): Int? {
        if (c.name !in KINDS) return null
        val base = when (c.name) {
            "srgbClr" -> c["val"]?.toLongOrNull(16)?.toInt()?.or(0xFF shl 24)
            "sysClr" -> (c["lastClr"] ?: if (c["val"] == "window") "FFFFFF" else "000000").toLongOrNull(16)?.toInt()?.or(0xFF shl 24)
            "schemeClr" -> if (c["val"] == "phClr") own else c["val"]?.let(::named)
            "prstClr" -> preset(c["val"] ?: "black")
            "scrgbClr" -> rgb(curve((c.num("r") ?: 0f) / 100_000f), curve((c.num("g") ?: 0f) / 100_000f), curve((c.num("b") ?: 0f) / 100_000f), 1f)
            else -> fromHsl((c.num("hue") ?: 0f) / 21_600_000f, (c.num("sat") ?: 0f) / 100_000f, (c.num("lum") ?: 0f) / 100_000f, 1f)
        } ?: return null
        return c.children.fold(base) { color, change -> changed(color, change.name, (change.num("val") ?: 0f) / 100_000f) }
    }

    companion object {
        private val KINDS = setOf("srgbClr", "sysClr", "schemeClr", "prstClr", "scrgbClr", "hslClr")
        private val ALIAS = mapOf("bg1" to "lt1", "tx1" to "dk1", "bg2" to "lt2", "tx2" to "dk2")

        /** [part] of a colour, the rest white. */
        fun lighter(color: Int, part: Float) = changed(color, "tint", part)

        fun scheme(theme: Node?): Map<String, Int> {
            val none = SlideColors(emptyMap(), emptyMap())
            return theme?.find("clrScheme")?.children.orEmpty().mapNotNull { c -> none.of(c)?.let { c.name to it } }.toMap()
        }

        private fun changed(c: Int, what: String, v: Float): Int {
            val a = (c ushr 24) / 255f; val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
            fun each(f: (Float) -> Float) = rgb(curve(f(line(r))), curve(f(line(g))), curve(f(line(b))), a)
            fun hsl(f: (FloatArray) -> Unit): Int { val x = toHsl(r, g, b); f(x); return fromHsl(((x[0] % 1f) + 1f) % 1f, x[1].coerceIn(0f, 1f), x[2].coerceIn(0f, 1f), a) }
            return when (what) {
                "alpha" -> rgb(r, g, b, v); "alphaMod" -> rgb(r, g, b, a * v); "alphaOff" -> rgb(r, g, b, a + v)
                "shade" -> each { it * v }
                "tint" -> each { it * v + (1 - v) }
                "lumMod" -> hsl { it[2] *= v }; "lumOff" -> hsl { it[2] += v }; "lum" -> hsl { it[2] = v }
                "satMod" -> hsl { it[1] *= v }; "satOff" -> hsl { it[1] += v }; "sat" -> hsl { it[1] = v }
                "hueMod" -> hsl { it[0] *= v }; "hueOff" -> hsl { it[0] += v * 100_000f / 21_600_000f }
                "gray" -> (0.3f * r + 0.59f * g + 0.11f * b).let { rgb(it, it, it, a) }
                "inv" -> rgb(1 - r, 1 - g, 1 - b, a)
                "comp" -> hsl { it[0] += 0.5f }
                else -> c
            }
        }

        private fun line(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        private fun curve(v: Float) = v.coerceIn(0f, 1f).let { if (it <= 0.0031308f) it * 12.92f else 1.055f * it.pow(1 / 2.4f) - 0.055f }
        private fun rgb(r: Float, g: Float, b: Float, a: Float): Int {
            fun part(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
            return (part(a) shl 24) or (part(r) shl 16) or (part(g) shl 8) or part(b)
        }

        private fun toHsl(r: Float, g: Float, b: Float): FloatArray {
            val hi = maxOf(r, g, b); val lo = minOf(r, g, b); val l = (hi + lo) / 2; val d = hi - lo
            if (d < 1e-5f) return floatArrayOf(0f, 0f, l)
            val h = when (hi) { r -> ((g - b) / d + 6) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 } / 6
            return floatArrayOf(h, d / (1 - abs(2 * l - 1)).coerceAtLeast(1e-5f), l)
        }

        private fun fromHsl(h: Float, s: Float, l: Float, a: Float): Int {
            val c = (1 - abs(2 * l - 1)) * s; val x = c * (1 - abs((h * 6) % 2 - 1)); val m = l - c / 2
            val (r, g, b) = when ((h * 6).toInt() % 6) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
            return rgb(r + m, g + m, b + m, a)
        }

        private fun preset(name: String): Int = (0xFF shl 24) or when (name) {
            "white" -> 0xFFFFFF; "red" -> 0xFF0000; "green" -> 0x008000; "lime" -> 0x00FF00; "blue" -> 0x0000FF; "yellow" -> 0xFFFF00
            "orange" -> 0xFFA500; "gray", "grey" -> 0x808080; "ltGray", "lightGray", "lightGrey" -> 0xD3D3D3; "dkGray", "darkGray", "darkGrey" -> 0xA9A9A9
            "silver" -> 0xC0C0C0; "navy" -> 0x000080; "teal" -> 0x008080; "maroon" -> 0x800000; "purple" -> 0x800080; "olive" -> 0x808000
            "cyan", "aqua" -> 0x00FFFF; "magenta", "fuchsia" -> 0xFF00FF; "pink" -> 0xFFC0CB; "brown" -> 0xA52A2A; "gold" -> 0xFFD700
            "skyBlue" -> 0x87CEEB; "dkBlue", "darkBlue" -> 0x00008B; "dkGreen", "darkGreen" -> 0x006400; "dkRed", "darkRed" -> 0x8B0000
            "tomato" -> 0xFF6347; "coral" -> 0xFF7F50; "indigo" -> 0x4B0082; "violet" -> 0xEE82EE; "steelBlue" -> 0x4682B4; "whiteSmoke" -> 0xF5F5F5
            else -> 0
        }
    }
}
