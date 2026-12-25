package com.folenzo.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The name and logo from the panel: kept on the phone, and never replaced by something the phone can't show. */
@RunWith(RobolectricTestRunner::class)
class BrandTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val saved get() = context.getSharedPreferences("brand", Context.MODE_PRIVATE)
    private val leaf = Brand.Look("Leaf & Co", "0 0 9 9", "M0 0h9v9z", "", "")

    @After fun back() { Brand.init(context); Brand.take(Brand.BUILT_IN); saved.edit().clear().commit() }

    @Test fun aChangeInThePanelShowsAndIsKeptForNextTime() {
        Brand.init(context)
        Brand.take(leaf)
        assertEquals("Leaf & Co", Brand.name); assertEquals(9f, Brand.symbol.width); assertNull(Brand.word) // nobody drew it: plain text
        val kept = saved.all.toMap()
        Brand.take(Brand.BUILT_IN)
        assertNotNull(Brand.word)
        saved.edit().apply { kept.forEach { (k, v) -> putString(k, v as String) } }.commit()
        Brand.init(context) // the app opens again without internet
        assertEquals("Leaf & Co", Brand.name); assertEquals(9f, Brand.symbol.width); assertNull(Brand.word)
    }

    @Test fun whatThePhoneCannotShowChangesNothing() {
        Brand.init(context)
        val before = Brand.symbol
        for (l in listOf(leaf.copy(name = ""), leaf.copy(name = "x".repeat(21)), leaf.copy(view = "0 0 0 9"), leaf.copy(view = "9 9"), leaf.copy(path = ""), leaf.copy(path = "not a drawing"))) Brand.take(l)
        assertEquals(Brand.BUILT_IN.name, Brand.name); assertSame(before, Brand.symbol); assertNull(saved.getString("name", null))
    }

    /** The phone's own copy is the server's: one name and two drawings, written twice, and this keeps them the same. */
    @Test fun theBuiltInOneIsTheServers() {
        val py = listOf("../cloud", "cloud").map { java.io.File(it, "smartcloud/communities/brand.py") }.first { it.exists() }.readText()
        fun short(k: String) = Regex("""(?m)^$k = "(.*)"""").find(py)!!.groupValues[1]
        fun long(k: String) = Regex("""(?m)^$k = \(\n([\s\S]*?)\n\)""").find(py)!!.groupValues[1].lines().joinToString("") { it.trim().removeSurrounding("\"") }
        assertEquals(Brand.Look(short("NAME"), short("VIEW"), long("PATH"), short("WORD_VIEW"), long("WORD_PATH")), Brand.BUILT_IN)
    }
}
