package dev.kuntal.cockpit

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.CallPhase
import dev.kuntal.cockpit.ui.screens.CallNow
import dev.kuntal.cockpit.ui.screens.PhoneActs
import dev.kuntal.cockpit.ui.screens.PhonePage
import dev.kuntal.cockpit.ui.screens.PhoneView
import dev.kuntal.cockpit.ui.shell.AppLauncher
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.voice.android.CallDesk
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.voice.android.TaskLauncher
import dev.kuntal.cockpit.voice.android.UiStarts
import dev.kuntal.cockpit.voice.android.emergency
import dev.kuntal.cockpit.voice.android.openAppDetails
import dev.kuntal.cockpit.voice.android.said
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.PhoneIndex
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Calls made and ended from Cockpit's own screens (the Phone screen, Home's "Call ..." tiles, the status bar's chip). Every permission
 * is asked where it is needed, over Cockpit, and what was tapped goes on by itself once allowed. [ask]: Android's question, then
 * what to do with the answer.
 */
internal class PhoneHost(
    private val ctx: Context, private val tasks: TaskLauncher, private val notice: (String) -> Unit,
    private val ask: (List<String>, () -> Unit) -> Unit,
) : PhoneActs {
    override fun call(number: String) = call(number, null)

    fun call(number: String, name: String?) {
        // an emergency number only opens the dialer, whatever Cockpit may do: it asks for nothing first
        if (ReadyAccess.granted(ctx, CALL) || emergency(ctx, TaskSpecs.tel(number))) ring(number, name)
        else allow(CALLING, "Switch on Phone under Permissions to call from Cockpit") { ring(number, name) }
    }

    private fun ring(number: String, name: String?) {
        val r = Replies(Lang.En)
        val out = tasks.call(TaskSpecs.tel(number))
        notice(said(out, "the phone", r, tap = r.dialerReady()) ?: "Calling ${name ?: number}")
    }

    override fun end() = control("end") { CallDesk.end(ctx) }
    override fun answer() = control("answer") { CallDesk.answer(ctx) }

    private fun control(what: String, act: () -> Boolean) {
        fun go() { if (!act()) notice("Android won't let Cockpit $what this call. Open the phone app to do it") }
        if (CallDesk.mayControl(ctx)) go() else allow(CALLING, "Switch on Phone under Permissions to $what calls here", ::go)
    }

    override fun phoneApp() {
        if (!AppLauncher.launch(ctx, "phone")) notice(AppLauncher.notFound("phone"))
    }
    override fun allowContacts() = allow(listOf(Manifest.permission.READ_CONTACTS), "Switch on Contacts under Permissions")
    override fun allowFront() { if (!FrontAccess.openPage(ctx)) notice("No such settings page on this unit") }

    /** Android's question, then [then] once allowed; refused for good, Cockpit's own page in Android's settings, with what to switch on. */
    private fun allow(perms: List<String>, page: String, then: () -> Unit = {}) {
        val missing = perms.filter { !ReadyAccess.granted(ctx, it) }
        if (missing.any { ReadyAccess.refused(ctx, it) }) {
            if (openAppDetails(ctx)) notice(page)
            return
        }
        if (ReadyAccess.markAsked(ctx, missing)) ask(missing) { if (missing.all { ReadyAccess.granted(ctx, it) }) then() }
    }

    private companion object {
        const val CALL = Manifest.permission.CALL_PHONE
        val CALLING = listOf(CALL, Manifest.permission.ANSWER_PHONE_CALLS)
    }
}

/** The phone for as long as the shell lives: it follows calls behind other apps too, so Cockpit can come back from there. */
@Composable
internal fun rememberPhoneHost(tasks: TaskLauncher, notice: (String) -> Unit): PhoneHost {
    val ctx = LocalContext.current
    val say by rememberUpdatedState(notice)
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val question = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        ReadyAccess.answered(ctx, cancelled = it.isEmpty())
        after?.also { after = null }?.invoke()
    }
    val host = remember { PhoneHost(ctx, tasks, { say(it) }) { perms, then -> after = then; question.launch(perms.toTypedArray()) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(host) {
        val ask: (String) -> Boolean = { host.call(it); true }
        CallDesk.ask = ask
        onDispose { if (CallDesk.ask === ask) CallDesk.ask = null }
    }
    LifecycleStartEffect(host) { CallDesk.lookNow(); onStopOrDispose { } }
    LaunchedEffect(host) {
        if (!DebugHooks.snapshot) CallDesk.follow(ctx) { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
    }
    return host
}

/** The call going on, with the name the phone book has for the number Cockpit rang; null with none. */
@Composable
internal fun rememberCallNow(io: CoroutineDispatcher = Dispatchers.IO): CallNow? {
    val ctx = LocalContext.current
    val line by CallDesk.line.collectAsStateWithLifecycle()
    val number = line?.number
    var who by remember { mutableStateOf<Pair<String, String?>?>(null) }
    LaunchedEffect(number) {
        if (number != null) who = number to withContext(io) { PhoneIndex(ContactsReader.read(ctx)).nameOf(number) }
    }
    return line?.let { l -> CallNow(l.phase, l.number?.let { n -> who?.takeIf { it.first == n }?.second ?: n }) }
}

/** The Phone screen on this unit's contacts, read again whenever Cockpit comes back to the front (a permission given, a new contact). */
@Composable
internal fun PhoneRoute(host: PhoneHost, call: CallNow?, io: CoroutineDispatcher = Dispatchers.IO) {
    val ctx = LocalContext.current
    var reads by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { reads++; onPauseOrDispose { } }
    var book by remember { mutableStateOf<PhoneIndex?>(null) }
    val mayRead = remember(reads) { ContactsReader.granted(ctx) }
    LaunchedEffect(reads) { if (mayRead) book = withContext(io) { PhoneIndex(ContactsReader.read(ctx)) } }
    val covered = remember(reads) { !UiStarts.fromBehind(ctx) }
    PhonePage(PhoneView(book, mayRead, call, covered), host)
}

/** What the chip's one button does: answers a ringing phone, ends any other call. */
internal fun PhoneHost.button(call: CallNow) = if (call.phase == CallPhase.Ringing) answer() else end()
