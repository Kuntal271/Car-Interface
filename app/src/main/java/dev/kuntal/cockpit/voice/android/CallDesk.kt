package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.CallLine
import dev.kuntal.cockpit.data.CallPhase
import dev.kuntal.cockpit.data.CallTrack
import dev.kuntal.cockpit.voice.core.CallGate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone call going on, while Cockpit stays on the screen: [CallTrack] decides, this looks at the phone and brings Cockpit back over
 * the phone's own call screen. [line] is what the shell shows (its call chip and the Phone screen), with End and Answer. Main thread.
 */
object CallDesk {
    private const val IDLE_MS = 1_000L
    private const val CALL_MS = 250L

    private var track = CallTrack()
    private var still: () -> Boolean = { true }
    private val _line = MutableStateFlow<CallLine?>(null)
    val line: StateFlow<CallLine?> = _line

    /** The shell's own question for the call permission, over Cockpit: it rings the number once allowed. False: it cannot ask now. */
    var ask: ((String) -> Boolean)? = null

    /** A call was just placed: looked at now, not at the next idle look. */
    private val soon = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var inFront = false

    /** The phone took a call to [number]. */
    internal fun placed(number: String) {
        still = ComeBack.since()
        track.placed(number, SystemClock.elapsedRealtime(), inFront)
        soon.trySend(Unit)
    }

    /** Follows the phone for as long as Cockpit's screen lives, behind other apps too. [front]: Cockpit is on the screen. */
    suspend fun follow(ctx: Context, front: () -> Boolean) {
        val phone = PhonePhase(ctx.applicationContext)
        while (true) {
            look(ctx, phone(), front())
            if (track.busy) delay(CALL_MS) else withTimeoutOrNull(IDLE_MS) { soon.receive() }
        }
    }

    internal fun look(ctx: Context, phase: CallPhase, front: Boolean) {
        inFront = front
        // Anything the driver opens from Cockpit after this, by voice or touch, keeps the screen. Not renewed while that is still
        // opening: Cockpit counts as in front for a moment more, and came back over a 112 call dialled in the phone's own app.
        if (front && !track.busy && !ComeBack.opening) still = ComeBack.since()
        val step = track.at(SystemClock.elapsedRealtime(), phase, front)
        _line.value = track.line
        if (step == CallTrack.Step.ComeBack && still()) comeBack(ctx)
    }

    private fun comeBack(ctx: Context) {
        // tried either way: some Android versions allow it for a few seconds after Cockpit was in front
        if (!UiStarts.fromBehind(ctx)) UiStarts.blocked.value = true
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { ctx.applicationContext.startActivity(i) }
    }

    fun mayControl(ctx: Context): Boolean = ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    /** Hangs up, or declines a ringing phone. False: Android or the phone did not let Cockpit. */
    @Suppress("DEPRECATION")          // its replacement is only for the phone's own calling app, which Cockpit is not
    fun end(ctx: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && try {
        ctx.getSystemService(TelecomManager::class.java)?.endCall() == true
    } catch (_: SecurityException) {
        false                                          // the permission was taken back
    }

    @Suppress("DEPRECATION")          // as [end]
    fun answer(ctx: Context): Boolean = try {
        ctx.getSystemService(TelecomManager::class.java)?.acceptRingingCall() != null
    } catch (_: SecurityException) {
        false
    }

    /**
     * The call's sound already goes somewhere hands-free: the car over Bluetooth, or a headset. Without one the call starts on the
     * phone's loudspeaker, since the phone's own Speaker button is behind Cockpit.
     */
    internal fun handsFree(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any { it.type in HANDS_FREE }
    }.getOrDefault(true)

    private val HANDS_FREE = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    internal fun resetForTest() { track = CallTrack(); still = { true }; inFront = false; _line.value = null; ask = null }
}

/** Ringing or in a call, from the same two signs as [PhoneCalls]. */
private class PhonePhase(ctx: Context) : () -> CallPhase {
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val telephony = ctx.getSystemService(TelephonyManager::class.java)

    override fun invoke(): CallPhase {
        @Suppress("DEPRECATION")      // as PhoneCalls: this app targets 30
        val state = runCatching { telephony?.callState }.getOrNull() ?: 0
        return CallGate.phase(audio?.mode ?: 0, state)
    }
}
