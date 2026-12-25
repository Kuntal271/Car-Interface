package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Immutable
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.Themes

/** One look the driver can pick in Settings > Display: its stored id, the name on the picker, a line about it, and the palette it draws with. */
@Immutable
data class ThemeChoice(val id: ThemeId, val name: String, val about: String, val palette: Palette)

/**
 * The looks on offer (design's list in ui/theme/Theme.kt), and the one place an id becomes a palette: the picker and the app
 * (CockpitApp) both resolve through [resolve], so what the picker marks is always what is drawn, an unknown id included (both fall
 * back to the first theme).
 */
object ThemeChoices {
    val all: List<ThemeChoice> = Themes.all.map { ThemeChoice(ThemeId(it.id), it.name, it.description, it.palette) }

    /**
     * The look to draw at a moment (day or [night], on [day]): the driver's theme, the one for after sunset, or the day's new one
     * ([ThemeSchedule]). Cockpit's screen and Meg's window over other apps both ask here, so they always match.
     */
    fun now(s: dev.kuntal.cockpit.data.Settings, night: Boolean, day: java.time.LocalDate): ThemeChoice =
        resolve(dev.kuntal.cockpit.data.ThemeSchedule.at(s, night, day, all.map { it.id }, OwnLook.ID))

    /** Whether it is dark now for [s], asked from outside the screen (no headlight signal there): the sun decides an automatic look. */
    fun dark(s: dev.kuntal.cockpit.data.Settings, at: java.time.ZonedDateTime): Boolean = dev.kuntal.cockpit.data.DayNight.night(
        s.nightLook, null, at, dev.kuntal.cockpit.data.Place.of(dev.kuntal.cockpit.data.NightPlace.known, at.zone, at),
    )

    /** The theme for [id], or the first (the default look) when this version does not know it. */
    fun resolve(id: ThemeId): ThemeChoice {
        val t = all.firstOrNull { it.id == id } ?: all.first()
        return if (t.id.id == OwnLook.ID) t.copy(palette = OwnLook.colours.value) else t       // its colours follow the picture
    }
}
