# Night review, 24 December 2026: meg-android

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## M1. A short interruption just after she stops talking silences Meg and every turn prompt until Cockpit restarts

Value 5, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/data/AudioArbiter.kt, app/src/test/java/dev/kuntal/cockpit/data/AudioArbiterTest.kt

**Seen:** Confirmed by running the real data/AudioArbiter.kt: say, done, Pause during the 600 ms linger, linger ends. After that a Meg line and two urgent turn prompts were all dropped, with holds=false. other(Pause) sets paused even when nothing plays. release() gives the focus back without clearing paused, so no Gain ever comes, and pump() returns at once while paused. drop() does not clear it. The storm test hides this by sending a Gain at the end. An app that takes transient focus in that window triggers it. The phone's own recogniser opening right after her question is a likely trigger, but that was not tried on a device.

**Do:** In release(), set paused = false together with holding = false. In other(), ignore Duck and Pause when !holding. Tests: say, done, other(Pause), advance(LINGER_MS), then a fresh Meg part and a Nav part both play; a Pause that arrives after release blocks nothing. In the storm test, replace the final Gain with fresh parts that must play.

## M2. Tapping an answer card does nothing until Meg has finished reading her question

Value 5, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegTurnTest.kt

**Seen:** Read in code. MegLayer.kt:58 and MegPanel.kt:56 draw the cards from MegUi.Asking, so they are on screen while she speaks. MegController.pick() starts with `life.state.value as? MegUi.Listening ?: return`, so a tap during Asking is dropped. MegTurnTest.tappingACardAnswersWithIt calls mouth.finish() before pick(1), so the test never sees it.

**Do:** In pick(), also accept MegUi.Asking when question != null and the index is in its options. In that case do ++life.turn, life.voice.hush() and life.speech.stop(), then heard(ORDINALS[index]). Bumping the turn first stops the voice's end callback from opening the mic. Leave the Listening path as it is. Test: pick(1) before mouth.finish() stops her voice, carries out the choice and leaves the mic closed.

## M3. "Play Kesariya" is announced before anything plays, silence is never corrected, and the song can cut her off and drop a route asked for with it

Value 5, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/PlayWait.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegSongs.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/SongStart.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MapWait.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegDailyTest.kt

**Seen:** Traced in code, not measured on a unit. Planner.kt:229 plans "Playing Kesariya on YouTube Music." and MegSongs.play returns null as soon as the search is sent. Only a bare "play" sets startingMusic, so PlayWait does not hold this reply. SongStart does nothing on GiveUp after 20 s of silence. When the player takes full audio focus, CockpitAudio reports Lost, the arbiter cuts her line and MegTurnLife closes the turn. close() calls hooks.forget(), then maps.abandon(), then navigator.abandon(). So with "play jazz and take me home", if the route takes over 1.5 s and the song starts during "Looking up Home", the look-up is dropped without a word. MegDailyTest fixes the unconditional "Playing..." sentence in two places.

**Do:** (1) For PlayFromSearch with no music on before: show the caption "Finding Kesariya on YouTube Music" without speaking, and wait up to PlayWatch.LIMIT_MS for sound. Once it is heard, the caption becomes "Playing Kesariya" and the turn ends silently, since the song is the answer. (2) After silence, say "Kesariya hasn't started yet. YouTube Music is open." without opening the app a second time. SongStart's GiveUp gives the same line through the `later` hook if it was not said. (3) With music already on, sound proves nothing: say only "Finding Kesariya on YouTube Music." (4) In the onLost hook, if a map look-up is pending and there is no call, stop her voice but keep the turn and the look-up; a real call still closes the turn. Update the two MegDailyTest lines. Add tests for a silent player, and for a song plus a route with Lost during the holding line, where the route must not be abandoned.

## M4. The music is not turned down while Meg listens, although the docs say it is

Value 5, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/data/AudioArbiter.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/speech/BestEars.kt, app/src/test/java/dev/kuntal/cockpit/data/AudioArbiterTest.kt, docs/VOICE.md

**Seen:** docs/SPEECH.md:213 ("The music is turned down while she listens") and docs/VOICE.md:330 promise it. The only requestAudioFocus in the app is source/CockpitAudio.kt:42, reached only through AudioArbiter.hold() when a voice plays. begin() hushes her voice, the focus goes back after 600 ms, and CloudEars opens a plain AudioRecord with no focus. AcousticEchoCanceler and NoiseSuppressor, named in VOICE.md:329, appear nowhere in the code. So after her question the music comes back up just as the driver answers.

**Do:** Build this after the 'paused' fix above, in the same class. Add listen(on) to AudioArbiter. On: hold focus with Meg's request (transient, may duck) and cancel the pending release. Off: the normal 600 ms release. In BestEars call listen(true) just before cloud.listen and listen(false) on done, nothing, missed and stop(). Do not use it for the phone's recogniser, which handles its own audio. Tests: question, listen, answer makes one request and one abandon; stop during a listen releases the focus. Correct the line in VOICE.md about the echo canceller and noise suppressor.

## M5. Meg cuts off her own next sentence, or falls back to the phone's voice for a minute, because playing a fetched-ahead sentence cancels its download

Value 5, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/CloudSpeech.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/CloudAhead.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegVoiceChoiceTest.kt

**Seen:** CloudSpeech.speak sets ahead = null when it starts playing the fetched sentence, while prefetch() downloads only while `ahead === a`. CloudAhead.copy then stops at the next chunk, and fetch() calls end(null), which marks it as a normal end. Partly downloaded audio stops mid-sentence and counts as heard. If nothing had arrived, the first chunk is dropped, sound() returns "no audio", and MegVoiceChoice.said() rests the cloud voice for 60 s. SayChain prefetches exactly this way for streamed replies. Fetching a third sentence while the second plays has the same effect. Read in the code, not heard on a device.

**Do:** Give CloudAhead its own @Volatile `wanted = true` that fetch() checks instead of `ahead === a`. In speak(), move the object from `ahead` to a `playing` field with wanted still true. Set wanted = false when prefetch() replaces an unplayed one, in stop() (always for playing; for ahead only when not cut), and when speak() leaves an old `playing`. An abandoned fetch ends with FAIL, never END. JVM tests with a local ServerSocket: slow chunks read through stream() after the first chunk deliver every byte; a sentence with nothing arrived when playing starts still plays; a second prefetch during playback does not shorten the one playing.

## M6. A cockpit action that worked is handled as a failure: it hides what else happened, and her chat is told it went wrong

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/AppCloser.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt

**Seen:** cockpitAct(), theme(), screenSetting() and SplitReplies.said always return a line, while MegEffects.run promises "null when done". MegController.done() takes the first non-null line as the problem. "turn on night mode and play kesariya" plans both effects (run), but she says only "Night colours on." and never mentions the song or its failure. With "night mode on and take me home" the wait for the map is skipped too. For a chat turn MegHarness.telling sends the model "Not everything went to plan: Night colours on." for something that worked.

**Do:** Return a small sealed result from effects: Done, DoneSaying(text) or Failed(text). CockpitDid.Done, Already and PageOpened, a theme that was set, and a split that opened or closed are DoneSaying; everything else that speaks is Failed. In done(): the problem is the first Failed. The reply is out.says joined with every DoneSaying in order, then the Failed line. The call watch, map wait and play wait look at Failed only. MegHarness gets "Done. Night colours on." for a success. Tests: night mode plus a song with no music app speaks both lines; a chat-sent "brightness 40" never contains "went to plan".

## M7. Two wishes with a question in between: the second one gets the first one's reply

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Compound.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt

**Seen:** "navigate to the airport and tell rahul i'm late" with two Rahuls asks "Starting navigation to Airport. I found 2 people called Rahul..." (run). ask() runs out.before and throws every result away, so "Starting navigation" is said before the map answered. effects.lookingUp stays set: MapWait.answered() returns early when nothing is pending, and begin(answering = true) does not clear it. If the map answers during the question, done() then waits for an answer that already came. She says "Looking up Airport", then "Still looking up the route...", and "Message ready, tap send" is never spoken. Read in code.

**Do:** In ask(), collect the results of out.before, and if one failed, speak that line plus only the question's own words, kept in a separate field of Outcome.Ask. For a route in before, say "Looking up Airport." After running before, set effects.lookingUp = null and effects.startingMusic = false; a later map failure still reaches her through MapWait.answered and later. Clear both flags at the start of done() too, before its own effects run. Build it after the sealed-result item, which changes the same lines. Test: two Rahuls, the map answers during the question, pick the first; her last line is the message line.

## M8. On a weak signal or with the credit used up, "mujhe MG Road jana hai" is dropped, though fully offline she handles it

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegChat.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegDailyTest.kt

**Seen:** forChat() drops a MegCommand.Loose guess whenever online() is true, and only the raw text reaches chats.talk(). If the chat then fails, MegChat.replied tries only OfflineAnswers.carQuestion (fuel and car words) and then says the stock line. With no network the same kind of sentence gets "Majestic chalein?" and a yes routes it (MegDailyTest, aGuessGoesToTheChatOnlineAndIsAskedOffline). Run: "mujhe mg road jana hai" is Loose(Navigate(mg road)) and plans "Mg Road chalein?".

**Do:** Give MegChat.talk an optional guess, the parsed Loose command, and pass it to replied(). For Unreachable (nothing spoken yet), KeyRefused and Empty, try carQuestion(text), then the guess through turn.planOwn. The planner already turns a Loose into one yes/no question, so nothing acts without a yes. Do not pass a guess when the words were the answer to a chat question. Tests: net = true with the brain Unreachable, and again KeyRefused, give "Majestic chalein?", and yes routes. The working online case stays as it is.

## M9. When the OpenRouter credit runs out, Meg says the app must be rebuilt with a new key

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/BrainWire.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/BrainClient.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegChat.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegBrain.kt

**Seen:** BrainClient has REFUSED = setOf(401, 402, 403), so 402 (no credit) becomes KeyRefused and she says "My chat key isn't working any more. The app needs to be rebuilt with a new OpenRouter key." Her voice and hearing already tell the two apart with CloudAnswer.reason and say the credit is used up. BrainWire keeps no error body, so a 403 for a spending limit looks the same. For KeyRefused she also skips OfflineAnswers, so "enough petrol to reach Pune?" gets no fuel reading. Plain "kitna petrol hai" is not affected: the grammar answers it without the chat.

**Do:** BrainWire reads up to CloudAnswer.BODY_CHARS of the error stream on a non-200 and returns it. When CloudAnswer.reason gives NO_CREDIT, BrainClient calls CloudCredit.out(elapsedRealtime) and returns a new BrainAnswer.NoCredit; KeyRefused stays for a real 401 or 403. Add MegBrain.noCredit(lang): "My chat's OpenRouter credit is used up. Quick commands still work." and its Hinglish line. replied() tries carQuestion first for both. Tests: 402, 403 with "limit", 401, and "enough petrol to reach Pune" under each.

## M10. Connected but no data: every chat question is tried twice, so she is silent for 6 to 18 seconds

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/BrainClient.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/TurnRules.kt

**Seen:** BrainClient.online checks only NET_CAPABILITY_INTERNET. The streamed ask waits 3 s to connect and 6 s to read. On any IOException with nothing spoken the whole request is sent again with the same limits. That is 6 s when it cannot connect and up to 18 s when it connects and stalls, just inside WORK_MS (20 s), whose comment assumes "up to 9 s". Nothing is remembered, so the next question waits again, although her hearing rests 60 s after a network failure. Questions the grammar knows ("kitna petrol hai") are answered at once; this hits everything that goes to the chat.

**Do:** In BrainClient: (1) send the whole-reply retry only when the server answered with a status, not after STREAM_BROKE. (2) After a connect or read failure set restUntil = now + 30 s with an injected clock. While it rests, ask() returns Unreachable at once, and a success clears it. A failure caused by cancel() starts no rest. Do NOT refuse to send because the network is not VALIDATED: a head unit or hotspot where Android's own check is blocked would lose a chat that works. Tests with a counting fake: a refused connection makes one attempt, a second ask within 30 s makes none, a cancelled ask leaves no rest.

## M11. "Hey Meg, next song" on a bad connection: the words are lost and she closes without a sound

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/speech/BestEars.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegParts.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/speech/HearingTalk.kt

**Seen:** Read in code. After a wake the microphone's sound goes only to CloudEars. When the service is not reachable or the first request fails, BestEars starts the phone's recogniser on a new microphone, which never gets what was already said. The driver has finished, so it reports no match. MegController.missed sees byVoice with no question and calls life.close() with no words.

**Do:** In BestEars.listen, note when the cloud gave up for Network, NoCredit or KeyRefused in this listen. If the phone's recogniser then ends in NO_MATCH or SPEECH_TIMEOUT, report a new code, Ears.LOST_WORDS. In MegController.missed handle it before the silent close: once per stand-in episode say "I lost the connection there. Say it again?" / "Connection kat gaya. Phir se boliye?" and reopen the mic. After that first time in an episode, show the caption without speaking. The limit matters: with the cloud gone, a false wake cannot be told from a real one, and ReplyGate exists because she once talked at random. Plain silence after a wake stays silent. Tests in BestEarsTest and HearingTurnTest.

## M12. She falls back to English when a Hinglish driver's call, route or listening goes wrong

Value 4, size M, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MapWait.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt

**Seen:** Read in code. watchTheCall announces Replies(Lang.En).callDidNotStart(). begin() resets questionLang to En on each new command, so "didn't catch", "couldn't hear" and the timeout line are English. notOnMap() uses Lang.En. MapWait.answered() uses Lang.En once the turn is over, and Turn.later(says) carries no language, so a Hinglish "route taiyaar" is spoken as English. lingerThenClose speaks map notices as Lang.En. CarWatch uses ServiceReplies(Lang.En) and RoutineReplies(Lang.En). The Hinglish words exist for all of these.

**Do:** Keep driverLang in MegTurnLife (En at first, stored in preferences) and set it in heard() from the detected language of a fresh command only. begin() sets questionLang = life.driverLang. Use it in watchTheCall (captured when the call is placed), duringCall, notOnMap and MapWait's late answer. Turn.later and life.mapNotice carry a language. CarWatch reads it for the usual trip and the service reminder; backlog 34 needs the same value for its start-up line. Car safety alerts stay in English, as CarAlerts has no Hinglish text. Test: "mom ko call karo" with no call starting ends with "Call nahi laga. Phone connected hai?".

## M13. A reminder missed by more than a day is erased in silence at the next start

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegReminders.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegRemindersTest.kt, docs/SECURITY.md

**Seen:** MegReminders.look() marks anything over 12 h late as missed. With nothing else due it calls book.tidy(t) in the same look, and tidy() drops every missed reminder whose due time is 24 h or more ago. A Friday 6 pm reminder with the car next started on Monday is marked and deleted at once: not spoken, not on the Notes page, not in "what are my reminders". The class comment says the list keeps it as missed. The existing test uses 13 h. Backlog 34 ("missed reminders" in the start-up line) would find nothing to say.

**Do:** Add missedAtMs to Reminder and as an eighth column in reminders.tsv (absent in an old file: counts as found now). tidy() keeps a missed one for 7 days after missedAtMs; a said one still goes after a day. Let backlog 34 speak it. If 34 is not built this round, say one line at the first free look after a start ("While the car was off you missed: call Rahul, Friday 6 pm", and "2 more") and mark it told. Test 63 h late: still listed as missed after the look, said once, not again after a restart. Update the reminders.tsv row in SECURITY.md.

## M14. The Notes page says "Kept on this unit only", but her last 8 notes go out with every chat question

Value 4, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegChat.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, docs/SECURITY.md, app/src/test/java/dev/kuntal/cockpit/voice/MegBrainTest.kt

**Seen:** The line is in the picture Settings-Notes@Dial+day and in MegSettings.kt. MegKnows.facts() passes memos.all(), and MegHarness.facts() writes the last 8 into the system prompt sent to OpenRouter. So "tell me a joke" also sends a saved locker code. docs/SECURITY.md does not list notes among what the chat is sent.

**Do:** (1) In MegChat.talk, send only the notes the question is about: facts().let { it.copy(memos = Memory.find(it.memos, text)) }. Memory.find matches on keywords, and direct note questions are already answered by the grammar without the chat. (2) Change the page line to "Kept on this unit. One you ask about may go to her online chat and voice" and check that it fits. (3) Add notes to the SECURITY.md list. Tests: the messages for "tell me a joke" do not contain a saved 4512; those for a question about the locker do.

## M15. Screen control never says that the other app's screen, at times as a picture, is sent online

Value 4, size S, risk (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ScreenControlPage.kt

**Seen:** The picture Settings-Screen@Dial+day shows only "Meg reads and operates other apps when you ask" with the switch On, and a third of the page empty. ScreenText sends up to 6,000 characters of the app's text each step, and wantsPicture() adds a picture for maps, videos and screens with few labels or one big image. SECURITY.md says so; the app does not. The default blocked list is payment and bank apps only, so WhatsApp chats can be read. Nothing is read until the driver also turns on Android's Accessibility switch.

**Do:** Switch help: "When you ask, that app's screen goes to her online chat to be read". Under Blocked apps, in the empty space, add two lines: "She sends the words on that screen, and sometimes a picture of it, to OpenRouter. Password fields and blocked apps are never sent. To keep an app private, block it." Check the lengths in the Settings-Screen render.

## M16. She says "Playing Kesariya on YouTube Music" without checking that anything started

Value 4, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegSongs.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/SongStart.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/PlayWait.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/data/PlayWatch.kt

**Seen:** MegSongs.play returns null as soon as playSearch has sent the request, so the planned reply is spoken at once. effects.startingMusic, the only thing that starts PlayWait, is set for Effect.Media alone (MegEffects.kt:105). When YouTube Music opens its own screen, SongWatch's GiveUp maps to Unit, so she stays silent after 20 s of nothing. docs/VOICE.md:689 says she reads the new track and says it; she does not.

**Do:** Two cases on the quiet path. (1) Nothing sounded before the request: set startingMusic so PlayWait holds the reply. Let the wait run to 10 s while the player reports buffering or connecting, or YouTube Music opens over a song that is only loading. (2) Music was already sounding, so sound proves nothing: keep the immediate reply but remember title and artist and look at the session for up to 8 s. If neither the track changed nor the position restarted, or MediaState.error is set, say "YouTube Music didn't start Kesariya" through announce when canAnnounce, else in the notice band. Give SongStart's GiveUp the same line. A new turn cancels both. Keep the rule pure, beside PlayWatch, and test both cases. Do it after the engine-sound fix, which breaks the same check.

## M17. On a dead hotspot Meg stays silent about 10 s before saying she can't reach her chat

Value 4, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/BrainClient.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/BrainWire.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegVoiceChoice.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/speech/BestEars.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CloudCredit.kt

**Seen:** BrainClient's streamed ask turns any IOException, a connect timeout included, into STREAM_BROKE and then sends the whole request again: 3 s + 3 s of connecting. CloudSpeech then spends up to 4 s connecting to say the apology. The ears' network rest (BestEars) is not shared with the brain or the voice. online() checks only NET_CAPABILITY_INTERNET. The read timeout restarts at every byte and comment lines are skipped, so a stalled provider can run to WORK_MS (20 s). Read in the code, not timed.

**Do:** 1) When no HTTP status ever came back, do not repeat the request; keep the repeat for streams that broke after a 200. 2) A small process-wide CloudLine, down for 60 s after the brain or voice could not connect, cleared by any success: while down, one try with about 1.5 s to connect, and cloudVoice() returns null so the phone's voice speaks at once. 3) Correction: the ears' 300 ms probe is too strict to silence her real voice. It may only shorten the brain's connect timeout. 4) One budget of 8 s to the first real data line; comment lines do not extend it; past it return Unreachable so OfflineAnswers still runs. 5) ServerSocket tests: refused, silent, and keep-alive comments only.

## M18. The insurance, PUC and service reminder gets one try per process

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt

**Seen:** CarWatch.alerts asks ReminderDay.firstToday(LocalDate.now()) once, before its loop. A launcher process that lives for days never asks again, and a start with an unset clock spends the only try. routines() times the start with the wall clock, so a clock correction shifts it.

**Do:** Move the check into the loop, behind WallClock.plausible, with the last date kept locally. Time routines with elapsed() and make no offer until the clock is plausible. Three tests: next day in the same process, clock set late, and once a day only.

## M19. In Lite, switching off "Service reminder" also silences the speed and break reminders

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/test/java/dev/kuntal/cockpit/CarWatchRemindersTest.kt, docs/teams/car.md

**Seen:** CarWatch.reminders has `.takeIf { on }` on the car alerts setting. In Lite that same switch is labelled Service reminder, and the Driving page never says the speed and break reminders depend on it.

**Do:** Corrected: the master mute is documented (docs/teams/car.md) and tested (carAlertsOffSilencesBoth) in the full app, so keep it there. Use `.takeIf { on || !feed.settings.carData }` so only Lite changes. Add "speed and break reminders" to the Car alerts help text in the full app. Add a Lite test and update car.md.

## M20. In an upright app, Meg's run pill and STOP go tiny or off the screen

Value 4, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/ScreenRunWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/MegPanelWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/voice/ScreenRunLayout.kt, app/src/main/java/dev/kuntal/cockpit/ui/voice/MegPanel.kt

**Seen:** Windows.open reads the display size once. ScreenRunLayout scales by min(w/1280, h/800), so a 1080 px wide upright phone gets about 0.84 instead of 1.35, and FLAG_LAYOUT_NO_LIMITS lets the window run off after a turn. MegPanelWindow is built the same way. Read in code, not run on a phone.

**Do:** Upright: scale by min(w/800, h/1280) and cap widths at 768 design px. Respect the cutout inset. Lay out again from a DisplayListener. Tests at 1080x2340 that STOP is on screen and at least 42 design px.

## M21. She says "Calling 112", but Android only opens the dialer and waits for a tap

Value 4, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/TaskLauncher.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SpokenDigits.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** Planner.call makes Effect.Call at once for any spoken number of 3 digits or more, with "Calling 112.". TaskLauncher.call returns Handoff.Done whenever TelecomManager.placeCall does not throw. For an app that is not the default dialer, Android's Telecom does not place an emergency number: it opens the system dialer with the number filled in (known from Android's source, not tried on a device here). Eight seconds later watchTheCall says the call didn't go through. The right words already exist (Replies.dialerReady, used for Handoff.NeedsTap). A phone with no SIM is also refused first (noSim), although 112 can work without one.

**Do:** In TaskLauncher.call, check for emergency numbers first: 112, 100, 101, 102, 108, plus TelephonyManager.isEmergencyNumber on API 29+ in runCatching. For those, skip noSim, open ACTION_DIAL when a screen may be started, else use placeCall (the system opens its own dialer), and return NeedsTap in both cases. She then says "The dialer is open with the number. Tap Call." and the 8-second check does not run. That one tap is also the guard against a child's prank. With no dialer at all, say "Dial 112 on your phone". Add a Robolectric test for the intent and the words. On the S24, check only that the dialer opens; never place the call.

## M22. Turning off "Car alerts" also silences the speed and break reminders, and no screen says so

Value 4, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, docs/teams/car.md

**Seen:** CarWatch.reminders() drops every reminder with takeIf { on }, and on is settings.spokenAlerts. The switch's help lists only "Engine hot, battery, low fuel and new fault codes" (seen in Settings-Meg@Dial+day.png). In Lite the same switch is called "Service reminder: Says once a day what is due", so turning off the PUC line kills the speed warning. The Driving page never reads it. It was done on purpose, but it is written only in a code comment and docs/teams/car.md.

**Do:** Remove the takeIf { on } from CarWatch.reminders(). Each reminder already has its own Off chip and can be turned off by voice. Keep on for faults, alerts and the service line. Update the code comment, the 'alerts off' case in CarWatchRemindersTest (alerts off with a limit of 80 speaks; limit Off does not) and the sentence in docs/teams/car.md.

## M23. Telling Meg your own birthday can erase someone else's, and she never brings any up

Value 4, size M, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/MegMemory.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MemoryTalk.kt

**Seen:** MegMemory.kt drops an older note when it shares more than half its keywords with the new one. "My birthday is on 5 January" has three keywords and shares "birthday" and "january" with "Priya's birthday is on 12 January", so Priya's note goes. Two people born on the same date also collide. Two named people on different days of one month do not. This follows from the counting rule; no test was run. Nothing reads a note's date back on the day.

**Do:** For notes that hold a date or a name, replace the old one only if the person is the same ("my" counts as a person). Add tests for both collisions and for a real correction ("Priya's birthday is on 13 January"). Then on the day, add one line to the planned start-up message (backlog 34), once, waiting for a turn, a call and Meg like everything else she says by herself.

## M24. A turn prompt spoken while she listens goes into her microphone as if the driver said it

Value 3, size S, bug (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/data/AudioArbiter.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/speech/BestEars.kt, app/src/test/java/dev/kuntal/cockpit/data/AudioArbiterTest.kt

**Seen:** Read in code. The arbiter knows only voices that speak. While Meg listens, nothing is playing, so AudioArbiter.say() plays any Nav part at once, and TtsNavSpeaker.say checks only for a call. CloudEars.record sends every frame, so "In 300 metres, turn left" joins the command and keeps the listen open. No test covers it.

**Do:** Use the listen(on) state from the music item and build it in the same change. While she listens, a Nav part that is not urgent waits in the queue and plays when the listen ends, before her reply; the existing fresh() check drops it if the turn has gone by. An urgent "now" prompt still plays at once. Do not write silence into the recording during it, as was proposed: the end-of-sentence check would take that for the driver being quiet and cut the command short. Arbiter tests: a waiting prompt, an urgent one, and one gone stale.

## M25. She talks over the song to say "Next song.", "Playing." and "Louder."

Value 3, size M, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegDailyTest.kt, docs/VOICE.md

**Seen:** Replies.media, louder and quieter are fixed lines, and told() speaks every one through finishWith, with the music ducked. For "play", PlayWait waits until music is heard and then says "Playing." over it. MegDailyTest fixes "Paused." and "Next song.". There is a design line the finding missed: VOICE.md:362-364 says every result carries a short spoken text, shown as a caption too. So this changes a written design and needs that line updated.

**Do:** Add MegTurnLife.finishShown(heard, says): remember, show the caption, then lingerThenClose, with no speaker call. Use it in told() when talk == null, nothing failed, and every effect is Media, SetVolume, StepVolume, SeekBy or Restart, and only when music was on just before or is on now. Keep speaking failures, "already at full volume", shuffle, repeat, like, and volume with nothing playing. lastWords must still remember the line, so "say that again" works. Update VOICE.md and the MegDailyTest lines, and add a test that the voice stays silent. Build it after the sealed-result item.

## M26. After "Nothing was done", her chat's second answer is spoken without the false-claim check

Value 3, size S, risk (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegChat.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/MegTurnTest.kt

**Seen:** In MegChat.answered a first answer with no command is checked by MegClaims.claims. When the model sent only phrases the car cannot do, or a leaked joke, retold() speaks whatever comes back: neither the `again.asks` branch nor the finish branch calls claims(). Only a prompt sentence (REPORT_RULE) stands in the way. No recorded case of the model doing this was found; the open path is what is confirmed.

**Do:** Add nothingDone: Boolean = false to retold() and pass true from the leaked and cannotDo calls. When it is true and MegClaims.claims(again.text), finish with MegBrain.didNotDo(lang), Mood.Sorry, keep = false, before both branches. Rounds after real effects stay as they are, since their claims can be true. Extend MegTurnTest.whatTheCarCannotDoIsSaidNotPretended with "Done, AC on!" and with one that ends in a question.

## M27. Cockpit's own engine sound counts as music, so Meg says "Playing." to silence

Value 3, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/SongStart.kt, app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt, app/src/test/java/dev/kuntal/cockpit/source/MediaDailyTest.kt

**Seen:** EngineSoundPlayer plays with USAGE_MEDIA and CONTENT_TYPE_SONIFICATION. musicOn() (SongStart.kt) and soundPlaying() (SessionMediaSource.kt) both count any USAGE_MEDIA player. With a style on and rpm present, PlayWatch answers Heard on its first look, and SongWatch gets before = true and brings Cockpit back at 5 s whether or not the song started. Engine sound is off by default and absent in Lite, so only a driver who chose a style meets it. Read from code.

**Do:** One pure rule in data/, isSong(usage, contentType): usage is MEDIA or UNKNOWN, and contentType is not SONIFICATION. Use it in musicOn() and soundPlaying() so the duplicate goes. As far as I know Android keeps the content type in the list it gives ordinary apps; check once on the S24. Leave the track on USAGE_MEDIA; changing it to USAGE_GAME is not needed. Tests: a lone media + sonification player is false; media + music, or unknown content, is true; PlayWait with only the engine ends in Silent.

## M28. A call that rings while Meg is working drops the request, and she never mentions it afterwards

Value 3, size M, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegWatch.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MapWait.kt

**Seen:** CallWatch runs plain close(). That cancels the brain and calls forget(), which clears the question and calls maps.abandon(), so a route being looked up stops. After the call WakeArming only restarts the wake word; nothing keeps what was asked. Not in the backlog.

**Do:** Give CallWatch its own handler. Before closing, if the turn has a parsed command whose effects have not run, or a map look-up is pending, keep that command, its text, language and time. Keep nothing for unparsed speech, finished effects, or a call she placed herself (Effect.Call). WakeArming reports the end of the call. If the kept command is under 10 minutes old and canAnnounce and TurnHold allow it, offer it once: "The call cut in. You asked: take me to Phoenix Mall. Shall I?" with Question.Confirm. Nothing runs without a yes, and any new turn clears it. Add a Hinglish line. Tests: one offer after a cut look-up; "no" does nothing; a finished command is never offered; over 10 minutes, nothing.

## M29. A reminder or car alert cut off by a call counts as said and is never repeated

Value 3, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegReminders.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt

**Seen:** MegReminders.look runs book.mark(saidMs) before say(). announce() has no way to report that it was cut. AlertQueue.next removes the alert before it is spoken, and CarAlerts.episode has already set active and lastSaid, so the same episode is not raised again. CallWatch and the arbiter's onLost both close the turn. The existing test covers only a reminder that comes due during a call.

**Do:** Add onCut to announce(), kept in MegTurnLife while that announcement speaks and cleared when it finishes. Call it only when the call watch or the arbiter's onLost closes the turn, not on the driver's tap or BACK. MegReminders then puts the reminder back to unsaid (a new ReminderBook.unsay, since mark() cannot clear saidMs). The alert ticker puts the alert back in its queue with its original time, so the 10-minute limit holds. Tests: a call 1 s into a reminder means it is said once more after the call; a dismissing tap does not repeat it; an old alert is dropped.

## M30. A contact's second mobile number cannot be reached, and the phone's default number is ignored

Value 3, size M, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/ContactsReader.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** Planner.dial rings the first number when all are of one kind. ContactsReader.load reads no IS_SUPER_PRIMARY and sorts by name only, so which number is first is chance; Home's Call shortcut takes the first mobile as well. I ran the grammar: "call mummy second number" becomes Call("mummy second number"), a contact nobody has.

**Do:** In ContactsReader.load read Phone.IS_SUPER_PRIMARY and put that number first, so Meg, messages and Home's shortcut follow the phone's own default. Keep dialling the first without a question (PlannerTest holds that). In SpokenNumberType.after accept a trailing "second / other / doosra / dusra / doosre number" and dial the contact's second distinct number. With only one, say "Mummy has only one number" and ring nothing. A bare "doosre number pe call karo" with no name needs the last contact called, so leave it out of this item.

## M31. One failed weather fetch at engine start leaves Meg without weather for 15 minutes, and old weather is told as "now"

Value 3, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegWorld.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/WorldFacts.kt

**Seen:** MegWorld.refresh sets fetchedAt after every fetch that had a position, even when both answers were null, and then does nothing for KEEP_MS = 15 min. On failure the old value stays with no age limit, and WorldFacts.sentence always says "Weather there now".

**Do:** Stamp place and weather separately, each only on success; after a failure allow another try 30 s later. In sentence(), leave out weather older than 60 min, say "about N minutes ago" between 20 and 60, and leave out a place older than 30 min. Put the timing in a small pure class with the clock passed in. Tests: a retry after 31 s; no refetch for 15 min after a success; weather 9 hours old is not mentioned. It still asks only when the driver talks to her, so no new data leaves the unit.

## M32. Tapping a second voice during the first sample plays nothing

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegTurnLife.kt

**Seen:** pickVoice calls announce, which returns unless Meg is Idle. She stays Speaking through the sample and a further 2.5 s linger, so comparing voices one after another gives silence, with nothing to say why.

**Do:** Corrected: close the current turn first only when what she is saying is her own settings sample and there is no call, so a car alert is never cut off by a tap in Settings. The same in setChat(true). Test the second tap, and a tap during an alert.

## M33. Microphone refused and no phone recogniser: Meg says "I couldn't hear that" and never asks for it

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/speech/BestEars.kt, app/src/test/java/dev/kuntal/cockpit/voice/android/speech/BestEarsTest.kt

**Seen:** With cloud hearing, a microphone that cannot open ends as CloudMiss.NoMic and then ERROR_AUDIO. Only ERROR_INSUFFICIENT_PERMISSIONS leads to askForMicrophone in MegController. A phone with a recogniser, such as the S24, gives the right code, so this concerns head units without one.

**Do:** Give BestEars.listen a micAllowed check before it tries any ears, and report ERROR_INSUFFICIENT_PERMISSIONS when it is false. Test.

## M34. In the phone demo the speed and break reminders can be set but never speak, although the GPS speed is there

Value 3, size M, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt

**Seen:** CarWatch.reminders() takes the speed only when link == Link.Connected. The default source is the simulator, whose link is Simulated, so the speed is always null in the demo. The Driving page still offers 60 to 120. "Louder with speed" on the same page does use the real GPS (MusicVolume.kt). Leaving out the simulator is deliberate; leaving out a real GPS speed is explained nowhere. Lite is fine, because its source is the GPS.

**Do:** Add realSpeedKmh to CarFeed, filled in CockpitViewModel.kt with SpeedPick.onMap(SpeedFeed.read(state, LocationFeed.of(app))), and use it in reminders(). Do not reuse the feed's existing speedKmh: it falls back to the simulator's. Hold the GPS under its own holder while Cockpit is in front and either reminder is on, and release it otherwise. Tests: the simulator at 120 with no fix says nothing; the simulator with GPS fixes at 90 and a limit of 80 speaks; Lite is unchanged.

## M35. On a locked phone Meg still places calls and reads out private notes to anyone who calls her

Value 3, size M, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegParts.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LockRule.kt, docs/SECURITY.md

**Seen:** No code under app/src/main uses KeyguardManager or isDeviceLocked. MegService keeps the wake word armed behind other apps. MegController.woke() goes straight to begin(), and calls go through TelecomManager.placeCall, which needs no screen. Notes, parking and reminders are spoken aloud. Phone only; the head unit has no lock screen. Read in code, not run on a phone.

**Do:** Add locked: () -> Boolean to MegParts (KeyguardManager.isDeviceLocked) and a pure LockRule in voice/core. The proposed fix would harm the driver: nothing in the app keeps the screen on, so a phone in its holder can lock in the middle of a drive, and "Unlock the phone first" would send him to the lock screen at speed. So apply the rule only when locked, not moving by a real speed (SpeedPick.onMap, never the simulator) and with no route running. Then calls, messages, notes, reminders, parking, screen control and chat get "Unlock the phone first"; volume, media, stop and say-again still work. 112 and the help phrases always work. Check in heard() before planning or chat, and before planning an answer to an open question. Tests: locked and parked refuses, locked and moving works, unlocked is unchanged.

## M36. Turning "Screen control" off leaves Android's accessibility service switched on

Value 3, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/source/ScreenService.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ScreenControlPage.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/test/java/dev/kuntal/cockpit/source/ScreenServiceTest.kt

**Seen:** The toggle in ScreenControlPage.kt only flips the setting. ScreenService never checks it, and nothing in the repo calls disableSelf(). docs/teams/findings/guard.md admits events keep coming with screen control off. She does refuse to read or act, so nothing is misused. That some Indian bank and UPI apps refuse to open beside a sideloaded accessibility service is general knowledge, not tested here.

**Do:** In ScreenService, collect the settings while connected and call disableSelf() when screenControl goes false. In onServiceConnected set screenControl to true, because switching it on in Android is the driver's yes. The cost must be said: turning it back on then needs Android's Accessibility page, by voice too. So the off help reads "Off, in Android too. Turning it on opens Android's switch", turning it on while not connected opens accessibilityPage(), and her spoken "on" says Android's switch is needed while hands are null. When on, the first row may add "If a bank app won't open, switch this off". Robolectric test: setting off leads to disableSelf and hands null.

## M37. Screen control never says it sends the other app's text or picture online, and Chat "Off" does not stop it

Value 3, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ScreenControlPage.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegBrain.kt

**Seen:** ScreenControlPage.kt says only "Meg reads and operates other apps when you ask". ADR-0016 says what is on screen goes to the model provider, but no screen does. MegScreen.refusal checks the service, the switch, the key and the network, never megChat. The Chat row says "Small talk and questions; needs internet" and names nobody. Backlog item 15 already accepts that "Settings names the company behind the model", and it does not yet.

**Do:** Words only. Screen control on: "When you ask, that app's text or a picture goes to her chat model". Off: "Off: she reads no other app". Chat on, with a key: "Your words go to Tencent's model, via OpenRouter". Chat off: "Commands only. Screen control has its own switch". Keep the company name in one constant beside MegBrain.MODEL, with a test that it matches the MODEL prefix. Check that each line fits the help width. This also closes the last line of item 15.

## M38. Asked for a screen Lite leaves out, Meg blames the unit

Value 3, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt, app/src/main/java/dev/kuntal/cockpit/data/ShellNav.kt

**Seen:** MegEffects.openScreen answers every failure with "... didn't open on this unit; Apps on Home has everything that's here." In Lite, "open parking sensors" sends the driver to look for a screen that is left out on purpose.

**Do:** Before opening, check the screen against the ones this build has. For one that needs the car, say "This app doesn't read the car, so there is no parking screen here" in both languages. Keep today's line for real failures. "Drive" and "speedometer" open the new dial once Lite has it. Test every screen name in the Lite build.
