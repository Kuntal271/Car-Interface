package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.CopyFormat

/** Where bringing a copy in has got to: nothing yet, a copy read and waiting for "Add", being added, or a line to show (done, or why not). */
internal sealed interface CopyState {
    data object Idle : CopyState
    data object Adding : CopyState
    data class Ready(val copy: CopyFormat.Read.Ok, val holds: String) : CopyState
    data class Said(val line: String) : CopyState
}
