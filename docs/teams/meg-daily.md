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

## Screen control (ADR-0016)

These tasks are driven by recorded screens: JSON trees in `app/src/test/resources/screens/`, with invented names only. The tests
are in two places:
- `app/src/test/java/dev/kuntal/cockpit/voice/core/ScreenLoopTest.kt`: the loop, with a fake ScreenHands that moves between the
  recorded screens, and a scripted step model and driver.
- `voice/android/MegScreenTurnTest.kt`: whole Meg turns through MegController, with fake ears, voice and chat.

Each test checks two things: what reached the screen, and what she said.

| # | What the driver does | Said as | What must happen |
|---|---|---|---|
| S1 | Replies in WhatsApp | "yaar Rahul ko whatsapp pe reply kar do ki running late hoon" | She says "Haan, WhatsApp mein karti hoon." and the turn ends. The run opens the chat and types the text. Before Send she asks "Rahul ko 'running late' bhej doon?" as a turn of its own. After "haan bhej do" it is sent and she says it is done. |
| S2 | Says no before Send | "no don't" to her question | Send never reaches the screen. She says "Okay, I didn't." |
| S3 | Stops a run | "Hey Meg" … "Meg stop", "ruko", "bas", "bas karo" | The wake word works during the run. She says "Stopping." The act the model was choosing is not carried out. She says how far she got. |
| S4 | Plays a song in YouTube Music | "in YouTube Music: play tum hi ho" | Search, type, tap the song. Nothing is final, so she asks nothing. |
| S5 | Asks about the map | "kitna time bacha hai maps mein" | One look at Maps goes to her chat, which answers "about 18 minutes" from the screen. Nothing is tapped. A map screen gets a picture as well. |
| S6 | Switches Bluetooth on | "turn on bluetooth" (on screen) | The run taps through Settings to the switch. It counts as done only when the switch shows on. |
| S7 | The model says done when it is not | the switch still shows off | She never says it is done. She says what the screen shows. |
| S8 | Banking app | a run that meets the bank app, or launches it | She stays out: "I stay out of Bank, it's on your blocked list." Nothing is touched. |
| S9 | Login | a password field | Nothing is typed into it, and its label and value never leave the unit. She says the driver has to do that part. |
| S10 | Touches the screen mid-run | | The run stops at once and hands the screen back. She says what was done before. |
| S11 | Parked-only setting while driving | at 40 km/h | One line: "I only work the screen when we're parked…" Nothing is touched. |
| S12 | No accessibility service, no key, or offline | | One line saying why, and that nothing was done. |
| S13 | Asks about Cockpit itself | "which theme is on", "what's on this screen" with Cockpit in front | She answers from the facts she is given about Cockpit's open screen and settings. No accessibility service is needed. |

## Streamed replies

The tests are in `voice/android/MegStreamTurnTest.kt`. They run whole MegController turns, with a brain that streams through the
real StreamHold in 4-character pieces, the way OpenRouter sends them.

| # | What the driver does | Said as | What must happen |
|---|---|---|---|
| R1 | Asks for a joke | "ek joke sunao yaar" | Her first sentence is said while the model is still writing, and the caption shows it. The rest follows sentence by sentence on the same voice. Everything she says is the whole joke, nothing more and nothing twice. |
| R2 | A long answer, then cuts in | "tell me a long story", then the key or a tap mid-sentence, then "Meg stop" | Silence at once: the voice stops and the stream is cut. Nothing of the old reply is said afterwards, and the turn closes. |
| R3 | The network drops mid-reply | "monsoon kab aata hai bangalore mein" | She finishes the sentence she was saying, then says "Sorry, line kat gayi." There is no silence and no "I can't reach my chat". |
| R4 | Asks for something she acts on | "bahut loud hai yaar" | "Let me soften the cabin for you, yaar." is said early. The claim "I'm lowering the volume" waits until the volume really went down, and nothing is said twice. |
| R5 | A claim with no act | "thoda dheere karo na", when the model claims "maine volume kam kar diya" with no act call | The claim is never said early. |

## The fuel question, with and without her chat

The tests are in `MegDailyTest`, through MegController with the real grammar and planner. The car reads 23 % fuel and 140 km of
range, or has no adapter.

| # | What the driver does | Said as | What must happen |
|---|---|---|---|
| F1 | Asks about fuel in airplane mode | "umm petrol kitna bacha hai" | "Petrol 23 percent, lagbhag 140 km bacha." It comes from the grammar, and nothing goes to the chat. |
| F2 | Asks a follow-up offline | "can I make it to Mysore without filling up" | The chat is tried and cannot be reached, so she says the reading she has: "Fuel 23 percent, about 140 km left." |
| F3 | Chat is set to "quick commands only" | "enough petrol to reach Pune" | The fuel reading, and nothing goes to the chat. A joke still gets the quick-commands line. |
| F4 | Asks a follow-up online | "kya Pune tak pahunch jayenge" | The model answers, with "Fuel 23%, about 140 km of range." in its facts. |
| F5 | Asks with no adapter | "fuel kitna hai" | "Abhi fuel level nahi padh sakti: OBD adapter connected nahi hai." With the adapter but no fuel reading: "The car isn't reporting its fuel level right now." |
| F6 | Has miles set in Settings | "how much fuel left" | "Fuel 23 percent, about 85 miles left." |

## Every setting and Home's layout by voice

The tests are in `MegSettingsDailyTest`, through MegController, with the real grammar, planner and effects writing to the real
SettingsStore. The chat cannot be reached throughout. What she says is read back from the stored settings.

| # | What the driver does | Said as | What must happen |
|---|---|---|---|
| P1 | Switches units | "umm switch to miles" | Speed is stored in mph, and she says "Speed is now in miles." Said again: "Speed is already in miles." |
| P2 | Turns the chat off, then asks | "chat band karo", "is chat on", "turn on chat" | "Chat ab off hai." The setting is stored off. Asked: "Chat is off." Then back on. |
| P3 | Changes the clock and standby | "make the clock 12 hour", "what is the clock set to", "standby 10 minutes", "standby band karo" | Each is stored and said back, and the question answers from the store. |
| P4 | Changes her voice | "use the phone voice" | Her voice is stored as the phone's, and the voice status is refreshed as in Settings. |
| P5 | Changes the wake phrases | "turn on/off the hey girl wake word", "turn off the meg wake word" | Each is stored. A phrase that is already off gets "already off". Turning the last one off is allowed, and she says the key and the mic button still call her. |
| P6 | Edits Home's shortcuts | "remove Trips from Home", "put trips on home", "reset home", "home screen reset karo" | She says what took the slot, or what it replaced. Reset brings back the original layout, and asked again she says it already has it. |
| P7 | Swaps a tile | "replace Radio with Last trip on Home" | "Last trip is on Home now, in place of Radio." |
| P8 | Changes a car setting in Cockpit Lite | "engine sound V8" (PrefPlanTest) | She says Cockpit Lite doesn't read the car, and nothing is changed. |
| P9 | Says a setting the way people say it | "stop telling me car warnings", "show speed in miles", "make redline five thousand five hundred", "raise the redline a bit", "redline thoda kam karo", "don't open videos in a window" (MegSettingsDailyTest.settingsSaidAnyWayAreUnderstood) | Each changes its setting and says the new value; a step moves from where it is; "don't" turns it off. |
| P10 | Asks her to say it again | "volume 12", then "say that again", "phir se bolo" (MegDailyTest.sayThatAgain*) | Her last words again, word for word; the volume is not set twice. During a question she asks it again. |
| P11 | A drive is saved while she asks "Delete your last trip?" | "delete my last trip", a drive ends, "yes" (MonkeyDeleteRecordTest) | The trip she asked about goes, not the new one. |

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

- A route the cockpit map takes while Android keeps Cockpit behind another app is really started, but it is not shown. She still says
  "Starting navigation to …".
- "play" followed by a pause is taken as "resume" before the song's name arrives. This is on purpose ("play" alone is a complete
  command), but "play … Arijit" resumes the old song.
- The map's own failures (GPS off when the split screen is not showing, no route found) reach Meg only through `lost()`, a moment
  after she has said "Starting navigation". That part belongs to the maps team.

## Timed reminders (backlog 9)

| # | The driver | Says (as recognition writes it) | Expected |
|---|---|---|---|
| R1 | Sets one and hears it | "remind me in 20 minutes to call Rahul", then it comes due (MegRemindersTest.setThenSaidWhenDueThenSnoozed) | "In 20 minutes, at 3:45 pm, I'll remind you: call rahul." Then, when due: "You asked me to remind you: call rahul." |
| R2 | Snoozes it | "10 minute baad phir" right after (same test) | A new reminder 10 minutes on, said with its time. |
| R3 | Never over a call or a turn | due during a call (MegRemindersTest.neverOverATurnOrACall) | Waits, then says it once she is free. |
| R4 | Lists and cancels | "remind me at 6 to pick up the cake", "what are my reminders", "cancel the reminder", "cancel the cake one" (MegRemindersTest.listedAndCancelled) | Lists both with times; asks which; cancels the cake one only. |
| R5 | One came due while Cockpit was off | the next start (MegRemindersTest.aRestartSaysWhatCameDueWhileOffAndDropsTheVeryLate) | "At 2:10 pm you asked me to remind you: ..."; one over 12 h old is not said, and shows as missed. |
| R6 | No time said | "remind me to call Rahul" (MegRemindersTest.noTimeAsksWhen) | "When?", once; "in 10 minutes" sets it. |
