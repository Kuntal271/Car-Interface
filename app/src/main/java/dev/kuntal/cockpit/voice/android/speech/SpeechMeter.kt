package dev.kuntal.cockpit.voice.android.speech

import android.content.Context
import dev.kuntal.cockpit.voice.core.speech.SpeechBudget
import java.util.TimeZone

/** Keeps today's [SpeechBudget] over restarts: a number and a day, never a word or a sound. Any thread. */
class SpeechMeter(ctx: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val store = ctx.applicationContext.getSharedPreferences("meg_ears", Context.MODE_PRIVATE)
    private var budget = SpeechBudget(store.getLong(DAY, 0), store.getLong(SENT, 0))
    /** The day where the car is: "until tomorrow" means midnight there, not in Greenwich. */
    private val today: Long get() = now().let { (it + TimeZone.getDefault().getOffset(it)) / DAY_LENGTH_MS }

    @Synchronized fun left(): Boolean = budget.left(today)

    @Synchronized fun sent(ms: Int) {
        budget = budget.plus(today, ms)
        store.edit().putLong(DAY, budget.day).putLong(SENT, budget.sentMs).apply()
    }

    private companion object {
        const val DAY = "day"
        const val SENT = "sentMs"
        const val DAY_LENGTH_MS = 86_400_000L
    }
}
