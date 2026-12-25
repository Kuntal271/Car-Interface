package dev.kuntal.cockpit

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.SharedPin
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.ui.screens.SharedPlace
import dev.kuntal.cockpit.ui.theme.DesignCanvas

/**
 * A location a friend sent: a geo: link opened with Cockpit, or text shared to it that holds plain coordinates. It shows the place and
 * one big Go; the route starts on Cockpit's own map only on that tap. Any app can open this screen, so only the text is read (cut short
 * by [SharedPin]), no link is followed and nothing is looked up; a short link, or anything without coordinates, gets one plain line.
 */
class LocationShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (val read = SharedPin.parse(text(intent))) {
            is SharedPin.Read.Pin -> setContent {
                DesignCanvas { SharedPlace(read, LocationFeed.of(applicationContext).lastKnown(), { go(read) }, ::finish) }
            }
            SharedPin.Read.Short -> say("That is a short link: open it in Google Maps")
            SharedPin.Read.None -> say("No place to show in that")
        }
    }

    /** What was sent: a geo: link's address, or shared text. Another app can put anything there, and a broken extra throws. */
    private fun text(i: Intent?): String? = runCatching {
        when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString?.takeIf { i.data?.scheme.equals("geo", ignoreCase = true) }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }
    }.getOrNull()?.take(SharedPin.MAX_TEXT + 1)

    private fun say(line: String) {
        Toast.makeText(applicationContext, line, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun go(pin: SharedPin.Read.Pin) {
        OpenMaps.of(applicationContext).nav.go(Destination(pin.name ?: "Pin", "", pin.at))
        startActivity(
            Intent(this, MainActivity::class.java).putExtra("screen", "Split")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        )
        finish()
    }
}
