package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.PlayerActions
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.Loop
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.TaskSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** YouTube Music by voice beyond play / pause / next: seek, start over, shuffle, repeat, like, the video, and YouTube itself. */
class MusicControlTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun ctl(s: String) = (cmd(s) as? MegCommand.Control)?.ctl

    @Test fun seeking() {
        assertEquals(MediaCtl.SeekBy(30), ctl("forward 30 seconds"))
        assertEquals(MediaCtl.SeekBy(30), ctl("skip ahead 30 seconds"))
        assertEquals(MediaCtl.SeekBy(30), ctl("skip ahead"))
        assertEquals(MediaCtl.SeekBy(-10), ctl("go back 10 seconds"))
        assertEquals(MediaCtl.SeekBy(-10), ctl("rewind"))
        assertEquals(MediaCtl.SeekBy(-20), ctl("rewind twenty seconds"))
        assertEquals(MediaCtl.SeekBy(60), ctl("forward 1 minute"))
        assertEquals(MediaCtl.SeekBy(30), ctl("30 second aage karo"))
        assertEquals(MediaCtl.SeekBy(-10), ctl("das second peeche"))
        assertEquals(MegCommand.Media(dev.kuntal.cockpit.voice.core.MediaOp.Prev), cmd("go back a song"))     // a song, not seconds
    }

    @Test fun startOverShuffleRepeat() {
        listOf("replay this song", "start again", "play it again", "from the beginning", "phir se chalao")
            .forEach { assertEquals(it, MediaCtl.Restart, ctl(it)) }
        assertEquals(MediaCtl.Shuffle(true), ctl("turn on shuffle"))
        assertEquals(MediaCtl.Shuffle(true), ctl("shuffle karo"))
        assertEquals(MediaCtl.Shuffle(false), ctl("shuffle off"))
        assertEquals(MediaCtl.Repeat(Loop.One), ctl("repeat this song"))
        assertEquals(MediaCtl.Repeat(Loop.One), ctl("yeh gaana repeat karo"))
        assertEquals(MediaCtl.Repeat(Loop.All), ctl("repeat the playlist"))
        assertEquals(MediaCtl.Repeat(Loop.Off), ctl("stop repeating"))
    }

    @Test fun likes() {
        listOf("like this song", "thumbs up", "add to liked songs", "yeh gaana pasand hai").forEach { assertEquals(it, MediaCtl.Like(true), ctl(it)) }
        listOf("dislike this song", "thumbs down", "I don't like this song", "yeh gaana pasand nahi").forEach { assertEquals(it, MediaCtl.Like(false), ctl(it)) }
    }

    @Test fun youTubeIsTheVideoAppAndYouTubeMusicStaysMusic() {
        assertEquals(MegCommand.PlayOnYouTube("arijit singh live"), cmd("play Arijit Singh live on YouTube"))
        assertEquals(MegCommand.PlayOnYouTube("car reviews"), cmd("search YouTube for car reviews"))
        assertEquals(MegCommand.PlayOnYouTube("kishore kumar"), cmd("YouTube pe Kishore Kumar lagao"))
        assertEquals(MegCommand.PlayOnYouTube("top gear"), cmd("top gear youtube pe dikhao"))
        assertEquals(MegCommand.PlayMusic("arijit singh"), cmd("play Arijit Singh on YouTube Music"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE), cmd("open YouTube"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC), cmd("open YouTube Music"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC), cmd("youtube music kholo"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC, video = true), cmd("show the video"))
        assertEquals(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC, video = true), cmd("video dikhao"))
        assertNull(cmd("play on youtube"))                                               // cut off: nothing to search
    }

    @Test fun playlistsAreSearches() {
        assertEquals(MegCommand.PlayMusic("my liked songs"), cmd("play my liked songs"))
        assertEquals(MegCommand.PlayMusic("my supermix"), cmd("play my supermix"))
    }

    @Test fun plannerRepliesAndEffects() {
        val ctx = PlanContext(Lang.En)
        val seek = Planner.plan(MegCommand.Control(MediaCtl.SeekBy(-60)), ctx) as Outcome.Done
        assertEquals(listOf(Effect.Control(MediaCtl.SeekBy(-60))), seek.effects)
        assertEquals("Back 1 minute.", seek.says)
        assertEquals("Forward 30 seconds.", (Planner.plan(MegCommand.Control(MediaCtl.SeekBy(30)), ctx) as Outcome.Done).says)
        val yt = Planner.plan(MegCommand.PlayOnYouTube("top gear"), ctx) as Outcome.Done
        assertEquals(listOf(Effect.YouTubeSearch("top gear")), yt.effects)
        assertEquals("Searching YouTube for Top Gear. Tap a video to play it.", yt.says)
        val video = Planner.plan(MegCommand.ShowApp(TaskSpecs.YOUTUBE_MUSIC, video = true), ctx) as Outcome.Done
        assertEquals(listOf(Effect.ShowApp(TaskSpecs.YOUTUBE_MUSIC)), video.effects)
        assertEquals("Here's YouTube Music. Tap Video at the top to watch.", video.says)
    }

    @Test fun compatSessionArgumentsAndLikeActions() {
        assertEquals(1, PlayerActions.shuffleArg(true))
        assertEquals(0, PlayerActions.shuffleArg(false))
        assertEquals(1, PlayerActions.repeatArg(RepeatMode.One))
        assertEquals(2, PlayerActions.repeatArg(RepeatMode.All))
        val offered = listOf("com.google.thumbs_down" to "Dislike", "remove_like" to "Remove like", "com.google.thumbs_up" to "Like")
        assertEquals("com.google.thumbs_up", PlayerActions.likeAction(offered, up = true))
        assertEquals("com.google.thumbs_down", PlayerActions.likeAction(offered, up = false))
        assertNull(PlayerActions.likeAction(listOf("shuffle" to "Shuffle"), up = true))
    }
}
