package dev.kuntal.cockpit.voice.android

import android.content.Context
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PrefReplies
import dev.kuntal.cockpit.voice.core.ReminderReplies
import dev.kuntal.cockpit.voice.core.PrefTable
import dev.kuntal.cockpit.voice.core.Replies

/**
 * A setting or Home's layout changed by voice (team meg): written to the stored settings directly, so it works with Cockpit behind
 * another app or closed, and READ BACK. What she says was worked out from the same change ([dev.kuntal.cockpit.voice.core.PrefPlan]);
 * when the stored settings do not show it afterwards she says so instead. A new voice also refreshes what Settings > Meg shows ([onVoice]).
 */
class PrefEffects(private val ctx: Context) {
    private val store = SettingsStore.get(ctx)
    /** Her voice was changed: the voice status is worked out afresh, as Settings' own picker does. */
    var onVoice: () -> Unit = {}

    /** Null when it took; else what to say instead. */
    fun run(e: Effect, r: Replies): String? = when (e) {
        is Effect.SetPref -> pref(e, r)
        is Effect.SetHome -> {
            val want = e.layout
            store.update { it.copy(home = want) }
            val car = store.flow.value.carData
            if (store.flow.value.home.normalised(car) == want.normalised(car)) null else PrefReplies(r.lang).didNotStick()
        }
        // team meg: reminders, kept by the app ([ReminderBook]) and said by [MegReminders]
        is Effect.Remind -> if (ReminderBook.get(ctx).add(e.atMs, e.text, e.lang)) null else ReminderReplies(r.lang).ask.notKept()
        is Effect.Unremind -> if (ReminderBook.get(ctx).remove(e.ids)) null else ReminderReplies(r.lang).ask.notKept(cancel = true)
        else -> null
    }

    private fun pref(e: Effect.SetPref, r: Replies): String? {
        val spec = PrefTable.of(e.key) ?: return PrefReplies(r.lang).unknown()
        val expected = spec.read(spec.write(store.flow.value, e.option).sanitized())
        store.update { spec.write(it, e.option) }
        if (e.key == "voice") onVoice()
        return if (spec.read(store.flow.value) == expected) null else PrefReplies(r.lang).didNotStick()
    }
}

/** The effects of [this] that are on disk before she says so ([ReminderBook]): never carried out on the main thread. */
internal val Outcome.waitsForDisk: List<Effect>
    get() = when (this) {
        is Outcome.Done -> effects
        is Outcome.Ask -> before
        else -> emptyList()
    }.filter { it is Effect.Remind || it is Effect.Unremind }

/** Carries [all] out, off the main thread, and tells what came of each. */
internal fun PrefEffects.keep(all: List<Effect>, r: Replies): Map<Effect, Did> = all.associateWith { Did.orWhy(run(it, r)) }
