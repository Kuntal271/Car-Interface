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
