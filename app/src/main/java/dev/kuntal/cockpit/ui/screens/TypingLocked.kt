package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.TypingLock
import kotlinx.coroutines.flow.StateFlow

/**
 * True while the car moves faster than [TypingLock.KMH]: the search field is read-only, and on locking the keyboard goes and the
 * focus is cleared. Read again on each new fix and every few seconds (a speed goes stale without a new fix). [read] and [changes] are
 * the shell's speed; the map passes its own, the one its badge shows.
 */
@Composable
internal fun rememberTypingLocked(read: () -> SpeedRead = { SpeedNow.read() }, changes: StateFlow<Long> = SpeedNow.changes): Boolean {
    val fixes by changes.collectAsState()
    val tick by rememberElapsed()
    val locked = remember(fixes, tick) { TypingLock.locked(read()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus: FocusManager = LocalFocusManager.current
    LaunchedEffect(locked) { if (locked) { keyboard?.hide(); focus.clearFocus() } }
    return locked
}
