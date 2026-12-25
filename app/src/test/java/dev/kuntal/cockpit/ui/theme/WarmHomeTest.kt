package dev.kuntal.cockpit.ui.theme

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Night review L16: the splash read nothing ahead for Home, so a drawn world's pictures popped in after it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class WarmHomeTest {
    @Test fun afterTheSplashHomesFirstPicturesAreThere() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val skin = Themes.all.mapNotNull { it.palette.skin }.first { it.first.isNotEmpty() }
        SkinArtCache.entered(skin)
        SkinArtCache.warm(ctx, skin)
        assertTrue(skin.first.isNotEmpty())
        for (id in skin.first) assertNotNull("drawing $id read ahead", SkinArtCache.of(id))
    }
}
