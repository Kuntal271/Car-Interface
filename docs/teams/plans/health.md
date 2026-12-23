# Health check before the feature rounds

Architect, 22 Dec, on `f52e47a` (the lead's branch with "Meg closes apps"). Eight things that will hurt first, worst first. 1 to 7 were each shown
by a test that fails for the stated reason (`health-probes.md`), except where it says "read". All of it is the JVM test runtime: nothing
here was seen on the unit or a phone. Paths are under `app/src/main/java/dev/kuntal/cockpit/`.

| # | What the driver meets | Where | Area |
|---|---|---|---|
| 1 | "What's playing?" always answers "Nothing is playing right now" | `CockpitApp.kt:460-468` | lead (CockpitApp) |
| 2 | Closes Meg to cancel a route; Google Maps opens and navigates anyway | `voice/android/MapWait.kt:63-66` | meg + maps |
| 3 | Night colours switched on behind Maps cannot be switched off there | `CockpitApp.kt:395-406` | lead (CockpitApp) |
| 4 | Asks for YouTube; Cockpit jumps in front of it seconds later | `voice/android/MegEffects.kt:158`, `SongStart.kt` | meg |
| 5 | Route long over; "stop navigation" goes Home and says to end it in Maps | `voice/android/MegEffects.kt:40,115` | meg |
| 6 | "Opening Settings, Wake phrases", and the page does not change | `CockpitApp.kt:443,638` | lead (CockpitApp) |
| 7 | A call that rang and was hung up is said not to have gone through | `voice/android/MegController.kt:472` | meg |
| 8 | (the team) a small addition fails the gate or collides in CockpitApp | see below | all |

## 1. The app's Meg host does not pass on what is playing

`CarHost.playingFacts()` exists (`MegCar.kt:94`), but `CockpitApp` forwards the car half of the host by hand, one line per method, and this
one is missing. The interface's default (`MegController.kt:158`) answers null, and null is said as "Nothing is playing right now". "What's
next", "who sings this" and "how much is left" go the same way, and so does the useful answer "Cockpit needs notification access". The
tests missed it because each has a host of its own; none asked the one the app builds.

**Fix (tried: compiles, the probe turns green, not committed):** build `carHost` before the host, then
`object : MegHost, MegCarHost by carHost`, and delete the eight forwarding lines. A new car method can then not be forgotten. Keep the probe
as the test of the real host.

## 2. A map answer outlives the turn that asked for it

"Navigate to Nandi Hills", then BACK, HOME or a tap that closes her while the map looks it up. Closing only forgets the wait
(`MapWait.cancel`); the look-up goes on. Not found: `answered` finds no turn waiting and still hands the trip to Google Maps, over whatever
is in front. Found (read, `source/OpenNav.kt:84-88`): the route starts although it was cancelled.

Second half: if that late answer comes during another turn, it is kept in `MegTurnLife.mapNotice` (:48), and `close()` does not clear it.
Ten minutes later "volume 12" was answered with "I couldn't find Nandi Hills on our map, so Google Maps is taking you there."

**Fix:** `MegNavigator` gets `abandon()`: drop a look-up or a route still being planned, leave a route being guided alone (so not `stop()`).
`MegController.forget()` calls it when a wait is pending; `MegTurnLife.close()` clears `mapNotice`. Must not change: a new request while the
map looks up ("volume up") does not cancel the route, and "still looking it up" still brings the answer later.

## 3. Meg's host reads values frozen at the last recomposition

`nightColours` is a plain value computed in composition, and the shell object handed to `CockpitActs` returns it. Behind another app
nothing recomposes. "Turn on night mode" stores Always; "turn off night mode" then reads the old value, says "The day colours are already
on" and leaves it on. In front the same two commands work (control test). This is new in `f52e47a`, and every control added to
`CockpitShell` can repeat it.

**Fix:** work the answer out when asked: `nightNow()` from `vm.settings.flow.value.nightLook`, `autoNight` and `flipped`, used by the getter
and by `toggleNight`. **Rule for the team:** a host or shell member reads a store or a state object, never a `val` computed in `CockpitApp`,
and each new control gets one test with Cockpit behind another app.

## 4. Two timers bring Cockpit to the front whatever happened since

- A route handed to Google Maps from the split screen posts "back to Cockpit" 6 s later (`MegEffects.kt:158`) and nothing cancels it. "Play
  lofi on YouTube" within those seconds: YouTube opens, then Cockpit covers it.
- A song that opens YouTube Music brings Cockpit back once it plays, up to 20 s later. Meg's own commands cancel that; a tap does not
  (dock, Home tiles and Apps go through `AppLauncher` / `InstalledApps.launch`, which know nothing of it).

**Fix:** one `ComeBack` object in `voice/android` that owns both timers. Effects that leave Cockpit cancel it, and so do `AppLauncher.launch`
and `InstalledApps.launch` (the latter already reports to `OpenedApps`, so the pattern is there).

## 5. Two answers to "is Google Maps guiding?"

`MegKnows` learns from Maps' notification that the route ended ("No route is running right now"). `MegEffects.mapsGuides` is a flag of its
own that only "stop navigation" clears. After arriving, "stop navigation" throws the driver to Home with "End navigation in Maps." Read,
not run: the same flag makes a song asked for over another app lead back to Google Maps instead of Cockpit (`MegSongs.kt:29`).

**Fix:** keep when the hand-off happened instead of a flag, and count it as over once `MapsSight.Idle.endedAtMs` is later, as
`MegKnows.ended` does. With no notification access it stays as it is today.

Same kind, smaller: `OpenedApps.last` (`AppCloser.kt:25`) is cleared only when Cockpit restarts from behind. With the video window on (off
by default) and closed by its own X, "go back" no longer goes back in Cockpit: she says "Going back." and nothing changes.

## 6. Asking for the Settings page you were last sent to does nothing

`settingsPage` in `CockpitApp` is the page last asked for; the page on screen is a second state inside `SettingsScreen` (:117). Ask for Wake
phrases, tap Display, ask for Wake phrases again: the first state does not change, so nothing is rebuilt, and she says it opened. Edit Home
in the quick panel has the same shape (read).

**Fix:** hold the page once, in `CockpitApp`, and pass `page` and `onPage` to `SettingsScreen`.

## 7. The call check looks once, eight seconds later

`watchTheCall` asks only at 8 s whether a call is on. One that rang and was hung up or was refused before that is reported as "The call
didn't go through. Is your phone connected?"

**Fix:** remember whether a call was seen at any time since: `CallWatch` already polls every 500 ms during the turn, and `WakeArming` every
2 s after it. Speak only if neither saw one.

## 8. Where the next small addition will not fit

- Seven classes have 10 functions, and detekt's default for `TooManyFunctions` is 11: `MegEffects`, `TaskLauncher`, `MegTurnLife`,
  `MainActivity`, `Planner`, `VehicleHub`, `AppCloser`. The next function in any of them should fail the gate. Counted from the source; I
  could not run detekt (see below). New work goes into a new file with one entry point, as `CockpitActs` and `AppCloser` did.
- `CockpitApp`'s complexity is excused in the baseline **by its full signature**. A new parameter makes it a new finding (read).
- `CockpitApp.kt` (894 lines) is where Meg's host, the shell's state and every screen's wiring meet, so most features edit it and will
  collide. **Smallest fix:** after items 1, 3 and 6, move the host into `CockpitHost.kt` as a class taking the view model and a
  `CockpitShell`. That also makes the real host testable without the whole screen, which items 1 and 3 needed.

## Order, and who can work at the same time

1. Lead, in `CockpitApp.kt`: 1, 3, 6, then the move in 8. One pair of hands: they touch the same lines.
2. Meg: 2 and 5 together (`MapWait`, `MegEffects`, `MegTurnLife`), then 4, then 7. Item 2 needs `abandon()` in `source/OpenMaps.kt` from
   maps first: about ten lines.
3. Features that add a voice control wait for 1 and 3. Features inside one screen can start now.

## Looked at and sound

Trip recording across a killed process (`VehicleHub` checkpoints), settings writes from several threads (`SettingsStore.update` is one step
under a lock), Meg's turn counter against late callbacks, and one car core and one Meg per process.

## Not verified

- The full gate was not run: this container's Maven Central downloads were throttled (429), detekt's rules among them. Only the probes ran.
- Known and left alone: after Android kills the process behind Maps, the trip goes on, but "Hey Meg" is deaf until Cockpit is opened again
  (`MegService.kt:47` says why).
