# Core: what a driver does with the shell every day, and the test that walks it

The owner's set-up: Samsung S24, the demo build, Meg by voice, Maps and YouTube Music in front most of the drive. The shell is
everything around the screens: start-up, which screen is shown and how the driver gets there (dock, HOME, BACK, Meg), the quick
panel, notices, standby, day and night, and the app's life behind other apps and through process death.

Each journey is walked end to end as far as the JVM goes, from a realistic device state:
- by voice: the words as speech recognition hands them over (fillers, Hinglish, dropped words) -> `LocalGrammar` -> `Planner` ->
  `MegEffects` -> the shell's `MegHost` -> `ShellNav` -> the screen the driver really ends up on (`data/CoreDailyTest.kt` for the pure
  chain, `lifecycle/ShellDailyTest.kt` through the real activity, `voice/android/ShellChatTest.kt` for what the chat model does when
  the grammar misses);
- by hand: taps, keys and lifecycle on the real `MainActivity` (`lifecycle/ShellDailyTest.kt`, `monkey/*`).

The rule under all of them: what the driver sees and hears is what happened. Meg says "Opening X" only when X opened.

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 1 | Starts the car: splash, then Home | first launch, permissions not granted yet | ShellDailyTest (first launch) |
| 2 | Comes back from Maps with HOME | warm start, app stopped behind Maps | ShellDailyTest (warm start), `monkey/HomeKeyTest` |
| 3 | "Open drive", "drive kholo", "dashboard dikhao", "switch to drive", "open speedometer" | on Home | CoreDailyTest `open drive, drive kholo...`; ShellDailyTest |
| 4 | "Umm open the settings please", "uh open settings", "acha settings kholo" | on any screen | CoreDailyTest `fillers and politeness...` |
| 5 | "Show me the dashboard", "open up settings", "open music" | on any screen | CoreDailyTest `show me the dashboard...`, `open music...` |
| 6 | "Go home", "home pe jao" (the screen); "take me home" (a route) | on Drive | CoreDailyTest `go home and home pe jao...` |
| 7 | "Open my trips", "open parking", "open diagnostics", "open equalizer" | on Home | CoreDailyTest `trips, parking, diagnostics...` |
| 8 | "Open phone" / the dock's Phone | phone with a dialer; head unit without one, Demo data on / off | CoreDailyTest `the phone opens the device's own dialer...` |
| 9 | "Open radio" | no radio app, Demo data off | CoreDailyTest `open radio on a unit with no radio app...`; ShellDailyTest |
| 10 | Asks Meg for a screen while Maps is in front | app stopped | ShellDailyTest |
| 11 | "Volume 15", "louder", "awaaz badhao", "mute", "unmute" | phone (15 steps) and head unit (30 steps) | CoreDailyTest volume tests; ShellDailyTest (the system volume really moves) |
| 12 | "Volume 100" on the phone | 15-step scale | CoreDailyTest `volume 100 on a 15 step phone...` |
| 13 | BACK / HOME with Meg listening or speaking | Meg's layer open | ShellDailyTest; `monkey/BackKeyTest`, `HomeKeyTest` |
| 14 | Leaves for Maps for a while and comes back | 10 s, 70 s behind another app | ShellDailyTest; `lifecycle/LauncherBackgroundingTest` |
| 15 | The phone kills the app behind Maps; the driver comes back | process death on Drive, Settings, Split | ShellDailyTest; `monkey/ShellStormTest` |
| 16 | A notice during the boot splash, or while Meg speaks | boot; Meg's layer open | ShellDailyTest |
| 17 | Dusk falls while driving: night colours | nightLook Sunset / Always / Never on Drive | ShellDailyTest |
| 18 | Low memory: the activity is destroyed in the background | not finishing, recreated | ShellDailyTest |
| 19 | A shell request the grammar misses ("back to home", "make it louder") | chat on/off, no key, offline, slow, a reply that claims without acting | ShellChatTest |

## Bugs this round found
(see the end of docs/teams/core.md)
