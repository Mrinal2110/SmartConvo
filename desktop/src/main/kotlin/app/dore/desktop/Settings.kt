package app.dore.desktop

import app.dore.desktop.usage.UsagePrefs
import org.json.JSONObject
import java.io.File

/** Small, non-sensitive preferences (theme, usage-stats choice) in settings.json beside the library. */
class Settings(private val file: File) : UsagePrefs {
    private val o: JSONObject = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }

    var dark: Boolean
        get() = o.optBoolean("dark", false)
        set(v) { o.put("dark", v); save() }

    /** Off until the person turns it on. */
    override var enabled: Boolean
        get() = o.optBoolean("usage", false)
        set(v) { o.put("usage", v); save() }

    override var install: String?
        get() = o.optString("usage_install").ifBlank { null }
        set(v) { if (v == null) o.remove("usage_install") else o.put("usage_install", v); save() }

    @Synchronized private fun save() {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString(2))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
}
