# Core: what a driver does with the shell every day, and the test that walks it

The owner's set-up: Samsung S24, the demo build, Meg by voice, Maps and YouTube Music in front most of the drive. The shell is
everything around the screens: start-up, which screen is shown and how the driver gets there (dock, HOME, BACK, Meg), the quick
panel, notices, standby, day and night, and the app's life behind other apps and through process death.

Each journey is walked end to end as far as the JVM goes, from a realistic device state:
- by voice: the words as speech recognition hands them over (fillers, Hinglish, dropped words) -> `LocalGrammar` -> `Planner` ->
  `MegEffects` -> the shell's `MegHost` -> `ShellNav` -> the screen the driver really ends up on (`data/CoreDailyTest.kt` for the pure
  chain, `lifecycle/ShellDailyTest.kt` through the real activity, `voice/android/ShellChatTest.kt` for what the chat model does when
  the grammar misses);
- by hand: taps, keys and lifecycle on the real `MainActivity` (`lifecycle/ShellDailyTest.kt`, `monkey/*`).

The rule under all of them: what the driver sees and hears is what happened. Meg says "Opening X" only when X opened.

## By voice, through the pure chain (`data/CoreDailyTest.kt`) and the chat model (`voice/android/ShellChatTest.kt`)

| # | What the driver does | Device state | Test |
|---|---|---|---|
| V1 | "Open drive", "drive kholo", "dashboard dikhao", "switch to drive", "open speedometer" | on Home | CoreDailyTest `open drive, drive kholo...`; ShellDailyTest |
| V2 | "Umm open the settings please", "uh open settings", "okay so settings kholo" | on any screen | CoreDailyTest `fillers and politeness...` |
| V3 | "Show me the dashboard", "open up settings", "open music" | on any screen | CoreDailyTest `show me the dashboard...`, `open music...` |
| V4 | "Go home", "home pe jao" (the screen); "take me home" (a route) | on Drive | CoreDailyTest `go home and home pe jao...` |
| V5 | "Open my trips", "open parking", "open diagnostics", "open equalizer" | on Home | CoreDailyTest `trips, parking, diagnostics...` |
| V6 | "Open phone" / the dock's Phone | phone with a dialer; head unit without one, Demo data on / off | CoreDailyTest `the phone opens the device's own dialer...` |
| V7 | "Open radio" | no radio app, Demo data off | CoreDailyTest `open radio on a unit with no radio app...`; ShellDailyTest |
| V8 | "Volume 15", "louder", "awaaz badhao", "mute", "unmute" | phone (15 steps) and head unit (30 steps) | CoreDailyTest volume tests; ShellDailyTest (the system volume really moves) |
| V9 | "Volume 100" on the phone | 15-step scale | CoreDailyTest `volume 100 on a 15 step phone...` |
| V10 | A shell request the grammar misses ("back to home", "make it louder") | chat on/off, no key, offline, slow, a reply that claims without acting | ShellChatTest |

## Through the real activity (`lifecycle/ShellDailyTest.kt`, driven by `lifecycle/ShellRig.kt`)

Read back from the shell (`DebugHooks.shown`, `DebugHooks.notice`), the words on screen and the pixels; what really happened from the
system (the AudioManager, the intent that brought the app back, the process core).

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 1 | Opens the cockpit | first launch, no microphone grant | `firstLaunchPlaysTheSplashThenHomeAsksForTheMicOnceAndArmsMegOnlyAfterTheFirstFrames` |
| 2 | Presses HOME in Maps | quick panel or Meg left open, activity stopped | `homeFromAnotherAppComesBackHomeWithNoSplashAndNothingOpenOverIt`, `homeFromAnotherAppClosesMegToo` |
| 3 | "Hey Meg, open drive", "drive kholo", "umm open the settings please" | Home | `megOpensDriveAndSettingsFromHomeAndSaysSo` |
| 4 | "Open the drive screen" with Maps in front | activity stopped; or gone (swiped away, Meg's service alive) | `aScreenAskedForWhileBehindMapsOpensAndTheAppComesToTheFront`, `aScreenAskedForAfterTheActivityWasGoneOpens...` |
| 5 | "Open radio" | Demo data off, no radio app | `openRadioWithNoRadioAppAndNoDemoDataSaysSoAndChangesNothing` |
| 6 | "Volume 15", "louder", "mute", "unmute" | music stream at 3 | `volumeByVoiceChangesTheSystemVolumeAndSaysWhatTheBarShows` |
| 7 | BACK / HOME while Meg listens or speaks | Drive, Trips | `backWithMegOpenClosesHerAndKeepsTheScreen`, `homeWithMegSpeakingClosesHerAndGoesHome` |
| 8 | Back from another app after 10 s and 70 s | Simulator, Drive | `backFromTenSecondsAndSeventySecondsInAnotherAppSameScreenLiveAndNeverConnecting` |
| 9 | The phone kills the app on Drive / Settings / Split, Meg half-open | process death | `processDeathOnDriveSettingsAndSplitBringsTheSameScreenBackWithNoSplashAndMegClosed` |
| 10 | Reads a notice raised during the splash, or while Meg answers | crash record at start; no radio app | `aNoticeRaisedDuringTheSplashShowsAfterIt`, `aNoticeRaisedWhileMegIsOpenIsStillReadableAfterSheCloses` |
| 11 | Night look Always -> Never -> Sunset while driving | Drive | `nightLookChangesWhileDrivingKeepTheScreenAndFollowThePalette` |
| 12 | Low memory | activity destroyed while stopped | `destroyedWhileStoppedAndRecreatedKeepsTheProcessCoreAndTheTrips` |
| 13 | Rotates the phone with the quick panel open | Drive | `theQuickPanelStaysOpenAcrossARotation` |
| 14 | BACK as Meg's caption runs out | Drive | `backPressedAsMegClosesByHerselfIsNotSwallowed` |
| 15 | "Open drive" to a sleeping unit | Standby | `megWakesTheUnitFromStandbyStraightIntoTheScreenAsked` |

## What broke, and the fix (CockpitApp.kt)
- A notice raised while Meg's layer was up ("No radio app found on this unit", as she said "I couldn't open the radio") ran its
  2.5 s out under her caption and was gone when she closed. It now waits for her to close, as it already waited for the splash.
- BACK in the frame in which Meg closed by herself did nothing: her layer's BACK handler was still registered for that frame and
  found nothing to close. It now falls through to the screen's BACK.
- The `DebugHooks.notice` seam held the notice only until it was posted (one frame), so a test reading it after a settle saw null.
  It is now the notice pill on screen.

## Test-runtime traps (not app bugs, but they make tests lie)
- androidx keeps one AndroidViewModelFactory per JVM, built with the first test's Application: later tests' ViewModels read that
  test's files and key the process core on it. ShellDailyTest resets it (`freshViewModelFactory`).
- Meg is a process singleton holding the first Application: reset per test (`freshMeg`).
- MainActivity handles rotation, night mode, font scale and locale itself (manifest configChanges): `ActivityController.recreate`
  is not what a rotation does; `ShellRig.rotate` changes the configuration instead.

## Everything this round found

Fixed, each with its test (in our area unless marked):
- **"Open radio" said "Opening Radio." on a unit with no radio app and Demo data off**, while the screen said "No radio app found".
  Every screen request (dock, Home's tiles, Meg) now goes through `data/ShellNav.kt`; the shell's host reports `opened`, and
  MegEffects says "I couldn't open the radio on this unit." (MegController.kt / MegEffects.kt: a property and four lines, voice team.)
- **A notice raised while Meg answered was lost** under her caption. It waits for her to close.
- **BACK in the frame Meg closed by herself did nothing** (pressed twice). It falls through to the screen's BACK.
- **Fillers sent shell commands to the chat model** ("umm open the settings please", "uh open settings", "okay so settings kholo"), and
  "show me the dashboard", "open up settings", "open music" missed. (LocalGrammar.kt / MegCommand.kt: three lines, voice team.)
- **A chat reply that claimed an action without calling act was spoken** ("I've opened the settings for you", "Volume set to 10",
  "Radio chala diya!"): the driver heard "done" and nothing changed. It is no longer spoken; the model is told nothing was done and
  says so, or she says she could not. (MegChat.kt, voice team: a claim check of about 30 lines; it catches claims by wording, so a
  claim phrased some other way could still slip through.)

For the voice team (not fixed):
- Grammar gaps (each goes to the chat model today; with no key, "Hey Meg, car status" gets silence): "back to home" / "home screen"
  -> open home; "car status" -> open car; "parking sensors" -> open parking; "maps and music" / "maps aur music" -> open split;
  "show speed" -> open drive; "open settings menu", "settings" -> open settings; "make it louder" -> volume up; "half volume" ->
  half the scale; "radio chalao" -> open radio.
- "Louder" at the top of the scale still says "Louder." and nothing moves; neither "louder" nor "quieter" says the number the bar
  shows (Planner.kt:132, MegEffects StepVolume).
- A clear shell request after "Hey Meg" with no chat key closes silently; the fallback after a refused claim is the generic "something
  went wrong" line.

## Meg's screen control: her hands in other apps (ADR-0016)

Core builds the hands (`source/ScreenService.kt`, the accessibility service; its rules in `source/ScreenReader.kt`); team meg's loop
decides what to do and says it. These walk each everyday task through the hands step by step as the loop would (look, one act,
settle, look again), on a small model of the real app that changes its screen the way the app does before the service hears of it,
so the next look is what really happened (`source/ScreenDailyTest.kt`). The rules one by one: `source/ScreenReaderTest.kt`; the
Android binding (the real AccessibilityNodeInfo, the service's lifecycle, the manifests): `source/ScreenServiceTest.kt`.

| # | What the driver asks | Device state | Test |
|---|---|---|---|
| S1 | "Reply to Aarav, on my way" | WhatsApp chat open, Cockpit behind | ScreenDailyTest `reply to Aarav on WhatsApp...` (typed, sent, the field empty again) |
| S2 | "Play Raabta" from a list that has to scroll | YouTube Music library | ScreenDailyTest `pick a song further down...` (rows named by their songs) |
| S3 | "Turn on Wi-Fi" | Android Settings | ScreenDailyTest `turn on Wi-Fi...` (the switch reads off, then on) |
| S4 | Anything, with the bank app in front | blocked list (payment and banking by default) | ScreenDailyTest `the driver opens their bank app...`; ScreenReaderTest `a blocked app...` |
| S5 | "Sign me in" | a sign-in screen with a password field | ScreenDailyTest `a sign-in screen...`; ScreenReaderTest `a password field is hidden...` |
| S6 | The driver grabs the screen mid-task | a run in progress | ScreenDailyTest `the driver touches the screen mid-task...`; ScreenReaderTest touch tests |
| S7 | "Meg, what's on the screen" with only Cockpit showing | Cockpit in front | ScreenDailyTest `with nothing but Cockpit on screen...` |
| S8 | Screen control switched off, or the service not enabled | Settings off / Android switch off | ScreenReaderTest `screen control off or the service gone...` (OFF, never "done") |

## The trip in progress through a killed process (ADR-0008 part 4)

The real hub, recorder, trips file and checkpoint file, a fake adapter and a virtual clock; a killed process is a scope cancelled
with no goodbye, the next one a new hub over the same files (`data/TripCheckpointTest.kt`).

| # | What the driver lives through | Device state | Test |
|---|---|---|---|
| T1 | Driving, Android kills the app, reopened within a minute: the trip shows the same distance and keeps counting | 10 min at 60 km/h, killed, back 45 s later | `killed mid-drive and reopened within a minute...` (Trip A goes on to the km, the drive is one trip in the history, under one id) |
| T2 | Reopened next morning: yesterday's trip is in the history, once | killed after 12 min, back 11 h later, then restarted again | `reopened next morning...` (closed at its last checkpoint, Trip A goes on, a second restart adds nothing) |
| T3 | A head unit that boots with its clock in 1970 | killed, restarted with no time yet | `with the clock not yet set...` (the open trip is taken as over, never joined to a later drive) |
| T4 | The engine goes off | the adapter stops answering | `the engine goes off...` (saved once, nothing left open, Trip A kept) |
| T5 | Restarted, parked for a quarter of an hour, then a new drive | no drive within ten minutes | `a restart that does not drive on within ten minutes...` (two trips, apart) |
| T6 | The demo build's simulator | Demo data, simulator | `the simulator is never checkpointed...` (no demo trip saved, the real adapter's Trip A untouched) |
| T7 | A damaged or newer checkpoint file | garbage, version 2, NaN | `a damaged or newer checkpoint is ignored...` (deleted, reported, Trip A from zero) |
| T8 | Reopened at once, but the adapter refuses the first connection | the dead process's socket still held | `the first attempt to reach the adapter fails after the restart...` (one trip) |
| T9 | "Reset Trip A", and the app is killed seconds later | within the 15 s between checkpoints | `the owner resets Trip A and the app is killed seconds later...` (stays reset) |
| T10 | Engine off, then the power goes before the history is written | history file write cut off | `power cut straight after the engine went off...` (put back from the checkpoint) |
| T11 | Parked, the app killed and started every few minutes | restarts every 6 min for 18 min | `started again and again while parked...` (the old trip and a later drive stay apart) |

## Behind another app (ADR-0008 part 3)

The car link's service and the car watch: `source/VehicleServiceTest.kt` runs the real core (a real adapter selected, pointed at a
port that refuses), `CarWatchTest.kt` the watch with a real Meg (fake ears and voice) and a hosting screen, `data/HubHoldsTest.kt`
the hold rules on a virtual clock.

| # | What the driver lives through | Device state | Test |
|---|---|---|---|
| B1 | Driving with the adapter, YouTube Music in front, the coolant goes hot: the alert is spoken over the music, and the panel shows it | adapter connected, activity stopped behind the music app, Meg hosted | CarWatchTest `drivingWithTheAdapterYouTubeMusicInFrontCoolantGoesHot...` (said once, word for word; Meg's layer shows "Engine hot"; no notification) |
| B2 | Switch the source back to the simulator: the service and its notification are gone | adapter selected, then Settings > Source: Simulator | VehicleServiceTest `theServiceFollowsTheSourceUpWithTheAdapterAndDownWithTheSimulator` (started for the adapter, stopped for the simulator, not started again) |
| B3 | Back to Cockpit after the alert: nothing said twice | the activity recreated, the engine still hot | CarWatchTest `comingBackToTheFrontSaysNothingTwice` |
| B4 | Android destroyed Cockpit's screen behind Maps, then the engine runs hot | no activity, Meg not hosted (or never made) | CarWatchTest `withTheActivityDestroyed...` and `withNoMegAtAll...` (a notification that opens Cockpit, Meg not called, never a crash) |
| B5 | The phone demo: simulator, Cockpit behind other apps | simulator, no screen watching | VehicleServiceTest `onThePhoneDemoWithTheSimulatorNothingIsHeld`; HubHoldsTest `theSimulatorIsNeverHeld...` (its states not even watched) |
| B6 | Parked with the ignition off and the adapter selected | adapter silent for 10 min, no trip open | HubHoldsTest `aLinkLostForGoodWithNoTripOpenLetsGo...` (let go after 10 min, held again when the car answers) |
| B7 | Killed at the lights, restarted, the adapter not answering yet | a carried trip | HubHoldsTest `anOpenTripKeepsTheHold...`; TripCheckpointTest `the hub says a trip is open...` |
| B8 | The usual trip time, the car just started, Maps in front | Meg hosted, activity stopped | CarWatchTest `theUsualTripIsOfferedBehindAnotherApp...` (she asks); with no screen, `...IsANotificationThatDoesNotPretendToAsk` (offered once a day) |
