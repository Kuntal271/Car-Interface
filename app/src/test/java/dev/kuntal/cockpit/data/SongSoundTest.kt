package dev.kuntal.cockpit.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night M27: Cockpit's own engine sound (media + sonification) is not music; a player's music, or an unknown kind, is. */
class SongSoundTest {
    private val music = 2          // AudioAttributes.CONTENT_TYPE_MUSIC
    private val unknown = 0        // AudioAttributes.CONTENT_TYPE_UNKNOWN
    private val assistant = 16     // AudioAttributes.USAGE_ASSISTANT

    @Test fun `the engine track alone is not a song`() = assertFalse(SongSound.isSong(SongSound.USAGE_MEDIA, SongSound.CONTENT_TYPE_SONIFICATION))

    @Test fun `media music, or media of unknown content, is`() {
        assertTrue(SongSound.isSong(SongSound.USAGE_MEDIA, music))
        assertTrue(SongSound.isSong(SongSound.USAGE_MEDIA, unknown))
        assertTrue(SongSound.isSong(SongSound.USAGE_UNKNOWN, unknown))
    }

    @Test fun `her voice is not`() = assertFalse(SongSound.isSong(assistant, unknown))
}
