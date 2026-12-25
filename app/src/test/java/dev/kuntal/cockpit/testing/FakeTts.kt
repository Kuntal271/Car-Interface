package dev.kuntal.cockpit.testing

import android.os.Bundle
import android.speech.tts.TextToSpeech
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

/** A speech engine that starts, takes a line and ends it only when the test says so: a line still sounding, one that never starts, one that refuses. */
@Implements(TextToSpeech::class)
class FakeTts : ShadowTextToSpeech() {
    val said = mutableListOf<String>()
    private val ids = mutableListOf<String>()
    val languages = mutableListOf<Locale>()
    /** As Android answers once the engine's app was updated or stopped. */
    var refuses = false

    init { built += this }

    fun starts(ok: Boolean = true) = onInitListener.onInit(if (ok) TextToSpeech.SUCCESS else TextToSpeech.ERROR)

    /** The [n]th line it was given has been heard (the last one by default). */
    fun ends(n: Int = ids.lastIndex) = utteranceProgressListener.onDone(ids[n])

    @Implementation
    override fun speak(text: CharSequence, queueMode: Int, params: Bundle?, utteranceId: String): Int {
        if (refuses) return TextToSpeech.ERROR
        said += text.toString()
        ids += utteranceId
        return TextToSpeech.SUCCESS
    }

    @Implementation
    override fun setLanguage(loc: Locale): Int { languages += loc; return TextToSpeech.LANG_COUNTRY_AVAILABLE }

    companion object {
        /** Every engine built since the test's own clear(), oldest first. */
        val built = mutableListOf<FakeTts>()
    }
}
