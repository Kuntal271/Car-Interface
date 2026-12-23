# Team maps: the Maps & music split screen

Branch `claude/team-maps`. Owner's goal: the best open alternative to Google Maps inside the app. The hand-made raster map
(Esri canvas tiles) is gone. In its place:

- **MapLibre Native** (`org.maplibre.gl:android-sdk-opengl:13.0.2`) draws **OpenFreeMap** vector styles: `dark` at night and the
  colourful `liberty` by day. No key, no account.
- The car is a puck that turns heading-up while moving and keeps its heading when the car stops.
- Every gesture works: drag, pinch, two-finger rotate and tilt, double tap. Recentre appears after a drag, and the map comes back
  on its own 10 s after the last drag while navigating. Zoom buttons and attribution are on the map.
- **Open routing**: OSRM's public router plus Nominatim search. A drive has its own turn card, trip bar, rerouting, arrival,
  spoken directions and a mute button. Google Maps' notification card still wins while Google Maps navigates.

The team ran as PM, designer, architect, engineers and QA breakers (subagents), for three rounds of break, fix and review.

## What the driver gets

### Idle

- **Set destination**: Meg asks where to and talks it through. This is the way to choose a place while driving.
- **Where to?**: typed search for when the car is parked. While the car moves (over 10 km/h) the field is read-only and the
  keyboard goes away. The panel offers "Set destination with Meg" and the recent places, each one tap away.
- **Google Maps**: opens Google Maps.

### Guiding

- **Turn card**: an arrow drawn for the manoeuvre, the distance big, and the instruction ("Turn left onto 100 Feet Road").
- **Notes under the card**:
  - "Then ↱" when the following turn comes within 150 m.
  - "Finding a new route…"
  - "No signal: following the last route" (amber).
  - "Your route is paused while Google Maps guides [End]".
  - "The map needs internet once to load".
  - "Finding your location…"
- **Trip bar**: time left (big), the destination name, then distance and arrival time. The arrival time is in the owner's 12/24 h
  format and is re-read every minute, so it moves on while the car waits in traffic. End is 112×56.
- **Spoken prompts**:
  - Distance bands that scale with speed: a far prompt (500 m in town, 1 km at speed), a near one (about 11 s ahead), and "now".
  - "…, then …" when two turns come close together.
  - "New route" after a reroute, and "You have arrived".
  - Music ducks while she speaks. Nothing is said during a phone call.

### Status cards

- Finding a route, with a spinner.
- Waiting for GPS.
- Failed: no internet (retried on its own), route service down, or no route. Shown in amber, with Retry and Cancel.
- Arrived, with Done.

### Location

- **Not allowed**: one card, Allow location. After two refusals Android stops asking, so the button opens the app's settings.
- **Switched off for the whole unit**: a card that opens Android's location settings. Providers that are off are still listened
  to, so turning location on works without reopening the map.

### Offline

- MapLibre's cache is raised to 256 MB, so roads driven before still draw without signal.
- On a first run with no signal at all, a sketch of the route and car (drawn by Compose) stands in. The style is asked for again
  every 15 s.
- Routes already fetched keep guiding. A failed reroute keeps the last route and says so. A route that failed with no internet
  is retried on its own.

### Behind other screens

The GPS is held while a drive is on, so progress, rerouting, arrival and prompts carry on while another screen is showing.

### Restarts

- The destination is kept for 2 h and refreshed during long drives, so a head unit losing power at a petrol pump carries on.
- The last 5 places are kept as recents.
- One `OpenMaps` per process, so a drive survives the activity being recreated.

### Music half

Kept minimal: title, artist, progress, three 96×88 transport buttons and "Up next". Merged with the lead's "Allow music access"
state.

## Architecture

- **`ui/screens/SplitScreen.kt`**: the screen.
  - `MapSurface` is the map behind an interface; this is the only thing that varies per platform.
  - `MapCamera` holds zoom, follow, status and drag count.
  - `MapScene` is what to draw.
  - `SplitMap` is everything the screen reads.
- **`ui/screens/SketchMap.kt`**: the Compose stand-in. It is what Robolectric screenshots show and what is drawn offline.
- **`ui/screens/SplitMapParts.kt`**: `TurnArrow`, `Spinner`, `SearchPanel`.
- **`ui/screens/SplitMusic.kt`**: the player half.
- **`source/MapLibreSurface.kt`**: the GPU map.
  - It is used only when `libmaplibre.so` loads **and** the GPU has OpenGL ES 3.0. Otherwise SketchMap is drawn, which is what
    happens in Robolectric.
  - All style edits happen in one effect, after checking the style is still the live one.
  - Zoom is fed back only from gestures.
  - The puck always uses the GPS arrow and is re-tinted for each style.
- **`source/OpenRoute.kt`**: OSRM and Nominatim requests and their JSON (org.json); injectable GET.
- **`source/OpenNav.kt`**: the navigator. It holds state, routing, following, rerouting (off route, or wrong way for three fixes)
  and arrival (only when on the route). It also contains `PlaceFinder` and `NavStore` (prefs, tolerant of corrupt or wrong-typed
  values).
- **`source/NavVoice.kt`**: TextToSpeech with transient ducking focus; mute is persisted.
- **`source/OpenMaps.kt`**: one per process. It owns `LocationFeed` (reference-counted `hold`/`release`), `OpenNav`, `NavVoice` and
  `MapLibreSurface`.
- **`data/MapMath.kt`**, **`data/Route.kt`** (`Route`, `RouteProgress`, `RouteWords`, `Manoeuvres`, `Polyline`, `NavState`,
  `Navigator`) and **`data/NavPrompts.kt`**: pure, JVM-tested.
- **`data/NavGuide.kt`**: Google's card parser, which now also reads an arrow from the words when Maps sends no image.

## What broke, and the test that pins it

| Break | Test |
|---|---|
| Day/night flip with a route on the map crashed. MapLibre throws "Calling getLayer when a newer style is loading" because two effects touched the old style after `setStyle`. | Architect review. Fixed by a single drawing effect that checks `isFullyLoaded` inside the coroutine. MapLibre cannot run in Robolectric, so this has no unit test (see below). |
| A round trip was "arrived" 21 m after the start. A GPS wobble snapped the car to the way back. | `RouteBreakTest.aRoundTripIsNotArrivedAtTheStart`, `jitterOnTheWayOutDoesNotJumpToTheWayBack`, `losingTheGpsInATunnelStillFindsTheCarFurtherOn` |
| Driving the route backwards never rerouted. | `OpenNavBreakTest.drivingTheRouteBackwardsAsksForANewRoute`, `stoppedInTrafficFacingAnyWayIsNotAWrongWay` |
| A 500k-deep JSON body killed the app with StackOverflowError on the IO thread. | `OpenRouteBreakTest.aDeeplyNestedBodyIsAServerFailureNotACrash` |
| Saved values of the wrong type crashed every start with ClassCastException. | `OpenNavBreakTest.savedValuesOfTheWrongTypeDoNotCrashTheStart`, `NavVoiceTest` |
| A wild GPS fix (lon 1e15) hung the UI thread forever in the sketch's street grid, and would throw in MapLibre. | `SplitScreenBreakTest` (`nonsenseFixesDoNotHangOrCrashTheMap`) |
| A drive started by voice stayed hidden under the open search panel. | `SplitScreenBreakTest` (`aDriveStartedElsewhereClosesTheSearch`) |
| Search results started elsewhere (Meg, retry) never showed, because the field's text was only read once. | Designer, shot 06. Fixed by syncing the query; `SplitScreenBreakTest` (`setDestinationAsksMegAndShowsWhereTheDriveGoes`) |
| The arrival time froze while the car stood in traffic. | PM. Fixed with a minute ticker; `RouteTest.durationsAndArrival` |
| Guidance stopped when the driver left the screen, because the GPS was stopped. | PM and architect. Fixed by hold/release; `OpenNavTest` (gps hold) |
| "No signal" never cleared once back on the route. Arrival fired from a parallel road near the end. Drives over 2 h were not resumed after a restart. | `OpenNav` fixes, covered by `OpenNavTest` and `OpenNavBreakTest` |
| An endless spinner starved Robolectric's recomposer, so the screen stopped following state. | The host now runs a paused 60 Hz Choreographer and draws a frame after each idle, as MonkeyHarness does (`SplitHost`) |
| After the merge, the full suite had about 25 failures (monkey, AddressBox, AppsList, ComponentBreaker and our own), and every one passed alone. | Compose's frame dispatcher and GlobalSnapshotManager are per sandbox and belong to whichever test drew first. Our bare-activity host, with its paused clock, broke the MainActivity tests that ran after it, and they broke it. The split-screen break tests now run on their own Robolectric SDK (`SPLIT_SDK = 35`), so they have their own sandbox; they forget Compose's cached dispatcher at start and put the Choreographer back on close. The full `:app:testDebugUnitTest` is green apart from MegMarkTest, which team Meg is fixing. |
| Google Maps' card: "Arrive at …" was read as the ETA, a lone "H" (H Block) as hours, and a Hindi notification lost its turn. A second ongoing Maps notification replaced the turn, and its removal cleared the card (FINDINGS.md, maps). | `NavGuideTest.arriveInstructionIsNotMistakenForEta`, `streetNamedHBlockIsAnInstruction`, `hindiNotificationKeepsTheTurn`; `NavWatchTest.secondOngoingMapsNotificationDoesNotHijackOrClearTheTurn` |
| Meg's routes go to the open map, not Google. Nothing is built until her first route. | `OpenMapsNavigatorTest` |
| Other cases held up and are kept as tests. | Stop or new place while a route answer is pending; storms of 3,000 random go/stop/retry/find/fix flips (saved drive always matches the state); random taps over every state; OSRM/Nominatim bodies with nulls, BOM, NUL, emoji and Devanagari; 0, 1 or duplicate-point routes; steps out of range |

## UI/UX changes, before and after

- **Map**: before, grey raster tiles with no gestures; zoom by buttons only; "Map: Esri". After, vector OpenStreetMap with labels,
  day/night styles, all gestures, Recentre and auto-recentre, a tilted navigation view, and proper attribution.
- **Top of the map**: before, a "Not navigating. Say Hey Meg, navigate to…" pill, which then opened Google. After, "Set
  destination" (Meg, primary) next to "Where to?" (typed, parked). Typing is unsafe while driving, so voice is primary.
- **Turn card**: 128 high. The arrow is drawn for each manoeuvre (and from the words when Google sends none, rather than a wrong
  arrow). Distance is 50 px condensed. Secondary information moved to notes under the card, so the card height never jumps while
  driving.
- **Trip bar**: one bar for our route and for Google's: time, destination, distance · arrival, then End or Open Maps (56 high).
- **Sketch**: calm. Background-coloured land, thin streets, a thick route, and a car with a halo. It now reads as a backdrop
  rather than a grid.
- **States**: every waiting or failed state has a card with what is happening and what to do. Errors are amber. Nothing is red
  (the palette has none on purpose).

## Size and ABI

- The demo APK (arm64-v8a only) went from 13.6 MB to 27.8 MB.
- MapLibre's `libmaplibre.so` is 13.3 MB for arm64 (9.7 MB for armeabi-v7a). AGP stores it uncompressed and page-aligned for
  minSdk 28, which loads faster and is how Google recommends shipping it, so the APK grows by about that much.
- Release builds keep arm64-v8a and armeabi-v7a. Debug also has x86_64 for the emulator.
- The S24's arm64 is covered.
- I chose the OpenGL ES build over the default Vulkan one because head units have old GPUs. Version 13.0.x is the newest line on
  the Kotlin 2.0 standard library; 13.1 and later pull in stdlib 2.2, which is a step for the whole app.

## Still weak

- **OSRM's public demo server and Nominatim are not production services.** OSRM is a demo with no guarantee. Nominatim allows at
  most 1 request/s with an identifying User-Agent ("Cockpit car launcher"). Fine for the owner's own car; a fleet would need a
  self-hosted or paid router and geocoder (Valhalla/OSRM plus Photon). The FOSSGIS Valhalla host was unreachable from this
  container, so OSRM it is.
- **No on-device proof of the MapLibre view.** Robolectric cannot run GL. MapLibreSurface was reviewed line by line against the
  13.0.2 class files (javap), but nobody saw it draw on the S24 in this session.
- **Manual checklist for the owner on the S24:**
  - Pinch, drag, two-finger rotate and tilt.
  - Recentre.
  - Auto-recentre 10 s after a drag while navigating.
  - Night flip while a route shows.
  - Airplane mode on first run: the sketch and the note.
  - Leave the screen mid-drive and come back.
  - Mute.
- **No lane guidance**, and no speed limit.
- The roundabout arrow always exits to the right (it ignores the driving side).
- "GPS lost in a tunnel" is not shown; the card keeps the last step.
- No route overview or preview before starting: the drive starts at once, as the owner asked for while driving.
- **Spoken prompts and Meg can talk over each other.** A turn instruction cannot wait for her to finish.
- **Stops on our map (item 14) are only tested against recorded answers.**
  - Up to three stops, routed with OSRM via points.
  - A kind of place is searched in rings around the car, not along the whole route. So a pump 20 km ahead on a highway is found
    only when nothing nearer is.
  - The "minutes added" figure is the router's, not traffic.
- **A route kept across a restart (item 17)** has only been checked in tests: a real power cut and the file-read time at start-up
  are device-only.
- **A route started from behind another app is unproven on a device**: Android's background-start rules on the S24 (Android 14)
  and the unit (11), the notice on the S24 (notifications may be off for a sideloaded app), and the real time to a first fix and a
  route (the 8 s wait).
- **GPS speed for "parked only" is unproven on a device.** Only a drive can show how fast a cold GPS finds its first fix after
  "Parked only" is chosen (until then she says she can't tell the speed), how the S24 and the head unit's GPS jitter when parked,
  and that the GPS really stays on while YouTube Music or Maps is in front. The holding costs battery on the phone demo while that
  setting is on.
- **Google Maps' live route into Meg is unproven on a device**: tested against published captures, not against the owner's Maps.
- **History**: a merge commit in this branch's history (the QA round 1 merge) briefly recorded a `.claude/worktrees` gitlink. It
  is removed in the next commit, and `.claude/` is excluded from now on.

## Touched outside my area

- **`CockpitApp.kt`** wiring (merged with core's build-on-first-visit and background GPS pause, per the lead's resolution):
  - `splitMap` now comes from `OpenMaps.of(ctx)` (GPS, navigation, map, voice).
  - The permission launcher counts refusals and opens the app's settings after two.
  - `SplitScreen(…, night = nightColours, grantAccess = …, askDestination = { if (!meg.askDestination()) meg.begin() })`.
  - `GpsWhileShown` holds and releases the screen's GPS through `OpenMaps` (it is lazy, built on the first visit).
- **`CockpitViewModel.kt`**: core's `TileCache` lines are gone, because `TileCache` was removed.
  - The voice mute flows are passed through.
  - It went from about 15 lines to about 20.
- **`app/build.gradle.kts`**: one dependency line (MapLibre OpenGL 13.0.2), with a comment.
- Deleted **`source/TileCache.kt`**. The raster map is not kept as an offline fallback, because MapLibre's own cache does that job
  better and the sketch covers the first-run case.
- **Tests**: `MapMathTest` was rewritten, because the tile listing it tested is gone.

## Requests to other teams

- **Meg**: done on both sides. Set destination calls `askDestination()`. `MegHost.navigator` is `OpenMapsNavigator`, so
  "navigate to X" routes on our map (a clear answer is driven to at once, otherwise the pick list opens), "find a petrol pump"
  opens the list, and "stop navigation" ends our drive. Trips with stops still go to Google Maps, since the open router call has no
  via points yet. "How long left?" could read `nav.state` (RouteProgress) next.

## Everyday QA round (the owner: "QA test every day-to-day feature")

The list of what a driver does with the map every day, each with its end-to-end test, is in [maps-daily.md](maps-daily.md). The voice
journeys go through the real chain: MegController → LocalGrammar → Planner → MegEffects → OpenMapsNavigator → OpenNav → OpenRoute.
They are tested against real Nominatim and OSRM answers recorded around Bengaluru: the airport, MG Road, Indiranagar, Koramangala,
Whitefield, Phoenix Marketcity, Orion Mall, Majestic, petrol pump, hospital, pharmacy and ATM. Each test checks what Meg says as well
as what the map does (`MapsEverydayVoiceTest`, `OpenRouteBengaluruTest`, `SplitEverydayTest`, `PlaceQueryTest`).

### Review of the lead's 2dafad7 (Meg sets the destination however it is said)

- Asking the box first (bounded) is right. The airport, MG Road, Indiranagar, Koramangala, Whitefield, Orion and Majestic all come
  back first, inside Bengaluru.
- The fallback search everywhere fired a second request at once. Nominatim allows one a second; there is now a 1.1 s gap between
  searches.
- "Best match without a tap" is right for a named place, but wrong for a kind. "Petrol pump" was driven to whatever Nominatim ranked
  first, 43 km away, or found nothing when "nearest" was said. Kinds are now closest first (below).
- With no position at all, a spoken destination searched the whole world and drove to its first answer. It now goes to Google Maps
  at once.

### Bugs found by everyday use, and fixed

| Bug | Test |
|---|---|
| "Nearest petrol pump" found nothing anywhere, because the search engine reads every word as part of a name. "Petrol pump" found one place named so, 43 km away. | `PlaceQueryTest`; `OpenRouteBengaluruTest.theNearestPetrolPumpIsTheNearestAndHasAName` |
| "ATM" also listed two arts centres by their names. | `OpenRouteBengaluruTest.anAtmSearchShowsOnlyAtms` |
| A nameless petrol station showed as a bare street name. | same |
| "Phoenix Marketcity" came back as the Starbucks inside it. | `OpenRouteBengaluruTest.theMallIsTheMallNotTheCafeInsideIt` |
| The nearest hospital was not the first one listed. | `OpenRouteBengaluruTest.nothingInTheSmallCircleWidensItOneRequestASecond` |
| A spoken trip with no position searched the world. | `OpenNavTest.aSpokenPlaceWithNoPositionAtAllGoesToGoogleMapsNotAcrossTheWorld`; `OpenMapsNavigatorTest.withNoPositionAtAllASpokenTripGoesToGoogleMaps` |
| A trip from another screen sat on "Waiting for GPS" while the phone knew where the car was. | `OpenNavTest.aTripFromAnotherScreenStartsFromTheLastKnownPositionAtOnce`; `MapsEverydayVoiceTest.noFixYetButALastKnownPlaceSearchesAroundItAndRoutesFromThere` |
| Meg never said that Google Maps took the trip: her `notOnMap` line was dropped mid-turn, and the driver heard only "Starting navigation". Fixed in `MegController` (outside maps). | `MapsEverydayVoiceTest.noInternetSendsTheTripToGoogleMapsAndSheSaysSo`, `noPositionAtAllSendsTheTripToGoogleMapsAndSheSaysSo` |
| "Petrol pump kahan hai" went to the chat model. Fixed in `LocalGrammar` (outside maps): a kind of place before "kahan hai" is a search. | `MapsEverydayVoiceTest.petrolPumpKahanHai` |

### For the lead and team Meg (outside maps)

- **Touched outside my area**:
  - `voice/android/MegController.kt`: the map's "Google Maps has it" line is held and said within her turn instead of being dropped.
  - `voice/core/LocalGrammar.kt`: Hinglish "X kahan hai" for a kind of place. It imports `data.PlaceQuery`, and voice/core stays
    pure.
- **No internet still opens with a false start.** She says "Starting navigation to Airport." and a moment later corrects herself,
  because the lookup fails after her reply has started. A clean fix makes the navigate reply wait for the map's answer (a
  planner/effects change).
- **`Replies.notOnMap` wording**: it says "I couldn't find X on our map" even when nothing was searched (no internet, no position). "I
  can't look that up right now" would be honest there; the reason could be passed through `lost`.
- **`notOnMap` claims a hand-off it never checks**: "Google Maps is taking you there" is said whether or not Google Maps opened.


## Screen-control round: Google Maps' live navigation into Meg (ADR-0016)

Maps' part of "Meg full screen control" needs no accessibility service: the navigation notification Google Maps keeps up, which
`NavWatch` already reads for the turn card, now reaches Meg.

### What she can do now

- **Asks answered offline, in English and Hinglish**: "how long left", "aur kitna time lagega", "when will we reach", "kab
  pahunchenge", "how far", "kitna door hai", "what's my next turn" / "whats my next turn", "agla turn kahan hai". The grammar answers
  (`TripPhrases`, `TripReplies` in the new `voice/core/TripTalk.kt`; the command is `MegCommand.TripAsk`). It does not matter who
  started the route: Meg, or the driver in Maps by hand. On the cockpit's own open map the same questions are answered from its
  route (`MegNavigator.guide`, built by `OpenMapsNavigator`).
- **The chat model is told the route** on a line of its own in `MegHarness.facts` (`BrainFacts.maps`): "Google Maps is navigating:
  next, Turn right onto 100 Feet Rd in 260 m; arriving 9:41 PM." Or that it cannot see Maps' route and must never guess.
- **Her trip ends when Maps' navigation notification goes away** (`NavWatch.endedAt`, set only when the notification is removed,
  which is how Maps ends a route; a listener reconnect is not an ending). `MegKnows` no longer guesses: the "Navigating to Airport"
  the model was told stops when the route does.
- **No listener (the plain phone demo) or no Notification access**: "I can't see Google Maps' route in this build, so I can't tell."
  / "Notification access ke bina main Google Maps ka route nahi dekh sakti. Settings mein …". Never a number (`GoogleNavSight`).
- **She does not say "there's no trip running"** when asked to add a stop on a route Maps is guiding that she did not start. She says
  she can't add to it.

### Real data, and the bug it found

Tested against 43 real captured Maps notifications published by other open-source projects (`maps/notifications/
maps_notifications.tsv`, a source on every row; a subagent collected them). Among them are Bengaluru drives in Indian English. No
Hindi capture exists publicly, so Hindi units are tested with the turn card's strings.

- **The turn card never showed a distance on a real phone**: Maps writes a no-break space before every unit ("260\u00a0m") and a
  narrow one before am/pm, and `\s` does not match them. Fixed in `NavGuide`.
- Maps' 2026 layout gives only "Arrive 5:41 pm" below the turn (no minutes or distance left); she says only that.
- Rerouting ("Rerouting...") and the first post ("Starting navigation…") are not turns; the last step counts down to "0 min" ("You're
  about there").

### Tests

`NavGuideRecordedTest` (every captured row), `TripTalkTest` (phrases, answers, facts line), `MapsLiveTripVoiceTest` (end to end:
Maps' notification → NavWatch → GoogleNavSight as CockpitApp wires it → MegController → grammar → planner → what she says, from six
device states), and `MapsEverydayVoiceTest.onTheOpenMapHowLongLeftAndTheNextTurnComeFromItsOwnRoute`. Driver tasks 20–25 are in
[maps-daily.md](maps-daily.md).

### Touched outside maps (added only, nothing reordered)

- `voice/core/MegCommand.kt`: `TripAsk`. `ActForms.kt`: `TripAsk` is never a model act. `LocalGrammar.kt`: `TripPhrases` last in
  `talk()`. `Planner.kt`: the `TripAsk` branch, `PlanContext.maps`, and `AddStop` with no trip of hers but a Maps route.
- `voice/core/MegBrain.kt`: `BrainFacts.maps`. `MegHarness.kt`: one line for it.
- `voice/android/MegController.kt`: `MegHost.mapsSight` and `MegNavigator.guide`, both with defaults. `MegKnows.kt`: the sight, the
  trip ending, the facts line.
- `CockpitApp.kt`: the host's `mapsSight = GoogleNavSight.of(ctx)`.
- No change to `ScreenContract.kt`.

- **Merged media's round (95ab8bf)** into the same Meg files: both sets of additions kept; `TripPhrases` comes before media's
  `MediaPhrases` in `talk()`. "How much is left" / "kitna baaki hai", which media left out, are `TripQuestion.Left`: the trip while
  a map guides, the song's time left (media's answer) when one plays and no route does (`TripPlan`).

### For team Meg

- "how many km left" stays the car's range (CarTalk matches "km left" anywhere): during a route a driver may mean the route.
- "X on the way" is always a stop: "is there traffic on the way" asked to add a stop called "traffic".
- With Maps guiding a route she did not start, "find a petrol pump" still opens a Maps search, which may take the driver out of
  navigation. Searching along the route would be better.

## Four gaps round: GPS speed fallback for screen control's "parked only"

Before: screen control's speed was the OBD adapter's only. Without an adapter it was null, the run took null as parked, and the
driver's "Parked only" setting did nothing.

### What it does now

- **One pure picker** (`data/SpeedPick.kt`), in order:
  1. a real adapter's speed, when Connected and the sample is under 5 s old;
  2. else the GPS speed from a fix under 5 s old (m/s to km/h);
  3. else the simulator's;
  4. else none.

  It says which won: `SpeedSource` CAR / GPS / SIMULATED / NONE. Nonsense is no speed: NaN, negative, or over 300 km/h (a GPS jump).
  The simulator goes last because on the S24 demo the GPS speed is true and the simulator's is not. `source/SpeedFeed.kt` reads the
  adapter's samples (stamped on `MonotonicClock`) and the GPS fix's age (elapsed-realtime clock) into it.
- **The host**: `MegHost.speedKmh` comes from the picker (CockpitApp), and the new `MegHost.speedSource` (default null) says where.
  The only reader of `speedKmh` is screen control's `ScreenDriver.speedKmh()` → `ScreenLoop`; it is fine with a GPS speed.
  `MegCockpit.speedKmh` (MegCar.kt) is no longer used by the host. I left it in place since it is car's file.
- **GPS held while "Parked only" is chosen** (screen control on and "while moving" off), and only then (`rememberScreenSpeedGps` in
  `ScreenSpeed.kt`, `Settings.screenSpeedGpsWanted()`). I chose this over "only during a run" because a run checks the speed at once,
  and a cold GPS takes seconds to find a fix: a hold that started with the run would always see no speed first. The hold is kept while
  other apps are in front (runs happen there) and re-tried when the driver comes back to Cockpit (location allowed meanwhile).
  Location permission is never asked from here; without it the hold does nothing and the source is NONE. `LocationFeed.of(ctx)` is
  now the process's one feed, so the map, its navigation and this share one GPS listener.
- **Unknown speed with "Parked only" refuses.** `ScreenWhy.NO_SPEED` (meg's ScreenLoop: one line next to MOVING in each check; ScreenTalk: three
  sentences): "I can't tell our speed, and you've set me to work the screen only when parked. Allow
  location, or turn on 'while moving' in my settings." With moving allowed (the default) nothing changes.
- **GPS jitter**: parked, the GPS reads 1 to 3 km/h. The run counts as moving above 5 km/h (`ScreenLoop.MOVING_KMH`), and a test runs
  the loop at 1.0, 2.0 and 3.0 km/h GPS speeds.
- **Settings > Screen control**: with "Parked only", the line under the switch says "Speed from: car adapter / GPS / simulator
  (demo) / unknown, so she won't start (allow location)". It is read again on each GPS fix
  (`SpeedNow.changes`) and each return to the page.

### Tests

`SpeedPickTest` (order, freshness, nonsense, jitter through ScreenLoop, NO_SPEED). `ScreenSpeedDailyTest` is end to end:
Android's LocationManager delivers the fix → `LocationFeed` held as CockpitApp holds it → `SpeedFeed` → the host → MegController's
screen run → what she says and what she did. It covers parked with jitter, 40 km/h, no permission, a stale fix, adapter vs GPS vs
simulator, and when the GPS is held. Driver tasks 27–30 are in [maps-daily.md](maps-daily.md).

### What only a device can prove

- How long the S24's and the head unit's GPS take to give a speed after "Parked only" is chosen, and their jitter when parked.
- That Android keeps delivering fixes to Cockpit while another app is in front (Android 11 head unit and Android 14 phone: background
  location limits apply to apps without a foreground service; Cockpit's activity is only stopped, not destroyed, so updates
  requested from the foreground should keep coming, but this needs checking).
- The Settings line updating live on the phone.

### Touched outside maps (added only)

- `voice/core/ScreenLoop.kt` (one line in each of its two checks), `ScreenStep.kt` (`ScreenWhy.NO_SPEED`), and `ScreenTalk.kt`
  (its three sentences): meg's.
- `voice/android/MegController.kt`: `MegHost.speedSource` with a default.
- `CockpitApp.kt`: the `ScreenSpeedGps` line, plus the host's `speedKmh` (changed to the picker) and `speedSource`.
- `ui/screens/ScreenControlPage.kt` (settings'): the "Speed from" line under "While driving" when Parked only.
- `daily/DailyShellTest.switchThemes` (not maps'): it failed on the lead's efa02af as well, after sunset only. The automatic night look
  turned Daylight dark, so two of the three themes looked alike ("three different looks expected 3 but was 2"). One line sets the
  night look to Never for that test; nothing is loosened.

## Next-four round: honest navigation

Before: Meg said "Starting navigation" once the map had found the place, or after 8 s with no answer at all. A failure (no route, no
internet by then) reached her only afterwards. A route started while Cockpit was behind YouTube Music really started but was not
shown, and she still said "Starting navigation to …".

### What it does now

- **The map's answer is the route's.** `Navigator.navigateTo` has a new `routed` answer (data/Route.kt, OpenNav). It is true only
  when a route came back, false when nothing was found, there is no position, or no route came back. `OpenMapsNavigator.navigate`
  answers Meg with it. A place found but with no route goes to Google Maps, and the map stops trying on its own so the two never
  guide at once.
- **The failures come before she speaks.**
  - Location off: `LocationFeed.lastKnown()` is null, so an old position is not used.
  - A fix older than 60 s: OpenNav does not search around it or start a route from it (the GPS stops with the map).
  - The GPS is held for the lookup, though the map is not on screen, and rests again when nothing was found.
  - No internet, nothing found, no position: as before, she says which and that Google Maps takes it.
- **No answer by 8 s**: "Still looking up the route to X. I'll tell you when it's ready." Then, when it comes: "The route to X is
  ready. Starting navigation." Or the Google Maps line (`MapWait`: `stillLooking` and `late`). Never "Starting navigation" first.
- **The route is shown.**
  - With Cockpit behind another app and "Display over other apps" granted (Android 10+ allows the start then): the split screen
    comes to the front, as before.
  - Without it: when the route is ready, a notification "Route to Kempegowda International Airport is ready — Tap to see it in
    Cockpit" (`source/RouteNotice.kt`, `MegNavigator.ready`), and she says "The route to Airport is ready. Tap the notification to
    see it."
  - With notifications off: "… ready in Cockpit, but Android won't let me bring Cockpit to the front. Open Cockpit to see it."
  - The notice goes when the route ends (`stop`) or Cockpit comes to the front (CockpitApp, on resume).

### Tests

- `MapsEverydayVoiceTest`, the whole chain over recorded Bengaluru answers: YouTube Music in front with and without the overlay
  permission (the activity started, the notice, the notice gone after "navigation band karo"); airplane mode; GPS off with the split
  hidden; place found but no route; the GPS held for the lookup.
- `OpenNavTest`: routed only on a route, not on a reroute; no route; no position; an old fix.
- `LocationFeedBreak2Test.locationOffKnowsNoPosition`.
- `MegDailyTest.aSlowMapGetsAHoldingLineAndNeverSilence`: now "still looking", then "ready". This test is meg's and encoded the old
  "counts as taken"; changed to the new behaviour, nothing loosened.
- Driver tasks 31–35 are in [maps-daily.md](maps-daily.md).

### What only a device can prove

- Whether the S24 (Android 14) and the unit (Android 11) bring Cockpit forward from behind YouTube Music with "Display over other
  apps".
- Whether the notice shows on the S24: a sideloaded app's notifications may be off, and then she says to open Cockpit.
- The real time to a first fix and a route, against the 8 s wait.

### Touched outside maps (added only, plus one test changed)

- `voice/android/MapWait.kt` (meg's): no answer by `WAIT_MS` says "still looking" and the late answer is told. A route ready behind
  another app says the notice line (`effects.shown`).
- `voice/android/MegEffects.kt` (meg's): `behind` (set when Cockpit could not come to the front) and `hostNow`; the line itself is `shown()` in the new `voice/android/RouteShown.kt`.
- `voice/core/Replies.kt` (meg's): `stillLookingUp`, `routeReady`, `routeReadyTap`, `routeReadyBehind`, in EN and Hinglish.
- `voice/android/MegController.kt`: `MegNavigator.ready` with a default, and its `navigate` doc now says the answer is the route's.
- `CockpitApp.kt`: the navigator gets the notice; the notice is cleared on resume.
- `test/.../MegDailyTest.kt` (meg's): the slow-map test follows the new behaviour; its fake map can answer late.
- `test/.../SplitHost.kt`: the fake navigator's `navigateTo` takes the new parameter.

### Review of media's audio arbiter in maps' files (88eadc5, merged here)

- `NavVoice`: a prompt waits for Meg's sentence, a "now" prompt cuts in, and a stale one is dropped (the step moved on, or a newer
  line came). This is right for driving: an old distance said late would send the driver wrong.
- **One fix in `NavPrompts`**: `lastWasNow` was set only by turn lines. After a "now" turn, the next line that was not a turn ("You
  have arrived", "New route") was still marked urgent and would cut into Meg. It is reset on every line now
  (`NavPromptsTest.onlyTheNowTurnIsUrgentNotTheArrivalAfterIt`).
- Fine as it is: "Starting route to X" or "New route" said while Meg talks waits for her. It is dropped only if the car reaches the
  first turn's band first, and then the turn line follows.

### Meg's review of 6bdb87f, fixed

- **A chat-started route behind another app said the model's own words, not the notice.** "Airport chalo yaar, traffic kam hoga
  kya" went to the chat, which said "Taking you to the airport!" while the route sat behind YouTube Music. Only the notification
  showed it. `MapWait`'s notice case now passes `talk = null`, so her line is the notice. Test:
  `MapsEverydayVoiceTest.aChatStartedRouteBehindYouTubeMusicSaysTheNoticeNotTheModelsWords`, which fails without the fix.
- NoRoute ("found X, but no route right now"): meg adds `MapMiss.NoRoute` and `MegNavigator.miss()`; maps then answers it from
  `OpenMapsNavigator`.

### NoRoute, with meg

meg added `MapMiss.NoRoute` and `MegNavigator.miss()` (89ee657). `OpenMapsNavigator.miss` answers NoRoute when the place was found
but its route failed: a new Failed state since the request. Nothing found stays null, so meg's own rules apply. She now says "I found
Indiranagar, but I couldn't get a route there right now, so Google Maps is taking you."
(`MapsEverydayVoiceTest.aPlaceFoundButNoRouteGoesToGoogleMapsNotStartingNavigation`).

## Company loop, round 1, item 1: "Take me home" really goes home

- **By touch**:
  - The place search has a Home and a Work button at the top. The first time each reads "Set home" / "Set work"; tapping it asks
    for a place, and a tap on a recent place or a search result saves it (no drive starts).
  - A saved one drives there in one tap.
  - Edit beside it offers Remove, or saving another place replaces it.
  - All targets are 56 px or more. The list now shows 4 rows (it moved down by one row).
- **By voice**:
  - "take me home", "ghar chalo", "navigate to work", "office chalo" (the grammar already gave `Navigate("home"/"work"/"office")`).
  - With the place saved, OpenNav drives to its exact position and makes no search request.
  - With nothing saved: no search, no route; the trip goes to Google Maps (which knows the driver's own Home). She says, for example,
    "Home isn't saved on our map yet, so Google Maps is taking you there. To save it, open the map's search and tap Set home."
  - In Hinglish: "Ghar abhi humare map pe save nahi hai, isliye Google Maps le chalega. Save karne ke liye map ki search mein Set
    home dabaiye."
- **Only the whole words** (`data/SavedPlaces.kt`, `SavedWords`): home, ghar, घर, work, office (with my/the). "Home Centre" and
  "Work Cafe" are still searched as names.
- **Kept in the map's preferences** (`nav.saved.home`, `nav.saved.work`), the same line format as the recents. A damaged line is
  dropped and reads as not saved. They survive a restart.
- **Meg's part**, kept out of LocalGrammar and Planner:
  - One `MapMiss` value, `NotSaved`, with its sentence in the new `voice/core/SavedPlaceTalk.kt` (EN and Hinglish).
  - `OpenMapsNavigator.miss()` answers it.
  - No grammar or planner line was needed: the phrases already parsed.
- **Tests**:
  - `SavedWordsTest` (the words, the spoken phrases through LocalGrammar, her lines).
  - `OpenNavTest` (exact position, no search; nothing saved: no request; restart and a damaged line).
  - `MapsEverydayVoiceTest` (four voice journeys over the recorded Bengaluru answers).
  - `SplitEverydayTest` (set from a recent, one-tap drive, Edit > Remove).
- **Lite**: the same; the split screen and its map are shared.
- **Not verified**:
  - Nothing ran on the S24 or the unit.
  - That Google Maps resolves the words "home" and "work" to the driver's own saved places from our hand-off URL. That is Google's
    feature and needs a signed-in Maps.

## Company loop, round 1, item 3: your speed on the map

- **What it shows**:
  - A card, 112 × 96, at the bottom left of the map, just above the trip bar or the Google Maps button (`ui/screens/SplitSpeed.kt`).
  - The number is large (44 px), with km/h or mph under it, in the driver's unit.
- **Where the number comes from**:
  - The adapter's speed when connected and fresh, else the GPS's from a fix under 5 s old (`SpeedPick.onMap`, on top of the
    screen-control speed rule and the shell's `SpeedNow` reading).
  - Never the simulator's: on a real map that would be a false speed, so the demo shows its GPS speed or a dash.
  - A dash once nothing is fresh, never the last value.
  - Under 3 km/h it reads 0: a parked GPS jitters 1–3 km/h.
- **Refreshing**: it is read again on every GPS fix (`SpeedNow.changes`) and once a second (an adapter's reading, a reading going
  stale). Only the card recomposes.
- **Layout**: clear of the trip bar, the Google Maps button, the zoom row, Recentre, the credits and the location cards (a geometry
  test). The place search covers it while open, as it covers the whole map.
- **Not yet**: amber above the driver's limit waits for item 7.
- **Tests**:
  - `SplitEverydayTest`: GPS 41.6 → "42 km/h", the adapter, the simulator → dash, 2.2 → 0, none → dash, the adapter's change
    without a fix.
  - `SpeedPickTest`: the rule, and that the card is clear of the bottom row.
- **Not verified**: how the number reads at a glance on the S24 and the unit, and the GPS speed's lag against the car's speedo.

## Company loop, round 1: abandon() for meg, and the drive testers' findings

- **`MegNavigator.abandon()`** (12433ab): Meg closed mid look-up stops the look-up, and any route still being worked out for it. Its
  late answer reaches nobody, so no Google Maps and no line from her. A drive already under way goes on. The GPS held for the look-up
  rests. Test: `MapsEverydayVoiceTest.anAbandonedLookUpStopsAndItsAnswerReachesNobody`.
- **Drive findings**, each with the tester's own test from `claude/team-qa-drive` (copied into `DriveWeekMapsTest` and
  `DriveWeekSplitMusicTest` with `DriveWeekRig`):
  - **3, tunnel**:
    - `GeoFix.atMs` comes from the fix's own time. After 10 s without a fix while guiding, the note under the turn card says "GPS
      signal lost: the distance shown is old".
    - It is read again every second (`rememberElapsed`, on the main thread's handler, so it follows a test's clock too).
  - **4 and guard G-13, a drive nobody ends**:
    - Not moving for 40 minutes with a drive on ends it: the route, the saved drive and the GPS.
    - A minute stood still in a jam does not, and a 40-minute standstill is rare.
    - With no internet, the router is asked again after 20 s, doubling to 5 minutes, and not at all once the drive ends. The guard
      counted 1,029 requests in six hours; now at most 12.
    - Both run on `Watchdog`, a small job in OpenNav's own scope, so it stops with OpenNav.
  - **8, basement typing**: an old fix's speed no longer locks the keyboard.
  - **13, arriving underground**: "You have arrived" for a minute, then Idle on a timer, with no further fix needed; the GPS rests.
  - **19, last stretch**:
    - The turn card counts down to the destination by its name ("Toit Brewpub", ", on the left" when the router says). "You have
      arrived" is only the Arrived card's.
    - The router's arrive step without a side now reads "Your destination is ahead" (for Meg's facts as well).
  - **15**: the split screen's player is headed with the app that plays (Spotify), and "YouTube Music" before anything plays.
  - **16**: a live stream says "Live" in place of the bar and 0:00 / 0:00.
- **A test-rig note**:
  - `MapsEverydayVoiceTest.network()` now runs only the current tasks. `advanceUntilIdle` also jumped OpenNav's 40-minute timer and
    ended every drive.
  - OpenNav's timers are virtual-time in every test that drives it.
- **Not verified on a device**:
  - That Android keeps delivering fixes behind other apps for the 40-minute rule.
  - How a real tunnel's last fix ages on the S24 and the unit.

## The whole route at a glance

- **By voice**:
  - "show me the whole route", "poora rasta dikhao", "pura route dikhao", "route overview": `CockpitAct.MapWhole` (the act in
    CockpitTalk, its phrase in CockpitPhrases, the map side in CockpitActs).
  - With no route she says so: "There's no route on the map to show."
  - Three phrases came off ControlPhrasesTest's left-to-chat list, since they are understood now.
- **By touch**: a route button left of the zoom buttons, while guided, toggles between the whole route and following.
- **The view**:
  - `MapCamera.whole` with `showWhole` / `followAgain`. MapLibre fits the route, the car and the destination, flat and north up,
    with 96 px of room.
  - It follows the car again by itself after 12 s (`WHOLE_MS`), or as soon as the route ends.
  - A drag ends it where the driver left the map.
  - The sketch fallback (offline first run) does not fit the route; there the button only stops following.
- **AppStarts** (home's helper): `OpenMaps.locationSettings`, `OpenMaps.appSettings` and `ScreenService`'s app launch now open full
  screen through `AppStarts.start`.
- **Not verified on a device**: how the fitted view looks with the turn card and the trip bar on the S24 and the unit.

## Company loop, round 2: team home's two seams, and stops on our own map (item 14, the core)

- **Arrival time, one door** (`data/ArrivalTime.kt`): `fun interface ArrivalTime { fun shown(routerS: Double, nowMs: Long): Double }`.
  - Today it is `ArrivalTime.ROUTER`, the identity.
  - Everything goes through `Navigator.arrival`: the trip bar's time left and clock, Meg's `guide` eta, and the spoken "Starting route
    to X, 23 minutes".
  - `OpenNav.arrival` is a `var`, so team home sets it from its own files.
- **A guided trip finished** (`Navigator.finished: Flow<GuidedTrip>`, `GuidedTrip` in `data/ArrivalTime.kt`): sent once when a guided trip
  arrives. A drive ended by End, or by itself, sends nothing. It carries:
  - `routerS`, `drivenS` (monotonic clock) and `startMs` (wall clock);
  - `rerouted`: any later route, a stop added or taken off, or a restart in the middle;
  - `stoppedLong`: 5 minutes standing still at once; a red light is not one;
  - `simulated`: a fix from a mock location provider. `GeoFix.mock` is new and is read in LocationFeed.
  - The log is `source/TripLog.kt`.
- **Stops** (`source/TripStops.kt`, `StopBook`/`StopNote` in `data/Route.kt`):
  - Up to 3 stops, in the order said, all in one OSRM request with via points (`RouteSource`).
  - A kind of place ("petrol pump") picks the one ahead that is least off the route, never one behind. A name picks the place named.
  - `StopNote.Added(place, addedMin)` comes once the new route is there.
  - If no route comes, the old route goes on and the note is `NoRoute`.
  - If the search itself does not come back, the note is `NotSearched`, not "nothing found".
  - A stop reached (within 40 m, on the route) drops off with `Reached(place, next)`, and the drive goes on.
  - A reroute and a restart (`nav.stops` in NavStore) keep the stops left. End and a new destination clear them.
  - Meg: `MegNavigator.navigate(dest, stops)` now stays on our map. `stopNote` is the reply for her (name and minutes).
    `removeStop(next)` takes the next or the last-added stop off.
  - **On screen**: the stops left are stacked on the left of the map, above the speed and in order from the top. Each shows a
    number, the name, and a 56 px cross that takes that stop off; the route is then asked again through the rest. Three in a row
    cut the names to two letters, so they are a column. Both maps draw each stop as a smaller dot in the route's colour; the
    destination keeps its own dot.
  - **A stop reached**: she says "Shell Indiranagar reached. On to Toit." (`NavPrompts.reached`, said through
    `NavVoice.tell`). It is quiet when muted.
- **Tests**: TripSeamsTest (7) and TripStopsTest (10). Both run on recorded answers, and TripStopsTest includes a storm that loses
  the network at every step. Also one more test in OpenMapsNavigatorTest (removeStop). Its "stops go to Google Maps" line came out,
  because stops are ours now.
- **Not verified on a device**:
  - whether a mock-location test drive on the unit really reports `isFromMockProvider`;
  - how the stop dots look on MapLibre (Robolectric cannot run GL). The chips were looked at in a Robolectric picture only, not on
    the unit or the S24, by day or night;
  - a real stop added by voice against the live OSRM and Nominatim. The tests use recorded answers.

## Company loop, round 2: the route kept across a restart (item 17, the route half)

- **The route itself is kept** (`source/RouteFile.kt`, `filesDir/nav-route.json`):
  - It is written whole through Android's `AtomicFile` each time a route comes back. A power cut mid-write leaves the old route or
    the new one, never half.
  - It is forgotten with the drive: End, arriving, or a drive too old to resume.
- **After a restart**: if the drive resumes (destination younger than 2 h) and the kept route is for that destination and younger
  than 2 h itself, guiding goes on at once along it. It needs no network and no new request while the car is on the route. Its trip
  counts as rerouted for team home's `GuidedTrip`.
- **Damaged = none**: a file that does not parse, or that breaks any rule of a route, is no route. That covers an unknown turn, a step
  or stop off the line, a point off the earth, an odd number count, a negative time, a newer format, another destination, or an
  unset clock. The drive then waits for the GPS and asks for a route as before.
- **Off the route with no network**:
  - The note stays "No signal: following the last route"; qa's DriveWeekRoundTwoTest reads it.
  - She says "Off the route. A new route needs a signal" once, and again only after the network came back.
  - The old route stays drawn.
  - NavPromptsTest's reroute case now expects this line (it was silent before).
- **Tests**: RouteKeptTest (7). It covers a restart 90 minutes later with no network, guiding along the kept route with nothing
  asked. It also covers the signal line said once, a route over 2 h old, six damaged files, another destination, End and arrival
  forgetting it, and a new route replacing the old one whole.
- **Not verified on a device**: a real power cut on the unit mid-drive, and the time it takes to read the file at start-up there.

## qa-drive round 4: maps' findings 34, 40, 42 and 43

- **34, a direction that cannot be said** (`TtsNavSpeaker`, NavVoice.kt):
  - With no engine, or one that fails to start, the waiting line is told over to the audio arbiter. Before, it counted as speaking
    for ever, so Meg waited and the music stayed lowered.
  - A line the engine never ends (it died mid-line) is ended after 8 s plus 120 ms a letter. That guard goes with the next line,
    `stop` and `shutdown`.
- **40, a start with the clock not set**: the stops are written only when they change, never the empty list a start begins with. So
  the drive kept on purpose keeps its petrol stop for the next start.
- **42, two stops asked for quickly**: the second waits until the first one's route is there. Then it goes on the route and gets its
  own answer and its own minutes. Searches on their way count towards the three. End or a new destination answers anything still
  waiting with `NoTrip`.
- **43, a stop taken off before its route came**: it is answered with the new `StopNote.Removed(place)`, never `Added`. Meg's
  StopReplies got one line for it: "Okay, X is off the route."
- **Tests**: qa-drive's DriveWeekFourRulesTest (aDirectionThatCannotBeSaidDoesNotSilenceMegAndTheMusic,
  aStartWithTheClockNotSetKeepsTheStopsWithTheDestination, twoStopsAskedForQuicklyAreBothAnswered,
  aStopTakenOffBeforeItsRouteCameIsNotSaidToBeAdded) pass now. I did not edit them.
- **Not verified on a device**: a unit with no TTS engine, and an engine dying mid-line. Only the shadow engine's ERROR was tested.
- **The lead's extra check: a stop taken off with no signal.**
  - Before: the chip went, but the line kept going through the stop. A new route came only once the car left the line.
  - Now `TripStops.passing` says when the line still goes through a stop ahead that is off the list. OpenNav then asks again on
    the usual schedule: 20 s doubling while offline, and at once when the signal is back. A restart on the kept route does the same.
  - Tests: TripStopsTest.aStopTakenOffWithNoSignalLeavesTheLineUntilTheSignalIsBack and
    aRestartOnAKeptLineThroughAStopTakenOffAsksAgain. Both fail without the change.

## qa-drive round 5: maps' findings 49, 50 and 51

- **49 and 50 have one cause.** The route guided and the stops wanted could differ, and nothing compared them. That happens when a
  stop is taken off with no signal, or when the engine goes off while the route through a new stop is on its way.
  - Now `Route.goesThrough(stops, alongM)` (data/Route.kt) compares them on every fix. While they differ, the router is asked again
    at the growing gap of the other retries. This holds also after a restart on the kept route.
  - With no signal, the note says "No signal: the route changes for your stops once there is", in place of "following the last
    route".
- **51, the arrival at a stop names the stop.** Approaching the pump, she says "In 500 metres, HP Petrol is ahead", not "your
  destination is ahead". The turn card shows the stop's name too (`Route.arrivalName`).
- **Tests**: qa-drive's DriveWeekFiveRulesTest passes now (7 of 7), and I did not edit it. Also new: OfflineNoteTest, and my
  TripStopsTest cases for 49.
- **The gate**: I ran the targeted tests (134 across the maps suites and qa's week 4 and 5), detekt and lint (0 errors), as the lead
  asked. The lead runs the full gate.
- **Guard's finding, by reading:** a route request still on its way when the drive ended wrote `nav-route.json` again when it came
  back.
  - Now the route is kept on the main thread, after the request is known to still be the drive's. A request cancelled by End or a
    newer destination never gets there.
  - Test: RouteKeptTest.aRouteThatComesBackAfterEndIsNotKept. It fails with the old placement.
- **Merged meg's c013a62** (`OpenMapsNavigator.running`, `guide` through it, the new `trip`). I looked it over and it is fine.

## Company loop, round 3: "Set this as home"

- **By touch**: Search, then "Set home" or "Edit" on Home or Work, then **Here**. That saves where the car stands. Edit was the
  driver's own choice to replace it, so Here does not ask again.
  - With the GPS resting, the line reads "One moment, finding where we are" while it waits.
  - When it cannot save, the line says why: "No position yet: is location on?" or "Only within 120 m: wait a moment".
  - Closing the banner cancels the wait.
- **For Meg**: `saveHere(kind, replace = false, done): SaveWait` on `PlaceBook` and `MegNavigator`, plus `saved(kind)`. It is read
  through `running`, so the map is never built to answer it.
  - `done` gets one answer on the main thread: `Saved(place)`, `Taken(current)` (nothing changed), `NoFix`, `Rough(accuracyM)`
    or `NotHere`.
  - The answer comes before the call returns when it is known at once. Otherwise `SaveWait.waiting` is true.
  - `cancel()` saves nothing, answers nothing, and lets the GPS rest.
  - `Stale` is kept but no longer answered.
- **A resting GPS** (parked at home, the map not on screen):
  - The GPS is woken under its own hold ("save-here", apart from a drive's), and the call waits up to 10 s for a fix younger than
    10 s and closer than 50 m.
  - A rough fix waits on for a better one; at 10 s the answer is `Rough`, or `NoFix` if there was nothing.
  - The hold is let go however the wait ends: saved, failed, cancelled, or the map closed.
- **Nothing leaves the unit**, by the lead's rule: no lookup names the place. A recent destination within 50 m lends its name ("Toit
  Brewpub"); else it is "Saved here, 23 Dec".
- **Kept** like any saved place (NavStore), so "take me home" drives there after a restart. `GeoFix.accuracyM` is new, read in
  LocationFeed.
- **Tests**: SaveHereTest (8). Among them: no request at all, and the GPS woken, then resting, on every way the wait ends.
- **Not verified on a device**:
  - the unit's real accuracy figures (50 m stays until there are figures);
  - how long the unit's cold GPS takes in a garage: 10 s may be short there.

## Company loop, round 3: which lane to be in (item 18)

- **What it shows**: a row of lane arrows grows under the turn card's words. The lanes the route can take are bright, the others
  faint, and a lane painted with two arrows (straight and right) shows both. The card grows by the row, so the notes under it move
  down with it. It never covers the turn text, the stop chips or Meg.
- **Only when it helps** (the lead's change): the row shows only if at least one lane is NOT for the route. "Every lane goes your way"
  shows nothing. So it shows seldom in Bengaluru: our two recorded routes with lanes have every lane for the route, and are kept as
  tests that nothing shows.
- **The rule** (`Route.lanesAhead`):
  - The lanes come from the next junction ahead that has any. That junction must be within 1 km, and must not be past the next turn.
  - The car must be on the route, and no new route can be coming.
  - Up to six lanes. A wider road, or a junction with none, shows nothing; there is no guess.
- **Parsing**: `parseRoute` keeps every intersection's `lanes` (`RoadLane`, `LaneSpot`), pinned to the line.
  - In our recordings the router sends lanes only at junctions the route passes straight through. It sends none at a turn itself.
    So what shows today is "all three lanes go your way" before such a junction.
  - The kept route (item 17) does not keep lanes. After a restart they come back with the next new route.
- **Tests**:
  - LanesTest (6) runs on the recorded Phoenix Marketcity and petrol pump routes (nothing shows) and on a route with no lanes.
    It also uses a route MADE UP from the Phoenix recording, with a left lane not for the route: within 1 km only, up to six, and
    none off the route or past the next turn.
  - SplitEverydayTest.theLanesShowUnderTheTurnWhereTheRouterKnowsThem: on that made-up junction, one faint and three bright 300 m
    out, none 1.8 km out.
- **Not verified on a device**: how the 44 px lane tiles read on the unit and the S24, by day and night. A Robolectric picture was
  looked at.
- **qa-drive round 6, finding 61, and parked only** (lead's message, 08:23):
  - With only "approximate" location allowed, Here and Meg get `SaveHere.Imprecise` at once, and the GPS is not woken. The banner
    says "Allow precise location for Cockpit in Android's settings". Before, it said "wait a moment", which never helped.
  - Over about 10 km/h (2.8 m/s), `SaveHere.Moving`: "Home and Work are saved parked, not while driving". Nothing is saved, and a
    wait ends at once on a moving fix.
  - Tests: SaveHereTest.withOnlyApproximateLocationItSaysSoAtOnce and whileDrivingNothingIsSaved. qa's
    DriveWeekSixTest.withApproximateLocationHereSaysWhatWouldHelp passes.
- **qa-monkey round 5, findings 30 and 31** (the lead's message, 08:27):
  - 31: waits for "set this as home" that overlap (the banner and Meg) share one GPS hold. The GPS goes on with the first and rests
    with the last, so the first to end no longer turns it off for the other. qa's HereStormTest passes, both tests.
  - 30: lanes are read from a capped amount of the answer. That is the first 300 junctions of a step, each searched for within 400
    points of the line and kept only within 30 m of it, and 200 junctions with lanes at most for a whole route. The route itself is
    untouched. The 4 MB hostile answer now reads in about 2.4 s here, most of it the line itself, against over 20 s before. qa's
    HostileFilesTest.aFourMegabyteAnswerFullOfLanesIsReadInTime passes.
