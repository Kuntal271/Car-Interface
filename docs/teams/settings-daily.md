# Settings, apps and phone: what a driver does every day

The everyday journeys of team settings' area, the way the owner uses the app (Samsung S24, demo build, Meg by voice), each with the
end-to-end test that walks it. Voice journeys start from what speech recognition hands over (small words dropped, fillers, Hinglish,
"Hey Meg" or another wake phrase in front) and go through the real chain: LocalGrammar -> Planner -> MegController / MegEffects ->
TaskLauncher or the cockpit's MegHost -> the screen, the store or the phone. The rule under every test: what she says and what the
screen shows match what happened.

Test classes (app/src/test/java/dev/kuntal/cockpit/settings/):
- `PhoneVoiceDailyTest`: whole Meg turns (the real MegController with fake ears, voice and brain) against the recorded phone book
  (`app/src/test/resources/contacts/phonebook.tsv`, the Phone table's real columns and shapes: two Rahuls, a number synced twice,
  spaces and +91, "N/A", a Devanagari name, a nickname) and Robolectric's telecom, which records the calls really placed.
- `SettingsDailyTest`: the real app (MainActivity, CockpitApp and its Meg host) on the screen the driver is on, Meg asked through
  her typed-command hook, Settings tapped, and a restart (a fresh store reading the file).
- `AppsListTest`, `SettingsStoreTest`, `SettingsMonkeyTest`, `SettingsModelTest` from the first round.

| # | Every day | Start state | Test |
|---|---|---|---|
| 1 | "Call Aarav" | contacts and calls allowed | `PhoneVoiceDailyTest.call Aarav places the call and says so` |
| 2 | "Aarav ko call karo", "umm call Aarav please", "Hey Meg call Priya" | same | `Hinglish, fillers and Hey Meg still call` |
| 3 | "Call Rahul" with two Rahuls, "the second one", "mobile" | same | `two Rahuls, she asks which, and the second one is called` |
| 4 | "Call Rahul Sharma" whose number is synced twice | same | `the same number synced twice is one contact, not a question` |
| 5 | "Call mom" (Amma and Mom both saved), "call 98450 12345", "call 112" | contacts allowed or refused | `call mom, with both Amma and Mom saved, asks which...`, `a number said aloud is dialled`, `...even with contacts refused` |
| 6 | Calling someone not in the book | same | `a name that is not in the phone book places no call and says so` |
| 7 | Calling with contacts refused | READ_CONTACTS denied | `contacts refused, she says she needs the permission, not that Rahul does not exist` |
| 8 | Calling with the call permission refused | CALL_PHONE denied | `calls refused, the dialer opens with the number and she says one tap is needed` |
| 9 | "Message Aarav I'm running late" | contacts allowed / refused | `message Aarav ... opens the message written and ready`, `contacts refused, a message says...` |
| 10 | "Hey Meg open settings please" | on Drive | `SettingsDailyTest.open settings from Drive, said with Hey Meg and please` |
| 11 | "Go to wake phrases", "change the theme" | on Home, on Media | `wake phrases, said from Home, opens that page, not a route`, `change the theme opens Display` |
| 12 | "Switch to Midnight theme" (and a theme that does not exist) | on Home | `switch to Midnight theme applies it, says so only then, and a restart keeps it`, `a theme that does not exist...` |
| 13 | "Open WhatsApp", "WhatsApp kholo", "go to WhatsApp"; an app not installed; "go to the airport" | on Home, on Drive | `open WhatsApp...`, `WhatsApp kholo and go to WhatsApp open the app, not a route`, `an app that is not installed...`, `go to the airport is still a route` |
| 14 | Opening an app from the Apps grid; it shows as recent next time | Apps | `an app tapped in Apps opens, and comes back marked recent` |
| 15 | No apps, apps installed or removed while Apps is open | Apps | `AppsListTest` |
| 16 | Miles instead of km, seen on Drive, kept after a restart | Settings > Vehicle | `miles chosen in Vehicle show on Drive at once and after a restart` |
| 17 | A wake phrase switched on ("girl"), kept after a restart | Settings > Wake phrases | `a wake phrase switched on in Settings is stored and survives a restart` |
| 18 | Demo data off: Canbox, BT and Android Auto lose their "sim" tag | Settings > Connections | `demo data off takes the sim tags off Canbox, BT and Android Auto` |
| 19 | Meg's voice picked, the line under it says what she speaks with, kept after a restart | Settings > Meg | `the phone's voice picked in Settings is stored and survives a restart` |
| 20 | A sentence the grammar does not know: the chat's act, offline, no key | chat on | `PhoneVoiceDailyTest`: `the model's act for a Settings page...`, `...a theme...says so instead of claiming it`, `offline...`, `no chat key...` |

Not testable on the JVM, checked by reading: a call placed through `TelecomManager.placeCall` on a unit with no phone account or
Bluetooth hands-free link is accepted and goes nowhere, and she still says "Calling" (the API reports nothing back); see the report.

## Screen control (ADR-0016)

Tests: `settings/ScreenControlPageTest` (the page in the real app, in each state), `settings/ScreenVoiceTest` (by voice through the
real app and Meg's host), `settings/ScreenSettingsTest` (defaults, the stored form, first-run ticking, the mapping to `ScreenPrefs`).

| # | Every day | Start state | Test |
|---|---|---|---|
| 21 | Open Settings > Screen control and see whether Android's Accessibility switch for Cockpit is on; one tap to that page | service in the build, off / on | `serviceOffSaysSoAndItsButtonOpensAndroidsAccessibilitySettings`, `serviceOnSaysSo` |
| 22 | Come back from Android's settings and see the new state | switched on meanwhile | `comingBackFromAndroidsSettingsShowsTheNewState` |
| 23 | The switch is greyed out on the S24: the page says "Allow restricted settings" and opens Cockpit's app info | Android 13+ (API 35) | `androidThirteenAndLaterExplainsRestrictedSettingsAndOpensAppInfo` |
| 24 | Notification access on the same page | listener in the build | `notificationAccessIsOnTheSamePage` |
| 25 | The plain phone demo: the page says where screen control is, with no switch that could do nothing | no service | `thePlainDemoSaysWhereScreenControlIsAndShowsNoDeadSwitch` |
| 26 | Screen control off, parked only: stored, kept after a restart | service in the build | `bothSwitchesAreStoredAndSurviveARestart` |
| 27 | Tick and untick blocked apps, found by searching | 300 apps; the blocked ones first | `theBlockedListTicksSearchesAndSurvivesARestart` |
| 28 | First run: installed bank, pay, UPI and wallet apps are ticked once; an untick stays | first launch | `theFirstRunTicksInstalledMoneyAppsOnceAndAnUntickStays`, `aRealFirstLaunchSeedsTheList` |
| 29 | "Hey Meg turn off screen control", "screen control on" | on Drive | `ScreenVoiceTest.turn off screen control, said with Hey Meg, ...` |
| 30 | "umm don't use apps while driving", "you can use apps while driving" | on Home | `don't use apps while driving, as recognition writes it` |
| 31 | "unblock paytm", "paytm ko block karo", "block phone pe" (already blocked), "block whatsapp" | on Home | `unblock Paytm, then paytm ko block karo, ...`, `block WhatsApp, an installed app, by its name` |
| 32 | "which apps are blocked", "kaunse apps blocked hain" | on Home | `which apps are blocked names them as the driver knows them` |
| 33 | Screen control by voice in the plain demo: she says it isn't in this build, nothing changes | no service | `in a build without the service she says so and changes nothing` |
| 34 | "open screen control settings" | on Media | `open screen control opens its Settings page` |

## A copy of everything (backlog 13)

| # | Every day | Start state | Test |
|---|---|---|---|
| 35 | Save a copy on the S24, bring it into the head unit: the same trips, fills, service, notes, navigations and settings | an empty app | `CockpitCopyTest.aRoundTripIntoAnEmptyAppGivesEqualDataAndASecondAddsNothing` |
| 36 | A cut, foreign, newer or huge file: nothing changes, she says why | any | `aCutForeignNewerOrHugeFileIsRefusedAndSaysWhy` |
| 37 | Into a used app: nothing twice, the newer service record, no demo records | a used app | `nothingTwiceNothingFromADemoAndTheNewerServiceRecordWins` |
| 38 | Lite takes a copy from the car's app without its OBD adapter | Lite | `liteNeverTakesTheCarsAdapterAndTheCopyNeverSwitchesCarDataOn` |
