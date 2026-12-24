package dev.kuntal.cockpit.daily

import android.content.Context
import android.media.AudioManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.theme.night
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import kotlin.math.abs

/**
 * Everyday journeys 5, 6 and 8 (docs/teams/home-daily.md): the quick panel opened from the status bar, as the owner opens it, in the
 * real MainActivity. What the driver sees (numbers, colours, the screen) is checked against what happened (the window brightness, the
 * music stream, the palette, the stored settings).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyQuickPanelTest : DailyBase() {
    private val audio get() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // ------------------------------------------------------------------ 5: brightness and volume

    @Test fun brightnessAndVolumeMoveTheSlidersAndTheStatusBarFollows() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        val d = drive("Home")
        assertEquals("the status bar shows the unit's volume", "3", d.statusVolume())
        d.openQuick()
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        // brightness: a tap a quarter along the slider
        d.tapAt(sliderX(.25f), BRIGHT_Y)
        val shownBright = panelNumber(d, BRIGHT_Y).toInt()
        val window = d.m.activity.window.attributes.screenBrightness
        assertTrue("brightness shows about 25 %, saw $shownBright", shownBright in 20..30)
        assertEquals("the window's brightness is what the panel says", shownBright / 100f, window, 0.011f)

        // volume: a tap at 80 % of the slider
        d.tapAt(sliderX(.8f), VOLUME_Y)
        val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        assertEquals("the music stream is at 80 % of $max", Math.round(.8f * max), level)
        assertEquals("the panel shows the stream's level", level.toString(), panelNumber(d, VOLUME_Y))
        assertEquals("the status bar volume follows", level.toString(), d.statusVolume())

        // a drag down to the start: the slider follows the finger
        d.m.drag(d.m.px(sliderX(.8f), VOLUME_Y), d.m.px(sliderX(0f) - 20, VOLUME_Y), steps = 8, stepMs = 30)
        d.settle()
        assertEquals("dragged to the start: the stream is silent", 0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals("0", panelNumber(d, VOLUME_Y))
        assertEquals("the status bar volume follows the drag", "0", d.statusVolume())
        assertTrue("the panel is still open after using its sliders", d.quickOpen())

        // the steering wheel's volume keys, while the panel is open: the system says so with its broadcast
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 7, 0)
        app.sendBroadcast(android.content.Intent("android.media.VOLUME_CHANGED_ACTION")); d.settle()
        assertEquals("the panel follows a volume set elsewhere", "7", panelNumber(d, VOLUME_Y))
        assertEquals("so does the status bar", "7", d.statusVolume())
    }

    @Test fun brightnessAndVolumeAtNightInMidnightAndAfterAnotherAppChangedTheVolume() {
        settings { it.copy(theme = ThemeId.Midnight, nightLook = NightLook.Always) }
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        val d = drive("Media")
        d.m.stopStart()                                          // YouTube Music in front for a while...
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 9, 0)   // ...where the volume was turned up with its own buttons
        d.m.stopStart()
        d.settle()
        assertEquals("back in the launcher, the status bar shows the volume the other app set", "9", d.statusVolume())
        d.openQuick()
        assertEquals("the panel agrees", "9", panelNumber(d, VOLUME_Y))
        d.tapAt(sliderX(.2f), VOLUME_Y)
        val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        assertEquals(Math.round(.2f * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), level)
        assertEquals(level.toString(), d.statusVolume())
        d.tapAt(sliderX(1f), BRIGHT_Y)
        assertEquals("100", panelNumber(d, BRIGHT_Y))
        assertEquals(1f, d.m.activity.window.attributes.screenBrightness, 0.001f)
    }

    @Test fun muteInThePanelSilencesTheStreamAndTheStatusBarDoesNotStillShowTheOldVolume() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 7, 0)
        val d = drive("Home")
        assertEquals("7", d.statusVolume())
        d.openQuick()
        d.tap("Mute")
        val silent = audio.isStreamMute(AudioManager.STREAM_MUSIC) || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        assertTrue("Mute silenced the music stream", silent)
        assertTrue("the Mute tile is on", d.selectedOrOn("Mute"))
        closeQuick(d)
        val bar = d.seen().filter { it.y1 <= MonkeyHarness.STATUS_H && it.x0 > 1000f }.map { it.text }
        assertFalse("muted, the status bar must not still read volume 7: $bar", "7" in bar)
        assertTrue("it says the music is muted: $bar", "Muted" in bar)
        d.openQuick()
        d.tap("Mute")
        assertFalse("unmuted", audio.isStreamMute(AudioManager.STREAM_MUSIC))
        assertEquals("the volume before the mute comes back", 7, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        closeQuick(d)
        assertEquals("7", d.statusVolume())
    }

    // ------------------------------------------------------------------ 6: Night

    @Test fun nightOverNeverFlipsTheStoredLookThroughThePaletteAndASecondTapUndoesIt() {
        for (theme in listOf(ThemeId.Ford, ThemeId.Midnight, ThemeId("Daylight"))) {
            settings { it.copy(theme = theme, nightLook = NightLook.Never) }
            val d = drive("Home")
            val day = ThemeChoices.resolve(theme).palette
            assertCard(d, day.s1, day.bg, "$theme, day before the tap")
            d.openQuick()
            d.tap("Night")
            assertEquals("$theme: Night over Never stores Always (Settings agrees)", NightLook.Always, stored.nightLook)
            closeQuick(d)
            val night = day.night()
            assertCard(d, night.s1, night.bg, "$theme, night after the tap (the night palette, no scrim)")
            d.m.processDeath()
            assertCard(d, night.s1, night.bg, "$theme, still night after a restart")
            d.openQuick()
            d.tap("Night")
            assertEquals("$theme: a second tap stores Never again", NightLook.Never, stored.nightLook)
            closeQuick(d)
            assertCard(d, day.s1, day.bg, "$theme, day again after the second tap")
            d.m.finish()
        }
    }

    @Test fun nightOverAlwaysShowsInSettingsAsNever() {
        settings { it.copy(nightLook = NightLook.Always) }
        val d = drive("Settings")
        assertTrue("Settings > Display marks Always", d.selected("Always"))
        d.openQuick()
        d.tap("Night")
        closeQuick(d)
        assertEquals(NightLook.Never, stored.nightLook)
        assertTrue("Settings, open under the panel, now marks Never", d.selected("Never"))
        assertFalse(d.selected("Always"))
        val day = ThemeChoices.resolve(stored.theme).palette
        assertCard(d, day.s1, day.bg, "day colours on Settings", SETTINGS_CARD_X, SETTINGS_CARD_Y)
    }

    @Test fun nightOverSunsetFlipsTheColoursForNowLeavesTheSettingAndSaysUntilWhen() {
        val d = drive("Home")
        val day = ThemeChoices.resolve(stored.theme).palette
        // a card differs little by night, the text a lot
        val nightNow = d.nightNow(day.text, day.night().text)
        d.openQuick()
        d.tap("Night")
        val words = if (nightNow) "Day colours until sunrise" else "Night colours until sunset"
        assertTrue("the notice says what happened and until when (\"$words\"): ${d.texts()}", d.waitFor { d.has(words) })
        assertEquals("the automatic look stays in Settings", NightLook.Sunset, stored.nightLook)
        closeQuick(d)
        val flipped = if (nightNow) day else day.night()
        assertCard(d, flipped.s1, flipped.bg, "flipped colours")
        d.openQuick()
        d.tap("Night")
        val back = if (nightNow) "Night colours: back to automatic" else "Day colours: back to automatic"
        assertTrue("the second tap says it went back: ${d.texts()}", d.waitFor { d.has(back) })
        closeQuick(d)
        val auto = if (nightNow) day.night() else day
        assertCard(d, auto.s1, auto.bg, "automatic colours again")
        assertEquals(NightLook.Sunset, stored.nightLook)
    }

    // ------------------------------------------------------------------ 8: Edit Home

    @Test fun editHomeFromHomeOpensSettingsHome() {
        val d = drive("Home")
        d.openQuick()
        d.tap("Edit Home")
        assertFalse("the panel closed", d.quickOpen())
        assertEquals("Settings > Home", d.screen())
    }

    @Test fun editHomeFromSettingsDisplayOpensSettingsHome() {
        val d = drive("Settings")
        check(d.has("Night colours")) { "Settings did not open on Display: ${d.texts()}" }
        d.openQuick()
        d.tap("Edit Home")
        assertFalse("the panel closed", d.quickOpen())
        assertEquals("Settings > Home", d.screen())
        d.m.stopStart()
        assertEquals("still Settings > Home after another app", "Settings > Home", d.screen())
    }

    @Test fun editHomeFromSettingsHomeItselfStaysThereAndFromDriveToo() {
        val d = drive("Drive")
        d.openQuick(); d.tap("Edit Home")
        assertEquals("Settings > Home", d.screen())
        d.openQuick(); d.tap("Edit Home")
        assertFalse(d.quickOpen())
        assertEquals("Settings > Home", d.screen())
    }

    // ------------------------------------------------------------------ helpers

    /** A quick tile is on when it is drawn in the accent colour (the label then sits on it): checked by the tile's fill. */
    private fun HomeDriver.selectedOrOn(label: String): Boolean {
        val t = find(label) ?: error("no $label tile")
        val day = ThemeChoices.resolve(stored.theme).palette
        val fill = pixel(t.cx.toInt(), (t.y0 - TILE_ABOVE_LABEL).toInt())
        return close(fill, day.text.toArgb()) || close(fill, day.night().text.toArgb())
    }

    private fun sliderX(f: Float) = SLIDER_X + KNOB + (SLIDER_W - 2 * KNOB) * f

    /** The big number on a slider's row (brightness % or volume level). */
    private fun panelNumber(d: HomeDriver, sliderY: Float): String = d.seen()
        .filter { it.text.all(Char::isDigit) && it.text.isNotEmpty() && it.x0 in 380f..520f && it.y1 in sliderY - 60f..sliderY - 5f }
        .map { it.text }.singleOrNull() ?: error("no number over the slider at y $sliderY: ${d.seen().filter { it.y0 in sliderY - 80..sliderY }}")

    private fun closeQuick(d: HomeDriver) {
        d.tapAt(CLOSE_X, CLOSE_Y)                    // the dimmed screen below the card: closes the panel
        check(!d.quickOpen()) { "the quick panel did not close" }
    }

    /** Whether the clock (large text, top left) is drawn in the night's text colour rather than the day's: by its brightest pixel. */
    private fun HomeDriver.nightNow(day: Color, night: Color): Boolean {
        val v = m.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        val lit = (CLOCK_X0..CLOCK_X1).maxOf { x -> (CLOCK_Y0..CLOCK_Y1).maxOf { y -> b.getPixel(x, y) shr 8 and 0xFF } }
        b.recycle()
        fun g(c: Color) = c.toArgb() shr 8 and 0xFF
        return abs(lit - g(night)) < abs(lit - g(day))
    }

    private fun assertCard(d: HomeDriver, s1: Color, bg: Color, what: String, x: Int = CARD_X, y: Int = CARD_Y) =
        assertTrue("$what: card ${Integer.toHexString(d.pixel(x, y))}, expected ${Integer.toHexString(expected(s1, bg))}", d.cardIs(s1, bg, x, y))

    private fun HomeDriver.cardIs(s1: Color, bg: Color, x: Int = CARD_X, y: Int = CARD_Y): Boolean = close(pixel(x, y), expected(s1, bg))

    /** A card's fill: s1 over the background (Primitives.card). */
    private fun expected(s1: Color, bg: Color) = s1.compositeOver(bg).toArgb()

    private fun close(a: Int, b: Int) = (0..2).all { k -> abs((a shr (8 * k) and 0xFF) - (b shr (8 * k) and 0xFF)) <= TOLERANCE }

    private companion object {
        const val SLIDER_X = 60f
        const val SLIDER_W = 458f
        const val KNOB = 24f
        const val BRIGHT_Y = 159f
        const val VOLUME_Y = 265f
        const val CLOSE_X = 400f
        const val CLOSE_Y = 600f
        const val CLOCK_X0 = 28; const val CLOCK_X1 = 108; const val CLOCK_Y0 = 12; const val CLOCK_Y1 = 44
        const val CARD_X = 600                  // the music card on Home, clear of its words and button: card fill only
        const val CARD_Y = 420
        const val SETTINGS_CARD_X = 400         // Settings' detail card, left margin
        const val SETTINGS_CARD_Y = 700
        const val TILE_ABOVE_LABEL = 55f
        const val TOLERANCE = 3
    }
}
