package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.data.Built
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.MemoStore
import dev.kuntal.cockpit.data.WakePhrases
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import dev.kuntal.cockpit.ui.components.SettingToggle
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.minHit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.voice.MegMark
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.VoiceStatus
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.MemoryReplies
import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings > Meg: whether "Hey Meg" works, her voice (an ElevenLabs voice with its key, or the phone's), and what she says by herself
 * (car alerts, usual trips). Her notes have their own page ([NotesPage]).
 */
@Composable
internal fun MegPage(s: Settings, set: ((Settings) -> Settings) -> Unit, hooks: MegHooks?) = Box(Modifier.fillMaxSize()) {
    WakeRow(hooks?.wake, hooks?.retryWake ?: {})
    VoiceRow(s, set, hooks)
    MegRows(s, set, hooks)
    Services()
}

/**
 * Settings > Wake phrases: each phrase on or off, with how often it wakes her by mistake (a short everyday word like "girl" is heard
 * in passing far more often than "Hey Meg"). Hookup: team meg's phrase table replaces [WAKE_INFO]'s entries (label and false-wake
 * note per id) and [dev.kuntal.cockpit.data.WakePhrases]' ids; the page lists whatever ids are known.
 */
@Composable
internal fun WakePage(s: Settings, set: ((Settings) -> Settings) -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val known = WakePhrases.KNOWN
    known.forEachIndexed { i, id ->
        val (label, note) = WAKE_INFO[id] ?: (id.replace('_', ' ').replaceFirstChar { it.uppercase() } to "")
        val on = id in s.wakePhrases
        SettingToggle(
            X, WAKE_LIST_Y + WAKE_ROW * i, "\u201C$label\u201D", on,
            { set { st -> st.copy(wakePhrases = if (id !in st.wakePhrases) st.wakePhrases + id else st.wakePhrases - id) } },
            help = note.ifEmpty { null }, last = i == known.lastIndex,
        )
    }
    // every phrase off is allowed, and says what is left rather than leaving her silently deaf
    val y = WAKE_LIST_Y + WAKE_ROW * known.size + 16
    val help = if (s.wakePhrases.isEmpty()) {
        if (s.carData) "No phrase wakes her now. The steering-wheel key and the mic button still call her."
        else "No phrase wakes her now. The mic button still calls her."            // Lite has no steering-wheel keys
    }
    else "She listens for the phrases that are on. One that wakes her by mistake can be turned off here."
    Txt(help, 18, 22, if (s.wakePhrases.isEmpty()) p.warn else p.dim, Modifier.at(X, y).width(708.dp), maxLines = 2)
    // Meg's ears (backlog 0): listed only once team speech's recogniser choice is in the build (Built.HEARING), so it is never a
    // switch that does nothing. Best is the default (the owner's decision): it sends the audio of a turn over the network.
    if (Built.HEARING) {
        // Looked at again while the page is open: the internet comes and goes, and the line says what is true now.
        LaunchedEffect(s.hearing) { while (true) { HearingStatus.look(); delay(LOOK_MS) } }
        val now by HearingStatus.now.collectAsState()
        val where = if (ApiKeys.has(ApiKey.ElevenLabs)) now.line else HearingNow.NoKey.line
        SettingRow(X, y + HEARING_GAP, "Hearing", where, last = true) {
            Chips(Hearing.entries, s.hearing, { it.label }) { v -> HearingStatus.chosenAnew(); set { it.copy(hearing = v) } }
        }
    }
}

/** Label and false-wake note per phrase id, from Meg's phrase table (voice/core WakePhrase.ALL). */
private val WAKE_INFO = WakePhrase.ALL.associate { it.id to (it.label to it.note) }

/** Settings > Meg's notes: the notes Meg keeps, each of which can be deleted here as well as by voice ("forget that"). */
@Composable
internal fun NotesPage(hooks: MegHooks?) = NoteList(hooks?.notes)

/**
 * Her voice: the phone's own, or an ElevenLabs voice that acts out each reply's mood. Picking one says a line in it. The ElevenLabs key
 * comes with the build (config/ApiKeys.kt); the line under the chips says which voice she really speaks with.
 */
@Composable
private fun VoiceRow(s: Settings, set: ((Settings) -> Settings) -> Unit, hooks: MegHooks?) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    LaunchedEffect(hooks, s.megVoice) { hooks?.refreshVoice?.invoke() }
    val status = hooks?.voiceStatus?.collectAsState()?.value ?: VoiceStatus(s.megVoice, hasKey = false)
    val options = listOf(CloudVoices.PHONE) + CloudVoices.ALL.map { it.key }
    Txt("Voice", 21, 26, p.text, Modifier.at(X, VOICE_Y + 23), weight = FontWeight.SemiBold)
    Row(Modifier.at(X, VOICE_Y).size(708.dp, 72.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Chips(options, s.megVoice, { k -> CloudVoices.of(k)?.name ?: "Phone" }) { v ->
            set { it.copy(megVoice = v) }
            hooks?.voice?.invoke(v)
        }
    }
    // two lines: "ElevenLabs refused the key. Copy a new one and tap the voice again" was cut off at its instruction
    Txt(status.line(), 18, 22, if (status.warn) p.warn else p.dim, Modifier.at(X, VOICE_Y + 74).width(708.dp), maxLines = 2)
    Box(Modifier.at(X, VOICE_Y + VOICE_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

/**
 * "Hey Meg": whether the listener runs and, if not, why (no model yet, mic held by another app...), a live mic level, and the words
 * it last made out. Saying "Hey Meg" here shows at once whether she heard the phrase and turned it down, or heard nothing.
 */
@Composable
private fun WakeRow(wake: StateFlow<WakeCheck>?, retry: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val c = wake?.collectAsState()?.value ?: WakeCheck()
    Txt("Hey Meg", 21, 26, p.text, Modifier.at(X, WAKE_Y + 10), weight = FontWeight.SemiBold)
    Txt(c.state(), 18, 22, if (c.listening) p.dim else p.warn, Modifier.at(X, WAKE_Y + 38).width(480.dp), maxLines = if (c.heardLine().isEmpty()) 2 else 1)
    Txt(c.heardLine(), 18, 22, p.dim, Modifier.at(X, WAKE_Y + 62).width(480.dp), maxLines = 1)
    if (c.listening) {
        // Her mark, still but for its ring and core following the mic: the same mark that answers once the phrase is heard.
        val level by rememberUpdatedState(c.level / WakeCheck.LEVELS.toFloat())
        MegMark(MegLook.Idle, Modifier.at(X + MARK_X, WAKE_Y + 23).size(48.dp), level = { level })
        repeat(WakeCheck.LEVELS) { i ->
            val lit = i < c.level
            Box(Modifier.at(X + METER_X + i * BAR_STEP, WAKE_Y + 30).size(10.dp, 34.dp)
                .background(if (lit) p.accent else p.s2, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
        }
    } else if (c.status != "paused" && c.status != "loading" && c.status != "downloading") {
        PillBtn(X + 512, WAKE_Y + 20, 196, "Try again", retry, h = 56, size = 19)
    }
    Box(Modifier.at(X, WAKE_Y + WAKE_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

@Composable
private fun MegRows(s: Settings, set: ((Settings) -> Settings) -> Unit, hooks: MegHooks?) = Box(Modifier.fillMaxSize()) {
    // Chat on with no key in the build is quick commands only: the subtitle says so instead of a plain "On" that cannot work
    val chatHelp = if (ApiKeys.has(ApiKey.OpenRouter)) "Small talk and questions; needs internet" else "Commands only in this version"
    SettingToggle(X, VOICE_Y + VOICE_H, "Chat", s.megChat, {
        val v = !s.megChat
        set { it.copy(megChat = v) }
        hooks?.chat?.invoke(v)
    }, help = chatHelp)
    // without car data (Cockpit Lite) the start-up service reminder is all there is to say
    val alerts = if (s.carData) "Car alerts" to "Engine hot, battery, low fuel and new fault codes" else "Service reminder" to "Says once a day what is due"
    SettingToggle(X, VOICE_Y + VOICE_H + 72, alerts.first, s.spokenAlerts, { set { it.copy(spokenAlerts = !it.spokenAlerts) } }, help = alerts.second)
    SettingToggle(X, VOICE_Y + VOICE_H + 144, "Usual trips", s.megRoutines, { set { it.copy(megRoutines = !it.megRoutines) } },
        help = "Offers the route when you usually leave for a place", last = true)
}

/**
 * Which cloud services this build has a key for (config/ApiKeys.kt, compiled in from .env). Read-only: keys never come from the
 * phone, and the key text is never shown, only whether there is one.
 */
@Composable
private fun Services() = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val rows = remember {
        listOf(
            Triple("OpenRouter", "Chat", ApiKeys.has(ApiKey.OpenRouter)),
            Triple("ElevenLabs", "Her voice, and Hearing on Best", ApiKeys.has(ApiKey.ElevenLabs)),
            Triple("Deepgram", "Not used", ApiKeys.has(ApiKey.Deepgram)),
        )
    }
    Txt("Services in this build", 18, 22, p.dim, Modifier.at(X, SERVICES_Y))
    rows.forEachIndexed { i, (name, use, has) ->
        val y = SERVICES_Y + 30 + SERVICE_ROW * i
        Txt(name, 19, 24, p.text, Modifier.at(X, y), weight = FontWeight.SemiBold)
        Txt(use, 18, 24, p.dim, Modifier.at(X + 162, y).width(348.dp), maxLines = 1)
        Txt(if (has) "Key in the build" else "No key", 18, 24, if (has) p.cyan else p.warn, Modifier.at(X + 508, y).width(200.dp),
            weight = FontWeight.SemiBold, align = TextAlign.End)
    }
    OverAppsRow(SERVICES_Y + 30 + SERVICE_ROW * rows.size)
}

/**
 * "Display over other apps": what lets her panel and her screen-control strip show while YouTube Music or Maps is in front. Says
 * whether it is allowed and opens Android's page for Cockpit; re-checked whenever this page comes back to the front.
 */
@Composable
private fun OverAppsRow(y: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(FrontAccess.granted(ctx)) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val check = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = FrontAccess.granted(ctx)
        }
        owner.lifecycle.addObserver(check)
        onDispose { owner.lifecycle.removeObserver(check) }
    }
    Txt("Over other apps", 19, 24, p.text, Modifier.at(X, y), weight = FontWeight.SemiBold)
    Txt("Shows her over YouTube Music, Maps", 18, 24, p.dim, Modifier.at(X + 162, y).width(348.dp), maxLines = 1)
    if (allowed) {
        Txt("Allowed", 18, 24, p.cyan, Modifier.at(X + 508, y).width(200.dp), weight = FontWeight.SemiBold, align = TextAlign.End)
    } else {
        Box(Modifier.at(X + 508, y - 16).size(200.dp, 56.dp).tap { FrontAccess.openPage(ctx) }, contentAlignment = Alignment.CenterEnd) {
            Txt("Allow \u203A", 18, 24, p.cyan, weight = FontWeight.SemiBold, align = TextAlign.End)
        }
    }
}

/** The notes Meg keeps, newest first, each with a delete button; "Forget all notes" asks for a second tap. */
@Composable
private fun NoteList(notes: MemoStore?) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    var version by remember { mutableIntStateOf(0) }
    var armed by remember { mutableStateOf(false) }
    val list = remember(notes, version) { notes?.all().orEmpty() }
    // team meg: timed reminders first, one row each, above the notes (backlog 9)
    val book = ReminderBook.get(androidx.compose.ui.platform.LocalContext.current)
    val reminders by book.flow.collectAsState()
    val open = reminders.filter { it.saidMs == null }.sortedBy { it.atMs }.take(ROWS)
    ReminderRows(open, book)
    // more than one reminder: their own two-tap "Cancel all" under them, apart from the notes' "Forget all notes" (guard's review)
    val shift = if (open.isEmpty()) 0 else ROW_H * open.size + if (open.size > 1) CANCEL_ALL_H else REMINDER_GAP
    // "Tap to confirm" stands down by itself: left armed, a tap minutes later wiped every note at once
    LaunchedEffect(armed) { if (armed) { delay(CONFIRM_MS); armed = false } }
    // the page title already says "Meg's notes": a second "Notes" heading under it only repeated it
    Txt("Kept on this unit only. Delete one here, or say \u201Cforget that\u201D", 18, 22, p.dim, Modifier.at(X, NOTES_Y + 14))
    if (list.isNotEmpty()) {
        PillBtn(X + 472, NOTES_Y - 2, 236, if (armed) "Tap to confirm" else "Forget all notes", {
            if (armed) { notes?.delete(list.map { it.id }.toSet()); version++; armed = false } else armed = true
        }, h = 56, size = 19)
    }
    if (list.isEmpty()) {
        Txt("Nothing yet. Say “remember I parked on level 3”, then ask “where did I park?”", 19, 24, p.dim,
            Modifier.at(X, NOTES_Y + 72 + shift).width(700.dp), maxLines = 2)
        return@Box
    }
    val now = System.currentTimeMillis()
    val replies = MemoryReplies(Lang.En)
    list.take(ROWS - open.size).forEachIndexed { i, m ->
        val y = NOTES_Y + 68 + shift + ROW_H * i
        Box(Modifier.at(X, y).size(708.dp, 64.dp).background(p.s2, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)))
        Txt(Memory.toYou(m.text, Lang.En).replaceFirstChar { it.uppercase() }, 19, 24, p.text, Modifier.at(X + 18, y + 9).width(560.dp),
            weight = FontWeight.SemiBold, maxLines = 1)
        Txt(replies.ago(now - m.atMs).replaceFirstChar { it.uppercase() }, 17, 20, p.dim, Modifier.at(X + 18, y + 36))
        Box(Modifier.at(X + 644, y).size(64.dp).tap { notes?.delete(setOf(m.id)); version++; armed = false }, contentAlignment = Alignment.Center) {
            Icon(Ic.Close, 22, p.dim)
        }
    }
    if (list.size > ROWS - open.size) Txt("And ${list.size - ROWS + open.size} more", 18, 22, p.dim, Modifier.at(X,
        NOTES_Y + 72 + ROW_H * ROWS + shift - ROW_H * open.size))
}

/**
 * Timed reminders, each with its time and a delete. Said while Cockpit runs; one that comes due with it closed is said at the next
 * start, and the row says so: no alarm wakes the unit for it.
 */
@Composable
private fun ReminderRows(open: List<dev.kuntal.cockpit.voice.core.Reminder>, book: ReminderBook) {
    if (open.isEmpty()) return
    val p = LocalPalette.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(CONFIRM_MS); armed = false } }
    if (open.size > 1) {
        PillBtn(X + 472, NOTES_Y + 68 + ROW_H * open.size, 236, if (armed) "Tap to confirm" else "Cancel all reminders", {
            if (armed) { book.remove(open.map { it.id }); armed = false } else armed = true
        }, h = 52, size = 19)
    }
    val r = dev.kuntal.cockpit.voice.core.ReminderReplies(Lang.En)
    val zone = java.util.TimeZone.getDefault().id
    open.forEachIndexed { i, rem ->
        val y = NOTES_Y + 68 + ROW_H * i
        Box(Modifier.at(X, y).size(708.dp, 64.dp).background(p.s2, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)))
        Txt("Reminder: " + (rem.text ?: "it's time"), 19, 24, p.text, Modifier.at(X + 18, y + 9).width(560.dp), weight = FontWeight.SemiBold, maxLines = 1)
        // a missed one is no promise (qa-drive 39); every row says its day (47)
        val now = System.currentTimeMillis()
        val sub = if (rem.missed) "Missed: it was for ${r.at(rem.atMs, now, zone)}"
            else "${r.at(rem.atMs, now, zone)} · said while Cockpit is open, or when it next starts"
        // 18 px, the floor a driver reads at; a missed one in amber, the one thing on the page that asks for a look
        Txt(sub, 18, 20, if (rem.missed) p.warn else p.dim, Modifier.at(X + 18, y + 38).width(600.dp), maxLines = 1)
        Box(
            Modifier.at(X + 644, y).size(64.dp).minHit().tap(true, label = "Delete reminder") { book.remove(listOf(rem.id)) },
            contentAlignment = Alignment.Center,
        ) { Icon(Ic.Close, 22, p.text) }
    }
}

private const val X = 412
private const val WAKE_Y = 150
private const val WAKE_H = 96
private const val VOICE_Y = WAKE_Y + WAKE_H
private const val VOICE_H = 128                 // the chips, and under them (up to two lines) the voice she really speaks with
private const val NOTES_Y = 150
private const val WAKE_LIST_Y = 150
private const val WAKE_ROW = 72
private const val HEARING_GAP = 60
private const val LOOK_MS = 2_000L
private const val SERVICES_Y = VOICE_Y + VOICE_H + 236
private const val SERVICE_ROW = 34              // four rows: the three services and "Over other apps"
private const val METER_X = 568
private const val MARK_X = 500
private const val BAR_STEP = 14
private const val ROWS = 6
private const val REMINDER_GAP = 8
private const val CANCEL_ALL_H = 64
private const val CONFIRM_MS = 4_000L
private const val ROW_H = 72
