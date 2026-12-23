# Everyday drive: what a week with the app turned up

Rounds 1 and 2, 22 Dec, on the lead branch at `f52e47a`; round 3 at `11cbb6b`; round 4 at `23a8789`; round 5 at `8e19c29`; round 6 at `a62df1b`. Every numbered finding has a test that failed for that reason when it was written, run through the real
MainActivity unless it says otherwise. Round 3 says which are fixed since. Nothing here has run on the head unit, on the S24 or with a real adapter.

- Round 1 findings: `daily/DriveWeekTest` (14) and `daily/DriveWeekMusicTest` (4), all 18 failing then.
- Controls: `daily/DriveWeekControlTest` (4), all passing. The same journeys with the one thing changed that the finding is about.
- The rig (`daily/DriveWeekRig`) puts a finished route or an arrival into `OpenNav` by reflection, as the router's answer would, because
  a test has no router. Following the route, the GPS and the screens are the app's own.
- Paths are under `app/src/main/java/dev/kuntal/cockpit/`. "Lite" is Cockpit Lite, "both" is the full app and Lite.

## Ranked by how much it hurts

### On the road: the driver is misled or loses the route

| # | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|
| 1 | Navigating with the standby clock set to 5 min, no hand on the screen. Both | The next turn stays up. Settings says "Only while parked" | The clock covers the map and the turn at 40 km/h by GPS with no adapter answering. By the code, five minutes standing in a jam does the same with an adapter | `CockpitApp.kt:345`: `busy` does not count a route, and the speed is the adapter's only (the line above it) | `standbyNeverCoversARouteBeingGuided` |
| 2 | The unit loses power mid-drive and boots to Home. Both | The drive goes on, or is offered. `OpenNav`'s own comment promises it | Nothing: no guidance, no voice, no GPS and no word of it, until the driver opens Maps | `CockpitApp.kt:282`: `OpenMaps` is built only when the split screen or Meg first asks, and only then does `OpenNav.kt:68` resume | `afterAPowerCutTheDriveGoesOnByItself` |
| 3 | A tunnel while navigating. Both | "GPS lost", or the distance marked as old | "1.3 km, turn left" stays as if live, 40 s later | `ui/screens/SplitScreen.kt:386` notes only a fix that never came. `LocationFeed.fix` keeps the last one for ever, and `GeoFix` has no age | `inATunnelTheMapSaysThePositionIsOld` |
| 4 | Parked near the destination without End, back three hours later. Both | The old route is gone. A restart already forgets it after two hours | The GPS was held for the three hours. By the code the route is also still guided on return (the test stops at the GPS) | `source/OpenNav.kt`: only `stop()` or an arrival ends a route; `RESUME_MS` counts only at a restart | `aRouteLeftOpenIsNotStillGuidedHoursLater` |

### Dead ends and wrong statements

| # | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|
| 5 | Location refused twice, app opened again, tap "Tap to allow location". Lite; the map's Allow button in both uses the same function | Android's settings page, or a word on what to do | The first tap does nothing visible. By the code the second does nothing either | `CockpitApp.kt:272`: refusals are counted in memory, from 0 at every start | `locationRefusedForGoodTheTapStillLeadsSomewhere` |
| 6 | First morning: a song plays, notification access not given yet. Both | "Allow music access", as Media and the split screen say | Home says "Nothing playing" | `ui/screens/HomeScreen.kt:382`: Home never reads `accessNeeded` | `withoutAccessHomeDoesNotSayNothingIsPlaying` (Lite) |
| 7 | On the way to Toit, a look at Home. Both | The route, or at least its name | The Maps tile asks "Where to?" | `data/HomeContent.kt:53`: fixed words | `homeKnowsThatARouteIsRunning` |
| 8 | Parked in a basement, tapping "Where to?". Both | The keyboard | "Pull over to type", ten minutes after parking, because the last fix before the ramp was at 25 km/h | `ui/screens/SplitMapParts.kt:174`: the speed of a fix of any age | `parkedUndergroundTheSearchCanBeTyped` |
| 9 | First fuel stop: 30 L logged. Lite's Home, and the Mileage tile in the full app | "1 fill-up, the next one gives the mileage" | "No fill-ups yet, log one in Trips" | `data/HomeLayout.kt:150`: no mileage is taken for no fills | `theFirstFillUpIsNotNoFillUps` (Lite) |
| 10 | Two quick taps on "Save fill-up". Both | One entry | Two entries, which also spoils the mileage | `ui/screens/FuelPanel.kt:75` and `TripsScreen.kt:148`: no guard against a second tap | `aDoubleTapOnSaveLogsOneFillUp` |
| 11 | "Open YouTube Music" on the split screen. Both | YouTube Music | Android's default music app is asked for. The Media screen already does this right | `CockpitApp.kt:647`: `launch("media")` | `openYouTubeMusicOpensYouTubeMusic` |
| 12 | Only approximate location allowed. Lite | "Allow precise location" | "Finding GPS, it needs a clear view of the sky", which no sky will help | `GpsWaiting.kt:20` with `LocationFeed.allowed`: approximate counts as allowed | `approximateLocationOnlyIsNotTheSkysFault` |
| 13 | Arrived in a basement, phone in the pocket. Both | The GPS rests | Still held half an hour later. It ends at the next fix, which may not come down there | `source/OpenNav.kt:153`: the 60 s of "You have arrived" are only checked when a fix comes | `afterArrivingUndergroundTheGpsRests` |

### Small, but seen every day

| # | Journey step | What happened | Cause | Test |
|---|---|---|---|---|
| 14 | 12 h clock chosen, looking at Trips. Both | Every trip time is still 24 h ("18:12 – 18:52"). Home's Last trip tile and the fuel log use the same function | `data/Trips.kt:52`, `:56`, `:62`: `Fmt.clock` without the format | `tripTimesFollowTheTwelveHourClock` |
| 15 | A passenger plays Spotify. Both | The split screen's player is headed "YouTube Music" | `ui/screens/SplitMusic.kt:43` | `theSplitScreenNamesThePlayerThatPlays` |
| 16 | Live radio on the split screen. Both | "0:00" and "0:00", where Home and Media say "Live" | `ui/screens/SplitMusic.kt:82` | `aLiveStationOnTheSplitScreenHasNoLength` |
| 17 | The demo at 08:15 | Its history lists drives from 09:05 and 18:12 today. Standby's last trip comes from the same list | `data/Trips.kt:83` | `theDemoHistoryHasNoDriveFromLaterToday` (the store alone) |
| 18 | Start of Cockpit Lite | The splash says "Starting vehicle services", which Lite has none of | `ui/screens/StandbyScreen.kt:235` | `theLiteSplashPromisesNoVehicleServices` |

## Seen or read, without a test

- **No speed on the map screen.** While navigating, neither app shows the car's speed anywhere. One for the PM.
- **The GPS dot in Lite stays lit in a tunnel** for up to three minutes, while the speed is a dash: by the code (`GpsSpeed.LOST_MS`,
  `Shell.kt` `LinkRow`), and lit in the picture taken 45 s after the last fix.
- **Trip A and the trip lose the length of a tunnel**: no distance is added across a gap of more than 5 s (`TripTracker.MAX_GAP_MS`). Read only.
- **Lite's drive score takes points for "idling" with the engine off.** With no rpm every stop counts, and the tip says "Switch off on
  long stops" to a driver who did (`DriveScore.kt`, `HabitCounter`). Read only.
- **Waiting cards**: the text is left-aligned under a centred title ("Nothing to show"). One for the designer.
- **Lite's Home shows Trip A's distance twice**, in the header and in its card.

## Round 2: a call, the adapter, no network, the first start, a commute by voice

Test class: `daily/DriveWeekRoundTwoTest`, 10 tests: 5 fail, one per finding below, and 5 pass. Ranked by how much they hurt.

| # | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|
| 19 | After the last turn, 650 m still to go. Both | "Your destination is ahead" | The turn card says "650 m, You have arrived" for the whole last stretch. The voice gets this right (`NavPrompts.say`) | `data/Route.kt:184` words the last step so when the router names no side of the road, and `ui/screens/SplitScreen.kt` `GuideTurn` shows it as it is | `afterTheLastTurnTheCardDoesNotSayYouHaveArrived` |
| 20 | On a hands-free call, a tap on "Set destination". Both | "I can't listen during a call", or the button greyed out | Nothing at all. By the code the Meg button in the status bar is as dead | `voice/android/MegController.kt` `begin()` returns without a word during a call. Right for "Hey Meg", not for a tap | `duringACallSetDestinationSaysWhyNothingHappens` |
| 21 | The microphone was refused at the start; the driver taps Meg. Lite tested, same code in both | The question, or Android's settings page | She says "Allow it once on the screen", and there is nothing on the screen to allow it with | `voice/core/Replies.kt:168`; only `MainActivity.startMeg` ever asks, at a start | `microphoneRefusedMegSaysAllowItOnTheScreenAndTheScreenOffersIt` |
| 22 | The adapter drops at 60 km/h. Full app | "Reconnecting" | Home says "No data, tap to connect the OBD adapter" while Cockpit is already reconnecting by itself. The Drive screen shows dashes and no word, only the amber OBD dot | `ui/screens/HomeScreen.kt` `EngineColumn`: one text for never connected and for dropped | `whenTheAdapterDropsHomeSaysItIsReconnecting` |
| 23 | "Play something", "kuch gaana bajao". Both | As "play some music" | Not in her grammar, so they go to the chat: with no network nothing plays | `voice/core/LocalGrammar.kt` | `playSomethingIsUnderstoodWithoutTheChat` (the grammar alone) |

What passed:

- **The commute by voice** (`aCommuteByVoiceAlone`, full app): "take me home" routes on the map, "play some music" reaches the paused player, "open
  YouTube" and "close YouTube" go there and back with the route still up, "brightness kam karo" dims, "go back" goes Home with the
  route still running, "stop navigation" ends it. The words are injected as if heard; no microphone or recogniser took part.
- **Off the route with no network**: "No signal: following the last route", then a new route by itself once the network is back.
- **The adapter coming back**: the speed returns without a tap. The adapter is a stand-in on the loopback, over the Wi-Fi source, so the
  Bluetooth socket itself is not covered.
- **The turn card during a call** keeps following the car. The control for 20, the same tap with no call, opens Meg.

Seen or read, without a test:

- With nothing playing and no session, "play some music" is answered "Playing." The code counts on Android waking the last player
  (`data/MediaSource.kt` `reaches`); when none wakes, she has claimed a song that is not there. One for qa-voice.
- A nine-hour night drive in Lite reads well on Home, Trips and Standby. Only a single trip over 1,000 km runs its "km" into the average.

## Round 3: the fixes checked, and a week with only what is new

On the lead branch at `11cbb6b`, 23 Dec.

### Findings 1 to 23

22 of 23 are confirmed fixed: their tests, unchanged, pass on the new base. **12 is reopened**: with only approximate location allowed, Lite's
Home still says "Finding GPS, it needs a clear view of the sky" (`approximateLocationOnlyIsNotTheSkysFault`). Ready to drive says it right
("Only approximate: the map can't follow the car"); `GpsWaiting.kt` `gpsWait` does not know the case.

`aCommuteByVoiceAlone` failed first because "take me home" now wants Home saved on the map and says how. That is a deliberate change, so
the test saves Home first, and passes.

### New findings

Tests: `daily/DriveWeekThreeTest` (through the app) and `data/DriveWeekThreeRulesTest` (the app's own hub, recorder, GPS source and rules on a virtual
clock, joined the way `CockpitCore` joins them). Ranked by how much they hurt.

| # | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|
| 24 | Settings > About > Save a copy, on a unit without Android's file picker | A line that says so, as Trips' export has | `ActivityNotFoundException`: the launcher stops. "Open" makes the same unguarded call | `ui/screens/CopyRows.kt`: `save.launch`, `open.launch` with no catch; `CockpitApp.kt` `exportTrips` has one | `aUnitWithNoFilePickerSaysSoInsteadOfStopping` |
| 25 | Lite on the phone: park, walk 440 m to the office, "where did I park?" | Where the car stands | Where the phone was when the trip was saved: 444 m off. Walking is over 3 km/h, so the trip goes on until the driver sits down | `CockpitViewModel.kt` `onTripSaved` takes the position at the save, not at the last stop | `the phone walked to the office does not move the car` |
| 26 | Park in a basement, "where did I park?". Lite | The ramp, the last place seen | The spot is deleted. With no fix a trip ends after 3 min, and a fix older than 2 min is refused, so this happens every time | `data/GpsSpeed.kt` `LOST_MS` against `data/Parking.kt` `MAX_FIX_AGE_MS` | `parked in a basement the spot is the ramp, not forgotten` |
| 27 | A copy from the old phone with last month's "locker code is 42", on a unit told "57" today | 57 stays | 57 is gone, 42 stands | `CockpitCopyIo.kt` `bringIn` adds notes with `memos.add`, which replaces any note on the subject whatever its age | `anOlderNoteFromThePhoneDoesNotReplaceTheUnitsNewerOne` |
| 28 | Start-up volume 8, Cockpit killed behind Maps on the highway and started again | The music stays where the driver put it | Turned down mid-drive, from 12 to 4 of 15 | `MusicVolume.kt` `StartVolumeOnce` is per process; the splash already goes by `BOOT_COUNT` (`MainActivity.splashDue`) | `theStartUpVolumeDoesNotTurnTheMusicDownMidDrive` |
| 29 | The usual late trip: she offers at 23:57, the driver says yes at 23:58, and it is 00:01 | Silence | The same trip can be offered again on the way: "not driven today" and "offered today" both go by the date. Needs the first five minutes of the drive to cross midnight | `data/MegMemory.kt` `RoutineFinder.suggest`; `MegRoutines.kt` `OfferedToday` | `a trip begun at 23 58 is not offered again at 00 01` (the rule alone) |
| 30 | Ready to drive with Android's location switch off for the whole unit | "Location is off", and the way to switch it on | "OK: the map follows the car" | `ReadyAccess.kt` `location()` looks at the permission only; `LocationFeed.enabled` knows | `readyDoesNotCallLocationOkWhileItIsSwitchedOff` |
| 31 | Microphone refused for good at the start-ups, then "Allow" on Ready to drive | Android's settings page | The first tap does nothing; the second works | `MainActivity.startMeg` asks without `ReadyAccess.markAsked` | `readyAllowLeadsSomewhereAfterTheStartsOwnQuestionWasRefusedForGood` |
| 32 | Louder with speed on, pulling away on the map | The music rises, nothing else | The volume card pops up at each step nobody asked for, three times to 100 km/h | `ui/shell/OverlayHost.kt:149` shows every level change | `louderDoesItWithoutAVolumeCardOverTheMap` |
| 33 | A copy with five recent places, on a unit that has five | A true count | "Added 5 places", none of them on the map | `CockpitCopyIo.kt` `MAX_RECENTS` is 12, `OpenNav.kt` `RECENTS` is 5 | `placesSaidToBeAddedAreOnTheMap` |

### What passed

- **The first day**, full app and Lite: Home's "things to set up" opens Ready to drive, both count the same, and the line goes once the
  microphone and location are allowed.
- **Louder with speed**: up at 100 km/h, still in a call, back to the driver's own level at a standstill, and right again after a restart.
- **The copy**: 40 notes come in, and a second tap on Add loses and doubles none of them.
- **Where did I park**: "40 minutes ago, 330 metres from here", and forgotten when asked. The spot was put in place by the test.
- **A drive from 23:50 to 00:20** is one drive in the Week totals, with both times right.
- **23:57 the night before** still counts for tonight's usual trip.

### Seen, without a test

- **A second tap on Add makes the page say the wrong count** ("Added 4 notes" for 40, or "Added nothing but the settings"). Both taps run
  at once and share one scratch folder (`CockpitCopyIo.kt` `withScratch`). It depends on timing, so it has no test: in 30 forced races
  the notes were always right and the later count was always wrong.
- On About, the help lines under "Save a copy" and "Bring a copy in" take two lines in a one-line row and run into the divider.
- Lite's Home on a unit without YouTube Music, Maps, YouTube and WhatsApp has four of its five shortcuts reading "Not installed" on day one.
- "2 hard stops cost 1 points."
- By the code, while the "Hey Meg" model downloads, Home counts it as a thing to set up and Ready to drive does not.
- **Hearing**: the row shows and says "Best needs an ElevenLabs key in the build", which is true of the test build. Best itself was not tried.

## Round 4: reminders, stops, kept areas, traffic and learned times on one day

23 Dec, on `23a8789`. The daily package and the round 3 rules ran first: 192 tests, none failing. So 12 and 24 to 33 are fixed as far
as their tests show. The new tests are `source/DriveWeekFourRulesTest` (12: 9 failing, 3 controls) and `daily/DriveWeekFourTest` (12: 7
failing, 5 controls), the second also at the S24's window (`DriveWeekFourPhoneTest`, the same 7 failing).

### New findings, by how much they hurt

| # | Team | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|---|
| 34 | maps, with media | A route on a unit with no text-to-speech engine, or one that fails to start. Both | The direction is not heard; everything else is | The first direction counts as "speaking" for ever. Meg's sentences wait behind it, the audio focus stays held (so the music stays lowered), and by the code the speed and break reminders stay quiet too. Not new, but now it takes the reminders with it | `source/NavVoice.kt:131`: when the engine fails, the waiting line is dropped and the arbiter is never told it is done | `aDirectionThatCannotBeSaidDoesNotSilenceMegAndTheMusic` |
| 35 | meg | "Remind me to call Rahul" comes due about 100 m before a turn on our map. Both | It waits until the turn is done | Said over the turn | `voice/android/MegController.kt:218`: "free" is only no talk and no call; no turn, ours or Google's, is asked about | `aReminderWaitsForTheTurnOnOurMap`, `...InLite` |
| 36 | car | Over the chosen speed, close to a turn on our map, directions muted. Seen in Lite, the same code in both | It waits, as it does near a Google Maps turn | "You're over 60." With the directions on, only the 10 s after a spoken one are quiet. By the code the break reminder does the same | `CockpitViewModel.kt:118`: `turnNear` reads Google Maps' notification only, never `OpenNav` | `overTheSpeedWaitsForTheTurnOnOurMap` |
| 37 | meg | A reminder is set for later. Both | The file is written when the list changes | The whole file is written again every 15 s, on the main thread, and not through a temporary file. An engine cut in the middle of a write can leave it cut short; that loss was not reproduced | `voice/android/MegReminders.kt:105` tidies at every look and `:42` always writes. `TextFiles.write`, which drive times use, is the safe way | `aReminderForLaterIsNotWrittenAgainEveryFifteenSeconds` |
| 38 | home, with maps | The evening commute: 40 min for the router's 20, twelve red lights of a minute each, no stop. Both | Learned from: this is the delay the feature is for | Thrown away. Over 10 min, or a quarter of the drive, standing still in all is taken for a tea stop, so mostly the easy evenings are learned and the time stays too hopeful | `source/TripLog.kt:42` adds up every standstill; `data/DriveTimes.kt:56` judges the sum. The longest single one would tell a stop from traffic. `DriveTimesTest` fixes the rule for one long stop, which can stay | `aDriveThroughRedLightsIsLearnedFrom` |
| 39 | meg | The unit stood for a day; "what are my reminders?", then Meg's notes page. Both | "Missed", with its day | She says "8:10 pm in -1 days, call Rahul". The page says it is "said while Cockpit is open, or when it next starts", which will not happen | `voice/core/ReminderTalk.kt:313` has no past; `ui/screens/MegSettings.kt:290` never looks at `missed` | `aMissedReminderIsReadOutAsMissed`, `theNotesPageSaysAReminderWasMissed` |
| 40 | maps | Engine off with a petrol stop on the way; the unit wakes with its clock not set, and starts once more with it right. Both | The drive and its stop | The drive is kept, on purpose. The stop is gone | `source/OpenNav.kt:107`: with nothing resumed, the empty list is written over the stored stops | `aStartWithTheClockNotSetKeepsTheStopsWithTheDestination` |
| 41 | maps | A kept area "Paused: waiting for Wi-Fi", on mobile data, tap Resume. Both | The size and a yes first, as "Keep this area" does | It downloads at once on mobile data | `data/OfflineKeeper.kt:78` resumes whatever the connection | `resumeOnMobileDataAsksFirst` |
| 42 | maps | "Add a petrol pump", then "coffee" before the first route is there. Both | Two answers | Both stops are on the list; the first is never answered, so whoever waits for it waits on. If the route then fails, by the code only the second comes off | `source/TripStops.kt:55`: one `pending`, written over | `twoStopsAskedForQuicklyAreBothAnswered` |
| 43 | maps | A stop taken off while its route is still coming. Matters more with the touch part. Both | No word of it, or "removed" | "Added", for a stop that is not on the route | `source/TripStops.kt:61`: `remove` leaves `pending` | `aStopTakenOffBeforeItsRouteCameIsNotSaidToBeAdded` |
| 44 | car | The break said at 2 h, a petrol stop with the unit off for a few minutes at 2 h 10. Both | The next at 4 h | "Two hours of driving" again as soon as the car moves | `data/DriveReminders.kt:84`: the time is carried over a restart, what was said is not | `theBreakSaidBeforeAPetrolStopIsNotSaidAgainAfterIt` |
| 45 | maps | A download stopped by a full storage; room is made; Settings > Maps. Both | Resume | Only Delete. By the code a restart does pick it up | `ui/screens/OfflineMapsUi.kt:135`: Resume for Paused and Failed only | `anAreaStoppedByAFullStorageCanGoOn` |
| 46 | maps | Six areas kept. Both | All can be seen and deleted, or "1 more" | The sixth is not shown and nothing says so | `ui/screens/OfflineMapsUi.kt:98` | `everyKeptAreaCanBeSeenAndDeleted` |
| 47 | meg | A reminder for the day after tomorrow on the notes page. Both | Its day | Only "8:12 pm", as if today | `ui/screens/MegSettings.kt:290` | `theNotesPageSaysWhichDay` |

"Both" is by the code unless the test's name says Lite: the rule tests know no build, and the pages were tested in the full app.

### What passed

- Engine off with a reminder, a petrol stop and a download pending, on again: the reminder is said with the time it was for, the stop is
  still on the list and the download goes on. Full app and Lite, unit and S24. The three were put in their stores, with a fake map store.
- A reminder due in a call waits and is said once after it. A reminder and "over your speed" far from a turn are said.
- An area paused for Wi-Fi goes on by itself on Wi-Fi.

### Seen or read, without a test

- With a reminder and no note, the notes page still says "Nothing yet" under the reminder.
- The traffic button is a bare globe; its words are only in the description for screen readers.
- By the code, "in 20 minutes" said while the unit's clock still reads 1970 counts as missed, unsaid, once the clock is right.
- By the code, "You have reached the stop" (`StopNote.Reached`) is set but nothing shows or says it yet. The touch part may bring it.
- Pictures looked at: notes, Maps, Driving, the "Keep this area" question, guiding with "from your drives", day and night, unit and S24. No
  text ran out of its box; a long reminder ends in dots. The pictures never caught the reminder card itself.
- Not tried: Google's traffic beside a guided drive with a reminder due, a real download, a real speech engine, the stops' touch part.

## Round 5: stops by touch and voice, the kept route, no signal

23 Dec, on `8e19c29`. First the daily package and all drive-week tests: 233 run, 4 failing, which are 34, 40, 42 and 43, still open. 35 to
39, 41 and 44 to 47 are fixed as far as their tests show. New tests: `source/DriveWeekFiveRulesTest` (7: 4 failing, 3 controls) and
`daily/DriveWeekFiveTest` (6: 4 failing, 2 controls), the second also at the S24's window with the same result. The router is a fake
(`daily/FakeRoads`), one leg per stop as OSRM answers.

### New findings, by how much they hurt

| # | Team | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|---|
| 48 | meg | Toit picked by touch, our map guiding; "add a petrol pump". Full app and Lite | The pump is added | "There's no trip running. Tell me where to go first." By the code the same after a restart, and "find a petrol pump" only lists places | `voice/android/MegKnows.kt:28`: she knows only trips she started herself; `voice/core/Planner.kt:200` asks nothing else | `addAPetrolPumpWorksOnATripPickedByTouch`, `...InLite` |
| 49 | maps | A stop taken off by its cross with no signal; signal comes back two minutes later. Also with an engine off and on in between | The route leaves it out as soon as there is signal | The chip is gone, but the car is guided through the stop to the end. The router is not asked again while the car is on the line, and nothing says so | `source/TripStops.kt:61` asks once; `source/OpenNav.kt:253` forgets the miss at the next fix on the route; `source/OpenNav.kt:110` takes the kept route without comparing its stops | `aStopTakenOffWithNoSignalIsOffTheRouteOnceThereIsOne`, `aStopTakenOffWithNoSignalStaysOffAfterARestartWithSignal` |
| 50 | maps | Engine off while the route through a new stop is on its way, then on | The stop's chip and a route through it | The chip is there; the route goes past the stop, and is not asked for again. By the code the stop can then never be "reached" either | `source/OpenNav.kt:110`, the same missing comparison as 49 | `aStopStillPendingAtTheEngineOffIsOnTheRouteAfterwards` |
| 51 | maps | Coming up to the petrol stop, Toit still 2.4 km away | "HP Petrol is ahead" | "In 500 metres, your destination is ahead, then head along MG Road", and again at 160 m | `data/NavPrompts.kt:120`: every arrival step is taken for the destination | `onTheWayToAStopNothingSaysTheDestinationIsAhead` |
| 52 | car, with meg | A reminder comes due while the car stands at the pump, or within 150 m of any turn (the test: five minutes). In Lite, the same code in both | Said: nobody is turning | Not a word for as long as the car stands. With the engine then switched off it waits for the next start. By the code the car alerts wait in the same way | `source/TurnNear.kt:16`: distance only, never whether the car moves | `aReminderDueWhileStandingAtTheStopIsSaidThere` |
| 53 | meg | "Remove the stop" with none left | "There's no stop on the route" | "Taking a stop off our route isn't ready yet; Google Maps can" | `voice/core/Replies.kt:115`: written before stops were built | `removeTheStopWithNoneLeftSaysThereIsNone` |

### What passed

- A stop asked for with no signal: the answer is "not searched", and the drive goes on unchanged.
- End while a stop is pending: the drive ends, no stop is left, and a restart stays idle.
- A new destination with a stop on: the stop is gone, also after a restart.
- The cross on a chip takes the stop off and the drive goes on (Lite). A pump added by voice to a trip she started is named and added.

### Seen, and not tried

- Pictures looked at, day and night, unit and S24: three stops with "GPS signal lost", a reminder over the trip bar, Meg's notes with a missed
  reminder and "Cancel all reminders", Settings > Maps. Nothing was cut off except a long stop name, which ends in dots. While a
  reminder is shown it covers the speed and End. "Nothing yet" still stands under the reminders.
- Not tried: Google's traffic beside a guided drive with a reminder due, tapping "Forget" and "Cancel all reminders" (other tests do the
  first), whether "X reached. On to Y." is heard whole, a real router, a real speech engine.

## Round 6: a new owner's days, a move, and an old install that updates

23 Dec, on `a62df1b`. First the daily package and all drive-week tests: 257 run, none failing, so 34, 40, 42, 43 and 48 to 53 are fixed as
far as their tests show. New tests: `data/DriveWeekSixRulesTest` (7: 5 failing, 2 controls) and `daily/DriveWeekSixTest` (7: 3 failing, 4
controls), the second also at the S24's window with the same result. The trip tests join the hub, the recorder, the GPS source, the
checkpoint file and the naming rule as `CockpitCore` does, on a virtual clock.

### New findings, by how much they hurt

| # | Severity, team | Journey step | Expected | What happened | Cause | Test |
|---|---|---|---|---|---|---|
| 54 | High, core | Lite: Home to Work, parked in the open with Cockpit left on | "Home to Work" | "From Home". Every such trip loses where it ended | A trip closes after three minutes standing and is dated back to the moment the car stopped (`data/Trips.kt:267`). By then the last fix is three minutes past that end, and `data/TripPlaces.kt:46` takes two at most | `parked at Work with the app still on the trip is Home to Work` |
| 55 | High, core | The unit goes off with the engine at Work and starts again in the evening. That is how a head unit ends most drives | "Home to Work" | No name at all | The fixes are only in memory, and `data/VehicleRepository.kt:323` files the open trip without asking for a name. The checkpoint has no ends in it | `the unit off with the engine at Work the trip is named in the evening` |
| 56 | Medium, core | The app is killed half-way and goes on: one drive | "Home to Work" | "To Work" | The same: the first part is carried with no `from`, so `TripJoin`, which would keep it, has nothing to keep. Its own test puts the name in by hand | `a drive joined over a restart keeps where it began` |
| 57 | Medium, core | Ten minutes' drive, petrol for eight with the unit off, then past Work, where the GPS is lost, and on for 2.7 km | No end named: "never a guess" | "To Work" | `data/TripPlaces.kt:69` reads the joined trip's speeds by the clock, but the joined trip leaves the eight minutes out. After the stop it counts too few metres | `after a petrol stop a drive past Work is not called to Work` |
| 58 | Medium, car | Demo data on; "filled 30 litres for 3200" | The driver's fill-up, with no odometer | 48,214 km, the demo's invented reading, is written into the driver's own log. By the code the form starts from it too, and a real car with less on the clock is then refused: "an odometer only goes up" | `MegCar.kt:112` does not ask whether the Canbox is the demo's | `theDemosOdometerIsNotWrittenIntoTheDriversFillUps` |
| 59 | Medium, car | 58,290 typed for 53,290 at the second fill of 30 L | A question: 5,450 km on 30 L is no car | Saved without a word. By the rule, every right reading after it is then refused as too low until that fill is deleted, and only the newest can be | `data/FuelLog.kt:211` looks at 10,000 km only, never at the litres. `MAX_KM_PER_L` is in the same file | `aReadingNoTankCouldDriveIsAskedAbout` |
| 60 | Medium, car | 5,284 typed for 52,840 in the first fill, the question about the jump answered with Save, then four right fills | 15 km/L, from the right ones | No mileage and no cost. It stays so until enough petrol is burned to hide 48,000 km | `data/FuelLog.kt:138` drops the whole figure for one impossible pair, instead of that pair | `one mistyped reading does not take the mileage away for months` |
| 61 | Low, maps | Only "approximate" location allowed; Set home, Here | "Allow precise location", as Home and Ready say | After ten seconds: "Only within 2000 m: wait a moment". Waiting never helps | `ui/screens/SplitMapParts.kt:369` | `withApproximateLocationHereSaysWhatWouldHelp` |

### What passed

- Home saved with Here, saved anew at another house, and saved while a drive is on (the drive goes on to where it was going).
- A drive Cockpit missed: two odometer readings give 15.0 km/L, "odometer". A reading lower than the last is refused in words (their test).
- Meg called with the number pad open: she answers, and the figure typed so far is still there.
- A trip whose GPS goes within two minutes of parking is named "Home to Work".
- An old install moves to Best once; Phone chosen after that stays, also when a copy from the old version is brought in.
- Pictures, day and night, unit and S24: named trips, the pad, the pad with Meg speaking, lanes with three stops, with and without "GPS signal
  lost", the banner with its messages, the speed reminder at 90, About. Nothing is cut off. Meg covers the pad's lowest row while she speaks.

### Seen, without a test

- The pad opens with the last reading in it, and typing adds to it: five taps on "back" before every new figure.
- The pad's third row and Cancel lie across the border between two cards, so a line runs through the keys.
- Here also saves while the car moves; the question is about where it stands. By the code only.
- The naming of trips has no tests on real GPS. 54 to 57 are the app's own rules on made-up fixes.
- Not tried: the voice phrases for Home (not merged), Best hearing itself, the smoothness figures (a test draws no real frames), a real
  update of an installed app.

## What was walked, and what was not

- Pictures looked at: Home, the quick panel, the split screen (idle, guiding, in a tunnel), Trips, Media, Service / Diagnostics, Standby,
  Apps and Settings (Display page), and in the full app Drive, Car, Parking and Phone. All were made in day and night looks at
  1280 x 800 and the S24's 780 x 360 dp. I looked at a selection of them, mostly 1280 x 800; four at the S24 size. No text was cut off
  in those. The test's map is the sketch, not the real one.
- Round 2 looked at pictures of a long night in Lite (Home, Trips, Standby), the adapter gone (Home, Drive) and planning with no network. The
  night drive was a stored trip and a Trip A put in place, not nine hours driven.
- Read in the code only: the trip through a power cut (`TripCheckpointTest` has that).
- Not walked: Android's own permission dialogs (a test only sees that they were asked for), a real Bluetooth link, the commute by voice in Lite.

Next round: the fixes for 54 to 61, and Home by voice.
