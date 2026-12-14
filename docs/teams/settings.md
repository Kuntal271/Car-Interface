# Team settings: Settings, apps, phone and projection

Area: `ui/screens/SettingsScreen.kt`, `MegSettings.kt`, `MegHooks.kt`, `AppsScreen.kt`, `PhoneScreens.kt`, `ProjectionScreen.kt`,
`data/Settings.kt`, `SettingsStore.kt`, `data/AppIndex.kt`, `data/AppWindow.kt`.

How the team ran: an architect/QA audit traced every `Settings` field to every reader (live or captured once), a designer reviewed
Robolectric screenshots of every page and state in both looks (temporary `TmpSettingsShots`, not committed), and each break below
became a failing test before its fix. The rounds: (1) audit + first screenshots, (2) fixes + tests + second screenshots, (3) a tap
storm over every page and over Apps while apps come and go (`SettingsMonkeyTest`), then the full gate.

## What broke, and the test that holds it

| Break | Test |
|---|---|
| `SettingsStore.update` read the flow twice with no lock: two writers (Meg, the split launcher, the screen) could each start from the same old value and one change was lost; the file was diffed against a later read, so it could hold a different value from the screen | `settings/SettingsStoreTest.concurrentWritersLoseNothing` (8 threads x 200 updates, then a fresh store from the file) |
| A file holding another type under a key (Int port, Boolean theme, a string set) | `SettingsStoreTest.aDamagedFileStillLoads`, `aChangeOverADamagedKeyIsStored` |
| "True" / " TRUE " in the file fell back to the default, so the file and the screen disagreed | `SettingsModelTest.storedBooleansInAnyCaseAreRead` |
| The side-by-side pair accepted any string (a megabyte, spaces) and searched for it on every Apps visit | `SettingsModelTest.theSideBySidePairIsAlwaysAPackageName` |
| Quick panel "Simulator off" always went to Wi-Fi (the host is never blank), even for a Bluetooth driver, and Settings then showed Wi-Fi in use | `SettingsModelTest.simulatorOffReturnsToTheAdapterLastUsed` |
| Apps with 0 apps (or a package manager that refused) said "Loading apps..." for ever | `settings/AppsListTest.noAppsSaysSoInsteadOfLoadingForever` |
| An app installed or removed while Apps was open did not appear / stayed as a dead tile ("Couldn't open") until Apps was left | `AppsListTest.anAppInstalledOrRemovedWhileAppsIsOpenShowsUpAtOnce` |
| The same activity listed twice crashed the grid (duplicate lazy keys); two activities of one package were both marked "Left" | `SettingsModelTest.theSameActivityListedTwiceIsOneTile` |
| App names sorted as text: "App 11" between "App 109" and "App 110" | `AppOrderTest.numbersInNamesSortAsNumbers` |
| Upgrades: a file from an older build keeps every value it had, a removed voice falls back to one that exists | `SettingsModelTest.aFileFromAnOlderBuildKeepsEverythingItHad`, `aVoiceThatNoLongerExistsFallsBackToOneThatDoes` |
| Tap storms on every page x every source, and on Apps (300 apps, pick in progress) while 160 apps are removed and others added: no crash, no hang, and afterwards the shown settings are sanitized and equal to what a restart would read | `settings/SettingsMonkeyTest` (`-Pmonkey=<n>` for a longer run) |

## What changed

- **Store**: read, change, flow and file are one step under a lock; the file is diffed against what it really holds; every value is
  read as text so a damaged file falls back per key.
- **Model**: lenient booleans, package-name check for the split pair, and `lastObd` (kept by `sanitized()`, so it cannot disagree
  with `source`) behind `realSource`, which the quick panel now uses.
- **Apps**: `rememberInstalledApps()` (null while loading) re-reads on package broadcasts and on return to the front; a real empty
  state; a pick whose app was removed is dropped instead of split with; tiles are one per activity; numbers sort as numbers;
  the "Recent" key shows only when a tile carries a diamond; the pick hint says "Now pick the right app" first and the left app
  under it (a long name used to push the instruction out).
- **Connections / Bluetooth**: every paired adapter is reachable (the list scrolls; only two were shown), the list is read again
  when the driver comes back from Android's Bluetooth settings, a chosen adapter that is no longer paired stays visible and says
  so, long names end in "..." instead of pushing the address off. Bluetooth chosen with no adapter says "Pick below" (amber
  outline) instead of "In use" next to "No data source selected". "Pair a new adapter" moved up beside the list heading.
- **Connections / Wi-Fi**: host and port boxes reach the card's content edge like every other row.
- **Display**: "Open music apps in a window" says "This unit opens them full screen: freeform windows are off" when that is the
  truth (it promised a window regardless).
- **Meg**: the voice status line has two lines (the key-refused instruction was cut off); "Try again" and "Forget all" are 56 px;
  "Tap to confirm" stands down after 4 s (left armed, a later tap wiped every note).
- **Services** (lead's request after the move to build-time keys, config/ApiKeys.kt): Settings > Meg ends with a read-only
  "Services in this build" list, OpenRouter / ElevenLabs / Deepgram with what each is for and "Key in the build" or "No key". The
  key text is never shown and there is no key entry anywhere. Chat's subtitle says "No OpenRouter key in this build: commands
  only" when that is so, instead of a plain On that cannot work.
- **Meg's notes**: the duplicate "Notes" heading under the "Meg's notes" title is gone; the subtitle says how to delete.
- **Category list**: no chevrons (nothing drills in: it is list/detail).
- **Projection (demo)**: the four options and CarPlay used to flip on a tap and flip back on the next visit, reading as settings that
  do not stick; they now say where the real choice lives. "+ Add" has a 56 px target.
- **Phone (demo)**: Keypad, Add call and Phone did nothing in a call; each now says it is not part of the demo. A long caller name
  stays inside its card. Recents names end in "..." clear of the time. Dead code on the dial pad removed.
- **Copy**: Motion and Canbox subtitles say what the choice does (subtitles of rows with wide chip sets stay short: a longer
  Standby or Night colours line ran under the chips).
- **Themes** (owner request via the lead): `Settings.theme` is now a `ThemeId` id (a value class over a string), cleaned to
  letters, digits, `-` and `_`, at most 32. An id this version does not know (written by a newer version) is kept as it is and
  drawn as the default, so a downgrade and upgrade round trip keeps the driver's choice. `ui/screens/ThemeChoices.kt` is the one
  place an id becomes a palette: the Display picker and `CockpitApp` both call `ThemeChoices.resolve`, so the card marked is
  always the look drawn. The picker is a row of cards, each drawn in its own look (background, surface, accent and data
  swatches, name in the look's own text colour), scrolling sideways when there are more looks than fit; a tap applies at once
  everywhere (the palette is keyed on the setting). **Hookup for design's theme list:** replace the body of `ThemeChoices.all`
  with a mapping of their list, e.g. `Themes.all.map { ThemeChoice(ThemeId(it.id), it.name, it.palette) }`, keeping the
  default look first. Stored values from older builds ("Ford", "Midnight") are the same ids.
- **Wake phrases** (lead's heads-up for team meg): `Settings.wakePhrases`, a set of phrase ids stored as `wake=hey_meg,...`,
  validated against `WakePhrases.KNOWN` (unknown ids dropped; every phrase off is a real choice and is kept). Default `hey_meg`.
  A "Wake phrases" page under Meg lists every known id with On/Off and its false-wake note, and says what still calls her when
  all are off. **Hookup for team meg:** replace `WakePhrases.KNOWN` / `DEFAULT` in `data/Settings.kt` with their table's ids and
  defaults, and `WAKE_INFO` in `MegSettings.kt` (label, false-wake note per id) with their table; their listener reads
  `settings.flow.value.wakePhrases` at use time (as Meg already does for voice and chat) so a change takes effect at once.

## Still weak

- A voice picked in a build without an ElevenLabs key stays selected while the status line says the phone voice speaks. Kept on
  purpose: the pick is the driver's choice and takes effect in a build that has the key; the line under it says exactly what is
  happening, and Services shows the missing key.
- The demo Phone tabs are about 48 px tall (shared `TabPills`).
- Both looks are navy; the night look only dims text, and the night `dim` text is near 4.4:1 (theme belongs to no single team).
- `ui-not-source` ARCH-06 (SettingsScreen calls `pairedAdapters()`) is still there: fixing it means removing its `KNOWN` entry in
  `ArchitectureRulesTest`, which this brief does not allow us to edit.

## Touched outside my area

- Merged the lead's `f6519a3` (keys from the build, no clipboard) as asked; no conflicts with this work.

- `CockpitApp.kt`: Apps uses `rememberInstalledApps()` and passes `loading`; the quick panel's Simulator toggle uses
  `settings.realSource`; Projection gets `onNotice` (5 lines).
- Existing tests that pinned old behaviour: `data/AppIndexScaleTest` (reference order now numbers-as-numbers),
  `data/SettingsTest` round trip (sets `lastObd`), `monkey/AddressBoxTest` (port box position).

## Requests to other teams

- **Voice/Meg**: spoken numbers ignore the unit settings: `CarTalk.kt` and `CarAlerts.kt` say degrees C and km, `MegBrain.kt`
  sends "Coolant N°C", while the screens show °F / mph.
- **Voice/Meg**: car alerts and usual trips run from `CockpitApp` effects, so with only the service alive (activity gone) the
  "Car alerts: On" setting does nothing.
- **Trips**: `Trips.kt` uses the 24 h `Fmt.clock` whatever Settings > Display > Clock says.
- **Drive**: `shiftRpm` means three things (bar from shift-2000, hint at shift-400, overlay at shift, which nobody raises), and
  both Drive reads are `remember { derivedStateOf { } }` with no key.
- **Shell**: the status bar's right cluster shifts about 60 px when the OBD "sim" tag disappears.
- **Theme**: lift night `dim` text to at least 5:1.
