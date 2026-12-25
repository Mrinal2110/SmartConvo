package com.folenzo.app.communities

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The one code box: nobody is asked what the code is or which file opens first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CodeBoxTest {
    private fun f(path: String, text: String = "x") = Loose(path, text.toByteArray())
    private fun runs(vararg files: Loose) = CodeBox.of(files.toList()) as Boxed.Runs
    private fun why(vararg files: Loose) = (CodeBox.of(files.toList()) as Boxed.Cannot).why
    private fun page(b: Boxed.Runs) = OwnFiles.split(b.bytes).first.decodeToString()

    @Test fun pastedCodeIsKnownByItself() {
        for ((code, kind) in listOf(
            "<!DOCTYPE html><html><body>hi</body></html>" to "html", "<div id=a></div><script>a.textContent=1</script>" to "html", "<style>b{}</style><b>x</b>" to "html",
            "import React, { useState } from 'react';\nexport default function App() {\n  const [n, set] = useState(0);\n  return (\n    <button onClick={() => set(n + 1)}>{n}</button>\n  );\n}" to "tsx",
            "const App = () => <h1 className=\"x\">Hi</h1>;\nexport default App;" to "tsx",
            "for i in range(3):\n    print(i)" to "py", "import random\nprint(random.random())" to "py", "def f(x):\n    return x\nprint(f(2))" to "py", "class A:\n    pass" to "py",
            "function setup(){ createCanvas(200,200) }\nfunction draw(){ circle(9,9,9) }" to "js", "const a = 1;\nconsole.log(a);" to "js", "document.body.innerHTML = '<b>x</b>'" to "js", "if (a) {\n  b();\n}" to "js",
            "Packing list\nTwo shirts and one warm jacket.\nTickets, printed." to "txt", "Read this: it is good." to "txt",
        )) assertEquals(code, kind, CodeBox.kindOf(code))
    }

    @Test fun anAnswerCopiedFromAChatIsPutTogether() {
        val b = CodeBox.pasted("Here is your page:\n```html\n<!doctype html><title>Rain</title><p id=p>x</p>\n```\n```css\np{color:red}\n```\nand\n```js\np.textContent='wet'\n```\nEnjoy!") as Boxed.Runs
        val p = page(b)
        assertEquals("Rain", b.name)
        assertTrue("p{color:red}" in p && "p.textContent='wet'" in p && "Enjoy" !in p && "```" !in p)
        assertTrue(CodeBox.pasted("buy milk") is Boxed.Words)
    }

    @Test fun aFolderIsOneFileAndThePageIsNotChanged() {
        val html = "<!doctype html><title>Snake</title><link rel=stylesheet href=css/a.css><script src=js/game.js></script><img src='img/cat 1.png'>"
        val b = runs(f("snake/js/game.js", "fetch('../data/levels.json')"), f("snake/index.html", html), f("snake/css/a.css"), f("snake/img/cat 1.png"), f("snake/data/levels.json", "[1]"), f("snake/.git/config"), f("snake/node_modules/a/b.js"), f("snake/about.html", "<a href=index.html>back</a>"))
        assertEquals("Snake" to "html", b.name to b.ending)
        val (page, own) = OwnFiles.split(b.bytes)
        assertEquals(html, page.decodeToString())
        assertEquals(setOf("js/game.js", "css/a.css", "img/cat 1.png", "data/levels.json", "about.html"), own.paths)
        assertEquals("[1]", own.answer("/data/levels.json")!!.bytes.decodeToString()); assertEquals("application/json", own.answer("data/LEVELS.json")!!.type)
        assertEquals(6, b.taken.size)
        assertNull(own.answer("/etc/passwd")); assertNull(own.answer("/../../x"))
    }

    @Test fun theFileThatOpensFirstIsFound() {
        assertTrue("FIRST" in page(runs(f("a.html", "x"), f("sub/index.html", "x"), f("index.html", "FIRST"))))
        assertTrue("FIRST" in page(runs(f("about.html", "x"), f("home.html", "FIRST <a href=about.html>"))))
        // A finished project inside an unfinished one.
        val p = runs(f("app/package.json", "{}"), f("app/index.html", "<script type=module src=/src/main.tsx></script>"), f("app/dist/index.html", "DONE<script src=/assets/i.js></script>"), f("app/dist/assets/i.js", "1"))
        assertTrue("DONE" in page(p)); assertNotNull(OwnFiles.split(p.bytes).second.answer("/assets/i.js"))
        // Picked one by one, files have no folders.
        assertNotNull(OwnFiles.split(runs(f("index.html"), f("style.css")).bytes).second.answer("/css/style.css"))
    }

    @Test fun whatCannotRunSaysWhy() {
        assertEquals(CodeBox.UNBUILT, why(f("package.json", "{}"), f("index.html", "<script type=\"module\" src=\"/src/main.jsx\"></script>"), f("src/main.jsx")))
        assertEquals(CodeBox.UNBUILT, why(f("package.json", "{}"), f("app/page.tsx")))
        assertEquals(CodeBox.SERVER, why(f("server.js", "const express = require('express')")))
        assertEquals(CodeBox.SERVER, why(f("package.json", "{}"), f("server.js", "const express = require('express')")))
        assertEquals(CodeBox.SERVER, why(f("app.py", "from flask import Flask")))
        assertEquals(CodeBox.PART, why(f("a.jsx", "import {Button} from '@/components/ui/button'\nexport default ()=><Button/>")))
        assertEquals(CodeBox.PYTHONS, why(f("a.py"), f("b.py")))
        assertEquals(CodeBox.NOTHING, why(f("a.php")))
        assertEquals(CodeBox.NOTHING, (CodeBox.of(emptyList()) as Boxed.Cannot).why)
    }

    @Test fun aReactPartGetsAPageAndTheLibrariesItNames() {
        val p = page(runs(f("Shop.jsx", "import { Heart } from 'lucide-react';\nimport {\n  LineChart,\n} from \"recharts\";\nimport './App.css';\nexport default function Shop(){return <Heart/>}"), f("App.css", ".a{color:red}")))
        for (n in listOf("\"react\":", "\"react-dom/client\":", "\"lucide-react\":", "\"recharts\":", ".a{color:red}")) assertTrue(n, n in p.replace("\\/", "/"))
        assertFalse("import './App.css'" in p)
        assertTrue("p5.min.js" in page(runs(f("sketch.js", "function setup(){createCanvas(9,9)}"))))
    }

    @Test fun aZipIsAFolder() {
        val zip = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> listOf("g/index.html", "g/a.js", "__MACOSX/g/._a.js").forEach { z.putNextEntry(ZipEntry(it)); z.write(1); z.closeEntry() } } }.toByteArray()
        assertEquals(listOf("g/index.html", "g/a.js"), CodeBox.unzip(zip)!!.map { it.path })
        assertNull(CodeBox.unzip("no".toByteArray()))
        val bomb = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("a.js")); repeat(20) { z.write(ByteArray(1 shl 20)) }; z.closeEntry() } }.toByteArray()
        assertNull(CodeBox.unzip(bomb))
    }

    @Test fun aDamagedBlockLeavesThePageAsItIs() {
        val made = OwnFiles(mapOf("a b/é.js" to byteArrayOf(0, 1, 2), "empty.txt" to ByteArray(0))).into("<p>hi".toByteArray())
        val (page, own) = OwnFiles.split(made)
        assertEquals("<p>hi", page.decodeToString()); assertArrayEquals(byteArrayOf(0, 1, 2), own.answer("a b/é.js")!!.bytes); assertEquals(0, own.answer("empty.txt")!!.bytes.size)
        for (bad in listOf("<p>\n<script type=\"application/x-folenzo-files\">\nnonsense</script>\n", "<p>\n<script type=\"application/x-folenzo-files\">\na.js !!!\n</script>\n", "<p>", "")) {
            val (p, o) = OwnFiles.split(bad.toByteArray())
            assertEquals(bad, p.decodeToString()); assertTrue(o.isEmpty)
        }
    }

    private fun picked(name: String, text: String = "x") = Picked(name, mimeOf(name), text.toByteArray(), null, emptyList(), text)

    @Test fun inAPostOnlyWhatTheCodeUsesJoinsIt() {
        val all = joined(listOf(picked("a.png"), picked("game.js"), picked("Report.pdf"), picked("holiday.jpg"), picked("index.html", "<title>Cats</title><img src=a.png><script src=game.js></script>")))
        assertEquals(listOf("Cats.html", "Report.pdf", "holiday.jpg"), all.map { it.name })
        val alone = listOf(picked("index.html")); assertTrue(joined(alone) === alone)
        val none = listOf(picked("a.png"), picked("b.pdf")); assertTrue(joined(none) === none)
    }
}
