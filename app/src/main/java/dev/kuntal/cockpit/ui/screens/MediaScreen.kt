package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.TypingLock
import dev.kuntal.cockpit.data.MediaFmt
import dev.kuntal.cockpit.data.MediaSearch
import dev.kuntal.cockpit.data.RecentSearches
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.LibRow
import dev.kuntal.cockpit.data.LibraryState
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.IconLabelAt
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.OptionChip
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.TabPills
import dev.kuntal.cockpit.ui.components.SceneCrop
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.WaitingCard
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.ShowsVolumeSlider
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.theme.LocalPalette

/**
 * The Media destination: the full player when a session is there, otherwise why not (no player yet, or the system has not granted
 * this app access to media sessions) and the one button that fixes it.
 */
@Composable
fun MediaRoute(
    media: MediaSource?, volume: SystemVolume, eqPreset: String?,
    onSound: () -> Unit, onRadio: (() -> Unit)?, onOpenPlayer: () -> Unit, onGrantAccess: () -> Unit, music: MusicApp,
    modifier: Modifier = Modifier,
) {
    val none = remember { kotlinx.coroutines.flow.MutableStateFlow<dev.kuntal.cockpit.data.MediaState?>(null) }
    val st = (media?.state ?: none).collectAsStateWithLifecycle()
    // only "is there a player" matters here: a position tick must not recompose this branch (MediaScreen reads its own leaves)
    val empty by remember { derivedStateOf { st.value == null } }
    val needsAccess by (media?.accessNeeded ?: alwaysFalse).collectAsStateWithLifecycle()
    // the last searches live here, above every card that shows the search box: a search switches to Up next (or a player
    // appears on the waiting card), which leaves the box, and the list must still be there next time
    val recent = music.recent
    when {
        media != null && needsAccess -> Waiting(
            music, Ic.Key, "Allow media access",
            "Android shows other players' sessions only to apps with notification access. Allow it for Cockpit once; it reads " +
                "only Google Maps' navigation card, nothing else. If the switch is greyed out: App info, \u22EE, Allow restricted settings.",
            "Allow access", onGrantAccess, recent, modifier, keys = media, volume = volume,
        )
        // the phone demo without the listener: there is no access to ask for, but the keys still reach the player
        media != null && empty && media.sessionsUnavailable -> Waiting(
            music, Ic.Music, "Music controls",
            "This build cannot show what other apps play (the phone demo leaves out notification access). The controls still " +
                "reach the app that played last, and so do Meg's play, pause and skip.",
            if (music.installed) "Open YouTube Music" else "Open the music player", if (music.installed) music.onShow else onOpenPlayer,
            recent, modifier, keys = media, volume = volume,
        )
        media != null && !empty -> MediaScreen(media, volume, eqPreset, onSound, onRadio, music, recent)
        // YouTube Music when it is there (the generic music player is often another app), else the unit's own player
        music.installed -> Waiting(
            music, Ic.Music, "Nothing playing",
            "Start a song in YouTube Music or any music app and it shows up here.",
            "Open YouTube Music", music.onShow, recent, modifier, keys = media, volume = volume,
        )
        else -> Waiting(
            music, Ic.Music, "Nothing playing",
            "Start a song in your music app and it shows up here.",
            "Open the music player", onOpenPlayer, recent, modifier, keys = media, volume = volume,
        )
    }
}

/** The look behind an empty card [w] wide: the hero of its full-screen picture, or its second drawing. */
@Composable
private fun LookPicture(w: Int) {
    val skin = LocalPalette.current.skin ?: return
    if (skin.scene != null) SceneCrop(WIDE_ALPHA, Modifier.at(24, 80).size(w.dp, 696.dp))
    else skin.art?.let { Drawing(it.figures.wide, Modifier.at(30, 86).size(588.dp, 684.dp), alpha = { WIDE_ALPHA }) }
}

/** YouTube Music, known by its package (its label differs by language and version). */
private const val YTM = TaskSpecs.YOUTUBE_MUSIC

private val alwaysFalse = kotlinx.coroutines.flow.MutableStateFlow(false)

/**
 * Why there is no player, the one button that fixes it, and the store page while YouTube Music is missing. When YouTube Music
 * shares its library, the library stands beside the card: with nothing playing it is the quickest way to start something.
 */
@Composable
private fun Waiting(
    music: MusicApp, ic: Ic, title: String, body: String, action: String, onAction: () -> Unit, recent: RecentSearches,
    modifier: Modifier = Modifier, keys: MediaSource? = null, volume: SystemVolume? = null,
) {
    val none = remember { kotlinx.coroutines.flow.MutableStateFlow<LibraryState>(LibraryState.Unavailable) }
    val lib by (music.library?.state ?: none).collectAsStateWithLifecycle()
    val ready = lib as? LibraryState.Ready
    // YouTube Music installed: its search (and its library when shared) stands beside the card. With nothing playing, starting
    // something is exactly what the driver came for.
    // With no session to show, the transport still works as media keys: a Controls tab, first, so a paused song is one tap away.
    val controls by (keys?.keysReach ?: alwaysFalse).collectAsStateWithLifecycle()
    val browse = music.installed || ready != null || controls
    Box(modifier.fillMaxSize()) {
        val w = if (browse) 650 else 1120
        val x = 24 + (w - 280) / 2
        WaitingCard(24, 80, w, 696, ic, title, body) {
            // the look's second picture, dim behind the words
            LookPicture(w)
        }
        // low in the card: the narrower card's text runs to five lines and must never reach the buttons
        PillBtn(x, 636, 280, action, onAction, ic = ic, primary = true)
        if (!music.installed) PillBtn(x, 704, 280, "Get YouTube Music", music.onGet, ic = Ic.Music, size = 19)
        if (browse) {
            Box(Modifier.at(698, 80).size(446.dp, 696.dp).card())
            val tabs = listOfNotNull(
                Panel.Controls.takeIf { controls }, Panel.Search.takeIf { music.installed }, Panel.Library.takeIf { ready != null },
            )
            var chosen by rememberSaveable { mutableStateOf(tabs.first()) }
            val panel = chosen.takeIf { it in tabs } ?: tabs.first()
            if (tabs.size > 1) TabPills(718, 92, tabs, panel, { it.label }, h = 40) { chosen = it }
            else Txt(panel.label, 26, 29, LocalPalette.current.text, Modifier.at(718, 94), CockpitFonts.Condensed, FontWeight.SemiBold)
            when (panel) {
                Panel.Library -> LibraryList(ready?.rows.orEmpty()) { id -> music.library?.play(id) }
                Panel.Controls -> keys?.let { k ->
                    KeyControls(k, volume, recent.takeIf { music.installed }) { q -> recent.add(q); searchYtm(q, music, ready != null) }
                }
                else -> SearchPane(recent) { q -> searchYtm(q, music, ready != null) }
            }
        }
    }
}

/**
 * Media: now playing, transport, volume and the queue, over a [MediaSource] (any app's MediaSession, or the labelled demo player).
 * [MediaRoute] shows this only while there is something to show; the reasons there is not are its waiting cards.
 */
@Composable
private fun MediaScreen(
    media: MediaSource, volume: SystemVolume, eqPreset: String?,
    onSound: () -> Unit, onRadio: (() -> Unit)?, music: MusicApp, recent: RecentSearches,
) {
    val st = media.state.collectAsStateWithLifecycle()
    val kind by remember { derivedStateOf { st.value?.kind ?: MediaKind.Bluetooth } }
    Box(Modifier.fillMaxSize()) {
        StaticLayer {
            Box(Modifier.at(24, 140).size(650.dp, 400.dp).card())
            Box(Modifier.at(24, 552).size(650.dp, 224.dp).card())
            IconLabelAt(48, 578, Ic.Vol, "Volume")
            Box(Modifier.at(698, 80).size(446.dp, 696.dp).card())
        }
        val demo by remember { derivedStateOf { st.value?.demo == true } }
        Cover(st, Modifier.at(46, 195).size(290.dp))
        // The demo player switches between invented sources; a real player is what it is, so it is named instead of offering tabs
        // that could not change it. Radio is the unit's own tuner either way.
        if (demo) {
            DemoMark(545, 88)
            TabPills(24, 80, MediaKind.entries, kind, { it.label }) { k -> if (k == MediaKind.Radio) onRadio?.invoke() else media.setKind(k) }
        } else SourceRow(st, onRadio)
        NowPlaying(media, st)
        // Under the art, inside the card: YouTube Music in front (its Song / Video switch) while it is the player, or its store page
        // while it is missing and only the demo plays. Another app playing gets neither: the chip would be about a different app.
        val ytm by remember { derivedStateOf { st.value?.pkg == YTM } }
        if (music.installed && (ytm || demo)) OptionChip(46, 497, 140, "Video", Ic.Video, false, music.onShow, h = 36)
        else if (!music.installed && demo) OptionChip(46, 497, 290, "Get YouTube Music", Ic.Music, false, music.onGet, h = 36)
        Thumbs(media, st)
        VolumeAndOptions(media, st, volume, eqPreset, onSound)
        // the demo plays invented tracks: a library row would start real music behind it
        RightPanel(media, st, music, demo, recent)
    }
}

/**
 * Thumbs up and down under the cover, beside Video, as Android Auto shows them: only while the player takes them for this song.
 * Up is lit when the player says the song is liked, and a second tap takes the like off; down is the player's own dislike (YouTube
 * Music then skips the song). What is lit is what the player reports, never a guess.
 */
@Composable
private fun Thumbs(media: MediaSource, st: State<MediaState?>) {
    val can by remember { derivedStateOf { st.value?.canLike == true } }
    if (!can) return
    val liked by remember { derivedStateOf { st.value?.liked == true } }
    Box(Modifier.fillMaxSize()) {      // one node: both are placed absolutely on the canvas
        OptionChip(196, 497, 64, "", Ic.ThumbUp, liked, { if (liked) media.unlike() else media.like(true) }, h = 36)
        OptionChip(270, 497, 64, "", Ic.ThumbDown, false, { media.like(false) }, h = 36)
    }
}

/** A real player: where the sound comes from, by name, and the way to the radio when something can open one (night M13, M16). */
@Composable
private fun SourceRow(st: State<MediaState?>, onRadio: (() -> Unit)?) {
    val p = LocalPalette.current
    val source by remember { derivedStateOf { st.value?.source.orEmpty() } }
    Box(Modifier.fillMaxSize()) {      // one node: both are placed absolutely on the canvas
        Row(Modifier.at(24, 80).size(500.dp, 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Music, 24, p.cyan)
            Txt("Playing from ", 22, 26, p.dim, Modifier.padding(start = 12.dp))
            Txt(source, 22, 26, p.text, Modifier.width(320.dp), weight = FontWeight.SemiBold)
        }
        if (onRadio != null) OptionChip(530, 80, 144, "Radio", Ic.Radio, false, onRadio)
    }
}

@Composable
private fun NowPlaying(media: MediaSource, st: State<MediaState?>) {
    Box(Modifier.fillMaxSize()) {      // one node: everything below is placed absolutely on the canvas
        val p = LocalPalette.current
        val cond = CockpitFonts.Condensed
        // format badge
        // the format badge, or "Ad" while the player says an advertisement plays (skips and seeks may be refused then)
        val fmt by remember { derivedStateOf { if (st.value?.ad == true) "Ad" else st.value?.format } }
        fmt?.let { f ->
            Row(Modifier.at(360, 162).height(32.dp).key(border = p.hair).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(f, 18, 22, p.text, weight = FontWeight.SemiBold)
            }
        }

        // title block: two-line slot, bottom aligned so the artist always sits right under it
        Box(Modifier.at(360, 194).size(292.dp, 122.dp), contentAlignment = Alignment.BottomStart) {
            val title by remember { derivedStateOf { st.value?.track?.title ?: "Nothing playing" } }
            val size = rememberTitleSize(title)
            BasicText(
                title, Modifier.width(MediaTitle.WIDTH.dp),
                style = MediaTitle.style(size, dev.kuntal.cockpit.ui.theme.displayFont(), p.text),
                // ellipsis: a long title must say it goes on; the descender of "y" in "City" passing the 61 sp line box is clipped by
                // nothing (the box is not clipped)
                softWrap = true, maxLines = size.lines, overflow = TextOverflow.Ellipsis,
            )
        }
        // artist, then the album 2 px under it and 13 px clear of the seek bar; an album named like the artist is not repeated
        LiveTxt({ st.value?.track?.artist ?: "" }, 26, 29, p.dim, Modifier.at(360, 335).width(292.dp), cond, FontWeight.SemiBold)
        // the album line says what went wrong when the player stopped on an error ("No connection", "Sign in")
        val error by remember { derivedStateOf { st.value?.error } }
        val e = error
        if (e != null) Txt(e, 19, 21, p.warn, Modifier.at(360, 365).width(292.dp), weight = FontWeight.SemiBold)
        else LiveTxt({ st.value?.track?.let { t -> t.album.takeIf { it != t.artist } }.orEmpty() }, 19, 21, p.dim, Modifier.at(360, 365).width(292.dp))
        // a live stream (no length) or a player without seeking: the bar shows progress but a tap does nothing
        // a drag sends one seek once the finger rests, and a live stream takes none (MediaParts.kt)
        val bar = rememberSeekBar(media, st)
        SegSlider(360, 397, 292, 10, 40, frac = bar.frac, onFrac = bar.onFrac)
        // a live stream has no length: its "Live" on the right, and no "0:00" position on the left
        LiveTxt(
            { st.value?.takeIf { (it.track?.durationSec ?: 0) > 0 }?.let { MediaFmt.clock(bar.sec()) }.orEmpty() }, 20, 24, p.text,
            Modifier.at(360, 413), cond, FontWeight.Medium, tnum = true,
        )
        LiveTxt(       // elapsed / total, as on Home
            { st.value?.track?.durationSec?.takeIf { it > 0 }?.let(MediaFmt::clock) ?: "Live" }, 20, 24, p.text,
            Modifier.at(500, 413).width(152.dp), cond, FontWeight.Medium, TextAlign.End,
            tnum = true,
        )

        // transport
        Box(Modifier.at(360, 438).size(89.dp, 80.dp).roundBtn().tap { media.prev() }) { Icon(Ic.Prev, 30, p.text, Modifier.at(30, 25)) }
        val playing by remember { derivedStateOf { st.value?.playing == true } }
        Box(Modifier.at(461, 438).size(89.dp, 80.dp).roundBtn(primary = true).tap { media.toggle() }) { Icon(if (playing) Ic.Pause else Ic.Play, 40, p.onAccent, Modifier.at(25, 20)) }
        Box(Modifier.at(563, 438).size(89.dp, 80.dp).roundBtn().tap { media.next() }) { Icon(Ic.Next, 30, p.text, Modifier.at(30, 25)) }
    }
}

@Composable
private fun VolumeAndOptions(media: MediaSource, st: State<MediaState?>, volume: SystemVolume, eqPreset: String?, onSound: () -> Unit) {
    Box(Modifier.fillMaxSize()) {      // one node: everything below is placed absolutely on the canvas
        val p = LocalPalette.current
        val cond = CockpitFonts.Condensed
        // volume (the unit's real music volume)
        BaselineRow(x = 650, baseline = 606, gap = 6, alignEnd = true) {
            LiveTxt({ volume.level.value.toString() }, 40, 36, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
            Txt("/ ${volume.max}", 23, 28, p.dim, family = cond)
        }
        ShowsVolumeSlider(volume)
        SegSlider(48, 650, 602, 22, 36, frac = { volume.level.value / volume.max.toFloat() }, knob = true) { f -> volume.set(Math.round(f * volume.max)) }
        val shuffle by remember { derivedStateOf { st.value?.shuffle == true } }
        val repeat by remember { derivedStateOf { st.value?.repeat ?: RepeatMode.Off } }
        OptionChip(48, 712, 145, "Shuffle", Ic.Shuffle, shuffle, { media.setShuffle(!shuffle) })
        OptionChip(205, 712, 143, when (repeat) { RepeatMode.One -> "Repeat one"; RepeatMode.All -> "Repeat all"; else -> "Repeat" }, Ic.Repeat, repeat != RepeatMode.Off, { media.cycleRepeat() })
        // the demo's preset only beside the demo's player: under the owner's real song the mock changes no sound (night M15)
        val demo by remember { derivedStateOf { st.value?.demo == true } }
        OptionChip(359, 712, 151, eqChipLabel(eqPreset, demo), Ic.Eq, false, onSound)
    }
}

/** "EQ · Punch" only for the demo player with its demo preset; anything else opens the real sound settings: "Sound". */
internal fun eqChipLabel(preset: String?, demo: Boolean): String = if (demo && preset != null) "EQ \u00B7 $preset" else "Sound"

/**
 * The recent searches under a [title] from [top]: a tap plays one, its cross takes it off the list for good (kept across restarts).
 * The search box and, with nothing playing, the Controls tab share it (night M7). Without [onRemove] there is no cross.
 */
@Composable
private fun RecentRows(title: String, recent: List<String>, top: Int, max: Int, onPlay: (String) -> Unit, onRemove: ((String) -> Unit)?) {
    val p = LocalPalette.current
    val rows = recent.take(max)
    Box(Modifier.fillMaxSize()) {      // one node: placed absolutely on the canvas
        if (rows.isNotEmpty()) Txt(title, 18, 22, p.dim, Modifier.at(728, top), weight = FontWeight.SemiBold)
        rows.forEachIndexed { i, q ->
            Box(Modifier.at(708, top + 30 + i * 64).size(426.dp, 64.dp)) {
                Box(Modifier.size(362.dp, 64.dp).tap { onPlay(q) }) {
                    Icon(Ic.Play, 22, p.sky, Modifier.at(12, 21))
                    Txt(q, 22, 26, p.text, Modifier.at(54, 19).width(300.dp), weight = FontWeight.SemiBold)
                }
                if (onRemove != null) Box(Modifier.at(362, 0).size(64.dp, 64.dp).tap { onRemove(q) }, contentAlignment = Alignment.Center) {
                    Icon(Ic.Close, 20, p.dim)
                }
                if (i < rows.size - 1) Box(Modifier.at(0, 63).size(426.dp, 1.dp).background(p.hairSoft))
            }
        }
    }
}

private enum class Panel(val label: String) { Queue("Up next"), Library("Library"), Search("Search"), Controls("Controls") }

/**
 * Previous, play / pause and next with no session to show: they go out as media keys, which Android hands to the app that played
 * last (the way a steering-wheel button works). Nothing here can know whether it plays, so there is one play / pause key.
 */
@Composable
private fun KeyControls(media: MediaSource, volume: SystemVolume?, history: RecentSearches?, onPlay: (String) -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {      // one node: everything below is placed absolutely on the canvas
        Box(Modifier.at(718, 156).size(122.dp, 96.dp).roundBtn().tap { media.prev() }) { Icon(Ic.Prev, 34, p.text, Modifier.at(44, 31)) }
        Box(Modifier.at(860, 156).size(122.dp, 96.dp).roundBtn(primary = true).tap { media.playPause() }) {
            Icon(Ic.Play, 30, p.onAccent, Modifier.at(30, 33)); Icon(Ic.Pause, 30, p.onAccent, Modifier.at(62, 33))
        }
        Box(Modifier.at(1002, 156).size(122.dp, 96.dp).roundBtn().tap { media.next() }) { Icon(Ic.Next, 34, p.text, Modifier.at(44, 31)) }
        // "cannot see" only where it is true: no access, or a build without the listener (night M7)
        val needsAccess by media.accessNeeded.collectAsStateWithLifecycle()
        Txt(
            if (needsAccess || media.sessionsUnavailable) "These reach the app that played last. Cockpit cannot see what it plays."
            else "Play resumes the app that played last.",
            19, 26, p.dim, Modifier.at(718, 272).width(406.dp), weight = FontWeight.Normal, maxLines = 2,
        )
        // the volume, so nothing playing is not a card with no way to turn it down (night M6)
        volume?.let { VolumeRow(it, 718, 340, 406) }
        // what was searched or asked of Meg before, four at most (4 x 64 ends at 740, inside the card)
        history?.let { h ->
            val recent by h.items.collectAsStateWithLifecycle()
            if (recent.isEmpty()) RecentRows("Something to start with", RecentSearches.STARTERS, 420, 4, onPlay, null)
            else RecentRows("Play again", recent, 420, 4, onPlay, h::remove)
        }
    }
}

/**
 * The right-hand card: the player's queue; YouTube Music's library when it shares one with this app (a refused, empty or loading
 * library shows no tab); and a search of YouTube Music while it is installed. The demo gets the queue alone: a library row or a
 * search would start real music behind the invented tracks.
 */
@Composable
private fun RightPanel(media: MediaSource, st: State<MediaState?>, music: MusicApp, demo: Boolean, recent: RecentSearches) {
    val p = LocalPalette.current
    val none = remember { kotlinx.coroutines.flow.MutableStateFlow<LibraryState>(LibraryState.Unavailable) }
    val library = music.library.takeIf { !demo }
    val lib by (library?.state ?: none).collectAsStateWithLifecycle()
    val ready = lib as? LibraryState.Ready
    // a queue of one is the song already on the left: no Up next then (night M14), Library or Search instead
    val hasQueue by remember { derivedStateOf { (st.value?.queue?.size ?: 0) > 1 } }
    val tabs = listOfNotNull(
        Panel.Queue.takeIf { hasQueue }, Panel.Library.takeIf { ready != null }, Panel.Search.takeIf { music.installed && !demo },
    )
    // null until the driver picks a tab: the first tab then, so a queue that arrives is shown
    var chosen by rememberSaveable { mutableStateOf<Panel?>(null) }
    val panel = chosen.takeIf { it in tabs } ?: tabs.firstOrNull()
    // after a choice the player starts it: show it arriving in Up next, when there is one, rather than a list that did nothing
    fun started() { chosen = if (hasQueue) Panel.Queue else chosen }
    Box(Modifier.fillMaxSize()) {      // one node: placed absolutely on the canvas
        PanelHeader(tabs, panel) { chosen = it }
        when (panel) {
            null -> Txt(noQueueLine(st.value?.app), 21, 26, p.dim, Modifier.at(718, 150).width(406.dp), weight = FontWeight.Normal, maxLines = 2)
            Panel.Queue, Panel.Controls -> Queue(media, st, counter = tabs.size < 3)        // three tabs leave no room for "1-8 of 50"
            Panel.Library -> LibraryList(ready?.rows.orEmpty()) { id -> library?.play(id); started() }
            Panel.Search -> SearchPane(recent) { q ->
                // YouTube Music already playing takes the search quietly; else through its library connection when it accepted us;
                // else its own search screen, which comes to the front
                val sent = st.value?.pkg == YTM && media.playSearch(q)
                if (!sent) searchYtm(q, music, ready != null)
                started()
            }
        }
    }
}

/** The right card's tabs, or its one heading when there is a single panel or none. */
@Composable
private fun PanelHeader(tabs: List<Panel>, panel: Panel?, onPick: (Panel) -> Unit) {
    val p = LocalPalette.current
    if (tabs.size > 1) TabPills(718, 92, tabs, panel ?: tabs[0], { it.label }, h = 40, onSelect = onPick)
    else Txt(tabs.firstOrNull()?.label ?: "Up next", 26, 29, p.text, Modifier.at(718, 94), CockpitFonts.Condensed, FontWeight.SemiBold)
}

/** What the right card says when the player shares no queue and there is no library or search to show instead (night M14). */
internal fun noQueueLine(app: String?): String = "${app ?: "This player"} doesn't share what's next"

/**
 * A search for YouTube Music that is not playing: through the library connection when it accepted us (a refusal hands it on),
 * else YouTube Music's own search screen.
 */
private fun searchYtm(q: String, music: MusicApp, libraryReady: Boolean) {
    val lib = music.library
    if (libraryReady && lib != null) lib.playSearch(q) { music.onSearch(q) } else music.onSearch(q)
}

/** A search box for YouTube Music, the last searches to tap again, and the hands-free way while driving. */
@Composable
internal fun SearchPane(history: RecentSearches, onSearch: (String) -> Unit) {
    val locked = rememberTypingLocked()          // above 10 km/h: read-only, recent searches still play (night round M12)
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    val recent by history.items.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun go(raw: String) {
        val q = MediaSearch.clean(raw).takeIf { it.isNotEmpty() } ?: return
        history.add(q)
        query = ""
        keyboard?.hide(); focus.clearFocus()          // the waiting card keeps the box on screen: the keyboard must not stay over it
        onSearch(q)
    }
    Box(Modifier.fillMaxSize()) {      // one node: everything below is placed absolutely on the canvas
        Row(
            Modifier.at(718, 146).size(406.dp, 56.dp).key(border = p.hair).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Search, 24, p.dim)
            Box(Modifier.padding(start = 12.dp).width(262.dp)) {
                if (query.isEmpty()) Txt(if (locked) TypingLock.SAY else "Song, artist or playlist", 21, 26, p.dim, maxLines = 1)
                BasicTextField(
                    value = query, onValueChange = { query = it.take(MediaSearch.MAX) }, singleLine = true, readOnly = locked,
                    textStyle = TextStyle(color = p.text, fontSize = 21.sp, fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(p.cyan), modifier = Modifier.fillMaxWidth().noFocusWhile(locked),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(query) }),
                )
            }
            if (query.isNotEmpty()) Box(Modifier.size(56.dp).tap { query = "" }, contentAlignment = Alignment.Center) { Icon(Ic.Close, 22, p.dim) }
        }
        PillBtn(718, 214, 406, "Play in YouTube Music", { go(query) }, ic = Ic.Play, primary = true, enabled = query.isNotBlank() && !locked)
        Txt("While driving, say \u201CHey Meg, play \u2026\u201D", 18, 22, p.dim, Modifier.at(718, 284).width(406.dp), weight = FontWeight.Normal)
        RecentRows("Recent", recent, 330, recent.size, ::go, history::remove)
    }
}

@Composable
private fun LibraryList(rows: List<LibRow>, onPlay: (String) -> Unit) {
    val p = LocalPalette.current
    LazyColumn(Modifier.at(708, 135).size(426.dp, 608.dp)) {
        itemsIndexed(rows, key = { i, r -> if (r is LibRow.Item) "i/${r.id}" else "h$i" }) { i, r ->
            when (r) {
                is LibRow.Header -> Box(Modifier.size(426.dp, 48.dp)) {
                    Txt(r.title, 18, 22, p.dim, Modifier.at(10, 18).width(406.dp), weight = FontWeight.SemiBold)
                }
                is LibRow.Item -> Box(Modifier.size(426.dp, 76.dp).then(if (r.playable) Modifier.tap { onPlay(r.id) } else Modifier)) {
                    val fg = if (r.playable) p.text else p.dim
                    if (r.playable) Icon(Ic.Play, 22, p.sky, Modifier.at(12, 27))
                    Txt(r.title, 22, 26, fg, Modifier.at(54, if (r.subtitle.isEmpty()) 25 else 13).width(362.dp), weight = FontWeight.SemiBold)
                    if (r.subtitle.isNotEmpty()) Txt(r.subtitle, 18, 22, p.dim, Modifier.at(54, 39).width(362.dp), weight = FontWeight.Normal)
                    if (rows.getOrNull(i + 1) is LibRow.Item) Box(Modifier.at(0, 75).size(426.dp, 1.dp).background(p.hairSoft))
                }
            }
        }
    }
}

@Composable
private fun Queue(media: MediaSource, st: State<MediaState?>, counter: Boolean = true) {       // the screen's own collector, not a third one
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val list = rememberLazyListState()
    val n by remember { derivedStateOf { st.value?.queue?.size ?: 0 } }
    LiveTxt(
        { val a = list.firstVisibleItemIndex; if (n <= 1 || !counter) "" else "${a + 1}\u2013${minOf(a + 8, n)} of $n" }, 19, 21, p.dim,
        Modifier.at(924, 98).width(200.dp), align = TextAlign.End,
    )
    val queue by remember { derivedStateOf { st.value?.queue ?: emptyList() } }
    // the current track in view when it changes (a player's queue starts with what was played before it), unless the driver is
    // scrolling the list right now
    val current by remember { derivedStateOf { st.value?.index ?: 0 } }
    LaunchedEffect(current, n) { if (!list.isScrollInProgress && current in 0 until n) list.scrollToItem((current - 1).coerceAtLeast(0)) }
    LazyColumn(Modifier.at(708, 135).size(426.dp, 608.dp), state = list) {
        itemsIndexed(queue, key = { i, t -> "$i/${t.title}" }) { i, t ->
            val on by remember(i) { derivedStateOf { st.value?.index == i } }
            Box(
                Modifier.size(426.dp, 76.dp).tap { media.select(i) }.then(
                    if (on) Modifier.drawBehind {
                        drawRect(p.s2)
                        drawRect(p.accent, Offset.Zero, Size(4.dp.toPx(), size.height))
                    } else Modifier,
                ),
            ) {
                Txt((i + 1).toString().padStart(2, '0'), 20, 24, p.text, Modifier.at(10, 25), cond, FontWeight.Medium, tnum = true)
                Txt(t.title, 22, 26, p.text, Modifier.at(54, 13).width(270.dp), weight = FontWeight.SemiBold)
                Txt(t.artist, 18, 22, p.dim, Modifier.at(54, 39).width(270.dp), weight = FontWeight.Normal)
                // only the current track's length is known for a player's queue: the others show none rather than 0:00
                if (t.durationSec > 0) {
                    Txt(MediaFmt.clock(t.durationSec), 20, 24, p.text, Modifier.at(316, 25).width(100.dp), cond, FontWeight.Medium, TextAlign.End, tnum = true)
                }
                if (i < queue.size - 1) Box(Modifier.at(0, 75).size(426.dp, 1.dp).background(p.hairSoft))
            }
        }
    }
}

private const val WIDE_ALPHA = .3f
