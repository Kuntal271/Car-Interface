package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.CursorWrapper
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A phone book the provider did not give, or not to its end, is read again at the next "call Mom", not kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ContactsReaderTest {
    private enum class How { Null, Throws, BreaksOff, Whole }

    class Book : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, cols: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
            asked++
            val c = MatrixCursor(cols!!)
            listOf("Mom", "Priya").forEachIndexed { i, name ->
                c.addRow(cols.map { when (it) { Phone.DISPLAY_NAME -> name; Phone.NUMBER -> "98450 1111$i"; Phone.TYPE -> 2; else -> i + 1L } })
            }
            return when (how) {
                How.Null -> null
                How.Throws -> throw android.database.sqlite.SQLiteException("busy")
                How.BreaksOff -> object : CursorWrapper(c) { override fun moveToNext() = position < 0 && super.moveToNext() }
                How.Whole -> c
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun names() = ContactsReader.read(app).map { it.name }

    @Before fun setUp() {
        Robolectric.setupContentProvider(Book::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        ContactsReader.forget(); asked = 0
    }
    @After fun end() = ContactsReader.forget()

    @Test fun aReadThatFailedIsNotKept() {
        for ((first, gives) in listOf(How.Null to 0, How.Throws to 0, How.BreaksOff to 1)) {
            ContactsReader.forget()
            how = first
            assertEquals("$first", gives, names().size)
            how = How.Whole
            assertEquals("after $first", listOf("Mom", "Priya"), names())
        }
        val n = asked
        names()
        assertEquals("a whole one is kept", n, asked)
    }

    private companion object {
        var how = How.Whole
        var asked = 0
    }
}
