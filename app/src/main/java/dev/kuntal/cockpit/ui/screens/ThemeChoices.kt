package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Immutable
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.MidnightPalette
import dev.kuntal.cockpit.ui.theme.Palette

/** One look the driver can pick in Settings > Display: its stored id, the name on the picker, and the palette it draws with. */
@Immutable
data class ThemeChoice(val id: ThemeId, val name: String, val palette: Palette)

/**
 * The looks on offer, and the one place an id becomes a palette: the picker and the app (CockpitApp) both resolve through [resolve],
 * so what the picker marks is always what is drawn, an unknown id included (both fall back to the first theme).
 *
 * Hookup for design's theme list (ui/theme/Theme.kt): replace the body of [all] with a mapping of that list, e.g.
 * `Themes.all.map { ThemeChoice(ThemeId(it.id), it.name, it.palette) }`. Nothing else changes.
 */
object ThemeChoices {
    val all: List<ThemeChoice> = listOf(
        ThemeChoice(ThemeId.Ford, "Ford", FordPalette),
        ThemeChoice(ThemeId.Midnight, "Midnight", MidnightPalette),
    )

    /** The theme for [id], or the first (the default look) when this version does not know it. */
    fun resolve(id: ThemeId): ThemeChoice = all.firstOrNull { it.id == id } ?: all.first()
}
