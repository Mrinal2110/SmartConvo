package com.folenzo.app.communities

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

/** A crash report must never carry a file's name or a word of what is in it. */
class CrashReportsTest {
    private val secret = "Salary-letter-Asha.pdf"

    private fun crash(): Throwable = try {
        try { throw FileNotFoundException("/data/user/0/com.folenzo.app/files/$secret (No such file)") }
        catch (e: Exception) { throw IllegalStateException("Couldn't read $secret", e).apply { addSuppressed(RuntimeException(secret)) } }
    } catch (e: Exception) { e }

    @Test fun `the words are gone, the place in the code stays`() {
        val e = crash()
        val c = CrashReports.clean(e)
        assertFalse(c.stackTraceToString().contains("Salary"))
        assertTrue(c.stackTraceToString().contains("java.io.FileNotFoundException"))
        assertEquals("java.lang.IllegalStateException", c.message)
        assertArrayEquals(e.stackTrace, c.stackTrace)
        assertArrayEquals(e.cause!!.stackTrace, c.cause!!.stackTrace)
        assertEquals(0, c.suppressed.size)
    }

    @Test fun `a circle of causes ends`() {
        val a = RuntimeException(secret); val b = RuntimeException(secret, a); a.initCause(b)
        assertFalse(CrashReports.clean(a).stackTraceToString().contains("Salary"))
    }

    @Test fun `what comes next in line gets the cleaned error`() {
        var got: Throwable? = null
        CrashReports.Clean { _, e -> got = e }.uncaughtException(Thread.currentThread(), crash())
        assertFalse(got!!.stackTraceToString().contains("Salary"))
    }
}
