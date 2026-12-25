package dev.kuntal.cockpit.testing

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.RouteRunning
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureSlot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rig starts every host as a new process would: no route left on, no picture read from an earlier test's files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class FreshProcessTest {
    @Test fun `what an earlier test left in the process is gone before the next host is built`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        RouteRunning.on.value = true
        assertTrue(OwnPictures.put(app, PictureSlot.Home, Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }))
        app.filesDir.resolve("pictures").deleteRecursively()          // that test's files went with its Application
        FreshViewModels.reset()
        assertFalse(RouteRunning.on.value)
        assertNull("not read yet", OwnPictures.shown.value)
        OwnPictures.load(app)
        assertNull("and this Application has none", OwnPictures.shown.value!![PictureSlot.Home])
    }
}
