package dev.kuntal.cockpit.voice.core

/**
 * Meg's short replies: one sentence, in the turn's language. Hindi and Hinglish turns get Hinglish in Latin script (the captions);
 * the voice reads the same text in V0 (Android TTS, hi-IN). Kept apart from the planner so the wording can be reviewed in one place.
 */
private const val SECONDS_PER_MINUTE = 60

class Replies(val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    fun opened(screen: String) = t("Opening ${screenName(screen)}.", "${screenName(screen)} khol diya.")
    fun volume(v: Int) = t("Volume $v.", "Volume $v kar diya.")
    fun muted() = t("Muted.", "Awaaz band kar di.")
    fun unmuted() = t("Sound's back on.", "Awaaz wapas chalu kar di.")
    fun confirmContact(name: String) = t("$name?", "$name?")
    fun someoneElse() = t("Someone else", "Koi aur")
    fun noPhone() = t("There's no SIM or connected phone to call from.", "Call karne ke liye koi SIM ya phone connected nahi hai.")
    /** Shown, not spoken: a tap on Meg during a phone call (the call has the microphone). */
    fun notDuringCall() = t("I can't listen during a call. Ask me again once it's over.", "Call ke dauraan main sun nahi sakti. Call ke baad poochiye.")
    fun nothingToRepeat() = t("I haven't said anything yet.", "Maine abhi tak kuch nahi bola.")
    fun callDidNotStart() = t("The call didn't go through. Is your phone connected?", "Call nahi laga. Phone connected hai?")
    fun whatMessageTo(name: String) = t("What should I say to $name?", "$name ko kya bolna hai?")
    fun hintMessage() = t("Say the message", "Message boliye")
    fun alreadyMax() = t("It's already at full volume.", "Awaaz pehle se full hai.")
    fun alreadyMin() = t("It's already as low as it goes.", "Awaaz pehle se sabse kam hai.")
    fun resetTripAsk() = t("Reset the trip meter to zero?", "Trip meter zero kar doon?")
    fun tripReset() = t("Trip meter reset.", "Trip meter zero kar diya.")
    fun louder() = t("Louder.", "Awaaz badha di.")
    fun quieter() = t("Quieter.", "Awaaz kam kar di.")
    fun media(op: MediaOp) = when (op) {
        MediaOp.Next -> t("Next song.", "Agla gaana.")
        MediaOp.Prev -> t("Previous song.", "Pichla gaana.")
        MediaOp.Pause -> t("Paused.", "Gaana rok diya.")
        MediaOp.Play -> t("Playing.", "Gaana chala diya.")
    }
    fun control(c: MediaCtl) = when (c) {
        is MediaCtl.SeekBy -> if (c.sec >= 0) t("Forward ${span(c.sec)}.", "${span(c.sec)} aage.") else t("Back ${span(-c.sec)}.", "${span(-c.sec)} peeche.")
        MediaCtl.Restart -> t("From the top.", "Shuru se chala diya.")
        is MediaCtl.Shuffle -> if (c.on) t("Shuffle on.", "Shuffle chalu.") else t("Shuffle off.", "Shuffle band.")
        is MediaCtl.Repeat -> when (c.mode) {
            Loop.One -> t("Repeating this song.", "Yeh gaana repeat pe.")
            Loop.All -> t("Repeating the playlist.", "Poori playlist repeat pe.")
            Loop.Off -> t("Repeat off.", "Repeat band.")
        }
        is MediaCtl.Like -> if (c.up) t("Liked.", "Like kar diya.") else t("Okay, thumbs down.", "Theek hai, dislike kar diya.")
    }
    private fun span(sec: Int) = if (sec >= SECONDS_PER_MINUTE && sec % SECONDS_PER_MINUTE == 0) {
        val m = sec / SECONDS_PER_MINUTE
        if (m == 1) "1 minute" else "$m minutes"
    } else "$sec seconds"
    /** YouTube opens on the search: it does not start a video on its own, so she says to tap one. */
    fun youTubeSearch(q: String) = t("Searching YouTube for $q. Tap a video to play it.", "$q YouTube pe search kiya. Video tap kijiye.")
    fun showApp(pkg: String, video: Boolean) = when {
        video -> t("Here's YouTube Music. Tap Video at the top to watch.", "YouTube Music khol diya. Upar Video tap kijiye.")
        pkg == TaskSpecs.YOUTUBE -> t("Opening YouTube.", "YouTube khol diya.")
        else -> t("Opening YouTube Music.", "YouTube Music khol diya.")
    }
    /** No player Meg can reach: nothing has played since the app started, or the cockpit is closed. */
    fun noPlayer() = t(
        "Nothing's playing that I can control. Start your music app first.",
        "Abhi koi music nahi chal raha jise main chala sakun. Pehle music app kholiye.",
    )
    /** The player did not take the control (no like button offered, nothing playing). */
    fun controlUnsupported() = t("The music app didn't let me do that.", "Music app ne yeh karne nahi diya.")
    fun navigating(place: String) = t("Starting navigation to $place.", "Chalo, $place. Navigation shuru.")
    /** The cockpit's own map searched and did not find [place]: Google Maps has the trip instead. */
    fun notOnMap(place: String) =
        t("I couldn't find $place on our map, so Google Maps is taking you there.", "$place humare map pe nahi mila, Google Maps le chalega.")
    /** No internet, so nothing was searched: the trip went to Google Maps. */
    fun offlineToGoogle(place: String) =
        t("There's no internet for our map, so Google Maps is taking you to $place.", "Internet nahi hai, isliye $place tak Google Maps le chalega.")
    /** Nothing was searched (no internet) and Google Maps did not open either. */
    fun offlineNoRoute(place: String) =
        t("There's no internet, so I couldn't look up $place, and Google Maps didn't open.",
            "Internet nahi hai, $place nahi dhoond paayi, aur Google Maps bhi nahi khula.")
    /** The map found [place] but could not work out a route: Google Maps takes the trip. */
    fun noRouteToGoogle(place: String) =
        t("I found $place, but I couldn't get a route there right now, so Google Maps is taking you.",
            "$place mil gaya, par abhi route nahi ban paya, isliye Google Maps le chalega.")
    /** The map found [place] but had no route, and Google Maps did not open either ([why]). */
    fun noRouteNoGoogle(place: String, why: String) =
        t("I found $place, but I couldn't get a route there right now. $why", "$place mil gaya, par abhi route nahi ban paya. $why")
    /** The map found nothing and handing the trip to Google Maps failed too: [why] is that failure. */
    fun notFoundNoRoute(place: String, why: String) = t("I couldn't find $place on our map. $why", "$place humare map pe nahi mila. $why")
    /** No position to search around, so nothing was looked up: the trip went to Google Maps, which finds the car itself. */
    fun noPositionToGoogle(place: String) =
        t("I couldn't look up $place here without the car's position, so Google Maps is taking you there.",
            "Gaadi ki location nahi mili, isliye $place tak Google Maps le chalega.")
    fun noPositionNoRoute(place: String) =
        t("I couldn't look up $place without the car's position, and Google Maps didn't open.",
            "Gaadi ki location nahi mili, aur Google Maps bhi nahi khula.")
    /** The map takes longer than a moment to look [place] up: said while she waits, so she is not silent. */
    fun lookingUp(place: String) = t("Looking up $place.", "$place dhoond rahi hoon.")
    /** No route yet after [MapWait]'s wait (a slow network): said instead of claiming it started; she says when it is ready. */
    fun stillLookingUp(place: String) = t(
        "Still looking up the route to $place. I'll tell you when it's ready.",
        "$place ka route abhi dhoond rahi hoon. Taiyaar hote hi bataungi.",
    )
    /** The route that took longer is there now. */
    fun routeReady(place: String) = t("The route to $place is ready. Starting navigation.", "$place ka route taiyaar hai. Navigation shuru.")
    /** The route is ready but Android kept Cockpit behind another app: a notification to tap shows it. */
    fun routeReadyTap(place: String) = t(
        "The route to $place is ready. Tap the notification to see it.",
        "$place ka route taiyaar hai. Dekhne ke liye notification pe tap kijiye.",
    )
    /** The same with notifications off for Cockpit: nothing to tap but Cockpit itself. */
    fun routeReadyBehind(place: String) = t(
        "The route to $place is ready in Cockpit, but Android won't let me bring Cockpit to the front. Open Cockpit to see it.",
        "$place ka route Cockpit mein taiyaar hai, par Android Cockpit ko aage nahi laane deta. Cockpit kholiye.",
    )
    fun stopAdded(stop: String, dest: String) = t("Added a stop for $stop on the way to $dest.", "Raste mein $stop ka stop add kar diya.")
    fun searchingNearby(q: String) = t("Looking for $q near you in Maps.", "Paas mein $q Maps pe dhoond rahi hoon.")
    fun stopRemoved() = t("Done, that stop is off the route.", "Ho gaya, woh stop route se hat gaya.")
    /** The stop could not be taken off: Google Maps is guiding, and it takes no change from outside. */
    fun stopNotRemoved() = t("I can't take a stop off Google Maps' route; you can, from its route screen.",
        "Google Maps ke route se main stop nahi hata sakti; uske route screen se hat jayega.")
    fun noStops() = t("There's no stop on the route.", "Route mein koi stop nahi hai.")
    fun noTrip() = t("There's no trip running. Tell me where to go first.", "Abhi koi trip nahi chal rahi. Pehle bataiye kahan jaana hai.")
    fun tooManyStops(max: Int) = t("This trip already has $max stops, the most Maps takes. I didn't add another.",
        "Is trip mein pehle se $max stops hain, Maps isse zyada nahi leta. Aur stop add nahi kiya.")
    /** A launcher cannot end Google Maps' navigation: she goes Home and says so, never "navigation stopped". */
    fun navEnded() = t("Navigation stopped.", "Navigation band kar diya.")
    fun searchingNearbyHere(q: String) = t("Looking for $q near you.", "Paas mein $q dhoond rahi hoon.")
    fun navStopped() = t("Back to the home screen. End navigation in Maps.", "Home screen pe aa gayi. Navigation Maps mein band kijiye.")
    /** Only asked for: whether it plays is seen after ([SongReplies]). */
    fun findingSong(q: String) = t("Finding $q on YouTube Music.", "YouTube Music pe $q dhoond rahi hoon.")
    fun calling(name: String, type: NumberType) = t("Calling $name, ${type.label().lowercase()}.",
        "$name ko ${type.label().lowercase()} pe call kar rahi hoon.")
    fun callingNumber(number: String) = t("Calling $number.", "$number pe call kar rahi hoon.")
    fun searchOpened(q: String) =
        t("I've opened a search for $q in YouTube Music. Tap a song to play it.", "$q YouTube Music mein search kiya. Gaana tap kijiye.")
    fun appClosed() = t("Cockpit is closed; open it and ask again, it works then.", "Cockpit band hai; kholke phir boliye, tab ho jayega.")
    /** Done in Cockpit, but Android keeps Cockpit behind the app in front. */
    fun appBehind() = t("Done, but Android won't let me bring Cockpit to the front. Open Cockpit to see it.",
        "Ho gaya, par Android Cockpit ko aage nahi laane deta. Dekhne ke liye Cockpit kholiye.")
    fun somethingWentWrong() = t("Sorry, something went wrong there. Please try again.", "Sorry, kuch gadbad ho gayi. Phir se boliye.")
    fun noContact(name: String) = t("I couldn't find $name in your contacts.", "$name naam ka contact nahi mila.")
    /** READ_CONTACTS was refused: the phone book reads empty, so no name can be found. */
    fun noContactsAccess() = t(
        "I can't see your contacts: Cockpit isn't allowed to read them. Allow Contacts for Cockpit in the phone's settings.",
        "Contacts dekhne ki permission nahi hai. Phone ki settings mein Cockpit ko Contacts allow kar dijiye.",
    )
    /** More than the cards show: the others can only be said by their full name. */
    fun severalContacts(n: Int, name: String) =
        if (n > Planner.MAX_CHOICES) t("I found $n people called $name. Which one? Say the full name.", "$n $name hain. Kaunse wale? Poora naam boliye.")
        else t("I found $n people called $name. Which one?", "$n $name hain. Kaunse wale?")
    fun whichOne() = t("Which one?", "Kaunsa?")
    fun whichNumber(c: Contact) = c.byType().take(2).map { it.type.label().lowercase() }.let { t("${it[0].replaceFirstChar(Char::uppercase)} or ${it[1]}?", "${it[0].replaceFirstChar(Char::uppercase)} ya ${it[1]}?") }
    fun hintPick() = t("Say “first” or “second”", "Boliye “pehla” ya “doosra”")
    fun whereTo() = t("Where to?", "Kahan chalein?")
    fun hintWhereTo() = t("Say a place, like “Indiranagar” or “the airport”", "Jagah boliye, jaise “Indiranagar” ya “airport”")
    fun emergencyAsk(number: String) = t("Shall I call $number, the emergency number?", "$number, emergency number par call karoon?")
    fun dontCall() = t("Don't call", "Mat karo")
    fun hintYesNo() = t("Say “yes” or “no”", "Boliye “haan” ya “nahi”")
    /** The message is open in the messaging app; the driver sends it with one tap. */
    fun messageReady(name: String, body: String) =
        t("Message to $name is ready: “$body” Tap send.", "$name ke liye message taiyaar hai: “$body” Send dabaiye.")
    fun hintNumber(c: Contact) = c.byType().take(2).map { it.type.label().lowercase() }.let { t("Say “${it[0]}” or “${it[1]}”",
        "Boliye “${it[0]}” ya “${it[1]}”") }
    fun okayLeftIt() = t("Okay, leaving it.", "Theek hai, rehne diya.")
    fun notSure() = t("Sorry, I'm not sure what that was for.", "Sorry, yeh kis baare mein tha?")
    fun couldntHear() = t("I couldn't hear that, so I've stopped. Say Hey Meg to try again.", "Awaaz nahi aayi, isliye ruk gayi. Phir se Hey Meg boliye.")
    fun didntCatch() = t("Sorry, I didn't catch that. Say it again?", "Sorry, samjhi nahi. Ek baar phir boliye?")
    fun offlineOnly() = t("I can only do quick commands for now: volume, songs, screens, navigation and calls.",
        "Abhi sirf quick commands: awaaz, gaane, screens, navigation aur calls.")
    fun noRecognizer() = t("I can't listen on this unit: it has no speech recogniser. Install Google speech services.",
        "Is unit pe sunne ke liye speech recogniser nahi hai.")
    /** A record that is kept for months needs a real date: the unit still thinks it is 1970. */
    fun clockNotSet() = t("The unit's clock isn't set yet, so I can't date that. Ask me again once it shows the right time.",
        "Unit ki ghadi abhi set nahi hai, isliye date nahi daal sakti. Time aa jaye toh phir boliye.")
    fun failed(what: String) = t("${what.replaceFirstChar { it.uppercase() }} didn't open on this unit; Apps on Home has everything that's here.",
        "$what is unit pe nahi khula; Home pe Apps mein sab hai.")
    /** Android kept Cockpit, in the background, from opening [what]: nothing appeared, so she does not say it did. */
    fun blocked(what: String) = t(
        "I can't open $what while Cockpit is in the background. Open Cockpit and ask me again.",
        "Cockpit background mein hai, isliye $what nahi khol paayi. Cockpit kholke phir boliye.",
    )
    /** The screen is set in Cockpit, but Android keeps Cockpit, in the background, from coming to the front. */
    fun readyBehind(screen: String) = t(
        "${screenName(screen)} is ready in Cockpit, but Android won't let me bring Cockpit to the front. Open Cockpit to see it.",
        "${screenName(screen)} Cockpit mein taiyaar hai, par Android Cockpit ko aage nahi laane deta. Cockpit kholiye.",
    )
    /** The call is not placed by itself (no call permission): the dialer is open with the number and waits for one tap. */
    fun dialerReady() = t("The dialer is open with the number. Tap Call.", "Dialer mein number daal diya hai. Call dabaiye.")
    /** An emergency number with no dialer to open here. */
    fun dialYourself(number: String) = t("I can't open the dialer here. Dial $number on your phone.",
        "Yahan dialer nahi khul raha. Phone se $number dial kijiye.")
    fun callAsked() = t("I need permission to call. Tap Allow on the screen and it rings.",
        "Call karne ki permission chahiye. Screen pe Allow dabaiye, call lag jayegi.")
    fun micAsked() = t("I need the microphone. Tap Allow on the screen.", "Mujhe microphone chahiye. Screen pe Allow dabaiye.")
    fun micInSettings() = t("I need the microphone. Switch it on under Permissions on the page I opened.",
        "Mujhe microphone chahiye. Jo page khula hai, usme Permissions mein on kar dijiye.")
    fun needsPermission(what: String) = t("I need permission for $what. Allow it once on the screen.",
        "$what ki permission chahiye. Screen pe ek baar allow kar dijiye.")

    // "settings/wake" (a page of Settings) is named as Settings in a reply about the screen
    private fun screenName(s: String) = when (s.substringBefore('/')) {
        "home" -> "Home"; "drive" -> "Drive"; "car" -> "Car"; "media" -> "Media"; "phone" -> "Phone"; "maps" -> "Maps"; "apps" -> "Apps"
        "settings" -> "Settings"; "trips" -> "Trips"; "parking" -> "Parking"; "diagnostics" -> "Diagnostics"; "sound" -> "Sound"; "radio" -> "Radio"
        "split" -> "Maps and music"
        else -> s.substringBefore('/').replaceFirstChar { it.uppercase() }
    }
}
