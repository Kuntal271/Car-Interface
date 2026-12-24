# Night review, 24 December 2026: later

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## L1. Reduced motion leaves some animations running for ever

Value 2, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMark.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** MotionMode.Reduced is read in Extras, Primitives, Smoothed, ScreenRunLayer, the start-up screen and the veil, but not by Meg's mark, the spinner, the door warning icon or the standby colon.

**Do:** Under Reduced: Meg shows a still pose per state, the spinner becomes a still mark with its text, and the door icon and colon stay on.

## L2. The corner ornament and emblem touch tabs, titles and the card edge

Value 2, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Primitives.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt

**Seen:** Seen in the Konkan pictures: the 64 px corner drawing runs into the tabs and titles, and the Home emblem touches its card.

**Do:** Add Corners.BottomRight and use it for Konkan, since TopRight would meet the Score pill. Emblem 50 px at y 76.

## L3. The "Louder with speed" line on Sound is cut off

Value 2, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SoundScreen.kt

**Seen:** Sound@Dial picture: the explanation ends in dots because it is held to one line.

**Do:** Shorter notes and up to two lines, with a width test for each note.

## L4. Settings switches stop 14 px short of the right edge

Value 2, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Controls.kt

**Seen:** In the Settings Display picture the switches end at screen x 1799, while the other controls end at 1818.

**Do:** Align the drawn switch to the right of its touch box in Controls; the touch box stays.

## L5. Several texts are under the 18 px floor

Value 2, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ScreenControlPage.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/AppsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitSpeed.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt

**Seen:** Found in code: 17 px at MegSettings 189, ScreenControlPage 229, ThemesPage 75, SettingsScreen 431, AppsScreen 244, SplitMapParts 447 and Extras 81; 16 px at AppsScreen 228 and SplitMapParts 420; 15 px at SplitSpeed 55. The 12 px line at SplitScreen 407 is the map licence credit.

**Do:** Raise the ones the driver reads to 18, checking width and line count each time. Leave the licence credit as a named exception. Add a source test for sizes under 18.

## L6. The outside temperature wears a sun, also at night

Value 2, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt

**Seen:** Shell.kt about line 164 draws the sun icon beside the outside temperature at all hours; seen at 19:53 in Phone@Monsoon.

**Do:** Use the thermometer icon, without the fire badge that the coolant reading carries.

## L7. Airflow Face and Feet use the wrong icons

Value 2, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/CarScreen.kt

**Seen:** CarScreen.kt about line 192 does not use Ic.Face and Ic.Feet, although both exist and are drawn in all thirteen icon sets.

**Do:** Use Ic.Face and Ic.Feet there.

## L8. The Dial standby could mark the hour with an orange needle

Value 2, size S, idea (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** Dial's standby backdrop already draws gauge ticks behind the clock, but no needle, so it is the plainest standby of all while Dial is the default look.

**Do:** Add one orange needle to the existing ticks showing the minutes of the hour, redrawn once a minute with the clock and no per-frame work.

## L9. Tonight's real moon in the standby pictures

Value 2, size M, idea (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Standby.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt

**Seen:** Most standby drawings have a clear full moon, while Natsu and Timberline have a crescent and Ukiyo none. The proposed date maths gives full on 24 Dec 2026 and new on 7 Jan 2027, checked by hand.

**Do:** Shade the moon by tonight's phase from the date alone, with no network. Only in looks where the disc stands clear, by a per-look position; leave Four Colour, Starlite and Arcana, where something overlaps the disc, and the crescent drawings as they are.

## L10. The Night tile is ignored by Meg's panel over other apps, so a light theme can come up white over the map

Value 2, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/NightColours.kt, app/src/main/java/dev/kuntal/cockpit/data/NightPlace.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/ScreenRunWindow.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/MegPanelWindow.kt

**Seen:** Confirmed in code. MegPanelWindow.kt:204 and the run overlay take their colours from ScreenRunWindow.paletteOf, which works them out again from the settings and the sun, with no headlight value and no knowledge of the Night tile's flip.

**Do:** Let NightColours publish what it shows, with its key, to a small shared object beside NightPlace. paletteOf uses that value while the key still matches what the sun says now, and works it out as today otherwise, so a flip still ends at sunset. Share the last known headlight state the same way. Test: flip to night by day and expect the night palette; after the automatic value changes, expect the automatic colours again.

## L11. Owner question: may a passenger type a destination while the car moves?

Value 2, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** Confirmed. Above about 10 km/h the place search is read-only and says 'Pull over to type'; Media's search has no such lock. docs/PLAN.md records a speed-based typing lock as parked for the owner, 'default: not built', yet the map search has one.

**Do:** This is a safety lock, so do not build around it before the owner answers yes or no: 'May a passenger unlock typing in the map search while driving?' If yes: a 64 dp button 'I'm the passenger' in the locked field unlocks typing for this opening of the panel only; closing it or picking a place locks it again, the default stays locked, and 'Set destination with Meg' stays the first choice. Nothing is stored. Ask in the same question whether Media's search should follow the same rule.

## L12. Standby: a 340 sp clock with a 19 sp grey date above it

Value 2, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** Confirmed in Standby@Dial+day.png and StandbyScreen.kt: the date and the four fact labels are 19 sp in dim grey beside a 340 sp clock.

**Do:** Date at 34/38 Medium, y 240 when centred and y 200 beside a picture, in the clock's own night-aware colour. Fact labels at 24/28, y 612; the values start near y 653, so nothing collides. Check the looks with a standby picture, where the clock is smaller. Do it together with 'Screen off' (same file).

## L13. Meg says 'Shuffle on.' and the chip lights up whether or not the app supports shuffle

Value 2, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt, app/src/main/java/dev/kuntal/cockpit/data/MegMedia.kt, app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** Confirmed. MegMedia.control returns true for shuffle and repeat always. Support can be read: the captured Spotify actions value 2368383 has bits 21 and 18 set (I checked), which are shuffle and repeat. What YouTube Music advertises is unknown until it is read on the S24.

**Do:** Add canShuffle and canRepeat to the session state, true when the actions value has the bit or a custom action's name contains shuffle or repeat; keep the test pure, next to likeAction. When false, still send the action but do not light the chip, and let Meg say 'I asked YouTube Music to shuffle, but it doesn't say if it can.' in English and Hinglish. When true, keep today's behaviour. First read YouTube Music's own value on the S24, so she does not sound unsure where shuffle works.

## L14. Guest drive: one switch that keeps your places, notes and reminders quiet

Value 2, size L, idea (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/Settings.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitCopy.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DrivingPage.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegReminders.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegKnows.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt

**Seen:** Confirmed that no guest state exists, and that a stranger at the wheel is offered the owner's usual trip (CarWatch), hears the owner's reminders (MegReminders), can ask for the notes (MegKnows) and sees Home, Work and recent places in the map search. The guest's own routes enter the owner's recents and learning.

**Do:** The proposal touches 13 files, so build it in two steps. Step 1: a 'Guest drive' row on Settings > Driving, which has room, that hides saved places, recents and notes, holds reminders until the owner is back, offers no usual trips, and stops learning from guest routes. Trips and safety alerts carry on. The row must not claim to be a lock. Step 2, only if step 1 is used: store the settings when it goes on and put them back when it goes off, except source, adapter and the other kept keys. Tests: recents, navigation log and drive times unchanged after a guest route; a reminder due during guest is said after it.

## L15. 'Original layout' erases the owner's Home in one tap, though Meg asks before doing the same

Value 2, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeSettings.kt, app/src/test/java/dev/kuntal/cockpit/daily/DailyEditHomeTest.kt

**Seen:** Confirmed. The pill in HomeSettings.kt sets the default layout at once, with no question and no copy of the old one. By voice HomeTalk asks first. docs/design/REVIEW.md already lists it as P2.

**Do:** Make it an undo instead of a question: keep the old layout in the page, set the default, and turn the same pill into 'Put mine back' until the page is left or a slot is changed. Show the pill disabled when the layout is already the original. Update DailyEditHomeTest: one tap gives the default, a second gives the edited layout again.

## L16. 'Bring a copy in' does not say at the Add button that it also replaces your settings

Value 2, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/CopyRows.kt, app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitCopy.kt

**Seen:** Confirmed. CockpitCopyIo always takes the copy's settings over the unit's own (except the kept keys), and the Ready and result lines leave settings out. It is not wholly silent: the row's help line reads 'Settings, places, notes, fuel, service and trips' before a file is opened.

**Do:** When the copy has settings, the Ready row says 'Holds 84 trips, 12 fill-ups and settings' and offers Cancel, 'Add' (records and places only) and 'Add + settings'. Give bringIn a withSettings flag. On a fresh install keep taking them without the extra button, so moving to the head unit stays one tap. End the result with 'and its settings' when they were taken. Check that three buttons fit beside the 496 px text. Tests: Add leaves theme and Home as they were; 'Add + settings' takes them.

## L17. The Parking screen loses the real camera button as soon as it has sensor data

Value 2, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ParkingScreen.kt

**Seen:** Confirmed. ParkingScreen.kt uses onOpenCamera only in the branch without radar. Parking@Dial+day.png shows a large striped card badged 'Camera view' with no picture and no camera button. Lowered from 4: that branch shows only with Demo data until a Canbox source exists; today's real unit still gets the button.

**Do:** Add a camera button to the main branch at the free top left of the card, under the badge (x 44, y 146, 260 wide), kept enabled in reverse. Change the badge from 'Camera view' to 'Distance guide', so a drawing is not called a camera. Test: with radar data the button exists and calls onOpenCamera.

## L18. The closest sensor band always reads '0.6 m', even just before contact

Value 2, size S, risk (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/Canbox.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ParkingScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/CarScreen.kt

**Seen:** Confirmed. data/Canbox.kt turns the closest level (3) into a flat 0.6 m. Parking prints it large and the object marker stays above the 0.5 m bar; the Car screen shows the same figure. Lowered from 3: only demo data shows it today, but a real Canbox would inherit it, so fix it before one is connected.

**Do:** Show the band, not a false exact number. At level 3 show 'Stop' in the warning colour with 'Under 0.6 m · Centre-left' below; levels 2 and 1 read 'about 1.2' and 'about 1.8'. Put the level 3 marker on the 0.5 m bar and draw that bar in the warning colour. On Car show '<0.6 m'. Decide the words in one pure helper on Radar used by both screens, with a test that level 3 never gives a bare '0.6'.

## L19. Calling Meg for anything sends the car's position, to about 100 m, for weather nobody asked about

Value 2, size S, risk (Meg, the assistant). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegWorld.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt, docs/SECURITY.md

**Seen:** begin() calls knows.world.refresh() whenever Chat is on, before a word is heard. MegWorld sends latitude and longitude with 3 decimals to open-meteo, at most every 15 minutes. The check does not look at the key, so a build that cannot chat still sends it. The owner knows weather is asked for when he talks to her (backlog question 4), and SECURITY.md states the 100 m; what is new is that the street-level detail is not needed.

**Do:** Send one decimal (within about 6 km), which is enough for the temperature and rain she mentions. Refresh only if chat && life.brain.hasKey. Move the URL into a pure function and test that 12.9716, 77.6412 becomes 13.0 and 77.6, and that nothing is asked for without a key. Correct the weather row in SECURITY.md.

## L20. Louder with speed takes a Bluetooth connect or drop for the driver's knob, so the raised volume can become permanent

Value 2, size M, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/data/LouderWithSpeed.kt, app/src/main/java/dev/kuntal/cockpit/MusicVolume.kt, app/src/test/java/dev/kuntal/cockpit/data/LouderWithSpeedTest.kt

**Seen:** LouderWithSpeed.on makes any level other than the one it last set the new base and saves it, in one base/applied pair. SystemVolume reads STREAM_MUSIC, which Android keeps per output, and nothing in the app looks at the output. By the code: base 8 raised to 12 on Bluetooth, the link drops, the speaker's 6 becomes the base, and on reconnect 12 becomes the base. Off by default, and it needs a drop while the music is raised, so it is rare.

**Do:** Keep one (base, applied) pair per output, with a key ('bt', 'wired', 'unit') from an AudioDeviceCallback, not a poll. Add the key to LouderWithSpeed.In. When it changes, keep the old pair, load the new output's through resumed(), and move nothing on that tick. Store the prefs per key, reading today's as 'unit'. Test: raise on bt, switch to unit, back to bt, stop: the level is the original base.

## L21. The engine sound plays at full level under Meg and the turn prompts, and has no call check of its own

Value 2, size S, bug (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/sound/EngineSoundPlayer.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt

**Seen:** EngineSoundPlayer.wanted() looks only at closed, style and input. The class comment says Meg's ducking applies to it. As far as I know Android ducks only the app that lost focus, and this track is in Meg's own app, so it is not ducked. In a call handled by Android's own phone service, the system should mute media players itself; a head unit's separate Bluetooth phone app may not trigger that. Not run on a device. Off by default and absent in Lite.

**Do:** Give the player two inputs from the ViewModel. voiceSpeaking comes from CockpitAudio.playing through a volatile flag: track.setVolume(0.35f) while a voice speaks, 1f after. inCall is PhoneCalls, asked at most once a second on the playback thread: a call counts as not wanted, so the existing fade-out runs, and the next reading afterwards starts it again. Correct the class comment. Tests: a call ends the thread and it returns; the level drops while a voice speaks.

## L22. Meg's "it adds 6 min" for a stop does not match how much the arrival on screen moves

Value 2, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/test/java/dev/kuntal/cockpit/source/TripStopsTest.kt

**Seen:** Confirmed. TripStops subtracts raw router seconds (r.durationS - a.before), while the bar stretches the same route by the learned factor. At 1.8 she says 6 and the arrival moves about 11. Only once times are learned, so it is small.

**Do:** TripStops takes shown: (Double) -> Double = { it }; OpenNav passes { s -> arrival.shown(s, wall()) }, read when called because OpenMaps sets arrival later. added = (shown(r.durationS) - shown(a.before)) / 60 at the same moment. If the band is judged by the trip's start, use the same start here. Test with a factor of 1.8.

## L23. A drive begun before the clock is set stays dated 1970 and wipes the parking spot

Value 2, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/TripPlaces.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt

**Seen:** Confirmed in code. TripRecorder reads wallNow() once at the start and dates the whole trip by it. Parking.saved then sees an age over 15 minutes and clears a good spot, and TripPlaces.name compares fixes with wrong dates. It needs a unit without a battery clock and a start before GPS or network sets the time, so it is rare and cannot happen on the phone.

**Do:** In accept while active: when wallStartMs is not WallClock.plausible and wallNow() is, set wallStartMs = wallNow() - (t - startMs). Keep tripId, so checkpoints replace the same line. TripFixes keeps each fix's monotonic time and works out the wall time in take(). Tests: a clock that jumps from 1970 after 60 s dates the trip right, keeps the spot and names Home to Work.

## L24. Beside Google Maps in Android's split screen, Cockpit is a shrunken full screen nobody can read

Value 2, size L, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMusic.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitSpeed.kt

**Seen:** Confirmed. DesignCanvas always fits 1280 x 800 into the window, and nothing asks about multi-window. On half an S24 that is a scale of 0.91 with a third of the height empty. Cockpit has its own map and shows Google's turns on it, so this layout is wanted less often than the others here.

**Do:** When width / height is under 1.25, CockpitApp shows a BesideScreen on a 640 x 592 canvas: clock and Meg's button, the speed large, the song with previous, play and next at 88 px or more, no map. MegLayer, OverlayLayer and SafetyLayer stay above it and must be laid out for the new canvas too, which is most of the work. Keep `screen`, and still show Parking in reverse. Render at 1166 x 1080. Ask the owner whether he uses this layout before building.

## L25. The engine-off slow probe that ADR-0008 decided was never built

Value 2, size M, risk (The car). Files: vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/ElmClient.kt, vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/ElmParser.kt, docs/adr/0008-process-scoped-vehicle-hub.md

**Seen:** Checked. The ADR's decision 2 says the hub 'backs off to a slow probe when the engine is off', and its consequences say 'polling with the key off must stop'. Its status line claims all five parts are built. ElmClient.samples polls at up to 25 cycles a second with no look at rpm. VehicleRepository retries every 10 s at most for as long as the process lives, and HubHolds.reads is always true for an adapter. Each retry that reaches the adapter sends ATZ, six AT commands and 0100. The real current draw is unmeasured, and it matters only while the unit itself still has power.

**Do:** 1) In ElmClient: after rpm has been under 400 for 2 minutes use a 1 s cycle, and go back to 40 ms on the first rpm >= 400. 2) In connect(): after ATE0 ask ATRV (already allowed by CommandGuard) and parse '12.4V'. If an earlier attempt found the car silent and the voltage is under 13.0, skip 0100, but still try the full handshake once every 60 s so that ignition-on is found. Treat an unreadable ATRV as unknown and do the full handshake. 3) Correct the ADR's 'As built'. Filling batteryV from ATRV when 0142 is unsupported is optional. Tests: count 0100 requests over 10 silent minutes (about 10), and cycle spacing at 0 rpm.

## L26. Overcharging is called 'All good': the battery has no upper limit

Value 2, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/test/java/dev/kuntal/cockpit/data/CarAlertsTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/CarTalkTest.kt, docs/VOICE.md

**Seen:** Checked. CarReplies.battery has only lower limits, so with the engine running 16.4 V gives 'battery charging at 16.4 volts' with bad = false and health() opens 'All good.' CarAlerts has no high-voltage kind. A rare failure.

**Do:** Shared OVERCHARGE_V = 15.5, cleared at 15.0. CarTalk: running and v >= 15.5 is a bad part, 'the battery is being overcharged, 16.4 volts', with the Hinglish twin. CarAlerts: AlertKind.Overcharging next to NotCharging, through held() (30 s) and episode(): 'The battery is being overcharged: 16.4 volts. Get the alternator checked today.' If BatteryState is built, make this a value of it so the screens turn amber too. Tests: 14.9 V is fine; 15.6 V says nothing at 29 s and speaks once at 30 s. Add the row to VOICE.md.

## L27. The numbers given to Meg's chat are cut off, not rounded, and her weather is always in °C

Value 2, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/WorldFacts.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegWorld.kt

**Seen:** Checked. MegCockpit.gauges, lastTrip and car, and MegHarness.car, use .toInt() where the screens round, so coolant 91.7 is 92 on screen and 91 in her facts. Weather.words() truncates and hard-codes °C. Her fixed replies already round.

**Do:** Use Fmt.speed, Fmt.temp and Fmt.whole in MegCockpit and MegHarness.car. Round the chat's range to 5 as her spoken reply does. Give Weather.words() and WorldFacts.sentence() a TempUnit parameter (default C) and pass settings.tempUnit through MegWorld. Tests: 38.6 gives 39, 91.7 gives 92, 24.9 gives 25°C and 77°F, -0.6 gives -1.

## L28. Diagnostics trend lines freeze when the adapter goes and then join across the gap

Value 2, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt

**Seen:** Checked. The one-second loop in DiagnosticsScreen shifts the arrays only when sample is not null, so old lines stay on screen beside dashes and the first new point is drawn straight on from the old one. The Canvas loop skips NaN without lifting the pen.

**Do:** Shift the arrays every second whatever the sample, writing NaN when there is none, so the line runs off to the left in 30 s. In the Canvas set started = false on NaN so the next point does a moveTo. Build the fill per run, or skip it when the row holds a gap. Leave the snapshot path as it is.

## L29. A drive begun before the unit has its time stays dated 1970 for ever

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt

**Seen:** TripRecorder.accept reads the wall clock once, when the car first moves, and finish() dates both ends from it. Nothing corrects it when GPS or network time arrives. The rest of the data layer already distrusts such a clock (WallClock.plausible). Whether the owner's unit loses its clock at a cold start is not known yet.

**Do:** In accept(), after the !active block: if wallStartMs is not plausible and wallNow() now is, set wallStartMs = wallNow() - (t - startMs); samples run on the monotonic clock. Leave tripId as it is, so the checkpoint already saved is replaced and not doubled. Test: the clock jumps from 1970 to 2026 two minutes in; there is one record, starting two minutes before the jump, with its length unchanged.

## L30. "Answer when called" off still downloads the 37 MB speech model, loads it and keeps it

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/WakeWord.kt

**Seen:** WakeWord.start() checks only the microphone permission before it fetches and loads. The switch is first read in listen(), after the model is in memory; that branch only posts recheck every 2 s. The model is closed only in shutdown(). It matters only when the switch is off, which is not the default.

**Do:** In start(), after wanted = true: when phrases() is empty, set NO_PHRASES, post recheck and return before any fetch or load. Make recheck call start() while wanted. In the empty branch also close and null the model, and close the spare recognisers. Test with a fake fetch and loader: off gives no fetch and no load; on then off closes the model; on again loads it once.

## L31. When Android asks for memory, Cockpit gives none of its pictures back

Value 2, size S, risk (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/InstalledApps.kt

**Seen:** CockpitApplication.onTrimMemory only saves the trip. SkinArtCache keeps every drawing of the look that was ever shown (20 to 27 MB if all are), its thumbnails, and app icons (about 5 MB). load() can also store a picture after entered() has cleared the cache for a new look. The effect on being killed is not measured on a unit.

**Do:** SkinArtCache.trim() and InstalledApps.trim(), called from onTrimMemory at TRIM_MEMORY_UI_HIDDEN and above; pictures on the present screen are held by their composables. Leave OwnPictures alone: setting it to null would blank the driver's picture until something reloads it. In load(), keep the result only if the look worn is still the one it started for. Most of the memory comes from the decode-at-size item; do that first. Tests: trim empties the cache; a load that finishes after a change of look is not kept.

## L32. Theme gallery pictures flash empty when scrolled back, even when already in memory

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt

**Seen:** rememberSmallDrawing always starts from null and asks the cache only inside a LaunchedEffect, unlike rememberDrawing. The grid is lazy, so cards that leave the screen start again from null. The cache holds 12 pictures, and there are now 13 drawn worlds, so it also decodes again on every pass.

**Do:** Start the state from few[id]. Size the LruCache by bytes (about 12 MB). Choose the sample from the card's real px width with the same helper as the decode-at-size item, instead of the fixed 2. Test: with the picture cached, the first composition already has it.

## L33. A spoken destination that is replaced or cleared while it is looked up leaves the GPS on with no drive

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenNavBreak2Test.kt

**Seen:** OpenNav.navigateTo calls gps(true) and lets go only in the search callback. PlaceFinder.find and clear cancel that job, which then never calls back; the state never left Idle, so the collector that releases the GPS does not fire. The X on the map's search calls clearSearch(). `routed` and `outcome` are not answered either.

**Do:** A `lookup` flag in OpenNav, true with gps(true) and false in the callback. A private dropLookup() that lets the GPS go when Idle and answers once; call it from find() and clearSearch(). go() only clears the flag, since a drive follows. The answer must mean "dropped", not "not found", or OpenMapsNavigator hands the trip to Google Maps, which would open over Cockpit. Tests in OpenNavBreak2Test: navigateTo then clearSearch(), and navigateTo then find(), both end with the GPS released.

## L34. Bringing a copy in can push out the car's own newest notes

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/main/java/dev/kuntal/cockpit/data/MegMemory.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitCopy.kt

**Seen:** CockpitCopyIo.bringIn adds the copy's notes through FileMemoStore.add, which gives each an id above all present ones and keeps the 50 highest. The incoming list is newest first, so the phone's oldest note ranks newest and the car's own notes fall off first. With 30 and 30 different notes, 10 of the car's own go. Trips and fuel are capped to the room left; notes and the navigation log are not.

**Do:** FileMemoStore.bringIn(list): take at most MAX minus the present count, newest first, write once, with ids below the car's own lowest id and in time order. Return what was really added for the "Added" line. Cap navigations to the room left and sort by time. Test: 30 own and 30 incoming leaves all 30 own and 20 added, and a second import adds none.

## L35. About credits one font; the app now ships fourteen families

Value 2, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/assets/licenses

**Seen:** AboutPage has the fixed text "Font: Fira Sans, SIL Open Font License 1.1." while assets/licenses now holds 14 OFL files (10 when the finding was written). No Kotlin code reads that folder.

**Do:** Build the credit from the files in assets/licenses, with the count taken from the list and never written by hand. A "Show" target of 56 px swaps the paragraph area in place for a scrolling list of names and licence text. Test: every family in res/font has a licence file and appears in the list.

## L36. Storage full: Meg says "Got it" or "Logged 30 L" and it is gone after a restart

Value 2, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/data/MegMemory.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** TextFiles.write returns whether it worked, and every store drops the answer; only ReminderBook waits for it. True in code, but it needs a full unit.

**Do:** A StoreHealth.unsaved flow with one notice ("No room on the unit: new records are not saved") and a retry on the next save. Meg's replies for notes and fuel wait for the write as reminders do.

## L37. When the parking spot cannot be saved, the previous place is given as the answer

Value 2, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/data/Parking.kt, app/src/test/java/dev/kuntal/cockpit/data/ParkingTest.kt

**Seen:** Parking.kt ignores a failed write and reads the file again when asked, so the old spot comes back as if it were today's. Rare, but the answer is wrong rather than missing.

**Do:** Hold the newest spot in memory and delete the old file when a write fails, so the worst case is "I don't know". Two tests.

## L38. A drive begun before the clock is set stays in 1970

Value 2, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/VehicleRepository.kt

**Seen:** TripRecorder takes the start time from the first sample and never corrects it once WallClock.plausible is true. It matters only on a unit that boots without a clock, which is not known for this one.

**Do:** In finish(), when the start is not plausible and the present time is, date the trip back from the current sample by its duration. VehicleHub remembers a trip closed before the clock was set and dates it afterwards. Tests.

## L39. With the clock unset, Meg promises "in 20 minutes" and loses it, and states 1970's time

Value 2, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/ReminderTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegReminders.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ClockTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt

**Seen:** Reminders store a wall-clock time worked out from the unset clock, which is long past once the clock is right, and the clock answer has no plausibility check. The same unconfirmed condition as the 1970 trip.

**Do:** Keep the elapsed due time and rewrite it once the clock is plausible. Refuse "at 6" with the reason while it is not. Answer "The unit's clock isn't set yet". tidy() counts from the marking. Tests.

## L40. The first switch to each drawn look parses its whole icon file on the UI thread

Value 2, size S, risk (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Icons.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ThemesPage.kt

**Seen:** True in code: the icon set is read and parsed at first composition, and the largest file is 104 KB (Shan Shui). The time it takes was not measured, so a visible hitch is not proven.

**Do:** Measure first. Then read the text once on IO, parse each icon on first use, and warm the picked look from the Themes page. Test, and measure again.

## L41. Map text size follows Android's display size, not Cockpit's scale

Value 2, size S, risk (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/source/OfflineMaps.kt

**Seen:** The map view is made without a pixelRatio, so MapLibre uses the system density while everything else uses the design canvas. On a 160 dpi unit street names may be small; the unit's density is only assumed.

**Do:** Set pixelRatio to a map unit times the canvas density, with the same value in OfflineMaps so saved tiles match. Look at it once at 1280x800 first, because it shows less ground.

## L42. On the map, Edit then "Here" or "Remove" replaces or deletes the saved Home on one tap, with no word said

Value 2, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** SplitMapParts.kt SettingBanner: Here, Remove and Cancel sit 12 px apart and each acts on one tap. saveHere is called with replace = true, and on success the banner only closes. A tap on any place row also overwrites Home while editing. By voice Meg asks first. Here is refused while driving (SaveHere.Moving), but Remove and the place rows are not.

**Do:** When a place is already saved, make Here, Remove and a place row take two taps. The first changes the label to "Replace?" or "Remove?" in the warn fill and shows the present place's name in the banner text; it stands down after 4 s. A first "Set home" stays one tap. After either action show the usual notice: "Home is now here" or "Home removed". Use the rememberArmed helper from the Confirm-buttons finding. Test: one tap on Here with Home saved leaves SavedPlaces unchanged.

## L43. No page in the app lists who gets what, or says how to erase it all

Value 2, size M, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/PrivacyPage.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/SettingsTalk.kt, docs/SECURITY.md

**Seen:** SettingsPage has no privacy page. Settings-About@Dial+day.png shows only "Vehicle access: Only reads the car, never changes it". Of the online services, only the Hearing row names its companies on screen. The complete tables are in docs/SECURITY.md, a developer document. The parked spot (parked.txt) has no touch control: ForgetParked is raised only in ParkingTalk.kt, and SECURITY.md lists it only as "replaced at the next stop".

**Do:** Add SettingsPage.Privacy("Your data", inside = "About"), opened from the Vehicle access row on About, which becomes "Your data" with an Open button, so About keeps its height. Six plain 72 px rows that follow the current settings: hearing, her voice, chat and screen control, routes and search (OSRM, OpenStreetMap), map and weather (OpenFreeMap, Open-Meteo), the car (only read). Reuse the chat company constant. Last line: "Trips, notes, places and fuel stay on this unit. To erase everything: Android's App info > Storage > Clear", with a button that calls openAppDetails. That clears every store, the parked spot included, with no wipe code of ours. Add "privacy" and "my data" to SettingsPhrases. Test that every host in OpenRoute, OfflineMaps, MegWorld and BrainWire has a row. Add "or say forget where I parked" to SECURITY.md.

## L44. Other apps' words get into both prompts raw, by paths the title fix missed

Value 2, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenCheck.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ScreenText.kt

**Seen:** MegHarness.facts flattens f.playing through OthersWords.quoted but appends f.cockpit and f.maps as they are. With Media open, MegCockpit.screen adds "playing ${MegCar.playing(data)}", so the same title comes in again unflattened. TripFacts.line adds Google Maps' instruction raw. ScreenCheck.name only trims a label of up to 200 characters, and it goes into the run's notes. ScreenText.line flattens the label but not i.value. The code's own yes gate is not fooled; only the model can be misled.

**Do:** Make OthersWords internal and use it once per path: in MegCockpit.screen's Media case, in TripFacts.line for the instruction, in ScreenCheck.name with a 60-character cap, and in ScreenText.line for label and value. Do not flatten f.cockpit as a whole: its two lines must stay two. did() is also what she says afterwards, so check that the shorter names still read well. Tests: a title with line breaks and Media open adds no prompt line; a tapped label with a line break gives one history line; a value with a line break stays one item line.

## L45. The always-listening notice cannot be tapped or stopped, and still says "Say Hey Meg" when that is off

Value 2, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/voice/android/MegService.kt, docs/SECURITY.md

**Seen:** MegService.kt builds the notice with a fixed title and text, no content intent and no action. MainActivity.onStart starts the service whenever the microphone is allowed, without looking at "Answer when called", so the words do not change when that is off.

**Do:** Add an immutable content intent to MainActivity, and one action, "Stop listening": PendingIntent.getService to MegService with an own action string that sets wakeByVoice to false. Choose the words from the setting. On: "Listening for Hey Meg" / "On this device; tap to open Cockpit". Off: "Meg is ready" / "Tap to open Cockpit", with no action. Collect wakeByVoice in the service and post again under the same ID when it changes. Do not stop the service: its onDestroy shuts Meg and her reminders down. SECURITY.md says every PendingIntent of ours opens our own activity: update that line. Robolectric test for the intent, the action and the words.

## L46. The giant boost figure changes in hundredths as fast as readings come

Value 2, size S, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Primitives.kt

**Seen:** DriveScreen.kt BoostValue draws Fmt.boost(sample.boostKpa) at 120 px straight from the sample, and Home does it at 40 px. Only the bars are smoothed. Drive@Dial+day.png shows +0.27 as the largest thing on the right half. The 20 a second is the demo source's rate; a real adapter answers more slowly, so in the car it is milder.

**Do:** Add a held version of LiveTxt: show the first reading at once, then a new string at most every 400 ms, always ending on the latest value, with no timer while nothing changes. Use it for boost on Drive, Home and DriveVariantsScreen, rpm on Home, and throttle and engine load. Drop the proposed rounding to 0.05: the big figure would then disagree with "Peak +0.27" right above it. Speed, gear, tach and warnings stay live. Fake-clock tests: a 20 Hz ramp gives at most 3 strings a second, the last value arrives, and a lost reading shows the dash at once.

## L47. "Add" on a brought-in copy also replaces your settings, and the last line before the tap does not say so

Value 2, size S, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/CopyRows.kt, app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitCopy.kt

**Seen:** CockpitCopyIo.bringIn runs CopyMerge.settings, where the copy's values win over yours (theme, Home, units, voice, chat, screen control), apart from a few kept ones. The row lists "Settings" before a file is opened, but once it is read it says only "This copy holds 84 trips, ..." with "Add", and the result says "Added 3 trips". There is no undo. Bringing settings over is wanted (backlog 13); not saying it at the moment of the tap is the fault.

**Do:** When the copy's settings would change something, show "84 trips, 6 notes. Its settings would replace yours" and offer two buttons at the present 130 px width: "Records only" and "All". There is no room for a third beside the help text, and leaving the page cancels. Give bringIn a withSettings flag. The result reads "Added 84 trips" or "Added 84 trips. Settings replaced". With no change in settings keep Cancel and Add. Tests: "Records only" leaves Settings equal; "All" behaves as today.

## L48. A contact shortcut on Home rings on one tap, and a double tap can ring twice

Value 2, size S, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, docs/teams/home.md

**Seen:** HomeScreen.kt: the whole 126 x 110 shortcut taps straight to callContact, which places the call and only then shows a notice. Each tap starts a new launch. Limits of the finding: the row has no call shortcut unless the driver adds one (Home@Dial+day.png shows Trips, Parking, Diagnostics, Sound, Dash cam), and docs/teams/home.md records one tap with no question as intended. On a phone the phone app's own screen can end the call.

**Do:** First, without changing the decision: ignore further taps on the shortcut for 3 s after ringing. Then let the product manager decide on arming, since it reverses a recorded choice and adds a second tap while driving. If yes: the first tap fills the shortcut with the accent colour and "Tap to call", the second rings, and it stands down after 4 s or on leaving Home, using the rememberArmed helper. Voice calls stay as they are. Tests: five fast taps ring once; tap, wait 5 s, tap rings nobody. Update home.md.

## L49. Microphone, contacts and calls are asked together at the first start, before any screen says why

Value 2, size M, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ReadyAccess.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MicAsk.kt, app/src/test/java/dev/kuntal/cockpit/daily/DailyShellTest.kt

**Seen:** MainActivity.startMeg requests RECORD_AUDIO, READ_CONTACTS and CALL_PHONE together from onCreate, and markAsked is written but not read before asking. Already listed as low in docs/teams/FINDINGS.md and not done. "Again at each start" is overstated: Android stops showing the question after a second refusal, so it comes back once at most. With contacts refused, Meg says which permission to allow but opens nothing, unlike the microphone (MicAsk.kt).

**Do:** In startMeg request only RECORD_AUDIO, and only when ReadyAccess has not marked it asked. Copy MicAsk's pattern for contacts and calls: when "call Mom" meets refused contacts and Cockpit is in front, ask Android's question if it can still show (a first ask never made counts as can), else open the app's details page and say which switch. Behind another app keep today's words. Ready to drive already has the row. Update DailyShellTest's first-launch cases, and add: contacts refused, second cold start, no request.

## L50. Android hands Cockpit every chat notification although it only wants Google Maps' card

Value 2, size S, risk (Safety and trust). Files: app/src/main/AndroidManifest.xml, docs/SECURITY.md

**Seen:** The manifest's MediaListener service has no filter meta-data. onNotificationPosted gets every notification and NavWatch.posted drops all but Maps' navigation one, so the promise on the Media screen is kept by our code only. Nothing is stored or sent.

**Do:** Add <meta-data android:name="android.service.notification.disabled_filter_types" android:value="conversations" /> to the MediaListener service. It is an Android 12+ key, so the Android 11 unit ignores it. Block only conversations; Maps' card may be classed as alerting or silent. A listener allowed before the update may keep its old filter, so check on the S24 after switching access off and on, and check that the turn card and the music card still appear. If that shows no effect with targetSdk 30, drop it. Add a manifest test, and a comment that question 5 (messages read aloud), if answered yes, removes the line.

## L51. About credits one font; the map engine, the weather and the theme letterings are not credited in the app

Value 2, size M, risk (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/assets/licenses

**Seen:** AboutPage and Settings-About@Dial+day.png say only "Font: Fira Sans, SIL Open Font License 1.1". res/font now holds 13 more families, whose OFL files ship in assets/licenses, but nothing opens them. assets/licenses has no text for MapLibre (BSD-2-Clause, whose notice must go with the binary), Vosk or OkHttp. MegWorld takes weather from Open-Meteo (CC BY 4.0, known but not checked online), and no screen names it.

**Do:** Add MapLibre's licence text and Apache-2.0.txt to assets/licenses, copied from the packages already on this machine, not written from memory. On About, replace the font sentence with a short "Credits" line and an Open button, and keep the Ford note. Open swaps the About card's own content for a scrolling list with Back, nothing over the screen: lettering with its look, map, routes and places, weather ("Weather data by Open-Meteo.com, CC BY 4.0"), wake word. A tap shows the licence text. Generate the lettering list from the files, because worlds are still being added. Plan it with the "Your data" page, since both change About.

## L52. NOTICE.md and README describe an older app: most fonts and 12 of the 13 drawn worlds are missing

Value 2, size S, risk (Safety and trust). Files: NOTICE.md, README.md, app/src/test/java/dev/kuntal/cockpit/architecture/ArchitectureRulesTest.kt

**Seen:** NOTICE.md names Fira Sans Condensed, Fira Sans Extra Condensed and Bangers for the app; res/font also has Carter One, Kaisei Tokumin, Londrina Solid, M PLUS Rounded, Overlock, Paytone One, Philosopher, Righteous, Yatra One, Young Serif, Zen Maru Gothic and Zilla Slab. It declares only the Night Post drawings original, while art/ has 13 folders. MapLibre, Vosk, OkHttp and Open-Meteo are not named. README points to the design site's font licences only. Some of these files are not committed yet.

**Do:** When the new worlds land, rewrite the two NOTICE sections: a table of font, look and licence file; one "Drawings" section covering every art/<world>/ folder with its drawable prefix and icon file; and a "Libraries and data" section. Point README at app/src/main/assets/licenses too. Add one test beside ArchitectureRulesTest: every family in res/font has its OFL file (map firasanscondensed and firasansextracondensed to firasans, mplusrounded to mplusrounded1c), and every folder in art/ is named in NOTICE.md.

## L53. Trips do not show which drives were into a sunrise or a sunset

Value 2, size S, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/TripPlaces.kt

**Seen:** Trip rows are text only. SunTimes and the saved trip ends already give what is needed to work it out.

**Do:** Put a small drawn sun on a trip's row when it was on the road at sunrise or sunset at its own saved place. Show nothing when no place was saved. Say "Drove through sunset", not that the driver saw it. It also makes a good chapter in the story card.

## L54. The economy screen says "shift up" only near 4,800 rpm

Value 2, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveVariants.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt

**Seen:** The hint appears at shiftRpm minus 400, and shiftRpm defaults to 5,200. That is the sporty shift point, not one that saves fuel.

**Do:** On the Cruise screen use an economy point (about 2,500 rpm on light load, not in top gear, not while speeding up hard). Do this with the simulator only for now: the gear table is the simulator's, so with a real adapter the hint stays off until gears have been worked out from logs. Whether the car has five or six gears is a question for the owner.

## L55. Lite's standby strip has a big hole in the middle

Value 2, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Standby.kt

**Seen:** Without car data StandbyScreen.kt draws Trip A at the far left and Last trip at the far right, then stops. The places for range and battery between them stay empty.

**Do:** Lay the strip out from the facts there are. Lite can fill it with Trip A, the last trip, the week's drive score and the next service date, all already stored on the unit. Leave out any that has no value and spread the rest evenly. Plan it with the week of stamps and with the range item already in the backlog (38).

## L56. Icon-only buttons and sliders have no spoken name

Value 1, size M, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMusic.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt

**Seen:** Modifier.tap has a label parameter, but Meg's button in Shell, the previous/play/next keys in MediaScreen and SplitMusic, the close and delete keys and SegSlider do not use it. It only matters with a screen reader, which this owner is not known to use.

**Do:** Pass a label at each icon-only call and give SegSlider a name and its value as a progress description.

## L57. With miles chosen, service distances stay in km

Value 1, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Format.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SoundScreen.kt

**Seen:** Checked. ServicePanel sub() and left() and ServiceReplies print km with no unit setting, and SoundScreen hard-codes '50 km/h', while Car, Trips and the fuel form follow the setting. The owner drives in India in km, so he would only meet this if he switched to miles.

**Do:** Add Fmt.dist(km: Int, u). Use LocalSettings.speedUnit in ServicePanel's sub() and left(), give ServiceReplies a SpeedUnit parameter defaulting to KMH, and use Fmt.speed plus Units.label in SoundScreen. Correction: leave FuelReplies in km. Her grammar takes a spoken odometer only in km, and asking back in miles about a number said in km would confuse. In km mode every string must stay exactly as it is.

## L58. Every cold start reads the name of every installed app beside the first frame

Value 1, size S, risk (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt, app/src/main/java/dev/kuntal/cockpit/ScreenControl.kt

**Seen:** MainActivity starts the screen-seed thread just before setContent. After the first run ScreenAccess.seed still calls installed() on every start, which runs loadLabel for every launcher app. It is off the main thread already, and its cost was never measured, so this is tidiness more than a proven gain.

**Do:** Simpler than moving it into CockpitApp: set Process.THREAD_PRIORITY_BACKGROUND at the start of that thread, and on later runs (screenSeeded already true) wait until the first frames are out. Leave the first run as it is, so the payment apps are always blocked before screen control can act.

## L59. Restoring a copy with little space left says it holds "nothing but the settings"

Value 1, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/CopyRows.kt, app/src/main/java/dev/kuntal/cockpit/data/CockpitCopy.kt

**Seen:** The scratch write's false result is ignored, so the records look absent from the copy. True in code, very rare, and nothing is lost: the copy itself is intact.

**Do:** Make Scratch.file throw when the write returns false, with its own line "Not taken: no room on the unit to open it". The same catch around Add. One test.

## L60. The OpenStreetMap credit disappears while place results are on screen

Value 1, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** MapSide in SplitScreen.kt draws either SearchPanel or Chrome, and Attribution is only inside Chrome, although its own comment says the licence asks for the line wherever the map shows. SearchBody lists Nominatim results, which are OpenStreetMap data, with no credit.

**Do:** In SearchBody's results branch, draw Txt("Places © OpenStreetMap contributors", 16, 20, p.dim) under the list at x 40, y 628. The rows end at 548 and the card is 664 high. Add a Compose test that finds the line with results and not with recents only.

## L61. Three cut-down fonts still carry names their licences reserve

Value 1, size S, risk (Safety and trust). Files: app/src/main/res/font/londrinasolid_black.ttf, app/src/main/res/font/overlock_black.ttf, app/src/main/res/font/righteous_regular.ttf, NOTICE.md

**Seen:** Checked with fontTools: londrinasolid_black, overlock_black and righteous_regular hold 210, 210 and 213 characters. Their copyright lines reserve "Londrina Solid", "Overlock" and "Righteous", and their family names are still those. Whether a script subset is a modified version is a strict reading, but renaming ends the question.

**Do:** With fontTools rewrite name IDs 1, 3, 4, 6, 16 and 17 in the three files to neutral names ("Cockpit Monsoon", "Cockpit Shan Shui", "Cockpit Konkan"), keeping ID 0 and the OFL files. Resource names and Theme.kt do not change. Note it in NOTICE.md. Do it in the script that adds the fonts, so a later world gets the same check. Compare one rendered screen before and after.
