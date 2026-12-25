package dev.kuntal.cockpit

import dev.kuntal.cockpit.data.CarryOn
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Music carries on" as the app runs it: one play at the start, the volume capped, the music kept for the next drive. Players mocked. */
class CarryOnWatchTest {
    private var t = 0L
    private val wall = 1_800_000_000_000L

    private class Player : MediaSource {
        var plays = 0
        var touched = false
        override val state: StateFlow<MediaState?> = MutableStateFlow(MediaState(MediaKind.Streaming))
        override val driverTouched get() = touched
        override fun play() { plays++ }
        override fun pause() = Unit; override fun next() = Unit; override fun prev() = Unit; override fun seekTo(sec: Int) = Unit
        override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit; override fun cycleRepeat() = Unit
        override fun setKind(kind: MediaKind) = Unit
    }

    private class Kept(var last: CarryOn.Last?) : CarryOnWatch.Store {
        override fun read() = last
        override fun write(last: CarryOn.Last) { this.last = last }
    }

    private class Car(val player: Player) : CarryOnWatch.Feed {
        var on = true
        override val state get() = VehicleUiState(link = Link.Connected, sourceKey = Settings.GPS_KEY).takeIf { on }
        var chosen = Settings(carryOnMusic = true)
        override val settings: Settings get() = chosen
        override val media get() = player
        var looks = 0
        override var music = false
            get() { looks++; return field }
        override var inCall = false
        override var reversing = false
        override var helloFirst = false
        var level = 25
        override val volume get() = level
        override val volumeMax = 30
        override fun setVolume(level: Int) { this.level = level }
    }

    private val player = Player()
    private val car = Car(player)
    private fun watch(last: CarryOn.Last? = CarryOn.Last(true, wall - 3_600_000), kept: Kept = Kept(last)) =
        CarryOnWatch(kept, car, { t }, { wall + t })

    private fun run(w: CarryOnWatch, seconds: Int) = repeat(seconds) { w.tick(); t += 1_000 }

    @Test fun `music from the last drive plays once at the start, at no more than 60 percent`() {
        val w = watch()
        run(w, 20)
        assertEquals(1, player.plays)
        assertEquals(18, car.level)
    }

    @Test fun `with the switch off nothing plays`() {
        car.chosen = Settings()
        run(watch(), 20)
        assertEquals(0, player.plays)
    }

    @Test fun `it waits for Meg's hello and for the call to end`() {
        car.helloFirst = true; car.inCall = true
        val w = watch()
        run(w, 10)
        assertEquals(0, player.plays)
        car.helloFirst = false
        run(w, 5)
        assertEquals("still in a call", 0, player.plays)
        car.inCall = false
        run(w, 2)
        assertEquals(1, player.plays)
    }

    @Test fun `a tap on the player before it fires means never`() {
        car.helloFirst = true
        val w = watch()
        run(w, 3)
        player.touched = true; car.helloFirst = false
        run(w, 20)
        assertEquals(0, player.plays)
    }

    @Test fun `music already playing means never, and it is kept for the next drive`() {
        car.music = true
        val kept = Kept(CarryOn.Last(true, wall - 1_000))
        run(watch(kept = kept), 5)
        assertEquals(0, player.plays)
        assertTrue(kept.last!!.playing)
    }

    @Test fun `a pause by the driver is kept, so the next start plays nothing`() {
        val kept = Kept(null)
        car.music = true
        val w = watch(kept = kept)
        run(w, 3)
        car.music = false             // the driver paused it
        run(w, 3)
        assertFalse(kept.last!!.playing)
        val nextDrive = Car(Player())
        val next = CarryOnWatch(kept, nextDrive, { 0L }, { wall + 60_000 })
        repeat(20) { next.tick() }
        assertEquals(0, nextDrive.player.plays)
    }

    @Test fun `with the switch off the players are not asked every second and nothing is kept`() {
        car.chosen = Settings()
        val kept = Kept(null)
        val w = watch(kept = kept)
        w.tick()
        val before = car.looks
        run(w, 20)
        assertEquals(before, car.looks)
        assertEquals(null, kept.last)
    }
}
