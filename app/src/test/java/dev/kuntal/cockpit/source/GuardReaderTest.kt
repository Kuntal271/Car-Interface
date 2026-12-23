package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

/** The guard's finding G-09 (docs/teams/findings/guard.md): a blocked app beside the app in front. */
class GuardReaderTest {
    private class N(override val pkg: String, override val text: String?, override val children: List<UiNode> = emptyList()) : UiNode {
        override val cls = "android.widget.TextView"; override val desc: String? = null; override val hint: String? = null
        override val showingHint = false; override val box = Box(0, 0, 100, 50); override val visible = true; override val clickable = false
        override val editable = false; override val scrollable = false; override val checkable = false; override val checked = false
        override val password = false; override val selected = false; override val parent: UiNode? = null
        override fun alive() = true
        override fun perform(action: NodeAction, text: String?) = true
    }
    private class D : ScreenDriver {
        var shots = 0
        override val connected = true
        override fun windows() = listOf(
            UiWindow(WindowType.APP, N("com.google.android.apps.maps", "18 min"), Box(0, 0, 640, 800)),
            UiWindow(WindowType.APP, N("com.phonepe.app", "Balance 48,210"), Box(640, 0, 1280, 800)),
        )
        override fun gesture(s: Stroke) = true
        override fun back() = true
        override fun home() = true
        override fun launch(pkg: String) = true
        override fun appName(pkg: String) = pkg
        override val screenWidth = 1280
        override val screenHeight = 800
        override fun picture(maxSide: Int): ByteArray { shots++; return byteArrayOf(1) }
    }

    @Test fun `no picture is taken while a blocked app is on screen beside the one in front`() {
        val d = D()
        val r = ScreenReader(d, own = setOf("me"), prefs = { ScreenPrefs(blocked = setOf("com.phonepe.app")) }, now = { 0L }, sleep = { })
        r.picture()
        assertEquals("whole-display pictures taken with PhonePe in the other half", 0, d.shots)
    }

    @Test fun `no tap lands in a blocked app beside the one in front`() {
        val d = D()
        val r = ScreenReader(d, own = setOf("me"), prefs = { ScreenPrefs(blocked = setOf("com.phonepe.app")) }, now = { 0L }, sleep = { })
        val look = r.look()!!
        val fail = r.act(dev.kuntal.cockpit.voice.core.ScreenAct.TapAt(900, 400), look)
        assertEquals("a tap at 900,400 (PhonePe's half)", dev.kuntal.cockpit.voice.core.ActFail.BLOCKED_APP, fail)
    }
}
