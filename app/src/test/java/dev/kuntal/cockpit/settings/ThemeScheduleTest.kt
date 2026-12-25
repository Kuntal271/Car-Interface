package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.data.ThemeSchedule
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.shell.ScreenRunWindow
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.night
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.Duration

/**
 * Night round S13 and S26, the owner's favourites: a look for after sunset, and a new look each day from the ticked ones. One rule
 * ([ThemeSchedule]) for Cockpit's screen and Meg's window over other apps; the Themes page sets both and says what it did.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ThemeScheduleTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null
    private val known = ThemeChoices.all.map { it.id }
    private val day = LocalDate.of(2026, 12, 24)
    private val a get() = known[1]
    private val b get() = known[2]

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
    }

    @After fun end() { m?.finish() }

    @Test fun offByDefaultOneLookAsBefore() {
        val s = Settings(theme = a)
        for (night in listOf(false, true)) for (d in 0L..3L) assertEquals(a, ThemeSchedule.at(s, night, day.plusDays(d), known, OwnLook.ID))
    }

    @Test fun afterSunsetTheNightLookAndTheSameByDay() {
        val s = Settings(theme = a, themePlan = ThemePlan(night = b))
        assertEquals(a, ThemeSchedule.at(s, night = false, day, known, OwnLook.ID))
        assertEquals(b, ThemeSchedule.at(s, night = true, day, known, OwnLook.ID))
        val gone = s.copy(themePlan = ThemePlan(night = ThemeId("RemovedSince")))
        assertEquals("a night look this version does not know: the day's", a, ThemeSchedule.at(gone, true, day, known, OwnLook.ID))
    }

    @Test fun aNewLookEachDayTheSameAllDayFromTheTickedOnes() {
        val ticked = known.take(4).map { it.id }.toSet()
        val s = Settings(theme = a, themePlan = ThemePlan(daily = true, days = ticked))
        val week = (0L..7L).map { ThemeSchedule.at(s, false, day.plusDays(it), known, OwnLook.ID) }
        assertTrue("only ticked looks: $week", week.all { it.id in ticked })
        week.zipWithNext().forEach { (x, y) -> assertNotEquals("a new one each day: $week", x, y) }
        assertEquals("the same day, the same look", week[0], ThemeSchedule.at(s, false, day, known, OwnLook.ID))
        val all = s.copy(themePlan = ThemePlan(daily = true))
        val month = (0L..40L).map { ThemeSchedule.at(all, false, day.plusDays(it), known, OwnLook.ID) }
        assertFalse("nothing ticked: every look but the driver's own picture", ThemeId(OwnLook.ID) in month)
        assertEquals((known - ThemeId(OwnLook.ID)).toSet(), month.toSet())
        val both = s.copy(themePlan = ThemePlan(night = b, daily = true, days = ticked))
        assertEquals("after sunset the night look wins over the day's", b, ThemeSchedule.at(both, true, day, known, OwnLook.ID))
    }

    @Test fun keptAcrossARestartAndDamagedValuesAreHarmless() {
        val s = Settings(theme = a, themePlan = ThemePlan(night = b, daily = true, days = setOf(a.id, b.id)))
        assertEquals(s.themePlan, Settings.fromMap(s.toMap()).themePlan)
        assertEquals(ThemePlan(), Settings.fromMap(Settings().toMap() - "themeNight" - "themeDaily" - "themeDays").themePlan)
        val bad = Settings.fromMap(s.toMap() + mapOf("themeNight" to "  ", "themeDaily" to "yes", "themeDays" to ",,<bad>,"))
        assertEquals(null, bad.themePlan.night)
        assertFalse(bad.themePlan.daily)
    }

    @Test fun megsWindowOverOtherAppsWearsTheSameLook() {
        val s = Settings(theme = a, nightLook = NightLook.Always, themePlan = ThemePlan(night = b))
        val now = ZonedDateTime.of(2026, 12, 24, 22, 0, 0, 0, ZoneId.of("Asia/Kolkata"))
        fun look(p: dev.kuntal.cockpit.ui.theme.Palette) = listOf(p.bg, p.s1, p.text, p.accent, p.cyan)
        assertEquals(look(ThemeChoices.resolve(b).palette.night()), look(ScreenRunWindow.paletteOf(s, now)))
        val daily = s.copy(nightLook = NightLook.Never, themePlan = ThemePlan(daily = true))
        assertEquals(look(ThemeChoices.now(daily, false, now.toLocalDate()).palette), look(ScreenRunWindow.paletteOf(daily, now)))
    }

    private fun open(s: Settings) {
        SettingsStore.get(app).update { s.copy(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
        ComposeMain.unstick(); FreshViewModels.reset()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "Themes", "noboot" to true)); it.idle(MonkeyHarness.SETTLE_MS) }
    }

    private val text get() = screenText(m!!.activity.window.decorView).joinToString(" | ")

    private fun tap(label: String) {
        val node = textNodes(m!!.activity.window.decorView).firstOrNull { it.first == label } ?: error("no \"$label\": $text")
        val c = node.second.boundsInRoot.center
        m!!.tapPx(c.x, c.y); m!!.idle(MonkeyHarness.SETTLE_MS)
    }

    @Test fun thePageSetsTheNightLookAndEachDayAndPickingByHandTurnsEachDayOff() {
        open(Settings(theme = a))
        val nameB = ThemeChoices.resolve(b).name
        tap("After sunset")
        assertTrue(text, "After sunset: the same look" in text)
        tap(nameB)
        assertEquals(b, SettingsStore.get(app).flow.value.themePlan.night)
        assertTrue(text, "After sunset: $nameB" in text)
        m!!.shot(File("build/setup-shots/themes-night.png"))
        tap(nameB)
        assertEquals("tapped again: the same look", null, SettingsStore.get(app).flow.value.themePlan.night)
        tap("Each day")
        tap("Turn on")
        assertTrue(SettingsStore.get(app).flow.value.themePlan.daily)
        assertTrue(text, "On. Today:" in text)
        m!!.shot(File("build/setup-shots/themes-daily.png"))
        tap("By day")
        tap(nameB)
        val after = SettingsStore.get(app).flow.value
        assertEquals(b, after.theme)
        assertFalse("picking by hand turns each day off", after.themePlan.daily)
        assertTrue("and says so: $text", "is now off" in text)
        m!!.shot(File("build/setup-shots/themes-day.png"))
    }
}
