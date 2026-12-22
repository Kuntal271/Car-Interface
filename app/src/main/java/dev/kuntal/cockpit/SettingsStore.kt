package dev.kuntal.cockpit

import android.content.Context
import android.content.SharedPreferences
import dev.kuntal.cockpit.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Settings persisted in SharedPreferences, exposed as a flow. One instance per process. */
class SettingsStore private constructor(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val lock = Any()
    private val state = MutableStateFlow(load(sp))
    val flow: StateFlow<Settings> = state

    /**
     * Applies [change] to the current settings and stores the result. Meg, the split launcher and the screens all write here, and
     * not always from the same thread: the read, the change, the flow and the file are one step under a lock, so two writers can
     * no longer each start from the same old value and lose the other's change, or leave the file holding a different value from
     * the screen (it used to diff against a second, later read of the flow).
     */
    fun update(change: (Settings) -> Settings) = synchronized(lock) {
        val prev = state.value
        val next = change(prev).sanitized()
        if (next == prev) return@synchronized
        state.value = next
        // only the keys that differ from the file: a slider step or a toggle used to rewrite all of them
        val stored = storedStrings(sp)
        sp.edit().apply { next.toMap().forEach { (k, v) -> if (stored[k] != v) putString(k, v) } }.apply()
    }

    companion object {
        private const val FILE = "cockpit_settings"
        @Volatile private var instance: SettingsStore? = null
        fun get(ctx: Context): SettingsStore = instance ?: synchronized(this) { instance ?: SettingsStore(ctx).also { instance = it } }

        /**
         * What the file holds, as strings. A damaged or hand-edited file can hold another type under a key (an Int port, a Boolean
         * written by an old build) or nothing readable at all: every value is read as text and [Settings.fromMap] falls back per key.
         */
        private fun storedStrings(sp: SharedPreferences): Map<String, String> =
            try { sp.all.orEmpty().mapNotNull { (k, v) -> v?.let { k to it.toString() } }.toMap() } catch (_: RuntimeException) { emptyMap() }

        private fun load(sp: SharedPreferences): Settings = Settings.fromMap(storedStrings(sp), carData = BuildConfig.CAR_DATA)
    }
}
