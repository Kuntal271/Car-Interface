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
- **Display**: "Open videos in a window" says "This unit opens them full screen: freeform windows are off" when that is the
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

## Wave 2: everyday QA (settings, apps, phone)

The journeys and their end-to-end tests are listed in [settings-daily.md](settings-daily.md): 20 things a driver does every day,
voice phrased as recognition delivers it, from real device states (screen in front, permissions refused, offline, no chat key,
warm start, restart). A recorded phone book in the Phone table's real shape is in `app/src/test/resources/contacts/phonebook.tsv`.

### What broke, each with its test (all fixed)

| Break | Test |
|---|---|
| Contacts refused: "call Aarav" and "message Aarav ..." answered "I couldn't find Aarav in your contacts" (the book reads empty), sending the driver to look for a contact that is there. Team meg fixed the same in parallel (`noContactsAccess`); the merge keeps theirs, these tests hold it | `PhoneVoiceDailyTest.contacts refused, ...` (both) |
| Call permission refused: the dialer opened with the number, and she said "I need permission for calls. Allow it once on the screen", when no permission prompt was shown, only a dialer waiting for Call | `calls refused, the dialer opens with the number and she says one tap is needed` |
| "umm call Aarav please" went to the chat model: with no key or offline, "I can't reach my chat right now" and no call (team meg added the same fillers in parallel; merged, plus "okay" / "acha" in front of a command, never alone since alone they answer yes) | `Hinglish, fillers and Hey Meg still call` |
| A command after the opt-in wake phrases ("hey girl ...", "girl ...", "hey AI ...") did not parse: only "hey Meg" / "Meg" were taken off the front | grammar, through the same tests' normaliser |
| Settings pages by voice did not exist: "wake phrases", "change the theme" went to the chat model, which could say "here are your wake phrase settings" while opening Display, or claim a change it never made; "go to wake phrases" became a Maps route to "Wake Phrases" | `SettingsDailyTest.wake phrases, said from Home, ...`, `change the theme opens Display, ...` |
| A theme by name did not exist ("switch to Midnight theme"); the chat model could say "Switched!" with nothing changed | `switch to Midnight theme applies it, says so only then, ...`, `a theme that does not exist ...`, `PhoneVoiceDailyTest.the model's act for a theme ...` |
| An installed app by name did not exist: "open WhatsApp" went to the chat model, "go to WhatsApp" became a Maps route | `open WhatsApp ...`, `WhatsApp kholo and go to WhatsApp open the app, not a route`, `an app that is not installed ...`, `go to the airport is still a route` |
| "change the theme" first parsed as a theme called "Change The" (found by the test; pages are now checked first) | `change the theme opens Display, where the theme is` |
| The wake listener's loader thread caught `Exception` but not `Error`: a missing or unloadable native library (`UnsatisfiedLinkError`) crashed the whole launcher. Found by `SettingsMonkeyTest` tapping "Try again" | `SettingsMonkeyTest.everySettingsPage` |
| `TaskLauncher.showApp` (Media's Video button, "open YouTube Music") skipped the background-start check every other hand-off makes, so a start Android blocked behind another app still counted as opened | none: Robolectric does not model Android's background-start rule (read and fixed; `openApp` shares the check) |

| Settings > Display showed about three of the six looks in a sideways row with no scroll hint: with Midnight picked Daylight's name was cut and OLED black, Graphite and Aurora were out of sight (found by team home). Now a 3-column grid under its own heading: six fit in two rows, each name whole, more would scroll | `ThemeGridTest` (head unit, phone at 1.3x text, the last theme tapped) |

### What changed

- **Voice, new commands** (`voice/core/SettingsTalk.kt`, phrases, plan and replies in one file): `OpenSettings(page)` for Settings
  pages by the words people use ("display", "theme", "wake phrases", "change your voice", "units", "bluetooth settings"...),
  `SetTheme(name)` for "switch to / use / change theme to X", "X theme lagao", and `OpenApp(name)` for "open / launch X", "X kholo",
  and "go to / switch to X" when an installed app is called exactly X (otherwise the place, as before; the answer to "Where to?" is
  always the place). Car parts ("open the door", "khidki kholo") are never taken for apps. The chat model has matching `act` forms
  (`settings_page`, `theme`, `app`), so it acts through the same planner instead of claiming. A name that holds one of the
  cockpit's screen words ("open settings menu") is never taken for an app, and a name no installed app has goes on to the chat
  (whose claims core now checks); with the chat off or out of reach she says "I couldn't find an app called X on this unit".
- **Honest replies**: the theme switch is said only once the store holds it ("Switched to the Midnight theme."), a theme that does
  not exist names the ones that do, an app that is not installed is said so, and nothing is said in advance of the effect.
- **Cockpit host**: `openScreen("settings/<page>")` opens Settings on that page (`SettingsPage.byKey`), `themeNames` / `setTheme`
  from `ThemeChoices`.
- **Calls and messages**: the dialer reply `dialerReady()` ("The dialer is open with the number. Tap Call.").

### Touched outside my area (wave 2)

The everyday journeys the lead gave this team run through Meg, so the fixes are in her files; each is small and has its test:
- `voice/core`: `LocalGrammar.kt` (fillers and the opt-in wake phrases in front; the settings and app phrases hooked in),
  `MegCommand.kt` (three commands), `Planner.kt` (`apps`, two effects, the three commands delegated),
  `Compound.kt` ("Where to?" answered with "go to X"), `Replies.kt` (`dialerReady`), `ActForms.kt` (three forms),
  new `SettingsTalk.kt`.
- `voice/android`: `MegController.kt` (MegHost `themeNames` / `setTheme`, the plan context gets the apps),
  `MegEffects.kt` (OpenApp, SetTheme; the dialer reply), `TaskLauncher.kt` (`openApp`, `showApp` checks background starts),
  `WakeWord.kt` (catches `LinkageError`).
- `CockpitApp.kt`: the host's settings page and theme (6 lines). After core's ShellNav (every screen request through one route,
  `MegHost.opened`), the page key is set first and the request goes through `open("settings")`; `Replies.screenName` names
  "settings/<page>" as Settings. The plan context moved to meg's `MegKnows.kt`, which now passes the apps.
- Team home's `daily/DailyShellTest` swiped the old sideways theme row and counted x 572 as its left edge; with the grid the themes
  start at the card's content edge (x 412), so that one constant and its comment changed.

### Requests to other teams (wave 2)

- **Meg**: a chat reply with words and no `act` is spoken as written (MegChat `answered`): "Done, I changed your wallpaper!" with
  nothing done is still possible; only the prompt rule guards it. A check that a reply claiming an action ("done", "switched",
  "opened", "calling", "set") came with an act, else the honest line, would close the class of bug the owner hit.
- **Meg**: with one working `act`, `MegHarness.telling` speaks the model's own words, which can over-claim ("opened display settings
  and switched to dark mode" for an act that only opened settings).
- **Meg**: `TaskLauncher.placeCall` reports success whenever `TelecomManager.placeCall` does not throw; on a unit with no phone account
  or hands-free link nothing rings and she says "Calling ...". Checking `TelecomManager.getCallCapablePhoneAccounts()` (needs
  READ_PHONE_STATE) or the call state a few seconds later would make it honest.
- **Meg**: `ContactMatch.close` (score 40-50) calls a one-letter mishearing ("Amit" for Ankit) straight away; a confirm for
  close-only matches would avoid ringing the wrong person.
- **Meg**: "Mobile or office?" after a pick between two people does not say whose numbers; "Rahul Sharma, mobile or office?" would
  (my change was reverted at the merge, since `MegDailyTest` pins the current words).
- **Meg**: "open radio" with Demo data off says "Opening Radio." while only a "No radio app found" notice appears
  (`AppLauncher.launch("radio")` is always false; CockpitApp `realOrDemo`); "open phone" the same with no dialer.
- **Meg**: "text mom" (one word after the name) goes to the chat, and "call nine eight four five ..." in number words is looked up as a
  contact name.

## Wave 3: screen control (ADR-0016), the driver's controls and ScreenPrefs

The new journeys and their tests are rows 21-34 of [settings-daily.md](settings-daily.md).

### What was built

- **Settings** (`data/Settings.kt`): `screenControl` (on), `screenWhileMoving` (on), `screenBlocked` (a set of packages) and
  `screenSeeded`, stored as `screen`, `screenMoving`, `screenBlocked`, `screenSeeded`, and a `schema` key (2) written with every save.
  A file from before reads as the defaults; an empty blocked list (every app unticked) stays empty; a damaged list keeps only package
  names, at most 300.
- **Defaults** (`data/ScreenBlocking.kt`, pure, no voice/): twelve payment and banking apps, each checked against its Play Store
  listing on 2026-12-17: Google Pay `com.google.android.apps.nbu.paisa.user`, PhonePe `com.phonepe.app`, Paytm `net.one97.paytm`,
  BHIM `in.org.npci.upiapp`, YONO SBI `com.sbi.lotusintouch`, iMobile Pay `com.csam.icici.bank.imobile`, HDFC Bank
  `com.hdfcbank.android.now` and PayZapp `com.hdfcbank.payzapp` (HDFC's old `com.snapwork.hdfc` is gone from the store), Axis Mobile
  `com.axis.mobile`, Kotak 811 `com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge` and Kotak Bank (listed as "Old")
  `com.msf.kbank.mobile`, Google Wallet `com.google.android.apps.walletnfcrel`. On the first run every installed app whose name
  contains bank, pay, UPI or wallet is ticked too (`ScreenAccess.seed`, from MainActivity, off the main thread, once).
- **ScreenPrefs** (composition root, `ScreenControl.kt`): `Settings.screenPrefs()`; `MegHost.screenPrefs` (default `ScreenPrefs()`)
  implemented in CockpitApp, read at each use; and for core's service, which runs with no screen composed,
  **`ScreenAccess.prefs(ctx)`**, which reads the store at each call (no setter to wire).
- **Settings > Screen control** (`ui/screens/ScreenControlPage.kt`, a new category): Android's Accessibility switch for Cockpit
  (on/off, read again on every return) with a button to that page; on Android 13+ while off, "Greyed out? App info, ⋮ menu > Allow
  restricted settings first" with an App info button; Notification access with its button (when the build has the listener); the
  On/Off and "While driving: Allowed / Parked only" switches; the blocked apps ("12 apps she never reads or touches", Choose): every
  installed app with a tick box, the blocked ones first (the order fixed while the list is open, so a row does not jump under the
  finger), a search, and blocked apps that are not installed listed too so they can be unticked. A build without an accessibility
  service (the plain phone demo) shows one paragraph saying screen control is in the -media build, and no switch. "In the build" is
  asked of the package manager (a service of Cockpit's with the accessibility action), so it follows core's manifest by itself.
- **By voice** (`voice/core/SettingsTalk.kt` `ScreenPhrases`, effects in `MegEffects.kt`): "turn off / turn on / switch off screen
  control", "screen control on", "screen control band karo"; "don't use apps while driving", "no apps while driving", "you can use
  apps while driving"; "block X", "unblock X", "X ko block karo", "add X to the blocked apps"; "which apps are blocked", "kaunse apps
  blocked hain"; "open screen control settings". App names are matched with spaces squeezed out ("phone pe", "pay tm") among the
  installed apps and the default list. She says what the store holds after the change ("PhonePe is already blocked."), names the
  blocked apps as the driver knows them, and in a build without the service says "Screen control isn't in this build of Cockpit"
  and changes nothing. Chat model forms `screen_control` and `screen_block`.

### Touched outside my area (wave 3)

- `MainActivity.kt`: one line starts the first-run seeding thread. `CockpitApp.kt`: `screenPrefs` on the host (1 line).
- `voice/android/MegController.kt`: `MegHost.screenPrefs` with its default (added, nothing reordered). `MegEffects.kt`: the three
  screen effects, through a file-level function. `voice/core`: three commands, three effects, two act forms, the Settings page key
  "screen".

### For other teams (wave 3)

- **Core**: read the driver's choices with `ScreenAccess.prefs(context)` in `ScreenService` (each call reads the store, so a change in
  Settings or by voice applies to the next act). Settings decides "in the build" from the package manager, so nothing else is needed
  for the page; the plain demo manifest must keep removing the service (as it does the listener).
- **Meg**: `MegHost.screenPrefs` is live; "Meg, stop" during a run is yours (`ScreenRuns.stop`). The settings phrases above must stay
  ahead of any loop phrase that starts with "block" or "turn off".
- **Lead**: no change to `ScreenContract.kt` was needed.

## Backlog 6: a Driving page in Settings (and Meg's hearing field)

- **Fields** (`data/Settings.kt`, schema 3): `speedReminderKmh` (0 = Off; stored in km/h), `breakReminderH` (Off, 2, 3; default 2),
  `speedVolume` (Off, Low, High; enum `SpeedVolume`), `startVolume` (-1 = Leave it, else a level of 30), and for backlog 0 `hearing`
  (`Hearing.Phone`, the default, or `Best`). A damaged value falls back to its default; a damaged `hearing` is always Phone, so no
  audio goes anywhere the driver did not choose. Choices and cleaning are in `data/DrivingPrefs.kt` (`DrivingChoices`).
- **mph**: the speed reminder offers 60/80/100/120 km/h, or 40/50/60/75 mph stored as their km/h, labelled as round mph.
- **The one list of what is built**: `Built.DRIVING` (empty) and `Built.HEARING` (false) in `data/DrivingPrefs.kt`. Settings > Driving
  is listed only when `Built.DRIVING` has a row, and shows only those rows; the Hearing row (Settings > Wake phrases, under the
  phrases) only when `Built.HEARING`. **Hookup:** item 7 adds `SpeedReminder` and `BreakReminder`, item 8 adds `LouderWithSpeed` and
  `StartVolume`, team speech sets `HEARING = true`, each in the same commit as its feature. Nothing else to change.
- **Readers**: item 7 reads `speedReminderKmh` and `breakReminderH`; item 8 reads `speedVolume` and `startVolume`; speech reads
  `hearing`. Read `SettingsStore.get(ctx).flow.value` at use time so a change applies at once.
- **The list fits** any number of pages: rows share the card's height (76 each up to nine, closer after).
- **Voice**: team meg's `PrefTalk.kt` was not pushed when this was written, so these settings by voice are left to meg.
- **Tests**: `settings/DrivingSettingsTest` (defaults, restart, damaged values, an older file, round mph, nothing unbuilt listed, the
  page with every row: each help line ends before its row's chips). `Units.KM_PER_MILE` was made public for the mph choices.

## Backlog 13: take everything with you to the car

- **Settings > About**: "Save a copy" (Android's file picker: a USB stick, Downloads; the row says anyone with the file can read
  your places and notes) and "Bring a copy in" (picks a file, says "This copy holds 84 trips, 12 fill-ups, 6 notes", adds it after
  Add, then says what was added). Nothing is sent anywhere by Cockpit. The font credit joined the trademark note to make room.
- **The file** (`data/CockpitCopy.kt` `CopyFormat`): plain text, `cockpit-copy 1`, where it came from, then sections (settings as
  key and value; trips, fuel, service, notes and navigations as their own files' lines; recent places), ending with a SHA-256 of
  everything before it. Refused, changing nothing and saying why: a file over 50 MB (never loaded), not a Cockpit copy, from a newer
  version, or cut short (no end line, or the checksum does not match).
- **Bringing it in** (`CockpitCopyIo`, through the app's live stores so the screens and Meg see it at once): every section is read
  by its own store's parser on a scratch file. `CopyMerge`: trips and fill-ups by id, notes by words and minute, navigations by time
  and place, recent places as a union; demo records never; the newer service record of each item wins. Settings are the copy's,
  except that an app without car data keeps its own connection (no OBD address comes in) and `carData` is never taken from a copy.
  No key is in the file (keys come from the build).
- **Tests** (`settings/CockpitCopyTest`): the file reads back as written, lines that look like its own included; cut, foreign,
  newer and huge files refused (a huge one never loaded); the merge rules; Lite keeps its connection; a round trip into an empty app
  gives equal trips, fills, service, notes, navigations and settings, and a second bring-in adds nothing.
- **Not yet**: saved places other than the recents (backlog 1's) are not in the copy until maps' store exists: add its lines as a
  section in `CockpitCopyIo.make` and a merge in `bringIn`. Reminders (backlog 9) the same. Not tried on a phone: the file pickers
  are Android's own and are not covered by a test here.

## Data stores: qa-monkey's trip and fuel findings, two confirmations, saved places in the copy

| Break | Fix | Test (`settings/StoreFixesTest` unless named) |
|---|---|---|
| HIGH: a drive that ended while the unit's clock still read 1970 was thrown away when the history was full (`FileTripStore.add` sorted by start time, then took the first 200: the new trip sorted last) | `StoreRules.trim`: a full history drops its oldest record, never the one just saved | `aDriveThatEndsWhileTheClockReads1970IsKeptWhenTheHistoryIsFull` |
| The same in the fuel log (`FileFuelLog.add`, 500 fills) | the same rule | `aFillLoggedWhileTheClockReads1970IsKeptWhenTheLogIsFull` |
| The same line twice in trips.tsv was two trips with one id | `FileTripStore.load` keeps the first of each id (the fuel log already kept one) | `theSameTripLineTwiceIsOneTripAndDeletingItLeavesNone` |
| Trips' Confirm and the fuel log's "Delete last" Confirm deleted whatever was current at the second tap: a trip the recorder saved, or a fill-up Meg logged, between the two taps went instead of the one armed | `TwoTapDelete`: the first tap arms that record's id; the second deletes that id, and a tap on another record arms it instead (TripsScreen, FuelPanel) | `confirmDeletesTheRecordThatWasArmedNeverOneSavedInBetween` |

The service log is one record per item with no cap, so neither of the first two can happen there; a duplicated line is already one
record (the last wins). Home and Work saved on the map (team maps' a336d41, `nav.saved.home` / `nav.saved.work` in its preferences)
now travel in the copy, and fill only an app that has none of its own: the car's Home is never replaced by the phone's
(`CockpitCopyTest.homeAndWorkTravelOnlyIntoAnAppThatHasNoneOfItsOwn`). The map reads them at its start, so a place brought in shows
there after the next start; a reload on maps' side would show it at once.

Touched outside my area for this: `data/Trips.kt`, `data/FuelLog.kt`, `ui/screens/TripsScreen.kt`, `ui/screens/FuelPanel.kt` (the
lead's assignment), new `data/StoreRules.kt`.

## The copy keeps each install's own car, and item 20: Ready to drive

**The copy (the PM's finding).** A copy from the S24's demo or from Lite put the head unit on "Simulator", with the demo's drives in
its history. `CopyMerge.settings` now never takes, in either direction, what belongs to the install: `source`, `lastObd`, the
adapter (`bt`, `btName`, `tcpHost`, `tcpPort`), `demoData`, `record` (sessions) and `screenSeeded` (`KEPT_KEYS`); `carData` was
already the app's own. The demo's drives were never in its file (`VehicleRepository` writes no simulated drive): they came with
`demoData=true`, which no longer travels. Screen control's blocked apps are joined (an app either side kept Meg out of stays out),
never replaced. Tests (`settings/CockpitCopyTest`): `aDemoCopyAndALiteCopyLeaveTheUnitOnItsOwnAdapterAndJoinTheBlockedApps` (the
whole way through `CockpitCopyIo.bringIn`), `theUnitsCopyNeverPutsThePhoneOnItsAdapter`; the Lite test now also checks that the unit
takes no adapter from the phone.

**Home, Work and recents at once.** The map's `NavStore` (source/OpenNav.kt, team maps' file, agreed with the lead) now watches its
preferences: when a copy writes `nav.recents`, `nav.saved.home` or `nav.saved.work`, `OpenNav`'s recents and `SavedBook`'s Home and
Work are read again on the spot (the listeners are held by the store: preferences hold them weakly). No restart, and a route started
before (resumed after a restart) remembers into the fresh list, so it never writes the old recents back. Test:
`settings/CopyPlacesNowTest`. The PM's `data/CopyFromPhoneTest` (docs/teams/findings/pm.md) is in as written, and green.

**Ready to drive (backlog 20).** The first page in Settings' list. Settings still opens on Display: opening on this page broke a
dozen tests of other teams that expect Display first (the daily shell, quick panel and notice tests), so that is the lead's call. One list
(`data/ReadyToDrive.kt` for the words, `ReadyAccess.kt` for what Android says, `ui/screens/ReadyPage.kt`):

| Row | OK when | Not OK says | The button |
|---|---|---|---|
| Microphone | RECORD_AUDIO | Meg can't hear you | Allow: Android's dialog |
| Location (precise) | FINE | none: no position, routes or GPS speed; approximate only: the map can't follow the car | Allow / Make precise: the dialog |
| Contacts and calls | READ_CONTACTS and CALL_PHONE | Meg can't call anyone by name | Allow: the dialog |
| Music access | notification access | Meg can't see or control the players | Allow: Android's listener page |
| Show over other apps | canDrawOverlays | a route Meg starts behind another app stays hidden | Allow: Android's overlay page |
| "Hey Meg" model | the model is on the unit | can't wake her (37 MB, once); "downloading" while it is | Download: the wake word starts again |
| Internet | a validated network | no chat, place search, routes or streaming | Wi-Fi: Android's page |

A permission asked before (kept in the "ready" preferences) that Android would no longer explain is refused for good: the button
says "App settings" and opens Cockpit's own page in Android's settings. A row this build cannot have (no notification listener in
the plain demo; a permission the manifest does not declare) says so and has no button. Every row is read when the page opens and
again each time the driver comes back to it; nothing is asked or opened by itself. Tests (`settings/ReadyPageTest`): the words and
button of each state; the first row of the list, tapped, opens it, and with all 11 pages each row is still at least 56 high (62);
opening asks nothing, Allow asks for the microphone, and the
row reads OK after coming back with it allowed; approximate location is not OK and says why, then OK once precise; refused for good
opens the app's own settings page and asks no dialog.

System pages open through `AppStarts.start` (full screen), the first one the unit has.

Touched outside my area: `source/OpenNav.kt` (the watch, 12 lines).

### qa-monkey's round 3, breaks 17 and 18 (the copy)

- **17, a copy into a full history (200 trips)** dropped one of the unit's own trips, counted 20 as added while nearly all went
  again, and "added" 19 more the second time. `CopyMerge.trips` and `CopyMerge.fuel` now take only the room left (`MAX_TRIPS`
  200, `MAX_FILLS` 500), newest first: a copy never pushes out the app's own records, and what is said to be added stays.
- **18, a copy saved while a record is still being written lacked it.** `CockpitCopyIo.make` reads the live stores (what the
  screens show) in each file's own line format, not the files.
- Tests: their three, as written, in `settings/CopyFullHistoryTest` (their `MonkeyRound3Test` also holds media's two, so I took
  only these). Also `HomeCoverTest.kt:49`: the lead's one-line lint fix (the state made outside `setContent`).

### The first start: Home's setup line, and Ready to drive in both windows

- **Home** shows one quiet line, "7 things to set up ›" with a small warning mark, in the free space of the Shortcuts line (after
  its label, before "Edit Home ›" and its tap area) while the microphone or location is not OK. A tap opens Settings > Ready to
  drive. It is read again each time Home comes to the front and is gone once both are allowed. `ui/screens/SetupLine.kt`; one call
  in `CockpitApp` (Home's branch), left out of snapshots. The count is every row still to fix (`ReadyRows.open`).
- **Ready to drive** now draws each row's mark next to its button, inside the card. It used to stick out past the card's right edge.
  The lines were shortened so each one fits on one line.
- Looked at in both windows, the head unit's 1280 x 800 and the S24's (w780dp-h360dp-land-xxhdpi, letterboxed), day and night, Home
  and the page (`SetupLineTest` writes them to app/build/setup-shots). Tests (`settings/SetupLineTest`): the line in both windows
  covers no other text and opens the page; it goes once both are allowed, also on coming back; in both windows, day and night, the
  Allow of the microphone, location and contacts asks Android, and over other apps and Wi-Fi open their pages.

Touched outside my area: `CockpitApp.kt` (the one call).

### qa-drive round 3 (24, 27, 30, 31, 33)

- **24** Save a copy / Open on a unit with no file picker: the `ActivityNotFoundException` is caught and the row says so.
- **27** A note from a copy on a subject this app has a newer note on is not taken: the newer one stands (`Memory.replaced`).
- **30** Ready to drive with the unit's location switch off: "Location is off on this unit", and "Switch on" opens Android's location page.
- **31** The start-up's own question now marks the permissions asked (`MainActivity.startMeg`), so a refusal for good there sends the
  page's button to Cockpit's own settings page on the first tap. That button now says "Allow" in every state; it used to say
  "App settings" when refused for good.
- **33** The copy keeps 5 recent places, as the map does, so "added" places are places on the map.
- Their tests for these (`DriveWeekThreeTest`, on claude/team-qa-drive 614ed3e) pass here. I did not commit their files, which also
  hold other teams' red tests. 12 (GpsWaiting's words) is not done.

## Backlog 19: smoothness you can read on the phone

Settings > About, in every build (the demo and Lite included), now has a **Smoothness** block: "Smooth: 99 of 100 frames under
8 ms" ("Uneven" below 99, and the share is never rounded up), then the last minute of use: the median, the 99th percentile, the
slowest screen by name, and whether effects were reduced to keep up (the governor's Light mode).

- **The minute before About opened**: the page reads `Smoothness.read()` once as it opens (`remember`). Frames drawn while it is
  open never change what it says (`SmoothnessTest.aboutReadsTheMinuteBeforeItOpened`).
- **A minute of use**: `FrameMeter` already makes a report every 5 s. Each report now also hands `Smoothness` a histogram of its
  frames (0.1 ms steps up to 50 ms), and the last twelve reports that had frames are kept. A parked, still screen draws nothing and
  sends nothing, so it does not push the minute out.
- **No figure without frames**: with no timings it says "This device gives no frame timings"; with fewer than 300 frames it says
  how many were measured and that more are needed. No median, no "of 100".
- **The limit**: below 120 Hz it says "This screen shows 60 frames a second: it can't show one faster than 16.7 ms. 8 ms is what
  120 Hz needs; here it is headroom" (the rate is the window's display rate, read when the meter starts).
- **Cost while About is closed, measured** (`SmoothnessTest.theCostWhileClosedIsMeasured`): the meter's per-frame work is unchanged;
  `FramePipeline.record` allocated under 1 kB over 100 000 frames, which is the measuring itself; one object per frame would be
  1.6 MB. The only addition is the histogram per 5 s report: median 0.027 ms for a full 600-frame window on this machine.
- The debug-only Developer group keeps the frame-time overlay switch, with the live p50 / p99 in its line; its "Build" and "Frame
  time" rows went to make room.

Not verified: on a real phone or the unit (Robolectric delivers no frame metrics; the figures in the tests are fed to the pipeline).
The S24's refresh rate as Android reports it to a window that is letterboxed is not checked. "Save a copy"'s help line wraps onto
the row under it; a test of another team (`DailyRecentPlacesTest`) pins its words, so I left it.

### About: every line in its own row

"Save a copy"'s help wrapped across the hairline into "Bring a copy in". It now reads "Anyone can read it. No reminders or learned
drive times" (the same meaning: what is not in the copy), on one line, with the help as wide as the button leaves (496). "Bring a copy
in" says "Settings, places, notes, fuel, service and trips" (the row's title says it comes from another Cockpit); a long "This copy
holds ..." may take a second line there, which is the last copy row and has no hairline. The no-file-picker line is shorter too.
`DailyRecentPlacesTest` checks the new words. `settings/AboutLayoutTest`: at 1280 x 800 and in the S24's shape, with the smoothness
block at its longest (full detail, effects reduced, the longest screen name, a 60 Hz limit), no two texts on About overlap and the
Save help ends above its hairline. Not covered by it: the Save row's other lines ("Saved. ...", "Not saved: ...", the no-picker
line) and a long "This copy holds ...", which only appear after the file picker answers.

### qa-monkey round 5, break 29; the ears of a file with no version number

- **29**: frames slower than About's scale (50 ms) are said as "over 50 ms", never "50.0 ms" (`Smoothness.pct` gives no upper edge
  to the last bin); a negative or not-a-number timing is not counted at all (`FrameStats.histogram` skips it; `record` and the
  governor are unchanged). Their two tests, as written, are in `settings/SmoothnessTest`, with one more: broken timings beside
  real ones leave only the real ones counted.
- **Hearing, the lead's decision**: a file with "Phone" and no schema number, or an unreadable one, reads as Phone (no build wrote
  such a file: it is damaged, and a damaged file never sends sound away). Only a readable schema below 4 moves to Best; no hearing
  key stays at the default. `DrivingSettingsTest` now asks for that (its old assertion asked the opposite); `GuardHearingTest`
  (copies never put a phone chosen here online) passes unchanged.

## Night round, 24 December

- **S6** Allowing the microphone from Ready to drive starts Meg on the return to the screen (`MainActivity`, a resume watch: the
  dialog only pauses the activity). `ReadyPageTest.allowingTheMicrophoneHereStartsMegAtOnce`, with a pause, not a stop.
- **S13 + S26, the owner's favourites** (Settings > Display > Themes): three chips above the looks, "By day", "After sunset" and
  "Each day". By day a tap puts the look on, as before; after sunset a tap makes it the night look, and a second tap goes back to
  "the same look"; each day has a Turn on / Turn off switch and ticks the looks a new day picks from (none ticked: every look but
  the driver's own picture). Picking a look by hand, or by name by voice, turns "each day" off and says so. One rule,
  `data/ThemeSchedule`, gives the look for a moment, and both Cockpit's screen and Meg's window over other apps use it
  (`ThemeChoices.now`). The day's look follows the date: the same all day, a different one the next, worked out again whenever the
  screen changes (a wake from standby on a new day too), never in the middle of a screen. At night the chosen look still gets its
  night colours. Voice: "use Natsu at night", "raat ko Konkan lagao", "after sunset use Ukiyo"; "a new theme every day on", "roz
  naya theme on karo". Stored as `themeNight`, `themeDaily`, `themeDays`. Tests: `ThemeScheduleTest` (the rule, a week of days, the
  restart, Meg's window, the page), `ThemeWordsTest`.
- **M14** Only the notes a question is about go to her online chat (`MegChat.aboutThis`, `Memory.find`): "tell me a joke" no longer
  carries a saved locker code. The Notes page says "Kept on this unit. One you ask about may go to her online chat and voice", and
  SECURITY.md lists notes among what is sent. `NotesToChatTest`.
- **M15, M37** Screen control says what goes online: the switch reads "When you ask, that app's screen goes to her chat model"
  (off: "Off: she reads no other app"), and under Blocked apps: "She sends the words on that screen, and sometimes a picture of it,
  to OpenRouter. Password fields and blocked apps are never sent. To keep an app private, block it." Chat on reads "Your words go to
  Tencent's model, via OpenRouter" (`MegBrain.MODEL_MAKER`, checked against `MODEL`); off: "Commands only. Screen control has its
  own switch". `ScreenControlPageTest.thePageSaysWhatIsSentAndOverlapsNothing`.
- **S47** Settings > Meg with the microphone refused shows "Microphone not allowed" and "Allow ›" in place of a "Try again" that
  only repeated the refusal: it asks on screen, or opens Cockpit's own page once Android will not ask again. `MicAllowTest`.
- **S50** A speed limit chosen mid-drive is its own: lowered or raised while over, the new limit is said (`DriveReminders` resets
  its over/said state when the limit changes). Two tests in `DriveRemindersTest`.
- Left tonight, to keep the allowance: S19, S27 (signing: state and proposal only), S20, S58 (build numbers), S25, S39, S43, S44,
  S45, S46, S49, S52, S53, S55, S57, M36.

## Night round, third pass (the PM's shell four)

- **M12** Music search and app search lock above 10 km/h, the map's own rule, now in one place (`data/TypingLock`,
  `rememberTypingLocked`): read-only, keyboard and focus gone, "Pull over to type, or ask Meg", and "Play in YouTube Music" off.
  Recent searches and app tiles stay tappable. An unknown speed and the simulator do not lock. The GPS is held while Media or Apps
  is on screen (`rememberScreenSpeedGps(typing = ...)`, one argument in CockpitApp), so the S24 without an adapter knows the speed.
  `TypingLockTest`. The map search keeps its own check (same 10 km/h); not moved onto the shared one tonight.
- **S20 + S45 (= S58)** A build number that only goes up: the minute of the commit (`data/BuildStamp`, `app/build.gradle.kts`),
  for demo, Lite and release only (debug stays 1, cacheable). The demo now builds as versionCode 29969352, versionName
  "0.1.0-demo+29969352.911fac37", far above every earlier APK (all were 1, the owner's v46 too); without git, the minute of the
  build. About shows "Build 29969352, 911fac37" under Version. The crash record starts with its build and Android version, and About
  shows "Last error" with when and what broke ("Wed 24 Dec, 20:25: IllegalStateException") and Save through the system's file
  picker, only when a record exists; nothing is sent. Tests: `BuildStampTest`, `CrashAboutTest`. Not done: the mapping.txt kept
  beside each APK (tools/), and Android's own exit reasons for native crashes.
- **S25** No system question at start any more (`MainActivity.startMeg`): microphone, contacts and calls were asked at once, before
  the first screen, with no reason and without location. Home's "N things to set up" leads to Ready to drive, the one calm list:
  each row says in one line why it is needed (location included) and asks for its own permission only when touched; a No is not
  asked again by itself. Allowed there, Meg starts on the return (S6). Tests changed with it (their old assertion was the start's
  question): `DailyShellTest.firstLaunchPermissionsMicNoThenYes`, `ShellDailyTest.firstLaunch...`, `DriveWeekRoundTwoTest`
  (microphone refused), `DriveWeekThreeTest` (refused for good on the page's own question).
- **S44** Meg's delayed first start is one Runnable (`MainActivity.megStart`): on a pause within those 5 s, with the microphone
  allowed, the service starts at once while the screen is still visible; a start that comes due after the stop does nothing, and the
  next onStart posts it again. `MegStartTest`.
- Left: S49 (approximate location's dead tap; it is in CockpitApp's own location ask, which the architect is moving). The map
  search still has its own 10 km/h check (M12), mapping.txt beside each APK and Android's exit reasons (S45), S19 and S27 (the PM
  checks the signer by hand).
