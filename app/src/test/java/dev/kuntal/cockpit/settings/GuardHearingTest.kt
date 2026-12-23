package dev.kuntal.cockpit.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CopyMerge
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.android.speech.BestEars
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * "Best (online)" is the default by the owner's decision, so "Phone" is the one way to keep the car's sound on the unit: once chosen, no
 * start, copy or damaged file may undo it. On the real preferences file, as the app reads it at each start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardHearingTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val file get() = app.getSharedPreferences("cockpit_settings", Context.MODE_PRIVATE)

    @Before fun fresh() { file.edit().clear().commit(); forget() }
    @After fun clean() = fresh()

    /** The process ends: the next [SettingsStore.get] reads the file again. */
    private fun forget() = SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    private fun start(): SettingsStore { forget(); return SettingsStore.get(app) }
    private fun store(vararg kv: Pair<String, String>) = file.edit().apply { kv.forEach { (k, v) -> putString(k, v) } }.commit()

    @Test fun anInstallFromBeforeMovesOnceAndThePhoneChosenThenStays() {
        store("hearing" to "Phone", "schema" to "3", "theme" to "dark")
        assertEquals(Hearing.Best, start().flow.value.hearing)
        assertEquals("read twice before anything was changed", Hearing.Best, start().flow.value.hearing)
        // the file already says Phone: the choice must still be written as one
        SettingsStore.get(app).update { it.copy(hearing = Hearing.Phone) }
        assertEquals(Hearing.Phone, start().flow.value.hearing)
        SettingsStore.get(app).update { it.copy(megChat = !it.megChat) }
        assertEquals(Hearing.Phone, start().flow.value.hearing)
    }

    @Test fun aCopyNeverPutsThePhoneChosenHereOnline() {
        val mine = Settings(hearing = Hearing.Phone)
        for (schema in listOf("4", "3", "5", "x", "")) for (h in listOf("Best", "Phone", "best", "", "junk")) {
            val copy = Settings().toMap() + mapOf("hearing" to h, "schema" to schema)
            assertEquals("hearing=$h schema=$schema", Hearing.Phone, CopyMerge.settings(mine, copy).hearing)
        }
        assertEquals("no hearing in it", Hearing.Phone, CopyMerge.settings(mine, Settings().toMap() - "hearing").hearing)
        assertEquals("nothing in it", Hearing.Phone, CopyMerge.settings(mine, emptyMap()).hearing)
    }

    @Test fun aDamagedChoiceIsThePhones() {
        for (h in listOf("", "best", "Phone ", "nonsense", "true")) {
            store("hearing" to h, "schema" to "4")
            assertEquals("\"$h\"", Hearing.Phone, start().flow.value.hearing)
        }
        for (v in listOf("x", "", "4.0", "99999999999")) {
            store("hearing" to "Phone", "schema" to v)
            assertEquals("schema \"$v\"", Hearing.Phone, start().flow.value.hearing)
        }
    }

    /** The switch that keeps tests silent is a JVM property only the build sets: nothing in the app can set one. */
    @Test fun nothingInTheAppSetsTheTestSwitch() {
        assertTrue("every test runs with it", System.getProperty(BestEars.NO_CLOUD) != null)
        val main = File(System.getProperty("user.dir"), "src/main/java")
        val all = main.walk().filter { it.extension == "kt" }.toList()
        assertTrue("the sources are read: ${main.path}", all.size > 100)
        val setters = Regex("System\\.(setProperty|setProperties|clearProperty)|getProperties\\(\\)")
        assertEquals(emptyList<String>(), all.filter { setters.containsMatchIn(it.readText()) }.map { it.name })
        assertEquals("read in one place", listOf("BestEars.kt"), all.filter { "NO_CLOUD" in it.readText() || "noCloudEars" in it.readText() }.map { it.name })
    }
}
