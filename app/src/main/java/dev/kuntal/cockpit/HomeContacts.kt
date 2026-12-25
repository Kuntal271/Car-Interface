package dev.kuntal.cockpit

import android.content.Context
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.voice.core.Contact

/**
 * Who a "Call ..." shortcut on Home rings. The shortcut holds the contact's id on this unit ([HomeLayout.CALL]), and Android gives the
 * same person a new id when an account is synced again, two entries are joined, or (over Bluetooth) at every connection. So who it was is
 * noted here the first time the id is found, and looked for by that when the id is gone. In a file of its own, never in the settings:
 * those travel in a copy and in what Meg's brain is told, and a contact's name must do neither. Off the main thread only.
 */
object HomeContacts {
    private const val PREFS = "home_contacts"

    /** The contact the shortcut with [id] means; null when gone, when two people could be meant, or without the contacts permission. */
    fun find(ctx: Context, id: Long): Contact? {
        if (!ContactsReader.granted(ctx)) return null
        val book = ContactsReader.read(ctx)
        val noted = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val was = noted.getString("$id", null)?.let(Who::of)
        val sure = book.firstOrNull { it.id == id } ?: book.filter { !was?.key.isNullOrEmpty() && it.key == was?.key }.singleOrNull()
        val name = sure?.name ?: was?.name ?: return null
        val called = called(book, name)
        // Once shared, always: a book read halfway through a sync may hold only one of the two, and that one may be the other person.
        val shared = called.size > 1 || (was != null && was.shared && was.name == name)
        // Found by the name alone, the key noted stays the first one's: it must not become that of somebody who took his place.
        val who = Who(sure?.key ?: was?.key.orEmpty(), shared, name)
        if (who != was) noted.edit().putString("$id", who.line()).apply()
        return sure ?: called.singleOrNull()?.takeIf { !shared }
    }

    /** The names behind the "Call ..." shortcuts among [links], by the id each holds. What was noted of a shortcut since removed goes. */
    fun names(ctx: Context, links: List<String>): Map<Long, String> {
        val ids = links.mapNotNull(HomeLayout::callId)
        val noted = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = noted.all.keys - ids.map { "$it" }.toSet()
        if (old.isNotEmpty()) noted.edit().apply { old.forEach(::remove) }.apply()
        return ids.mapNotNull { id -> find(ctx, id)?.let { id to it.name } }.toMap()
    }

    /** The people of exactly this [name]. One person saved twice with the same numbers is one: either entry rings the same phone. */
    private fun called(book: List<Contact>, name: String): List<Contact> =
        book.filter { it.name == name }.distinctBy { c -> c.numbers.map { it.number.filter(Char::isDigit) }.toSet() }

    /** Who a shortcut's id was. [shared]: somebody else had the same name too, so the name alone does not say who is meant. */
    private data class Who(val key: String, val shared: Boolean, val name: String) {
        fun line() = "$key\t$shared\t$name"

        companion object {
            fun of(line: String): Who? = line.split('\t', limit = 3).takeIf { it.size > 2 }?.let { (key, shared, name) -> Who(key, shared.toBoolean(), name) }
        }
    }
}
