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
        val was = noted.getString("$id", null)
        val now = book.firstOrNull { it.id == id } ?: was?.split('\t', limit = 2)?.let { samePerson(book, it.first(), it.last()) } ?: return null
        val who = "${now.key.orEmpty()}\t${now.name}"
        if (who != was) noted.edit().putString("$id", who).apply()
        return now
    }

    /** The names behind the "Call ..." shortcuts among [links], by the id each holds. What was noted of a shortcut since removed goes. */
    fun names(ctx: Context, links: List<String>): Map<Long, String> {
        val ids = links.mapNotNull(HomeLayout::callId)
        val noted = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = noted.all.keys - ids.map { "$it" }.toSet()
        if (old.isNotEmpty()) noted.edit().apply { old.forEach(::remove) }.apply()
        return ids.mapNotNull { id -> find(ctx, id)?.let { id to it.name } }.toMap()
    }

    /** By Android's lasting key first, else the one contact of exactly that name: never a guess between two people. */
    private fun samePerson(book: List<Contact>, key: String, name: String): Contact? =
        book.filter { key.isNotEmpty() && it.key == key }.singleOrNull() ?: book.filter { it.name == name }.singleOrNull()
}
