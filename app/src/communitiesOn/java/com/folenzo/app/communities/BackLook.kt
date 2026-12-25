package com.folenzo.app.communities

import org.json.JSONObject

/*
 * What an admin can change about the two pictures that live behind Community (panel: Backgrounds, cloud config/backgrounds).
 * The defaults are Bru's originals of 25 Dec. The ranges stand here too, so a wrong answer can't make a page
 * unreadable or a phone slow. How quiet both get behind words is not a setting.
 */

/** The icons behind a person's own profile. [speed] and [push]: 1 is as designed. [hex] null: the colour of the page's words. */
data class WaterLook(
    val on: Boolean = true, val moves: Boolean = true, val count: Int = 160, val size: Int = 20, val ink: Int = 22,
    val icons: List<String> = ALL_ICONS.map { it.key }, val beam: Boolean = true, val speed: Float = 1f, val push: Float = 1f, val hex: Int? = null,
)

/** The globe behind Community. [spin] and [speed]: 1 is as designed. */
data class GlobeLook(
    val on: Boolean = true, val moves: Boolean = true, val size: Int = 41, val dots: Int = 3800, val stars: Int = 300, val ink: Int = 72,
    val spin: Float = 1f, val beams: Int = 3, val speed: Float = 1f, val hex: Int? = null,
)

/** [youPic] and [globePic] stand in for the originals once an admin uploaded something. My Space has no original, so [space] is null until then. */
data class BackLook(
    val you: WaterLook = WaterLook(), val globe: GlobeLook = GlobeLook(),
    val youPic: PicLook? = null, val globePic: PicLook? = null, val space: PicLook? = null,
) {
    companion object {
        /** The settings in use: what the cloud said last, also after a restart. */
        fun now() = HomeCache.look?.back ?: BackLook()

        fun of(o: JSONObject?, pictures: JSONObject? = null): BackLook {
            if (o == null) return BackLook()
            val y = WaterLook(); val g = GlobeLook()
            fun i(k: String, v: Int, lo: Int, hi: Int) = o.optInt(k, v).coerceIn(lo, hi)
            fun part(k: String, lo: Int, hi: Int) = i(k, 100, lo, hi) / 100f
            fun ink(of: String): Int? = o.optString("${of}_hex").takeIf { o.optString("${of}_tint") == "colour" && Regex("^#[0-9A-Fa-f]{6}$").matches(it) }?.let { it.drop(1).toInt(16) or (0xFF shl 24) }
            val names = o.optString("you_icons").split(",")
            val sha = Regex("^[0-9a-f]{64}$")
            fun pic(at: String): PicLook? {
                val id = o.optString("${at}_pic").takeIf { Regex("^[0-9a-f]{20}$").matches(it) && o.optBoolean("${at}_on") } ?: return null
                val p = pictures?.optJSONObject(id) ?: return null
                val light = p.optJSONObject("light")?.optString("sha256").orEmpty(); val dark = p.optJSONObject("dark")?.optString("sha256").orEmpty()
                val kind = p.optString("kind")
                if (!sha.matches(light) || !sha.matches(dark) || kind != "still" && kind != "moving") return null
                return PicLook(Uploaded(id, kind == "moving", light, dark), o.optBoolean("${at}_moves", true), i("${at}_fade", 25, 5, 40) / 100f)
            }
            return BackLook(
                WaterLook(
                    o.optBoolean("you_on", y.on), o.optBoolean("you_moves", y.moves), i("you_count", y.count, 20, 200), i("you_size", y.size, 12, 32), i("you_ink", y.ink, 8, 35),
                    y.icons.filter { it in names }.ifEmpty { y.icons }, o.optBoolean("you_beam", y.beam), part("you_speed", 40, 200), part("you_push", 0, 200), ink("you"),
                ),
                GlobeLook(
                    o.optBoolean("globe_on", g.on), o.optBoolean("globe_moves", g.moves), i("globe_size", g.size, 25, 48), i("globe_dots", g.dots, 1500, 5000), i("globe_stars", g.stars, 0, 500),
                    i("globe_ink", g.ink, 30, 85), part("globe_spin", 0, 300), i("globe_beams", g.beams, 0, 6), part("globe_speed", 40, 200), ink("globe"),
                ),
                pic("you"), pic("globe"), pic("space"),
            )
        }
    }
}
