# The map, day to day

What a driver does with the Maps & music split screen on an ordinary day, the way the owner uses it: the demo build on a Samsung
S24, Meg by voice, the phone in a holder. Each entry is tested end to end through the real chain, as far as the JVM allows. The tests
start from real device states and use real Nominatim and OSRM answers recorded around Bengaluru (`app/src/test/resources/maps/blr`).

The chains:

- **Voice**: text as speech recognition hands it over → LocalGrammar → Planner → MegEffects → OpenMapsNavigator → OpenNav (search
  and route against the recordings) → what Meg says and what the map shows.
- **Touch**: tap on the split screen → its state → OpenNav.

| # | What the driver does | Device states | Tests |
|---|---|---|---|
| 1 | "Navigate to the airport" by voice, from any screen (Home, Drive, Media, the split screen, or with Cockpit behind Google Maps) | GPS resting (the map is not on screen), last known position only | MapsEverydayVoiceTest; OpenMapsNavigatorTest.megsRouteGoesToTheOpenMapAndShowsIt; OpenRouteBengaluruTest.theNamedPlacesDriversAskForComeBackFirst |
| 2 | Said the way speech arrives: "umm take me to MG road please", "Indiranagar chalo", "set destination Koramangala", "change destination to Whitefield", a pause in the middle | | MapsEverydayVoiceTest; PlaceQueryTest.aNamedPlaceKeepsTheDriversWordsWithoutTheFillers |
| 3 | A bare "set the destination", then the place as the answer | | MapsEverydayVoiceTest |
| 4 | The Set destination button on the map | split screen | SplitEverydayTest.endEndsTheDriveAndTheTopBarComesBack; SplitScreenBreakTest (setDestinationAsksMeg…) |
| 5 | "Nearest petrol pump", "petrol bunk", "hospital", "ATM near me" | | OpenRouteBengaluruTest.theNearestPetrolPumpIsTheNearestAndHasAName, anAtmSearchShowsOnlyAtms, nothingInTheSmallCircleWidensItOneRequestASecond; PlaceQueryTest.kindsOfPlaceAreAskedForByTheMapsWordAndTheClosestIsMeant; MapsEverydayVoiceTest |
| 6 | A mall by name ("Phoenix Marketcity"), a landmark by its everyday name ("Majestic") | | OpenRouteBengaluruTest.theMallIsTheMallNotTheCafeInsideIt, theNamedPlacesDriversAskForComeBackFirst |
| 7 | Typed search while parked, then a pick from the list | parked; the car moving locks the keyboard | SplitEverydayTest.typeSearchAndPickWhileParked; SplitScreenBreak2Test (typing lock) |
| 8 | A recent place, one tap | driving | SplitScreenBreakTest; OpenNavTest.recentsAreFewAndUnique |
| 9 | Following the route: the turn card, "Then", spoken prompts, the trip bar's time and arrival | | RouteTest; NavPromptsTest; SplitShots (pictures) |
| 10 | Going off route, rerouting, driving the wrong way | | OpenNavTest.leavingTheRouteAsksForANewOneAfterThreeFixes; OpenNavBreakTest.drivingTheRouteBackwardsAsksForANewRoute |
| 11 | Arriving | | OpenNavTest.arrivingEndsTheDriveAndForgetsIt; RouteBreakTest (round trip) |
| 12 | "Stop navigation" / End | | SplitEverydayTest.endEndsTheDriveAndTheTopBarComesBack; MapsEverydayVoiceTest; OpenNavBreak2Test (stop before the answer) |
| 13 | No internet: search, route, reroute | offline | OpenNavTest.noInternetIsRetriedOnItsOwn, aFailedRerouteKeepsTheOldRouteAndSaysSo; MapsEverydayVoiceTest (a spoken trip goes to Google Maps, and Meg says so) |
| 14 | No location permission, or location switched off for the whole phone | | SplitEverydayTest.noPermissionAsksAndLocationOffOpensSettings; OpenMapsNavigatorTest.withNoPositionAtAllASpokenTripGoesToGoogleMaps; OpenNavTest.aSpokenPlaceWithNoPositionAtAllGoesToGoogleMapsNotAcrossTheWorld |
| 15 | First launch vs a restart mid-drive | cold start, warm start | OpenNavTest.aRestartMidDriveCarriesOn, anOldDriveIsNotResumed; OpenNavBreakTest (corrupt prefs) |
| 16 | The Google Maps fallback: a place the open map cannot find, or no route at all (stops stay on our map since item 14) | | OpenMapsNavigatorTest.whatTheOpenMapCannotDoGoesBackToGoogleMaps; MapsEverydayVoiceTest |
| 17 | Google Maps' own turn card while Google Maps navigates | | SplitEverydayTest.googleMapsCardOpensGoogleMaps; NavGuideTest; NavWatchTest |
| 18 | Pinch zoom, the zoom buttons, Recentre | | SplitEverydayTest.zoomAndRecentre (buttons, Recentre); pinch, drag and rotate are MapLibre's own gestures on the GPU view, which the JVM cannot run, so they are on the S24 checklist in maps.md |
| 19 | Day and night | | SplitShots 14 (picture); MapLibreSurface review (one drawing effect, a style change never touches the old style) |
| 20 | "How long left?", "aur kitna time lagega", "when will we reach", "how far", on a route the driver started in Google Maps by hand | Maps navigating; notification access on; Meg started nothing | MapsLiveTripVoiceTest.aRouteStartedInMapsByHandIsKnownAndAnsweredOffline; TripTalkTest |
| 21 | "Agla turn kahan hai", "whats my next turn" (the apostrophe dropped by the recogniser), and while Maps reroutes | Maps 2026 layout (turn and distance in the title, only "Arrive 9:41 pm" below) | MapsLiveTripVoiceTest.maps2026LayoutAndHinglishWithTheSmallWordsDropped; NavGuideRecordedTest |
| 22 | The same questions on the cockpit's own open map | open map guiding | MapsEverydayVoiceTest.onTheOpenMapHowLongLeftAndTheNextTurnComeFromItsOwnRoute |
| 23 | Arriving, or ending the route in Google Maps: Meg's trip ends with it | Meg started the route; Maps removes its notification | MapsLiveTripVoiceTest.herTripEndsWhenMapsTakesItsNavigationDown |
| 24 | Chatting with Meg mid-route ("is the traffic bad ahead"): the model is told the live route; "add a petrol pump on the way" on a route she did not start | Maps navigating | MapsLiveTripVoiceTest.theChatModelKnowsTheLiveRouteSheDidNotStart |
| 25 | The same questions without Notification access, and in the plain phone demo (no listener): she says she cannot see Maps' route, never a number | access off; demo build | MapsLiveTripVoiceTest.withoutNotificationAccessSheSaysSoAndNeverGuesses, thePlainDemoBuildHasNoListenerAndSaysSo |
| 26 | "How much is left", "kitna baaki hai": the trip while a map guides, the song otherwise (media left these to maps) | Maps navigating, or music playing with no route | TripTalkTest.howMuchIsLeftIsTheTripWhileAMapGuidesElseTheSong |
| 27 | Parked with no adapter, "Parked only" on: "yaar Rahul ko whatsapp pe reply kar do ki running late hoon" — she does it (GPS jitter 2 km/h is parked) | phone alone, location allowed, GPS fix | ScreenSpeedDailyTest.parkedWithNoAdapterAndParkedOnlySheDoesTheTask; SpeedPickTest.gpsJitterAtAStandstillIsNotMoving |
| 28 | Driving at 40 km/h with GPS only, "Parked only" on: she refuses and says why | phone alone, GPS 11.1 m/s | ScreenSpeedDailyTest.drivingAt40WithGpsOnlySheRefusesAndSaysWhy |
| 29 | No location permission and no adapter, "Parked only" on: she says what is missing and does nothing | permission denied | ScreenSpeedDailyTest.noLocationPermissionAndNoAdapterSheSaysWhatIsMissing |
| 30 | A fix from before a basement car park, the adapter vs the GPS vs the demo simulator | stale fix; adapter connected; simulator on | ScreenSpeedDailyTest.aGpsFixFromBeforeTheBasementIsNoSpeed, aRealAdapterWinsOverTheGpsAndTheDemoSimulatorLosesToIt |
| 31 | YouTube Music in front, "Hey Meg, airport chalo": the split screen comes up with the route, and she says "Navigation shuru" only once the route is there | Cockpit in the background, "Display over other apps" granted | MapsEverydayVoiceTest.youTubeMusicInFrontAirportChaloBringsTheSplitScreenWithTheRoute |
| 32 | The same without "Display over other apps": a notification "Route to … is ready" to tap, and she says so; it goes when the route ends | Cockpit in the background, Android 10+ refuses the start | MapsEverydayVoiceTest.youTubeMusicInFrontWithoutDisplayOverAppsTheRouteIsANoticeToTap |
| 33 | Airplane mode, "umm navigate to Indiranagar": never "Starting navigation"; Google Maps takes it and she says so | offline | MapsEverydayVoiceTest.airplaneModeNavigateToIndiranagarNeverSaysStartingNavigation |
| 34 | GPS off, split screen hidden, "Indiranagar le chalo": she says she has no position and Google Maps takes it | location off, no last known place | MapsEverydayVoiceTest.gpsOffWithTheSplitScreenHiddenSheSaysWhy; LocationFeedBreak2Test.locationOffKnowsNoPosition; OpenNavTest.aStaleFixIsNotWhereTheRouteStarts |
| 35 | A slow network: no route after 8 s, she says she is still looking and tells the route when it comes; the place found but no route (router down) goes to Google Maps | slow or failing router | MegDailyTest.aSlowMapGetsAHoldingLineAndNeverSilence; MapsEverydayVoiceTest.aPlaceFoundButNoRouteGoesToGoogleMapsNotStartingNavigation; OpenNavTest.routedIsTrueOnlyOnceTheRouteCameBack |
| 36 | "Hey Meg umm take me home please", "office chalo" with Home / Work saved: straight there, no place search | Home and Work saved | MapsEverydayVoiceTest.takeMeHomeWithHomeSavedDrivesThereWithNoSearch, officeChaloWithWorkSavedDrivesThere; OpenNavTest.aSavedHomeIsDrivenToWithNoSearch |
| 37 | "Ghar chalo" with nothing saved: Google Maps takes it, she says Home isn't saved here and where to save it | first day, nothing saved | MapsEverydayVoiceTest.gharChaloWithNoHomeSavedGoesToGoogleMapsAndSaysWhereToSaveIt; OpenNavTest.noHomeSavedMeansNoSearchAndNoRoute |
| 38 | Set home from a recent place, drive there with one tap, Edit > Remove | parked, split screen, search open | SplitEverydayTest (homeIsSetFromARecentDrivenToByOneTapAndRemoved) |
| 39 | "Navigate to Home Centre" is still the shop | Home saved | MapsEverydayVoiceTest.navigateToHomeCentreIsStillAShopSearch; SavedWordsTest |
| 40 | The speed, large, bottom left of the map: the adapter's, else the GPS's, in the driver's unit; a dash once nothing is fresh; never the simulator's | driving with GPS only, with an adapter, the demo simulator, a standstill | SplitEverydayTest (theSpeedIsOnTheMapAndADashWhenUnknown); SpeedPickTest.theMapShowsTheAdaptersOrTheGpsSpeedNeverTheSimulators, theSpeedBadgeIsClearOfTheBottomRow |
| 41 | Through a tunnel while guided: "GPS signal lost: the distance shown is old" instead of a distance that looks live | no fix for 10 s or more | DriveWeekMapsTest.inATunnelTheMapSaysThePositionIsOld |
| 42 | Parked a street short without End, back three hours later: the drive ended by itself after 40 minutes still, and the GPS rested | parked, app left open | DriveWeekMapsTest.aRouteLeftOpenIsNotStillGuidedHoursLater; OpenNavTest.aDriveLeftOpenWhenParkedEndsItselfAndTheGpsRests, movingKeepsTheDriveOn |
| 43 | No internet on a route: the router is asked less and less (20 s doubling to 5 min), and not at all once the drive is over | offline | OpenNavTest.withNoInternetTheRouterIsAskedLessAndLessThenNotAtAll |
| 44 | Arrived in a basement: "You have arrived" for a minute, then the GPS rests with no fix needed | underground | DriveWeekMapsTest.afterArrivingUndergroundTheGpsRests; OpenNavTest.afterArrivingTheGpsRestsWithNoFurtherFix |
| 45 | Parked underground ten minutes after the ramp: the search can be typed (an old fix's speed does not lock it) | last fix at 25 km/h, none since | DriveWeekMapsTest.parkedUndergroundTheSearchCanBeTyped |
| 46 | The last stretch: the card counts down to the destination by name, "You have arrived" only on arrival | after the last turn | DriveWeekMapsTest.afterTheLastTurnTheCardDoesNotSayYouHaveArrived |
| 47 | A passenger's Spotify on the split screen is headed "Spotify"; a live station says "Live", not 0:00 and 0:00 | Spotify; live radio | DriveWeekSplitMusicTest |
| 48 | "Show me the whole route", "poora rasta dikhao", or the route button by the zoom buttons: the whole route in view, then following again by itself after 12 s (or at a second tap) | guiding | WholeRouteTest; SplitEverydayTest (theWholeRouteButtonShowsItAndFollowingComesBackBySelf) |
| 49 | "Add a petrol pump on the way" while guided on our map: the one ahead that is least off the route, never one behind; she gives its name and the minutes it adds | open map guiding | TripStopsTest.aKindOfPlaceIsTheOneAheadThatTakesTheCarLeastOffTheRoute, aNamedStopIsThePlaceNamed |
| 50 | A fourth stop, a stop with no trip, nothing there, no signal for the search or the route: the old route goes on and she says which | offline at each step | TripStopsTest.noTripNoStopAndAFourthIsTooMany, nothingFoundIsSaidAndTheRouteStaysAsItWas, aRouteThatDoesNotComeKeepsTheOldOneAndTheStopComesOff, theNetworkLostAtEveryStep |
| 51 | At the stop: "Shell reached. On to Toit.", and guiding goes on; off the route, a restart, the stops left stay | open map guiding | TripStopsTest.reachingAStopSaysSoAndGoesOnToTheDestination, aRerouteKeepsTheStopsLeft, aRestartKeepsTheStopsLeftAndRoutesThroughThem; NavVoiceTest.aStopReachedIsSaidAndNothingWhenMuted |
| 52 | The stops on the left of the map, a cross on each; "remove the stop" by voice | split screen | SplitEverydayTest.theStopsShowAboveTheTripBarAndATouchTakesOneOff; TripStopsTest.aStopTakenOffRoutesWithoutItAndEndingTheDriveForgetsThem; OpenMapsNavigatorTest.aStopIsTakenOffOurRouteOnlyWhenThereIsOne |
| 53 | The unit loses power at a petrol pump in a dead zone; back on within two hours, still no network: guiding goes on along the same route; off it, "Off the route. A new route needs a signal" | restart, offline | RouteKeptTest; NavPromptsTest.reroutingIsSilentAndTheNewRouteIsSaidOnce |

## What the real services taught us

- **"nearest petrol pump"** found nothing anywhere. The search engine reads every word as part of a name. Plain "petrol pump" found a
  single place named so, 43 km away. Kinds of place are now asked for by the map's word ("fuel"), first in a 3 km circle, then
  10 km, then 50 km, closest first. Nameless stations are called "Petrol pump".
- **"atm"** also matched two arts centres by their names. Kinds now keep only places of that kind.
- **"Phoenix Marketcity"** came back as the Starbucks inside it. The list and the card now say the mall.
- **"airport"** from Bengaluru answered Kerala, Helsinki and Hong Kong when the box was only a bias (fixed by the lead, 2dafad7).
- **No position at all** (permission off, never a fix): a world-wide "airport" could be in another country. A spoken trip then goes to
  Google Maps, which finds the car itself, and Meg says so.

## What real Google Maps notifications taught us (screen-control round)

Tested against 43 captured notifications that other open-source projects published (`app/src/test/resources/maps/notifications`,
each row with its source; Bengaluru drives in Indian English among them; no Hindi capture has been published).

- **Maps writes a no-break space before every unit** ("260\u00a0m") and a narrow one before am/pm. The turn card's distance never
  matched on a real phone: "260 m · Turn right onto X" came out as the instruction with no distance. Fixed.
- **Maps' 2026 layout** puts the distance and the turn together in the title ("260 m · Turn right onto X") and only the arrival time
  below ("Arrive 5:41 pm"): no minutes or distance left. Meg says what it shows ("Google Maps only shows the arrival: around 5:41 PM").
- **The older layout** gives "9 min · 3.0 km · 17:02 ETA", up to "23 hr 33 min"; the last step counts down to "0 min".
- **A route ends by its notification being removed**, never replaced by an "arrived" one. Traffic alerts are separate, not ongoing.
