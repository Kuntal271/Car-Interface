# The two night rounds read as a whole (architect, 25 December 2026)

Read: `git diff aebfa3d..86a1e85`, Kotlin only, for what a review of one team's piece cannot see. Everything here comes from the code and
from JVM tests with fakes. Nothing was measured on a head unit. Paths are under `app/src/main/java/dev/kuntal/cockpit/`, lines as of
`86a1e85`.

Not read in full: `ui/home` for Cockpit Lite, the ears' and the cloud client's callers, the screen reader's consent and steps, the service
stages.

## Fixed, each with a test that failed first

| # | What was wrong | Where | Test |
|---|---|---|---|
| 1 | A trip kept the theme chosen by hand, not the look on screen after sunset or with "each day" on. | CockpitViewModel.kt:106 | ThemeSeamsTest |
| 2 | "Which theme is this" named the day's look after sunset, and the chat was told the theme chosen by hand whatever was on. | CockpitHost.kt:57, 92 | ThemeSeamsTest |
| 3 | "Switch to X" after sunset, with a look of its own set for the night, changed the day's look: she said it was switched and the screen stayed. It now changes the night's look. | CockpitHost.kt:60 | ThemeSeamsTest |
| 4 | "Make it my theme" on a shared picture did nothing to see with "each day" on. | PictureShareActivity.kt:33 | GuardPictureShareTest |
| 5 | A picture shared before Home had read the others hid those until the next start. | ui/theme/OwnPictures.kt:58 | PictureSeamsTest |
| 6 | A trip written at a checkpoint had no look, so one ended by the unit's power cut never got one. | data/VehicleRepository.kt:266, 298, 337 | TripCheckpointTest |
| 7 | The full-screen scene was a new object at every recomposition: Standby's blinking colon drew its three layers again each second. | ui/theme/Scene.kt:69 | PictureSeamsTest |
| 8 | Every drawing, and Meg's companion, was decoded whole before its size was known, and kept beside the small one. | ui/theme/SkinArtCache.kt:130, ui/voice/MegMark.kt:75 | PictureSeamsTest |
| 9 | The process's own followers of the car (how far it drove; whether it stands) kept the simulator running with no screen, and would keep Lite's GPS on after its hold ended. The test covers the simulator. | CockpitViewModel.kt:169, 181 | SimulatorRestsTest |

Number 3 is a choice: the other way is to leave the night's look and have her say that the change shows by day.
Numbers 1 and 6 use the sun for an automatic night look: the Night tile's flip and the headlights are known only to the screen.

## Red on `86a1e85` already: three tests older than another team's new rule
They fail the same way without the fixes above. Causes are read from the code, not proven by a change. Not touched here: each test's
owner should bring it to the new rule without asking less of it.

| Test | Likely cause |
|---|---|
| AlertFuzzTest.anImpossibleReadingIsNotAnnounced (line 41) | "Running hot" is now said only with the engine running (`data/CarAlerts.kt:73`); the test's reading has no rpm. |
| MegDailyTest.aSongSheHandsOverJoinsMediasRecentSearches (line 586) | A song asked for in silence now waits to be heard (`voice/android/SongWait.kt`); the test waits for a spoken reply. `askSong` in the same file is made for this. |
| DriveWeekRoundTwoTest.microphoneRefused... (line 174) | The microphone's permission is now asked before any recogniser is made (`voice/android/speech/BestEars.kt`); the test takes the last recogniser, and there is none. |

## Left, most important first

### 1. The driver's pictures all stay in memory
Value 3, size M. `ui/theme/OwnPictures.kt:46`, `ui/theme/OwnLook.kt:32`.
**What:** all four slots are decoded at the first look and held for the life of the process, and the scene made from the Theme picture (a
blurred copy and a poster) is held even when "My picture" is not the look on.
**Consequence:** up to 1600 px on the long side at 4 bytes a pixel is about 6 to 10 MB for each picture, by arithmetic, not measured.
**Proposal:** keep the files' names as the state, decode a slot when it is first shown, let it go when its screen does, and build the scene
only while the look is on or its picture was just changed.

### 2. A shared picture's last write is not forced to the disk
Value 2, size S. `ui/theme/OwnPictures.kt:65`.
**What:** the picture is written to a second file and renamed, but without the `fd.sync()` that `TextFiles.write` does.
**Consequence:** a power cut seconds after sharing can leave an empty file under the new name, and the old picture is gone.
**Proposal:** sync before the rename, best as a byte version of `TextFiles.write` so there is one safe writer. Not done here: no JVM test
can show the fault.

### 3. The share screen changes which look the drawings' cache belongs to
Value 2, size S. `PictureShareActivity.kt:25`, `ui/theme/Theme.kt:437`, `ui/theme/SkinArtCache.kt:76`.
**What:** the cache lets go of everything but the look last entered. The share screen draws in the default look, in the same process.
**Consequence:** the running look's drawings are thrown away. Back on Home they are read again as they are asked for, but the cache still
belongs to the default look until the next theme change.
**Proposal:** draw the share screen in the look that is on (`ThemeChoices.now` with `ThemeChoices.dark`).

### 4. Three answers to "has the music started"
Value 2, size M. `data/SongWatch.kt:11`, `voice/android/SongWait.kt:20`, `voice/android/PlayWait.kt:16`.
**What:** "play" and "play this song" each wait for sound with their own timer, turn check and sentence for silence.
**Consequence:** no wrong answer found today. A change to one (the time limit, a new player state) will miss the other.
**Proposal:** one wait that takes what counts as heard and what to say in silence. Do it when either changes next.

### 5. The day's look can be a day behind after midnight
Value 1, size S. `CockpitApp.kt:544`.
**What:** the screen works out the day only when the screen changes, on purpose. The Themes page, Meg and the trip ask the clock.
**Consequence:** with "each day" on and one screen open past midnight, they name the new day's look while the old one is drawn.
**Proposal:** hold the drawn day in one place and let all of them ask it.

### 6. Two rules for "the battery has been low for a while"
Value 1, size S. `data/BatteryState.kt:30`, `data/CarAlerts.kt:146`.
**What:** the screens' amber (three separate holds: Shell.kt:196, HomeScreen.kt:295, DiagnosticsScreen.kt:197) and the spoken alert time the same condition apart.
**Consequence:** a screen opened later turns amber later than the status bar beside it.
**Proposal:** one hold in the vehicle core, read by all.

## For the owner to decide
"Make it my theme" after sunset, with a look of its own set for the night: the picture shows only by day. That is what the setting says,
but the driver sees nothing change.

## Read and found sound
The alert queue (put back, retain, service told once), Meg's turn (follow-up microphone, card taps while she speaks, the retry after a lost
line, the 30 s rest), the music's level while she listens, the adapter's short silences, the volume keys, the other players' listeners, the
map's rough fixes and stop order.
