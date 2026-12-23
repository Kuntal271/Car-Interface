# Monkey findings

Tester: qa-monkey, branch `claude/team-qa-monkey`. Each break has a failing test there, red for the reason given. Lines are of the lead
branch at `f52e47a`. `CockpitApp.kt` is moving: look for the quoted code when a line is off.

## Round 1 (22 Dec): 10 breaks, 11 red tests

Tests are in `monkey/MonkeyFindingsTest.kt` unless another file is named. "Both" is the full app and Cockpit Lite. The tests ran with the
full app's settings; for Lite "both" is read from the code, which is shared.

### High: something the driver kept is lost, or the app stops

1. **Trips: Confirm deletes another trip than the one asked about.** Both. Owner: car.
   Steps: Trips, Delete on the newest trip, a drive is saved before the second tap (a trip ends, or its save every five minutes), Confirm.
   The new drive is deleted; the one asked about stays.
   Cause: `ui/screens/TripsScreen.kt:94-95, 160`. The selection is a place in the list, not a trip id, and `armed` survives a change of the list.
   Test: `confirmDeletesTheTripThatWasAskedAboutNotTheOneSavedMeanwhile`
2. **Fuel log: "Delete last", then a fill-up logged by voice, then Confirm deletes the new fill-up.** Both. Owner: car.
   Cause: `ui/screens/TripsScreen.kt:155` deletes whatever is newest at the second tap; `ui/screens/FuelPanel.kt:66` stays armed.
   Test: `confirmInTheFuelLogDoesNotDeleteTheFillMegJustLogged`
3. **A drive that ends while the unit's clock still reads 1970 is thrown away once the history is full (200 trips).** Both. Owner: core.
   Steps: 200 trips kept, a cold start with no GPS or network time, a short drive.
   Cause: `data/Trips.kt:163` sorts by start time, then keeps the first `maxTrips`: the newest drive counts as the oldest. Meg's notes had
   the same and were fixed (`MegMemoryHostileTest`).
   Test: `monkey/TripFileFindingsTest.aDriveFinishedBeforeTheClockWasSetIsKeptWhenTheHistoryIsFull`
4. **The same line twice in `trips.tsv` crashes the Trips screen, every time it is opened.** Both. Owner: core.
   Rare (a damaged or hand-edited file), but the driver cannot get out of it. The kilometres also count twice.
   Cause: `data/Trips.kt:161` keeps both; the list's keys are the ids (`TripsScreen.kt:131`), and Compose throws on two the same. The
   fuel log already keeps one per id (`FileFuelLog.load`).
   Tests: `aDuplicatedLineInTheTripFileDoesNotCrashTrips`, `monkey/TripFileFindingsTest.aLineTwiceInTheFileIsOneTrip`;
   `monkey/DamagedFilesStormTest` found it on its own and is red until it is fixed.

### Medium: a button that does nothing, or a card in the way

5. **HOME leaves the "Let Meg bring Cockpit to the front" card up**, over Home. Both. Owner: lead (shell).
   Cause: `CockpitApp.kt:320`, the HOME key's branch closes the quick panel and Meg, not `frontOffer`.
   Test: `homeKeyPutsTheOfferCardAway`
6. **The same card stays over the standby clock.** Both. Owner: lead (shell).
   Steps: the card is up, nobody touches the unit for the standby time. The code says "not over the splash or the standby clock".
   Cause: `CockpitApp.kt:690` draws it on any screen; only the moment it is raised (line 500) looks at the screen.
   Test: `theOfferCardIsNotOverTheStandbyClock`
7. **BACK with Meg over that card answers the card "Not now" for good, and leaves Meg up.** Both. Owner: lead (shell).
   Meg is drawn on top. The offer is made only once, so the driver never sees it again.
   Cause: `CockpitApp.kt:661`, `frontOffer` is asked before Meg.
   Test: `backWithMegOverTheOfferClosesMegFirst`
8. **Edit Home works once, then only closes the panel.** Both. Owner: lead (shell).
   Steps: quick panel, Edit Home, tap About in the list, quick panel, Edit Home. Settings stays on About.
   Cause: `CockpitApp.kt:638, 685`. `key(settingsPage)` rebuilds the page only when the value changes, and it is still Home. From the code,
   "open wake phrases" said twice goes the same way (not tested).
   Test: `editHomeWorksTheSecondTimeToo`

### Low

9. **BACK in the middle of a side-by-side pick leaves Apps** instead of ending the pick. Both. Owner: home.
   In `FINDINGS.md` since 14 Dec; it still happens. Cause: `ui/screens/AppsScreen.kt:86`, no BackHandler while picking.
   Test: `backCancelsSideBySidePicking`
10. **An app on Home's shortcut row that was uninstalled still looks installed when the driver comes back.** Both. Owner: home.
    A tap then says it is gone, and the tile still does not change until Home is left.
    Cause: `ui/screens/HomeScreen.kt:307`, the name is read once per package, not again on return.
    Test: `aShortcutWhoseAppWasRemovedSaysSoWhenTheDriverComesBack`

## What held

- `InvariantStormTest`, on `f52e47a`: about 7,400 events (seeds 21 full, 22 Lite). After every step: the dock is right, Meg is shown once and
  only in one place, the Settings page shows the stored values, the file agrees with the app, BACK always leads Home. Mixed in: windows down
  to 400 x 300, process death, permissions taken away, apps removed, a disk that refuses the records, a stuck writer.
- 60 activities made and thrown away: no receiver, thread or activity left behind (before the merge of `f52e47a`).
- Settings files damaged at random, 40 of them: always read as settings that work.
- `MonkeyTest` at 150 events a screen (seed 79) and `ShellStormTest` (seed 78, before the merge): no failure.

## Rig faults fixed on the way

- `Forms.settings` still aimed at the Settings list as it was before pages were added, so it typed into no field (0 texts). It goes by page
  now, and `MonkeyTest.settingsForms` fails if nothing was typed.
- The probe called it a wedge when the demo car went into reverse during the probe itself.

## Not covered yet

- Heap growth over a long run, and location listeners, are not measured (only activities, receivers and threads are).
- The whole app was not run with the clock at 1970; only the trip store was.
- The storm rarely reaches Settings > Vehicle, and the Wake, Screen control and Notes pages are tapped but not compared with the store.
- Nothing ran on a device.

## Round 2, first part (22 Dec): what Meg does to the cockpit itself, as of `f52e47a`

3 breaks, 7 red tests, all in `monkey/MonkeyVoiceFindingsTest.kt`.

### High

11. **Meg takes the rear view away while the car is in reverse.** Full app only (Lite has no Parking screen). Owner: lead (shell).
    Steps: Parking, the car in reverse, "go back", "close everything", "turn off the screen" or "open settings". The screen becomes Home,
    the standby clock or Settings. BACK, HOME and the Exit button all refuse this in reverse (`home()`, `inReverse`).
    Cause: `CockpitApp.kt:411-418` (`standby`, `open` of `CockpitShell`) and the host's `openScreen` change the screen without that check;
    `CockpitActs.away()` goes through them. `FINDINGS.md` named `openScreen` on 14 Dec.
    Tests: `goBack...`, `closeEverything...`, `turnOffTheScreen...`, `openAScreenKeepsTheRearViewInReverse`
12. **"Delete my last trip", a drive is saved, "yes": the new drive is deleted, not the one she asked about.** The same with "delete the
    last fill up" and a new fill-up. Both. Owner: meg.
    Breaks 1 and 2 again, by voice. Cause: `CockpitActs.records()` looks for the newest at the yes; the question carries no id
    (`CockpitPlan.act`).
    Tests: `yesDeletesTheTripSheAskedAboutNotTheOneSavedMeanwhile`, `yesDeletesTheFillSheAskedAboutNotTheOneLoggedMeanwhile`

### Medium

13. **"Open quick panel" on the standby clock: she says "Here's the panel" and none is shown.** Both. Owner: lead (shell).
    Cause: `CockpitApp.kt`, `CockpitShell.quick` sets the panel open without waking, and the panel is not drawn over Standby.
    Test: `openQuickPanelOnTheStandbyClockShowsThePanel`

## Round 3 (22 Dec): the code new in `97c40ce`

8 breaks, 10 red tests. 1 to 10 are confirmed fixed: their tests are green on `97c40ce`.

### High

14. **Louder with speed: each restart of Cockpit on the motorway leaves the music louder for good.** Both. Owner: media.
    Steps: the setting on, the driver's music at 5, 120 km/h (it rises), Android ends Cockpit behind another app and it starts again, park.
    The music stays at 7. The rule alone, on High and a 30-step scale, went 12, 20, 28, 30 over three such drives: the top of the scale.
    Cause: `MusicVolume.kt` makes a new `LouderWithSpeed` per composition (its comment says one per process), and a new one takes the raised
    level for the driver's own (`data/LouderWithSpeed.kt`, `on`, `b == null`). The driver's level has to outlive the process.
    Test: `monkey/MonkeyRound3Test.parkedTheMusicIsTheDriversLevelAlsoWhenCockpitWasRestartedOnTheMotorway`; the same drive without the
    restart (`...AfterTheMotorway`) is green.
15. **"Oil change not done yesterday" records an oil change.** Both. Owner: car. Also "was not done last month", "wasn't done last week".
    The next reminder is then a year late. Cause: `voice/core/ServiceDateTalk.kt`, `said` never looks for a "not".
    Test: `monkey/ServiceWordsFindingsTest.aJobThatWasNotDoneIsNotRecorded`
16. **A year that is said is dropped: "oil change done on 5 March 2024" is stored as 5 March 2026, "done in 2024" as today.** Both. Owner: car.
    Cause: `ServiceDateTalk.onDay` and `CUES` know no year.
    Test: `monkey/ServiceWordsFindingsTest.theYearThatWasSaidIsKept`

### Medium

17. **A copy brought into a full history (200 trips).** Both. Owner: settings. One of the unit's own trips is thrown away, she counts 20
    trips as added while nearly all of them were dropped again, and bringing the same copy in twice "adds" 19 more.
    Cause: `CockpitCopyIo.bringIn` adds one at a time, and `StoreRules.trim` keeps the one just added and drops the oldest other.
    Tests: `MonkeyRound3Test.aCopyBroughtIntoAFullHistory...`, `aCopyBroughtInTwiceIntoAFullHistory...`
18. **A copy saved while a record is still being written lacks it.** Both. Owner: settings. Matters on a slow disk, or when the disk refuses
    writes: then the record is only in memory, and the copy was the way to save it.
    Cause: `CockpitCopyIo.make` reads the files, not the live stores. Test: `MonkeyRound3Test.aCopySavedRightAfterADriveHoldsThatDrive`
19. **"Remove Apps from Home" can put YouTube Music there when it is not installed, and she says "com.google.android.apps.youtube.music is in
    its place".** Lite. Owner: meg. Cause: `voice/core/HomeTalk.kt`, `HomePlan.remove` takes the default links without looking at the apps.
    Test: `monkey/HomeWordsFindingsTest.removingAShortcutNeverPutsAnAppThatIsNotInstalled`
20. **"Show me the way to home", "show traffic to home" and "add a stop to home" are taken as edits of Home's layout.** Both. Owner: meg.
    She answers that she does not know "me the way" as something Home can show. Cause: `HomePhrases.PUT`, "show/add ... to home".
    Test: `monkey/HomeWordsFindingsTest.askingForTheWayHomeIsNotAnEditOfHomesLayout`

### Low

21. **Words by voice.** Both. Owner: meg. "Replace Radio with Maps on Home" when both are there: they change places, she says Maps is in place
    of Radio. "Hey girl wake word off", the table's own example, is not understood by the local grammar (her chat may still catch it).
    Tests: `HomeWordsFindingsTest.replacingWithSomething...`, `theWakePhrasesAreSwitchedByTheirOwnName`

### What held

- Settings by voice: every setting with every name and up to three choices, in nine ways of saying it. None changed a wrong setting. 15 ways of
  saying no or only asking ("don't ...", "is ... on", "why is ...") changed nothing. `InvariantStormTest` with these sentences mixed in (seeds
  51 full, 52 Lite, 600 steps each): Settings, Home's tiles and the file always agreed.
- The whole app with the wall clock at 1 Jan 1970 (seed 41): both storms, `MonkeyTest` on every screen, service and fuel forms, and the everyday
  Home, Edit Home, Apps and Lite journeys. No failure. `DailyShellTest` was cut off by my time limit there, so it says nothing.
- Damaged settings and record files: green now.

### Not covered yet

- Damaged copy files, a copy brought in while a trip is being recorded, and calls during louder with speed.
- The service date picker on screen, and locale or time zone changes under it.

## Round 4 (23 Dec, 00:10 to 00:25 UTC): `11cbb6b`

By number: 11, 12, 13, 14, 17, 18, 19, 20 and 21 are fixed, their tests are green. 15 and 16 are still red (with car); of 15 only "the oil
change wasn't done last week" is left. 3 new breaks, 3 red tests, all in louder with speed. Owner: media. All of them leave the music louder
than the driver set it.

22. **High. Mute and unmute at 120 km/h, then park: the raised level stays (18 instead of 10 on a scale of 30).** Both.
    Android 11 reports a muted stream's level as 0 (read in its own `AudioService.getStreamVolume`), and the app's fallback mute sets it to 0.
    `LouderWithSpeed.on` takes that 0 for the driver's level, and at the unmute the raised level.
    Cause: `data/LouderWithSpeed.kt`, `on`: the "someone else set the volume" branch comes before the look at `muted`.
    Shown for the rule only: Robolectric's audio keeps the level while muted, so an app test is green there. Worth a check on the unit.
    Test: `monkey/LouderStormTest.mutedAndUnmutedOnTheMotorwayTheDriversLevelIsKept`
23. **Medium. Switched off while muted: unmuted later, the music is as loud as the motorway had made it.** Both.
    Cause: `LouderWithSpeed.off` forgets the driver's level even when it does not put it back (`i.muted`), and a muted level of 0 is never
    "still where this left it". Test: `monkey/LouderStormTest.switchedOffWhileMutedTheDriversLevelComesBack`
24. **Medium. With a start-up volume set, a restart on the motorway makes that the driver's level.** Both. The driver's music at 5, raised, the
    start-up volume at 6 (12 of 30): Cockpit starts afresh and lowers it to 6; parked it stays 6. The setting promises to lower only.
    Cause: `MusicVolume.kt`: the start-up level is worked out from the raised level, not from the driver's kept one, and it hides the kept one.
    Test: `monkey/MonkeyRound3Test.parkedTheMusicIsTheDriversLevelAlsoWithAStartUpVolume`

### What held

- Best (online) hearing: `EarsStormTest`, 2,700 listens over three seeds with a fake service: refused key, unreachable service, dropped lines
  in mid sentence, nonsense answers, a microphone taken away, barge-ins. Each ends once, says nothing after a stop, never holds the microphone
  while the phone's recogniser starts, leaves no microphone or thread behind. No request left this machine.
- The copy: 4,000 damaged ones all refused; 120 with nonsense under a good checksum changed nothing that was there; one brought in during a GPS
  drive did not cut it. `CopyStormTest`.
- Louder with speed without a mute: 8,000 random drives with calls, tunnels, restarts, Low and High. Parked it is always the driver's level.
- The service date picker: what it shows is what is stored, also across the clock change in London. `ServiceDatePickerTest`.
- Midnight, 31 December into 1 January: the full app in India time and Lite in UTC (500 and 600 steps), and the fuel and service forms. 1 January
  1970: the Lite storm. No failure.

## Round 5 (23 Dec, 08:10 to 08:30 UTC): `a62df1b`, the hostile side of the new features

15, 16, 22, 23 and 24 are fixed: their tests are green. 7 new breaks, 7 red tests, and one more that is skipped unless the clock is before 2024.

### Medium

25. **The number pad open, "switch to miles", Save: 8,000 km is stored as 12,875 km, without a question.** Both. Owner: car.
    Cause: `ui/screens/FuelPanel.kt`, `typing` holds digits only; `OdoForm.typedKm(pad, u)` reads them in the unit of the moment. A jump
    under 10,000 km is not asked about, so a low odometer is stored wrong and spoils the mileage.
    Test: `monkey/OdoPadFindingsTest.aChangeOfUnitsWhileThePadIsOpenKeepsTheReading`
26. **In miles, the last fill-up's own reading is refused: "Below the last fill-up's 6,214 mi", with 6,214 typed.** Both. Owner: car.
    One reading in five (9,464 of the 50,001 from 10,000 to 60,000 km). The pad fills it in itself, so opening it and saving is enough.
    Cause: `data/FuelLog.kt`, `OdoForm.digitsOf` and `typedKm` round to whole miles and back, up to 1 km low; `OdoRule` compares km.
    Test: `monkey/OdoPadFindingsTest.inMilesTheLastReadingItselfIsNotRefused`

### Low

27. **A fill-up refused because the clock still reads 1970 empties the odometer and greys Save out.** Both. Owner: car.
    Cause: `FuelPanel.kt`, the Save button takes `onSave` for stored (`saved = true`, `odo = null`); `TripsScreen.kt:222` may refuse it.
    Test: `monkey/OdoPadFindingsTest.aFillUpRefusedForTheClockStaysInTheForm`, skipped with a normal clock; red here with the clock moved.
28. **Digits typed within one drawn frame are lost: 528473 leaves "3".** Both. Owner: car. Only when a frame hangs; typed as fast as a hand can
    with frames drawn, all are kept (a green control). Cause: `FuelPanel.kt`, `onKey` adds to the digits of the last composition (`pad`), not to
    `typing`. Test: `monkey/OdoPadFindingsTest.digitsTypedWithinOneFrameAreAllKept`
29. **About says "99th percentile 50.0 ms" for frames that took 400 ms, and counts a negative or not-a-number timing as a fast frame.**
    Both. Owner: settings. `Smoothness.pct` promises "never better than measured"; the last bin (50 ms and slower) is printed as 50.0.
    `perf/FrameStats.kt`, `histogram` puts impossible timings in bin 0.
    Tests: `monkey/HostileFilesTest.frozenFramesAreNotReportedAsFiftyMilliseconds`, `impossibleTimingsAreNotCountedAsSmooth`
30. **A 4 MB router answer full of junctions beside the line takes over 20 s to read, on this machine.** Both. Owner: maps. The route does not come
    meanwhile. Only a broken or hostile server sends one. Cause: `source/OpenRoute.kt`, `lanesOf` walks the whole line for every junction
    (`nearestIndex` stops early only on the line). Test: `monkey/HostileFilesTest.aFourMegabyteAnswerFullOfLanesIsReadInTime`
31. **Two "set this as home" waits at once: the first to end turns the GPS off for the other.** Owner: maps. Not reachable today: nothing calls
    `MegNavigator.saveHere` yet, and the map has one banner. It will be when Meg gets the words. Cause: both hold the GPS under one name
    (`OpenMaps.HERE`). Test: `monkey/HereStormTest.twoWaitsAtOnceTheFirstToEndLeavesTheGpsOnForTheOther`

### A question, not a break

A settings file with "hearing Phone" and no schema number becomes online hearing (`DrivingSettingsTest` asks for that: "a file older than the
number"). By the git history the number (`6c2621e`) came before the hearing setting (`e20501f`), so no build wrote such a file: it can only be a
damaged one, and `Settings.hearingOf` says a broken file sends no audio away. For the owner of settings to decide.

### What held

- "Here": 800 random runs of one wait at a time (400 a seed): the GPS is on exactly while it waits, and each ends once. On the real map, two seeds
  of 24: tapped twice, cancelled, the map left, BACK, HOME, the window changed, the app rebuilt and killed: the GPS hold always came back.
- Damaged and newer trips (with place names), fuel (with odometers), service and settings files: `DamagedFilesStormTest`, seed 5.
- Lanes: 300 answers with 400 lanes, unknown arrows and wrong types everywhere: the route always comes through, never more than six are shown.
- Settings: damaged and future numbers keep a Phone choice, the move happens once, and an old copy does not undo it.
- The speed reminder at every limit in both units: stored, on the page, unchanged by a switch of units. "Don't warn me at 90" changes nothing.
- About with no frames, one, 299 and 300. The storms: full and Lite, 700 steps each (seeds 91, 92); the demo's phone shape, fuel and settings forms (93).
