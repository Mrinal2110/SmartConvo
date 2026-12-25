package com.folenzo.app.engine

import com.folenzo.app.engine.library.Hashtags
import kotlin.test.Test
import kotlin.test.assertTrue

/** How many of the picked hashtags fit, counted on testdata/hashtags-judge.txt. */
class JudgeTagsTest {
    @Test fun mostPicksFit() {
        for (part in listOf("tune", "check", "own")) {
            var good = 0; var all = 0; var must = 0; var found = 0; var first = 0; var files = 0
            for (one in java.io.File("../testdata/hashtags-judge.txt").readText().split("\n=== ").drop(1)) {
                val (which, kind, title, about, want) = one.substringBefore('\n').split('|').map { it.trim() }
                if (which != part) continue
                val content = one.substringAfter('\n')
                val got = Hashtags.pick(title, about, if (kind in setOf("html", "js", "py")) Hashtags.saidInCode(content, kind) else content, listOf(kind))
                val fits = want.split(',').map { it.trim().removePrefix("*") }
                val musts = want.split(',').map { it.trim() }.filter { it.startsWith("*") }.map { it.drop(1) }
                files++; good += got.count { it in fits }; all += got.size; must += musts.size; found += musts.count { it in got }
                if (got.firstOrNull { it !in setOf("technology", "code") } in fits) first++
                println("JUDGE $part $title: " + got.joinToString(", ") { if (it in fits) it else "($it)" } + "  | missed: " + musts.filter { it !in got })
            }
            println("JUDGE $part: $good of $all picks fit; $found of $must that matter were found; the first one fits in $first of $files")
            assertTrue(files > 9 && good * 4 >= all * 3, "$good of $all")
        }
    }
}
