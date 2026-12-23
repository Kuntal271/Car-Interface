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
