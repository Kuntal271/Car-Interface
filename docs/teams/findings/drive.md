# Everyday drive: what a week with the app turned up

Rounds 1 and 2, 22 Dec, on the lead branch at `f52e47a`. Every numbered finding has a test that fails for that reason, run through the real
MainActivity unless it says otherwise. Nothing is fixed. Nothing here has run on the head unit, on the S24 or with a real adapter.

- Round 1 findings: `daily/DriveWeekTest` (14) and `daily/DriveWeekMusicTest` (4), all 18 failing.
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

## What was walked, and what was not

- Pictures looked at: Home, the quick panel, the split screen (idle, guiding, in a tunnel), Trips, Media, Service / Diagnostics, Standby,
  Apps and Settings (Display page), and in the full app Drive, Car, Parking and Phone. All were made in day and night looks at
  1280 x 800 and the S24's 780 x 360 dp. I looked at a selection of them, mostly 1280 x 800; four at the S24 size. No text was cut off
  in those. The test's map is the sketch, not the real one.
- Round 2 looked at pictures of a long night in Lite (Home, Trips, Standby), the adapter gone (Home, Drive) and planning with no network. The
  night drive was a stored trip and a Trip A put in place, not nine hours driven.
- Read in the code only: the trip through a power cut (`TripCheckpointTest` has that).
- Not walked: Android's own permission dialogs (a test only sees that they were asked for), a real Bluetooth link, the commute by voice in Lite.

Next round: each fix as it lands.
