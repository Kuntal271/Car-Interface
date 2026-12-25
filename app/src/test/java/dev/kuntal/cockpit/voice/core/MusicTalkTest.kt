package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Music by what plays now and by its own words (night M16, M18, M42, M43). */
class MusicTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))?.command
    private val song = PlayingFacts(PlayerStatus.Known, "Kesariya", "Arijit Singh", "YouTube Music", playing = true, album = "Brahmastra")
    private fun plan(c: MegCommand?, f: PlayingFacts? = song) = Planner.plan(c!!, PlanContext(Lang.En, playing = { f }))
    private fun searched(c: MegCommand?, f: PlayingFacts? = song) =
        (plan(c, f) as Outcome.Done).effects.filterIsInstance<Effect.PlayFromSearch>().single().query

    @Test fun aSearchWithAMusicWordPlays() {
        mapOf("search for old hindi songs" to "old hindi", "search for coldplay songs" to "coldplay", "find the album rockstar" to "album rockstar",
            "kesariya song dhundo" to "kesariya", "find a chill playlist" to "chill playlist")
            .forEach { (said, q) -> assertEquals(said, MegCommand.PlayMusic(q), cmd(said)) }
        mapOf("find phoenix mall" to "phoenix mall", "find a music store near me" to "music store", "find a song book shop" to "song book shop",
            "search for kesariya" to "kesariya", "petrol pump dhundo" to "petrol pump")
            .forEach { (said, q) -> assertEquals(said, MegCommand.FindNearby(q), cmd(said)) }
    }

    @Test fun onTheMediaScreenABareSearchIsASong() {
        fun on(said: String, media: Boolean = true) = MusicSearch.onMedia(LocalGrammar.parse(said)!!, said, media).command
        listOf("search for kesariya" to "kesariya", "search for arijit singh" to "arijit singh", "find coldplay" to "coldplay", "kesariya dhundo" to "kesariya")
            .forEach { (said, q) ->
                assertEquals(said, MegCommand.PlayMusic(q), on(said))
                assertEquals("$said, elsewhere", MegCommand.FindNearby(q), on(said, media = false))
            }
        listOf("find a petrol pump", "find phoenix mall", "find starbucks near me", "find coffee").forEach { assertTrue(it, on(it) is MegCommand.FindNearby) }
        assertEquals(MegCommand.PlayMusic("arijit"), on("play arijit"))
    }

    @Test fun moreLikeThisGoesByWhatPlays() {
        listOf("play more like this", "play similar songs", "start a radio from this song", "aise hi gaane bajao", "ऐसे ही गाने बजाओ", "play something like this")
            .forEach { assertEquals(it, PlayLike(Like.Similar), cmd(it)) }
        listOf("isi singer ke gaane bajao", "play more songs by this artist", "play this singer").forEach { assertEquals(it, PlayLike(Like.Artist), cmd(it)) }
        listOf("play this album", "yeh album bajao", "play the whole album").forEach { assertEquals(it, PlayLike(Like.Album), cmd(it)) }
        listOf("play this song on repeat", "ye gaana repeat pe lagao").forEach { assertEquals(it, MegCommand.Control(MediaCtl.Repeat(Loop.One)), cmd(it)) }
        assertEquals("Kesariya Arijit Singh radio", searched(PlayLike(Like.Similar)))
        assertEquals("Arijit Singh", searched(PlayLike(Like.Artist)))
        assertEquals("Brahmastra album", searched(PlayLike(Like.Album)))
        listOf("play this is america" to "this is america", "play like this" to "like this")
            .forEach { (said, q) -> assertEquals(said, MegCommand.PlayMusic(q), cmd(said)) }
    }

    @Test fun withNoTrackNothingIsSearched() {
        assertEquals("Nothing is playing right now.", (plan(PlayLike(Like.Similar), null) as Outcome.Say).says)
        assertTrue(plan(PlayLike(Like.Artist), song.copy(status = PlayerStatus.Demo)) is Outcome.Say)
        assertTrue(plan(PlayLike(Like.Similar), song.copy(ad = true)) is Outcome.Say)
        assertTrue(plan(PlayLike(Like.Album), song.copy(album = "")) is Outcome.Say)
    }

    @Test fun shuffleAndRepeatComeOffTheSearch() {
        assertEquals(PlayWith("my liked songs", MediaCtl.Shuffle(true)), cmd("shuffle my liked songs"))
        assertEquals(PlayWith("my liked songs", MediaCtl.Shuffle(true)), cmd("play my liked songs on shuffle"))
        assertEquals(PlayWith("rockstar", MediaCtl.Repeat(Loop.All)), cmd("play rockstar on repeat"))
        listOf("shuffle my music", "shuffle this playlist", "playlist shuffle karo").forEach { assertEquals(it, MegCommand.Control(MediaCtl.Shuffle(true)), cmd(it)) }
        assertEquals(MegCommand.Control(MediaCtl.Shuffle(false)), cmd("shuffle band karo"))
        assertEquals(MegCommand.PlayMusic("rockstar album"), cmd("play the album rockstar"))
        val done = plan(cmd("shuffle my liked songs")) as Outcome.Done
        assertEquals(Effect.Control(MediaCtl.Shuffle(true)), done.effects.first())
        val none = plan(cmd("shuffle my liked songs"), null) as Outcome.Done
        assertFalse("no player took it", none.effects.any { it is Effect.Control })
        assertTrue(none.says, "Say shuffle" in none.says)
    }

    @Test fun podcastsAndEpisodesAreWhatPlays() {
        fun all(op: MediaOp, vararg said: String) = said.forEach { assertEquals(it, MegCommand.Media(op), cmd(it)) }
        all(MediaOp.Next, "next episode", "play the next episode", "skip this episode")
        all(MediaOp.Prev, "previous episode")
        all(MediaOp.Pause, "pause the podcast", "stop the podcast", "podcast band karo", "podcast roko")
        all(MediaOp.Play, "play my podcast", "resume my podcast", "podcast chalao", "koi podcast chalao")
        assertEquals(MegCommand.MediaQuery(MediaAsk.What), cmd("which podcast is this"))
        assertEquals(MegCommand.PlayMusic("the cricket podcast"), cmd("play the cricket podcast"))
    }

    @Test fun aBareNumberToSkipIsSeconds() {
        mapOf("skip 30" to 30, "forward 30" to 30, "back 15" to -15, "go back thirty" to -30, "skip fifteen" to 15)
            .forEach { (said, sec) -> assertEquals(said, MegCommand.Control(MediaCtl.SeekBy(sec)), cmd(said)) }
        listOf("skip 2", "skip 2000", "back home").forEach { assertFalse(it, (cmd(it) as? MegCommand.Control)?.ctl is MediaCtl.SeekBy) }
    }
}
