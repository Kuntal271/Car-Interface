# Team home: report

Home and the shell around every screen: the status bar, the dock, BACK and HOME, the quick panel, overlays and notices, Home's
editing (Settings > Home), the app launcher, volume and trip export. Three rounds of break, fix and review, run as a PM, a senior
designer working from real screenshots (1280x800 canvas and the S24 phone, day, night and Midnight), an architect who audited the
state and reviewed the rules, two engineers (Home; shell and overlays) and two QA breakers (a Robolectric monkey on the UI, hostile
JVM tests on the data). The lead wired everything that lives in CockpitApp.kt.

Tests that pin the breaks: `ui/home/HomeBreakTest.kt` and `HomeStormTest.kt`, `ui/shell/ShellHostileTest.kt`, `ShellBreakR2Test.kt`,
`ShellStormR2Test.kt`, `data/HomeHostileTest.kt`, plus the engineers' own tests (`ui/screens/HomeScreenTest.kt`, `HomeFirstRunTest.kt`,
`HomeTileFitTest.kt`, `HomePartsTest.kt`, `data/HomeLayoutSwapTest.kt`, `HomeCopyTest.kt`, `ui/shell/OverlayLanesTest.kt`,
`OverlayExpiryTest.kt`, `OverlayBusTest.kt`, `OverlayPlacementTest.kt`, `QuickPanelLayoutTest.kt`, `SystemVolumeStateTest.kt`,
`AppLaunchTest.kt`, `monkey/HomeChooserBackTest.kt`, `monkey/StandbyWakeTest.kt`). All paths under `app/src/test/java/dev/kuntal/cockpit/`.

## What broke, and its test

The first screen

| What the driver saw | Why | Test |
| --- | --- | --- |
| Home crashed (the launcher's start screen) with a stored layout of 4 tiles, 6 shortcuts or 3 readings; holes with 0 or an unknown id | `TILE_X[i]` etc. indexed by the stored list; only `HomeLayout.parse` enforced the counts | `HomeBreakTest` (oversized, empty, unknown) |
| The Radio tile, a default, said "No radio app found" on every device, the demo included | `Launch("radio")` had no case in AppLauncher | `HomePartsTest`, `HomeScreenTest` (radio in demo) |
| "Side by side" opened the cockpit's Maps & music, not the saved app pair it promised | the tile sent the Maps & music action | `HomeScreenTest.sideBySideOpensTheSavedPairAndOtherwiseApps` |
| Play / Prev / Next did nothing with no media session ("Open Media" fallback never ran) | the callbacks were never null | `HomeScreenTest` (transport with and without a source) |
| "Engine off" with no OBD data at all | the text read only rpm | `HomePartsTest` (engine text) |
| "-727,379,968 rpm", "≈ -66 km range", "0.00 bar" for unknown boost, "0:-5" | integer overflow, no clamping, `?: 0.0` before formatting | `HomeBreakTest` (absurd numbers) |
| A 500-character tile value painted over the Fuel card | ValueUnit measured with no width limit | `HomeBreakTest` |
| App shortcuts read "music", "maps" after every cold start | the label came from an app list empty until Apps was opened | `HomeScreenTest`, `AppLaunchTest` |
| "Radio,," in storage became Radio, Radio, Climate | holes were filled from defaults already used | `HomeHostileTest` |
| Climate "– °C" for a NaN set point | no finite check | `HomeHostileTest` |
| The same tile could sit in two slots | Settings > Home replaced, never swapped | `HomeLayoutSwapTest` |
| Tile copy cut off ("Maps / Navigation / Maps", "– MHz / Radio") | copy never measured | `HomeTileFitTest` (real fonts) |

Overlays and banners

| What the driver saw | Why | Test |
| --- | --- | --- |
| A timed banner could stay up forever | the expiry timer waited for one expiry only | `OverlayExpiryTest` |
| An incoming call hidden up to 30 s behind an older low-battery banner | equal priority: the oldest won | `HomeHostileTest.anIncomingCallIsNotHiddenBehindAnOlderBatteryBanner` |
| Low fuel expired unseen behind low battery; volume feedback vanished while any banner was up | one slot for every overlay; clocks ran while hidden | `OverlayLanesTest` |
| An acknowledged coolant warning came back after one dropped reading | a null sample cleared the latched state | `OverlaysTest`, `OverlayLanesTest` |
| Low fuel flashed 4 times in 9 samples at 12 %; one NaN sample swallowed it | no hysteresis; NaN stored as the previous value | `HomeHostileTest`, `HomeBreakTest.lowFuelStillWarnsAfterOneSampleThatWasNotANumber` |
| A call or a door banner lost in a burst of 8 notices | the bus kept 8 and dropped the oldest | `HomeBreakTest` burst tests, `OverlayBusTest` |
| A coolant OK tap landing just after a call arrived hung up the call; a Decline on a call that left declined the next | dismiss acted on whatever was on top, then on the kind | `HomeHostileTest`, `ShellBreakR2Test.aButtonOnACallThatAlreadyLeftNeverDeclinesTheNextCall` |
| Banners passed taps through to the shortcut under them | no touch handling on the banner | `OverlayPlacementTest` |
| The safety banner clipped the speed digits; Meg's scrim dimmed it | 100 px tall; drawn under Meg | `ShellBreakR2Test.megNeverCoversTheSafetyBanner` |
| The low-battery banner promised the unit would sleep (nothing does) and restarted its 30 s on every 0.1 V | copy; `distinctUntilChanged` on the voltage | `OverlayLanesTest` |
| The notice pill covered fuel/battery banners, Meg's caption, the coolant OK button and Trips' Export/Delete | a fixed pill drawn over everything at y 700 | `OverlayPlacementTest` |
| Overlay state lost on a rebuild: an acknowledged coolant card came back full screen | plain `remember` | `OverlayLanesTest` (recreation tests) |

The shell

| What the driver saw | Why | Test |
| --- | --- | --- |
| BACK or HOME out of Standby: asleep again within 10 s | keys never restarted the idle clock | `StandbyWakeTest` (now really fails without the fix; see below) |
| A test's 5-minute standby put every later UI test to sleep | the shared settings store was never reset | (StandbyWakeTest tears down) |
| Mute did nothing on a unit without a stream mute; stuck muted without an AudioManager | no fallback | `ShellHostileTest` |
| The Mute tile could show the wrong state; each volume step recomposed the panel | muted was not observable | `SystemVolumeStateTest` |
| A dock tap with the quick panel open only closed the panel | the backdrop covered the dock | `HomeBreakTest.aDockTapWithTheQuickPanelOpenOpensThatScreen`, `QuickPanelLayoutTest` |
| On Parking, a tap beside the panel pressed Exit | the backdrop stopped where the dock would be | `ShellBreakR2Test.aTapBesideTheQuickPanelOnParkingNeverPressesExit` |
| BACK closed the hidden Home slot chooser instead of the quick panel or Meg on top of it | the chooser's handler registered last | `ShellBreakR2Test` (two BACK tests), `HomeChooserBackTest` |
| Edit Home in the quick panel did nothing while Settings was already open | Settings keeps its page | `ShellBreakR2Test.editHomeInTheQuickPanelOpensSettingsHomeEvenFromSettings` |
| "Power menu" in the quick panel only said it did not work | a dead control | (replaced) |
| Night in the quick panel laid a black 45 % scrim over everything, amber warnings included | a second, hidden night mode | `HomeBreakTest.nightChosenInTheQuickPanelAgreesWithSettings`, `ShellStormR2Test` |
| Dash cam opened the selfie camera from Home and failed from the quick panel | two ids | `AppLaunchTest` |
| Two exports in one minute: the second overwrote the first; a stream could leak | name to the minute; no `use` | `ShellHostileTest` |
| An app with two launcher icons always opened the first | `AppEntry.activity` ignored | `ShellHostileTest` |

## What we fixed and how

- Home draws from `HomeLayout.normalised()` (exactly 3 tiles, 5 shortcuts, 2 readings; unknown links replaced); Settings.sanitized
  normalises what is stored as well. Choosing an item already in another slot swaps the two.
- Tiles say what they do and do what they say: Radio goes to the demo radio (demo) or to Settings > Home ("No radio app / Tap to
  replace") on a real unit, Maps goes where the dock's Maps goes, Side by side runs the saved pair or opens Apps.
- Overlays live in lanes (bottom banners, hint, toasts, notices, cards, safety). Each lane shows its best overlay at the same time
  as the others; a timed overlay's clock runs only while it is on screen (and stops while the quick panel covers toasts); dismiss
  acts on the exact card tapped; banners take the touches that land on them and dismiss only after 1.5 s on screen. The bus keeps
  the newest post per kind for every host. Coolant, battery and fuel memory survive a rebuild.
- Notices go through the overlay queue in their own band (y 480-536), the one band that touches no banner, card, Meg's caption or
  the quick panel's sliders; the same words again show for the full 2.5 s.
- The safety banner (door open while moving, coolant still high) is 76 px tall and draws above Meg.
- BACK closes what is open over the screen first (Meg, quick panel, a call or coolant card), then the screen's own things (the slot
  chooser), then goes Home. The late handler is composed only while something is open, so it is always the newest.
- The quick panel: Night flips the colours through the night palette (no scrim); Edit Home replaces Power menu; the backdrop leaves
  the dock alone, and covers the full width on Parking; it opens below a safety banner and never jumps while open.
- SystemVolume's mute is snapshot state with a volume-0 fallback; AppLauncher and InstalledApps catch every launch failure, open the
  activity on the tile and resolve labels off the main thread.

## UI and UX changes, with the reasoning

- **First run** (no adapter, nothing playing): it used to look broken (bright dashes with units, a dead player, "Engine off").
  Now the right column shows dim dashes with no units, no Gear pill, and a Speed card that says "Tap to connect the OBD adapter"
  and opens Settings > Connections. The media card shows one "Open Media" button and a dimmed disc instead of 0:00/0:00 and dead
  transport. Reason: the first thing a new owner sees must say what to do, not look like a fault.
- **Media card**: title, byline and times moved up (240 / 284 / 332) so the byline and Devanagari matras clear the progress bar;
  the title steps 56 / 46 / 40 before it is cut; tracks over an hour read h:mm:ss; a live stream says "Live" with no clock.
- **Tiles**: copy rewritten and measured in the real fonts (no "Maps / Navigation / Maps"); loading shows "… / Loading" once; an
  overdue service is amber; an uninstalled app's shortcut is a dimmed "Not installed" (amber "Missing" in Settings > Home) and a
  tap opens Settings > Home to replace it.
- **Touch targets**: Edit Home is 200 x 42 (all the room between the tile row and the shortcut row; the quick panel's Edit Home is
  the large route), Meg's mic 76 x 56 around the same 58 x 38 pill.
- **Night in the quick panel**: with Settings at Always or Never it flips the stored look; with Sunset or Lights (the default) it
  flips the colours only until that look changes by itself, with a notice ("Night colours until sunset"), and leaves the setting
  alone. Before: a hidden black scrim; after round 1, a stored Never/Always that kept the next night in day colours. A process
  restart drops a temporary flip (it returns to automatic), which we judged right for a temporary override.

## Decisions and their reasons

- Radio with demo data off opens Settings > Home rather than failing on every tap: no unit can start a radio app yet.
- Edit Home's tap target stays 42 px tall: 56 px would overlap the shortcut row; the quick panel tile is the large target.
- Low fuel / battery banners take taps but only dismiss after 1.5 s, so a mis-tap aimed at a shortcut cannot remove the
  once-per-refill fuel warning unseen.
- Fuel and battery banners stay under Meg's card (they would cover her orb); only the safety lane draws over her.

## Everyday QA round (end to end, as the owner uses it)

The owner found a Meg feature that answered but did nothing although every layer had passing tests. This round tests the shell
the way it is used: end to end through the real MainActivity (MonkeyHarness), from realistic device states (cold first launch
with the boot splash, permission dialogs answered no then yes, warm start, back from YouTube Music and Google Maps, after standby,
demo data on, night look on, each theme, a font-size change and a process death mid-screen), checking that what the driver sees
matches what happened. The list of everyday journeys and their tests is in `docs/teams/home-daily.md`; the tests are in
`app/src/test/java/dev/kuntal/cockpit/daily/` (DailyShellTest, DailyQuickPanelTest, DailyNoticeTest, DailyEditHomeTest,
DailyHomeTest, DailyAppsTest), run by two QA engineers in parallel.

Bugs found and fixed, each with a test that failed first:

| What the driver saw | Why | Test | Fix |
| --- | --- | --- | --- |
| Screen off (or idle standby) on Settings > Vehicle woke on Settings > Display; after Edit Home it woke on Display, not Home | Standby replaces the screen, so the screen's own saved state was thrown away, and the Settings page was reset on leaving | `DailyShellTest.quickPanelStandbyAndWake`, `idleStandbyAndWake` | CockpitApp keeps the covered screen's saved state while Standby shows (a SaveableStateHolder, dropped on any other change) |
| Muted from the quick panel, the status bar still read "7" beside a speaker | the bar showed the level only | `DailyQuickPanelTest.muteInThePanelSilencesTheStreamAndTheStatusBarDoesNotStillShowTheOldVolume` | StatusBar shows the mute icon and "Muted" (Shell.kt; split into LinkRow / Readouts to stay under the complexity limit) |

Display over other apps (team meg's S24 finding: behind YouTube Music or Maps, Android hid the screen a route Meg started, so it
ran unseen): Cockpit now offers the access once, the first time a start was really refused (`UiStarts.blocked`, set where the
refusal is decided), only when it is missing, and never again whatever the answer. The card sits over the content area with the
dock usable and the screen under it not tappable; Allow opens Android's page for this app, Not now and BACK record the answer
(app preferences, `ui/shell/FrontAccess.kt`). The manifest asks for SYSTEM_ALERT_WINDOW, in every build type. Tests:
`daily/DailyFrontAccessTest.kt` (no offer before a refusal, Not now for good across a restart, Allow opens the right page, BACK,
no tap-through, no offer when already allowed).

Test infrastructure findings: `ViewModelProvider.AndroidViewModelFactory` keeps the first test's Application in a static, so a
later test's CockpitViewModel read an earlier test's files (a crash record written for this test was never found). The daily
tests reset it before each test; now one helper, `testing/FreshViewModels.reset()`, does it in MonkeyHarness and every other test
host that builds MainActivity (PhoneShot, DemoFilm, ScreenCostProbe), next to `ComposeMain.unstick()`.

Decisions: BACK on Standby goes Home (a tap returns to the screen it left). Two notices posted in the same instant show only the
newest (the bus's burst protection; the app posts one at a time through CockpitApp's notice, and two in a row both show). The
real app's media card drives the session media source, not the demo player, so its test uses a real MediaController session.

Out-of-area bug found (no failing test committed): **Settings > Display, theme row** (`ui/screens/SettingsScreen.kt`, ThemeRow /
ThemeCard, about lines 160-190) shows only about three of the six looks with no sign that it scrolls; with Midnight picked
(its card is wider by the tick) Daylight's card is cut at the row's edge with its name not drawn, and OLED black, Graphite and
Aurora cannot be seen. Repro: Settings > Display, tap Midnight, leave Settings and come back.

Touched outside my area in this round: `CockpitApp.kt` (the Standby state holder, 6 lines; `muted` passed to StatusBar, 1 line; the
one-time offer, about 12 lines); `voice/android/TaskLauncher.kt` (`UiStarts.blocked`, 2 lines); `AndroidManifest.xml`
(SYSTEM_ALERT_WINDOW);
`monkey/MonkeyHarness.kt` (`away(ms)`, 2 lines).

## Screen control round: Meg's overlay while she works another app (ADR-0016)

What the driver sees while Meg operates another app, from `ScreenRuns.run` (voice/core/ScreenContract.kt, not edited):

- A pill across the top centre with the app's name, "Step 3 of 25" and the `doing` line; while she waits for a yes, an accent ring,
  her question and "Say yes or no"; after Stop, "Stopping…" until the loop clears the run; nothing at all when no run is set.
- A ring on `target` (screen pixels) that breathes, or stays still with reduced motion. It is placed by subtracting the overlay
  window's own position on the screen (`ScreenRunLayout.toOverlay`), so a window below a status bar or beside a cutout still lands
  on the item. Sizes follow the 1280 x 800 design scaled to the screen, as Cockpit's canvas is, so it reads alike on the head unit
  and the S24.
- Two windows of Cockpit's own over other apps (`ui/shell/ScreenRunWindow.kt`, TYPE_APPLICATION_OVERLAY, needs "Display over
  other apps"): the pill and the ring in a full-screen window that is not touchable and not focusable (on Android 12+ drawn at the
  highest opacity Android still lets touches through, so the S24 passes taps to the app below), and the Stop button alone in a
  window exactly its size, the only touchable part, not focusable so the app keeps its keyboard. Stop calls `ScreenRuns.stop()`.
- Colours from the driver's theme and night look (Theme.kt palettes through ThemeChoices; the sun decides an automatic look, as
  there is no headlight signal outside the app); Stop is the palette's warn and onWarn.
- While Meg's screenshot is taken (`ScreenRuns.hidden`, set by core's picture()), both windows stay attached but draw nothing
  (their views go invisible from the next frame, inside core's 120 ms wait) and come back after; a run that starts during a shot
  starts hidden. Tests: `ScreenRunOverlayTest.whileMegTakesAScreenshotBothWindowsDrawNothingThenComeBack`,
  `aRunThatStartsDuringAShotStartsHidden`.
- Neither window is in what Meg reads: the contract says Cockpit's own windows are never in a ScreenLook. Core's service has to
  skip them by package; core's tests should pin that (request below).

Tests: `ui/voice/ScreenRunLayoutTest.kt` (pill and Stop on the head unit and the S24, the target mapping with an offset window),
`ui/voice/ScreenRunOverlayTest.kt` (idle, running, asking, stopping and stopped; Stop reaches ScreenRuns and only once; the ring
lands on the target at 1280 x 800 and at the S24's 2340 x 1080; every theme day and night; the windows' touch and focus flags and
the Stop window's exact rectangle; nothing floats without the permission), `daily/DailyScreenRunTest.kt` (the everyday run end to
end through the real app).

Requests from this round:
- **Core**: skip Cockpit's own windows (`dev.kuntal.cockpit*`, titles "Meg run" and "Meg stop") in `look()` and `picture()`, with a
  test. If the overlay permission is missing, an accessibility overlay window (TYPE_ACCESSIBILITY_OVERLAY, from the service) could
  host the same two composables: tell me if you want that and I will add a host for it.
- **Meg**: clear `ScreenRuns.show(null)` when a run ends, however it ends (the overlay shows "Stopping…" until then), and set
  `asking` with the question in `doing` while waiting for a yes.

## Meg's panel over other apps

Before: MegLayer is drawn inside Cockpit's activity, so with YouTube Music or Google Maps in front the driver could wake her (her
service holds the mic) and saw nothing: no listening, no transcript, no reply, no choices.

Now a "Meg panel" (`ui/shell/MegPanelWindow.kt`, `ui/voice/MegPanel.kt`) floats over the app in front:

- Shown only while Cockpit's activity is stopped (CockpitApp tells it from its lifecycle) and Meg is active; gone when she is done
  and the moment Cockpit comes to the front, so there are never two of her. During a screen-control run only while she listens or
  asks: the run strip at the top stays the main display (`MegPanelRule`, pure).
- A compact card at the bottom centre (1000 x 128 design px, taller with choice cards), clear of the run strip, with her mark and
  MegLayer's own lines: "Listening" or her question, what she heard, what she says, the hint. Same palette as the run overlay.
- The card's window is not touchable and not focusable (on Android 12+ at the pass-through opacity); the close button and each
  choice card are windows of their own, the only parts that take a touch, never focus. Close closes her (as a tap on MegLayer's
  backdrop does); a card answers with it (meg.pick).
- Invisible while her screenshot is taken (ScreenRuns.hidden). "Meg panel" is in ScreenReader.OVERLAY_TITLES (core's file, one
  word), so she never reads or taps her own panel.
- Without "Display over other apps" nothing floats and nothing breaks. No page explained or granted it, so Settings > Meg's
  "Services in this build" list has a fourth line, "Over other apps": "Allowed", or "Allow ›" opening Android's page for Cockpit
  (re-checked when the page comes back). Rows went from 40 to 34 px to fit. Both demo manifests keep SYSTEM_ALERT_WINDOW (declared
  in main; src/demo removes only the listener and the screen service).

Checked end to end in a test: Cockpit behind, "Hey Meg", the panel shows listening, the real Meg hears "umm agla gaana" through
Robolectric's recogniser and answers (nothing playing: she says so), the panel shows exactly her words, and goes when she is done;
back in Cockpit she shows in Cockpit only. Nothing in MegController stops her while Cockpit is in the background (its `inFront`
only changes what she knows about Cockpit's screen).

Only a device can prove: that Android keeps the wake word and her voice running in the background on the S24 and the head unit
(MegService holds the mic; Android may still cut a background mic), that the pass-through opacity really lets the S24 app take
touches under the card, and how the card reads over a bright app in daylight.

Tests: `ui/voice/MegPanelLayoutTest.kt` (the rule; layout on the head unit and the S24), `ui/shell/MegPanelWindowTest.kt` (11:
front or idle shows nothing; listening, reply, gone; flags; close; a choice by tap; cards come and go; Cockpit back takes it away;
during a run; screenshots; no permission; the reader skips it), `daily/DailyMegPanelTest.kt` (the everyday path end to end).

Follow-up (the lead held the merge: the unit suite was about 3x slower). Cause, with evidence: both overlay followers (Meg's panel
and the run overlay) were process-wide, started by the first CockpitApp in a JVM and never stopped. A later test that left Meg
visible, or a ScreenRuns.run set, had panel or run windows composed against a dead test's WindowManager, and Meg's mark in them
animated for ever. QuickPanelLayoutTest does not pause Robolectric's frame clock, so its idles ran those frames back to back:
jstack samples of the main thread during it (34 of them) were in `rememberMegMotion`'s frame loop and the Recomposer's frame clock;
a probe at its start showed no attached window, no panel follower, Meg idle, but `ScreenRunWindow.showing = true`. Fix: both
followers are tied to Cockpit's composition (CockpitApp's DisposableEffects start them and `stop()` them, closing every window);
the panel's follower rebinds when given another Meg. The same bug on a device: an activity recreated while the process lived kept
following the first activity's Meg. Measured, full unit suite alone (--max-workers=1) on 8f24227 + this work: before the fix,
1247 s in all, QuickPanelLayoutTest 900 s; with the panel follower fixed only, 914 s and 571 s; with both, 339 s and 0.13 s
(1787 tests, 0 failures).
Tests: `MegPanelWindowTest.stopClosesTheWindowsAndEndsTheFollower`, `aNewMegIsFollowedNeverTheOldOne`,
`startingAgainWithTheSameMegKeepsOneFollower`, `DailyMegPanelTest.aDestroyedScreenLeavesNoPanelAndNoFollower`,
`aRecreatedScreenFollowsMegAgain`, `DailyScreenRunTest.aDestroyedScreenLeavesNoRunWindowAndNoFollower`.

Touched outside my area: `source/ScreenReader.kt` (one word), `ui/screens/MegSettings.kt` (the "Over other apps" line),
`CockpitApp.kt` (start and the lifecycle observer, about 10 lines), `monkey/MonkeyHarness.kt` (`leave()` / `comeBack()`).

## Live Home tiles

Before: the record tiles (last trip, mileage, drive score, service) were read once per visit to Home, flashed "Loading" every time
Home came back, and missed a trip that ended or a fill-up logged while Home was on.

Now (HomeRoute in CockpitApp.kt):
- The tiles are read again, off the main thread as before, whenever a trip, fill-up or service record is written: `StoreChanges`,
  which every store bumps (the trip recorder, Meg by voice, a tap). A drive that ends or fuel logged by voice shows while Home is on.
- The last read is kept in CockpitApp's composition (`HomeExtras`), not Home's: coming back to Home shows the last values on the
  first frame. "Loading" appears only before the first read after a cold start.
- Core's checkpoint: a trip killed mid-drive is put into the history (or carried on) when the core starts; that write bumps
  StoreChanges, so the tile shows it whole as soon as it is there, never a half state left from an earlier read.
- Cost (ADR-0005): HomeRoute read the whole Canbox state in composition, so the mock Canbox's twice-a-second frames recomposed all of
  Home; it now reads only the climate (derived), so a frame that changes nothing on Home recomposes nothing. A record change
  recomposes only the tile whose words changed; vehicle samples recompose no tile (their readings are leaves of the live layer).
  Measured with a counter the tests switch on (`HomeCounts`, one boolean read per tile otherwise).

Tests: `ui/screens/HomeTilesCostTest.kt` (40 samples compose no big tile; a new trip composes the Last trip tile alone),
`daily/DailyHomeTilesTest.kt` (a trip ends while Home shows; leave and come back with no Loading frame, which fails with the cache
removed; a cold start with a restored trip; fuel logged by voice moves the mileage). Nothing process-wide was added: the store
watch and the cache live and die with the composition.

Only a device can prove how quickly the tile follows the end of a real drive (the recorder decides when a trip ends: engine off
or the adapter lost).

## No blocker on the screen

The owner: "check all problems, no blocker on the screen". What changed:

- **One way to open another app or a system page** (`AppStarts.start`, in voice/android/FreeformWindow.kt): asks for full screen where
  there are pop-up windows, and falls back to the plain start when that is refused. The dock and Home shortcuts, installed apps, Wi-Fi /
  Bluetooth / hotspot, the "Display over other apps" page and the media-access page go through it. So do TaskLauncher's routes, calls,
  messages and store pages. The window the owner switched on (music in a window) and side by side do not.
- **The "Display over other apps" offer** is a small card under the status bar. Nothing is dimmed, and a tap beside it reaches the
  screen. Unanswered, it goes after 20 s, which is not "Not now": it can come back after the next blocked start.
  `DailyFrontAccessTest.aTapBesideTheCardDoesNotPressTheScreenUnderIt` stated the old wish and was changed on purpose to
  `aTapBesideTheCardReachesTheScreenUnderIt`.
- **Meg** no longer dims the screen or eats its taps while she listens, works or speaks. Only her caption band (y 560 to 800) is hers,
  and a tap there closes her. Only a choice (her numbered cards) still dims the screen, and a tap beside the cards closes her. Safety
  banners are drawn over her as before.
- **Her panel over a pop-up**: Cockpit counts as in front only while it is started and its window has the focus. With a pop-up window
  over Cockpit her panel shows, and Cockpit draws no caption of its own while the panel is up, so there is only ever one of her.
- **Checked, no change needed**: low battery and low fuel banners go by themselves (30 s, 8 s) or with one tap. Notices go in 2.5 s or
  with one tap; toasts and the shift hint take no taps; the quick panel closes with one tap beside it. The coolant card stays modal.
  The run strip windows follow the run and go with it. The overlay windows die with the process, so a restart leaves no panel.
  Incoming-call and reverse cards are not posted by anything yet (snapshots only).
- **docs/INSTALL.md**: how to switch off picture-in-picture for YouTube and Maps (the app's setting, Android's special access, adb).

- **The way back** (25 December, `ui/shell/BackWindow.kt`, `voice/android/Away.kt`): over any app or settings page Cockpit opened, a small
  "Cockpit" button at the left edge brings it back; its cross takes the button off, and so does the phone's Home or Recents key. Not where
  Cockpit is the home app, not while Meg works the screen, never over an emergency number. Needs "Display over other apps", said once in a notice.
- **Routes in Google Maps** give the screen back after 6 s from any Cockpit screen, where Notification access lets Cockpit show the turns.
- **Calls**: Cockpit comes back over the phone's calling screen (`voice/android/CallDesk.kt`), with End in the status bar.

Not verified, only on a device: that Samsung honours the full-screen request for an app last used in a pop-up, and that a pop-up really
takes the window focus from Cockpit (the S24's multi-resume). Not changed, outside my files: `source/OpenMaps.kt` (location settings,
Maps), `source/ScreenService.kt`, `ui/screens/SettingsScreen.kt` (Bluetooth), `ui/screens/ScreenControlPage.kt` and `MegEffects.kt` still
start plainly. Each is a one-line swap to `AppStarts.start(ctx, intent)`.

## Drive findings, design review, the real cover

- **Drive finding 6**: without notification access Home's media card says "Allow music access" (its button opens Android's page),
  never "Nothing playing" while a song may be playing. **7**: while a route runs on the open map, the Maps tile names the place and
  the minutes left ("Finding the route", "Finding a new route" as they happen). When Google Maps guides instead, the tile shows its
  next turn. It recomposes only when those words change, not on every GPS fix. **9**: after the first fill-up the Mileage tile
  says "1 fill-up logged · Next gives km/L". The tester's three tests run here unchanged in `DriveWeekHomeTest` (with
  `DriveWeekRig` taken from claude/team-qa-drive).
- **Design 2**: the S24's letterbox bars carry the canvas's own gradient and glows past its edge (`FramePaint` in Theme.kt), so there
  is no seam. **4**: Lite's header greets by the hour ("Good morning" ... "Drive safe tonight") instead of repeating the Speed and
  Trip A cards. **7**: Lite's default shortcuts no longer repeat the dock: Service, YouTube Music, Google Maps, YouTube, WhatsApp.
  An app that is not installed shows "Not installed" and its tap opens Settings > Home. That is a choice of apps the PM may want to
  change. Dash cam was left out because Lite has none.
- **PM 5**: Home shows the cover the player sent with this track, the placeholder without one, and never the last song's after a
  skip (`NowPlaying.art`, compared by identity, so a position tick changes nothing). With nothing playing, the line reads "Any music
  app, or ask Meg" (it said "Bluetooth, USB or radio", none of which this build plays itself).

- **Drive finding 22**: an adapter that answered and dropped is reconnected by Cockpit, so Home says "Reconnecting to the OBD
  adapter…" under "No data" ("Tap to connect" stays for one that has not answered yet). Known limit: the "was connected" memory
  is Home's own, so after leaving Home during the drop it says "Tap to connect" until the link comes back.

Touched outside my area: `source/OpenMaps.kt` (`running(ctx)` and a `built` counter, so Home reads a route without starting the map
engine), `data/HomeContent.kt` / `HomeLayout.kt` (mine), `ui/theme/Theme.kt` (DesignCanvas, as asked).

## Shortcuts that do something (PM item 21)

- **Go home / Go to work** (`HomeLink.GoHome`, `GoWork`; in the full app and Lite): the place saved on Cockpit's map (maps'
  `SavedPlaces`) is driven to at once, on the map. With none saved, the map opens on the place search, where "Set home" / "Set work"
  save it. `SplitScreen(startSearching = ...)` is a two-line touch in maps' file.
- **Call a contact** (`call:<contact id>`): chosen in Settings > Home from this unit's phone book ("Call Aarav Mehta"). Only the id is
  kept in the settings, and the name and number are read when shown. Android gives a contact a new id when it is synced again, so who
  the id was (name and lookup key) is noted in a file of its own (`HomeContacts`): never in the settings, which travel in a copy and
  are told to Meg's brain. When the id is gone the contact is found by the key, then by the name if nobody else had or has it. A copy brought in
  never changes a "Call ..." slot: the id means someone else on another unit. One tap rings through `TaskLauncher.call`, Meg's own hand-off,
  with no question first. When it cannot go through, the notice says why, in Meg's words: dialer opened ("Tap Call"), no SIM,
  blocked behind another app. A contact deleted since, or contacts no longer allowed, shows "Missing", and its tap opens Settings >
  Home.
- A damaged id ("call:Aarav") is not a shortcut, so the slot gets its default (`HomeShortcutIdsTest`). The long icon and action
  `when`s became tables, with a test that every shortcut has both.
- Merged maps' `a336d41` (saved places) ahead of the lead, to build on it.
- Test hygiene: `OpenedApps` is process-wide. `AppCloserTest` resets it only after each test, so it failed after any test that had
  launched an app. My tests now reset it; `AppCloserTest` should reset it before each test too (its owner's file).

## Night colours at the car's real sunset

The Sunset look reckons the sun from the car's last known position (`LocationFeed.lastKnown()`: nothing started, nothing sent) when
location is allowed, else from the time zone as before (`Place.of(known, zone, at)`). Bengaluru and Guwahati share a zone, but their
sunsets are over an hour apart. Cockpit's check hands the position to `NightPlace`, so Meg's run overlay over other apps changes at the
same sunset. Lights, Always and Never do not depend on the place (`NightPlaceTest`, `NightColoursPlaceTest`).

## Traffic without a provider (the owner's round)

- **Google's traffic, beside Cockpit**: the map's globe button ("Traffic in Google Maps") and Meg's "show traffic" open Google Maps
  itself on its traffic layer. They use Google's documented Maps URL (https://developers.google.com/maps/documentation/urls/get-started:
  `map_action=map`, `layer=traffic`, no key), centred on the last known position and with no centre without a fix. It goes through
  TaskLauncher's window path: in the window when the owner wants it, else full screen, never a pop-up. Google Maps missing: "Google
  Maps isn't on this unit: traffic comes from Google Maps". Our guidance goes on. Cockpit says nothing about the roads itself.
  `CockpitShell.traffic(on)` is ready for Meg's `CockpitAct.Traffic`. Adding the act needs one line in CockpitActs:
  `is CockpitAct.Traffic -> shell.traffic(act.on)`.
- **Arrival times from your drives** (`data/DriveTimes.kt`, pure, clock given in): a factor of real time over router time, by hour
  band, weekdays apart from weekends. It needs 5 drives in the band, takes the median, and is held to 0.8..3.0. Simulator drives,
  long stops, far reroutes and very short drives do not count. Kept on the unit (`drive-times.tsv`). The map's trip bar shows the
  stretched time with "from your drives" and the arrival, never "traffic". The seam for maps is `DriveTimeBook.finished(GuidedDrive)`.
- Not done: there is no "learned data" wipe in Settings yet for this to join. `DriveTimeBook.wipe()` is there for it.

## One good start (third round)

- **What the driver gets**: on the day's first drive (the day ends at 04:00, as for usual trips), Meg says one warm sentence as her
  caption on Home: no microphone, no card, no notification. At most one fact Cockpit already knows comes after it, the first that
  applies: something due by date within 7 days (papers or a service), fuel under 12 %, rain on the usual route, the usual trip to
  Home or Work with its learned time ("You usually leave for work around 8:20."). Otherwise it is just the greeting. It is in English or
  Hinglish, as the driver last spoke to her (kept through a restart; Hindi heard is answered in Hinglish). There are 10 lines per time of day per language:
  8 for any time and 2 for its band (16 lines each language in all). Ids are kept with their day, so no line comes twice in 7 days.
- **When she keeps quiet**: Settings > Meg > "Good start" off (on by default); not the first drive; music playing; a call, an alert
  or Meg already talking (`canAnnounce`); our route or Google's guidance; reverse (the Canbox's bit); not on Home; the driver has
  touched the screen since Cockpit came up (they are busy with it, and the caption takes the bottom band's taps); before the start-up
  car alerts had their turn (10 s after start). Not said within 60 s of the start: dropped for the day, never queued.
- **Never both with the service reminder**: with spoken alerts on, the start-up reminder (AlertTicker.service) owns service and papers
  and the greeting never names them; with them off, the greeting may.
- **Privacy**: nothing new leaves the unit, and the line is built on the unit. No place but Home and Work is ever named (a routine
  to "Priya's place" gives no fact). The demo app says it too (simulated engine).
- **Code**: `data/GoodStart.kt` is pure, with the clock passed in (`GoodStart`, `StartFacts`, `DriverLang`). `GoodStartWatch.kt`
  ticks from CockpitCore. Tests: `data/GoodStartTest` (19, including every silent case), `GoodStartWatchTest` (11), and
  `daily/DailyGoodStartTest` (3, the real app on the demo: the caption on Home, not over Settings, not after a touch).
- **Not done**: there is no weather source on the unit, so "rain on the usual route" is always false (the seam is
  `Facts.rainOnRoute`). The usual-trip fact can come a few seconds before the "Usual trips" offer for the same trip: the offer asks,
  the greeting only tells. Unverified in the car: the TTS of the Hinglish lines, and the 60 s window against a real boot time.

## The usual place on the Maps tile (PM item 4, third round)

- **What the driver gets**: at the usual hour Home's Maps tile names the usual place. The plain cards show "34 min" in large type,
  with "Work" and "Your usual trip" under it, or "Go" when no time is learned. The three picture faces (Leap, Halo, Vista) say "Work,
  34 min" in one line, cut with "…" if long. One tap starts the trip on our map: saved Home or Work as Home's shortcuts start them,
  a recent place through `nav.go`. A long press, or the dock, opens Maps as before.
- **Where it comes from** (`data/UsualTile.kt`, pure): RoutineFinder over Meg's navigations plus the recorded drives that ended at
  Home or Work ("office" counts as Work), so a saved Home or Work whose hour fits from the drives counts too. The time is the median
  of the latest timed drives there, once there are 3. Demo drives never count, and a place already driven to today is not offered.
- **Nothing leaves the unit**: only places the unit can start without a search are offered (saved Home or Work, or the map's own
  recents). A routine known only by name is not shown, because starting it would mean a search.
- **As today**: with nothing known, while a route runs (ours or Google's: the route tile wins), or with "Usual trips" off, the
  tile and its tap are exactly as before.
- **Tests**: `data/UsualTileTest` (6) and `ui/screens/HomeUsualTileTest` (6): the plain cards, Lite, Leap, Halo and Vista at a
  60-letter name (SharedPin.MAX_NAME). Each checks that the words stay inside the tile, that a tap starts the trip and that a long press opens Maps.
- **Not done**: no press feedback on the tile while it offers the trip (`combinedClickable`; `tap` has no long press and lives in
  ui/components). Unverified on the unit: how the tile reads in each look's colours, which the tests do not cover.

## What is still weak

- Meg's panel over other apps and the run overlay are tested in Robolectric only: background mic, touch pass-through on the S24
  and daylight legibility need a device.

- **Order-dependent Robolectric tests (fixed at the end)**: our UI classes failed only in the full suite, and in turn broke the
  monkey classes when Gradle ran last time's failures first. Cause: a Compose test that ends with work queued leaves Compose's
  process-wide main dispatcher waiting for a wake-up Robolectric threw away, so in every later class taps never applied ("the quick
  panel never opened", "wedged: the dock no longer changes the screen"). Our StandbyWakeTest also leaked standby = 5 min to later
  classes (it now resets the settings and Meg after itself). meg's `testing/ComposeMain.unstick()` wakes the dispatcher; the lead
  added it before every Compose test host (MonkeyHarness and the rest), and the integration's unit suite run on its own is green.
- No screenshot regression test covers the overlay lanes, the notice band or quick panel + banner combinations; the designer
  reviewed Home and Settings > Home only (round 2), not the shell states after Engineer A's changes.
- Answer and Decline on the call card both just dismiss; reverse and shift-up overlays are never posted in production.
- On the S24 the 1280 x 800 canvas is letterboxed and 1 design px is about 0.45 dp, so 56 px targets are about 25 dp: no phone
  layout scale exists (a DesignCanvas decision, not ours).

## Touched outside my area

- `CockpitApp.kt`: wiring only. Home actions (side-by-side pair, shortcut recents, `onConnect`, `onSplitPair`), the quick panel
  (Night toggle and its notice, Edit Home, `bannerUp`, `dockShown`), notices posted to `OverlayBus`, `SafetyLayer` after MegLayer,
  the late BackHandler (Meg / quick panel / card), `key(settingsPage)` around SettingsScreen, the dash cam id. Merges with the
  integration kept its `home()` / `wake()`, standby speed hold and lazy split map.
- `data/Settings.kt`: one line, `home = home.normalised()` in `sanitized()`; `goodStart` (field, map key "goodStart").
- Usual place on the Maps tile: `CockpitApp.kt` passes `rememberUsual` (new `UsualTrip.kt`) to HomeRoute, uses `withMaps`
  and handles `HomeAction.Usual` (`driveUsual`); `data/HomeContent.kt` adds `Shortcut.usual` and `HomeContent.usualGo`.
- One good start: `CockpitViewModel.kt` starts GoodStartWatch and keeps `reversing` from the Canbox flow; `CockpitApp.kt` sets
  `GoodStartWatch.onHome` and `touchedAt`; `voice/android/MegController.kt` one line, `DriverLang.heard(spoken)`.
- Test files outside our own: `HomeBreakTest` night test reworded to the new behaviour; `ShellBreakR2Test` setup updated for the
  notice lane and Parking's new copy; `StandbyWakeTest` resets the shared settings and Meg after itself.

## Requests to other teams

- **Shell (notice lane)**: the notice now lives in OverlayHost's band at y 480 with core's tap-to-dismiss and two lines (grafted by
  the lead); a screenshot of it over each screen is still owed.
- **Lead (CockpitApp)**: wire Answer (open the call) and
  the reverse overlay or delete them; make BACK on Standby return where a tap does (`returnTo`), as before the integration.
- **Settings**: show in Settings > Display when the quick panel has flipped the night colours for now; make the theme row show
  that it scrolls and never cut a card's name (see the everyday round above).
- **Design (DesignCanvas)**: a phone layout scale for the S24 demo, or a written decision that the head-unit layout is the demo.
- **Trips**: the Last-trip tile's time ignores the 12-hour clock setting (`data/Trips.kt` calls the 24 h `Fmt.clock`).
- **Fuel / range**: Home's range and the low-fuel banner should use the logged km/L when there is one, the same number in both.
