package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.ui.theme.MapLand
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.ui.theme.contrast
import dev.kuntal.cockpit.ui.theme.night
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review M5, M8: the map in every theme's own colours, day and night, readable on the map it is drawn on. */
class MapInksTest {
    private val looks = Themes.all.flatMap { t -> listOf(Triple("${t.name} day", t.palette, false), Triple("${t.name} night", t.palette.night(), true)) }

    @Test fun everyLookDayAndNightReadsOnItsMap() = looks.forEach { (name, p, night) ->
        val light = !MapInks.darkMap(p, night)
        val ink = MapInks.of(p, light)
        val land = if (light) MapLand.LIGHT else MapLand.DARK
        assertTrue("$name: route on the map ${contrast(ink.route, land)}:1", contrast(ink.route, land) >= MapInks.ROUTE - .01f)
        assertTrue("$name: route is a colour, not a grey (${MapInks.saturation(ink.route)})", MapInks.saturation(ink.route) >= .35f)
        assertTrue("$name: the car and the destination stand apart from the route", contrast(ink.car, ink.route) >= MapInks.APART - .01f)
        assertTrue("$name: sketch streets on land", contrast(ink.street, ink.land) >= MapInks.STREET - .01f)
    }

    @Test fun darkLooksKeepTheDarkMapByDayAndLightLooksTheLightOne() {
        assertTrue(MapInks.darkMap(Themes.Dial.palette, night = false))
        assertTrue(MapInks.darkMap(Themes.Starlite.palette, night = false))
        assertFalse(MapInks.darkMap(Themes.Konkan.palette, night = false))
        assertTrue(MapInks.darkMap(Themes.Konkan.palette, night = true))
    }

    @Test fun eachThemeDrawsItsOwnColour() {
        val dial = MapInks.of(Themes.Dial.palette, lightMap = false).route
        assertTrue("Dial's orange needle, not its grey: $dial", dial.red > dial.green && dial.green > dial.blue && MapInks.saturation(dial) > .5f)
        val star = MapInks.of(Themes.Starlite.palette, lightMap = false).route
        assertTrue("Starlite's teal: $star", star.green > star.red && star.blue > star.red)
        assertEquals("pure: the same look gives the same inks", MapInks.of(Themes.Ford.palette, true), MapInks.of(Themes.Ford.palette, true))
    }
}
