# Night review, 24 December 2026: maps

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## M1. The car on the real map is a one-colour disc with its arrow painted out

Value 5, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/test/java/dev/kuntal/cockpit/ui/theme/PaletteContrastTest.kt

**Seen:** MapLibreSurface.kt sets foregroundTintColor. In MapLibre 13.0.2 the GPS marker (maplibre_user_puck_icon.xml: halo, white disc, blue arrow in one vector) is turned into a bitmap with that one tint, so the arrow gets the disc's colour. Read in the library's LocationLayerController bytecode; not seen on a device.

**Do:** Own arrow drawable as gpsDrawable, tinted ink.car, over a disc as backgroundDrawable, tinted ink.carEdge; enableStaleState(false). The library shows the background layer in GPS mode (checked in SymbolLocationLayerRenderer.show), so two layers work. Test that arrow against disc is at least 4.5:1 in every look, and look at it once on the S24.

## M2. A cell-tower position takes over after 10 s without GPS and can reroute the drive

Value 5, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/LocationFeed.kt, app/src/main/java/dev/kuntal/cockpit/data/MapMath.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt

**Seen:** Confirmed in code, not run. LocationFeed.kt drops a network fix only while the last GPS fix is under 10 s old (GPS_FRESH_NS); after that any network fix becomes the car's position. OpenNav.follow ignores accuracy, so three fixes more than 60 m off the line (OFF_FIXES = 3) ask for a new route from the wrong place. The 'GPS signal lost' note checks only the fix's age, so it goes away.

**Do:** 1) Add rough = accuracyM over 100 m to GeoFix. 2) In LocationFeed.onFix, once a GPS fix has come in this run, ignore a rough network fix until the GPS has been silent for 2 min; a network fix without accuracy, or before any GPS fix, still passes. 3) In OpenNav.follow a rough fix does not move progress, count towards offCount, reach a stop or arrive. 4) The note is also shown for a rough fix, in words: 'Weak GPS: position is only within 800 m' (the fix's own accuracy). Show it on the idle map too. Test: GPS on the line, 11 s of silence, then three network fixes 600 m off with accuracy 800 give no router request and the note stays.

## M3. Before a U-turn on a divided road the car snaps to the opposite carriageway: the U-turn is skipped, or the drive ends as 'arrived' across the median

Value 5, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/test/java/dev/kuntal/cockpit/data/RouteBreakTest.kt

**Seen:** Confirmed. RouteProgress.of (data/Route.kt) picks the segment by distance only, looks 250 m ahead, and lets a later pass win when it is 0.5 m nearer. It then drops everything more than 40 m behind, so the car cannot snap back. OpenNav.follow tests arrival before wrongWay. I re-ran it myself on the recorded osrm_petrol.json (its U-turn is 210 m before the end). With independent 5 m noise the car was past the U-turn before reaching it in 92% of 300 runs, and in 59% with 3 m. With the route cut 110 m after the U-turn, 42% ended as arrived too early. My noise model is harsher than real GPS, but the effect is real. Driver: no 'Make a U-turn', then 'New route', or 'You have arrived' with the place across the median.

**Do:** Give RouteProgress.of an optional heading. With one, leave out segments of 5 m or more that point over 100 degrees away from it. If nothing is left within 120 m, use today's search, so turning back is still caught by wrongWay. OpenNav.follow passes f.bearing while moving, else the last moving bearing; clear that in go() and stop(). Require !wrongWay for arrival. Tests: osrm_petrol.json with seeded 5 m noise never reaches a segment past the U-turn early; the same route cut 110 m after it never says Arrived early; a hairpin still follows.

## M4. The car on the real map is a flat one-colour disc: its direction arrow is painted over

Value 5, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SketchMap.kt, docs/teams/maps.md

**Seen:** Confirmed in the shipped android-sdk-opengl 13.0.2. In GPS mode styleBitmaps builds the car from gpsDrawable plus foregroundTintColor, and BitmapUtils.getDrawableFromRes calls Drawable.setTint. maplibre_user_puck_icon.xml is one vector with a halo, a white disc and the arrow, so one tint hides the arrow. MapLibreSurface.puck sets that tint. The library's defaults have enableStaleState true with a 30 s timeout, and the stale tint is never set, so after 30 s without a fix it becomes the stock white and blue marker. In Dial, the default, the disc is cream on a light map. Not seen on a device; no test picture draws the real map. Driver: a blank blob that points nowhere.

**Do:** Draw the car into a bitmap about 56 dp wide: SketchMap.drawCar's arrow in the car colour, a 3 dp contrasting edge and a soft dark ring. s.addImage("cockpit-car", bmp) before the location component is activated or restyled. Then .gpsName("cockpit-car").foregroundStaleName("cockpit-car").enableStaleState(false), and drop both tint calls (these builder methods exist in 13.0.2). Redraw when scene.ink changes, not only on a new style. Keep the drawing in its own function, and test arrow against edge at 3:1 or more for every theme, day and night. A world can later supply its own marker under the same image name.

## M5. By day the route is drawn in dark-dashboard colours on a light map: grey in Dial, pale amber in Starlite

Value 5, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SketchMap.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt

**Seen:** Confirmed. scene() in SplitScreen.kt takes route = p.blue, casing = p.bg, car = p.cyan. MapLibreSurface chooses DARK or DAY ('liberty') by night only, so every dark theme draws on the light map by day. Dial's blue is 9C988C, a warm grey, and Dial is the default; Starlite's is E0A52E. The line is a fixed 7 dp in an 11 dp edge at every zoom, while the sketch uses 12 and 18. SketchMap paints palette.bg as land, so its streets (p.s2) nearly vanish in the light worlds (Konkan E3D3AE against E6D4A9). Driver: the way to go looks like one more road.

**Do:** Add a pure MapInks.of(palette, lightMap). On a light map take the theme's most colourful route tone (Dial: its orange; Starlite: its teal), darken it in the same hue to 4.5:1 on white, with a white casing and a thin dark outer line. On a dark map use a bright tone with the bg casing. Destination at least 2:1 from the route. Widths by zoom with Expression.interpolate: 6 dp at 12, 13 at 16, 22 at 19, casing about 5 dp wider. In SketchMap, lightMap means its bg is light, and streets need at least 1.6:1 on land. A test loops over Themes.all, day and night.

## M6. "Find restaurants nearby", food, chai and plurals are not searched near the car

Value 5, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/PlaceQuery.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/test/java/dev/kuntal/cockpit/data/PlaceQueryTest.kt

**Seen:** Confirmed. PlaceQuery.KINDS has eight kinds, matched as whole text: no food, cafe or mechanic, and 'petrol pumps' and 'atms' are missing. ActForms advertises 'petrol, ATM, food, chai, coffee' and MegHarness tells the model to use 'find restaurants nearby'. The grammar takes off 'nearby' and MegEffects calls n.search(bare word), so nearest is false. OpenRoute.around then uses one box of about 50 km, does not sort by distance, and falls back to the whole world. Driver: hungry, gets places in the engine's order, some possibly 20 to 40 km off.

**Do:** 1) Add kinds restaurant (food, khana, dhaba...), cafe (coffee, chai, tea) and car_repair (mechanic, garage, puncture), and plurals for every kind. 2) Kind holds a set of accepted OSM types. Asking for 'restaurant' may still not return fast_food places; check one live answer per new word before relying on it and record it for the tests. 3) Add nearest: Boolean = false to Navigator.find, PlaceFinder.find and OpenRoute.search. OpenMapsNavigator.search passes true: growing circles, closest first, never the whole world. Tests: every word in the ActForms hint, the plurals, the boxes and the order.

## M7. A new stop always goes last, so a pump just ahead sends the car to the far stop first and then back

Value 5, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/test/java/dev/kuntal/cockpit/source/TripStopsTest.kt

**Seen:** Confirmed. TripStops.start() does _list.value + a.place, and OpenRoute.route sends the vias in list order. leastDetour works out alongM and throws it away. Driver: with Nandini 15 km ahead, 'add a petrol pump' 2 km ahead routes to Nandini, back to the pump, then forward again.

**Do:** In start(), insert by position: RouteProgress.of(now.route, place.at)?.alongM, before the first listed stop whose along[pointIndex] (from now.route.stops) is greater. If either is unknown, append as now. failed() works by place and remove() by index, so both still work. 'Remove the last stop' then means the last on the road: update the comments. Tests: a stop at 2/3 then a pump at 1/2 gives [pump, stop] and that order in the request; one beyond the first stays last; a failed route restores the old list.

## M8. The route line is grey in Dial, and dark looks open a bright map by day

Value 4, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/test/java/dev/kuntal/cockpit/ui/theme/PaletteContrastTest.kt

**Seen:** SplitScreen.kt about line 329 takes the route from blue/sky. In Dial that is a grey at 2.88:1 on white. The night route is also pale grey in Night Post, Ukiyo and OLED.

**Do:** Do both parts together: route = p.accent, and looks with a dark background (luminance under .5) use the dark map style by day too; both styles are already kept offline. The accent alone would put yellow or orange on yellow main roads. Check in sun on the S24: if the dark map is too dim, keep light tiles and give only the grey-route looks a coloured route. Test over Themes.all: route against its casing at least 3:1 and saturation at least .35.

## M9. The daily drive takes three taps: Home and Work are hidden inside the search panel

Value 4, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeSettings.kt

**Seen:** Confirmed. SavedRow (Home and Work) exists only inside SearchPanel; the idle map offers only 'Set destination' and 'Where to?'. HomeLink.GoHome and GoWork exist but are not in the default links (data/HomeLayout.kt), so an owner who never opens Edit Home does not find them.

**Do:** On the idle map add a second row under WhereTo, at y = 16 + WHERE_H + 8 = 88, with a 56 px high pill for each saved place. Show it only when location is allowed and there is no route and no Google guidance. Reuse SavedPill with y and width parameters, without Edit; a tap calls nav.go(place). Leave out an unsaved place, and drop the row when neither is saved. Return the extra height from topCard so the notes move down. Add one help line on the Home settings page. Leave stored layouts and defaults alone. Tests: one tap starts the route; no row with nothing saved; nothing overlaps the location cards or notes.

## M10. 'Where did I park?' can store a cell-tower position as the exact spot

Value 4, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/LocationFeed.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/data/Parking.kt

**Seen:** Confirmed in code, not run. LocationFeed.fresh() returns a bare LatLon and drops the accuracy, and a network fix counts when no GPS fix has come. The stop fix in CockpitViewModel.kt takes the first fresh one and lets the GPS go. ParkingTalk then speaks a distance from it as fact.

**Do:** Give LocationFeed.fresh a maxErrorM parameter that rejects fixes with a larger known accuracy, for the held fix and the remembered ones; among the remembered fixes take the newest that passes. Use 60 m for the stop fix, the start fix and the trip-saved call. The wait then runs on to a real GPS fix or its 60 s. With none, the spot is cleared, as today, and Meg says she doesn't know. Tests: a network fix with accuracy 1,500 and 20 s later a GPS fix with accuracy 8 stores the GPS one; a rough fix alone stores no spot.

## M11. 'Food', 'chai' or 'dhaba' on the way adds the first place with that word in its name, even one behind the car

Value 4, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/PlaceQuery.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/LooseRoute.kt, app/src/test/java/dev/kuntal/cockpit/data/PlaceQueryTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/core/LastRoundTest.kt

**Seen:** Confirmed in code, not run. PlaceQuery's KINDS has no food, tea or coffee, although ActForms offers 'petrol, ATM, food, chai, coffee'. TripStops uses the least detour only for a kind and otherwise takes found.firstOrNull(), with no check that the place is ahead. An empty search in the box is repeated without bounds. LastRoundTest.kt:25 shows 'raste mein kahin chai pilwa do' does become AddStop("chai").

**Do:** Add two kinds to PlaceQuery: food (food, khana, restaurant, dhaba, lunch, dinner, breakfast, nashta) and tea or coffee (chai, tea, coffee, cafe, tea stall). Let a kind hold a set of OSM types so parsePlaces accepts any of them; TripStops then uses the least detour. For a stop that is a name, prefer results ahead on the route. Correction: when none is ahead, take the least detour and not nothing, but never the unbounded search. PlaceQueryTest.kt:48 expects no label for cafe and must change. LastRoundTest.kt:25 expects chai to be asked about first (Loose); check whether the new kind changes that in LooseRoute. Build together with the petrol pump finding (same files). The break-reminder offer can follow later.

## M12. A petrol pump just behind the car hides every pump ahead: 'I found no petrol pump near the route'

Value 4, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/test/java/dev/kuntal/cockpit/source/TripStopsTest.kt

**Seen:** Confirmed in code, not run. OpenRoute searches a kind in rings of about 3, 10 and 50 km and stops at the first ring with any result. TripStops.leastDetour drops places behind the car only afterwards. One pump 1 km back therefore empties the list and the wider rings are never asked. leastDetour also has no limit on how far off the route a place may be.

**Do:** For a kind while guiding, search around the car first. If the least detour is nothing or more than 1.5 km off the route, search around the route's own points 8, 20 and 40 km further on, one request at a time with the existing 1.1 s gap, at most 4 in all. Take the first place ahead within 1.5 km of the route, else the least detour found. Say 'not found' only after that; a failed request stays 'not searched'. Tests: a pump behind in the first reply and one ahead in the second gives the one ahead; nothing anywhere gives not found after 4 requests; ending the drive halfway stops the search.

## M13. On the map, the turn instruction and arrival time are the smallest words on screen

Value 4, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitSpeed.kt

**Seen:** Confirmed in code: the instruction is 22 sp under a 50 sp distance, distance and arrival are 18 sp at 80 % text below a 20 sp destination name (SplitScreen.kt), and km/h under the map speed is 15 sp (SplitSpeed.kt), under the project's own 18 sp floor. The km/h size is visible in Maps@Dial+day.png; no review picture shows active guidance.

**Do:** In TurnText: distance 46/50 at y 10, instruction 26/30 SemiBold at y 62, two lines ending at 122 inside the 128 px card; drop back to 22 only when the text does not fit two lines. In TripBar: sub line 22/26 condensed at full p.text, destination name 18/22 in p.dim. Check '21:41 · from your drives' beside a '1 h 24 min' lead, the tightest case. In SpeedBadge: unit 20/22 under a 44/46 number, still inside the 96 px badge. Render the map with a route on, since no picture covers it yet.

## M14. Muting the music also silences the turn directions and Meg, and nothing says so

Value 4, size M, risk (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt

**Seen:** Mute and level 0 act on STREAM_MUSIC. The prompts use USAGE_ASSISTANCE_NAVIGATION_GUIDANCE (NavVoice.kt) and Meg uses USAGE_ASSISTANT, which Android normally puts on the music stream's volume (platform knowledge; a vendor unit may differ). NavVoice checks only its own mute, and SplitScreen's VoiceButton draws from voiceMuted alone, so it shows a sounding speaker while the directions are silent.

**Do:** Say it on screen and move no sound unasked. (1) Give SplitMap a soundOff lambda from volume.muted. VoiceButton shows Ic.Mute in the warn colour when voiceMuted or soundOff is true. A tap while soundOff unmutes the volume and turns the directions voice on. (2) When volume.muted turns true while a route is guiding, post one notice in the notice band: "Directions are silent too". (3) While guiding, Replies.muted() becomes "Muted, and so are the directions.", which she shows as a caption. Test: guiding and muted shows the icon and one notice, and a tap brings both back.

## M15. Our own map gives no cue for a turn during a whole phone call, and can talk over the ringing

Value 4, size M, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/source/NavVoice.kt, app/src/main/java/dev/kuntal/cockpit/data/NavPrompts.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegWatch.kt

**Seen:** TtsNavSpeaker.say returns silently in MODE_IN_CALL and MODE_IN_COMMUNICATION. NavPrompts.turn has already set said = band, so a band that passes in the call is used up. The same test leaves out MODE_RINGTONE, which CallGate.inCall covers, and AudioArbiter.hold ignores a refused focus, so a line due while the phone rings is played. Silence in a call is a written choice (docs/teams/maps.md); the missing cue is not discussed there.

**Do:** (1) Replace the mode test with the shared PhoneCalls check, so ringing is quiet too. (2) In a call, for the urgent 'now' band only and never while muted, play one short soft double tone. Play it as a short sound with the navigation-guidance usage, not with ToneGenerator, which takes a plain stream type. (3) When the call ends, have NavVoice clear NavPrompts' said for the current step, so the next fix says the right band with today's distance; no old line is kept. Tests: ringing says nothing; an urgent line in a call gives one tone; mute gives none; after the call the current step is said once. Which speaker the tone uses in a hands-free call must be tried in the car.

## M16. A search that finds nothing is silent by voice and a dead end by touch

Value 4, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegEffects.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/Replies.kt

**Seen:** Confirmed. Meg says 'Looking for X near you'. OpenMapsNavigator.search always returns true and gives no answer back. SearchFollowsNav opens the panel only for non-empty results, and PlaceSearch.failed is read only inside the closed panel. SearchFailed has no button for NotFound. Driver: with no signal, asks for a pump, hears 'Looking for...' and then nothing.

**Do:** 1) SearchFollowsNav also opens the panel when !busy && failed != null and no drive is on. Mark searches made by navigateTo with a `drive` flag and skip those. 2) Give MegNavigator.search an answer callback; she says one line through turn.later: 'I found no petrol pump near here' or 'No internet, so I can't search now'. 3) For NotFound and Server add a 'Look in Google Maps' button, opened only on a tap. 4) Test all three failures by voice. Build it after the 'find restaurants nearby' change, which touches the same functions.

## M17. Only six answers are asked for: MG Road fills the list with itself, and "nearest" may not be the nearest

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenRouteBengaluruTest.kt

**Seen:** Confirmed on the recorded answers. SEARCH_LIMIT is 6, applied before the type filter and the distance sort. nominatim_mg_road_bounded.json is six 'Mahatma Gandhi Road', nominatim_indiranagar_bounded.json five 'Indiranagar', nominatim_fuel_3km.json exactly six pumps in no distance order, and nominatim_atm_3km.json has two arts centres among its six. The screen shows four rows. Driver: four identical rows for MG Road, or sent past a closer pump.

**Do:** Ask for limit=40 when nearest and 15 for a name; still one request. After named() and the sort, drop a place with the same lowercased name as a kept one within 1.5 km for names, or 100 m for kinds. Cut to 6 for the search list only: TripStops must get the whole list, or six near pumps that are all behind the car hide one ahead. Never merge nameless places by their label alone beyond 100 m. Tests on the recordings: MG Road one row, Indiranagar at most two, fuel order unchanged, larger limit in the URL.

## M18. On a drive, "add a petrol pump" can answer "none near the route" when the only ones close by were just passed

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/test/java/dev/kuntal/cockpit/source/TripStopsTest.kt

**Seen:** Confirmed. TripStops.add searches around the car. OpenRoute.around stops at the first circle with any result (0.03 degrees, about 3 km), and leastDetour then drops everything more than 50 m behind. All behind gives NotFound at once, and the 10 and 50 km circles are never asked. Driver: low on fuel 2 km past a pump, told there is none though the next may be 6 km on.

**Do:** When the query is a kind and leastDetour(found) is null, search again around points on the route ahead of the car, 8 km and then 25 km (from route.along, capped at the destination), 1.1 s apart, and take the first non-null leastDetour. Say NotFound only after those; if a later search has no signal, say NotSearched. Check that the trip is still the same after each wait. Do it after the larger limit above, which already cures some cases. Tests: all behind plus one 8 km ahead gives Added; nothing anywhere gives NotFound; a drive ended between searches gives NoTrip.

## M19. A road that only changes its name counts as a turn, so the card hides the real next turn

Value 4, size S, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenRouteBengaluruTest.kt

**Seen:** Confirmed. parseRoute keeps every OSRM step, and 'new name' becomes 'Continue onto X'. I counted the recordings: every one of the 11 routes has 'new name' steps, 8 of 35 on the airport route, 5 of 16 to Indiranagar. Driver: on a straight road the big card counts down to a name change, and she says 'Continue onto' again and again.

**Do:** At the end of parseRoute, after the stops are pinned, drop steps of type 'new name' whose modifier is 'straight' or missing. Keep those naming a flyover, underpass, tunnel or bridge, worded 'Take the Domlur Flyover'. Leave 'turn straight' and 'new name' with a side alone. If step times are added later (the 'time left' finding), add a dropped step's time to the one before it. Tests on osrm_airport.json and on the via route, where Domlur Flyover must survive. Expected step counts in existing tests will change.

## M20. The U-turn arrow is drawn for the wrong side of the road: it curls left, and in India a U-turn goes right

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** Confirmed. TurnArrow draws the stem up at U_RIGHT 0.66 and the head coming down at U_LEFT 0.3. Every step in the recorded Bengaluru answers says driving_side 'right', so the router cannot correct it. Lane arrows and Google's card, when it has no image, use the same drawing. Driver: 'Make a U-turn' with an arrow towards the footpath when he must be at the median.

**Do:** Stem up at 0.3, down at 0.66, head at 0.66, behind one constant LEFT_HAND_TRAFFIC = true. Do not read the router's driving_side. Pixel test: the head is in the right half.

## M21. The route line can slip under flyovers and 3D buildings

Value 4, size S, risk (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt

**Seen:** The assumption is confirmed: addRouteLayers puts the route below the first SymbolLayer of any kind. As I also remember the Liberty family of styles, one-way arrow symbols come before the bridge layers and the buildings, but no copy of the style is here, so the order is unproven. Driver: on an elevated road the line would vanish under the deck where he must choose between ramp and service road.

**Do:** Anchor on the last layer that is not a SymbolLayer: addLayerAbove(casing, thatId), then addLayerAbove(line, ROUTE_EDGE); with none, addLayer. The choice goes in a pure function over (id, isSymbol) pairs, tested with a one-way arrow before the bridges and with no symbols. Log the layer ids once on a device to confirm the order and that the line shows over 3D buildings.

## M22. A stop cannot be added by hand: during a drive the map has no search at all

Value 4, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt

**Seen:** Confirmed. WhereTo shows only when nav is Idle; while guiding the card is NavCard. StopChips can only remove. Every SearchPanel row calls nav.go, which replaces the trip. Backlog 32 covers only pins shared from other apps. Driver: with a noisy car or no signal for her hearing, a pump by touch means ending the route.

**Do:** Add a 300x56 'Add stop' key at the end of the StopChips column while our map guides and fewer than 3 stops are on (never more than today's three rows). It opens SearchPanel in an adding mode: title 'Add a stop', four 56 px keys Petrol, Coffee, ATM, Toilet that call stops.add(kind), so they work while typing is locked, and no Meg row. A place row calls a new StopBook.add(place). SearchFollowsNav must not close it. The answer shows in the Notes line for 5 s. Coffee needs the new cafe kind. Test: a tapped row keeps route.to and grows the list by one.

## M23. "Keep this area" keeps only a tiny area at the map's normal zoom, and never says so

Value 4, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/OfflineAreas.kt, app/src/main/java/dev/kuntal/cockpit/data/OfflineKeeper.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt, app/src/main/java/dev/kuntal/cockpit/OfflineVoice.kt, app/src/test/java/dev/kuntal/cockpit/data/OfflineKeeperTest.kt

**Seen:** Confirmed. The kept bounds are the visible region at DRIVE_ZOOM 16, about 0.8 km wide on a unit at 1x density. On a phone it is smaller still, because MapLibre uses the phone's own density. OfflineWords.says gives a size but no width. One correction: whole zoom-14 tiles are kept and each is about 2.4 km wide, so the detail ends after roughly 2 to 5 km, not 1. Driver: before a ghat drive he says yes, it finishes in seconds, and he believes the hills are saved.

**Do:** 1) Pure OfflineAreas.sideKm(b), and the width in both questions ('about 1 by 1 km'). 2) When the view is under about 20 km wide, the main button is 'Keep 40 km around' (OfflineAreas.square, still through keeper.ask, inside the 3,000-tile and 50 MB rule), with 'Only this view' and 'Not now' beside it. 3) The same in OfflineVoice, remembering the bounds she named so that a yes keeps those. 4) Test with a 0.8 km view.

## M24. A kept area can never be updated, and may go blank once the map server moves to a new version

Value 4, size M, risk (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/OfflineMaps.kt, app/src/main/java/dev/kuntal/cockpit/data/OfflineKeeper.kt, app/src/main/java/dev/kuntal/cockpit/data/OfflineAreas.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt, docs/OFFLINE-MAPS.md

**Seen:** Confirmed in code: a finished area offers only Delete, start() and resume() skip finished ones, and invalidate is never called. From my own knowledge too, OpenFreeMap's tile addresses carry a dated version and MapLibre stores tiles by address, so going online after a renewal would point the map at addresses the kept tiles do not have. Not proven here. If true, kept maps quietly stop working within weeks of ordinary use, which is worse than old roads. Driver: the list still says it is kept, and the map is blank in the hills.

**Do:** First check on a device: keep an area, read url_template in MapLibre's offline database, and compare after the next map renewal. Then: an 'Update' button on finished rows and 'Kept 5 weeks ago: update it on Wi-Fi' after 14 days. OfflineStore.update(id) reads the old bounds, goes through keeper.ask, makes new regions, and deletes the old area only when the new one is Done. If the check proves the blank map, also mark an area as out of date as soon as the version differs. The driver taps it; never update by itself. Fake-store test: a failed update keeps the old area.

## M25. The arrival time is for an empty road, and nothing on screen or in Meg's answer says so

Value 4, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/DriveTimes.kt, app/src/main/java/dev/kuntal/cockpit/data/NavGuide.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/TripTalk.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt

**Seen:** Confirmed. BottomBar adds words only when the time is learned; otherwise it reads like '12 min / 7.2 km · 18:25'. DriveTimes' own comment says the router's time is for an empty road. guideOf drops whether the time was learned, so she says 'around 6:25 PM' flatly. Learning needs 5 drives in one of 10 slots, so the bare number is what he sees for weeks.

**Do:** The proposed line drops the distance for all those weeks, because the bar holds only one short line. Show '7.2 km · 18:25 at best' instead, which keeps the distance and fits. Add a nullable basis to NavGuide, set by guideOf for our map only, so she ends with ', without traffic' or ', going by your drives' in English and Hinglish; Google's times stay as they are. Settings row: '8 drives kept; used once 5 are at the same hours'. Tests: the bar's text both ways and one answer in each language.

## M26. After a dead zone the new route can come 5 minutes after the signal does, and a router hiccup at the start is never retried

Value 4, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenNavTest.kt

**Seen:** OpenNav.retryGap doubles from 20 s to 320 s, and offlineTries is reset only by a successful route. Nothing tells OpenNav that the network is back, although docs/teams/maps.md promises "at once when the signal is back". onFix retries Failed only for NetFail.Offline, so NetFail.Server waits for the driver's Retry.

**Do:** Fix the repeated "needs a signal" line first (its own item). 1) OpenNav.networkBack(): when Failed or Guiding offline, reset offlineTries and make the next fix due, at least 5 s after the last request. 2) OpenMaps registers a default network callback only while a drive is on and removes it at Idle. 3) Cap the gap at 60 s while the car moves, since a unit on a hotspot may get no callback; keep 320 s standing still. 4) Retry Failed(Server) with the same growing gap, and say so on the card. Tests: five failures, then networkBack plus one fix gives exactly one request; a 503, then 21 s and a fix, asks again.

## M27. No one-touch way to a petrol pump, and none to add one to a running route

Value 4, size M, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/PlaceQuery.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt

**Seen:** The search panel in SplitMapParts.kt offers a field, Home, Work, Meg and recent places, and typing is locked while driving. "Where to?" shows only when no route runs. The spoken search already knows petrol, ATM, parking, toilets and more (PlaceQuery.kt).

**Do:** Add a row of chips to the search panel: Petrol, Parking, ATM, Toilets, usable while driving. They run the same search as the spoken command, so no new service and no new data. Food would need a new kind in PlaceQuery, which has none today. During our own route let the driver open the panel, and a result is added as a stop. While Google Maps guides, hand it over as today. Keep the list at four rows.

## M28. When the network comes back, the route can wait up to five more minutes

Value 3, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/source/OfflineMaps.kt, docs/teams/maps.md

**Seen:** Confirmed in code, not run. The wait doubles from 20 to 320 s after each offline try and nothing in navigation listens for the connection; the only network callback is ConnectionWatch, for kept map areas. docs/teams/maps.md says it asks 'at once when the signal is back', which the code does not do. There is no Retry button while guiding, a Server failure on a first route is never retried by itself, and go() and stop() do not reset offlineTries.

**Do:** Add networkBack() to OpenNav: if the state is Failed (Offline or Server), or Guiding offline with the car off the line or its stops out of date, reset offlineTries and retry, but not within 8 s of the last request. In OpenMaps register a default network callback only while a drive is in one of those states, and call networkBack() on the main thread when the network is first reported as validated. Let ConnectionWatch take a lambda for this. Reset offlineTries in go() and stop(). Retry a Server failure at the same growing gap. Correct maps.md. Tests: five offline failures then networkBack() gives exactly one request; a second call within 8 s gives none.

## M29. One stray touch on End throws the route away, and with no signal it cannot come back

Value 3, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt

**Seen:** Confirmed in code. End calls nav.stop directly, and stop() clears the stops and saves null, which also deletes the kept route file. Nothing offers to resume. The destination stays in the recents, but choosing it needs the router again and the stops are gone.

**Do:** Keep End as one tap and make it reversible. When the state was Guiding, hold the route, stops and time in memory only for 20 s; go() and arrival clear it. resume() restores the stops, saves the destination and route file again and goes back to Guiding with no request to the router. While idle, show the existing note with its button: 'Route to Toit ended' and 'Resume'. It sits in the notes row, so it covers nothing. Leave a resumed trip out of arrival-time learning. Tests: End then Resume with the network off guides on the same route with the same stops; after 20 s the note is gone and nothing is left on disk.

## M30. On our own map a stop can be taken off by touch but never added

Value 3, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/source/TripStops.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt

**Seen:** Confirmed. While guiding, the top card has no search, the bottom bar has only End, and StopChips has only a cross. Adding a stop is reached only through Meg. The search panel shows 4 rows while 5 recents are kept.

**Do:** Add a 56 px plus button ('Add a stop') while our map is guiding, Google is not, and there are fewer than 3 stops. Show it only when the car stands or crawls (the search panel's typing limit) and close the panel when the car drives off, so the turn card is never hidden on the move. Open SearchPanel in a stop mode: Home, Work, a recent or a result calls a new StopBook.add(place), which skips the search and joins the waiting queue. Set MAX_ROWS to 5; five rows end at 658, inside the 664 card. Tests: plus, then a recent, gives one stop chip and the same destination; at 40 km/h the button is not there.

## M31. Saved Home or Work is wiped or replaced by a single tap, with no way back

Value 3, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/test/java/dev/kuntal/cockpit/ui/screens/SplitEverydayTest.kt

**Seen:** Confirmed. After Edit, Remove calls nav.save(kind, null) at once and a tap on any row saves that place at once (SplitMapParts.kt). No old value is kept. By voice the same change asks first.

**Do:** Remember the kind and the old place before a save or Remove, then show one line in place of the Home and Work pills for 8 s: 'Home is now Shell, Indiranagar' or 'Home removed', with 'Put back'. Show it only when there was an old place. Make Remove two taps with the existing 'Sure?' pattern. The line stays inside the search card. Extend SplitEverydayTest: replace then Put back gives the first place; Remove needs a second tap.

## M32. After 10 s without GPS, a rough network position steers the drive, and the 'GPS signal lost' note goes away

Value 3, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/LocationFeed.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenNavBreakTest.kt, app/src/test/java/dev/kuntal/cockpit/source/LocationFeedBreak2Test.kt

**Seen:** Confirmed in code, not on a device. LocationFeed.onFix takes any network fix once the last GPS fix is 10 s old, whatever its accuracy. OpenNav.follow never reads accuracyM; only HereFix does (50 m). The new fix also makes fix.stale(now) false, so the note disappears. Driver: in a basement or under a flyover the car hops a street and he hears 'New route'.

**Do:** In OpenNav.onFix, while Guiding, ignore a fix whose accuracyM is over 50 m (no progress, off-route count or arrival, and do not keep it to route from), unless only approximate location is allowed, where every fix is that rough. Planning may still use it. In LocationFeed do not publish a network fix rougher than 50 m over a GPS fix under 2 minutes old. Tests: three fixes 400 m off at 800 m accuracy give no second request and no Arrived; after a GPS fix and 15 s, a rough fix leaves the position unchanged and stale.

## M33. Nothing says how far the next stop is, on screen or by voice

Value 3, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/TripTalk.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt

**Seen:** Confirmed. StopChips draws a number, a name and a cross; the trip bar is for the destination only; TripQuestion has no stop. The figures are there: Route.stops[].pointIndex, along, secondsPerMetre. Driver: low on fuel, cannot tell whether the pump is 1 km or 12 km away.

**Do:** Pure Route.toStop(i, alongM) for metres and seconds, null while the stop is not on the current route. A second 18 sp line on the chip ('8 min · 4.2 km' through m.shownTime), left out while rerouting. Voice: TripQuestion.NextStop and Stops, matched before MemoryPhrases.loose: 'Shell in 4.2 km, about 8 minutes', 'Two stops: Shell, then Nandini', or noStops(). Test the numbers on the recorded via route.

## M34. A half-downloaded area looks finished on the map, and a full unit is filled again after each restart

Value 3, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/OfflineKeeper.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt, app/src/main/java/dev/kuntal/cockpit/source/OfflineMaps.kt, app/src/test/java/dev/kuntal/cockpit/data/OfflineKeeperTest.kt, docs/OFFLINE-MAPS.md

**Seen:** Confirmed. KeepAreaControl counts only Downloading and Waiting, so a stopped area shows the plain 'Keep this area'. Part.error lives in memory, so after a restart a full-disk area reads Paused and OfflineKeeper.start resumes it; start, resume and connectionChanged never look at freeBytes. Settings > Maps does show the state. Driver: drives off with a map full of holes.

**Do:** 1) When the newest area is Paused, Failed, FullDisk or TooBig, label the button 'Stopped: 40%' or 'Waiting for Wi-Fi: 40%'; a tap opens the card with OfflineWords.line(a), Resume and 'Keep another area' (no Resume for TooBig). 2) One goOn(a) used by start, resume and connectionChanged: under ROOM_LEFT it sets FullDisk and does not call the store. 3) Resume on a full unit shows the noRoom words. 4) Part.take sets TooBig when over MAX_BYTES and incomplete. 5) Keeper tests with 50 MB free. Correct OFFLINE-MAPS.md on when a stopped download goes on.

## M35. More than two hours into a drive, a restart without signal loses the route

Value 3, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/RouteFile.kt, app/src/test/java/dev/kuntal/cockpit/source/RouteKeptTest.kt, docs/SECURITY.md

**Seen:** Confirmed. RouteFile is stamped only when a route arrives and refused after 2 hours; follow() refreshes only the destination every 5 minutes. So the destination resumes, the route is null and Planning needs the network. A test pins the age rule on purpose. Rare: any reroute stamps it again, and it needs both a restart and no signal.

**Do:** When savedAt is due and the car is on the route, also write a small preference nav.route.at. RouteFile.load judges the age by the later of the two stamps and still refuses one in the future. Clear it in NavStore.save(null). Keep the existing test for a drive that was not followed; add 3 hours on route, a restart offline 10 minutes later, still Guiding. Update the 2 hours line in docs/SECURITY.md.

## M36. A learned arrival time jumps mid-drive when the clock passes 7:00, 11:00, 16:00 or 21:00

Value 3, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveTimes.kt, app/src/main/java/dev/kuntal/cockpit/source/TripLog.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenNav.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt

**Seen:** Confirmed. Drives are learned by band(startMs), but shown() looks the factor up by the time now, in SplitScreen's shownTime and in nav.arrival. A drive from 20:40 changes factor at 21:00, and 'from your drives' may vanish with it. It needs 5 counted drives in a slot, so it bites only once learning works.

**Do:** Judge the trip by its start. TripLog has startMs: expose startedMs: Long? on Navigator (default null) and use startedMs ?: now for the band in both places. Tests: 5 evening drives at 1.8 and a trip started 20:40 give the same factor at 20:59 and 21:01; one started 21:05 uses the late slot.

## M37. Time left uses one average speed for the whole route, so the slow last stretch reads too short

Value 3, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Route.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenRoute.kt, app/src/main/java/dev/kuntal/cockpit/source/RouteFile.kt, app/src/test/java/dev/kuntal/cockpit/data/RouteTest.kt, app/src/test/java/dev/kuntal/cockpit/source/OpenRouteBengaluruTest.kt

**Seen:** Confirmed. leftS = metres left x secondsPerMetre, and Step drops OSRM's duration. My own check on the recordings: Orion with 0.42 km left, router 2.5 min against 0.7; Phoenix 0.24 km, 1.1 against 0.3; petrol 33.5 km, 28.4 against 30.7. Driver: '1 min' at the mall gate for what the router puts at over two.

**Do:** Step gets durationS: Double = 0.0 from the OSRM step. Route builds secondsLeft(alongM), interpolating by distance inside a step and scaled so the steps sum to durationS; with no step times, today's average. Use it in RouteProgress.of. RouteFile stores it as an optional fifth item (optDouble), so an old kept route still loads. If renames are dropped, their time joins the step before. Test: osrm_orion.json with 0.4 km left is within 10 s of the remaining step durations.

## M38. BACK on the map's search throws the driver out to Home instead of closing the search

Value 3, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/test/java/dev/kuntal/cockpit/monkey/BackKeyTest.kt

**Seen:** Confirmed. SearchPanel has no BackHandler; CockpitApp.kt:383 answers with Home, and `searching` is a plain remember, so the open search is lost, as is choosing a place for Home or Work. AppsScreen and HomeSettings already do it right.

**Do:** In SearchPanel after close(): BackHandler { if (setting != null) setting = null else close() }. CockpitApp's own handler is composed only while Meg, the quick panel or a card is open, so it wins when that opens after the search. When Meg herself opened the search ('find a petrol pump') the panel's handler is the newer one and BACK would close the search first; pass SplitScreen a flag that something is open over the screen and disable the handler then. BackKeyTest: search open stays on Split; setting Home returns to the list; Meg over the search closes Meg first, in both orders.

## M39. "Off the route. A new route needs a signal" is spoken again at every retry

Value 3, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/data/NavPrompts.kt, app/src/test/java/dev/kuntal/cockpit/data/NavPromptsTest.kt

**Seen:** OpenNav.route() publishes rerouting = true, offline = false while it asks, then offline = true again on failure. NavPrompts.signal() clears toldSignal on any state with offline == false, so each failed retry says the line again (after 20, 40, 80, 160 s). maps.md says once, and again only after the network came back.

**Do:** Clear toldSignal only when a new route object arrives, or when !s.offline && !s.rerouting and the car is back on the line. Leave it alone while rerouting. NavPromptsTest: offline, rerouting, offline, rerouting, offline says it once; after a new route, offline again says it a second time. Do this before shortening the retry gap.

## M40. Location switched on or allowed while Cockpit is open goes unnoticed

Value 3, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/source/LocationFeed.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/GpsWaiting.kt, app/src/main/java/dev/kuntal/cockpit/MainActivity.kt

**Seen:** rememberLocation reads again only on ON_RESUME, nothing listens for the location mode change, MusicVolume takes hold of the feed once, and feed.hold does not retry. A switch from quick settings does not always cause a resume.

**Do:** LocationFeed.refresh() and a StateFlow of (allowed, enabled), called from onResume and the MODE_CHANGED broadcast. While guiding, show "Location is off" with "Switch on". Tests for each path.

## M41. "Whole route" can put the route's ends under the cards

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt

**Seen:** WHOLE_PAD is 96 raw px on every side. The turn card ends at 144 design px (188 with lanes) and the trip bar takes the lowest 108, both times 1.35 on the S24, so the padding is too small at top and bottom.

**Do:** Corrected: design px times density, left 40, top 168 (212 with lanes), bottom 128, right 88 (the zoom, route and traffic buttons take the right 72). One pure function with a test.

## M42. Offline search says "Recent places still work" but shows none

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitMapParts.kt

**Seen:** In SearchBody the failed branch comes before the recents branch, so the list the message promises is never drawn.

**Do:** For Offline and Server: message, Try again, then a Recent list of at most three rows below (heading y+152, rows from y+182). With no recents say "No internet connection. Search needs it." Tests for both.

## M43. The road to turn into is set in 22 px, the smallest text on the turn card

Value 3, size S, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Route.kt

**Seen:** SplitScreen.kt TurnText: distance 50 px, instruction 22/26 on up to two lines. Manoeuvres.instruction writes "Turn left onto MG Road", which repeats the 88 px arrow and puts the road name last. The "Then" note is 18 px with a 28 px arrow. From code only; no review picture shows a guided drive.

**Do:** Split the instruction at " onto " in a pure function beside Manoeuvres. With a road, draw the road name alone in Condensed SemiBold 32/38 on one line at y 70 (ends at 108). For roundabouts put the exit first: "2nd exit, MG Road". The proposed 26/30 two-line fallback does not fit: it ends at 130 on a 128 px card, and the lane row starts at 120. If the name is too long at 32, use one line at 26 with an ellipsis. With no " onto " keep today's 22/26 in two lines, or 26 when it fits on one. Keep the full sentence as contentDescription; the spoken words do not change. The "Then" note becomes 24 px with a 40 px arrow; move what sits under it by the same height. Test on the recorded Bengaluru routes, a long name, a roundabout and a turn with lanes.

## M44. With no route set, one brush of the map stops it following the car until you tap Recentre

Value 3, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/test/java/dev/kuntal/cockpit/ui/screens/SplitEverydayTest.kt, docs/teams/maps.md

**Seen:** SplitScreen.kt AutoRecentre returns at once when not navigating, and its caller passes only our route or Google's card. source/MapLibreSurface.kt:238 sets follow = false when a gesture ends tracking. docs/teams/maps.md describes the 10 s return as "while navigating" only.

**Do:** Pass AutoRecentre "navigating || the fix is moving and not stale". GeoFix.moving also needs a bearing, so use the speed over MapMath.MOVING_MPS. Keep that value as a remembered boolean and key the effect on it, so new fixes do not restart the 10 s. A stop at a light must not cancel the return: keep it true for 30 s after the last movement. Parked with no route, the map stays where he left it. Tests in SplitEverydayTest: a drag while moving follows again after 10 s, a second drag restarts the wait, a drag while parked stays. Update maps.md.
