package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.PhoneNumber

/**
 * The phone book the head unit holds: contacts synced from the paired phone over Bluetooth (PBAP) land in ContactsContract on most
 * units. Read only when the driver asks for a call, never cached to disk, and never on the main thread (MegController plans off it): a
 * phone book of thousands made the UI freeze. Grouped by contact id, so two people saved under the same name stay two contacts.
 */
object ContactsReader {
    fun granted(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun read(ctx: Context): List<Contact> {
        if (!granted(ctx)) return emptyList()
        val byId = LinkedHashMap<Long, Pair<String, MutableList<PhoneNumber>>>()
        runCatching {
            val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.CONTACT_ID)
            ctx.contentResolver.query(Phone.CONTENT_URI, columns, null, null, Phone.DISPLAY_NAME)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)?.trim().orEmpty()
                    val number = c.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || number.none(Char::isDigit)) continue          // "N/A", "-": nothing to dial
                    val type = when (c.getInt(2)) {
                        Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE -> NumberType.Mobile
                        Phone.TYPE_WORK, Phone.TYPE_COMPANY_MAIN, Phone.TYPE_WORK_PAGER -> NumberType.Work
                        Phone.TYPE_HOME -> NumberType.Home
                        else -> NumberType.Other
                    }
                    val list = byId.getOrPut(c.getLong(COL_ID)) { name to mutableListOf() }.second
                    if (list.none { it.number.filter(Char::isDigit) == number.filter(Char::isDigit) }) list += PhoneNumber(number, type)
                }
            }
        }
        return byId.map { (id, entry) -> Contact(entry.first, entry.second, id) }
    }

    private const val COL_ID = 3
}
