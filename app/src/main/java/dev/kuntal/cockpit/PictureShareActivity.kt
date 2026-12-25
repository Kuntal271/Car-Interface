package dev.kuntal.cockpit

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.ui.screens.SharedPicture
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.PictureSlot

/**
 * "Share > Cockpit" in a browser or a gallery: the picture is shown with what to do with it, and nothing changes before a tap. It is
 * copied into Cockpit's own files (OwnPictures) and never leaves the unit. Any app may open this screen, so it takes one picture and
 * nothing else from what it is sent, and only by a content address: a file path could point into our own files.
 */
class PictureShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val from = intent.takeIf { it.action == Intent.ACTION_SEND }?.let(::link)
        if (from == null || from.scheme != "content") return finish()
        setContent { DesignCanvas { SharedPicture(from, ::used, ::finish) } }
    }

    /** What was sent, if it is a link: another app can put anything there, and opening a broken extra throws. */
    @Suppress("DEPRECATION")
    private fun link(i: Intent): Uri? = runCatching { i.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri }.getOrNull()

    private fun used(slot: PictureSlot) {
        if (slot == PictureSlot.Screen) {
            // chosen by hand: "each day" goes off, as on the Themes page, or the day's look would stay on
            SettingsStore.get(applicationContext).update { it.copy(theme = ThemeId(OwnLook.ID), themePlan = it.themePlan.copy(daily = false)) }
        }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
