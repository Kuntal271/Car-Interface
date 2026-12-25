package dev.kuntal.cockpit.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MockAudioSettings
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.settings.cut
import dev.kuntal.cockpit.settings.textNodes
import dev.kuntal.cockpit.testing.Hosted
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.Themes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Small things on the settings pages, the keypad, Sound and the postcard that did not do what they said (production audit, shell). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellScreensTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var h: Hosted? = null

    @After fun end() { h?.finish(); OwnPictures.clear(app, PictureSlot.Screen); OwnLook.from(null) }

    private fun orange() = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(255, 120, 0)) }

    // ---- the keypad --------------------------------------------------------------------------------------------------------------

    private val called = mutableListOf<String>()
    private val acts = object : PhoneActs {
        override fun call(number: String) { called += number }
        override fun end() = Unit
        override fun answer() = Unit
        override fun phoneApp() = Unit
        override fun allowContacts() = Unit
        override fun allowFront() = Unit
    }

    private fun phone() = Hosted { DesignCanvas { PhonePage(PhoneView(null, false, null, false), acts) } }.also { h = it }

    @Test fun holdingZeroStartsAnInternationalNumber() {
        val p = phone()
        p.hold("0")
        for (d in "442071") p.tap(d.toString())
        assertTrue("a plus alone, then the digits: ${p.texts()}", "+442071" in p.texts())
        p.tap("Call")
        assertEquals(listOf("+442071"), called)
    }

    @Test fun aTapOnZeroIsAZeroAndAPlusIsOnlyEverFirst() {
        val p = phone()
        p.tap("0"); p.tap("9"); p.hold("0")
        assertTrue("${p.texts()}", "090" in p.texts())
    }

    // ---- themes ------------------------------------------------------------------------------------------------------------------

    @Test fun withEachDayOnATapOnMyPicturePicksItAndTheNextTapChoosesAnother() {
        OwnPictures.put(app, PictureSlot.Screen, orange())
        var s by mutableStateOf(Settings(theme = ThemeId(OwnLook.ID)).let { it.copy(themePlan = it.themePlan.copy(daily = true)) })
        val t = Hosted { DesignCanvas { ThemesPage(s) { change -> s = change(s) } } }.also { h = it }
        t.tap("My picture")
        assertFalse("each day is off, as the page says", s.themePlan.daily)
        assertEquals(ThemeId(OwnLook.ID), s.theme)
        assertNull("no file picker yet", shadowOf(t.activity).nextStartedActivity)
        t.tap("My picture")
        assertEquals("another picture", Intent.ACTION_GET_CONTENT, shadowOf(t.activity).nextStartedActivity?.action)
    }

    @Test fun aPostcardFromMyPictureHasThePicturesColours() {
        val first = Themes.all.first { it.id == OwnLook.ID }.palette         // the list was made before the picture was read
        OwnLook.from(orange())
        fun trip(look: String) = TripRecord(1, 0, 60_000, 1.0, 30.0, 60.0, null, null, emptyList(), emptyList(), look = look)
        var own: Palette? = null
        var unknown: Palette? = null
        h = Hosted { DesignCanvas { assertFalse(LocalPalette.current.after); own = drivenIn(trip(OwnLook.ID)); unknown = drivenIn(trip("Gone")) } }
        assertEquals(OwnLook.colours.value, own)
        assertNotEquals("not the default blue", first, own)
        assertNull("a look this version does not have: the colours in use", unknown)
    }

    // ---- sound -------------------------------------------------------------------------------------------------------------------

    @Test fun louderWithSpeedSaysAllOfWhatItDoes() {
        val engine = EngineSoundUi(EngineStyle.entries.first(), 0, {}, {})
        for (audio in listOf(null, MockAudioSettings())) for (v in SpeedVolume.entries) {
            val s = Hosted { DesignCanvas { SoundScreen(audio, SystemVolume(null, frozen = true), engine, LouderUi(v, {})) {} } }.also { h = it }
            val note = textNodes(s.activity.window.decorView).single { it.first.startsWith("Off: the music") || it.first.startsWith("On") }
            assertFalse("cut (${if (audio == null) "unit" else "demo"}): ${note.first}", cut(note.second))
            s.finish(); h = null
        }
    }

    // ---- connections -------------------------------------------------------------------------------------------------------------

    @Test fun anAddressTypedBackJustBeforeLeavingIsKept() {
        var s by mutableStateOf(Settings(source = SourceKind.ObdTcp, tcpHost = "10.0.0.1"))
        var onPage by mutableStateOf(true)
        val c = Hosted { DesignCanvas { if (onPage) SettingsScreen(s, Link.Off, { change -> s = change(s) }, SettingsPage.Connections) } }.also { h = it }
        c.tapUnder("Adapter address", 45)
        c.retype("10.0.0.2")
        assertTrue("stored when typing pauses: ${s.tcpHost}", c.waitReal(5_000) { s.tcpHost == "10.0.0.2" })
        c.retype("10.0.0.1")
        onPage = false; c.idle()
        assertEquals("the box last said the first one again", "10.0.0.1", s.tcpHost)
    }

    private fun Hosted.retype(text: String) {
        fun find(v: android.view.View): android.view.View? = v.takeIf { it.javaClass.name.endsWith("AndroidComposeView") }
            ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val ic = checkNotNull(find(activity.window.decorView)!!.onCreateInputConnection(android.view.inputmethod.EditorInfo())) { "no field has the focus" }
        ic.deleteSurroundingText(MANY, MANY); ic.commitText(text, 1); idle(50)
    }

    private companion object { const val MANY = 1_000 }
}
