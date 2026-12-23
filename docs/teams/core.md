# Team core: app core and state

Area: `CockpitApp.kt`, `CockpitViewModel.kt`, `MainActivity.kt`, `DebugHooks.kt`, `source/Sources.kt`, `BluetoothTransport.kt`,
`FrozenSource.kt`, `data/CockpitData.kt`, `VehicleRepository.kt`, `Smoother.kt`, `Throttle.kt`, `WallClock.kt`, `SessionRecorder.kt`,
`TextFiles.kt`, `MegMemory.kt`, the manifest and the app's Gradle file.

How the team ran: an architect/PM pass read the whole area and ranked 17 findings by how much they hurt a driver; a QA breaker
attacked the pure data files with hostile tests (each break a failing test first, then the fix); a second QA breaker ran the monkey
for thousands of events per screen with many seeds and added storms the monkey lacked; the lead (architect) implemented the state
and lifecycle work, reviewed every diff before merging it, and ran the full gate before every push.

## The big one: the car's state belongs to the process, not to a screen (ARCH-01)

Before: the vehicle pipeline, the trip recorder and the trip / fuel / service files lived in `CockpitViewModel`. Anything that
destroyed the activity (memory pressure in the background, "don't keep activities", a crash of the UI) dropped the adapter link and
the trip being recorded, and a second ViewModel opened a second set of stores over the same files, each with its own in-memory copy
that the other's writes never reached.

Now: `CockpitCore` (one per process, `CockpitViewModel.kt`) owns `VehicleHub` (`data/VehicleRepository.kt`, pure Kotlin) and the
record stores.
- A real adapter is read for as long as the process lives, whichever app is in front: Trip A, the trip history and the link recovery
  keep going while Maps is open. A process that Android restarted for Meg's sticky service (killed behind Maps, no screen yet)
  starts the core too (`MegService.onCreate`).
- The simulator stops 5 s after the last screen stops watching (PERF-17 kept; the ViewModel no longer adds a second 5 s on top),
  unless an engine sound is chosen, which follows the simulator by design and its replay is dropped with it, so the first frame
  back is never a minutes-old reading.
- A theme or unit change never reconnects; a new adapter address does.
- One store per file, one writer thread, one in-memory copy, whatever happens to the activity.
- Test: `lifecycle/LauncherBackgroundingTest` was written to characterise the defect and said "invert me when the hub lands": it is
  inverted (6 tests: adapter still read 2 min after onStop, Trip A counts the km driven behind Maps, a trip driven with no screen at
  all is saved, the simulator stops and restarts fresh, the first live reading back is fresh with no "Connecting" flash, theme vs
  address changes).

Decision: the hub's shared state stays on the main dispatcher, as before (per sample it is a few additions); moving it to a
background dispatcher would make every Robolectric test non-deterministic (real threads instead of the paused looper) for a gain
not measured. The recording (file writes) runs on IO as before.

## What broke, and the test that proves each fix

| # | What broke | Test | Fix |
|---|---|---|---|
| 1 | Meg's spoken alerts (overheat, not charging, low fuel), routines and "how's the engine" read the screen's state, which freezes at onStop: behind Maps an alert was never spoken, or a frozen low voltage was "held" long enough to raise a false one | covered by the hub tests; reviewed by reading | they read `vm.live()`, the hub's newest value |
| 2 | Standby only counted touches as use: after HOME, BACK, the steering-wheel key or "Hey Meg, open Drive" the screen went back to sleep within 10 s; and the timer ran behind Maps, so coming back showed the clock | by reading (Compose `delay` runs on wall time in this runtime, so a 70 s Robolectric wait is not reliable) | `wake()` on every key and Meg; the loop runs only while STARTED (`repeatOnLifecycle`) |
| 3 | A dropped OBD link (no reading) counted as "parked": standby could blank the screen at 100 km/h | by reading | `LastSpeed`: the last real reading stands for 2 min |
| 4 | HOME changed only the screen: the quick panel or Meg stayed over Home, and HOME took the rear view away in reverse (BACK deliberately does not) | `monkey/HomeKeyTest` | one `home(key)` path for HOME and BACK |
| 5 | "Today" for Trips was taken once when the launcher started: days later, trips from the start day still read "Today" | by reading | read again on each screen change |
| 6 | "Reset Trip A" with the adapter away showed its notice but left the old figures until the next answer, possibly hours later | `data/VehicleRepositoryLinkTest.resettingTripAWhileTheAdapterIsAwayShowsAtOnce` | the retry wait checks the flag every 250 ms |
| 7 | A simulator that ends (a replay file) read "OBD lost" | `VehicleRepositoryLinkTest.aSimulatorThatEndsNeverReadsLost` | it stays Simulated |
| 8 | An adapter that handshakes, answers once and drops was re-initialised every second for ever | `anAdapterThatAnswersOnceAndDropsBacksOff`, `aSteadyLinkThatDropsRetriesQuicklyAgain` | backoff resets only after 30 s of answers |
| 9 | Any source failure was swallowed by `.catch { }`: a protocol bug or a missing Bluetooth permission was a silent reconnect loop | `aFailureThatIsNotTheAdaptersIsReportedAndStillRetried`, `anAdapterIoErrorIsNormalAndNotReported` | non-I/O failures go to `onError` (logged with the trace), then retried |
| 10 | Split screen, a freeform window, font size or language recreated the activity and dropped the quick panel, the night dim, a demo call | by reading the manifest | `configChanges` covers them; `quick` and `night` are saveable |
| 11 | The night dim was a second, unsaved night state: lost on recreate (sudden glare at night), or left on into the morning; a notice was the one bright thing on a dimmed screen | by reading | saved, cleared when the day colours return, drawn over the notice |
| 12 | The same notice twice in a row vanished early (its timer was keyed on the text) | by reading | `Notice` bumps a sequence on every set |
| 13 | The boot splash replayed mid-drive whenever the process was relaunched (killed behind Maps) | by reading | once per power-on (`Settings.Global.BOOT_COUNT`) on the head unit; every fresh start on the phone demo |
| 14 | A launch Bundle that does not unparcel (any app can start the exported HOME activity) survived `DevLaunch.parse` but crashed on the next extra read | by reading | all navigation extras read once, guarded (`Nav.of`) |
| 15 | The screen fixtures (`--es screen phone-call`, `quick`...) showing made-up content worked in release builds | `DevLaunchTest` (existing) still green | debuggable builds only |
| 16 | The map tile cache (folder scan, thread pool) was built on every activity start, even if the split screen was never opened; its GPS kept running at 1 Hz behind full Google Maps | by reading | built on the first visit, one per process; GPS paused while stopped |
| 17 | With Demo data on, Phone always opened the in-app stand-in, even on a phone with a real dialer | by reading | the device's own app first; the stand-in only where there is none |
| 18 | `data` built a second `CockpitData` (a second demo player and Canbox) when the settings changed between the ViewModel's first value and its first collection | by reading | one `CockpitData` per "Demo data" value |

Data layer (QA breaker, every row a failing test first: `SmootherHostileTest`, `MegMemoryHostileTest`, `CoreFilesHostileTest`):
- `Smoother`: a NaN frame time or reading made the value NaN for good; a negative tau ran away; huge opposite values overflowed to
  Infinity; near 1e7 a step rounded back to the same float, so the value never reached its goal and the glide loop drew frames for
  ever; a NaN goal also drew frames for ever. All fixed.
- `MegMemory`: a "\r" split a note on reload; a newline broke the navigation log; what was kept in memory differed from what a restart
  read back; a note said while the clock read 1970 was dropped the moment it was added at the cap (now sorted by id); "  The Office "
  was a second destination.
- `TextFiles`: a failed write left a stray `.tmp`; the temp file is now synced before the rename (power cut).
- `SessionRecorder`: a header write that failed leaked the file handle.

## Review round (an independent architect read of the whole diff)

Found and fixed:
- A process restarted by Meg's sticky service had no hub (no ViewModel yet): the drive behind Maps went unrecorded. Fixed in
  `MegService.onCreate` (one line, outside the area).
- If writing the crash record itself failed with something other than an I/O error (out of memory again, an exception whose
  `toString` throws), the previous handler was skipped and the main thread died with the process alive: a frozen screen. It is now
  handed on in `finally` (`CrashRecordTest.aCrashThatCannotEvenBeDescribedIsStillHandedOn`).
- The simulator ran about 10 s after leaving (5 s in the ViewModel, then 5 s in the hub): the ViewModel now stops at once.
- Standby went to sleep seconds after Meg answered a parked driver: Meg's layer showing counts as use.
- Meg's note stores write (and now fsync) on the caller's thread: they take a `writer` executor (see requests).
Kept as is, with the reason: launch extras that fail with a plain RuntimeException (not BadParcelableException) still crash; catching
RuntimeException is what detekt forbids, and the Android framework throws BadParcelableException for the cases seen. After the
simulator was stopped, the first frames back are old reading, then "no reading", then live: cosmetic, and only for the simulator.

## Crash-proofing that never hides a bug

`CockpitApplication` (new, `MainActivity.kt`) installs `CrashRecord` before anything else runs (Meg's sticky service can start the
process without the activity). A crash is written to `files/last-crash.txt` and then handed to the previous handler, so the app still
stops: a launcher that carried on after an unknown error could show a frozen speed as live. The next start says "Cockpit restarted
after an error" once; the file stays as `last-crash-seen.txt` for `adb pull`. Test: `CrashRecordTest` (the crash still reaches the
previous handler, installing twice does not chain, an unwritable folder never replaces the real crash, told once, bounded size).

## UI and UX changes (before / after)

- HOME: before, it changed the screen under an open panel or Meg; after, one press closes everything and goes Home. BACK still closes
  one thing at a time (that is what BACK means), and neither takes the rear view away in reverse.
- Night dim: before, lost on rotation and kept into the day, with a bright notice on top; after, kept, ended at daybreak, the notice
  dimmed with the rest.
- Notices: the same words again show for the full 2.5 s.
- Standby: wakes with the steering-wheel key, HOME, BACK and Meg as with a touch; never sleeps behind another app or at speed.
- Boot splash: not replayed mid-drive on the head unit; the first screen fades in from the background over 320 ms (none with Reduced
  motion) instead of cutting from the big oval to a full Home.

Design round (a designer reviewed Robolectric shots of every shell state, head unit and phone shape, day, night and Midnight):
- Notice pill: before, its fill was almost the card colour, so over Home's shortcuts, Drive's bottom strip or Trips' Export it looked
  like a rendering glitch, and a tap on it fell through to the card underneath (it opened Sound). After: a lighter fill than any card,
  a sky edge and a ring of the background around it (the design has no shadows); a tap dismisses it and goes no further; long
  notices wrap to two lines (880 px) instead of an ellipsis; centred on the full width where there is no dock (Standby, Parking).
- "Cockpit restarted after an error" ran out its time under the boot splash and was never seen on the phone demo: notices wait for
  the first real screen.
- "Not built yet" was a 96 px title and a dead end: now the screen's icon, a plain sentence and a 64 px "Back to Home" button.
  `--es screen maps` opens the Maps & music screen, as the dock does.
- Night dim 45 % -> 38 %: over the night colours, 45 % took body text below 4.5:1 and labels to about 2:1.
- Left alone after review: the perf overlay strip, the quick panel, standby.

## Monkey

- `MonkeyTest` (every screen, lifecycle abuse, phone shape, real-data path, three forms) at 300 events per screen and form, seeds 11,
  23, 37, 41, 53, 67, 79, 97 (about 27k events per seed), and at 500 with seeds 5 and 131: no crash, no exception on any thread, no
  ANR-length step.
- The only failures were "wedged" probes (seed 23 phone shape, seeds 5 and 131 at 500). Root cause, with screenshots: the probe landed
  in the demo car's reverse window (`MockCanbox` reverses 36-52 s into every 90 s loop), and on Parking in reverse the dock is hidden
  and HOME / BACK keep the rear view, which is the intended behaviour. The probe now waits out reverse (`probeOutOfReverse`); seed 23
  passes.
- New `monkey/ShellStormTest` (8 tests, in the normal suite, about 60 s): HOME storms (also with a finger on the dock), BACK storms
  (the launcher never finishes), split-screen and freeform window sizes, split-screen flip-flop, process death on every screen, stops of
  3, 6, 12 and 61 s (the vehicle state stops while stopped and moves again after return), storms during the boot splash, and all mixed.
  About 66k storm events across seeds 0-9: 0 failures.

## Still weak

- (Fixed, see below) trips were not checkpointed: a process killed mid-trip lost the open trip.
- (Fixed, see below) no foreground service held the process for the vehicle hub (ADR-0008 part 3).
- Standby behaviour (wake on keys, last speed) is covered by reading, not by a Robolectric test: Compose's `delay` runs on wall time
  in this runtime, so a test of a 1 min timeout would take a real minute.

## Touched outside my area

- `voice/android/MegService.kt`: `onCreate` starts the process core (one line; see the review round).

- `monkey/MonkeyTest.kt` (existing test): its probes call `probeOutOfReverse` (a new helper in `StormOps.kt`), so a probe never lands
  in the demo car's reverse window. One identifier per call, no change to what is tested.
- `lifecycle/LauncherBackgroundingTest.kt` (existing test): inverted against the hub, as its own header asked when the hub landed.

## Requests to other teams

- Media: the empty state's "Open the music player" and "Get YouTube Music" buttons reach y 688, 12 px above any notice.
- Theme: the night palette with the quick panel's dim still puts dim labels near 2.5:1; a slightly brighter night `dim` token helps.
- Boot screen: its `delay(250)` before handing over runs on wall time in Robolectric, so in tests the splash never leaves untapped.

- Voice (`MegController` lines ~124-125): build `FileMemoStore` / `FileNavLog` with a background `writer` executor (the new
  parameter): their writes are now synced to disk and run on the main thread today.
- Phone demo: with a real dialer on the phone, the dock's Phone now opens it (the lead's rule: Demo data stands in only for what the
  device cannot provide). If the owner wants the in-app phone screen in the demo, it needs its own entry point.

- Voice (`ui/components/Smoothed.kt` owner): `awaitMove` is `snapshotFlow { read() }.first { it != out.floatValue }`; for a NaN
  reading it returns at once (NaN equals nothing), so a NaN reading still costs one frame per vsync. Use
  `it != out.floatValue && !it.isNaN()`.
- Voice (`MegController.bringAppToFront`): on Android 10+ starting an activity from the background is blocked silently, and
  `runCatching` hides it; Meg says she opened the screen while YouTube Music stays in front, and `pendingScreen` fires on a later
  open. Check `inFront` after the start and say "Open Cockpit to see it", or go through the service notification's PendingIntent.
- Trips (`TripsScreen`): "Reset Trip A" still goes through the global `TripResets` flag; a `resetTripA()` on the hub would remove it.
- Maps (`TileCache.load`): only `IOException` is caught; a `RuntimeException` from URL or decode skips `loading.remove(key)` and that
  tile never loads again.
- Settings (`SettingsScreen` line ~174): `pairedAdapters()` runs during composition on the main thread.
- `data/Standby.shouldSleep` treats an unknown speed as parked; the shell now feeds it the last real speed, but the rule itself
  could say so.

## Everyday QA round (wave 2)

The journeys, their device states and their tests are in `docs/teams/core-daily.md`: 10 voice journeys through the pure chain
(`data/CoreDailyTest.kt`), the chat model's side (`voice/android/ShellChatTest.kt`, 20 tests) and 15 journeys through the real
activity (`lifecycle/ShellDailyTest.kt`, 19 tests). Bugs found and fixed, and those left for the voice team, are listed at its end.

New in our area: `data/ShellNav.kt` (one route for every screen request, and Meg's volume steps), the `DebugHooks.shown` / `notice`
test seam. Touched outside: MegController.kt (`MegHost.opened`), MegEffects.kt (says when a screen did not open), LocalGrammar.kt
and MegCommand.kt (fillers, "show me", "music"), MegChat.kt (a claim without act is not spoken).

Test-runtime traps found on the way (they make activity-level tests lie): androidx keeps one AndroidViewModelFactory per JVM built
with the first test's Application, and Meg is a process singleton holding it; `ShellRig` resets both. MainActivity handles rotation
itself (configChanges), so `ActivityController.recreate` is not a rotation.

## Meg's screen control (ADR-0016): the hands

`source/ScreenService.kt` is the AccessibilityService that implements `ScreenHands`; Meg reaches it through `ScreenService.hands`
(set while connected) and `MegHost.screen` (the shell's host returns it). Its rules are Android-free in `source/ScreenReader.kt`,
over two small interfaces (`UiNode`: one item of a window's tree; `ScreenDriver`: windows, gestures, global actions, screenshots),
so they are plain JVM tests.

- look(): the first application window that is not Cockpit's own (so never Meg's overlay or the launcher behind Maps); the visible
  items that say or do something, in reading order; kinds from class names; a tappable row with no words of its own named by its
  children ("Raabta · Arijit Singh"); a field named by its description or hint with its text as the value (none while it shows its
  hint); switches on/off, check boxes checked/unchecked; a password field hidden with no label and no value; at most 150 items,
  on-screen ones kept first. Null when off, not connected, or the app is blocked.
- act(): refuses OFF, BLOCKED_APP (the look's app, the app in front now, or an app to launch) and HIDDEN_ITEM itself, whatever the
  loop asked. Ids are resolved against the look the act came from (the last three looks are kept), NO_SUCH_ITEM when the node has
  gone. Tap: the node's click, its nearest clickable parent's, else a gesture at its centre. Type: set text, then IME enter for
  submit, else the keyboard's own action key (bottom right of the IME window). Scroll: the item's or the biggest list's scroll
  action, else a swipe that moves the content the asked way. Back / Home: global actions. Launch: the launcher intent.
- picture(): takeScreenshot (API 30), scaled to maxSide, JPEG 70; null when off, blocked, secure, too soon after the last one or
  below API 30. `ScreenLook.secure` is not set: Android does not tell an accessibility service that a window is FLAG_SECURE until
  a screenshot fails, so the loop learns it from picture() returning null.
- settle(): no window or content change for 400 ms (and at least 100 ms after the act), at most the timeout.
- touchedByDriver(): a click or scroll event with nothing of hers in the last 800 ms. An app that scrolls by itself (a carousel)
  reads as a touch too: she stops, the safe side. Reset by each look and act.
- Prefs: the driver's choices are read from Settings at every call (`ScreenAccess.prefs(ctx)`, settings' one place for them);
  `ScreenService.prefs` is only a test override. Whether the service is in the build and switched on, and the pages of Android's
  settings, are settings' `ScreenAccess` too (my first `data/ScreenAccess` and its helpers were removed so there is one of each).
- Meg's run overlay (home's "Meg run" / "Meg stop" windows) is skipped by its window titles as well as Cockpit's package. A
  screenshot captures what the display shows, so picture() asks the overlay to draw nothing (ScreenRuns.hide(true)), waits two
  frames (120 ms), takes the shot, and shows it again in a finally, whatever the capture did (ScreenReaderTest: hidden during the
  capture, shown after it, after a failure and after a secure window; never hidden for a blocked app, which is not shot at all).
- Her loop gets the hands from the shell's host: MegScreen's factory takes `hands = { host()?.screen }` (MegHandsWiringTest: with
  no ScreenParts injected, as in the app, "screen pe kya hai" reads the app in front through the host's hands; with none, nothing
  is read).
- Manifest: the service with BIND_ACCESSIBILITY_SERVICE and res/xml/screen_service.xml (window content, gestures, screenshots, view
  ids, interactive windows; no touch exploration, so the driver's touches work exactly as before). src/demo removes it; the -media
  build keeps it.

The Android side on Robolectric (`source/ScreenServiceTest.kt`, 33 tests): A11yNode over real AccessibilityNodeInfo (every property;
CLICK, SET_TEXT with its argument, IME_ENTER = accessibilityActionImeEnter, scroll forward / backward; a refused action is false;
a refreshed-away node is not alive), a real node tree read into the expected items, the service's hands set on connect and cleared on
unbind / destroy (an older instance's destroy leaves the newer one's), events (clicks and scrolls are touches, content changes are
not), Back / Home as global actions, enabled() from ENABLED_ACCESSIBILITY_SERVICES (short and long forms, among others; not another
package's class of the same name), the Accessibility settings and (API 33) app-info intents, window types, and the JPEG scaling.
aapt2 on each build's manifest: ScreenService with BIND_ACCESSIBILITY_SERVICE, its intent filter and meta-data are in debug and in
the -media demo (0.1.0-demo-media), and absent from the plain demo (0.1.0-demo).

Bugs found on the way: a clickable TableRow (a settings row) was read as a tab ("Tab" matched "Table"); and "now minus Long.MIN_VALUE" overflowed, so a touch before her first act was not counted as the driver's, and
a settle before any event waited out its whole timeout (ScreenReaderTest).

Touched outside our area: `MegHost.screen` (MegController.kt, one member with a null default, as asked); MegDailyTest's fake host
called its current screen `screen`, which now names the hands: renamed `shown`.

Needed from other teams:
- meg: `ScreenLook.secure` is never set by the hands (see above); treat a null picture() as "no picture" without assuming why.

## The trip in progress through a killed process (ADR-0008 part 4)

Built as ADR-0008's "As built" says: `data/TripCheckpoint.kt` (the file, its store and `TripJoin`), the hub writing it every 15 s
of driving, at a trip's end, at engine-off and on onStop / onTrimMemory, and reading it once at process start; Trip A goes on
(resets only when the owner resets it); the open trip goes on after a restart within 10 minutes with a set clock, else it is saved
ending at its last checkpoint; one id per drive, so it is listed once. The simulator is never checkpointed. Tests:
`data/TripCheckpointTest.kt` (9); the everyday table is in core-daily.md (T1-T7).

An independent review of it found, and this round fixed (each with a test in TripCheckpointTest): a failed first reconnect after a
quick restart split one drive into two trips; a power cut right after engine-off could lose the just-ended trip (its history
write runs on its own thread) - it is now kept in the checkpoint for a minute; a Trip A reset was undone by a kill within 15 s;
Trip A could be filed under an adapter chosen a moment later (each state now carries its source key); repeated restarts while
parked kept extending the ten minutes. Minor, left: a trip killed during its three-minute end-of-trip standstill keeps that
standstill at its end.

Touched outside the area (additions only): `TripTracker.restore`, `TripRecorder.open` / `soFar`; CarDailyStateTest's and
LauncherBackgroundingTest's hub lambdas take the new second argument (`{ _, _ -> ... }`). Note for car: CarDailyStateTest's first
test is still right (the trip so far is in the history after a kill), but its title's "the drive after the restart is its own trip"
no longer holds for a restart within ten minutes: that drive now continues the same trip, as the owner asked.

What only a device can prove:
- That Android really delivers onStop / onTrimMemory before a kill often enough to matter (the 15 s checkpoint does not depend on it).
- How the head unit's process dies on ACC off and whether its clock is set when it starts again (a 1970 clock closes the open trip).
- The real adapter's timing across a restart (the first reading back is a gap: nothing is integrated across it, by design).

Still weak:
- The distance driven while the app was dead is not counted (there is no reading to count it from); the joined trip's chart puts
  the second part right after the first.
- A restored trip whose next part is too short to be a trip (under 0.3 km) is saved on its own, without that short tail.

## Background reliability (ADR-0008 part 3)

What gated alerts and routines: they were `LaunchedEffect`s in `CockpitApp` (`CarAlertsEffect`, `RoutinesEffect`). An effect lives
as long as the composition, so a stopped activity kept them running, but a destroyed one ended them; and with no foreground
service besides Meg's microphone, Android 14 freezes a cached app's process soon after it leaves the screen, so on the S24 with
Meg's mic off nothing ran at all. The unit keeps a HOME app's process warmer, which is why it seemed to work there.

Built (ADR-0008 "As built", part 3):
- `source/VehicleService.kt`: the car link's foreground service, no logic; `data/HubHold.kt` decides (`HubHolds.of`): held while a
  real adapter is selected unless it has not answered for 10 min with no trip open; never for the simulator. Quiet notice ("Cockpit:
  connected to the car" / "looking for the car"), a tap opens Cockpit. Sticky, and it starts the core after a kill. Released when
  the core closes. Separate from MegService: either runs without the other.
- `VehicleHub.tripOpen`: a trip driven now, or carried over a restart.
- `CarWatch.kt`: car alerts and usual trips decided in the core's scope, once per process. Through Meg while a screen hosts her
  (stopped behind another app included), else a notification; Meg is never called without a host. `CockpitCore.dataFor` now owns
  the demo/real data cache so the screens and the watch share one CockpitData; the odometer reaches the watch from the screens' Canbox feed.
- Manifest: the service (`connectedDevice`) and `FOREGROUND_SERVICE_CONNECTED_DEVICE` (only asked by Android 14 of target 34+).

Tests: `data/HubHoldsTest` (4), `CarWatchTest` (8), `source/VehicleServiceTest` (4), and one more in `TripCheckpointTest`. Everyday
tasks B1-B8 in core-daily.md.

Touched outside my area (by the shared-file rules; meg and the lead told):
- `MegCar.kt`: `CarAlertsEffect` removed (its loop is in `CarWatch` now); `AlertTicker`, `PrefsSeenCodes`, `ReminderDay` unchanged.
- `MegRoutines.kt`: `RoutinesEffect` and its private `offer` removed (now in `CarWatch`); `OfferedToday` and `demoLog` made internal.
- `MegController.kt`: `Meg.current()` added (one line, nothing changed).
- `CockpitApp.kt`: the two effect calls replaced by a comment.

What only a device can prove:
- How the S24 (One UI, Android 14) and the unit treat the service over a long drive with the screen on other apps: whether One UI's
  battery manager ("sleeping apps", "deep sleeping") still stops it, and whether the unit's vendor task killer respects it. On the
  S24, Settings > Battery > Cockpit: Unrestricted is probably still needed.
- What a real ACC-off does: on most units the process dies with the power, and the service cannot help; the trip checkpoint (part
  4) is what covers that. If the unit stays powered, the 10 min "lost for good" lets the process go.
- That Meg's panel really shows over YouTube Music and Maps (Home's overlay): home confirmed it is up with the activity stopped;
  the test checks Meg's state, not pixels on top of another app.
- Android 13+: with notifications refused, the car alerts' notifications are not shown at all (targetSdk 30 asks for them on first
  use); the service runs either way.
- The Vgate iCar Pro (Bluetooth Classic SPP) through `BluetoothTransport`: unchanged by this round, so the service holds for
  `ObdBluetooth` exactly as for Wi-Fi; first real test on the car.

Still weak:
- With no screen, a usual trip can't be accepted from the notification itself (it opens Cockpit; the driver then asks Meg).
  Product choice: once that notification is posted, the trip counts as offered for the day, so Meg does not ask about it aloud
  later that day even when a screen hosts her again (one offer per place per day, whichever way it went out).
- With the simulator and no screen, alerts and routines do not run (nothing is held, nothing is read). By design for the battery.
- Alerts with no screen are notifications only: Meg could speak them with no screen if the voice were started from the process.
  Not done because the panel can't be shown then, and an unexplained voice from nowhere breaks "what she says matches what you see".

## Guard's safety findings G-01 to G-07, G-09, G-10 (docs/teams/findings/guard.md on claude/team-guard)

- G-01 to G-05 (`voice/core/ScreenGate.kt`, `ScreenYes.kt`; small edits in `FinalActs`, `ScreenStepper`): a tap by coordinates and
  a long press are judged on the item they land on; a longer list of final words; a wordless button beside a written message asks;
  one yes covers one act (the only carry-over: a typed message and its own Send button, once); an answer with "wait", "later",
  "ruko", "baad", "rehne do"... is not a yes; a message is read out whole up to 160 characters, past that she says how many words more.
- G-06, G-07 (`voice/core/ChatAsks.kt`; a `fromChat` field on four commands, one line each in `ActForms.parse` and `Planner.plan`,
  `MegChat` passes the heard text): from the chat model, a call to a number the driver did not say, unblocking an app, screen
  control on or on while moving, and any forget are asked about first. The driver's own words are as quick as before.
- G-09 (`source/ScreenSides.kt`, two checks in `ScreenReader`): no picture while a blocked app shows in any part of the screen, and no
  tap by coordinates inside it.
- G-10 (`ScreenBlocking.looksLikeMoney`, `.later`; `ScreenAccess.SeenApps`): more money apps known by name (whole words, so "Navi"
  is not "Navigation"); a money app installed after the first run is ticked at the next start; an untick of one seen before stays.

Tests: guard's GuardScreenTest (8) and GuardReaderTest (2) green, with ScreenGateTest, ChatAsksTest, ScreenBlockingLaterTest and one
more ScreenReaderTest. Not verified: the live model (GuardLiveTest is opt-in); how often the longer final-word list asks on a real
drive (OK, Continue, Allow in Android's own dialogs during a task); whether PhonePe also forbids screenshots by itself.

## Lite's drive score, G-11, G-16 (2026-12-22)

- Drive score (PM item 22, Lite part): a trip with no engine speed read (Cockpit Lite, GPS only) is not judged on idling: a
  standstill may be with the engine off. `DriveHabits.rpm` (written as a fifth field `gps` only for such trips; older lines read as
  before), the Idling column shows a dash and "not read", and the card says what the score is based on ("Based on braking,
  pull-aways and speed. Idling needs the engine's data."). Tests in DriveScoreTest (3).
- G-11: the trip checkpoint is written every 15 s in a trip's first hour, every 30 s in its second, and so on, so each hour writes
  about the same (measured: 1.1, 1.6 and 1.7 MB in hours one to three, 4.4 MB for three hours instead of 11). TripCheckpointTest.
- G-16: `docs/SECURITY.md` says what the app is now: permissions, services, `PendingIntent`s, network hosts, what leaves the unit,
  and the release check expects those permissions.
- G-15 (the probe sees no frames): not done this round.

## Trips with names (round 3)

The Trips list says "Home to Work" (or "From Home", "To Work", "Home and back") for a trip whose ends were seen near the saved
Home or Work, with its day, time and length under the name; the detail heading and the CSV export's last column ("route") carry it
too. Any other trip shows what it showed before.
- `data/TripPlaces.kt`: a fix within 250 m of a saved place names an end, but only if the car drove at most 250 m between that fix and
  that end of the trip (worked out from the trip's own 5-second speeds). A cold start in a basement, whose first fix comes a kilometre
  later, names nothing; nor does a GPS lost in a car park before the end. No network lookup, no guess.
- Fixes: every fix the location feed delivers (map, Lite's GPS, the fix asked for when the car stops), plus one asked for when a
  trip begins (`CockpitCore.starting`, the GPS held at most a minute). The car standing at Home just before it moved counts.
- Stored: only the place kinds, as one new last cell ("Home>Work") in the trips file, and only when there is a name; no coordinates.
  Older trips files and Cockpit copies read as before. If Home is moved later, old trips keep their names (they were from Home as it
  was then; nothing is matched again).
- A drive joined over a restart keeps where its first part began and where its last part ended.
- Not built: naming a trip after the navigation destination it ended at (allowed, optional); "how was my last trip" saying the
  name (team meg's phrase side).
- Device-only: how often the start fix comes in time on the unit (cold GPS) and on the S24; the 250 m radius in real parking.

### Round 6: the ordinary drives (qa-drive 54 to 57)

- Every part of a trip is named as it is checkpointed (every 15 s of driving), not only when it is saved, so the checkpoint's trip
  carries its place kinds. The unit off with the engine at Work: the trip filed from the checkpoint in the evening says "Home to Work"
  (55). Only the kinds go into the checkpoint, measured against the trip as checkpointed, which is the record that is filed: how far
  the car drove after the fix is in that record's own speeds, and anything driven after the checkpoint is a new part, named on its own.
- The part driven after a restart is named before it is joined; the join keeps the first part's start and the last part's end (56).
- The end fix may come after the trip's dated end when the trip's own speeds cover it: a trip closed after three minutes standing
  is dated back to the stop and its zero speeds go on to the close (54). A trip closed because the adapter or the GPS went has no
  speeds after its end, and a fix then names nothing.
- A record whose speeds cover less time than its dates (two parts joined, the minutes between unknown) gets no end from a fix: the
  clock cannot place it (57). No name beats a wrong one.
- `TripFixes` is read at every checkpoint and forgotten at the first fix once no trip is open; one left from an earlier trip is
  older than the new trip's start and not taken.
- Walked: `TripNamesDayTest`, a day with the power gone at every stop: Home, school (off four minutes, one drive), Work; in the
  evening Work to a pump beyond Work (off a quarter of an hour) and Home past Work. "Home to Work", "From Work", "To Home". On the
  code before this round all three had no name.
