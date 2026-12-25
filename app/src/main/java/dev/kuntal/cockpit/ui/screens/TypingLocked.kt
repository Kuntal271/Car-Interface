package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.focusProperties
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
    val fixes = changes.collectAsState()
    val tick = rememberElapsed()
    val speed by rememberUpdatedState(read)
    // Derived: a screen runs again when the lock changes, not at every look at the clock
    val locked by remember(fixes, tick) { derivedStateOf { fixes.value; tick.value; TypingLock.locked(speed()) } }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus: FocusManager = LocalFocusManager.current
    LaunchedEffect(locked) { if (locked) { keyboard?.hide(); focus.clearFocus() } }
    return locked
}

/**
 * For a search field that is read-only while [locked]: it takes no focus either. A read-only field still takes it on a tap, and one
 * that has it raises the keyboard by itself the moment the lock lifts. Goes before any focusRequester.
 */
internal fun Modifier.noFocusWhile(locked: Boolean): Modifier = focusProperties { canFocus = !locked }
