package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.Hosted
import dev.kuntal.cockpit.ui.screens.StandbyScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.TimeZone

/**
 * After a sleep the clocks say the time it is, at once, not the time the unit fell asleep. The wall clock is moved here by moving the
 * zone without telling anyone, as a sleep does: the minute timer (real time) has most of its minute still to go.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClockNowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val before = TimeZone.getDefault()
    private var host: Hosted? = null
    private val car = mutableStateOf(VehicleUiState())
    private val canbox = mutableStateOf<CanboxState?>(null)

    @Before fun bed() = TimeZone.setDefault(TimeZone.getTimeZone("GMT+01:00"))
    @After fun end() { host?.finish(); TimeZone.setDefault(before) }

    private fun sleepsTillMorning() = TimeZone.setDefault(TimeZone.getTimeZone("GMT+08:00"))
    private fun hour() = Fmt.clock(LocalDateTime.now().hour, 0, Settings().clock).substringBefore(':')

    private val screen = mutableIntStateOf(7)
    private fun bar() = Hosted { DesignCanvas { StatusBar(car, screen) } }.also { host = it }
    private fun standby() = Hosted { DesignCanvas { StandbyScreen(car, canbox, null) {} } }.also { host = it }
    private fun Hosted.showsNow() = assertTrue("it is ${hour()}: ${texts()}", texts().any { it == hour() || it.startsWith(hour() + ":") })

    private fun wakesBy(show: () -> Hosted, wake: Hosted.() -> Unit) {
        val h = show()
        h.showsNow()
        sleepsTillMorning(); h.wake(); h.idle()
        h.showsNow()
        h.finish(); host = null; bed()
    }

    @Test fun theStatusBarIsRightAtOnceAfterASleep() {
        wakesBy(::bar) { app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK)) }
        wakesBy(::bar) { app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)) }
        wakesBy(::bar) { leave(); comeBack() }
    }

    @Test fun soIsStandby() {
        wakesBy(::standby) { app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK)) }
        wakesBy(::standby) { app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)) }
        wakesBy(::standby) { app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED)) }        // the network set the clock: it had no ear for it
        wakesBy(::standby) { leave(); comeBack() }
    }

    @Test fun theDaysLookChangesWithTheScreenOrOnAReturnNeverAtMidnight() {
        val night = LocalDateTime.of(2026, 12, 24, 23, 59)
        val now = mutableStateOf(night)
        var screen by mutableStateOf(Dest.Drive)
        var day: LocalDate? = null
        val h = Hosted { day = rememberLookDay(screen, now) }.also { host = it }
        now.value = night.plusMinutes(2); h.idle()
        assertEquals("the same colours past midnight on a night drive", night.toLocalDate(), day)
        screen = Dest.Home; h.idle()
        assertEquals("another screen: the new day's", night.toLocalDate().plusDays(1), day)
        h.leave(); now.value = night.plusDays(3); h.comeBack()
        assertEquals("back the next days", night.toLocalDate().plusDays(3), day)
    }

    @Test fun aUnitThatStartsWithoutTheTimeGetsTodaysLookOnceTheClockIsSet() {
        val now = mutableStateOf(LocalDateTime.of(1970, 1, 1, 5, 30))
        var day: LocalDate? = null
        val h = Hosted { day = rememberLookDay(Dest.Home, now) }.also { host = it }
        now.value = LocalDateTime.of(2026, 12, 24, 19, 0); h.idle()
        assertEquals(LocalDate.of(2026, 12, 24), day)
    }
}
