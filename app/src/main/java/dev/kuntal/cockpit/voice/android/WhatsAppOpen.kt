package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.WhatsApp
import dev.kuntal.cockpit.voice.core.WhatsAppChat
import dev.kuntal.cockpit.voice.core.WhatsAppReplies

private const val INDIA = "IN"

/** The country of the phone's own numbers, from its SIM and then its network; India when neither says. Needs no permission. */
private fun country(ctx: Context): String = runCatching {
    val tm = ctx.getSystemService(TelephonyManager::class.java)
    listOf(tm?.simCountryIso, tm?.networkCountryIso).firstOrNull { !it.isNullOrBlank() }?.uppercase()
}.getOrNull() ?: INDIA

/**
 * Opens the chat with the words typed; the driver taps Send. WhatsApp's own link and its package, both: no browser can take it, so the
 * number and the message are seen by WhatsApp alone, and nothing else is tried when it does not open.
 */
internal fun TaskLauncher.whatsApp(ctx: Context, e: WhatsAppChat, r: Replies): Did {
    val from = country(ctx)
    val number = PhoneNumberUtils.formatNumberToE164(e.number, from)?.filter(Char::isDigit) ?: WhatsApp.digits(e.number, indian = from == INDIA)
        ?: return Did.Failed(WhatsAppReplies(r.lang).badNumber())
    if (!mayStartUi) return handed(Handoff.Blocked, "WhatsApp", r)
    val link = Uri.parse("whatsapp://send?phone=$number&text=" + Uri.encode(e.body))
    return handed(if (start(Intent(Intent.ACTION_VIEW, link).setPackage(e.pkg))) Handoff.Done else Handoff.NoApp, "WhatsApp", r)
}
