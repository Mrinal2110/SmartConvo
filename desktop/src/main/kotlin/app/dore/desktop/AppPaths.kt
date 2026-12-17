package app.dore.desktop

import java.io.File

/** Where DoRe keeps its data on this PC: %LOCALAPPDATA%\DoRe on Windows (not roamed to other PCs). */
object AppPaths {
    val isWindows: Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("windows")

    val dataDir: File by lazy {
        val override = System.getProperty("dore.dataDir")?.takeIf { it.isNotBlank() }
        val dir = when {
            override != null -> File(override)
            isWindows -> File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "DoRe")
            else -> File(System.getProperty("user.home"), ".dore")
        }
        dir.apply { mkdirs() }
    }
}
