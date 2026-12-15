# Meg every day

What a driver says to Meg on an ordinary day, said the way speech recognition writes it down, and the end-to-end test for each one.
The tests are in `app/src/test/java/dev/kuntal/cockpit/voice/android/MegDailyTest.kt`. Each test sends the words through
MegController with the real grammar, planner and effects. The host stands in for CockpitApp: it has a screen and a volume level, and
a player that may be missing. The map behaves like OpenMapsNavigator: it takes a destination and refuses stops. Contacts come from
ContactsContract (a Robolectric provider), and calls go through Android's TelecomManager or a started intent. Each test checks two
things: what HAPPENED, and what she SAID. When those two disagree, that is a bug.

Device states covered: the app on Home, Drive, Media, Split and Settings; the app behind another app (`inFront` false); the activity
gone, with only her service running and Android blocking screens from the background; CALL_PHONE and READ_CONTACTS granted or
refused; the cockpit map present or missing; no media session.

## The list

| # | What the driver does | Said as | What must happen |
|---|---|---|---|
| 1 | Call family | "call mom", "call mum", "mummy ko call karo" | The call is placed (TelecomManager) and she says "Calling Mom, mobile." |
| 2 | Call one number of someone | "call rahul mobile", "rahul ko office pe call karo" | That number is dialled with no "Mobile or office?" |
| 3 | A misheard name | "umm call raul" | Rahul is found, she asks "Mobile or office?", "mobile" / "office wala" dials it |
| 4 | Two people with one name | "call rahul" -> "the second one" | "I found 2 people called Rahul", the cards wait, the second is called |
| 5 | Changes their mind | "never mind" to her question, or a barge-in with "cancel" | Nobody is called |
| 6 | Pauses before the name | "call … Priya", "mummy ko … call karo" | The halves are held as unfinished and read as one sentence |
| 7 | Permissions refused | CALL_PHONE or READ_CONTACTS refused | The dialer opens and she never says "Calling"; with contacts refused she says so, not "couldn't find Mom" |
| 8 | Calls with the app closed | service only | The call still goes through the phone API; without the permission she says Android blocked it |
| 9 | Sends a message | "tell mom I'll be late", "tell mom … I'll be late", "mummy ko message karo ki …" | SMS intent with the text and "Tap send." |
| 10 | Plays music | "play arijit singh", "umm hey meg play … please", "arijit ke gaane bajao" | Play-from-search to YouTube Music with only the song as the query |
| 11 | Controls the player | "pause", "next song", "gaana badlo", "pichla gaana" | The player gets the op; with no player she says nothing is playing |
| 12 | Volume | "volume 12", "volume … 12", "volume kam karo", "volume up please", "volume 45" | The bar shows the number she says (capped at the top); with the app gone, no "Volume 12." |
| 13 | Sets a destination | "set destination Indiranagar", "hey meg set the destination" -> "Indiranagar", "set the destination to … Indiranagar" | The cockpit map routes and the split screen opens, with no Google Maps on top |
| 14 | Navigates while another app is in front, or with no map | "take me to the airport" | The route starts and the cockpit comes to the front; with no map, Google Maps navigates; if Android blocks it, she says so |
| 15 | Stops navigation | "stop navigation" | The map stops. If Google Maps has the route (place not found on our map, or a stop added), she must not say "Navigation stopped." |
| 16 | Stops and searches on the way | "add a stop at petrol pump", "find petrol pump nearby" | Maps gets the waypoint; with no trip, the cockpit map searches |
| 17 | Two things at once | "navigate to the office and call mom" | Both happen |
| 18 | Time and date | "what's the time", "aaj kya date hai" | Answered at once, offline |
| 19 | Notes | "remember I parked on level 3" -> "where did I park" | The note is kept and read back |
| 20 | The car | "how's the car", "what's due"; "how much fuel is left", "kitna petrol hai", "what's my range" | Answered from the readings and never made up. The fuel and range questions go to the chat model (GrammarHijackTest keeps them there), and the model gets the live readings |
| 21 | Screens, from every screen and from behind | "open settings", "settings kholo" | The screen opens, and the cockpit comes forward. If Android keeps it behind, she says the screen is ready |
| 22 | Cancel and barge-in | "cancel"; tapping while she talks | The turn ends silently; the new command is carried out |

Engineer B covers the chat-model path and the wake phrases, so they are only listed here. Free talk ("tell me about the moon",
"I'm sleepy yaar") and questions from her chat ("Coffee or chai?") are tested in MegTurnTest, MegBrainTest, MegControllerReplyTest
and B's chat tests. "Hey Meg" and its false wakes are tested in WakePhraseTest, WakeFalseWakeTest, WakeCheckTest and ReplyGateTest.

## What broke, and the fix

Each failure was written as a test first and fixed in voice/**.

- "call mum", "mummy ko call karo" and "mummy ko message karo" found nobody when the contact is saved as "Mom". ContactMatch now treats
  the usual words for mother and father as one name (mom, mum, mummy, maa, amma; dad, papa, daddy, abba). Tests:
  `callMumAsTheRecogniserSpellsItCallsMom`, `mummyKoCallKaroCallsMom`, `mummyKoMessageKaroOpensTheMessage`.
- "call mom mobile", "call rahul mobile" and "rahul ko office pe call karo" (the recogniser drops "on his") said "I couldn't find Mom
  Mobile". The planner now first tries the whole phrase as a name. If nothing matches, it takes a number kind said at the end
  (`SpokenNumberType.after`) and dials that number. Tests: `callMomMobileWithTheSmallWordsDroppedCallsMom`,
  `callRahulMobileDialsTheMobileWithoutAsking`, `rahulKoOfficePeCallKaroDialsTheOffice`.
- With READ_CONTACTS refused, she said "I couldn't find Mom in your contacts.". The phone book was readable all along: the app just
  wasn't allowed to read it. `PlanContext.contactsAllowed` now makes her say so. Test:
  `withoutContactsPermissionSheSaysSoNotThatMomIsMissing`.
- Hesitation words in front ("umm call raul", "umm hey meg play …") meant the command was not recognised, and it went to the chat
  model. The grammar now strips umm/um/uh/hmm/er/so in front. Tests: `callRaulAsMisheardStillCallsRahulAfterAskingWhichNumber`,
  `fillersAndHerNameInFrontAreNotPartOfTheSong`.
- "stop navigation" answered "Navigation stopped." while Google Maps kept guiding. This happened in two cases: Google Maps had taken
  a place our map could not find, or Google Maps had the route because a stop was added (only Maps takes stops). MegEffects now
  remembers when it handed a route to Google Maps. In that case she goes Home and says to end the route in Maps. Tests:
  `aPlaceTheMapCouldNotFindGoesToGoogleMapsAndStopIsNotPretended`, `aStopOnTheWayGoesToGoogleMapsAndStopNavigationSaysToEndItThere`.
- "open settings" while Cockpit was behind another app (or closed) said "Opening Settings." even though Android blocked the
  background start, so nothing appeared. Now the screen is still set for when the driver comes back, and she says it is ready in
  Cockpit. Tests: `openSettingsWhileAndroidKeepsTheCockpitBehindIsNotOpeningSettings`,
  `openSettingsWithTheAppGoneAndAndroidBlockingIsNotOpeningSettings`.
- A pause after "volume" or after "tell mom" ended the sentence, and the first half went to the chat model. Unfinished now holds
  "volume" and "set the volume" open, and also a message verb followed by a name with no text yet. Tests:
  `volumeWithAPauseBeforeTheNumberSetsIt`, `tellMomWithAPauseBeforeTheMessageWritesIt`.
- With no media session, "pause" got "I couldn't open the music player on this unit.", which sounds like the unit has no player.
  She now says nothing is playing that she can control. Test: `pauseWithNoPlayerIsNotPaused`.

## Still weak

- Without the chat ("quick commands only"), "how much fuel is left" has no answer. Only "how's the car" works offline, and it gives the
  whole car sentence. A short fuel-only answer in the grammar would serve both cases. It was tried and reverted because
  GrammarHijackTest's PM corpus keeps "how much fuel do I have left" for the model. That decision needs revisiting together with B.
- A route the cockpit map takes while Android keeps Cockpit behind another app is really started, but it is not shown. She still says
  "Starting navigation to …".
- "play" followed by a pause is taken as "resume" before the song's name arrives. This is on purpose ("play" alone is a complete
  command), but "play … Arijit" resumes the old song.
- The map's own failures (GPS off when the split screen is not showing, no route found) reach Meg only through `lost()`, a moment
  after she has said "Starting navigation". That part belongs to the maps team.
