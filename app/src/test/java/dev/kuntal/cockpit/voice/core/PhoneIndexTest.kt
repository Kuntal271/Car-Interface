package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneIndexTest {
    private fun c(name: String, vararg n: String, star: Boolean = false) =
        Contact(name, n.map { PhoneNumber(it, NumberType.Mobile) }, name.hashCode().toLong(), star)
    private val book = PhoneIndex(listOf(
        c("Aarav Mehta", "+91 98765 43210"), c("Mom", "+91 98450 11111", star = true), c("Priya Rao", "99000 33333"),
        c("राहुल", "98111 72000"), c("Sneha Priya", "98222 30003"),
    ))
    private fun find(k: String) = book.find(k).map { it.name }

    @Test fun `favourites come first, the rest in the phone book's order`() =
        assertEquals(listOf("Mom", "Aarav Mehta", "Priya Rao", "राहुल", "Sneha Priya"), find(""))

    @Test fun `the keys spell a name, first names before last names before numbers`() {
        assertEquals(listOf("Priya Rao", "Sneha Priya"), find("7749"))         // p r i y
        assertEquals(listOf("Mom"), find("666"))
        assertEquals("a Hindi name by how it sounds", "राहुल", find("724").first())
    }

    @Test fun `the keys find a number too, and nothing is nothing`() {
        assertEquals(listOf("Priya Rao"), find("99000"))
        assertEquals(emptyList<String>(), find("11223344"))
        assertEquals(emptyList<String>(), find("*#"))
    }

    @Test fun `who a number is, with or without the country code`() {
        assertEquals("Aarav Mehta", book.nameOf("09876543210"))
        assertNull(book.nameOf("112"))
        assertNull(book.nameOf("9000000000"))
    }

    @Test fun `every number of a contact has its row, the mobile first`() {
        val both = Contact("Shop", listOf(PhoneNumber("1", NumberType.Work), PhoneNumber("2", NumberType.Mobile)), 1)
        assertEquals(listOf("2", "1"), PhoneIndex(listOf(both)).rows.map { it.number })
    }
}
