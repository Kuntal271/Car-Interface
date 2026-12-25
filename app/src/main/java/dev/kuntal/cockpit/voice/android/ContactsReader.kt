package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.PhoneNumber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The phone book the head unit holds: contacts synced from the paired phone over Bluetooth (PBAP) land in ContactsContract on most
 * units. Read only when the driver asks for a call, never cached to disk, and never on the main thread (MegController plans off it): a
 * phone book of thousands made the UI freeze. Grouped by contact id, so two people saved under the same name stay two contacts.
 *
 * Kept in memory between calls (re-reading thousands of rows on every "call X" cost seconds on the unit's SoC) until the provider
 * reports a change: a PBAP re-sync or an edit clears it, and the next call reads again.
 */
object ContactsReader {
    private val lock = Any()
    // Guarded by [lock]. [version] bumps on every change: a read that a change overtook is returned but not kept.
    private var cached: List<Contact>? = null
    private val version = MutableStateFlow(0)
    private var watching = false

    /** Moves on when the phone book changes (many times in a Bluetooth sync), for a screen that shows a contact's name. */
    val changes: StateFlow<Int> = version

    fun granted(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Off the main thread only. */
    fun read(ctx: Context): List<Contact> {
        if (!granted(ctx)) return emptyList()
        val v = synchronized(lock) { cached?.let { return it }; watch(ctx); version.value }
        val book = load(ctx)
        // A read that failed or broke off is used this once, not kept: "no such contact" would stand until the contacts next change.
        if (book.whole) synchronized(lock) { if (version.value == v) cached = book.contacts }
        return book.contacts
    }

    /**
     * Drops what is kept and watched. Tests: each one runs with a fresh application (its own ContentResolver), and a phone book kept
     * from the test before would answer for a different book.
     */
    internal fun forget() = synchronized(lock) { version.value++; cached = null; watching = false }

    /** Under [lock]. Registered on the first read, not at start: nothing watches the phone book until Meg is asked to call someone. */
    private fun watch(ctx: Context) {
        if (watching) return
        // No handler: onChange runs on a binder thread, and only clears the cache, so it needs none.
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { synchronized(lock) { version.value++; cached = null } }
        }
        ctx.applicationContext.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
        watching = true
    }

    /** What one read gave; [whole] false when the provider did not answer, or not to the end. */
    private class Book(val contacts: List<Contact>, val whole: Boolean)

    private fun load(ctx: Context): Book {
        val byId = LinkedHashMap<Long, Pair<String, MutableList<PhoneNumber>>>()
        val starred = mutableSetOf<Long>()
        val keys = mutableMapOf<Long, String>()
        val whole = runCatching {
            val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.CONTACT_ID, Phone.STARRED, Phone.LOOKUP_KEY)
            ctx.contentResolver.query(Phone.CONTENT_URI, columns, null, null, Phone.DISPLAY_NAME)?.use { c ->
                val keyAt = c.getColumnIndex(Phone.LOOKUP_KEY)
                var rows = 0
                while (c.moveToNext()) {
                    rows++
                    val name = c.getString(0)?.trim().orEmpty()
                    val number = c.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || number.none(Char::isDigit)) continue          // "N/A", "-": nothing to dial
                    val type = when (c.getInt(2)) {
                        Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE -> NumberType.Mobile
                        Phone.TYPE_WORK, Phone.TYPE_COMPANY_MAIN, Phone.TYPE_WORK_PAGER -> NumberType.Work
                        Phone.TYPE_HOME -> NumberType.Home
                        else -> NumberType.Other
                    }
                    if (c.getInt(COL_STARRED) != 0) starred += c.getLong(COL_ID)
                    if (keyAt >= 0) c.getString(keyAt)?.let { keys[c.getLong(COL_ID)] = it }
                    val list = byId.getOrPut(c.getLong(COL_ID)) { name to mutableListOf() }.second
                    if (list.none { it.number.filter(Char::isDigit) == number.filter(Char::isDigit) }) list += PhoneNumber(number, type)
                }
                rows == c.count                    // a provider gone half-way ends the rows early, without an error
            } == true
        }.getOrDefault(false)
        return Book(byId.map { (id, entry) -> Contact(entry.first, entry.second, id, id in starred, keys[id]) }, whole)
    }

    private const val COL_ID = 3
    private const val COL_STARRED = 4
}
