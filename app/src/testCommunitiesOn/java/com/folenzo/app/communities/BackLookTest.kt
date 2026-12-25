package com.folenzo.app.communities

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The two pictures behind Community, with what an admin changed in the panel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackLookTest {
    private val size = IntSize(1170, 2100)
    private val word = listOf(Hush.Box(40f, 300f, 300f, 330f, false))

    @Test fun withoutSettingsTheyAreBrusOriginals() {
        val x = BackLook()
        assertEquals(x, BackLook.of(null)); assertEquals(x, BackLook.of(JSONObject())); assertEquals(x, Api.lookOf("{\"home\":{}}").back)
        assertEquals(52, x.you.icons.size)
        assertEquals(WaterLook(true, true, 160, 20, 22, ALL_ICONS.map { it.key }, true, 1f, 1f, null), x.you)
        assertEquals(GlobeLook(true, true, 41, 3800, 300, 72, 1f, 3, 1f, null), x.globe)
    }

    @Test fun whatTheCloudSaysIsTakenAndKeptInRange() {
        val x = Api.lookOf("""{"home":{},"backgrounds":{"you_count":5000,"you_icons":"star, x,heart,star","you_ink":90,"you_tint":"colour","you_hex":"#336699","you_speed":50,"globe_beams":0,"globe_on":false,"globe_tint":"ink","globe_hex":"#336699","globe_size":3}}""").back
        assertEquals(200, x.you.count); assertEquals(35, x.you.ink); assertEquals(0xFF336699.toInt(), x.you.hex); assertEquals(0.5f, x.you.speed)
        assertEquals(listOf("heart"), x.you.icons.filter { it == "heart" }); assertTrue("x" !in x.you.icons)
        assertEquals(0, x.globe.beams); assertEquals(false, x.globe.on); assertEquals(null, x.globe.hex); assertEquals(25, x.globe.size)
        val broken = BackLook.of(JSONObject("""{"you_icons":"","you_tint":"colour","you_hex":"red"}"""))
        assertEquals(BackLook(), broken)
    }

    /** The ends of every range draw, take a tap and stay on the page. */
    @Test fun theEndsOfEachRangeWork() = runBlocking {
        val few = WaterLook(count = 20, size = 32, icons = listOf("heart"), beam = false, ink = 35); val many = WaterLook(count = 200, size = 12, speed = 2f, push = 2f)
        val bare = GlobeLook(size = 25, dots = 1500, stars = 0, beams = 0, spin = 0f); val full = GlobeLook(size = 48, dots = 5000, stars = 500, beams = 6, spin = 3f, speed = 2f)
        val b = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.scale(3f, 3f)
        val dir = java.io.File("build/screens/backgrounds").apply { mkdirs() }
        fun save(name: String) = java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        suspend fun shot(p: Living, name: String) {
            if (p is Water) p.fill(size, 3f) else (p as Globe).run { above = 100f; fill(size, 3f) }
            assertTrue(name, p.ready())
            repeat(400) { i -> if (i == 60) p.tap(5f, 5f, false); if (i == 160) p.tap(200f, 400f, true); if (i % 9 == 0) p.scrolled(90f); p.step() }
            c.drawColor(-1)
            if (p is Water) p.draw(c, p.look.hex ?: 0xFF0A0A0A.toInt(), word, listOf(Hush.Box(40f, 420f, 300f, 520f, false)), false) else (p as Globe).draw(c, p.look.hex ?: 0xFF0A0A0A.toInt(), false, word)
            save(name)
        }
        shot(Water(), "you-original"); shot(Water(few), "you-few"); shot(Water(many), "you-many"); shot(Water(WaterLook(icons = listOf("coffee", "leaf", "sun"), count = 60, size = 28, hex = 0xFF336699.toInt())), "you-own")
        shot(Globe(), "globe-original"); shot(Globe(bare), "globe-bare"); shot(Globe(full), "globe-full")
    }
}
