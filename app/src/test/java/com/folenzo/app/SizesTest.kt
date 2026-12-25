package com.folenzo.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Every text size written in the app's screens is one of the five in ui/Theme.kt (Type), given as the design gives it (.ds). */
class SizesTest {
    /** Drawn content, not text of the app: pages made from a written article, and the pictures of pages and covers. */
    private val drawn = setOf("WrittenPages.kt")

    @Test fun `only five sizes`() {
        val src = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src") }.first { it.isDirectory }
        val wrong = listOf("main", "communitiesOn", "communitiesOff").flatMap { File(src, it).walkTopDown().filter { f -> f.extension == "kt" && f.name !in drawn } }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                val sizes = Regex("""fontSize = ([0-9.]+)\.(\w+)""").findAll(line).filter { it.groupValues[2] != "ds" || it.groupValues[1].toFloat() !in listOf(12f, 13f, 14f, 15f, 22f) }.toList()
                if (sizes.isEmpty()) null else "${f.name}:${i + 1} ${sizes.joinToString { it.value }}"
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }
}
