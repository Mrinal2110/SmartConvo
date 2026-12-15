package app.dore.desktop

import app.dore.desktop.auth.Auth
import app.dore.desktop.auth.Session
import app.dore.desktop.data.ChatCodec
import app.dore.desktop.data.PdfBoxTextSource
import app.dore.desktop.data.SqliteStore
import app.dore.desktop.data.StoredTurn
import app.dore.desktop.security.DevelopmentOnly
import app.dore.desktop.security.Dpapi
import app.dore.desktop.security.Vault
import app.dore.desktop.ui.Tokens
import app.dore.desktop.usage.Usage
import app.dore.desktop.usage.UsageContract
import app.dore.desktop.usage.UsagePrefs
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.Folders
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.AskQueue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopTest {
    @TempDir lateinit var dir: File

    private fun bytes(name: String) = DesktopTest::class.java.getResourceAsStream("/$name")!!.use { it.readBytes() }
    private fun vault() = Vault.open(dir, if (AppPaths.isWindows) Dpapi else DevelopmentOnly)

    @Test fun `vault round trip, same key after reopening, tampering refused`() {
        val sealed = vault().seal("Annual leave: 24 days")!!
        assertTrue(sealed.startsWith("v1:"))
        assertFalse("Annual" in sealed)
        assertEquals("Annual leave: 24 days", vault().open(sealed))
        val raw = vault().sealBytes(byteArrayOf(1, 2, 3))
        raw[raw.size - 1] = (raw.last() + 1).toByte()
        assertFailsWith<Exception> { vault().openBytes(raw) }
        assertEquals("plain", vault().open("plain")) // rows written before encryption still read
    }

    @Test fun `DPAPI wraps the key on Windows`() {
        assumeTrue(AppPaths.isWindows)
        val key = ByteArray(32) { it.toByte() }
        val wrapped = Dpapi.protect(key)
        assertFalse(wrapped.contentEquals(key))
        assertTrue(Dpapi.unprotect(wrapped).contentEquals(key))
    }

    @Test fun `library survives a restart, encrypted on disk, and answers the same`() {
        val db = File(dir, "dore.db")
        val pdf = PdfBoxTextSource()
        val question = "How many days of annual leave do I get?"
        val first: String
        SqliteStore(db, vault()).use { store ->
            val lib = Library("personal", store)
            for (name in listOf("Leave-Policy.txt", "Mrinal-Resume.pdf", "Invoice-INV-2026-0417.docx")) {
                assertTrue(lib.add(Importer.extract(name, bytes(name)) { pdf.read(it) }) is CommitResult.Committed, name)
            }
            val leave = lib.documents.first { it.name == "Leave-Policy.txt" }
            store.saveNickname("personal", leave.docId, "hr rules")
            val a = AskQueue(AnswerEngine(lib)).ask(question, null)!!
            assertEquals(Outcome.ANSWERED, a.outcome)
            assertContains(a.display, "24")
            first = a.display
            store.saveTurn("personal", "library", StoredTurn(1, 1, question, ChatCodec.encode(a)))
        }
        // Nothing readable on disk: names, text and chat are sealed.
        val raw = db.readBytes().decodeToString() + (File(dir, "dore.db-wal").takeIf { it.isFile }?.readBytes()?.decodeToString() ?: "")
        assertFalse("Annual leave" in raw); assertFalse("Leave-Policy" in raw); assertFalse("hr rules" in raw); assertFalse("annual leave do I" in raw)

        SqliteStore(db, vault()).use { store ->
            val lib = Library("personal", store)
            assertEquals(3, lib.documents.size)
            val leave = lib.documents.first { it.name == "Leave-Policy.txt" }
            assertEquals(mapOf(leave.docId to "hr rules"), store.loadNicknames("personal"))
            assertEquals(first, AskQueue(AnswerEngine(lib)).ask(question, null)!!.display)
            val saved = store.loadChat("personal", "library").single()
            assertEquals(first, ChatCodec.decode(saved.answerJson!!)!!.display)
            // Another profile sees nothing of this one.
            assertTrue(store.loadAll("other").isEmpty())
            assertFailsWith<IllegalArgumentException> { store.saveNickname("other", leave.docId, "x") }
            lib.delete(leave.docId)
            assertTrue(store.loadNicknames("personal").isEmpty())
        }
    }

    @Test fun `stacks persist`() {
        SqliteStore(File(dir, "s.db"), vault()).use { store ->
            val lib = Library("personal", store)
            val id = (lib.add(Importer.extract("Leave-Policy.txt", bytes("Leave-Policy.txt"), null)) as CommitResult.Committed).revision.docId
            Folders("personal", store).create("Work", listOf(id))
            assertEquals(listOf(id), Folders("personal", store).all.single().docIds)
        }
    }

    @Test fun `@ picks files by nickname or title, # picks stacks`() {
        val docs = listOf(
            Mentionable("a", "Leave Policy", "hr rules"),
            Mentionable("b", "Mrinal Resume", null),
            Mentionable("stack:1", "Work", null, setOf("a", "b")),
        )
        assertEquals(Mentions.Typing('@', "hr"), Mentions.typing("what does @hr"))
        assertEquals(Mentions.Typing('#', "wo"), Mentions.typing("#wo"))
        assertNull(Mentions.typing("mail me at bru@example"))
        assertEquals(listOf("a"), Mentions.suggest("hr", docs.filter { it.stackDocIds == null }).map { it.docId })
        assertEquals(listOf("b"), Mentions.suggest("res", docs.filter { it.stackDocIds == null }).map { it.docId })
        assertEquals("ask @hr_rules ", Mentions.complete("ask @hr", docs[0]))

        val r = Mentions.resolve("How much sick leave in @hr_rules?", docs)
        assertEquals(setOf("a"), r.docIds)
        assertEquals("How much sick leave in ?".replace(" ?", "?"), r.question.replace(" ?", "?"))
        assertEquals(setOf("b"), Mentions.resolve("@Mrinal_Resume email", docs).docIds)
        assertEquals(setOf("a", "b"), Mentions.resolve("totals in #work", docs).docIds)
        assertTrue(Mentions.resolve("email bru@example.com", docs).docIds.isEmpty())
    }

    private class Prefs : UsagePrefs { override var enabled = false; override var install: String? = null }

    @Test fun `usage stats are off by default and only send contract names`() {
        val sent = mutableListOf<String>()
        val prefs = Prefs()
        val u = Usage(prefs, "https://api.example", "0.8.0", { "token" }, post = { _, _, body -> sent += body; 202 })
        u.record("import_success"); u.flush(force = true)
        assertTrue(sent.isEmpty())
        assertEquals(0, u.queued)

        u.setEnabled(true)
        val install = prefs.install!!
        u.record("question_answered")
        assertFailsWith<IllegalArgumentException> { u.record("question_text_leak") }
        u.flush(force = true)
        val body = org.json.JSONObject(sent.single())
        assertEquals("windows", body.getString("platform"))
        assertEquals(install, body.getString("install"))
        assertEquals(listOf("beta_opt_in", "question_answered"), (0 until body.getJSONArray("events").length()).map { body.getJSONArray("events").getJSONObject(it).getString("name") })
        assertEquals(0, u.queued)

        u.setEnabled(false)
        assertNull(prefs.install)
        u.setEnabled(true)
        assertNotEquals(install, prefs.install) // a new install id after opting out
    }

    @Test fun `usage events kept when offline`() {
        val prefs = Prefs()
        val u = Usage(prefs, "https://api.example", "0.8.0", { "token" }, post = { _, _, _ -> -1 })
        u.setEnabled(true); u.record("beta_open"); u.flush(force = true)
        assertEquals(2, u.queued)
    }

    @Test fun `every event the app records is in the shared contract`() {
        val used = listOf("beta_open", "beta_opt_in", "import_success", "reading_open", "source_open") +
            Outcome.entries.map { "question_" + it.name.lowercase() }
        assertTrue(UsageContract.events.containsAll(used), (used - UsageContract.events).toString())
    }

    @Test fun `colours come from the shared design tokens`() {
        assertEquals(Tokens.color("#FAF8F3"), Tokens.light.bg)
        assertEquals(Tokens.color("#1C1A17"), Tokens.light.textHi)
        assertEquals(Tokens.color("#A8843A"), Tokens.light.gold)
        assertEquals(Tokens.color("#141414"), Tokens.dark.bg)
        assertEquals(90, Tokens.motion("press"))
    }

    @Test fun `sign-in helpers`() {
        assertEquals(mapOf("code" to "4/0A b", "state" to "x"), Auth.parseQuery("code=4%2F0A+b&state=x"))
        assertEquals("a=1+2&b=%26", Auth.form("a" to "1 2", "b" to "&"))
        val s = Session("uid", "e@x", "Bru", "id", "refresh", 42)
        assertEquals(s, Session.fromJson(s.toJson()))
    }

    @Test fun `display titles match Android`() {
        assertEquals("Leave Policy", displayTitle("Leave-Policy.txt"))
        assertEquals("Mrinal Resume", displayTitle("Mrinal_Resume (2).pdf"))
    }
}
