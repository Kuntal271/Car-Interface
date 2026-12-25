package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.contrast

/**
 * The map in every theme's own colours (night review M5, M8). The route is the theme's own colourful tone: Dial's orange needle,
 * Starlite's teal, Ford's ice-cyan. It is made dark enough to read on a light map, or bright enough on a dark one, in the same hue.
 * The car and the destination take a theme colour that stands apart from the route. Dark looks use the dark map by day as well,
 * so their bright tones never sit on a pale map.
 */
object MapInks {
    /** Whether the map is drawn dark: always at night, and by day for any look whose background is dark. */
    fun darkMap(p: Palette, night: Boolean): Boolean = night || p.bg.luminance() < LIGHT_BG

    /** The inks for [p] on a light map ([lightMap]) or a dark one. Pure: the same palette gives the same inks. */
    fun of(p: Palette, lightMap: Boolean): MapInk {
        val land = if (lightMap) LIGHT_LAND else DARK_LAND
        val tone = listOf(p.cyan, p.blue, p.sky, p.accent).firstOrNull { saturation(it) >= COLOURFUL }
            ?: listOf(p.cyan, p.blue, p.sky, p.accent).maxBy(::saturation)
        var route = readable(tone, land)
        val casing = if (lightMap) Color.White else p.bg
        val own = listOf(p.cyan, p.accent, p.warn, p.text, p.blue).map { readable(it, land) }.firstOrNull { contrast(it, route) >= APART }
        // no theme colour stands apart from the route (a look of one colour): the car is drawn plain, and the route eased towards the
        // map in its hue until the two part, still readable on the map
        val car = own ?: if (lightMap) Color.Black else Color.White
        var k = 0f
        while (own == null && contrast(car, route) < APART && k < 1f) {
            k += STEP
            route = if (lightMap) lerp(readable(tone, land), Color.White, k / 2) else lerp(route, Color.Black, STEP)
        }
        // the sketch map paints the look's own background as land: its streets must still show on it
        val street = generateSequence(p.s2) { lerp(it, p.text, STEP) }.take(STEPS).firstOrNull { contrast(it, p.bg) >= STREET } ?: p.dim
        return MapInk(route = route, casing = casing, car = car, carEdge = casing, land = p.bg, street = street)
    }

    /** [c] in its own hue, darkened (on a light [land]) or lightened (on a dark one) until it reads at [ROUTE] against it. */
    internal fun readable(c: Color, land: Color): Color {
        val dark = land.luminance() > LIGHT_BG
        var k = 0f
        var out = c
        while (contrast(out, land) < ROUTE && k < 1f) {
            k += STEP
            out = if (dark) Color(c.red * (1 - k), c.green * (1 - k), c.blue * (1 - k)) else lerp(c, Color.White, k)
        }
        return out
    }

    /** HSV saturation, 0 (grey) to 1 (pure colour). */
    internal fun saturation(c: Color): Float {
        val hi = maxOf(c.red, c.green, c.blue)
        val lo = minOf(c.red, c.green, c.blue)
        return if (hi <= 0f) 0f else (hi - lo) / hi
    }

    /** The light map's land (OpenFreeMap Liberty) and the dark map's, as near as the tiles are. */
    internal val LIGHT_LAND = Color(0xFFF8F4F0)
    internal val DARK_LAND = Color(0xFF111111)
    private const val LIGHT_BG = .5f
    private const val COLOURFUL = .45f
    internal const val ROUTE = 4.5f
    internal const val APART = 2f
    internal const val STREET = 1.6f
    private const val STEP = .05f
    private const val STEPS = 20
}
