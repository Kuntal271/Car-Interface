# Team meg: report

Area: Meg, the voice assistant (`voice/**`, `MegCar.kt`, `MegRoutines.kt`, voice tests, `docs/VOICE.md`). Branch `claude/team-meg`.

How the team ran: a PM (journeys, a 59-request corpus, a live baseline against the model), a QA breaker + architect (turn
lifecycle audit), an architect (fresh-eyes review of the whole diff), three engineers in their own worktrees (grammar hijacks, wake
phrases, the animation, the last doubling as designer with screenshot review) and me as lead engineer on the harness and the
turn controller. Three rounds of break -> fix -> review; every break below has its test.

## What broke, and the test that pins it

### A turn could get stuck or say the wrong thing (`voice/android/MegTurnTest.kt`, Robolectric with fake parts)

| Break | Test |
|---|---|
| A recogniser that never calls back left the layer on "Listening" forever and "Hey Meg" paused | `aRecogniserThatNeverAnswersEndsTheTurnAndHeyMegListensAgain` |
| A voice that never says it finished left "Speaking" up, music ducked, wake word deaf | `aVoiceThatNeverFinishesStillEndsTheTurn` |
| An answer that never came back left "Working" up | `anAnswerThatNeverComesEndsTheTurn` |
| A barge-in after a chat question waited up to 9 s behind the stale network call (one shared thread) | `aSlowChatAnswerNeverHoldsUpTheNextCommand` |
| "Hey Meg" was deaf for the 2.5 s caption linger after every reply | `heyMegListensAgainAsSoonAsSheStopsTalkingNotAfterTheCaption` |
| A false wake with no chat key read the key instructions aloud; a failed recogniser said "I couldn't hear you" out of the blue | `aWakeByVoiceWithNoChatKeyStaysQuiet`, `aWakeByVoiceWhoseRecogniserFailsStaysQuiet` |
| The answer cards vanished the moment she started listening for "the second one"; tapping a card closed Meg | `theCardsStayWhileSheWaitsForTheAnswer`, `tappingACardAnswersWithIt` |
| Passenger talk re-asked the same yes/no question forever | `talkThatIsNoAnswerDoesNotLoopTheQuestion` |
| The wake mic stayed open through phone calls (competes with hands-free audio) | `aCallMidTurnEndsItAndHeyMegWaitsForTheCallToEnd`, `aCallWhileSheIsIdleTakesTheWakeMicAndGivesItBack` |
| After the service's `shutdown()` the layer state survived and `arm()` never armed again | `afterShutdownTheServiceCanArmHerAgain` |
| Radio talk kept a chat going forever (every reply reopened the mic) | `chatFollowUpsStopAfterAFew`, `aChainOfHerQuestionsAlwaysEnds` |
| Stock lines ("I can't reach my chat") went into the model's history as her own words | `herStockLinesAreNotTakenForHerOwnWords` |

Also fixed with tests in `SpeechInput`/`MegSpeaker`/`CloudSpeech` reviewed by the architect: a late recogniser error after a result
closed a turn whose command was running (one result per listen now); a quick barge-in got "recogniser busy" and said "couldn't
hear" (retried once); one failed TTS start left her mute until a restart (engine rebuilt); a network stall mid-sentence made the
phone voice repeat the sentence from the top; an `AudioTrack` exception on a bare thread could crash the launcher; `shutdown()`
mid-sentence left the music ducked; the cloud voice's onDone could fire twice.

### She said what did not happen (`MegTurnTest`, `MegBrainTest`, live `MegBenchTest`)

| Break | Test |
|---|---|
| The model's words were written before the planner ran and spoken as if true ("Calling Rahul!" with no Rahul) | `aReportGoesBackToHerSoSheSaysWhatReallyHappened`, `sheTellsWhatReallyHappened` |
| A phrase the grammar did not know ("turn on the AC") was dropped silently while her words claimed it | `whatTheCarCannotDoIsSaidNotPretended`, `aCommandTheGrammarDoesNotKnowIsToldEvenWhenAnotherWorked` |
| One failed effect stopped the rest of a several-part request | reviewed fix in `MegController.done` (all effects run) |
| "Remind me to buy milk": "Got it, I'll remember" with no note kept (live bench, rows i05/i06) | bench + persona rule |
| The model copied a form's note into the command ("check the car (fuel, range, ...)") and it parsed as nothing | `everyFormTheModelIsShownParsesToItself` |
| Chinese characters and Devanagari vowel signs reached the voice; the model's reasoning ("[Hinglish? The driver used...") was spoken | `otherScriptsAndThinkingAloudAreNeverSpoken` |

### The grammar grabbed what was not its (`GrammarHijackTest`, `ClockAndPassTest`)

- "ek joke sunao", "kahani sunao" played songs called "ek joke"; "AC chala do" played a song called "AC" (`switchingOnAPartOfTheCarIsNeverASong`).
- "message Mom saying I'm on my way" texted "Saying I'm on my way."; "text my wife that ..." lost the contact.
- "find parking nearby" parsed as nothing ("parking" is a screen name); two-part Hinglish requests mis-split.
- **Owner's bug:** "what's the time", "aaj kya date hai" got "I can only do quick commands" (a loose note question with no note).
  Now time and date are answered by the grammar offline, and any other "what's the ..." with no note, a bare "yes" and "who are
  you" are a new `Outcome.Pass` that goes to the model (`timeAndDateAreAnsweredAtOnceAndOffline`,
  `aWhatsTheQuestionWithNoNoteGoesToTheChat`, `whatsTheWeatherGoesToTheChatNotToAStockLine`).

## What we built

- **The harness** (`voice/core/MegHarness.kt`): persona, facts, tool, history as four tested functions. The `act` tool's
  description is written from `ActForms`, every phrase form the grammar parses with an example; an exhaustive `when` over
  `MegCommand` means a new command cannot be forgotten. Facts now carry the full date, time and zone, the trip, the car in the
  driver's units, what is playing, where the car is and the weather (Open-Meteo, keyless, fetched in the background), notes, and a
  fresh joke angle each time (twelve "tell me a joke" went from two setups to twelve different jokes; no canned jokes anywhere).
- **The second round** (`MegHarness.telling`, `voice/android/MegChat.kt`): her own first words only for one command that worked;
  otherwise the planner's result goes back to the model and she says what really happened, with the planner's line as the
  fallback. About one turn in six takes it, adding about 0.8 s.
- **"Your turn"**: the model marks questions with `[asking]`; her questions and the planner's share one state (question as
  caption, cards kept and tappable, reply gate open, one re-prompt, quiet close). `askDestination()` for team maps.
- **Live benchmark** `MegBenchTest` (`-PmegBench=<dir>`): 59 requests through the real request, planner and second round, scored by
  rules; and a joke-variety run. First scored run 51/59, median 1.2 s; now 55-56/59, median 0.9 s, p90 1.3-1.5 s to final words.
  The remaining misses are judgement calls (unmute for "I can't hear anything", offering a parking spot instead of finding one).
- **Turn controller**: `MegParts` interfaces (`Ears`, `Mouth`, `WakeEar`, `Brain`) so every turn is a fake-driven test;
  `TurnDeadline` on every state; `WakeArming` (wake mic off during calls), `MegEffects`, `MegVoiceChoice`, `MegChat` split out.
- **Wake phrases** (`voice/core/WakeOption.kt`): "Hey Meg", "Meg", "Hey girl", "Girl", "Hey AI" from one table that generates the
  Vosk grammar and both matchers, wired to team settings' page. Words checked against the real Vosk model's vocabulary. Measured
  at text level on 140 hard non-wake sentences; a default-on phrase may false-wake on at most 1 % (test-enforced). Only "Hey Meg"
  is on by default: the others were not measured on recorded speech (the 282 clips are not in the repo).
- **Meg's own animation** (`ui/voice/MegMark.kt`, `MegMotion.kt`, `voice/core/MegLook.kt`): a core in a 12-segment ring and a twin
  light line, one rule for every state (light drawn in = taking your words, pushed out = talking, turning = working, amber only
  for car alerts), reacting to the real mic level. One frame loop, draw-phase only, no blur, no per-frame allocation. Used in the
  layer, the status bar and Settings > Meg. Design note: `docs/VOICE.md` 3.7b.
- **Units**: her car replies and the model's facts follow Settings > Units (°F, miles).

## UI/UX changes, before -> after

- Answer cards disappeared when she started listening -> they stay, with the question above them, and a tap answers.
- A plain orb and glow line that looked the same listening and talking -> one mark whose motion tells listening, your turn,
  thinking, speaking and alert apart in peripheral vision; nothing flashes; amber only for warnings.
- She reopened the mic after every chat reply, so radio talk kept her answering -> she waits for an answer only after a real
  question, and the chain ends after four.
- "Hey Meg" deaf during the 2.5 s caption -> listening the moment she stops talking.

## Round 4 (the lead's list after the integration merge)

- **Navigation through the cockpit's own map**: `MegHost.navigator: MegNavigator?` (`navigate(destination, stops)`, `search(query)`,
  `stop()`, `active`). Navigate, add a stop, the answer to "Where to?", nearby searches and stop navigation use it and bring the
  split screen up; Google Maps is the fallback only when no navigator is set or it declines. Her trip guess is cleared when the
  navigator says no route runs (the architect's State-high finding). Tests: `routesGoToTheCockpitsOwnMapAndTheSplitScreenOpens`,
  `stopNavigationReallyStopsTheOwnMap`, `whereToAnswersRouteInTheOwnMap`, `aRouteThatEndedInTheMapIsNoTripForAddAStop`.
- **MegMarkTest order dependency**: Compose's process-wide `AndroidUiDispatcher.Main` was left asleep by an earlier test
  (Robolectric drops its wake-up message, its "scheduled" flags stay set). `testing/ComposeMain.unstick()` wakes it; full suite green.
- **FINDINGS grammar** (all 8 reproduced; `FindingsGrammarTest`): messages and notes win over the fill-up and service logs, a
  question or a puncture never logs a service, a fill-up "and navigate" keeps both, "mobile nahi, office" calls the office, "open
  X and open Y side by side", "play Right Now", "Okay Meg" as a yes.
- **FINDINGS platform**: blocked hand-offs are said, not claimed (`Handoff.Blocked`, `inTheBackgroundAHandOffIsBlockedNotDone`);
  calls via `TelecomManager.placeCall`; `MegService` stops instead of recording silence when a microphone service is refused, and
  `MainActivity.onStart` brings it back; a silenced wake mic (2 s of exact zeros) is noticed and retried (`aSilencedMicIsNoticed`).

## Round 5: everyday QA, the way the owner uses her

The daily list and its tests are in `docs/teams/meg-daily.md`: 22 things a driver does with Meg, each with end-to-end tests
(`MegDailyTest`, 54 tests: voice text -> real grammar, planner and effects -> a recording fake car -> what happened and what she said,
from Home, Drive, Media, Split, Settings, behind another app and with the app gone, permissions granted and refused). The chat path
is tested against **real recorded OpenRouter answers** (`app/src/test/resources/meg/fixtures/`, 44 bodies, ids stripped, no keys;
recorder `MegChatRecordTest -PmegRecord=<dir>`; replay `MegChatRealTest`, 20 tests whose main check is that every recorded answer's
final words match what really happened). Wake phrases as the recogniser delivers them: `WakeDailyTest`.

Bugs found and fixed, each with its test:
- "call mum", "mummy ko call karo" found nobody saved as "Mom" (`callMumAsTheRecogniserSpellsItCallsMom`).
- "call rahul mobile", "rahul ko office pe call karo" said "I couldn't find Rahul Mobile" (`callRahulMobileDialsTheMobileWithoutAsking`).
- With contacts refused she said Mom was not in the contacts (`withoutContactsPermissionSheSaysSoNotThatMomIsMissing`).
- "umm call raul": a filler in front sent the command to the chat (`callRaulAsMisheardStillCallsRahulAfterAskingWhichNumber`).
- "Navigation stopped." while Google Maps kept guiding a route handed to it (`aStopOnTheWayGoesToGoogleMapsAndStopNavigationSaysToEndItThere`).
- "Opening Settings." while Android kept Cockpit behind another app (`openSettingsWhileAndroidKeepsTheCockpitBehindIsNotOpeningSettings`).
- A pause after "volume" or "tell mom" cut the sentence (`volumeWithAPauseBeforeTheNumberSetsIt`).
- No player: "I couldn't open the music player" -> "Nothing's playing that I can control" (`pauseWithNoPlayerIsNotPaused`).
- **The owner's class of bug in the chat:** "Done, destination set to the airport!" with no act, and real answers like "maine playlist
  ... kar di". A words-only answer that claims an action (`MegClaims`) is asked once more; if it claims again, she says she did not
  do it. Claimed words are never spoken (`doneDestinationSetWithNoActIsNeverSaidAndTheRouteReallyStarts`,
  `everyRecordedAnswerDoesWhatSheSaysItDid`).
- "Remind me to buy milk" promised a timed reminder (`remindMeToBuyMilkKeepsANoteAndPromisesNoReminder`).
- "ek joke sunao" played music: the joke angle leaked into a command (`herJokeAngleSentAsACommandIsNotTheDrivers`).
- The second round answered English in Hinglish (`theSecondRoundIsToldTheDriversLanguageEvenAfterTheNote`).
- Her question after acting ("Better now?") closed the mic; a trailing `[asking]` was ignored (`anAskingTagAtTheEndStillWaitsForTheAnswer`).
- "meg meg play music", "um meg ...", "meg awaaz kam karo" did not wake her with "Meg" on (`WakeDailyTest`).
- Offline, "how much fuel is left" got "I can't reach my chat" with the readings at hand: now answered from them
  (`offlineAFuelQuestionIsStillAnsweredFromTheReadings`); online it stays the chat's.

### Team maps' three findings (same round)

- **She said "Starting navigation to Airport." and then corrected herself** offline. Now `MegNavigator.navigate` has an `answer`
  callback (the open map calls it: found or not) and her reply waits for it (`MapWait`): "Looking up Airport." past 1.5 s, the
  trip taken as routing with no answer by 8 s. Tests: `shePromisesNoRouteBeforeTheMapHasFoundThePlace`,
  `aSlowMapGetsAHoldingLineAndNeverSilence`, maps' `aSlowLookupGetsAHoldingLineThenTheTruth`.
- **"I couldn't find X" when nothing was searched**: offline she says there is no internet; with no position (the map answers
  inside `navigate()`, before any search) she says she could not look it up without the car's position (`MapMiss`, `MapMissTest`).
- **"Google Maps is taking you there" without checking the hand-off**: the Google Maps start is now checked; when it did not open
  she says so (`eachMissSaysWhatReallyHappened`).
- Structure: the turn's lifecycle moved into `MegTurnLife` (composition, so the controller's header and its detekt baseline entry
  stay as they were), what she knows into `MegKnows`, the map wait into `MapWait`. CockpitApp no longer wires `lost` to Meg (the
  answer callback replaces it); maps' `MapsEverydayVoiceTest` follows (she speaks after the map answers).

### Core's, car's and settings' items (combined voice round)

- **Grammar gaps** (all went to the chat model, which could only talk): "back to home", "home screen", "car status", "parking
  sensors", "maps and music", "show speed", "open settings menu", a bare "settings", "drive screen", "make it louder", "half volume",
  "radio chalao" / "radio pe kuch lagao" (was a song called "radio pe"), "pump up the volume", and "reset trip" (asks "Reset the trip
  meter to zero?", then the Trip screen's own reset; a no resets nothing). Tests: `everyScreenSaidOnItsOwnOpensIt`,
  `resetTripAsksFirstAndOnlyAYesResetsIt`; core's `ShellChatTest` now asserts these are the grammar's (its chat-state tests use
  phrasings that still miss). "Opening Split." now says "Opening Maps and music."
- **Volume honesty** (`VolumePlan`, `MegHost.volumeLevel`): she says the new number on the unit's scale ("Volume 12."), worked out
  exactly as the host applies it (`ShellNav.stepped`), and "It's already at full volume." / "as low as it goes" when nothing would
  move (`louderSaysTheNewLevelOnTheUnitsScale`, `louderAtTheTopSaysSoAndMovesNothing`).
- **Calls**: a near miss ("Raul" for Rahul) asks "Rahul Sharma?" before anything rings (`ContactMatch.sure`, `CallPlan`); "text mom"
  asks "What should I say to Mom?" and the answer is the message (`Question.WriteMessage`, `textMomAsksWhatToSayThenWritesIt`); a
  number read out in words ("nine eight four five ...", "double nine") is dialled (`SpokenDigits`, `aNumberReadOutInWordsIsDialled`);
  a phone with no SIM says so and rings nobody (`aPhoneWithNoSimSaysSoAndRingsNobody`); a call that has not started 8 s later is
  said once she is free (`aCallThatNeverRingsIsSaidOnceSheIsFree`). Without READ_PHONE_STATE the phone accounts cannot be listed, so
  a head unit's Bluetooth link is not checked up front: the after-check covers it.

## Round 6: full screen control (ADR-0016)

Meg's part of screen control is the loop, the brain and the confirmations. All of it is built against `ScreenContract.kt`
(unchanged) and tested with fakes of core's and settings' parts. docs/VOICE.md 4.8 has the design. Everyday tasks S1–S13 are in
meg-daily.md.

### What was built
- **`voice/core/ScreenLoop.kt` and `ScreenStepper.kt`.** Each step does:
  1. Look.
  2. The step model picks one act, or done, ask, picture or give up.
  3. The confirmation gate.
  4. Act, then settle.

  A run stops at once on any of these:
  - "Meg, stop", or the overlay's button. This is checked both before and after the model's answer, so the act it chose while
    the driver said stop is dropped.
  - The driver touching the screen.
  - Screen control off, a blocked app (both the app in front and a launch of one), or typing into a password field.
  - 25 steps, 3 minutes, or the same screen three times after acting.
  - Parked-only while the car is above 5 km/h.

  `ScreenRuns.show` is updated every step (app, step, what she is doing, the target box, asking) and set back to null at the end.
- **`ScreenText.kt`.** One line per item, within about 6k characters, with what is on screen and actionable kept first. A password
  field shows only that it is one. `wantsPicture` asks for a picture when there are fewer than 5 labels, on a map or video, or
  when the model asks. Never for a secure app.
- **`FinalActs.kt`.** The final words from the brief, in English and Hindi/Hinglish (and Devanagari), matched as whole words on the
  target's label ("Facebook" is not "book"); and a submitted Type in a message field. Her questions say what she will do: "Send
  'running late' to Rahul?" or "Rahul ko 'running late' bhej doon?". The same yes is never asked twice in one run.
- **`ScreenCheck.kt`: she never says done when the screen shows otherwise.** A "done" is doubted when:
  - nothing was carried out for an action;
  - a switch named in the goal still shows the other state;
  - a typed message still sits in its box.

  A second "done" after a doubt ends NOT_DONE.
- **`ScreenTalk.kt`.** Her last words come only from what the loop reported. The chat words it in a second round, else she says her
  own line (English and Hinglish), naming what was done and what is left.
- **`ScreenPrompt.kt` and `android/ScreenWire.kt`: the step prompt.** It has eleven tools (tap, tap_at, type, scroll, back, home,
  launch, picture, done, ask, give_up) with `tool_choice: "required"`. The picture goes as an OpenRouter `image_url` data-URL part.
  A reply in plain words is taken as giving up, never as done. `ScreenBrainClient` retries once, and drops a picture the provider
  turns down with a 400.
- **Entry.**
  - Two new ActForms, `read the screen` and `on screen: <task> | in <app>: <task>`, in `ScreenPhrases`. The colon form only ever
    comes from the model.
  - Direct speech: "read the screen", "what's on the screen", "screen pe kya hai".
  - `MegScreen` (android) runs tasks on a thread of their own. She says "On it" and the turn ends, so the wake word works during the
    run.
  - "Meg stop", "stop", "ruko", "bas" during a run stop it. Her questions are turns of their own (`Question.ScreenAsk`, Yes/No
    cards), and the answer goes back to the run.
  - At the end she speaks once she is free.
- **Cockpit facts.** New `MegHost` members, all with defaults: `cockpitScreen`, `cockpitSettings` and `speedKmh`. `CockpitApp`
  implements them through `MegCockpit` in MegCar.kt:
  - the Drive gauges, the last trip, the car's readings, what is playing;
  - theme, units, wake words, voice and chat.

  BrainFacts has a new `cockpit` field. The screen part is included only while Cockpit is in front.

### Measured live
`ScreenBenchTest` (`-PmegBench`) sent about 66 requests to tencent/hy4-flash with the car's exact request:
- **Single steps on the recorded screens:** 48/48 right (median 0.69 s a step).
- **Whole runs with the real loop** (WhatsApp reply with the yes, YouTube Music play, Bluetooth on through three Settings screens,
  Maps time left): 12/12 ended as they should.
- **A picture-only screen:** 3/3 read "23 min" from the JPEG, so image input works on this model.

The first pass found three problems, now fixed:
- The model typed with submit and then also tapped Send, so she asked twice. It is now asked once.
- It tapped a search field before typing. The prompt now says type directly.
- A picture the provider could not take ended the run as "can't reach". It is now retried without the picture.

### QA (one subagent)
QA wrote 16 recorded screens (`test/resources/screens/`, invented names only) and 65 JVM tests (`ScreenLoopTest`, `FinalActsTest`,
`ScreenTextTest`, `ScreenPhrasesTest`). Separately, 8 whole-turn tests in `MegScreenTurnTest` run through MegController. Bugs found
and fixed:
- A stop said while the model was thinking still let its act through.
- The account of an unfinished run started "Done on screen in …", which invites the second round to say done. It now says "Carried
  out on screen in …".
- Any "on" in a goal ("play it on YouTube Music") counted as switching something on.
- Her question could quote text typed on another screen.
- The run's yes was dropped when the turn before it closed after its linger. It now waits only once she has asked.

### Still weak
- **Not yet tried on the unit.** Core's ScreenService is wired (46e9ce9), but runs have been tested only on recorded screens and
  live model steps, never on the head unit itself.
- **No speed without an OBD adapter.** Parked-only cannot hold her back without the adapter (`MegHost.speedKmh` is null).
- **During her own speech the wake word is paused** (so her voice cannot wake her). "Stop" then needs the steering key, a tap or the
  overlay's button.
- **A task already done when the run starts ("open Rahul's chat" with it open) ends NOT_DONE,** because "done with nothing done" is
  doubted. This errs on the safe side.
- **A failed `look()` with the service ready is taken as a blocked app**, as the contract defines null.

### Touched outside my area
- `CockpitApp.kt`: three `MegHost` overrides (`cockpitScreen`, `cockpitSettings`, `speedKmh`).
- `voice/core/Planner.kt`: `Question.ScreenAsk`, and two `when` branches, added at the end.

### Requests to other teams
- **Core**: done in 46e9ce9 (`hands = { host()?.screen }`). `touchedByDriver()` already counts a touch made while the model is
  thinking: ScreenReader clears it only in look() and act(), so the loop's check after the model's answer sees it.
- **Settings**: done in the lead's merge. The factory reads `MegHost.screenPrefs`. Settings' grammar object became
  `ScreenControlPhrases`; mine is still `ScreenPhrases`.
- **Home**: the overlay can read `ScreenRuns.run` (asking=true while she waits for a yes) and call `ScreenRuns.stop()`. The run
  stops at its next check, which includes the moment the model answers.

## Round 7: streamed replies

She now starts speaking at the first complete sentence of the chat's reply. docs/VOICE.md 2.5a has the design and the numbers;
meg-daily.md R1–R5 has the everyday tasks.

### What was built
**voice/core (pure, tested):**
- `SseLines` and `SentenceSplitter`, in BrainStream.kt.
- `StreamHold`: the hold-back rule.
- `SayChain`: parts in order on one voice.
- `MegBrain.reply(raw, maxChars)`, `thinking()` and `lostLine()`.

**voice/android:**
- `BrainWire.body(stream = true)` and `postStream`.
- `BrainStreamRead`: text deltas go through StreamHold, and the act call is put together from its pieces.
- `BrainClient.ask(..., early)`: one whole-reply retry when the stream fails before the first sentence.
- `MegChat`: early sentences, and "lost the line" after a mid-reply failure.
- `TurnVoice`: what the turn says. It speaks the streamed reply's parts in order, then only the rest. `hush` and `cutShort` stop it.
- `Mouth.prefetch` and `CloudSpeech.prefetch`, with `CloudAhead`: the next sentence's audio is fetched while one plays.

**MegController:** the existing speak and stop calls go through `life.say` and `life.voice`. There is no new state.

**Kept as it was:** the act tool path, `[asking]`, ReplyGate, MegClaims, the Hinglish and English handling, barge-in and stop.

**How a reply that acts is spoken.** hy4-flash streams the words first and the act call after them. A non-claiming opening sentence
is said early. A claim, and everything after it, waits until the commands have run, and is then said through `MegHarness.telling`
(her own words, or a second round). Nothing said early is ever retracted.

### Measured live
`StreamBenchTest`, `-PmegBench`, ran 22 questions × 2 paths per run, two runs: about 90 chat requests and 90 voice requests. Time to
first audio fell from a median of 1,234 ms to 999 ms and a p90 of 1,616 ms to 1,428 ms (run 1). In run 2 it fell from 1,137 ms to
1,024 ms and from 1,600 ms to 1,200 ms. Spoken text equals the full reply in 22/22 streamed runs, both times.

The gain is modest, for two reasons:
- **Replies are short.** One or two sentences finish within about 0.3 s of the first.
- **ElevenLabs' first audio is a fixed cost.** It takes about 0.30 s whatever the text length.

Single-sentence replies, and replies that act or claim, gain nothing (6 of 44 runs had nothing early). The biggest gains are at p90,
on long answers.

ElevenLabs' WebSocket stream-input endpoint could not be tried: the proxy here returns 404, and the app has no WebSocket client.

### QA (one subagent)
QA wrote 76 JVM tests: SseLines 14, SentenceSplitter 16, StreamHold 19, SayChain 12, and BrainStreamRead 15 on recorded OpenRouter
payloads. Separately, there are 5 whole-turn tests in MegStreamTurnTest. Bugs QA found, all fixed:
- **No early cut after a point that is no sentence end.** After "2.5", "Dr." or "...", the splitter gave up on the rest of the
  reply, so such replies were never streamed.
- **A thinking-aloud opening could leak.** "[Hinglish? The driver…" arriving in small pieces was released as "[Hinglish?".
- **The rest could end on a fragment.** Past the 260-character limit she could finish on a cut-off half sentence.
- **A tone tag lost its mood.** A tag on a line of its own, such as "[concerned]", was overwritten by the first sentence's mood.
- **An empty `tool_calls: []` stopped early speech.**
- **Quoted speech was split.** `"Hi!" she said` was cut in two.

I also found and fixed this: wrapper brains made by Kotlin delegation (`object : Brain by x`) bypassed their own `ask` once the chat
asked the streaming `ask`. MegDailyTest and MegChatRealTest route it now; there are none in main code.

### What only a device can prove
- **Gaps between sentences.** Prefetch should remove them, but the audio was never heard here.
- **ElevenLabs and AudioTrack** keeping up on the unit's SoC.
- **Barge-in cutting the cloud audio mid-word on a real speaker.**
- **The phone voice's pacing** between parts.

All the numbers above are network times measured from the container, not on the unit's connection.

## Round 8: the offline fuel answer

Without her chat, a fuel question now gets a short local answer with the real figures, in the units Settings shows. Everyday tasks
are F1–F6 in meg-daily.md.

- **The bare question.** "kitna petrol bacha hai", "fuel kitna hai", "how much fuel left" and "tank mein kitna petrol hai" were
  already the grammar's (`CarQuery(Fuel)`, team car's earlier move). They are answered on the unit online and offline, in one short
  sentence: "Fuel 23 percent, about 140 km left." The "Still weak" note about it was out of date and is gone.
- **Follow-ups go to the model.** "Enough fuel to reach Pune?", "kya Pune tak pahunch jayenge", "when should I fill up?" and
  "petrol kab bharwana chahiye" now always go to the model. Before, "enough fuel to reach Pune" was taken by the grammar as a bare
  fuel question. A `FOLLOW_UP` word list in `CarPhrases.query` sends them on (reach, enough, pahunch, tak, fill, kab, chahiye…).
  The model's facts already carry "Fuel 23%, about 140 km of range."
- **Without the chat.** With the chat unreachable (`OfflineAnswers`) or switched off ("quick commands only", `MegChat.quick`), a
  question with a fuel word gets the fuel reading alone. Before, it got the whole car sentence offline, and "quick commands only"
  got the quick-commands line.
- **No reading.** With no adapter she says "I can't read the fuel level right now: the OBD adapter isn't connected." With the
  adapter but no fuel reading: "The car isn't reporting its fuel level right now."
- **GrammarHijackTest.** No corpus entry moved: the bare fuel question had already left the corpus, and
  `carReadingsAreAnsweredOnTheUnit` now pins nine ways of saying it to the grammar. Seven new corpus entries pin the follow-ups to
  the model. That is the product decision: the grammar answers the reading, and the model answers the judgement. No other entry was
  touched.
- **Units.** Kilometres or miles follow Settings. The fuel reading is a percentage, so litres never come up: the tank's size is not
  known. Car alerts (`data/CarAlerts.kt`) now take Settings' units through two new fields, `temp` and `dist`. `CarAlertsEffect` sets
  them on every tick, so "running hot, 225 degrees" and "about 40 miles left" follow Settings (`CarAlertsTest`). That is two lines in
  `MegCar.kt`'s effect; team core may move that effect to the service this round, so the two lines should go with it.

### What only a device can prove
- Whether a real adapter reports fuel at all. Many cars do not send PID 0x2F; F5's second line covers that.
- The range, which needs two fill-ups in the fuel log.

### Round 8 follow-ups (after the lead's f353fca)
- **MapMiss.NoRoute.** A place the map found but could not route to (the router down while online) is no longer called "not
  found". She now says "I found Nandi Hills, but I couldn't get a route there right now, so Google Maps is taking you." (English
  and Hinglish, with and without Google Maps opening.)
  - The map reports it through a new `MegNavigator.miss(destination): MapMiss? = null`. MapWait.says() uses it when it is not null,
    and otherwise keeps her own rules (offline, no position, not found).
  - Team maps adds the OpenMapsNavigator override. Test: `MegDailyTest.aPlaceFoundWithNoRouteIsNotCalledNotFound`.
- **Next sentence's audio survives a cut-in.** When a turn prompt cut in, the next sentence's audio (fetched ahead) was thrown
  away. Now:
  - `CloudSpeech.stop(cut = true)` stops the sentence playing but keeps that audio, and media's arbiter cut in MegSpeaker calls it.
  - `CloudSpeech.speak()` uses up the fetched-ahead audio only when it plays it.
  - Barge-in and stop() still drop everything.
  - Device only: the AudioTrack path can't run on the JVM.
- **The usual-trip notification.** It now uses `RoutineReplies.note(r)` (in the turn's language) instead of a string replace in
  CarWatch.kt. Test: `RoutineNoteTest`; core's CarWatchTest still holds.

## Company loop round 1: every setting and Home's layout by voice

The owner asked: "Make meg my assistance she can do anything on the cockpit na". Meg's part is every setting and Home's layout.
Everyday tasks are P1–P8 in meg-daily.md.

**The settings table** (`voice/core/PrefTalk.kt`, `PrefTable`) has one entry per setting:
- its names, how she says it, its choices with their spoken words, and how it is read from and written to `Settings`;
- whether it is car-only;
- whether a choice can be said without the setting's name ("switch to miles").

It covers the clock format, motion, the speed, pressure and temperature units, the start-up splash, standby, videos in a window,
when night colours come on, chat, spoken alerts, usual trips, her voice, each wake phrase, the engine sound and its volume, the
data source, demo data, the performance overlay, the redline, the tachometer's top, the shift light and the speed scale. Theme,
Settings pages and screen control stay in SettingsTalk.kt.

**The parser** (`PrefPhrases`) works like this:
- It drops verbs and articles ("turn", "switch", "set", "make", "use"…) and Hindi tails ("karo", "kar do", "rakho", "laga do").
- "enable" and "disable" mean on and off, "band" means off and "chalu" means on.
- The setting's name must start or end what is left, and the rest (minus "to", "in", "ko", "pe"…) must be exactly one of its
  choices. Otherwise it is no match: she never guesses.
- Questions ("what is the clock set to", "is chat on", "standby kitna hai") answer from the same table. "What's the temperature"
  and "what's the clock" are not hers.

**Applying a change:**
- `PrefPlan` works out the change and her words from the settings as they are: "X is now Y", "X is already Y", the clamped value
  when the change is clamped, and why it cannot be:
  - a car setting in Cockpit Lite;
  - the Bluetooth adapter with none chosen;
  - turning off the last wake phrase, which is allowed and said plainly.
- `voice/android/PrefEffects.kt` writes to SettingsStore directly, so it works with Cockpit behind another app or closed. It reads
  the result back, and when the stored settings do not show the change she says so.
- A new voice refreshes the voice status, as Settings' own picker does. A chat change takes effect at the next turn, because the
  controller reads it from the store each time.

**Home's layout** (`HomeTalk.kt`): "put WhatsApp on Home", "remove Trips from Home", "replace Radio with Last trip on Home",
"Spotify ko home pe daal do", "reset Home".
- The slots are fixed. Something put on Home takes the last slot of its kind, and she says what it replaced.
- A removed item's slot gets a default that is not already shown.
- A tile cannot be replaced by an app (an app can only be a shortcut), and she says so.

**The chat:**
- `MegCockpit.settings` now gives the chat every setting (`PrefPlan.facts`) and Home's layout.
- MegClaims catches a claimed change ("changed", "enabled", "the clock is now…", "Home updated") that no act ran.
- ActForms has `setting`, `setting_ask` and `home_layout`.

**Settings pages:** "Meg's notes" opens the Notes page. In Cockpit Lite, "bluetooth settings" no longer opens a Connections page
that is not there: she says so. Android's Wi-Fi, Bluetooth and hotspot pages are the lead's (`CockpitAct.Radio`,
`SystemSettings`); Meg has no OpenSystem of her own.

**Lines in shared files:**
- MegCommand: `SetPref`, `AskPref`, `EditHome`.
- Planner: `Effect.SetPref`, `Effect.SetHome`, `PlanContext.settings`, and three branches.
- LocalGrammar: `PrefPhrases.parse(s) ?: HomePhrases.parse(s)` right after CANCEL, so their exact matches come before media and
  volume words.
- MegEffects: the `prefs` property and one `run` branch.
- MegController: one `onVoice` hook.
- MegKnows: `settings` in the plan context.

### QA (one subagent)
QA wrote 38 pure tests (PrefPhrasesTest, PrefPlanTest, HomeTalkTest) on top of the 7 end-to-end ones. PrefPhrasesTest sweeps every
name × choice of the table in more than 2,000 phrasings, plus about 40 traps. It found these, now fixed:
- "go to the bar" changed the pressure unit.
- "redline 8000" with the redline already at the tachometer's top said "is now".
- In Cockpit Lite, "put Service on Home" swapped a tile, although the Service shortcut is already there.
- Motion and the engine sound did not take "band" and "chalu".

Left as they are, and pinned by tests:
- **A wake phrase said first** ("hey girl wake word on") never reaches the setting: `LocalGrammar.normalize` cuts a leading wake
  phrase as the wake word. "Turn on the hey girl wake word" works.
- **"Set voice to Meg"**: a trailing "meg" is cut as a filler. "Set voice to Saavi" works.
- **"Meg's chat off"** loses "Meg".

### What is not verified
- Nothing has run on the unit. The settings screens redrawing at once after a voice change is the store's existing behaviour,
  untested here.
- Engine sound, standby and the performance overlay changing what the car or screen does follow from the stored setting, as from
  Settings' own controls.
- `control-phrases.tsv` (qa-voice) is merged. ControlPhrasesTest passes with it. "Night colours always / at sunset / when the
  headlights are on / never", and "go dark when I turn the lights on", are now settings (`SetPref night`), so they are off
  LEFT_TO_CHAT. "never X" picks a setting's Never choice.
- The TSV's "setting" and "home" lines are not asserted by any test. Probed by hand: 26 of 69 "setting" lines and 10 of 19 "home"
  lines land on a setting, screen control, the theme or Home. Misses go to the chat, and some go to the wrong command, for example:
  - "show speed in miles" and "show temperature in fahrenheit";
  - "turn on the simulator", "record the sessions", "open videos in a window";
  - "wake up when I say hey girl";
  - "remove the radio tile", "make the second shortcut phone";
  - "home pe mileage tile lagao" became a song search;
  - "turn off route suggestions" and "stop telling me car warnings" became Close.

## What is still weak

- Streaming helps long answers more than short ones. Single-sentence replies, and replies that act or claim, still wait for the
  whole answer. A sentence that only later turns out to be the model thinking aloud ("Sure. The driver said…") would already have
  been said; this was not seen in the benchmarks.
- The new wake phrases need measuring on recorded speech before any goes on by default; "Hey AI" is often misheard by the model.
- Car alerts (`data/CarAlerts.kt`) still speak °C and km; alerts and routines run only while the activity is up.
- `ReplyGate.MAX_CHAT_WORDS` (30) is a guess; a long genuine question after "Hey Meg" is dropped.
- The QA storm test (random event storms against the controller) was started but its agent hit the usage limit; the targeted
  turn tests cover the cases it found so far, not a random storm.
- The deprecated `Geocoder.getFromLocation` is used (the unit is Android 11).
- The model sometimes leaves out `[asking]` on a real question (the mic then closes), and `MegClaims` can flag a joking "maine ... kar
  di" as a claim (one extra round).
- Not done from FINDINGS: Meg's layer as a real overlay window above other apps (it is drawn inside the activity), the wake model
  download through WorkManager with a checksum, audio focus with a listener, StrictMode, and moving her stores off the main thread.

## Touched outside my area

- `app/src/main/AndroidManifest.xml`: `ACCESS_NETWORK_STATE` (one line + comment), so no network is said at once.
- `app/build.gradle.kts`: one line passing `-PmegBench` to the tests.
- `ui/voice/MegLayer.kt`: cards shown while listening, tappable (`onPick`); the mark and line from the animation work.
- `source/OpenMaps.kt`: `OpenMapsNavigator.navigate` calls the new `answer` callback (2 lines); `CockpitApp.kt` drops `lost = { meg.notOnMap(it) }`;
  `source/MapsEverydayVoiceTest.kt` updated to the wait-for-the-map behaviour (offline line, holding line, no lost wiring).
- `CockpitApp.kt`: `override val volumeLevel get() = volume.level.value` (one line).
- `CockpitApp.kt`: `MegLayer(..., onPick = meg::pick)` and `override fun playing() = MegCar.playing(data)`.
- `ui/screens/Shell.kt`: the status-bar mic glyph is the still mark (one line + imports).
- `MainActivity.kt`: `onStart` starts Meg's service again (idempotent) and re-arms her.
- `ui/screens/MegSettings.kt`: `WAKE_INFO` from the wake table; the mark next to the level meter.
- `data/Settings.kt`: `WakePhrases.KNOWN` lists the table's ids (`DEFAULT` unchanged), kept equal by `WakeOptionsTest`.

## Requests to other teams

- **Maps**: `OpenMapsNavigator.navigate` always returns true and reports failure later through `lost()`, after she said "Starting
  navigation". Return false (or call `lost()` at once) when there is no position fix or no route, so she falls back before speaking.
- **Shell**: behind another app on the S24, a route our map takes starts but is not shown (Android blocks the bring-to-front) while
  she says "Starting navigation". An overlay-permission flow (`Settings.canDrawOverlays`, which `UiStarts` honours) would fix it.

- **Maps**: `MegController.askDestination(lang: Lang = Lang.En): Boolean` (via `Meg.get(ctx)`). It asks "Where to?", keeps asking
  until a place is clear, then navigates. False when she cannot ask now (a turn or call in progress, no recogniser): show a short
  notice then.
- **Car**: pass the units into `CarAlerts.check` (or return numbers, not sentences) so proactive alerts follow Settings > Units.
- **Shell**: run car alerts and usual-trip offers from the service, not `CockpitApp` effects, so they work with only the service
  alive; and pass a `location()` to `MegHost` if the shell has a fresher fix than the last known one.
- **Settings**: hide "Try again" when every wake phrase is off (status "no-phrases"); rename the "Hey Meg" row to "Wake word".
- **Owners of ComponentBreakerTest, SplitScreenBreakTest and any Compose test using the AndroidUiDispatcher ThreadLocal trick**: call
  `ComposeMain.unstick()` in setUp instead; the ThreadLocal is not used on the main thread.
- **Shell**: wire `MegHost.navigator` to the open map (`openMaps.value.nav`) when team maps lands.
- **Lead**: re-measure the four new wake phrases on the 282 recorded clips before turning any on by default.

## Company loop round 2: settings by meaning, "say that again", the health fixes

**Settings and Home said any way** (`PrefRules.kt`, built from `PrefTable` as the lead's `WordRule` is):
- A setting is named by all the words of one of its names, a choice by all the words of one of its phrases, and every other word must
  be one that may stand beside them (verbs, "the", "ko", "karo", the setting's own `also`). A new setting gets its phrasings from its
  table entry.
- Numbers in words ("five thousand five hundred", "barah"), steps ("raise the redline a bit", "thoda kam": `StepPref`), "don't" and
  "never" (off), a bare "turn on" (`onId`), and choices that name their setting alone only with a verb that sets ("use the simulator";
  "show me miles" stays nothing).
- New entries: session recording, the source's "back to the adapter" (Simulator off), and Settings > Driving's rows, each hidden
  while `Built` hides its feature (now: louder with speed and start-up volume are shown; speed and break reminders and hearing are not).
- Home: slots by place ("change the first tile to Last trip"), "swap A and B on Home", Hinglish with "home pe" first, "pehle jaisa".
- `ControlPhrasesTest.moreAndMoreSettingsAreUnderstood`: 113 of the 114 setting and Home lines (seen and unseen) land; the count is
  now held at 1. The one left: "don't wake up when I just say Meg" (the trailing "meg" is cut as a filler).
- QA's pinned "Meg's chat off" / "Meg's voice Simran" / "Meg's voice phone kar do" now work; the asserts are flipped to QA's expected values.

**"Say that again"** (PM item 4): `LastWords` remembers what her voice last said; repeated offline without running anything twice.

**qa-monkey 12**: the confirm question carries the record's id (`CockpitAct.DeleteRecord`).

**Health 2, 4, 5, 7 and qa-drive 20, 21, 23**: see the commits; the shell's halves (touch launches cancel `ComeBack`, the map's typed
search during a call, the app asking for the microphone) are the lead's.

### Round 4 of qa-voice (8dbec98)
- On the second unseen set (`control-phrases-unseen-2.tsv`), by the grammar alone: 84 of 100 controls are right, up from 35. All
  35 settings and 15 Home lines land. 1 trap of 50 is taken, and it is not hers ("bandh aankhein sunao" is closed by ClosePhrases).
  The 15 left are back, brightness and close phrasings in the cockpit's phrase books.
- `Remarks`: a cockpit control with a remark around it ("it's glaring dim the display", "i pressed the wrong thing go back"). After
  two or more words of remark it must start with a command verb, it may end with one more word ("ab", "please"), and never in a
  question or a "don't".
- v50: `PrefAsks` (in ChatAsks): she asks first before the model changes her chat, voice, hearing, wake phrases or the data source.
  The driver's own words for that setting need no question.
- v51, v53: "midnight look laga do" sets the theme; Home takes "X ki jagah Y", "wala tile", "default home layout", "get X off my home
  screen", and a verbless "drive score on home" (only for Home's own items).
- v52: the model's "setting" form is written from the table (`PrefForms`); only phrases that parse back to the same choice are
  listed, and `PrefFormsTest` checks every alternative of every form.

### Still weak
- "Spoken alerts is now off": her setting sentences use "is" for plural names.
- Nothing of this has run on the unit.

## Round: timed reminders (backlog 9) and map words for maps

**Reminders** (`voice/core/ReminderTalk.kt`, `voice/android/MegReminders.kt`):
- Words: relative ("in 20 minutes", "in half an hour", "aadhe ghante mein", "sava ghante baad", "an hour and a half") and clock times
  ("at 6", "at 6 30 pm", "kal subah 8 baje", "saade 5 baje"), the driver's words before or after the time, no words at all ("remind
  me in 20 minutes": she says it's time), no time ("When?" once), list, cancel (one by its words, or asks which), snooze right after
  ("10 minute baad phir", "snooze"). "Remind me about X" stays a note read back.
- "At 6" is the next 6 o'clock, morning or evening; her answer names the time it was set for, and the day past midnight.
- Kept in `files/reminders.tsv` as wall-clock instants: a restart or the process dying loses none, and a change of time zone moves
  none. A look every 15 s on the main thread reads the clock afresh, so a clock that jumps is taken as it now is.
- Said through `announce` (the car alerts' path): never over a turn or a call, it waits until she is free. Late ones (over 2 min)
  are said with their time; after 12 h none is said, and the notes page shows it as missed until a day has passed.
- **No Android alarm**: with the app closed nothing sounds. Exact alarms need no permission at targetSdk 30, but the alarm would have
  to start her service from the background, which Android 12+ limits and nothing here can prove on the S24; so the process's own timer
  plus the next start, as the backlog allows. The notes page says so on each row ("said while Cockpit is open, or when it next starts").
- Notes page: reminders above the notes, each with its time and a delete.
- ActForms: "there are no timed reminders" is gone; the model has a "remind" form. "Remind me to buy milk" is now the grammar's.

**Map words** (early push dee8e92, for maps and core): AddStop for "add a petrol pump"; `MegCommand.RemoveStop`;
`CockpitAct.Traffic(on)` and `CockpitAct.KeepArea`, answering NotHere until maps merges them.

**Tests changed to the new behaviour**: GrammarHijackTest no longer lists "remind me to pick up milk on the way home" among the
chat's (it asks when now, ReminderTalkTest pins it); MegChatRealTest replays its recorded "milk" note for "don't let me forget the milk".

### Not verified
- Nothing on a device: whether Android keeps the process (and so the 15 s look) alive for long with Cockpit behind other apps.
- No notification when no screen hosts her: she speaks through the service; a notification needs a permission on Android 13+.
