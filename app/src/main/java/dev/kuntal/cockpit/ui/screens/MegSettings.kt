package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.config.ApiKey
import dev.kuntal.cockpit.config.ApiKeys
import dev.kuntal.cockpit.data.Built
import dev.kuntal.cockpit.data.Hearing
import dev.kuntal.cockpit.data.MemoStore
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
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.CloudVoices
import dev.kuntal.cockpit.voice.core.VoiceStatus
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.MemoryReplies
import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings > Meg, everything about her on one page: answering when called, her voice, what hears the driver, and what she says by
 * herself. Her notes and screen control open from the two buttons at the bottom.
 */
@Composable
internal fun MegPage(s: Settings, set: ((Settings) -> Settings) -> Unit, hooks: MegHooks?, go: (SettingsPage) -> Unit) = Box(Modifier.fillMaxSize()) {
    WakeRow(s, set, hooks?.wake, hooks?.retryWake ?: {})
    VoiceRow(s, set, hooks)
    // listed only once the recogniser choice is in the build, so it is never a switch that does nothing
    if (Built.HEARING) HearingRow(s, set)
    MegRows(s, set, hooks)
    PillBtn(X, MORE_Y, MORE_W, SettingsPage.Notes.label, { go(SettingsPage.Notes) }, h = MORE_H, size = 20)
    PillBtn(X + MORE_W + 12, MORE_Y, MORE_W, SettingsPage.Screen.label, { go(SettingsPage.Screen) }, h = MORE_H, size = 20)
}

/** What hears the driver. Best is the default (the owner's decision): it sends the sound of a turn over the network. */
@Composable
private fun HearingRow(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    // Looked at again while the page is open: the internet comes and goes, and the line says what is true now.
    // Only while Cockpit is on the screen: behind another app nobody reads it, and each look asks Android about the network.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(s.hearing, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { HearingStatus.look(); delay(LOOK_MS) } }
    }
    val now by HearingStatus.now.collectAsState()
    val where = if (ApiKeys.has(ApiKey.OpenRouter)) now.line else HearingNow.NoKey.line
    SettingRow(X, HEARING_Y, "Hearing", where) {
        Chips(Hearing.entries, s.hearing, { it.label }) { v -> HearingStatus.chosenAnew(); set { it.copy(hearing = v) } }
    }
}

/** Settings > Meg > Notes and reminders: the notes Meg keeps, each of which can be deleted here as well as by voice ("forget that"). */
@Composable
internal fun NotesPage(hooks: MegHooks?) = NoteList(hooks?.notes)

/**
 * Her voice: the phone's own, or an online one. Picking one says a line in it. The OpenRouter key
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
    Txt(status.line(), 18, 22, if (status.warn) p.warn else p.dim, Modifier.at(X, VOICE_Y + 66).width(708.dp), maxLines = 1)
    Box(Modifier.at(X, VOICE_Y + VOICE_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

/**
 * Answering when called: one switch for every way of calling her, and under it whether the listener runs or, if not, why (no model
 * yet, mic held by another app...), with a live mic level. Saying "Hey Meg" here shows at once what she made of it.
 */
@Composable
private fun WakeRow(s: Settings, set: ((Settings) -> Settings) -> Unit, wake: StateFlow<WakeCheck>?, retry: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val c = wake?.collectAsState()?.value ?: WakeCheck()
    val on = s.wakeByVoice
    SettingToggle(X, WAKE_Y, "Answer when called", on, { set { it.copy(wakeByVoice = !it.wakeByVoice) } }, last = true, help = CALLS)
    val y = WAKE_Y + 70
    val line = if (on) c.line() else offLine(s.carData)
    val waiting = c.status == "paused" || c.status == "loading" || c.status == "downloading"
    Txt(line, 18, 22, if (!on || c.listening) p.dim else p.warn, Modifier.at(X, y).width(500.dp), maxLines = 1)
    if (on && c.listening) {
        repeat(WakeCheck.LEVELS) { i ->
            Box(Modifier.at(X + METER_X + i * BAR_STEP, y).size(10.dp, 22.dp).background(if (i < c.level) p.cyan else p.s3))
        }
    } else if (on && !waiting) {
        // the microphone refused: "Try again" only repeated the refusal; Allow asks, or opens Cockpit's own page when Android won't (S47)
        val allow = rememberMicAsk()
        Box(Modifier.at(X + 508, y - 17).size(200.dp, 56.dp).tap(if (c.noMic) allow else retry), contentAlignment = Alignment.CenterEnd) {
            Txt(if (c.noMic) "Allow \u203A" else "Try again \u203A", 20, 24, p.text, weight = FontWeight.SemiBold, align = TextAlign.End)
        }
    }
    Box(Modifier.at(X, WAKE_Y + WAKE_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

/** The words last heard only while she listens: over a failed microphone they would hide why she is deaf. */
private fun WakeCheck.line() = if (listening) heardLine().ifEmpty { state() } else state()

private fun offLine(car: Boolean) =
    if (car) "Off: the steering-wheel key and the mic button still call her" else "Off: the mic button still calls her"

/** Every way of calling her, as one line: "Hey Meg", "Meg", ... (voice/core WakePhrase.ALL). */
private val CALLS = WakePhrase.ALL.joinToString(", ") { "\u201C${it.label}\u201D" }

@Composable
private fun MegRows(s: Settings, set: ((Settings) -> Settings) -> Unit, hooks: MegHooks?) = Box(Modifier.fillMaxSize()) {
    // Chat on with no key in the build is quick commands only: the subtitle says so instead of a plain "On" that cannot work
    // who gets her words (night round M37): the model's maker, via OpenRouter; off, screen control is its own switch
    val chatHelp = when {
        !ApiKeys.has(ApiKey.OpenRouter) -> "Commands only in this version"
        s.megChat -> "Your words go to ${MegBrain.MODEL_MAKER}'s model, via OpenRouter"
        else -> "Commands only. Screen control has its own switch"
    }
    SettingToggle(X, ROWS_Y, "Chat", s.megChat, {
        val v = !s.megChat
        set { it.copy(megChat = v) }
        hooks?.chat?.invoke(v)
    }, help = chatHelp)
    // without car data (Cockpit Lite) the start-up service reminder is all there is to say
    val alerts = if (s.carData) "Car alerts" to "Engine hot, battery, low fuel and new fault codes" else "Service reminder" to "Says once a day what is due"
    SettingToggle(X, ROWS_Y + 72, alerts.first, s.spokenAlerts, { set { it.copy(spokenAlerts = !it.spokenAlerts) } }, help = alerts.second)
    SettingToggle(X, ROWS_Y + 144, "Usual trips", s.megRoutines, { set { it.copy(megRoutines = !it.megRoutines) } },
        help = "Offers the route when you usually leave for a place")
    // third round: one warm sentence on the first drive of the day, with at most one thing she knows (data/GoodStart.kt)
    SettingToggle(X, ROWS_Y + 216, "Good start", s.goodStart, { set { it.copy(goodStart = !it.goodStart) } },
        help = "A hello on the day's first drive", last = true)
}

/** The notes Meg keeps, newest first, each with a delete button; "Forget all notes" asks for a second tap. */
@Composable
private fun NoteList(notes: MemoStore?) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    // told or forgotten by voice while the page is open, too
    val version = notes?.version?.collectAsState()?.value
    var armed by remember { mutableStateOf(false) }
    val list = remember(notes, version) { notes?.all().orEmpty() }
    // team meg: timed reminders first, one row each, above the notes (backlog 9)
    val book = ReminderBook.get(androidx.compose.ui.platform.LocalContext.current)
    val reminders by book.flow.collectAsState()
    val waiting = reminders.filter { it.saidMs == null }.sortedBy { it.atMs }
    val open = waiting.take(ROWS)
    ReminderRows(waiting, book)
    // more than one reminder: their own two-tap "Cancel all" under them, apart from the notes' "Forget all notes" (guard's review)
    val shift = if (open.isEmpty()) 0 else ROW_H * open.size + if (open.size > 1) CANCEL_ALL_H else REMINDER_GAP
    // "Tap to confirm" stands down by itself: left armed, a tap minutes later wiped every note at once
    LaunchedEffect(armed) { if (armed) { delay(CONFIRM_MS); armed = false } }
    // the page title already says "Meg's notes": a second "Notes" heading under it only repeated it
    // night round M14: a note the question is about goes with it to her online chat (and its answer to her voice)
    Txt("Kept on this unit. One you ask about may go to her online chat and voice", 18, 22, p.dim, Modifier.at(X, NOTES_Y + 14))
    if (list.isNotEmpty()) {
        PillBtn(X + 472, NOTES_Y - 2, 236, if (armed) "Tap to confirm" else "Forget all notes", {
            if (armed) { notes?.let { n -> n.delete(n.all().map { it.id }.toSet()) }; armed = false } else armed = true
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
        Box(Modifier.at(X, y).size(708.dp, 64.dp).background(p.s2, androidx.compose.foundation.shape.RoundedCornerShape(Radius.Card.dp)))
        Txt(Memory.toYou(m.text, Lang.En).replaceFirstChar { it.uppercase() }, 19, 24, p.text, Modifier.at(X + 18, y + 9).width(560.dp),
            weight = FontWeight.SemiBold, maxLines = 1)
        Txt(replies.ago(now - m.atMs).replaceFirstChar { it.uppercase() }, 17, 20, p.dim, Modifier.at(X + 18, y + 36))
        Box(Modifier.at(X + 644, y).size(64.dp).tap { notes?.delete(setOf(m.id)); armed = false }, contentAlignment = Alignment.Center) {
            Icon(Ic.Close, 22, p.dim)
        }
    }
    if (list.size > ROWS - open.size) Txt("And ${list.size - ROWS + open.size} more", 18, 22, p.dim, Modifier.at(X,
        NOTES_Y + 72 + ROW_H * ROWS + shift - ROW_H * open.size))
}

/**
 * Timed reminders, each with its time and a delete. Said while Cockpit runs; one that comes due with it closed is said at the next
 * start, and the row says so: no alarm wakes the unit for it. The first [ROWS] of [waiting]; "Cancel all" is all of them.
 */
@Composable
private fun ReminderRows(waiting: List<dev.kuntal.cockpit.voice.core.Reminder>, book: ReminderBook) {
    if (waiting.isEmpty()) return
    val open = waiting.take(ROWS)
    val p = LocalPalette.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(CONFIRM_MS); armed = false } }
    if (open.size > 1) {
        PillBtn(X + 472, NOTES_Y + 68 + ROW_H * open.size, 236, if (armed) "Tap to confirm" else "Cancel all reminders", {
            if (armed) { book.remove(waiting.map { it.id }, wait = false); armed = false } else armed = true
        }, h = 52, size = 19)
        if (waiting.size > ROWS) Txt("And ${waiting.size - ROWS} more", 18, 22, p.dim, Modifier.at(X, NOTES_Y + 83 + ROW_H * open.size))
    }
    val r = dev.kuntal.cockpit.voice.core.ReminderReplies(Lang.En)
    val zone = java.util.TimeZone.getDefault().id
    open.forEachIndexed { i, rem ->
        val y = NOTES_Y + 68 + ROW_H * i
        Box(Modifier.at(X, y).size(708.dp, 64.dp).background(p.s2, androidx.compose.foundation.shape.RoundedCornerShape(Radius.Card.dp)))
        Txt("Reminder: " + (rem.text ?: "it's time"), 19, 24, p.text, Modifier.at(X + 18, y + 9).width(560.dp), weight = FontWeight.SemiBold, maxLines = 1)
        // a missed one is no promise (qa-drive 39); every row says its day (47)
        val now = System.currentTimeMillis()
        val sub = if (rem.missed) "Missed: it was for ${r.at(rem.atMs, now, zone)}"
            else "${r.at(rem.atMs, now, zone)} · said while Cockpit is open, or when it next starts"
        // 18 px, the floor a driver reads at; a missed one in amber, the one thing on the page that asks for a look
        Txt(sub, 18, 20, if (rem.missed) p.warn else p.dim, Modifier.at(X + 18, y + 38).width(600.dp), maxLines = 1)
        Box(
            Modifier.at(X + 644, y).size(64.dp).minHit().tap(true, label = "Delete reminder") { book.remove(listOf(rem.id), wait = false) },
            contentAlignment = Alignment.Center,
        ) { Icon(Ic.Close, 22, p.text) }
    }
}

private const val X = 412
private const val WAKE_Y = 142
private const val WAKE_H = 104
private const val VOICE_Y = WAKE_Y + WAKE_H
private const val VOICE_H = 96                 // the chips, and under them the voice she really speaks with
private const val HEARING_Y = VOICE_Y + VOICE_H
private val ROWS_Y = HEARING_Y + if (Built.HEARING) 72 else 0
private val MORE_Y = ROWS_Y + 72 * 4 + 6       // under the four switches; the buttons a little lower to still fit the card
private const val MORE_H = 52
private const val MORE_W = 348
private const val NOTES_Y = 150
private const val LOOK_MS = 2_000L
private const val METER_X = 568
private const val BAR_STEP = 14
private const val ROWS = 6
private const val REMINDER_GAP = 8
private const val CANCEL_ALL_H = 64
private const val CONFIRM_MS = 4_000L
private const val ROW_H = 72

/**
 * The microphone asked for on screen; refused for good (asked before, and Android won't explain again), Cockpit's own page in
 * Android's settings. Once allowed, Meg starts on the return to the screen (MainActivity's resume watch).
 */
@Composable
private fun rememberMicAsk(): () -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { dev.kuntal.cockpit.ReadyAccess.answered(ctx, cancelled = false) }
    return {
        val mic = android.Manifest.permission.RECORD_AUDIO
        if (dev.kuntal.cockpit.ReadyAccess.refused(ctx, mic)) dev.kuntal.cockpit.voice.android.AppStarts.start(ctx, dev.kuntal.cockpit.ReadySystem.appPage(ctx))
        else if (dev.kuntal.cockpit.ReadyAccess.markAsked(ctx, listOf(mic))) ask.launch(mic)
    }
}
