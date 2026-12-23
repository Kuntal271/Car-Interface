package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Stable
import dev.kuntal.cockpit.data.MusicLibrary
import dev.kuntal.cockpit.data.RecentSearches

/**
 * What the Media screen offers around YouTube Music: bring it up ([onShow], the Video button: its own Song / Video switch plays the
 * video, which no other app can draw), the store page when it is missing ([onGet]), its library when it shares one ([library]), and
 * its own search screen ([onSearch]: it finds and plays the words itself, coming to the front to do it).
 */
@Stable
class MusicApp(
    val installed: Boolean, val library: MusicLibrary?, val onShow: () -> Unit, val onGet: () -> Unit,
    val onSearch: (String) -> Unit = {},
    /** The last searches, kept across restarts when the app gives a store (CockpitApp); in memory otherwise. */
    val recent: RecentSearches = RecentSearches(),
)
