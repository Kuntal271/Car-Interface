package dev.kuntal.cockpit.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone

/**
 * The phone's contacts provider as ContactsReader sees it: the Phone table's columns, filled from the recorded phone book
 * (test resources contacts/phonebook.tsv), sorted by display name like the real one. Register with
 * `Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)`.
 */
class FakeContacts : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val cols = projection ?: arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.CONTACT_ID)
        val c = MatrixCursor(cols)
        for (row in rows.sortedBy { it[1] }) {
            c.addRow(cols.map { col ->
                when (col) {
                    Phone.CONTACT_ID -> row[0].toLong(); Phone.DISPLAY_NAME -> row[1]; Phone.NUMBER -> row[2]; Phone.TYPE -> row[3].toInt()
                    Phone.LOOKUP_KEY -> row.getOrNull(4)             // a test's own rows may have one; the recorded book has none
                    else -> null
                }
            })
        }
        return c
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        /** The recorded rows (comments and blank lines left out); a test may replace them. */
        var rows: List<List<String>> = load()

        fun load(): List<List<String>> =
            FakeContacts::class.java.getResourceAsStream("/contacts/phonebook.tsv")!!.bufferedReader().readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
    }
}
