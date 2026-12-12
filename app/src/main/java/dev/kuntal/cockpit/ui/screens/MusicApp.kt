package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Stable
import dev.kuntal.cockpit.data.MusicLibrary

/**
 * What the Media screen offers around YouTube Music: bring it up ([onShow], the Video button: its own Song / Video switch plays the
 * video, which no other app can draw), the store page when it is missing ([onGet]), and its library when it shares one ([library]).
 */
@Stable
class MusicApp(val installed: Boolean, val library: MusicLibrary?, val onShow: () -> Unit, val onGet: () -> Unit)
