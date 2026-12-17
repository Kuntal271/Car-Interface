package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A screen as the step model reads it ([ScreenText]): the budget, what is kept first, password fields, pictures, signatures. */
class ScreenTextTest {
    private val names = listOf(
        "whatsapp_chats", "whatsapp_chat_rahul", "whatsapp_chat_rahul_typed", "whatsapp_chat_rahul_sent", "ytmusic_home", "ytmusic_search",
        "ytmusic_results", "ytmusic_now_playing", "maps_navigating", "settings_main", "settings_connected", "settings_bluetooth_off",
        "settings_bluetooth_on", "bank_home", "login_password", "secure_app",
    )

    @Test
    fun `every fixture loads and renders within the budget`() {
        for (n in names) {
            val l = ScreenFixtures.look(n)
            assertEquals(n, 1280, l.width)
            assertEquals(n, 800, l.height)
            assertEquals(n, l.items.size, l.items.map { it.id }.toSet().size)
            val t = ScreenText.render(l)
            assertTrue(n, t.length <= ScreenText.BUDGET)
            assertFalse(n, t.contains("more items not shown"))
        }
    }

    @Test
    fun `render keeps to the budget on a 400-item look, on-screen actionable items first`() {
        val items = (1..400).map { n ->
            val onScreen = n % 2 == 0
            val top = if (onScreen) (n % 20) * 40 else 900 + n * 40
            ScreenItem(n, if (onScreen) ItemKind.BUTTON else ItemKind.TEXT, "Post number $n from the feed with a longish caption",
                Box(0, top, 1280, top + 36), clickable = onScreen)
        }
        val look = ScreenLook("com.example.feed", "Feed", items, 1280, 800)
        val t = ScreenText.render(look)
        assertTrue(t.length <= ScreenText.BUDGET)
        val shown = Regex("^\\[(\\d+)]", RegexOption.MULTILINE).findAll(t).map { it.groupValues[1].toInt() }.toList()
        assertTrue(shown.size in 20 until 400)
        assertTrue("on-screen items first", shown.all { it % 2 == 0 })
        assertTrue(t.trimEnd().endsWith("(${400 - shown.size} more items not shown)"))
        assertEquals("shown in screen order", shown.sorted(), shown)
        assertFalse(t.contains("[off screen]"))
    }

    @Test
    fun `off-screen items are kept and marked when there is room`() {
        val look = ScreenLook("p", "A", listOf(
            ScreenItem(1, ItemKind.TEXT, "Below", Box(0, 900, 100, 940)),
            ScreenItem(2, ItemKind.BUTTON, "Here", Box(0, 100, 100, 140), clickable = true),
        ), 1280, 800)
        val t = ScreenText.render(look)
        assertTrue(t.contains("[1] text \"Below\" [off screen]"))
        assertTrue(t.contains("[2] button \"Here\" (tap)"))
    }

    @Test
    fun `a hidden item's label and value never appear`() {
        val login = ScreenFixtures.look("login_password")
        val leaky = login.copy(items = login.items.map { if (it.hidden) it.copy(label = "Password hunter2", value = "s3cr3t-pw") else it })
        for (l in listOf(login, leaky)) {
            val t = ScreenText.render(l)
            assertFalse(t.contains("hunter2"))
            assertFalse(t.contains("s3cr3t-pw"))
            assertTrue(t.contains("password field: never read or typed into"))
            assertFalse(ScreenPrompt.user("sign in", l, emptyList(), false).contains("s3cr3t"))
        }
        assertTrue(ScreenText.render(login).contains("\"Email or mobile number\" = \"rahul@example.com\" (tap, type)"))
    }

    @Test
    fun `switch values and selection are shown`() {
        val t = ScreenText.render(ScreenFixtures.look("settings_bluetooth_off"))
        assertTrue(t, t.contains("switch \"Use Bluetooth\" = \"off\" (tap)"))
        assertTrue(ScreenText.render(ScreenFixtures.look("whatsapp_chats")).contains("tab \"Chats\" (tap, selected)"))
    }

    @Test
    fun `secure is said in the header`() {
        assertTrue(ScreenText.render(ScreenFixtures.look("secure_app")).lines().first().contains("no picture allowed"))
        assertTrue(ScreenText.render(ScreenLook("p", "A", emptyList(), 1280, 800)).contains("nothing readable"))
    }

    @Test
    fun `wantsPicture for maps and thin trees, not for text-rich apps or secure ones`() {
        assertTrue(ScreenText.wantsPicture(ScreenFixtures.look("maps_navigating")))
        assertFalse(ScreenText.wantsPicture(ScreenFixtures.look("whatsapp_chat_rahul")))
        assertFalse(ScreenText.wantsPicture(ScreenFixtures.look("settings_main")))
        assertFalse(ScreenText.wantsPicture(ScreenFixtures.look("secure_app")))
        assertTrue(ScreenText.wantsPicture(ScreenFixtures.look("secure_app").copy(secure = false)))
        val maps = ScreenFixtures.look("maps_navigating")
        assertTrue("a big map item in an app not on the list", ScreenText.wantsPicture(maps.copy(pkg = "com.example.othermaps")))
    }

    @Test
    fun `signature changes with what the screen shows`() {
        val off = ScreenFixtures.look("settings_bluetooth_off")
        val typed = ScreenFixtures.look("whatsapp_chat_rahul_typed")
        assertNotEquals(ScreenText.signature(off), ScreenText.signature(ScreenFixtures.look("settings_bluetooth_on")))
        assertNotEquals(ScreenText.signature(typed), ScreenText.signature(ScreenFixtures.look("whatsapp_chat_rahul")))
        assertEquals(ScreenText.signature(off), ScreenText.signature(ScreenFixtures.parseLook(
            javaClass.classLoader!!.getResource("screens/settings_bluetooth_off.json")!!.readText())))
    }

    @Test
    fun `the step prompt carries the task, the notes and the screen`() {
        val u = ScreenPrompt.user("turn on bluetooth", ScreenFixtures.look("settings_main"), listOf(StepNote(1, "tapped Apps: done.")), true)
        assertTrue(u.startsWith("Task: turn on bluetooth\n"))
        assertTrue(u.contains("- step 1: tapped Apps: done."))
        assertTrue(u.contains("\"Connected devices\""))
        assertTrue(u.endsWith("(A picture of the screen is attached.)"))
    }
}
