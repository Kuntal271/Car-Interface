package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.ContactMatch
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.PhoneNumber
import org.junit.Assert.assertEquals
import org.junit.Test

/** A name said is found in the phone book whichever letters either is written in. */
class HindiContactTest {
    private val book = listOf("राहुल शर्मा", "Sunita", "माँ", "दीपक").map { Contact(it, listOf(PhoneNumber("98" + it.hashCode(), NumberType.Mobile))) }
    private fun find(s: String) = ContactMatch.match(s, book).map { it.name }

    @Test fun eitherScriptFindsEither() {
        assertEquals(listOf("राहुल शर्मा"), find("rahul"))
        assertEquals(listOf("राहुल शर्मा"), find("राहुल"))
        assertEquals(listOf("Sunita"), find("सुनीता"))
        assertEquals(listOf("माँ"), find("mom"))
        assertEquals(listOf("दीपक"), find("Deepak"))
    }
}
