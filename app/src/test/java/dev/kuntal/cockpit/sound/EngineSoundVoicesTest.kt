package dev.kuntal.cockpit.sound

import android.media.AudioTrack
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioTrack
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** The engine sound lowers itself under Meg and the turn prompts and is silent in a call, on the one track it has. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [EngineSoundVoicesTest.Track::class])
class EngineSoundVoicesTest {
    @Implements(AudioTrack::class)
    class Track : ShadowAudioTrack() {
        @Volatile var level = 1f
        init { tracks += this }
        @Implementation fun setVolume(gain: Float): Int { level = gain; return AudioTrack.SUCCESS }
    }

    @Volatile private var voice = false
    @Volatile private var call = false
    private val states = MutableStateFlow(reading(1_000))

    private fun reading(ts: Long) = VehicleUiState(VehicleSample(ts, rpm = 2_000.0), Link.Connected)

    private fun levelBecomes(want: Float) {
        val until = System.nanoTime() + 10_000_000_000L
        var ts = states.value.sample!!.tsMs
        while (tracks.lastOrNull()?.level != want && System.nanoTime() < until) {
            Thread.sleep(10)
            ShadowSystemClock.advanceBy(Duration.ofMillis(20))
            states.value = reading(++ts)                       // the readings go on coming, in a call too
        }
        assertEquals(want, tracks.last().level)
    }

    @Test fun itMakesRoomForAVoiceAndForACall() {
        tracks.clear()
        val player = EngineSoundPlayer(voices = { voice }, inCall = { call })
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        scope.launch { player.run(MutableStateFlow(Settings(engineStyle = EngineStyle.V8)), states) }
        try {
            levelBecomes(1f)
            voice = true
            levelBecomes(0.35f)
            call = true
            levelBecomes(0f)
            voice = false; call = false
            levelBecomes(1f)
            assertEquals("a call opens no second track", 1, tracks.size)
        } finally {
            player.close(); scope.cancel()
        }
    }

    private companion object { val tracks = CopyOnWriteArrayList<Track>() }
}
