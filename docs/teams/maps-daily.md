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
| 16 | The Google Maps fallback: trips with stops, a place the open map cannot find | | OpenMapsNavigatorTest.whatTheOpenMapCannotDoGoesBackToGoogleMaps; MapsEverydayVoiceTest |
| 17 | Google Maps' own turn card while Google Maps navigates | | SplitEverydayTest.googleMapsCardOpensGoogleMaps; NavGuideTest; NavWatchTest |
| 18 | Pinch zoom, the zoom buttons, Recentre | | SplitEverydayTest.zoomAndRecentre (buttons, Recentre); pinch, drag and rotate are MapLibre's own gestures on the GPU view, which the JVM cannot run, so they are on the S24 checklist in maps.md |
| 19 | Day and night | | SplitShots 14 (picture); MapLibreSurface review (one drawing effect, a style change never touches the old style) |

## What the real services taught us

- **"nearest petrol pump"** found nothing anywhere. The search engine reads every word as part of a name. Plain "petrol pump" found a
  single place named so, 43 km away. Kinds of place are now asked for by the map's word ("fuel"), first in a 3 km circle, then
  10 km, then 50 km, closest first. Nameless stations are called "Petrol pump".
- **"atm"** also matched two arts centres by their names. Kinds now keep only places of that kind.
- **"Phoenix Marketcity"** came back as the Starbucks inside it. The list and the card now say the mall.
- **"airport"** from Bengaluru answered Kerala, Helsinki and Hong Kong when the box was only a bias (fixed by the lead, 2dafad7).
- **No position at all** (permission off, never a fix): a world-wide "airport" could be in another country. A spoken trip then goes to
  Google Maps, which finds the car itself, and Meg says so.
