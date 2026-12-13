package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Findings from the QA fuzz run that touched more than one layer: an unset clock, and zero-width characters in transcripts. */
class QaLeftoversTest {
    @Test fun aClockStillIn1970IsNotTrustedForRecords() {
        assertFalse(WallClock.plausible(0L))
        assertFalse(WallClock.plausible(86_400_000L * 30))
        assertTrue(WallClock.plausible(1_765_000_000_000L))        // Dec 2025
    }

    @Test fun zeroWidthCharactersDoNotHideTheWakePhrase() {
        assertTrue(WakePhrase.heard("hey​meg"))
        assertTrue(WakePhrase.heard("﻿hey ‍meg"))
        assertFalse(WakePhrase.heard("mega​phone"))
    }

    @Test fun zeroWidthCharactersAreDroppedNotTurnedIntoSpaces() {
        assertEquals("oil change done", LocalGrammar.normalize("oil‌ change​ done"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), LocalGrammar.parse("oil chan​ge done")?.command)
    }
}
