package dev.kuntal.cockpit.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every theme, day and night, keeps its roles legible on the card colours. The night look dims everything; before the floors in
 * Palette.night(), Midnight's labels fell to 3.8:1, its icons to 2.5:1 and every bar's unlit segments to 1.1:1.
 */
class PaletteContrastTest {
    /** What a picture of the driver's own can come to: every main hue with every second one. */
    private val own = (0 until 360 step 15).flatMap { a -> (0 until 360 step 40).map { b -> "My picture, hues $a and $b" to OwnLook.palette(a.toFloat(), b.toFloat()) } }
    private val looks = (Themes.all.map { it.name to it.palette } + own).flatMap { (n, p) -> listOf("$n day" to p, "$n night" to p.night()) }

    private fun check(look: String, role: String, fg: Color, bg: Color, floor: Float) {
        val c = contrast(fg.compositeOver(bg), bg)
        assertTrue("$look: $role is $c:1, needs $floor:1", c >= floor - .01f)
    }

    @Test fun textRolesMeetWcag() = looks.forEach { (n, p) ->
        for ((sn, s) in listOf("s1" to p.s1, "s2" to p.s2)) {
            check(n, "text on $sn", p.text, s, 7f)
            check(n, "dim on $sn", p.dim, s, 4.5f)
            check(n, "cyan on $sn", p.cyan, s, 4.5f)
            check(n, "warn on $sn", p.warn, s, 4.5f)
            check(n, "sky (icons) on $sn", p.sky, s, 3f)
        }
        check(n, "onAccent on accent", p.onAccent, p.accent, 4.5f)
        check(n, "onWarn on warn", p.onWarn, p.warn, 4.5f)
        check(n, "text on a secondary chip", p.text, p.chip.compositeOver(p.s1), 7f)
        check(n, "dim on a chip over s2", p.dim, p.chip.compositeOver(p.s2), 4.5f)
    }

    @Test fun nightIconsKeepNonTextContrast() = looks.filter { it.first.endsWith("night") }.forEach { (n, p) ->
        check(n, "blue (icons) on s2", p.blue, p.s2, 3f)
        check(n, "sky (icons) on a chip over s2", p.sky, p.chip.compositeOver(p.s2), 3f)
    }

    @Test fun unlitSegmentsShowTheScaleAndNeverReadAsLit() = looks.forEach { (n, p) ->
        val unlit = p.unlit.compositeOver(p.s1)
        check(n, "unlit segment on s1", unlit, p.s1, 1.4f)
        check(n, "lit (cyan) against unlit", p.cyan, unlit, 3f)
    }

    @Test fun nightIsNeverBrighterThanDay() {
        for (day in Themes.all.filter { !it.light }.map { it.palette }) {
            val night = day.night()
            for ((a, b) in listOf(day.text to night.text, day.dim to night.dim, day.cyan to night.cyan, day.sky to night.sky, day.accent to night.accent)) {
                assertTrue(contrast(b, Color.Black) <= contrast(a, Color.Black) + .001f)
            }
        }
    }

    @Test fun aSelectedPillStandsOutFromItsCardDayAndNight() = looks.forEach { (n, p) ->
        check(n, "accent on s1", p.accent, p.s1, 3f)
    }

    @Test fun aLightThemeIsDarkAtNight() {
        for (t in Themes.all.filter { it.light }) {
            val night = t.palette.night()
            assertTrue("${t.name} night background must be dark", night.bg.luminance() < .05f)
            assertTrue("${t.name} night text must be light", night.text.luminance() > .4f)
        }
    }

    @Test fun themeIdsAreUniqueStableAndResolve() {
        val ids = Themes.all.map { it.id }
        assertEquals(ids.size, ids.map { it.lowercase() }.toSet().size)
        assertTrue(ids.containsAll(listOf("Ford", "Midnight")))            // stored by earlier versions: never rename these
        for (t in Themes.all) assertTrue(Themes.byId(t.id) === t && Themes.byId(t.id.uppercase()) === t)
        assertTrue(Themes.byId("no-such-theme") === Themes.all.first())
        assertTrue(Themes.byId(null) === Themes.all.first())
        for (t in Themes.all) assertEquals(5, t.swatches.size)
        // the stored setting reaches the right palette whether ThemeId is an enum or a value class
        assertEquals("Midnight", themeKey("Midnight"))
        assertEquals("Oled", themeKey("ThemeId(id=Oled)"))
        assertTrue(paletteFor(dev.kuntal.cockpit.data.ThemeId.Midnight) === MidnightPalette)
    }

    @Test fun knobsAndTipsStandOutOnEveryLook() = looks.forEach { (n, p) ->
        check(n, "knob on s1", p.knob, p.s1, 3f)
        check(n, "knob on the unlit track", p.knob, p.unlit.compositeOver(p.s1), 3f)
    }

    @Test fun dimKeepingNeverBrightensAndStopsAtFloor() {
        val bg = Color(0f, 0f, 0f)
        val grey = Color(.5f, .5f, .5f)
        assertTrue(contrast(grey.dimKeeping(.1f, bg, 4.5f), bg) >= 4.5f)
        // a colour already under the floor is left as it is, never made brighter than it was
        val dark = Color(.1f, .1f, .1f)
        assertTrue(dark.dimKeeping(.5f, bg, 4.5f) == dark)
    }
}
