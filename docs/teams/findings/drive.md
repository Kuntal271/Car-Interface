# Everyday drive: what a week with the app turned up

Rounds 1 and 2, 22 Dec, on the lead branch at `f52e47a`; round 3 at `11cbb6b`. Every numbered finding has a test that failed for that reason when it was written, run through the real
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

## What was walked, and what was not

- Pictures looked at: Home, the quick panel, the split screen (idle, guiding, in a tunnel), Trips, Media, Service / Diagnostics, Standby,
  Apps and Settings (Display page), and in the full app Drive, Car, Parking and Phone. All were made in day and night looks at
  1280 x 800 and the S24's 780 x 360 dp. I looked at a selection of them, mostly 1280 x 800; four at the S24 size. No text was cut off
  in those. The test's map is the sketch, not the real one.
- Round 2 looked at pictures of a long night in Lite (Home, Trips, Standby), the adapter gone (Home, Drive) and planning with no network. The
  night drive was a stored trip and a Trip A put in place, not nine hours driven.
- Read in the code only: the trip through a power cut (`TripCheckpointTest` has that).
- Not walked: Android's own permission dialogs (a test only sees that they were asked for), a real Bluetooth link, the commute by voice in Lite.

Next round: the fixes for 12 and 24 to 33.
