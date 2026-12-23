package dev.kuntal.cockpit

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.DriveTimeBook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Settings > Maps shows the drives kept, and can forget them, also when the map was not opened since the start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardDriveTimesTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val file = File(app.filesDir, "drive-times.tsv")

    @Before fun kept() { DriveTimeBook.resetForTest(); file.writeText("1766400000000\t1200.0\t1800.0\t0.0\t0.0\t0\n") }
    @After fun clean() { DriveTimeBook.resetForTest(); file.delete() }

    private fun waitFor(ok: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000L; while (!ok() && System.nanoTime() < end) Thread.sleep(10) }

    @Test fun theDrivesOnFileAreThereWithoutTheMap() {
        CockpitCore.get(app)
        waitFor { DriveTimeBook.log.all().isNotEmpty() }
        assertEquals(1, DriveTimeBook.log.all().size)
        DriveTimeBook.wipe()
        waitFor { !file.exists() }
        assertEquals("forgotten on the disk too", false, file.exists())
    }
}
