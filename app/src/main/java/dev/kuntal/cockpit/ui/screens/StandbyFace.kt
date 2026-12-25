package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the canvas round standby has to know: [plain] while the look's full-screen picture is away, so its sides stay away too. */
internal object StandbyFace {
    var plain by mutableStateOf(false)
}
