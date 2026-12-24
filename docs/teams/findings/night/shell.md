# Night review, 24 December 2026: shell

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## S1. Dock and status bar cut a blank slab through the scenery on the S24

Value 5, size M, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/test/java/dev/kuntal/cockpit/ui/shell/LetterboxTest.kt

**Seen:** Shell.kt fills StatusBar (about line 122) and Dock (about line 218) with opaque p.bg, while SkinBackdrop paints the scenery over the whole display. In the Phone@Monsoon picture the leaves and huts stop at the dock and start again to its right; the border strip also ends at the canvas edge. Pixel steps of 40-64 were measured at that edge in five drawn worlds (11 in Daylight).

**Do:** Drop the opaque fill of both when the look has art or a backdrop. This is safe: screens are swapped without sliding and content ends at 1168. Keep hairline, mark and icons; draw the border strip across the full display. Dim labels over the existing right-hand scenery measure 4.28:1 at worst in Konkan day (1 % of pixels at 4.70), so add a light scrim reaching the display edge only where a label falls under 4.5:1. Extend LetterboxTest with the real bar and dock for the art worlds.

## S2. The screen goes dark mid-drive: nothing in the app keeps it on

Value 5, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/data/Standby.kt, app/src/main/java/dev/kuntal/cockpit/CockpitShell.kt, app/src/main/java/dev/kuntal/cockpit/TurnWatch.kt

**Seen:** Confirmed in code, not run on a device. A search of app/src/main for KEEP_SCREEN_ON, keepScreenOn and WakeLock finds nothing. docs/teams/FINDINGS.md:277 recorded it as 'low' and it was never fixed. The in-app clock has the opposite fault: the standby loop in CockpitApp.kt (about line 360) counts only touches, keys and Meg as activity. With Standby on 5 min and no route, the first red light after a long untouched drive puts the clock over Drive, and moving off does not take it away.

**Do:** Add a pure rule keepOn(guiding, moving, msSinceMoved) in data/Standby.kt: true while a route is guided (ours or Google's turn card), while the car moves (TurnWatch.speedKmh, so GPS counts in Lite), and for 5 minutes after it last moved. Apply it in CockpitApp with a DisposableEffect on View.keepScreenOn; clear it in Standby, on dispose and in snapshot mode. In the standby loop call wake() at MOVING_KMH or more. If the timer (not the 'Screen off' tile) started Standby and the car moves, go back to returnTo. This helps only while Cockpit is in front; other apps manage their own screen. Tests: the rule; flag on while guiding and at a red light, off 5 minutes after parking; 20 minutes of driving then a 20 s stop shows no clock.

## S3. The phone's screen goes dark in the middle of a drive, even while our map is guiding

Value 5, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** Confirmed. No keepScreenOn, FLAG_KEEP_SCREEN_ON or WAKE_LOCK anywhere in app/src/main. CockpitApp's standby loop works out `routed` for its own timer only. FINDINGS.md:277 noted it as low and it was never done; it is not in BACKLOG.md. Driver: in a mount, the next turn goes black at the phone's timeout and he must unlock a phone while driving.

**Do:** One pure function ScreenAwake.keep(routed, movedLatelyMs, screen): true while a route runs (ours or Google's) or the car moved within the last 5 minutes, false on Standby. Do not use 'charging' alone, as proposed: Lite left open on a bedside charger would stay lit all night. Set rootView.keepScreenOn from it beside the existing rootView effect in CockpitApp, clear it in onDispose, and let the standby loop use the same `routed`. No permission needed. JVM test for the rule, one Robolectric check of the view flag.

## S4. Home's range is a fixed 6.6 km per percent, so Home, Cruise and Meg disagree, and the low-fuel banner gives no figure

Value 5, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeContent.kt, app/src/main/java/dev/kuntal/cockpit/data/Estimates.kt, app/src/main/java/dev/kuntal/cockpit/data/Overlays.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** Checked. HomeScreen.kt:243 uses Range.km, fuel % times KM_PER_FUEL_PCT = 6.6, commented 'Provisional' (HomeContent.kt). Cruise and Meg use FuelEstimate.range with the logged km/L and TANK_L = 45. Home@Dial+day.png shows 62 % as about 409 km; at a logged 10 km/L the other two say about 280. OverlayWatch.fuel always builds LowFuel(pct, null), so OverlayHost's 'about N km left' text can never show. The code assumes two tank sizes, 52 L and 45 L. docs/teams/home.md lists the range as open; BACKLOG.md does not. Backlog 38 covers Lite only.

**Do:** Delete object Range. Pass driveExtras.logKmPerL and x.avg (both already in CockpitApp) to HomeScreen and call FuelEstimate.range. With neither known show 'Range –', never a constant. Keep one TANK_L. The Indian EcoSport is sold with a 52 L tank as far as I know, so confirm it in the owner's manual before changing 45. Give OverlayWatch.fuel(pct, nowMs, kmPerL) the log mileage from OverlayHost and fill LowFuel.rangeKm rounded to 5, as CarAlerts does. Extend the CarDailyTest that compares Meg and Cruise to cover Home and the banner, and re-record the Home snapshots.

## S5. The phone's screen goes dark in the middle of a drive

Value 5, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** A search of app/src/main finds no keepScreenOn, FLAG_KEEP_SCREEN_ON or wake lock. Standby is off by default, so only the phone's own timeout decides. FINDINGS.md:277 lists it as low; it was never built and is not in BACKLOG.md.

**Do:** Pure rule KeepAwake.wanted(...): true while a route is on, while Meg is up, for 10 minutes after the last touch on Drive or Split, and while a real speed (adapter or GPS, held by LastSpeed) is 3 km/h or more. Correction: the simulator's speed must not count, or the demo would keep a phone on a desk awake for ever. False on Standby and when parked and idle. Apply it in CockpitApp with a DisposableEffect on LocalView.current.keepScreenOn; no permission needed, and it works only while Cockpit is visible. Unit test the rule, plus one Robolectric test: on with a route, off in Standby.

## S6. Allowing the microphone on Ready to drive does not start Meg, though the row says "OK: Meg hears you"

Value 5, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ReadyPage.kt, app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/test/java/dev/kuntal/cockpit/settings/ReadyPageTest.kt

**Seen:** ReadyPage's permission callback only does reads++. MegService.start is called only from MainActivity's onCreate path, onRequestPermissionsResult for REQ_MEG, and onStart. The permission dialog only pauses the activity, so none of these runs. WakeWord.start had already returned at the permission check. The existing test hides it by leaving and coming back.

**Do:** In the callback, when RECORD_AUDIO is now granted, call MegService.start(ctx); or in MainActivity.onResume when it was missing at the last look and is granted now. Test it with MonkeyHarness.pauseResume(), not leave()/comeBack().

## S7. The status bar clock runs into the date in the wide-lettered themes

Value 5, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt

**Seen:** Shell.kt puts the time at x=28, size 36, and pins the date at x=122, which leaves 94 px. Measured from the font files over all 1,440 times: Neon Rain, Ukiyo and Arcana are too wide at every minute, Starlite at 52%, Konkan 34%, Four Colour 29%, Highway 10%, Jantar 1%. The worst is 126 px. Arcana and Four Colour were not in the original finding.

**Do:** Lay time and date in a Row from x=28 with a 14 px gap. Reserve the width of the widest time in the current face (rememberTextMeasurer, using the widest digit, not only 00:00) so the date does not move each minute. Test every theme at 00:00, 08:08 and 20:08.

## S8. Dock and status bar cut a blank slab out of every theme's scenery on the S24

Value 5, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt

**Seen:** Shell.kt fills both StatusBar and Dock with p.bg, and the border strip is exactly 1280 design px wide. Seen in the S24 pictures: Drive in Konkan has the palm leaves cut dead at both edges of the dock and the strip stopping short of the screen edges; Drive in Highway and Home in Konkan at night show the same.

**Do:** Leave the two fills out when the skin has a backdrop, art or a Home scene, and keep the dock's hairline. Draw the border strip at full display width at y = 48 x scale, only while the chrome shows (not Boot or Standby). Keep dock labels at 4.5:1 or better by lowering the scenery's alpha there. Check at 2340x1080 and 1280x800. Coordinate with the uncommitted theme work.

## S9. Press play and the hand-drawn world disappears

Value 5, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt

**Seen:** HomeScreen.kt draws figures.hero only in MediaPrompt, when no track is playing. PlayingCard shows a plain rounded cover, and AlbumArt in Extras.kt puts a 150 dp emblem on a flat box. In the review picture Playing.png the biggest card on Home is a grey square with a note. No world has a review picture with music playing.

**Do:** Cut the cover with the look's own PictureFrame instead of a rounded clip. When a track has no cover, let AlbumArt show figures.hero at 200 dp and up, and the emblem below that size. Seat the look's companion (companion.idle, 92 dp) on the cover's lower right corner at about (238,346). The proposed (250,356) runs past the cover's edge at 334,442. It is decoration only: no touch, no spoken label, and Meg's own mark in the bar stays. Add one playing picture per world to the review set. Fit it to the uncommitted world work in HomeScreen.kt and PictureFrame.kt.

## S10. Changing the theme is a hard cut with the art popping in late

Value 5, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt

**Seen:** CockpitApp.kt swaps the palette in one frame. SkinBackdrop calls SkinArtCache.entered, which clears every kept drawing, and rememberDrawing gives null until each new one is decoded. So the new colours arrive first and the pictures follow one by one.

**Do:** Decode the four drawings Home needs first (scene, tone, hero, emblem), waiting at most 400 ms. Hold a still of the old screen, switch, then open the new look in a growing circle for 450 ms. The still takes no touch, never lies over Meg, and its bitmap is released at the end. Skip the effect with Reduced motion, in Light frame mode, while driving, and while Meg is open. entered() must keep the drawings just decoded. One look is about 40 MB, so do not decode all of both. Not checked: that graphicsLayer.toImageBitmap works on Android 11 with this Compose version; without it, use a plain 200 ms fade.

## S11. With a real adapter chosen, Cockpit still shows and speaks invented fault codes, trips and service dates

Value 5, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Settings.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitData.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SceneParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/PrefTalk.kt

**Seen:** demoData defaults to true (Settings.kt:57), and choosing an adapter changes only the source. CockpitData.kt then still picks MockDiagSource and mixes mock trips, fuel and service records into the real ones. The spoken fault alert in CarAlerts.kt does not say it is a demo. Shell.kt:152 counts demoData as demo, so the bar hides that a real adapter was lost. The switch is named "Doors, climate and media", which does not tell the driver this.

**Do:** Add one derived value to Settings, for example madeUp = demoData and the source is not an OBD adapter. Use it wherever demoData is read: Shell.kt:152, HomeScreen.kt:169, SceneParts.kt:181, CarWatch.kt:209, CockpitViewModel.kt:120, 121, 230 and 231. Do not overwrite the stored demoData, or going back to the Simulator would leave it off for good. Hide the switch while an adapter is chosen; otherwise call it "Made-up values" and list what it covers. "Demo data on" with an adapter says why not. Mock fault codes and mock service lines are never spoken as real, in any build. Tests: an adapter from default settings gives ObdDiagSource and no mock trips; back to the Simulator restores the demo; a lost adapter shows amber.

## S12. The next turn disappears as soon as you leave the Maps screen

Value 5, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** The turn arrow is drawn only in SplitScreen.kt and SplitMapParts.kt. On Home our own route shows minutes and "On the way". On Drive, Media or Phone there is nothing.

**Do:** While a route runs, show the turn arrow, the distance and a short road name in the middle of the status bar on every screen but Maps, in place of the link text. In the pictures the space from x 420 to 860 is free. It follows Google's route when Google Maps is guiding, ours otherwise. In Lite the link row returns early, so draw it there too. Give it its own 56 px touch area that opens Maps and wins over the quick panel's. A lost adapter must still show in amber beside it.

## S13. A new world each day

Value 5, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Settings.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/ScreenRunWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt

**Seen:** There are 20 looks in the working tree, but the app keeps one until somebody changes it in Settings. Nothing rotates.

**Do:** Add "A new one each day" to Themes, off by default, choosing among the looks the driver ticked. The day's look comes from the date, so it stays the same all day. Work it out again when the screen or unit wakes on a new day with the car standing, not once per process start, since a Home app can run for days. Use the same function as the day and night choice, in CockpitApp and ScreenRunWindow. Picking a theme by hand turns it off and says so. Add phrases in both languages with tests.

## S14. The clock runs into the date, and "Trips" into its Demo tag

Value 4, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Shell.kt fixes the date at x 122 and the clock at x 28. Measured end of "20:00" at 36 px: Carter One 145, M PLUS 137, Young Serif 132, Paytone 130, Kaisei 127, Righteous 127, Yatra 123 (Dial 104). "Trips" ends at 120 in Young Serif and 114 in M PLUS, with the Demo tag at 110.

**Do:** One baseline row from x 28: clock with a minimum width of 80, a gap of 14, then the date. The same for the Trips title and its tag. Test per skin at 20:00 and 08:06 that the two never meet.

## S15. The next turn disappears as soon as I leave Maps

Value 4, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeContent.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** Confirmed. The turn is drawn only in SplitScreen.kt. HomeContent.routeTile gives Home the place and the minutes left, not the turn. Drive, Media, Trips and Phone show nothing about a running route. Drive@Dial+day.png: the middle of the status bar holds only the link word, with wide space on both sides. Value 4, not 5, because Meg still speaks the turns.

**Do:** In Shell.kt, while a route is guided and the screen is not Split, draw a turn item in the middle of the status bar: TurnArrow at 28 px, the distance in 24 sp condensed, the road name cut to about 260 px, with its own 56 px high target opening Dest.Split. It sits inside the existing bar, so it covers nothing. Keep the link dot to its left, and the word 'OBD' when the link is lost. Read OpenMaps.running(ctx)?.nav?.state and NavWatch.guide, Google's card winning as on the map; never start the map engine for it. Put the words in a pure function beside routeTile so only a changed string recomposes. Dim it while rerouting or when the fix is old. Check the widest texts against Meg's button on the right.

## S16. Lite: a walk after parking moves 'where did I park' to where I walked

Value 4, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/data/Parking.kt, app/src/test/java/dev/kuntal/cockpit/data/ParkingTest.kt

**Seen:** Confirmed in code, not run. A trip closes after 180 s of standstill (Trips.kt:267). In Lite the GPS stays on for a while after that, and a new trip opens at 3 km/h and is kept from 0.3 km, which a walk reaches. The driving fix needs more than 10 km/h, so it is null, spot() falls through to the fresh fix and overwrites the right place. With no fix at all, the spot is cleared.

**Do:** Add a pure rule Parking.walked(trip, driving, carData) in data/Parking.kt: no car data, no driving fix, and a top speed at or under DrivingFix.DRIVE_KMH. In onTripSaved take the driving fix first; when the rule holds, leave the parked spot alone. Also do not store the walk as a trip, or Trips and Last trip show it as a drive. Do this before the 'one drive cut in two' finding, whose join must never swallow a walk. Tests: a drive saved with spot A, then 0.4 km at a top speed of 5 km/h, leaves A and its time unchanged; an adapter drive at 40 km/h without GPS behaves as now.

## S17. Home's fuel range ignores the fuel log and disagrees with Meg, Drive and the low-fuel banner

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeContent.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** Confirmed. HomeScreen.kt:243 calls Range.km = fuel % x 6.6, marked 'Provisional'. MegCar.kt:45, DriveVariantsScreen.kt:356 and CarAlerts.kt:80 use FuelEstimate with a 45 L tank and the logged km/L. At 62% Home says 409 km, while an owner logging 11 km/L hears about 307. docs/teams/home.md asks for one number; it was never done for Home. Driver: the screen seen most shows the higher, wrong figure.

**Do:** Pass driveExtras.logKmPerL and driveExtras.avg into HomeScreen, use FuelEstimate.range(fuelPct, logKmPerL, avg)?.km, and keep the dash when null. Delete object Range. A new owner with no fill logged then sees a dash until the estimate has its first half kilometre: that is honest, so accept it. Test that Home, CarFacts.rangeKm and Cruise agree at 62% and 11 km/L. Re-render the Home reference pictures.

## S18. On the S24 Android's own navy splash with the old blue gauge comes before ours, whatever the look

Value 4, size S, ux (Engineering). Files: app/src/main/res/values/colors.xml, app/src/main/res/values/themes.xml, app/src/main/res/values-v31/themes.xml, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** There is no values-v31 folder, windowBackground is @color/bg = #050A14 (the Ford navy), and nothing in the app mentions SplashScreen. Android 12+ shows its splash for every app on a cold start, whatever the targetSdk. Dial is #0F0F0E, Konkan #E3D3AE, Natsu #D8CDA2, Daylight #E9EEF5. From code and documented Android behaviour, not seen on the phone.

**Do:** Add res/values-v31/themes.xml: Theme.Cockpit with a transparent windowSplashScreenAnimatedIcon and windowSplashScreenBackground, and one small child style per palette background, day and night. When palette.bg changes, on SDK 31+, call activity.splashScreen.setSplashScreenTheme(style); Android keeps it for the next cold start. Change @color/bg to the default look's #0F0F0E for the Android 11 unit, which cannot switch it. Test: every palette in Themes.all has a start style of its own background colour, so a new look cannot forget it.

## S19. Every phone update depends on one auto-made debug key in this container, recorded nowhere

Value 4, size S, risk (Engineering). Files: app/build.gradle.kts, tools/release.sh, docs/INSTALL.md, docs/adr/0006-sideload-with-debug-key.md

**Seen:** Checked: demo v39, v41 and Lite v1, v2 are all signed eb27c7f8...5748, which is /root/.android/debug.keystore here (9 December). The only signer in the docs is the Mac's 968cbbad...4149 (docs/reviews/security.md:93). demo and lite always sign with "debug". ADR-0006 says to record the signer in INSTALL.md; it is not there. If this container goes, the next APK is refused as an update.

**Do:** 1) Write the signer into docs/INSTALL.md and ADR-0006. 2) tools/check-signer.sh <apk>: compare apksigner's digest with the recorded one and fail if it differs; run it before any APK is sent. 3) demo and lite read a COCKPIT_UPDATE_KEYSTORE variable of their own, else debug. Do not let them use cockpitRelease: a release key set later would sign them differently and cause the very break. 4) The lead asks the owner to keep a private backup of the keystore file; it never goes into git.

## S20. Every APK calls itself the same version, so nobody can tell on the phone which build is installed

Value 4, size S, ux (Engineering). Files: app/build.gradle.kts, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, tools/env.sh, tools/phone-apks.sh

**Seen:** versionCode 1 and versionName 0.1.0 are fixed. aapt2 shows "0.1.0-demo-media" for both v39 and v41, and "0.1.0-lite" for Lite v1 and v2. v41 and both Lites say NO_VALID_GIT_FOUND. About shows only versionName. tools/env.sh points at /opt/homebrew paths that do not exist on this machine.

**Do:** Read -PbuildNo and the short commit (git rev-parse through providers.exec, else "local") into BuildConfig, only for the demo, lite and release builds so debug and test builds stay cacheable. Append +45.f6803b7 to versionName and show "Build 45, f6803b7" in the About version row. Leave versionCode at 1 so an older APK can still be put back. Add tools/phone-apks.sh <n>: build demo and lite, copy them out by number, print the badging and run the signer check. Make env.sh set its paths only when the directories exist.

## S21. "Go home" with no Home saved opens a search that never saves Home

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/test/java/dev/kuntal/cockpit/daily/DailyGoHomeTest.kt

**Seen:** driveToSaved only sets the Boolean searchOnMap. SearchPanel's `setting` always starts null, so tapping a result starts a drive and Home stays unsaved. The next "go home" does the same again.

**Do:** Carry a nullable SavedKind instead of the Boolean and use it as the first value of `setting`. Banner: "Home isn't saved yet: tap a place, or Here". Stay on the panel after saving. Extend DailyGoHomeTest.

## S22. Meg is hidden behind the keyboard, most easily after "Set destination with Meg"

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt

**Seen:** AskMegRow does not hide the keyboard, while pick() and close() beside it do. MegLayer sits at the bottom of the screen, and there is no windowSoftInputMode or imePadding. In Settings a custom onDone replaces the default hide. Read in code, not run on a phone.

**Do:** In CockpitApp, a LaunchedEffect on "Meg is up" hides the keyboard and clears focus. Also hide it in AskMegRow's tap and in the Settings onDone. Add tests.

## S23. The phone's volume keys bring up Android's volume panel over Cockpit, on top of its own volume card

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/SystemVolume.kt

**Seen:** Nothing in main handles onKeyDown, dispatchKeyEvent or KEYCODE_VOLUME. SystemVolume uses flag 0 for its own changes so no system panel shows, and OverlayHost draws its own card, but the hardware keys go straight to Android. This breaks the rule that nothing may cover the screen.

**Do:** In MainActivity.onKeyDown/onKeyUp handle volume up, down and mute with adjustStreamVolume(STREAM_MUSIC, ..., 0) and consume them. Pass them to super when AudioManager.mode is not MODE_NORMAL, so call volume still works. Test both.

## S24. Home's record tiles go stale: yesterday's trip still says "Today", Last trip stays in km after a voice change to miles, and clocks can lag after a sleep

Value 4, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/test/java/dev/kuntal/cockpit/daily/DailyHomeTilesTest.kt

**Seen:** HomeRoute's LaunchedEffect is keyed on (tiles, stored) only, while TripFmt.title bakes in "Today" and the text is formatted in the unit of that moment. nowMs is remembered per screen. The status bar's delay() is re-aimed only on a time or time-zone change; Standby, LiteGreeting and arrival() have no receiver at all. That delay() lags after deep sleep is known Android behaviour, not run here.

**Do:** One shared rememberNow() by the minute (TIME_TICK, TIME_CHANGED, TIMEZONE_CHANGED, SCREEN_ON, ON_START; frozen in snapshots). Add today, speed unit, clock format, splitLeft and splitRight to the effect's keys, key nowMs on (screen, today), and make today a key in TripsScreen. Tests: past midnight, and MPH without leaving Home.

## S25. First start throws three permission questions with no reason, leaves out location, and Meg may talk over them

Value 4, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt, app/src/main/java/dev/kuntal/cockpit/data/ReadyToDrive.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt

**Seen:** MainActivity.startMeg runs before the first screen is set and asks for microphone, contacts and calls together. Location is not asked, though maps, trips and Cockpit Lite's speed need it. Car alerts may start about 8 seconds after launch, and the only test is that Meg is idle and no call is on.

**Do:** On a first start, open Ready to drive before any system question, also when the splash does not play. Each row says in one line why it is needed and asks for that one permission when touched, microphone first, then location. Start MegService from the ActivityResult callback once the microphone is allowed, because today only the old request code does that. Cockpit says nothing by itself until that page is closed or skipped. Later starts stay as they are.

## S26. One theme for the day and another after sunset

Value 4, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Settings.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/ScreenRunWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt

**Seen:** Settings holds a single theme. After dark CockpitApp.kt and ScreenRunWindow.kt only ask that same theme for its night colours.

**Do:** Add an optional second choice, "After sunset", with "Same theme" as the default. Write one function that gives the look for a moment, and use it in CockpitApp and in ScreenRunWindow, so Meg's window over other apps matches. Never switch while Meg is talking or a turn is close. Add English and Hinglish phrases ("use Natsu at night", "raat ko Konkan lagao") with grammar tests and an ActForms line. Build it with the daily theme below.

## S27. Lite is always signed with this machine's debug key, and the release script does not run here

Value 4, size S, risk (Product and future). Files: app/build.gradle.kts, tools/env.sh, tools/release.sh, docs/adr/0006-sideload-with-debug-key.md

**Seen:** app/build.gradle.kts always signs the lite build with the debug key, as it does the demo. That key belongs to one machine: an APK from another cannot update the installed app, and uninstalling loses trips and Meg's notes. tools/env.sh sets Homebrew paths unconditionally, so tools/release.sh fails on Linux. ADR-0006 accepts the debug key for release builds; Lite, a second app in daily use, is not covered by it.

**Do:** Let lite and demo use the release key when one is configured, as release does, and print a clear warning when they fall back to the debug key. In env.sh set the Homebrew paths only if they exist. Making the key and backing it up stays with the owner, outside the repo. Switching keys needs one uninstall, so write down first how to save trips and settings. Not checked: who signed the APKs already sent out.

## S28. Meg's cards, the alerts and the picked trip ignore the world's shape

Value 3, size M, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/voice/MegLayer.kt, app/src/main/java/dev/kuntal/cockpit/ui/voice/MegPanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** MegLayer, MegPanel, OverlayHost and the selected row in TripsScreen draw plain rounded rectangles, while cards and buttons beside them use the skin's shapes.

**Do:** Small items use .key(). The 690x400 coolant card must use the skin's card shape filled with p.warn, as PictureFrame does, because a button shape stretched to that size becomes a blob in Highway. The caption band stays solid, with the border strip on top. Nothing grows, so nothing new is covered.

## S29. Sliders and the Boost and Cruise faces are plain rectangles in every world

Value 3, size M, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt

**Seen:** SegSlider (Extras.kt about 204-231) draws fixed rectangles and never asks the skin for its bar shape. It is used on Media, Sound, Quick panel and the Drive variants. DriveVariantsScreen draws its own plain arc and bars.

**Do:** SegSlider draws its track with the skin's bar shape on one remembered path; knob and touch area stay the same. Use the world's needle on the Boost arc. Add pictures of the Boost and Cruise faces for the art worlds to the render set.

## S30. Changing the theme is a hard cut, and the pictures arrive late

Value 3, size M, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt

**Seen:** SkinArtCache.entered() clears every drawing, and rememberDrawing returns nothing until the new one is decoded, so a pick shows the new colours first and the art afterwards.

**Do:** A 320 ms veil on a pick by the driver only, under the overlays and Meg, and never blocking touch. None for the day/night change, Reduced motion or first start. entered() keeps drawings that the day and night versions share (Konkan, Natsu).

## S31. Empty screens in the drawn worlds show only a small icon

Value 3, size M, idea (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Phone@Monsoon shows a 70 px phone icon above "This screen isn't part of this version of Cockpit" in a mostly empty page. The empty Trips screen does the same (picture and code).

**Do:** Put a drawing from the look's own set above the title, never behind words. Phone uses the phone badge, not Meg's creature, so it does not look as if she is listening. Looks without art stay unchanged.

## S32. The Home links and three other controls are only 40-48 px to touch

Value 3, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeParts.kt, app/src/test/java/dev/kuntal/cockpit/ui/components/ComponentBreakerTest.kt

**Seen:** HomeParts/HomeScreen links and three further controls are below the project's own 56 px floor.

**Do:** Grow the touch boxes to at least 56 without moving the drawing; the Home links grow upwards over the bottom 14 px of the tiles. Add them to the touch-size test.

## S33. Exit from Parking drops me on the Car page, not where I came from

Value 3, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/CockpitShell.kt

**Seen:** Confirmed. CockpitApp.kt:543 always sets onExit to Dest.Car. Parking is one of Home's five default shortcuts and Meg can open it from anywhere. It has no dock (CockpitApp.kt:674; Parking@Dial+day.png shows only Exit).

**Do:** Remember the screen Parking was opened from: a saved parkedFrom in ShellState (default Home), set wherever the screen becomes Parking unless it already is. Exit goes there, or to Home if it holds Boot, Standby or Parking. The lock while in reverse, BACK and HOME stay as they are. Tests: Home, Parking, Exit is Home; Car, Parking, Exit is Car; 'Open parking' said on the map, then Exit, is the map with its route.

## S34. Brightness is forgotten at every start and never follows day and night

Value 3, size M, idea (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/QuickControls.kt, app/src/main/java/dev/kuntal/cockpit/data/Settings.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/CockpitActs.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/QuickPanel.kt

**Seen:** Confirmed. The Brightness class in QuickControls.kt sets only the window's brightness and holds the level in memory; nothing stores it or changes it with the look. auto() clears the override but leaves the old figure, so the slider is then wrong.

**Do:** Store two optional levels in Settings, brightDay and brightNight (null means Android's own). Setting it saves into the slot for the colours on screen now; when they switch, fade to the other slot over about 2 s, and use the right one at start. auto() clears the current slot and reads the system level again. Name the slot in words under the slider: 'Brightness, night' or 'Brightness, day'. Nothing changes until the driver has moved the slider once. Build it after 'Screen off', which uses the same class. Tests: set 15 at night and 80 by day, flip the look and get each back; the same after a new process; auto() shows the system level.

## S35. Drive's biggest engine readings do not say whether they are fine

Value 3, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/DriveVariants.kt

**Seen:** Confirmed. DriveScreen.kt colours the coolant only at the hot limit and boost has no word at all, so 47 °C looks like a warm engine and -0.60 bar looks like a fault. The words already exist for the Cruise face (CruiseText.coolant in DriveVariants.kt).

**Do:** Put one dim word in the label rows. Coolant, right-aligned to the tile edge at 18 sp: 'Warming' under 70 °C, 'Normal', 'Hot', and 'Too hot' in the warning colour, with CruiseText's limits. Use the short 'Warming', not 'Warming up': there are only about 80 px beside 'Coolant' with its badge. Boost has about 210 px between 'Boost' and 'Peak': 'turbo resting' below 0 and 'turbo pushing' above +0.05 bar, with a small gap so it does not flicker. No reading, no word. Use derivedStateOf on the word. Render every theme and check nothing touches.

## S36. Car screen: the answer is smaller than its label

Value 3, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/CarScreen.kt

**Seen:** Confirmed in Car@Dial+day.png and CarScreen.kt: the label is 21 sp SemiBold, the value ('Released', 'Buckled') 18 sp, and 'A/C on' is 18 sp too. Value 3 because this data shows only with Demo data until a Canbox is connected.

**Do:** In StatusList draw the value at 24/28 SemiBold in the same 126 px right-aligned box, and the label in Medium p.dim so the value leads. By the finder's own measurement at 24 the widest values fit ('Unbuckled' 106 px); confirm it in a render. Raise 'A/C on/off' to 22/26 in its 100 px box. Keep amber for warnings.

## S37. From Drive, Car or Trips there is no touch control for the song; the quick panel has volume but no Next

Value 3, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/QuickPanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaParts.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** Confirmed. DriveScreen takes only vehicle state, and QuickPanel has no media source, so skipping a song means leaving the gauges for Media and coming back.

**Do:** Add a media parameter to QuickPanel and draw a second card under the first (y 400 to 512, or 480 to 592 with a banner): an 88 px cover, the title with artist and app under it, and Prev, Play/Pause and Next keys. The driver opens this panel, so nothing appears unasked. With no session but key control available, show the plain keys; with access missing or nothing to control, leave the card out. Read the state through derivedStateOf so a position tick recomposes nothing. A tap on the title opens Media and closes the panel. Test on Drive: Next reaches the player and the screen is still Drive.

## S38. Lite has nothing to see or tap for the parked car; it is voice only

Value 3, size M, idea (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/HomeLayout.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SketchMap.kt, app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt

**Seen:** Confirmed. The kept spot is read only by Meg. HomeLink has no entry for it and MapScene has no field for it. Home@Dial+lite.png shows no parked car.

**Do:** 1) Add HomeLink.MyCar ('My car') to Lite's choices: '330 m' with a fresh fix, 'My car' without one, dim with 'Not noted' when there is no spot. A tap runs the existing walk-to-car command, so there is still one place where the spot leaves the phone. Put it in Lite's defaults only for layouts the driver never edited. 2) Add an optional parked position to MapScene and draw a 'P' pin on both map surfaces, hidden while the car moves. Read the file off the main thread when the screen resumes. No new data is stored. Do it after the two parked-spot bugs, so the pin is right.

## S39. Who gets what is written in the docs, not in the app

Value 3, size M, ux (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt

**Seen:** The picture Settings-Meg@Dial+day shows "Small talk and questions; needs internet" for Chat and "Speaking as Priya (online)" for Voice, and no service is named. SECURITY.md lists the chat, her voice, her hearing, the map, routes, search and weather, each with what is sent. SpeechInput sets no offline preference, so with Hearing on Phone the phone's recogniser may use the network too. No local phrase answers "who is listening".

**Do:** Add SettingsPage.Sent ("What is sent", inside Meg) as a third button beside Notes and Screen control; the row has room for three. Six plain rows, each worded from the current setting: Hearing, Voice, Chat, Screen control, Maps, Weather. A part that is off reads "Nothing: off". Name the chat as "OpenRouter, which runs her model (Tencent's Hy4 Flash)", not as sent to Tencent: OpenRouter chooses who runs a model, and the code does not fix that. One pure function of Settings makes the lines, and a test checks that Chat off and Voice on Phone give "Nothing". Use the same function for a local answer to "what do you send", "who is listening" and "kaun sun raha hai".

## S40. In a mount with the charging port on the other side, Cockpit is upside down

Value 3, size S, bug (Maps and trips). Files: app/src/main/AndroidManifest.xml, app/build.gradle.kts

**Seen:** Confirmed. The manifest has screenOrientation="landscape", one fixed side, for every build, and nothing sets requestedOrientation. The demo and Lite builds run on phones. Driver: the only way out is to remount the phone.

**Do:** A manifest placeholder cockpitOrientation beside homeCategory: sensorLandscape for demo and phone Lite, landscape for debug, release and -PliteHome. configChanges already covers orientation, so no state is lost. A unit test sees only the debug manifest: check the demo and Lite merged manifests in the build check.

## S41. Home's Service tile says 'OK, All up to date' with five of six never recorded, and '2 due' when one is due

Value 3, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/HomeLayout.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/test/java/dev/kuntal/cockpit/data/HomeLayoutTest.kt, app/src/test/java/dev/kuntal/cockpit/ui/screens/HomeTileFitTest.kt

**Seen:** Checked. HomeTiles.service returns OK when nothing is due or soon, even with Unknown items, and shows urgent.size (due plus soon) with the unit 'due'. ServiceTile on Diagnostics already handles both cases ('n not set', separate due and soon). HomeLayoutTest.serviceTileSaysWhatIsDue locks both faults in.

**Do:** One pure ServiceDue.headline(lines) used by both tiles: any Due gives the due count and 'due'; else any Soon gives the count and 'soon'; else all Unknown 'Not set'; else some Unknown gives 'n' 'not set' with 'Tap to add the dates'; else OK. Amber only for Due. Correct the two assertions in HomeLayoutTest, add a case that both tiles agree, and check the longest text in HomeTileFitTest and on Lite's small card.

## S42. Mileage is km/L in the fuel log, on Home and from Meg, but L/100 km on Cruise and Trips

Value 3, size S, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Format.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt

**Seen:** Checked. TripsScreen.kt:355 and DriveVariantsScreen.kt:341 print L/100 km; FuelPanel, HomeTiles.mileage and fuelReport say km/L. Limit: TripRecorder always saves fuelL = null, so on Trips the figure appears only on demo trips and is a dash on the owner's own. Cruise's Average is live with a real adapter, so that is where he meets it.

**Do:** Add Fmt.economy(lPer100: Double?) = 100 / v to one decimal, a dash for null, zero or non-finite, and use it with 'km/L' for Cruise's Average and the Trips cell. Keep L/100 km inside the calculations and the CSV. 'km/L' is shorter, so nothing moves. Re-record the two snapshots.

## S43. A launcher that crashes at start has no way out: add a plain start

Value 3, size M, risk (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/OwnPictures.kt, app/src/test/java/dev/kuntal/cockpit/CrashRecordTest.kt

**Seen:** CrashRecord writes the trace and passes the crash on; the next start only shows "Cockpit restarted after an error". Nothing counts repeats, and every start reloads the same look, own pictures and unfinished route. Native crashes (MapLibre, Vosk) leave no record at all. Nobody found a setting that causes this today; it is insurance, most useful while new looks land every night.

**Do:** One pure class StartGuard on a small file, called in MainActivity.onCreate before setContent. Append a start marker with BOOT_COUNT; clear it after 60 s on screen and in onStop. Two markers left from the same boot mean a plain start; this also catches native crashes. For that run only, and with no stored setting changed: Dial look, no own pictures, no automatic route resume, wake word not armed. One notice: "Started plain after repeated errors. Your settings are kept." Skip it in snapshot mode. Tests: two quick failures give a plain start; a new boot count does not; 60 s clears it; the stored theme is unchanged.

## S44. Leave Cockpit within 5 s of a start and "Hey Meg" is deaf until you come back

Value 3, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegService.kt

**Seen:** The first MegService start is posted 5 s late in startMeg and onStart. Both check only !isFinishing, and onStop does not bring them forward. Android 11+ gives a microphone service started from the background no microphone, and at targetSdk 30 it does not refuse the start, so MegService's catch never sees it. The window is narrow after a full splash and wider when the app comes back without one. Read in the code, not run.

**Do:** One Runnable field in place of the two posts. In onPause, if it has not run and RECORD_AUDIO is granted, remove it and call MegService.start(this) at once, while the activity is still visible. In the Runnable, do nothing unless the lifecycle is at least STARTED; the next onStart starts it. Clear it in onDestroy. Robolectric test: create, resume, 1 s, pause gives one start; 5 s after stop there is no second one.

## S45. A crash on the owner's phone is recorded where nobody can read it, in names nobody can decode

Value 3, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/CopyRows.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, tools/phone-apks.sh

**Seen:** CrashRecord writes files/last-crash.txt "for adb pull", but demo and lite are initWith(release) and not debuggable, so adb cannot read their folder. No screen shows the file. The trace is shortened by R8, and each build overwrites mapping.txt; none is kept beside the numbered APKs.

**Do:** In Settings > About, only when a crash file exists, a "Last error, <day and time>" row with Save through the system file picker, as CopyRows does. Nothing is sent by itself. Put the build number on top. On Android 11+ also add ActivityManager.getHistoricalProcessExitReasons, which names native crashes that the Java handler never sees and needs no permission. In the phone APK script, gzip mapping.txt next to each numbered APK and note the retrace command in INSTALL.md. The About page is nearly full, so give the row the place of the shortened credit text. Tests: no file means no row; the saved text starts with the build line.

## S46. The launcher icon is an old-style square, and Cockpit, Demo and Lite share the same one

Value 3, size S, ux (Engineering). Files: app/src/main/AndroidManifest.xml, app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml, app/src/lite/res, app/src/demo/res

**Seen:** android:icon is drawable/ic_launcher.xml, a vector with a full opaque navy square. There is no mipmap folder and no adaptive icon at minSdk 28. src/lite does not exist and src/demo holds only a manifest. aapt2 shows the same res/r2.xml for demo and lite.

**Do:** Add res/mipmap-anydpi-v26/ic_launcher.xml: background, foreground drawn inside the middle 66 of 108 dp, and a monochrome layer. Point the manifest at @mipmap/ic_launcher. Give Lite its own foreground (a GPS arrow) in src/lite/res and Demo another background in src/demo/res. Original art, no Ford mark, and colours that match the default Dial look rather than the old navy. Check with aapt2 that the builds resolve to different icons.

## S47. Settings > Meg with the microphone refused: "Try again" does nothing

Value 3, size S, ux (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegHooks.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/WakeCheck.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** WakeWord.start returns at the permission check with status no-mic-permission each time, so the button only repeats the refusal and never opens the permission.

**Do:** For no-mic-permission show "Microphone not allowed" and a button "Allow" that asks on screen, or opens the app's details page when Android will not ask again, through a MegHooks.allowMic hook. Test.

## S48. After a tap on Night, Meg's panel over Maps still uses the day colours

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/NightColours.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/ScreenRunWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/MegPanelWindow.kt, app/src/main/java/dev/kuntal/cockpit/data/NightPlace.kt

**Seen:** NightColours.flipped is private to the composition. ScreenRunWindow.paletteOf decides from the settings and the sun only, so the driver's own tap is ignored in the windows over other apps.

**Do:** Publish the shown value as a StateFlow written in refresh() and null when the composition goes, and let paletteOf use it first. Test the pure choice.

## S49. After choosing "Approximate" location, "Tap for precise" can become a dead tap

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt

**Seen:** The permission callback reacts only when nothing at all was granted (`granted.values.none { it }`), so an approximate grant counts as success. allowLocation never calls markAsked, so the app cannot tell that Android will no longer ask.

**Do:** Judge by ACCESS_FINE_LOCATION, call markAsked, and when Android will not ask again open the app's details page with a notice. Put the rule in a pure function with a JVM test.

## S50. A new speed limit chosen mid-drive stays silent after the old one was said

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveReminders.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveRemindersTest.kt

**Seen:** DriveReminders keeps overSince, saidAt and wentUnder without remembering which limit they belong to, so a lower limit counts as already said until the car has gone under it.

**Do:** Remember the limit last used; when it changes reset the three values. Two tests: lowered while over, raised while over.

## S51. Home's call shortcut keeps only the first word of the name

Value 3, size S, ux (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeLayout.kt

**Seen:** HomeScreen.kt CallShortcut shows "Call ${it.substringBefore(' ')}" on one line, also in today's uncommitted version. "Dr Sharma" becomes "Call Dr", and two people called Amit look the same, while a tap calls without asking.

**Do:** A pure callName(name, others) in HomeLayout: skip titles and emoji, use the first word only when no other shortcut shares it, else more of the name, on up to two lines. Check the narrower shortcuts of the new scene layouts too. Tests.

## S52. Floating windows from Maps and YouTube are explained only in INSTALL.md

Value 3, size S, ux (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ReadyPage.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt, app/src/main/java/dev/kuntal/cockpit/data/ReadyToDrive.kt, docs/INSTALL.md

**Seen:** Picture-in-picture from another app can sit over Cockpit, and only the driver can switch it off in Android. Nothing in the app says so. The Ready to drive page has seven rows and room for an eighth.

**Do:** An eighth row "Floating Maps and YouTube" with "Open" to Android's picture-in-picture page and a fallback to app settings. Cockpit cannot read that setting, so no tick, and it is not counted in open, summary or homeLine. A row pitch of 74 fits (766 of 776). Try the intent on the S24 first.

## S53. A bank app installed today is not blocked from screen control until Cockpit's screen is created again

Value 3, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ScreenControl.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegScreen.kt

**Seen:** ScreenAccess.seed, which also ticks money apps installed later (SeenApps.tick), is called only from MainActivity.onCreate. The activity is singleTask and handles its own configuration changes, so it can live for days. Until then ScreenReader.readable() checks only the stored list. The 12 default packages are covered either way.

**Do:** Run the same tick in MegScreen on its background runner, before the first look of "read the screen" and of each run, passed in through ScreenParts as refreshBlocked. Also call it from MainActivity.onStart on the "screen-seed" thread, so the settings page shows the new app. Make seed @Synchronized. An app the driver unticked stays unticked, because SeenApps remembers it. Test: seed once, add an app labelled "Canara ai1", ask for the screen without recreating the activity, and expect BLOCKED.

## S54. Home never says that "Hey Meg" is still downloading

Value 3, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SetupLine.kt, app/src/main/java/dev/kuntal/cockpit/data/ReadyToDrive.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt

**Seen:** SetupLine.kt asks ReadyAccess.states with no wake status, so the wake model always counts as missing there, while Ready to drive passes the real status ("downloading", "loading", "listening"). Once microphone and location are allowed, homeLine is null, so nobody is told why "Hey Meg" does not answer yet.

**Do:** Pass the live wake status to SetupLine. While it is downloading or loading, show one quiet line, "'Hey Meg' is still downloading. Touch her mark to talk." It is not counted as something to set up and goes away by itself. If the download failed, say so and open Ready to drive on touch.

## S55. Ready to drive says all is set while Cockpit is not the Home app and the drive is simulated

Value 3, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/ReadyToDrive.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/TaskLauncher.kt

**Seen:** ReadyToDrive.kt has seven items; none is the Home app or the car's data. ROLE_HOME appears only as a check in TaskLauncher.kt, and nothing opens the Home app setting. The closing line still reads "Everything Cockpit needs is allowed".

**Do:** Add "Home app" only in builds that offer themselves as Home: RoleManager.createRequestRoleIntent on Android 10 and up, else ACTION_HOME_SETTINGS, else a line saying where it is. Add "Car" only where carData is on; it says "Simulated drive" and opens Connections. Both are choices, not faults: a phone user can leave them without a warning on Home. Keep today's 80 px rows and let the list scroll. The Internet row should also say when this build has no key for Meg's online answers.

## S56. Trips says "Home to Work", but Home's tile and standby do not

Value 3, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/HomeContent.kt, app/src/main/java/dev/kuntal/cockpit/data/TripPlaces.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** The last-trip tile on Home never reads the trip's saved places, and the standby strip shows only a distance, though the names are stored with the trip.

**Do:** Use the same naming function as Trips in both places. Home's tile title holds about 15 characters, so show the destination ("To Work") as the title and time and distance below. Fall back to today's text when a place has no name. Cockpit keeps to names already saved and looks nothing up.

## S57. Help texts send you to a "mic button" that is not on the screen

Value 3, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/ReadyToDrive.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/WakeCheck.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/PrefPlan.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt

**Seen:** ReadyToDrive.kt, MegSettings.kt, WakeCheck.kt and PrefPlan.kt tell the driver to touch the mic button. The key in the bar is Meg's mark, a fox, a crab or another creature in the hand-made worlds, and it has no spoken label.

**Do:** Say "touch Meg, top right" in all of them, from one shared text, and check that it holds for a mirrored layout if one is offered. Give the key the label "Talk to Meg". Leave the real microphone key in the map search alone.

## S58. After a crash nobody can tell what happened or in which build

Value 3, size M, risk (Product and future). Files: app/build.gradle.kts, tools/release.sh, app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt

**Seen:** A crash is written to the app's private folder; no screen shows it and the text holds no version. Every build is versionCode 1, versionName 0.1.0. tools/release.sh does not keep mapping.txt, so a crash in the minified release cannot be read afterwards.

**Do:** Set the version code from the commit's time in minutes, not the number of commits, which is smaller in a shallow copy and would make Android refuse the update. Put the short commit id in the version name. Write version, build type and Android version into the crash record. In About show "Last crash" with a Save button that uses the system's file picker; nothing is ever sent. Let release.sh keep mapping.txt beside each APK, and correct the text that says to fetch the file with adb pull.
