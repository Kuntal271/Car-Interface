# Team car: report

The car screens (Drive and its Boost and Cruise faces, Car, Parking, Diagnostics with Faults and Service, Trips with the fuel log,
Standby) and the vehicle data behind them. Three rounds of break, fix and review, run as a PM, a QA breaker on the data layer, a
QA breaker on the screens (a Robolectric monkey), an architect who reviewed every diff, and a design pass over rendered screenshots
of every screen in normal, missing, extreme, imperial and night states.

Every break below has a test that failed before its fix: `app/src/test/java/dev/kuntal/cockpit/data/CarBreakTest.kt` (pure) and
`app/src/test/java/dev/kuntal/cockpit/ui/car/CarScreensMonkeyTest.kt` (Robolectric).

## What broke, and its test

Readings that misled the driver

| What the driver saw | Why | Test |
| --- | --- | --- |
| Parking said a big "Clear / No obstacle" with a Canbox that sends no radar frames | `CanboxRadar` turned a missing radar into `Radar()` (all sensors clear) | `noRadarFrameIsNoReadingNotAllClear` |
| Odometer "48,213 mi" in mph | the km figure was printed with the mi label | `odometerFollowsTheUnit` |
| "0-100 mph" on the Boost face, timed to 100 km/h (0-62 mph) | the label took the speed unit, the timer is km/h | (label; see UI) |
| "0-100 in 1,200 s": pull out of the drive, crawl through town, join the highway | `ZeroTo100` and Trip A's best had no upper limit or gap rule | `zeroTo100OfTwentyMinutesIsNotARun`, `zeroTo100AcrossAnAdapterGapIsNotARun`, `tripABestIgnoresACrawlThatLaterReaches100` |
| A negative or fake 0-100 after arming, leaving Drive and coming back at 130 | the Armed-to-Running step used a stale start and accepted a start past 100 | `zeroTo100ArmedThenSeenAlreadyFastIsNotATime` |
| A saved trip's top speed 240 from one damaged speed byte (Trip A said 131) | `TripRecorder` had no rate check | `aSingleGlitchedSpeedIsNotTheSavedTopSpeed`, `aShortDamagedBurstIsNotTheSavedTop` |
| A damaged first reading became the top and ate the next seconds of the trip | nothing to check the first reading of a trip (or after a gap) against | `aGlitchedFirstSampleIsNotTheTopAndDoesNotEatTheTrip`, `aBadReadingAfterAGapIsNotTheTop`, `tripAAlsoDropsAGlitchedFirstSample`, `tripATopIsNotALoneUncheckedReading` |
| Boost "0.00 bar" and "Peak 0.00" with the adapter lost | `?: 0.0` before formatting | (monkey + screenshots) |
| "Poll rate 12 Hz" frozen on screen after the adapter dropped | `RateMeter` ignored a null sample | (monkey) |
| Cruise range far too high (and 0.0 L/100 km with no MAP) | km counted while litres were unknown | `fuelAverageCountsOnlyStretchesWithBothNumbers` |
| Mileage far too low after a fill with no distance known | that pair's litres still counted | `fillsWithNoKnownDistanceDoNotDragMileageDown`, `lastFillMileageIsTheLatestFillsOrNothing` |
| Every saved trip had "Longest stop · 3 min", dated at the end | the parking that ends a trip counted, and the stop was stamped at the end | `theParkingThatEndsATripIsNotItsLongestStop`, `aLongestStopIsDatedWhenItHappened` |
| Freeze frame "+0.88 bar" for an absolute 88 kPa (really -0.13) | the field was MAP absolute, shown as gauge boost | `freezeFrameBoostIsGauge` |
| Night colours hours early in Melbourne, Auckland, Sao Paulo | unknown zones got 25 degrees north | `southernZonesGetTheirOwnSeasons` |
| NaN boost lit the whole vacuum side; NaN fractions reached sliders | `coerceIn` passes NaN | `nanBoostLightsNothing`, `fractionIsAlwaysZeroToOne` |
| "-0.0" for a tiny negative | `String.format` keeps the sign | `smallNegativesHaveNoSign` |
| "Ease off above 120 km/h. 0 min cost 20 points" | minutes rounded to 0 | `aSpeedingTipNeverSaysZeroMinutes` |

Alerts that spammed or went quiet

| What happened | Test |
| --- | --- |
| One missing fuel reading ended the low-fuel episode, so Meg said "Fuel is low" again every 15 minutes | `aMissingFuelReadingDoesNotEndTheLowFuelEpisode` |
| An overheat that started inside the 15 min cooldown was never said, however long it lasted | `anOverheatThatStartsInsideTheCooldownIsSaidOnceItEnds` |
| "mAP sensor" and "o2 sensor" in Meg's captions | `faultCaptionsKeepAcronyms` |

Round 3 (a fresh QA pass over the fixed tree)

| What happened | Test |
| --- | --- |
| The Boost face's 0-100 pill froze on "Stop to arm" while the timer was armed or running (a plain field, not state) | (state in `DriveExtras`) |
| A damaged speed byte listed "Run 1 · 0.3 s"; the Boost face's runs had no rate check or minimum | `aDamagedByteIsNotAListedZeroTo100Run`, `aZeroTo100UnderThreeSecondsIsNotARun` |
| Smoothness read the jump after Drive was closed as harsh driving ("Fair", -28) | `smoothnessStartsAgainAfterAPause` |
| A real Canbox kept the last obstacle on screen after the sensors switched off | `radarSwitchedOffIsNoReading` |
| The Cruise average sat over "Trip A · 12 km", but is over the distance sampled with Drive open | (caption now says what it is over) |
| Standby recomposed the whole 340 sp clock at every 20 Hz reading; Car redrew whole at every Canbox frame while a door was open | (derived states) |
| The selected fault code jumped to another code when the fault memory was read again | (selection is the code, not an index) |
| Service tile "2 due" when nothing was due yet; the useful "done" date was the part cut off | (tile says "n soon"; the date leads) |
| One mis-logged fill pre-filled "₹96,000" in the form (and a damaged one wrapped negative) | (held to the form's range) |
| "1 h 08 · since ignition" was cut off and untrue (Trip A runs until Reset) | (now "1 h 08 of driving") |

Corruption and crashes

| What happened | Test |
| --- | --- |
| Parking stopped updating for good (the recomposer died) on a radar frame with more than four entries | `everyCarScreenSurvivesGarbageTapsAndFlips`, `aRadarFrameWithExtraEntriesPointsAtARealSensor` |
| A NaN rpm would crash the trip recorder's coroutine (`roundToInt`) | `nanRpmDoesNotCrashTheRecorder` |
| One unknown event kind in trips.tsv (a newer build, then a downgrade) dropped the whole trip | `anUnknownEventKindLosesTheEventNotTheTrip` |
| A "NaN" chart point drew the trip chart off the card | `damagedChartPointsAreDroppedNotDrawn` |
| A NaN first boost froze Trip A's peak | `aNanBoostFirstDoesNotFreezeThePeak` |

The monkey itself was broken at first, and that is worth knowing for every team: a crash while recomposing lands on the
recomposer's coroutine, not the test thread, so it went to stderr, the screen froze, and the test passed. Only the first activity
of a Robolectric run gets frames from the paused choreographer, too. `CarScreensMonkeyTest` hosts every screen in one activity,
collects uncaught exceptions and fails on them, and asserts that the storm really rebuilt the screens (600+ fresh builds on
damaged readings: NaN, Infinity, negative, 1e9, Int.MIN_VALUE, radar lists of 0 to 9 entries, 40 fault codes with Devanagari and
emoji titles, a 1,000 L fill, units and night look flipping).

## UI and UX changes

- **Diagnostics, Faults:** every code can be reached. It showed three codes and a "+27 more" that led nowhere; the list now
  scrolls, says how many there are, and long titles end in an ellipsis before the status column.
- **Diagnostics:** the freeze frame is in the chosen units (it said °C under a °F Coolant tile), the Faults tile text stays in
  its card, the protocol line is short enough to read.
- **Car:** tyre pressures outside 1.9-3.0 bar are amber (0.8 bar looked as fine as 2.4); "Driver belt: Unbuckled" is amber and
  no longer cut off ("Driver unbuckl…"); the fan bar is scaled to the car's own top speed; "no climate frames" wraps inside its
  card.
- **Parking:** the Beep volume and Brightness sliders changed nothing; that card now shows all eight sensors, front and rear,
  coloured by distance. The Front and 360° views put the obstacle marker, the "Front view" label and the place on the bumper
  they speak of. Exit while reversing says "out of reverse" (there is no P on this car).
- **Drive, Boost face:** no runs yet reads as one line that says how to get one, not four rows of dashes; the 0-100 timer is a
  dash unless a run is going; the 25 s trace breaks across an adapter dropout instead of bridging it; 0-100 is labelled km/h on
  both faces.
- **Trips:** the speed axis has round ticks in the chosen unit (90/60/30 mph, not 93/62/31) and grows for a fast trip (a
  180 km/h stretch was drawn flat on the 150 line); a trip too short to chart says so; Trip A's Reset is two taps like Delete,
  disarms after 5 s and has a 76 px tall target; the fuel log's "since last fill" follows the unit and "1 fill-up" is singular.
- **Service:** the tile says "n not set" instead of "OK" while items are unrecorded; the Done button is 56 px; the "Every …"
  line no longer runs under the value.
- **Standby:** open doors read as "2 open" ("Front right door open" at 48 sp ran over Last trip).

## Still weak

- Fuel figures stay metric (km/L, L/100 km, litres) in mph mode. India-first product; a fuel unit setting is a product call.
- Parking and Car distances are always metres.
- The Cruise and Boost faces sample only while Drive is open (`DriveExtras` lives in CockpitApp); their average and runs are
  honest about that now, but an app-wide sampler would be better.
- Trip and fuel times are always 24 h; the clock-format setting reaches Standby only (`TripFmt` would need the format threaded).
- Diagnostics' PID table and the Boost face's MAP/baro tiles stay in raw PID units (km/h, kPa) while temperatures follow Settings.
- An adapter timeout ("NO DATA") on a fault read counts as "no codes"; the existing tests encode that on purpose, so it was left.
- Canbox data has no staleness check: if its frames stop, doors and radar stay as they were.

## Touched outside my area

Nothing.

## Requests to other teams

- **Shell (CockpitApp.kt):** Standby's "Last trip" is `remember(data)`, so it never shows a trip recorded since the app started.
  It should re-read on a trip store change.
- **Voice (MegCar.kt):** proactive alerts are spoken in °C and km whatever the units ("running hot, 118 degrees", "about 60 km
  left"). `CarAlerts.check` would need the units passed in from the caller.
- **Shell:** `Standby.shouldSleep` treats a null speed as parked. With the adapter lost mid-drive and no touch for 5 minutes the
  clock covers the map at speed. The caller could pass the last known speed or the link state.

## Wave 2: everyday QA

The driver's daily car journeys, walked end to end through Meg's real controller and the app's own car host (`CarHost`, now one
class in `MegCar.kt` that CockpitApp registers, so the tests run the app's code), and through the real screens, vehicle hub and trips
file: `docs/teams/car-daily.md` lists them with their tests (`voice/android/CarDailyTest.kt`, `data/CarDailyStateTest.kt`,
`ui/car/CarDailyScreenTest.kt`). Every test below failed before its fix.

| What the driver met | Fix |
| --- | --- |
| "Filled thirty two point five litres for three thousand" was logged as **5 litres** with no price; "filled forty litres for four thousand" was not understood at all | `NumberWords`: spoken numbers become digits before the fill-up is read |
| "How much fuel", "petrol kitna hai", "kitna chalegi", "tyre pressure", "battery voltage", "is the engine hot", "any fault codes" went to the chat model (which had no tyre pressures, and nothing offline); "what's my fuel level", "what's my range" and "what's the tyre pressure" went to her *notes* | `MegCommand.CarQuery` answered on the unit from the same readings the screens show, in their units (pressure included) |
| "Umm hey Meg how's the car please" matched nothing | the hesitations speech recognition writes down ("umm", "uh", "hmm") are dropped like "hey Meg" |
| "Filled … (pause) … 30 litres for 3200": Meg answered "filled" alone | a fill-up said up to the fuel word keeps the microphone open (`Unfinished`) |
| With Demo data, "how's the car" said "Heads up: there are 3 fault codes" about the demo's invented codes | said as "3 demo fault codes, as on the Diagnostics screen", not as a problem |
| A fill-up Meg logged, or a trip the recorder saved, with Trips open stayed missing from it ("Logged 30 litres", and "No fill-ups logged yet" beside it); Standby's Last trip never changed after start-up | `StoreChanges`: every write bumps it, Trips, the Service panel and Standby re-read on it |
| The app killed mid-drive lost the whole trip (it lived in memory until it ended) | the trip so far is saved every 5 min under the id the finished trip replaces it with |
| A fill-up said without the odometer lost the one the Canbox sends | the Canbox odometer is kept with it, so mileage uses it |

### Touched outside my area (wave 2)

- `voice/core`: `CarTalk.kt` (car questions, number words, demo codes, tyres), new `NumberWords.kt`, `MegCommand.kt` (`CarQuery`,
  `CarTopic`), `Planner.kt` (one case and the pressure unit), `ActForms.kt` (`CarQuery` is the "car" form), `LocalGrammar.kt`
  (hesitation words), `Unfinished.kt` (fill-up openings); `voice/android/MegController.kt` (the pressure unit, one line).
- `MegCar.kt` (`CarHost`) and `CockpitApp.kt` (the host's car half delegates to it; Standby's last trip re-reads on `StoreChanges`).
- `data/VehicleRepository.kt` (one line: the trip checkpoint), `data/CockpitData.kt` (MemoryTripStore bumps `StoreChanges`).
- `voice/GrammarHijackTest.kt`: "how much fuel do I have left" and "is my tyre pressure okay" left the stays-chat corpus on
  purpose; a new test there asserts they are on-unit car questions. Decided with the lead's brief: what Meg says about the car
  must match the screen, and the chat had no tyre pressures at all.
- `voice/android/MegDailyTest.kt` (Meg's, merged this round): its fuel and range test expected those questions to go to the chat
  on purpose; it now asserts the on-unit answer (23 percent, 140 km, no chat) and that a question the grammar does not know still
  reaches the chat with the live readings.

### Requests to other teams (wave 2)

- **Meg (harness):** a chat reply with no command was spoken as it was ("Logged 25 litres." with nothing logged). Their 1c6dfea
  (ask again on a claim with no act) landed while this round ran; `CarDailyTest` keeps the fuel-log side of it (nothing stored).
- **Meg (grammar):** "drive screen" and "show me the car" open nothing; "reset trip" and "trip distance" go to the chat.
- ~~Cruise range vs Meg's range~~: done after the merge. Both read `FuelEstimate.range`: the fuel log's mileage when there is one
  (the app keeps `DriveExtras.logKmPerL` current on every fill-up), else the Cruise face's own estimate, and its unit line says
  which ("km · fuel log", "km · estimate"); Meg then says she needs fill-ups. Tests: `CarDailyTest` "Meg's range and the Cruise
  face's range are one figure from the fuel log", `CarDailyScreenTest` "the Cruise range says which mileage it is from".

## Drive tester's findings 10, 14, 17, 18 (docs/teams/findings/drive.md)

Each test is the tester's own, brought from claude/team-qa-drive (cd97f6f) into `daily/CarDriveWeekTest.kt` with its rig
(`daily/DriveWeekRig.kt`, unchanged). All four failed before the fix and pass after it.

| Finding | Fix | Test |
|---|---|---|
| 10. A double tap on "Save fill-up" logged the tank twice | the button takes one save per 2 s; a second tank that soon is the same tap bouncing | `aDoubleTapOnSaveLogsOneFillUp` |
| 14. Trip times stayed 24 h with the 12 h clock chosen (trip list, detail header, events, chart axis, Started/Arrived, fuel log, Home's Last trip tile) | `TripFmt.title/range/clockAt` and `HomeTiles.lastTrip` take the chosen `ClockFormat` | `tripTimesFollowTheTwelveHourClock` |
| 17. The demo at 08:15 listed today's 09:05 and 18:12 drives | `MockTripStore` leaves out any drive that has not ended by its "now" | `theDemoHistoryHasNoDriveFromLaterToday` |
| 18. Cockpit Lite's splash said "Starting vehicle services" | Lite says "Starting up"; the full app keeps the line | `theLiteSplashPromisesNoVehicleServices` |

Touched outside my area: `CockpitApp.kt` (one line: Home's Last trip tile gets the clock format) and `data/HomeLayout.kt`
(`HomeTiles.lastTrip` takes it, default 24 h).

Not verified: the 12 h times on a real unit's Trips screen (the chart's axis labels are 50 dp wide; "12:40" fits in the test,
not looked at on screen). The 2 s window was chosen, not measured on a forecourt.

## Parking review, service words, the stop fix, Lite's idling (b206add and after)

| What was wrong | Fix | Test |
|---|---|---|
| "Remember I parked on level 3", said on getting out, lost to the spot (stamped at the save, minutes later) | the spot is stamped with the trip's end (`Parking.saved`) | `CarDailyTest.theLevelSaidOnGettingOutIsStillTold` (architect) |
| "0 metres from here" after walking away: lastKnown() gave the spot itself | `ParkingHost.of` uses a fix no older than 2 min | `CarDailyTest.howFarIsFromWhereTheyAreNow` (architect, wired through `ParkingHost.of`) |
| A trip closed at the next start (power cut) left the spot of the drive before | restore() calls `onTripSaved`; a save over 15 min after the end ignores the fix and clears the spot | `TripCheckpointTest.aTripClosedAtTheNextStartDoesNotLeaveTheSpotOfTheTripBefore` (architect) |
| "Forget where I parked" with no screen said it was forgotten | through `withHost`: she says the app is closed | `CarDailyTest.forgottenIsOnlySaidWhenItIs` (architect) |
| "The oil change wasn't done last week" recorded one | wasn/weren/isn/hasn/haven/hadn/never refuse it | `ServiceWordsFindingsTest` (qa-monkey) |
| "Done on 5 March 2024" stored as 2026; "done in 2024" as today | the year said is kept; a year alone is asked about | `ServiceWordsFindingsTest`, `ServiceDateTalkTest` |
| "Insurance renewed for one year" was asked about as a date | a length of cover is no date: noted today | `ServiceDateTalkTest` |
| With an OBD adapter nothing held the GPS, so the spot was mostly missing | `StopFix`: a trip open and the car standing, the GPS is held up to 60 s for one fix (≤ 10 s old), kept until it moves | `StopFixTest` |
| qa-drive 25: Lite on the phone, walked 440 m to the office: "where did I park" gave the office (walking keeps the trip going) | `DrivingFix`: the spot is the last position seen at driving speed (> 10 km/h) in the trip, then a fresh fix, then the stop fix | `ParkingDriveRulesTest` (qa-drive, wired to the app's rule) |
| qa-drive 26: parked in a basement, the spot was deleted every time (the ramp fix is 3 min old at the save) | the same: the ramp is the last position seen driving | `ParkingDriveRulesTest` |
| Lite lost up to 20 points for idling it cannot know about (no rpm) | a trip with no rpm at all counts no idling | `LiteIdleScoreTest` |

Not verified: the stop fix on a unit (time to a fix in a car park, the hold's battery cost); the CockpitCore wiring of it is not under a test.

## Backlog 7: over your speed, and time for a break

- **Rule** (`data/DriveReminders.kt`, pure, elapsed clock given in): "You're over 100." after 5 s above the limit, once per episode;
  again only after 5 km/h under and 5 minutes. A jump no car makes (30 km/h a second) is no reading unless the next agrees, so a
  single spike says nothing. "Two hours of driving. A chai stop would do you good." once per 2 h (or 3 h) of driving; a stop of
  10 min starts it again. A tunnel (no reading) neither ends nor starts an episode. Held while quiet; said after if still true.
- **Voice** (`CarWatch.reminders`): the car-alert path (Meg over other apps, a notification with no screen). Speed only from a real
  source with the link up (the adapter, or the GPS in Lite); never the simulator. Quiet = Meg busy or a call (`voice.free`), Cockpit's
  own direction being said or said in the last 10 s (the audio arbiter), or Google Maps' next turn within 150 m (its notification).
  "Car alerts" off leaves both on: each has its own Off in Settings > Driving (night M22). A drive cut by a restart keeps its time (`VehicleHub.resumedDriveMs`, from the trip checkpoint).
  Speeds said in the driver's unit (round mph).
- `Built.DRIVING` lists both rows (same commit), so their voice phrases are live.
- A restart does not repeat the break: the driving time at which it was said goes into the trip checkpoint (an optional `break` row;
  older files read as not said) and comes back with the drive (`VehicleHub.breakSaidMs`, `resumedBreakSaidMs`). After a restart
  it waits until the car has moved a minute, so it is never the greeting. Said at 2 h, engine off 5 min, on again: silent until 4 h.
- Tests: `DriveRemindersTest` (17, the storm included: spikes, tunnels, midnight, clock jumps, a random 20 000-tick storm),
  `CarWatchRemindersTest` (6: over the music, Lite in mph, never the simulator, alerts off, a spoken direction, a restart),
  `CarRemindersDailyTest` (the real shell: Lite told from GPS fixes; the full app's simulator never reminds), `DriveReminderWordsTest`.
- Looked at: Settings > Driving rendered at 1280x800 and on the S24 (2340x1080): four rows, chips in line, help lines clear of them.

Not verified: on a unit or in a car. A spoken direction is seen by polling the arbiter once a second (a line under a second could be
missed; the 10 s after it are then not held). Google Maps' distance is read from its notification text; formats other than
"m/km/ft/mi" count as not near. With no screen hosting Meg the notification goes out even during a call (as other car alerts do).
"Remind me when I go over 80" reaches nothing yet (team meg takes it); "speed reminder 100", "break reminder off" do.

## qa-drive round 4: 35, 36, 44

- **35, 36:** one check, `source/TurnNear.kt`: our own map's next turn (`OpenMaps.running`, never starting the map engine) or Google
  Maps' (its notification), within 150 m, directions muted or not. Used by the car alerts, the speed and break reminders (CarWatch)
  and Meg's timed reminders (`MegController.kt:218`, the one line team meg left to car). Tests (qa-drive's): `DriveWeekFourTest`
  `aReminderWaitsForTheTurnOnOurMap`, `...InLite`, `overTheSpeedWaitsForTheTurnOnOurMap`, and their controls far from the turn; the
  same on the S24 (`DriveWeekFourPhoneTest`).
- **44:** gone with cd692d1 (the break said is kept with the trip checkpoint). Its test resumed without what was said, the old rule;
  it now passes `first.breakSaidAtMs` as the checkpoint does, and stays green.


## qa-drive round 5: 52

- A turn holds a line only while the car moves at 5 km/h or more, by the best speed there is (the adapter's, else the GPS's:
  Lite and the Google Maps path alike), and at most 60 s whatever happens: with no speed known, or a safety line overdue behind a
  queue of lights. `data/TurnHold.kt` (pure, one per caller: car alerts, speed and break reminders, Meg's timed reminders),
  `TurnWatch.kt` (the distance from `source/TurnNear.kt` with `SpeedFeed`). Tests: `TurnHoldTest`, qa-drive's
  `aReminderDueWhileStandingAtTheStopIsSaidThere` (unit and S24), round 4's turn tests still green.

## Round 3: the odometer in the fuel form

- **Why:** Lite records no drive with the app closed, so a mileage from the trips alone comes out too low.
- **Form** (`FuelPanel`, third row): optional. Left out it shows a dash and the fill saves as today. The first tap takes it to the
  Canbox's reading (else the last fill's); then 10 km, or 10 mi in miles, a tap; "Leave out" clears it.
- **One rule** (`data/FuelLog.kt` `OdoRule`) for the form and Meg: 100 to 1,999,999 km (CarTalk's range now reads it), never below
  the last fill's reading, a jump of more than 10,000 km asked about. The form: lower is refused in words under the rows and nothing
  in the form is lost; a jump asks "30,000 km since the last fill-up? Tap Save again to keep it." By voice (`CarHost.logFuel`) a
  reading said lower or too far ahead is refused (Meg says the fuel log could not take it); a Canbox reading the rule refuses is
  left off and the fill kept.
- **Mileage:** a pair of fills that both have an odometer uses it; otherwise that pair uses the trips, as before. The Mileage label
  says which: "Mileage · odometer", "· trips" or "· odometer + trips".
- Tests: `FuelOdometerTest` (7), `FuelOdometerScreenTest` (3, by touch), `CarDailyTest` (+2, by voice). Looked at the panel at
  1280x800 with a refusal and on the S24.
- Touched outside the fuel panel: `TripsScreen.kt` (the FuelPanel call: the odometer passed to the store, one param for the
  Canbox's reading) and `CockpitApp.kt` (one line: that reading).

- **The number itself:** tapping the odometer's figure opens a number pad in place of the form, inside the fuel panel (no system
  keyboard, no dialog: nothing covers the screen or Meg). Large keys (96 x 64), the driver's distance unit, 7 digits at most, a
  back key, a check key; Cancel and Leave out beside the figure. It starts from the figure shown (or the last reading); the 10 km
  steps stay for fine tuning; OdoRule decides on Save, the first reading ever too. With nowhere to start, the line under the rows
  says "Tap the odometer to type it, or say it to Meg".
- **Voice:** `MegCarHost.logFuel` returns `FuelLogged` (Saved, NotSaved, OdoRefused(check)) instead of a Boolean, so Meg can say
  why once team meg adds the words; today she still says the generic fuel-log line.
- Tests: `FuelOdometerLiteTest` (Lite, empty fuel log, through the real shell: the first fill and the second typed on the pad, then
  "Mileage · odometer" 15.0; lower refused in words, Leave out one tap), the same on the S24 (`FuelOdometerLitePhoneTest`), and the
  pad's keys in `FuelOdometerTest`. The pad looked at in a render at 1280x800.

Not verified: on a unit. Meg's refusal is still the generic fuel-log failure line and she cannot ask about a jump: the reason is in
`FuelLogged`, the words are team meg's.

## The speed reminder takes the number said

- `DrivingChoices.speedLimits(u)`: every limit the driver may set, as stored km/h: every 10 from 40 to 140 km/h, or every 5 from
  25 to 85 mph (stored as their km/h, read back as the same mph). The one list: `cleanSpeed` (so `sanitized`, old, damaged and
  copied files) keeps any of them and sends anything else to Off; team meg's PrefTalk is to read it too.
- Settings > Driving keeps its five chips; a limit that is not one (90) takes the nearest chip's place, chosen (`speedChips`).
- Tests: `SpeedLimitsTest` (5, the page at 1280x800) and `SpeedLimitsPhoneTest` (the same on the S24's window).

## qa-drive round 6: 58, 59, 60 and the pad

- **58:** the demo's Canbox reading is never written: not with a fill said to Meg, not as the form's start, not with a service
  marked done by voice or by touch (`MegCar.realOdo`, used by CarHost and CockpitApp). The demo's invented fills are no reference
  for the rule either. My own older `CarDailyTest` asserted the demo's reading on an oil change: it now uses a real Canbox.
- **59:** `OdoRule.before` gives the last reading, the fuel logged since (this fill's litres too) and whether that reading looked
  wrong; more km than that fuel could drive (100 km/L) is asked about, not only 10,000 km.
- **60:** a pair no tank could drive is left out of the mileage on its own. Below a last reading that itself looked wrong is asked
  about ("The last 58,290 km looked wrong. Tap Save again to keep this one."), so a right one wins; below a right one is refused
  with the way out: "Below the last 52,840 km. Wrong? Delete last and log it again."
- **Pad:** the first digit replaces the reading it opened with, back edits it; one card over both while it is open, so no border
  runs through the keys (the keys stay where qa-drive's tests tap them). Looked at in the real Trips screen, unit and S24.
- Tests: qa-drive's `aReadingNoTankCouldDriveIsAskedAbout`, `theDemosOdometerIsNotWrittenIntoTheDriversFillUps`,
  `one mistyped reading does not take the mileage away for months`, `megCalledWithThePadOpenLeavesTheFigure` (unit and S24),
  `FuelOdometerTest` +4, `CarDailyTest` +1. Their tests untouched.


## qa-monkey round 5: 25 to 28 (the pad)

- **25:** the pad keeps the unit its digits were typed in: "switch to miles" with it open changes no figure.
- **26:** in miles, a reading whose shown figure is the last fill-up's is that reading (the rounding lost up to a kilometre).
- **27:** `FuelPanel`'s `onSave` says whether the fill was stored; refused (the clock reads 1970), the form keeps all that was typed.
- **28:** each key adds to the digits as they are now, not as the last frame drew them.
- Tests: qa-monkey's `OdoPadFindingsTest` (25, 26, 28 green; 27 runs only with the clock before 2024 and is skipped here), and
  `FuelOdometerScreenTest` "a fill-up the app refuses keeps what was typed" for 27 with any clock.
