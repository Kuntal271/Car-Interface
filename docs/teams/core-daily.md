# Core: what a driver does with the shell every day, and the test that walks it

The owner's set-up: Samsung S24, the demo build, Meg by voice. Each journey is walked through the real MainActivity in Robolectric
(`lifecycle/ShellDailyTest.kt`, driven by `lifecycle/ShellRig.kt`), starting from the state the phone is really in: a plain launch,
the cockpit stopped behind another app, the activity destroyed while stopped, the process killed. Meg hears the words through her
real chain (`Meg.inject`: grammar, planner, effects, the shell's MegHost). What the driver sees is read back from the shell
(`DebugHooks.shown`, `DebugHooks.notice`), the words on screen (the semantics tree) and the pixels; what really happened from the
system (the AudioManager, the intent that brought the app back, the process core).

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 1 | Opens the cockpit | first launch, no microphone grant | `firstLaunchPlaysTheSplashThenHomeAsksForTheMicOnceAndArmsMegOnlyAfterTheFirstFrames` |
| 2 | Presses HOME in Maps | quick panel or Meg left open, activity stopped | `homeFromAnotherAppComesBackHomeWithNoSplashAndNothingOpenOverIt`, `homeFromAnotherAppClosesMegToo` |
| 3 | "Hey Meg, open drive", "drive kholo", "umm open the settings please" | Home | `megOpensDriveAndSettingsFromHomeAndSaysSo` |
| 4 | "Open the drive screen" with Maps in front | activity stopped; or gone (swiped away, Meg's service alive) | `aScreenAskedForWhileBehindMapsOpensAndTheAppComesToTheFront`, `aScreenAskedForAfterTheActivityWasGoneOpens...` |
| 5 | "Open radio" | Demo data off, no radio app | `openRadioWithNoRadioAppAndNoDemoDataSaysSoAndChangesNothing` |
| 6 | "Volume 15", "louder", "mute", "unmute" | music stream at 3 | `volumeByVoiceChangesTheSystemVolumeAndSaysWhatTheBarShows` |
| 7 | BACK / HOME while Meg listens or speaks | Drive, Trips | `backWithMegOpenClosesHerAndKeepsTheScreen`, `homeWithMegSpeakingClosesHerAndGoesHome` |
| 8 | Back from another app after 10 s and 70 s | Simulator, Drive | `backFromTenSecondsAndSeventySecondsInAnotherAppSameScreenLiveAndNeverConnecting` |
| 9 | The phone kills the app on Drive / Settings / Split, Meg half-open | process death | `processDeathOnDriveSettingsAndSplitBringsTheSameScreenBackWithNoSplashAndMegClosed` |
| 10 | Reads a notice raised during the splash, or while Meg answers | crash record at start; no radio app | `aNoticeRaisedDuringTheSplashShowsAfterIt`, `aNoticeRaisedWhileMegIsOpenIsStillReadableAfterSheCloses` |
| 11 | Night look Always -> Never -> Sunset while driving | Drive | `nightLookChangesWhileDrivingKeepTheScreenAndFollowThePalette` |
| 12 | Low memory | activity destroyed while stopped | `destroyedWhileStoppedAndRecreatedKeepsTheProcessCoreAndTheTrips` |
| 13 | Rotates the phone with the quick panel open | Drive | `theQuickPanelStaysOpenAcrossARotation` |
| 14 | BACK as Meg's caption runs out | Drive | `backPressedAsMegClosesByHerselfIsNotSwallowed` |
| 15 | "Open drive" to a sleeping unit | Standby | `megWakesTheUnitFromStandbyStraightIntoTheScreenAsked` |

## What broke, and the fix (CockpitApp.kt)
- A notice raised while Meg's layer was up ("No radio app found on this unit", as she said "I couldn't open the radio") ran its
  2.5 s out under her caption and was gone when she closed. It now waits for her to close, as it already waited for the splash.
- BACK in the frame in which Meg closed by herself did nothing: her layer's BACK handler was still registered for that frame and
  found nothing to close. It now falls through to the screen's BACK.
- The `DebugHooks.notice` seam held the notice only until it was posted (one frame), so a test reading it after a settle saw null.
  It is now the notice pill on screen.

## Test-runtime traps (not app bugs, but they make tests lie)
- androidx keeps one AndroidViewModelFactory per JVM, built with the first test's Application: later tests' ViewModels read that
  test's files and key the process core on it. ShellDailyTest resets it (`freshViewModelFactory`).
- Meg is a process singleton holding the first Application: reset per test (`freshMeg`).
- MainActivity handles rotation, night mode, font scale and locale itself (manifest configChanges): `ActivityController.recreate`
  is not what a rotation does; `ShellRig.rotate` changes the configuration instead.
