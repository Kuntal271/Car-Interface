# Team home: what a driver does with the shell every day

The everyday journeys through Home and the shell, as the owner uses them on the S24 demo build in landscape (and on the head unit).
Each has at least one end-to-end test through the real MainActivity (MonkeyHarness), from a realistic starting state. The test
class and method are named next to each; "What the driver sees" is checked against what really happened (a notice that says done
when nothing changed is a bug, so is a tap that falls through to what is underneath).

Starting states used across the tests: first launch (boot splash, permission dialogs answered no and yes), warm start, back from
another app (YouTube Music, Google Maps: stop and restart), after standby, demo data on, night look on, each theme (Ford, Midnight,
Daylight), and a font-size or configuration change in the middle of a screen.

| # | Journey | What the driver must see | Tests |
| --- | --- | --- | --- |
| 1 | Cold start: boot splash, then Home | The splash ends (a touch skips it) on Home with live readings and the dock; no notice lost under the splash | `DailyShellTest.coldStartLandsOnHome*` |
| 2 | Dock to every screen and back | Each dock button opens its screen and lights its slot; Home again from the dock | `DailyShellTest.dockToEveryScreenAndBack` |
| 3 | BACK at each depth | Closes what is open over the screen first (Meg, quick panel, chooser, card), then goes Home; on Home it does nothing | `DailyShellTest.backAtEachDepth` |
| 4 | HOME key at each depth | Closes everything and goes Home in one press; from Standby wakes and stays awake | `DailyShellTest.homeKeyAtEachDepth` |
| 5 | Quick panel: open from the status bar, brightness and volume | The sliders move and the values change; the status bar volume follows | `DailyQuickPanelTest.brightnessAndVolume*` |
| 6 | Quick panel: Night | The colours change through the night palette, no scrim; Settings agrees; a second tap undoes it | `DailyQuickPanelTest.night*` |
| 7 | Quick panel: Standby (Screen off) and wake | Standby shows; a tap wakes to the screen it left | `DailyShellTest.quickPanelStandbyAndWake` |
| 8 | Quick panel: Edit Home | Settings > Home opens, also from Settings itself | `DailyQuickPanelTest.editHome*` |
| 9 | Notices | In their band, readable, a tap closes it and goes no further; two in a row both show in turn | `DailyNoticeTest.*` |
| 10 | Standby by idle and wake | After the idle minutes the clock shows; a tap wakes to the same screen | `DailyShellTest.idleStandbyAndWake` |
| 11 | Switching themes | Ford, Midnight, Daylight: Home redraws in the theme, the dock and status bar too; survives a restart | `DailyShellTest.switchThemes` |
| 12 | Edit Home: swap a tile, change a shortcut and a reading | Home shows the new choice at once, in the right slot, with no duplicate | `DailyEditHomeTest.*` |
| 13 | Home media card | Play / pause / next act on the player (the session media source); with nothing playing, Open Media opens Media | `DailyHomeTest.mediaCard*` |
| 14 | Home's Meg button | Meg opens listening; BACK closes her; the screen under her is unchanged | `DailyHomeTest.megButton` |
| 15 | Home tiles and shortcuts | Each default tile and shortcut opens what it says (Maps, Radio, Climate, Trips, Parking, Diagnostics, Sound, Dash cam) | `DailyHomeTest.tilesAndShortcuts` |
| 16 | Apps: open an app, recents, split two apps | The app opens (or a true notice), it joins recents, the pair opens side by side or says why not | `DailyAppsTest.*` |
| 17 | Back from another app (YouTube Music, Google Maps) | The screen the driver left, the same state, no replayed notice or call | `DailyShellTest.backFromAnotherApp` |
| 18 | Font size or configuration change mid-screen | The same screen and open panel after the change, nothing clipped | `DailyShellTest.fontScaleMidScreen` |
| 19 | First launch with permission dialogs | Location and microphone answered no, then yes: no crash, an honest state, the feature works after yes | `DailyShellTest.firstLaunchPermissions*` |
| 20 | Meg works another app (screen control, ADR-0016) | Over YouTube Music: her pill with the app, "Step n of 25" and what she is doing, a ring on what she is about to tap, her question with "Say yes or no", a Stop that stops her ("Stopping…" until she has), gone when she is done; taps on the app go to the app; nothing floats without "Display over other apps" | `DailyScreenRunTest.*` |
| 21 | YouTube Music in front: "Hey Meg, umm agla gaana" | Her panel floats over the music app: "Listening", then her reply word for word (with nothing playing: that nothing is playing), then it goes when she is done; the music app keeps every touch but the panel's close button | `DailyMegPanelTest.youTubeMusicInFrontHeyMegAglaGaana` |
| 22 | A choice over another app ("Which Rahul?") answered by tapping the panel | Her question and a card per Rahul; tapping the second card answers "the second" | `MegPanelWindowTest.aChoiceAnsweredByTappingItsCard` |
| 23 | Her panel during a screen-control run | Only while she listens or asks (the run strip says the rest); never in her screenshots | `MegPanelWindowTest.duringARunOnlyWhileSheListensOrAsks`, `invisibleWhileHerScreenshotIsTaken` |
| 24 | Finish a drive, look at Home | The Last trip tile shows the drive that just ended at once, without leaving Home | `DailyHomeTilesTest.finishADriveLookAtHomeTheLastTripIsThereAtOnce` |
| 25 | Log fuel by voice while Home is showing ("umm 30 litre petrol dalwaya 3200 ka") | She logs it and the Mileage tile counts the fill-up while Home is on | `DailyHomeTilesTest.logFuelByVoiceWhileHomeShowsAndTheMileageMoves` |
| 26 | Leave Home and come back | The record tiles show their last values on the first frame: no "Loading" flash | `DailyHomeTilesTest.leavingHomeAndComingBackNeverFlashesLoading` |
| 27 | Start the car after the app was killed mid-drive | The restored trip shows whole on Home (distance, time) | `DailyHomeTilesTest.aColdStartAfterAKillShowsTheRestoredTripWhole` |
| 28 | Phone in pop-up mode, open Wi-Fi from the quick panel (or a shortcut, or let Meg start a route) | The page or app comes up full screen; nothing floats over Cockpit | `DailyNoBlockerTest.theWiFiTileOpensAndroidsPageFullScreenNotAsAPopUpOverCockpit`, `aRouteMegHandsToMapsOpensFullScreenToo` |
| 29 | Cockpit offers "Display over other apps"; the driver ignores it and taps Home | Home answers the tap; the small card goes by itself and may come back after the next blocked start | `DailyNoBlockerTest.theDisplayOverOtherAppsOfferLeavesTheScreenLiveAndGoesByItself`, `DailyFrontAccessTest.aTapBesideTheCardReachesTheScreenUnderIt` |
| 30 | "Hey Meg" and, while she listens, tap the status bar | The quick panel opens and she keeps listening; a tap on her caption closes her | `DailyNoBlockerTest.megListeningLeavesTheScreenAboveHerCaptionLive` |
| 31 | A pop-up window over Cockpit, then "Hey Meg" | Her panel shows over the pop-up and Cockpit's caption under it goes: one of her | `DailyNoBlockerTest.withAPopUpOverCockpitHerPanelShowsOverItAndNeverTwoOfHer` |
| 32 | First morning: a song plays, notification access not given yet | Home's card says "Allow music access" and its button opens Android's page, not "Nothing playing" | `DriveWeekHomeTest.withoutAccessHomeDoesNotSayNothingIsPlaying` |
| 33 | On the way to Toit, a look at Home | The Maps tile names Toit and the minutes left (or Google Maps' next turn) instead of "Where to?" | `DriveWeekHomeTest.homeKnowsThatARouteIsRunning`, `HomeRouteTileTest` |
| 34 | First fuel stop, 30 L logged, Lite | "1 fill-up logged, Next gives km/L", not "No fill-ups yet" | `DriveWeekHomeTest.theFirstFillUpIsNotNoFillUps` |
| 35 | Lite's Home in the evening | "Good evening" in the header; the shortcuts do not repeat the dock | `DriveWeekHomeTest.liteHomeGreetsInsteadOfRepeatingTheCards`, `LiteSettingsTest` |
| 36 | A song with its cover, then the next one without | The real cover on Home, then the placeholder (never the last song's) | `HomeCoverTest` |
| 37 | Cockpit on the S24 (wider than 16:10) | The side bars carry the background on: no seam at the canvas edge | `LetterboxTest` |
| 38 | The adapter drops at 60 km/h | Home: "No data · Reconnecting to the OBD adapter…", not "Tap to connect" | `DriveWeekAdapterTest.whenTheAdapterDropsHomeSaysItIsReconnecting` |
| 39 | "Go home" on Home, Home saved on the map | The route to Home starts at once on Cockpit's map | `DailyGoHomeTest.goHomeDrivesToTheSavedHomeAtOnce` |
| 40 | "Go to work" with no Work saved yet | Cockpit's map opens on the place search ("Set work"); nothing is driven to | `DailyGoHomeTest.goToWorkWithNoWorkSavedOpensThePlaceSearch` |
| 41 | "Call Aarav" on Home | Rings at once (no question) and says "Calling Aarav Mehta"; without the call permission the dialer opens and it says to tap Call | `DailyHomeShortcutsTest` |
| 42 | A shortcut's contact was deleted | "Missing", and its tap opens Settings > Home | `DailyHomeShortcutsTest.aContactDeletedSinceShowsMissingAndItsTapPicksAnother` |
