package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.MediaFmt
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import kotlinx.coroutines.flow.MutableStateFlow

/** The split screen's player: what plays, where it is, and the three buttons that matter while driving. Nothing else. */
@Composable
internal fun MusicSide(media: MediaSource?, grantAccess: () -> Unit, openMusic: () -> Unit, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val none = remember { MutableStateFlow<MediaState?>(null) }
    val st = (media?.state ?: none).collectAsStateWithLifecycle()
    // headed by the app that really plays (Spotify is not "YouTube Music"); YouTube Music while nothing plays, since that is what
    // the card's button opens
    val source by remember { derivedStateOf { st.value?.takeIf { it.track != null }?.source ?: "YouTube Music" } }
    Row(Modifier.at(28, 26), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Music, 22, p.dim)
        Txt(source, 19, 23, p.dim, weight = FontWeight.SemiBold)
    }
    val hasTrack by remember { derivedStateOf { st.value?.track != null } }
    val noAccess = remember { MutableStateFlow(false) }
    val access by (media?.accessNeeded ?: noAccess).collectAsStateWithLifecycle()
    if (access) {          // Android shows other apps' players only to an app with notification access (followed live: granted, it goes)
        Txt("Allow music access", 36, 42, p.text, Modifier.at(28, 210).width(328.dp), CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 2)
        Txt(
            "Turn on notification access for Cockpit once; then YouTube Music shows and plays here.", 19, 24, p.dim,
            Modifier.at(28, 300).width(328.dp), maxLines = 3,
        )
        PillBtn(28, 390, 328, "Allow access", grantAccess, ic = Ic.Key, primary = true)
        return@Box
    }
    // This build cannot see other players (the phone demo without the listener): music may well be playing, so it never says
    // "Nothing playing"; the keys still reach the player that played last.
    if (media != null && !hasTrack && media.sessionsUnavailable) {
        Txt("Music controls", 40, 46, p.text, Modifier.at(28, 210).width(328.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt(
            "This version can't show what plays. These reach the app that played last.", 19, 24, p.dim,
            Modifier.at(28, 266).width(328.dp), maxLines = 2,
        )
        KeyTransport(media)
        return@Box
    }
    if (media == null || !hasTrack) {
        Txt("Nothing playing", 40, 46, p.text, Modifier.at(28, 220).width(328.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt("Start a song in YouTube Music and it shows up here.", 19, 24, p.dim, Modifier.at(28, 276).width(328.dp), maxLines = 2)
        PillBtn(28, 352, 328, "Open YouTube Music", openMusic, ic = Ic.Music, primary = true)
        return@Box
    }
    Track(media, st)
    Transport(media, st)
    SplitThumbs(media, st)
    UpNext(st)
}

@Composable
private fun Track(media: MediaSource, st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    // the cover sent with this song (the placeholder without one, never the last song's) and beside it the title with the artist
    // right under it, as one block on the cover's bottom edge: the artist used to sit alone under the cover, apart from its title
    Cover(st, Modifier.at(28, 86).size(COVER.dp), corner = 14)
    Box(Modifier.at(TITLE_X, 86).size(TITLE_W.dp, 144.dp), contentAlignment = Alignment.BottomStart) {
        val title by remember { derivedStateOf { st.value?.track?.title.orEmpty() } }
        androidx.compose.foundation.layout.Column {
            Txt(title, 32, 34, p.text, Modifier.width(TITLE_W.dp), cond, FontWeight.SemiBold, maxLines = 2)
            LiveTxt({ st.value?.track?.artist.orEmpty() }, 24, 28, p.dim, Modifier.width(TITLE_W.dp), cond, FontWeight.SemiBold)
        }
    }
    // a drag sends one seek once the finger rests; a live stream takes none (MediaParts.kt)
    val bar = rememberSeekBar(media, st)
    SegSlider(28, 292, 328, 10, 30, frac = bar.frac, onFrac = bar.onFrac)
    // a live stream has no length: no "0:00 of 0:00", only "Live"
    LiveTxt(
        { st.value?.takeIf { (it.track?.durationSec ?: 0) > 0 }?.let { MediaFmt.clock(it.positionSec) }.orEmpty() }, 19, 23, p.dim,
        Modifier.at(28, 314), cond, tnum = true,
    )
    LiveTxt(
        { st.value?.track?.durationSec?.takeIf { it > 0 }?.let(MediaFmt::clock) ?: "Live" }, 19, 23, p.dim, Modifier.at(206, 314).width(150.dp), cond,
        align = TextAlign.End, tnum = true,
    )
}

@Composable
private fun Transport(media: MediaSource, st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val playing by remember { derivedStateOf { st.value?.playing == true } }
    Box(Modifier.at(28, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.prev() }) { Icon(Ic.Prev, 32, p.text, Modifier.at(32, 28)) }
    Box(Modifier.at(144, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn(primary = true).tap { media.toggle() }) {
        Icon(if (playing) Ic.Pause else Ic.Play, 42, p.onAccent, Modifier.at(27, 23))
    }
    Box(Modifier.at(260, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.next() }) { Icon(Ic.Next, 32, p.text, Modifier.at(32, 28)) }
}

/** Thumbs up and down in the card's head, right of the player's name: only while the player takes them for this song. */
@Composable
private fun SplitThumbs(media: MediaSource, st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val can by remember { derivedStateOf { st.value?.canLike == true } }
    if (!can) return@Box
    val liked by remember { derivedStateOf { st.value?.liked == true } }
    Box(Modifier.at(244, 12).size(56.dp).tap { if (liked) media.unlike() else media.like(true) }, contentAlignment = Alignment.Center) {
        Icon(Ic.ThumbUp, 26, if (liked) p.accent else p.dim)
    }
    Box(Modifier.at(300, 12).size(56.dp).tap { media.like(false) }, contentAlignment = Alignment.Center) { Icon(Ic.ThumbDown, 26, p.dim) }
}

/** Previous, play / pause and next as media keys, for when no session can be read: one play / pause key, the state is unknown. */
@Composable
private fun KeyTransport(media: MediaSource) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Box(Modifier.at(28, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.prev() }) { Icon(Ic.Prev, 32, p.text, Modifier.at(32, 28)) }
    Box(Modifier.at(144, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn(primary = true).tap { media.playPause() }) {
        Icon(Ic.Play, 30, p.onAccent, Modifier.at(18, 29)); Icon(Ic.Pause, 30, p.onAccent, Modifier.at(48, 29))
    }
    Box(Modifier.at(260, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.next() }) { Icon(Ic.Next, 32, p.text, Modifier.at(32, 28)) }
}

@Composable
private fun UpNext(st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val next by remember { derivedStateOf { st.value?.let { s -> s.queue.getOrNull(s.index + 1) } } }
    val n = next ?: return@Box
    Txt("Up next", 18, 22, p.dim, Modifier.at(28, 520), weight = FontWeight.SemiBold)
    Txt(n.title, 22, 27, p.text, Modifier.at(28, 548).width(328.dp), weight = FontWeight.SemiBold, maxLines = 1)
    Txt(n.artist, 19, 23, p.dim, Modifier.at(28, 578).width(328.dp), maxLines = 1)
}

private const val COVER = 120
private const val TITLE_X = 164
private const val TITLE_W = 192
private const val BTN_Y = 392
private const val BTN_W = 96
private const val BTN_H = 88
