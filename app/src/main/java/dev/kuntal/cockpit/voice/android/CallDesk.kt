package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.data.CallLine
import dev.kuntal.cockpit.data.CallPhase
import dev.kuntal.cockpit.data.CallTrack
import dev.kuntal.cockpit.voice.core.CallGate
import dev.kuntal.cockpit.voice.core.TaskSpecs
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
    /** Hidden for more looks than cover [CallTrack.RECENT_MS] (a call that itself hid Cockpit is seen by then), it asks this rarely. */
    internal const val HIDDEN_MS = 5_000L
    private const val RECENT_LOOKS = CallTrack.RECENT_MS / IDLE_MS

    private var track = CallTrack()
    private var still: () -> Boolean = { true }
    private val _line = MutableStateFlow<CallLine?>(null)
    val line: StateFlow<CallLine?> = _line

    /** The shell's own question for the call permission, over Cockpit: it rings the number once allowed. False: it cannot ask now. */
    var ask: ((String) -> Boolean)? = null

    /** A call was just placed: looked at now, not at the next idle look. */
    private val soon = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var inFront = false

    /** Google Maps, when it guided as the driver asked for the call. */
    internal val map = MapUnderCall()

    /** The phone took a call to [number]. */
    internal fun placed(number: String) {
        still = ComeBack.since()
        track.placed(number, SystemClock.elapsedRealtime(), inFront)
        soon.trySend(Unit)
    }

    /** Follows the phone for as long as Cockpit's screen lives, behind other apps too. [front]: Cockpit is on the screen. */
    suspend fun follow(ctx: Context, phone: () -> CallPhase = PhonePhase(ctx.applicationContext), front: () -> Boolean) {
        var hidden = 0L
        while (true) {
            val here = front()
            hidden = if (here) 0 else hidden + 1
            look(ctx, phone(), here)
            if (track.busy) delay(CALL_MS) else withTimeoutOrNull(if (hidden > RECENT_LOOKS) HIDDEN_MS else IDLE_MS) { soon.receive() }
        }
    }

    /** Cockpit is on the screen again: what the phone does is shown at once. */
    fun lookNow() { soon.trySend(Unit) }

    internal fun look(ctx: Context, phase: CallPhase, front: Boolean) {
        inFront = front
        // Anything the driver opens from Cockpit after this, by voice or touch, keeps the screen. Not renewed while that is still
        // opening: Cockpit counts as in front for a moment more, and came back over a 112 call dialled in the phone's own app.
        if (front && !track.busy && !ComeBack.opening) still = ComeBack.since()
        val now = SystemClock.elapsedRealtime()
        val step = track.at(now, phase, front)
        _line.value = track.line
        if (step == CallTrack.Step.ComeBack && still()) comeBack(ctx)
        if (map.due(now, phase, front) && UiStarts.fromBehind(ctx)) map.show(ctx)
    }

    private fun comeBack(ctx: Context) {
        // tried either way: some Android versions allow it for a few seconds after Cockpit was in front
        if (!UiStarts.fromBehind(ctx)) UiStarts.blocked.value = true
        cockpitToFront(ctx)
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

    internal fun resetForTest() { track = CallTrack(); still = { true }; inFront = false; _line.value = null; ask = null; map.drop() }
}

/**
 * A call asked for by voice while Google Maps guided in front: the phone's call screen would lie over the next turn for the whole call.
 * Once the call is up Google Maps is put back, once, unless the driver opened something meanwhile. Cockpit itself stays behind. Never
 * while a phone rings, nor for an emergency number (that one is not placed by Cockpit). Main thread.
 */
internal class MapUnderCall {
    private var still: (() -> Boolean)? = null
    private var askedAt = 0L
    private var activeAt: Long? = null

    /** The call was just placed, with Google Maps guiding and Cockpit behind it. */
    fun asked() { still = ComeBack.since(); askedAt = SystemClock.elapsedRealtime(); activeAt = null }

    fun drop() { still = null; activeAt = null }

    /** Now is the time to put the map back; true once. */
    fun due(now: Long, phase: CallPhase, front: Boolean): Boolean {
        val mine = still ?: return false
        val up = activeAt ?: now.takeIf { phase == CallPhase.Active }.also { activeAt = it }
        val over = if (up == null) now - askedAt > CallTrack.NEVER_RANG_MS else phase != CallPhase.Active
        if (front || over || !mine()) { drop(); return false }
        return (up != null && now - up >= CallTrack.SETTLE_MS).also { if (it) drop() }
    }

    fun show(ctx: Context) {
        ctx.packageManager.getLaunchIntentForPackage(TaskSpecs.GOOGLE_MAPS)?.let { AppStarts.start(ctx, it) }
    }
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
