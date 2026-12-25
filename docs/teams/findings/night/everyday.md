# Everyday drives through the night version

25 December 2026, on `86a1e85`, by the everyday-drive tester. Whole days driven through the real MainActivity in Robolectric, in the full
app and in Lite. The router and the place search were fakes, and the tests ran with no way to the network. Nothing ran on the head unit, on
a phone or with a real adapter.

Tests: `daily/EverydayNightTest` (6, also at the S24's window), `EverydayNightCallTest` (2), `data/EverydayNightRulesTest` (2). The tester's
own earlier tests that were run again (rounds 3 to 6) pass, so 54 to 61 are fixed as far as their tests show.

## Fixed here, each with a test that failed first

| # | How bad | What the driver saw | Cause | Test |
|---|---|---|---|---|
| E1 | High | "Pandrah litre petrol dalwaya pandrah sau ka" was logged as 15 rupees, not 1,500. "Saadhe teen hazaar" was logged as 3,000, "dhai hazaar" with no price. "Pachees" and "paintis litre" were no fill-up at all, and went to the chat | `voice/core/CarTalk.kt` knew about fifteen Hindi figures and dropped the rest from the sum. Now `voice/core/HindiFigures.kt`: 1 to 99, and dedh, dhai, saadhe, sava and paune | `figures as they are said at an Indian pump` |
| E2 | Medium | Turned back on the same road with no signal: the old directions went on as if right, and "No signal" showed for 11 of 90 seconds. The router was asked 11 times in that time, not at the growing gap | `source/OpenNav.kt`, `follow`: driving against the line counted as "back on the route" and cleared the miss at every fix | `aUTurnWithNoSignalSaysSoAndDoesNotKeepAsking` |
| E3 | Medium | "Two hours of driving, a chai stop..." cut off by a call was not said again for two hours. Fuel and engine alerts were | `CarWatch.kt`, `reminders`: the break line had no word back when it was cut. A cut-off "You're over 60" still goes unsaid: it is old by then | `theBreakCutOffByACallIsSaidAfterIt` |
| E4 | Low | After sunset, or with a new look each day, a trip kept the look chosen in Settings, not the one on screen. Its postcard then showed the wrong world | `CockpitViewModel.kt`: the look was read from the settings. CockpitApp now tells it what it draws. The test checks that value; the saved trip itself was not driven | `theCommuteInLiteAfterSunset` |
| E5 | Low | In Lite the postcard's road lay flat for its last stretch, and its stops sat beside the wrong hills | `data/TripStory.kt`, `road`: the three parked minutes that close a trip were drawn as road. The chart already left them out | `the postcard's road ends where the drive did` |

## Left, by how much they hurt

1. **Medium, meg: a theme asked for after sunset is not seen.** With a look set for after sunset and night colours on, "switch to Starlite
   theme" is answered "Switched to the Starlite theme", and the screen stays Neon Rain until morning. `CockpitHost.kt:60` changes the day's
   look only; `voice/android/MegEffects.kt`, `theme`, says it is on. "Next theme" does the same. Left because the choice is not the
   tester's: change the night look, or say "from sunrise".
   See it: `themePlan.night = NeonRain`, `nightLook = Always`, say it, and compare `ThemeChoices.now(settings, true, today)` with her words.
2. **Low, meg: "which theme is this" after sunset names the day's.** "This is the Highway theme" over Neon Rain. `CockpitHost.kt:57` asks for
   the look with night always false. Goes with 1.
3. **Low, maps: the route can be minutes late after the signal is back.** A trip asked for with no network got its route 150 s after the
   network was back in the test. By the code the longest wait is 320 s (`source/OpenNav.kt`, `retryGap`). Nothing listens for the
   connection. The driver can tap Retry.
4. **Low, meg: "next theme" can land on "My picture" when no picture was ever chosen.** It is then a plain blue look by that name. "Surprise
   me" leaves it out, `ThemeMatch.step` for Next and Previous does not (`voice/core/ThemeTalk.kt`).
5. **Low, meg: "bees litre petrol dalwaya" is answered in English**, "Logged 20 litres". With a price the answer is Hinglish.

## What held

- The commute in Lite after sunset: route, a timed reminder on the way, a call in the middle with the guidance going on, arrival.
- A wrong turn and a turn back each bring a new route, and a pump added on the way stays on it.
- A theme by voice with a postcard open: the card stays open, and "a new look each day" goes off as on the Themes page.
- Ninety seconds without GPS in Lite: the guidance goes on after it.
- A fuel alert cut off by a call is said once more after it.
- Pictures of the list, the postcard and Home with a route, by day and night looks, unit and S24: nothing cut off.

## Not driven

- The trip being saved at the end of the drive through the screen: the GPS source reads on the real clock, so a test's drive is not recorded.
  The recorder, the hub and the naming have their own tests on a virtual clock (`DriveWeekSixRulesTest`).
- Music playing through the drive, sunset itself passing (night was set), the change of look at midnight, a real call, weather and chat
  answers, a real speech engine.

# Five days on `df9acac`

25 December 2026, the same way: the real MainActivity in Robolectric with a fake router, no network, nothing on a real unit or phone. Tests:
`daily/EverydayFiveDaysTest` (5, also at the S24's window) and `EverydayWeekTest` (5, the car watch and the hello together with one fake voice).
All rounds' earlier tests were run on this base first: 165, none failing.

## Fixed here, each with a test that failed first

| # | How bad | What the driver saw | Cause | Test |
|---|---|---|---|---|
| E10 | High | Where the process lives on overnight, the papers were said at midnight: "Service reminder: insurance due in 3 days", to a parked car, or out of the phone. In the morning nothing was said, because it counted as told | `CarWatch.kt`, `alerts`: a new date was enough. After the first look of a process the car must be running now | `sevenStartsWithTheInsuranceOutOnFriday` |
| E6 | Medium | Low fuel at the start was said twice within seconds: "Fuel is low, 8 percent..." and then "Good morning! Fuel is at 8 percent, so plan a top-up." | `GoodStartWatch.kt`, `greet`: only the papers were left to the alerts. Now the hello leaves out the fuel when "Car alerts" is on | `lowFuelIsSaidOnceAtTheStart` |
| E7 | Medium | The usual trip was said twice: "You usually leave for work around 9:01", then "Heading to Office? You usually leave around 9:01..." | The same place. Now the hello leaves it out when usual trips are on, because she offers it herself | `theUsualTripIsSaidOnceAtTheStart` |
| E8 | Medium | Where Cockpit's process lives for days (a unit that sleeps, or the phone), one touch on Monday meant no hello again until the process restarted | The same place: "busy with the screen" looked at touches since the process began. Now since a minute before this start | `theHelloComesEachMorningInAProcessThatLivesForDays` |
| E9 | Low | "Accident ho gaya", "main kahan hoon" and "bees litre petrol dalwaya" were answered in English | `voice/core/HinglishMarkers.kt` had none of their words. This is number 5 of the first list | `theFirstStartWithNothingAllowed` |

For E6 and E7 `GoodStartWatchTest.lowFuelAndTheUsualTripButNoOtherPlaceName` now switches both settings off first: its lines are only said
then. With the settings as they come, the hello is the greeting alone.

## Left, by how much they hurt

1. **Medium, core with car: after a short fuel stop, "since last fill-up" leaves out the rest of the drive.** 10 km, seven minutes at the
   pump with the fill logged, 8 km more: Trip B says 0 km, not 8. The two parts are now one trip (`TripRejoin`, `data/VehicleRepository.kt`)
   and `FuelStats.of` (`data/FuelLog.kt`) counts a trip only if it started after the fill. By the code the mileage from trips puts those
   kilometres on the tank before. Ways out: do not join over a logged fill, or split the kilometres at it.
   See it: `TripRejoin.after(first, second, trips)` with a gap of 7 minutes, then `FuelStats.of(listOf(fill in the gap), trips.all(), ...).kmSinceLast`.
2. **Medium, maps: Go on a friend's pin ends the route that is on, with its stops, and the screen does not say so.** By the code:
   `LocationShareActivity.kt`, `go`, calls `nav.go`. On the way to work one may want it as a stop. "Where to?" replaces a route silently too.
3. **Low, core: on a joined trip, what happened after the stop is told too early.** A top speed 24 minutes after setting off is placed at 17:
   `TripJoin` (`data/TripCheckpoint.kt`) leaves out the minutes of the stop, and the postcard writes the time from it.
4. **Low, maps: the usual way to share from Google Maps ends in a message.** It sends a short link, which gets "That is a short link: open it
   in Google Maps". On purpose, and said plainly, but it will be the first thing a friend sends.
5. **Low, meg: "madad chahiye" and "bachao" get no help offline.** "Help" names 112; these two do not.
6. **Low, design: the longest Hinglish hello with a fact is cut with dots** in the status bar.

## What held

- Nothing allowed: no system question at the start, Home's line opens Ready to drive, Media offers something to start with, an accident leads to
  the dialer with 112 and "Call dabaiye", and nothing is dialled.
- A friend's pin with no route on: Go starts the route there, on the map.
- Lite with no internet: the map says so, "main kahan hoon" gives the position, a breakdown gets its advice, typing locks at 40 km/h with its
  words and opens at a stop. The route came on Retry; Android's "network is back" was not driven here (it has its own tests).
- A reminder due while Meg talks, then a call, on a route: nothing in the call, and the reminder once after it.
- Seven starts, the insurance out on Friday, the process killed twice: one hello a day, a different one each day, and the insurance never said
  twice in a day and said on the Friday (the watches together, not through the screen).
- A look by voice after sunset is the one on screen. A route with a stop, and a reminder, are still there after each of two restarts.

## Not driven

- The days are shorter than asked: about ten steps each in 1 and 3, fewer in the others. Day 2's pin, fuel stop and joined trip were checked
  piece by piece, not in one drive.
- Music really playing, a turn spoken by a real engine, a real call, sunset and midnight passing, the standby at night.
