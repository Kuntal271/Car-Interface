# Team media: report

Area: the Media screen and its route, the real player (`source/SessionMediaSource.kt`), YouTube Music's library
(`source/MediaLibraryBrowser.kt`), the media model (`data/MediaSource.kt`, `MusicLibrary.kt`), Sound, Engine sound and the demo Radio.

How the team ran: a PM / QA breaker walked every journey and read the code for breaks (28 findings, ranked), an architect reviewed
each diff against the rules, and the lead engineered and wrote the tests. Gradle is one build per container, so the reviewers ran
read-only and only the engineer built. Every break below has a test that fails without its fix.

## What broke, and the test that holds it

| Break | Test |
|---|---|
| Two quick taps on play / pause sent pause twice (the toggle read the player's old state before it answered) | `SessionMediaSourceControlTest` "a quick double tap..." |
| The play button flipped back on a late position report, and stayed wrong if the player ignored the tap | "the shown play state follows the tap..." |
| Buffering showed Play, so a tap sent play again and the driver could not pause | "buffering shows as playing..." |
| An error ("No connection") looked like a plain pause | "an error state shows the player's message" |
| Shuffle was never read back: the chip always showed off and every tap sent "on", so it could not be turned off | "shuffle turns off again..." |
| Repeat cycled in secret (chip never changed) and carried over to the next player | "repeat is shown, and a new player starts from off..." |
| A player dying while another lived blanked the screen (`onSessionDestroyed` picked nothing) | "a player that dies while another is alive..." |
| A new silent session (voice note, a podcast app opening) replaced the paused song with the waiting card | "a new silent session does not replace..." |
| Granting access with nothing playing left the "Allow access" card up (`needsAccess` was a plain field; null over null emits nothing) | "access given with nothing playing..." |
| No covers at all | "the cover comes with its track and goes with it", "the same track sent again keeps its cover object..." |
| Tapping the only row (current track outside the player's queue) started the queue's first song | "the current track outside the player's queue..." |
| Long queues (YouTube Music radio: hundreds, history first) showed the first 50 and never the current track | "a long queue shows a window around the current track..." |
| A 10 000 character title, newlines, a right-to-left override reached the 64 sp title as is | `MediaHardeningTest` "a title from another app is one clean bounded line" |
| Cleaning removed ZWJ / ZWNJ: Devanagari half forms and emoji families broke; the length cut could split an emoji | "joiners survive cleaning...", "the length cut never leaves half an emoji" |
| A live stream reporting a wall-clock position showed "29000000:00" | "a stream without a length cannot show a wall-clock position" |
| Radio: presets and frequency lost after one trip to Home; "Save preset" silently did nothing when saved or full | "radio save says why it cannot..." (and the saver round trip) |

Pure rules have their own tests in `MediaHardeningTest`: `PlayIntent` (the hold, a clock that went backwards), `Artwork.fit` (absurd
and huge sizes), `SessionMapping.windowStart`, `MediaState.source`.

## What changed, and why

- **Now playing never disagrees with the player.** Play / pause show the ask at once (`PlayIntent`), end it on the player's
  answer, and drop it after 2.5 s whatever happens, so a player that ignores a tap is shown as it really is. Shuffle and repeat
  are shown as last sent to *this* player and reset when the player changes. Buffering and skipping count as playing; an error
  shows the player's words in amber on the album line.
- **The right player.** Playing wins; else the one on screen stays while still listed; else one with a title. A dying player
  hands over to a live one.
- **Covers.** The player's bitmap (album art, art, or display icon) is scaled to at most 384 px, copied out of HARDWARE bitmaps
  (Android 12+ sends those across processes), turned into plain pixels (`data.Artwork`, so `data/` stays pure Kotlin), and
  carried inside the `MediaState` of its own track: a new track without a cover shows the placeholder, never the last picture.
  The same track sent again reuses the cover object (no re-scale, no image rebuild).
- **The source by name.** A real player gets "Playing from YouTube Music" and a Radio chip instead of Bluetooth / USB /
  Streaming tabs that did nothing for it (`setKind` cannot change a real player). The demo keeps its tabs. Home's pill gets the
  app name through `NowPlaying.source` too.
- **Waiting and access cards.** The access card updates live (`MediaSource.accessNeeded` is a flow), its copy is now true (it
  said "reads no notifications", but the listener reads Google Maps' navigation card), it names the Android 13 "Allow restricted
  settings" step a sideloaded demo needs, and its button opens the page for this one listener (falling back to the list). With
  nothing playing, the main button opens YouTube Music when installed (the generic music intent opens Samsung Music on the S24),
  and the YouTube Music library stands beside the card: the moment nothing plays is the moment the driver needs it.
- **Queue.** A 50-row window around the current track, scrolled to it on a track change. Rows of a player's queue whose length is
  unknown show no time instead of "0:00"; a stream shows "Live" as its length. The counter hides for a single row.
- **Seek bar.** A drag sent dozens of seeks a second over IPC and the knob snapped back between them. Now one seek per 150 ms of
  stillness, sized with the track at send time, and the bar draws the dragged place until the player answers.
- **Search YouTube Music.** A Search tab (on the player and on the nothing-playing card while YouTube Music is installed): a
  box, a "Play in YouTube Music" button, the last five searches to tap again, and the hands-free hint for driving. A search goes
  to the YouTube Music session when it is the player and offers play-from-search (nothing comes to the front); else through the
  library connection when YouTube Music accepted it; else to YouTube Music's own play-from-search screen
  (`MEDIA_PLAY_FROM_SEARCH`), which needs no allowlist and works when it is not running. The library connection is now dropped
  after a tap or a search instead of staying bound.
- **Library.** Hidden while the demo plays (a row would start real music behind invented tracks). After a tap the panel goes
  back to Up next so the driver sees the choice arrive.
- **Video chip** only while YouTube Music is the player (it brings YouTube Music to the front; under Spotify it was about another
  app). "Get YouTube Music" no longer nags while another app plays.
- **Title** ellipsises on its second line instead of being cut mid-word.
- **Engine sound.** The level slider stopped after the first step of a drag: each step saved the setting, which built a new
  callback, which restarted the slider's touch handling. The callback is now one object per slider (`rememberUpdatedState`),
  and writes once per level step. The compact slider's touch strip grew from 28 to 44 px.
- **Demo radio.** State survives leaving the screen (`rememberSaveable` with a saver that rejects damaged values), "Save preset"
  says "Saved as P3" / "Presets full" instead of doing nothing, an empty tile saves the station there ("Tap to save"), and the
  invented "Bajao!" tagline is gone.

## Round 2 (QA break of the search, waiting card and cover work)

Fixed:
- A new test expected the wrong default label (`MediaState.kind` defaults to Bluetooth); corrected.
- Recent searches vanished: they lived inside the search box, which leaves the screen after every search. They now live in
  `MediaRoute` (`SearchHistory`, saved with the instance state), above every card that shows the box.
- After a library tap or search the connection was dropped at once; when YouTube Music was not running, that connection was all
  that kept its service alive while the search resolved. It now stays 15 s, then goes.
- With three tabs (Up next, Library, Search) the "1-8 of 50" counter ran into the third tab; it hides then.
- The narrower waiting card's five-line text could reach its button: the buttons moved down to y 636 / 704.
- A hardware cover whose copy fails returned null and would have crashed on the next line; now no cover.
- YouTube Music is recognised by its package, not its label (labels change by language and version).
- A track change mid-drag left the dragged knob and a pending seek from the old track; both are cleared.
- The keyboard stayed over the waiting card after a search; it now hides.

## Round 3

- A search through the library connection that YouTube Music refuses, or that times out, now goes on to YouTube Music's own
  search screen instead of ending in nothing (`MusicLibrary.playSearch(query, onRefused)`, called back on the main thread).

## Everyday QA round (docs/teams/media-daily.md)

23 driver journeys, each walked end to end in `source/MediaDailyTest.kt` against fixtures shaped like real YouTube Music and
Spotify sessions (`source/YtmFixtures.kt`). What it found and fixed:
- **No dead ends without session access:** play, pause, next and previous go out as media keys when there is no session to talk
  to (access not given, revoked mid-drive, or the phone demo without the listener). That build no longer shows an access card it
  can never satisfy; it shows a Controls tab instead.
- **Meg is honest:** her host logic is `data/MegMedia.kt`. It returns true only when a player got the control (a session, or a key
  while sound plays; play always tries the key, since Android resumes the app that played last).
- **"Play X" stays in Cockpit:** it goes to YouTube Music's session when that is the player.
- **Ads are labelled "Ad".**
- **"Skip 30 seconds" is understood locally** (one regex in Meg's grammar).

## Meg full screen control round: a richer "what's playing"

She now knows, and says offline in English and Hinglish:
- what plays, and on which app (the session's package, named by its launcher label);
- how much of the song is left (a live stream has no end);
- what's next in the player's queue (a player that shares none is not given a made-up next song);
- who sings it.

- Phrases: `voice/core/MediaTalk.kt` (`MediaPhrases`), as speech recognition delivers them: "which app is this", "how much of this
  song is left", "what's next", "who sings this", "ye kaunsa gaana hai", "kis app se chal raha hai", "agla gaana kaunsa hai",
  "gaana kitna baaki hai", "singer kaun hai", and Devanagari. Phrases that could equally be about the trip or the fuel ("how much
  is left", "kitna baaki hai") are left out on purpose.
- Facts: `PlayingFacts` (voice/core, pure), built by `data/MediaFacts.kt` from the real source. Without a track it carries why:
  no player, no notification access, a build without the listener, or the demo player (which she calls the demo, never the
  driver's music).
- Her chat model gets the whole picture in one line: "Kesariya by Pritam, Arijit Singh on YouTube Music, 1:14 of 4:28, paused;
  next: Raabta by Arijit Singh". Without a track it gets why, so it never guesses a song.
- Meg asks from her own thread: `SessionMediaSource.current()` there computes from the last thing the player said, without
  writing the state the screens read. The cache is `@Volatile`.

Tests: `data/MediaFactsTest.kt` (10, pure), and journeys 24-28 in `source/MediaDailyTest.kt` (Robolectric, recorded fixtures: a
YouTube Music queue, Spotify without one).

Gate in this container: the unit-test compile, `:app:detektDebug`, `:vehicle:detektMain`, `:vehicle:test`, `assembleDebug` and
`assembleDemo` passed. Gradle's unit-test task and lint cannot run here (Maven 429 on the Robolectric runtime jar). Every test that
needs no Robolectric was run on the JVM with JUnit's own runner on the compiled classes: 812 passed. The 9 that did not run were
`PaletteContrastTest`, which needs Compose on that hand-made classpath; it is not touched here. The Robolectric tests, including
the new journeys, are the lead's to run.

Touched outside my area, by adding only:
- `MegCommand.MediaQuery`, a Planner branch, `PlanContext.playing`;
- `ActForms.of` (MediaQuery is never sent by the model);
- `LocalGrammar.talk` (`?: MediaPhrases.parse(s)` at the end);
- `MegCarHost.playingFacts()` (default null), `MegKnows` (passes it);
- `MegCar.playing` / `playingFacts` (root).

## Audio coordination round: Meg, the turn prompts and the music share the speakers

Before, MegSpeaker and NavVoice's TtsNavSpeaker each asked for transient focus on their own and gave it back on their own, and
neither listened. So Meg and a prompt talked over each other, the music came back up while the other was still talking, and a
call or Google Maps' voice did nothing to her.

- **One arbiter** (`data/AudioArbiter.kt`, pure, single-threaded, with ports for the focus and a delayed call):
  - Focus is held once while either voice speaks, and given back 600 ms after both are quiet. That covers the gap between two
    streamed sentences, so the music ducks once and comes back once.
  - One part plays at a time. A prompt waits for the end of Meg's sentence and plays before her next one.
  - A newer prompt replaces a waiting one, and cuts one that is playing (the car moved on).
  - A prompt whose step went by while it waited is dropped, never said late. Its freshness is `NavPrompts.step` unchanged, and
    no newer line.
- **Urgent prompts cut in.** The "now" band (`NavPrompts.lastWasNow`, about 4 s or 40 m before the turn) interrupts Meg; she
  then says that sentence again from its start. This is a safety call: a missed instruction at the junction can put the car
  wrong, while a repeated sentence costs about a second. Repeating it rather than skipping it keeps her answer whole: a joke
  keeps its punchline.
- **Other apps** (`source/CockpitAudio.kt`, one listener for both voices, `setWillPauseWhenDucked(true)` so speech is never
  ducked behind our back):
  - Duck (Google Maps' voice): her cloud voice drops to 35% at once, and the phone's voice from the next sentence. The prompts
    do the same.
  - Pause (another assistant, a short system sound): the part playing stops and is said again on Gain.
  - Lost (a call, music the driver started): everything stops and her turn closes (`MegTurnLife`, only when a turn is open).
    Her remaining sentences finish unsaid and are never played over the call.
- **Audio usages:** USAGE_ASSISTANT for Meg and USAGE_ASSISTANCE_NAVIGATION_GUIDANCE for the prompts. Both share one focus
  client, so joining a held focus does not duck the music twice.
- **Kept working:** barge-in and "stop" (`MegSpeaker.stop` drops her from the arbiter at once), the prefetch of streamed
  sentences (untouched), the phone-voice fallback (a failed cloud part is handed back and the phone's voice asks anew), the
  call check in the prompts, and engine sound (its own AudioTrack, not a voice: untouched).
- **Process-wide state:** `CockpitAudio` holds no thread and no focus while quiet. It is rebuilt for a new application. Meg's
  hooks on it are cleared when her speaker and turn shut down.

Changed in other teams' files (small additions, each marked "team media"; meg and maps told through the lead):
- `voice/android/MegSpeaker.kt` (meg): focus via the arbiter. Each sentence is a part (play / cut / gone). TTS `onDone` now hops
  to the main thread. Duck volume. `stop` / `shutdown` drop her from the arbiter.
- `voice/android/CloudSpeech.kt` (meg): a `volume` property applied to the track.
- `voice/android/MegTurnLife.kt` (meg): two lines, `onLost` closes an open turn and is cleared at shutdown.
- `source/NavVoice.kt` (maps): `NavSpeaker.say(text, urgent, fresh)` with a default. `NavVoice.on` passes urgency and freshness.
  `TtsNavSpeaker` routes through the arbiter (focus calls removed, duck volume).
- `data/NavPrompts.kt` (maps): read-only `lastWasNow` and `step`.

Tests:
- `data/AudioArbiterTest.kt` (12 cases, including a 2,000-step storm) and `source/AudioDailyTest.kt` (6 daily tasks, the real
  prompt chain). Both are pure: run here on the JVM, all passing.
- `source/CockpitAudioTest.kt` (Robolectric, for the lead to run).

Gate in this container: the unit-test compile, detekt (app, vehicle), `:vehicle:test`, `assembleDebug` and `assembleDemo` passed.
Gradle's unit-test task and lint cannot run here (Maven Central 429 on the Robolectric runtime jar), so there is no suite time
from me; the lead runs it. Every pure test was run with JUnit's own runner: 1,056 ran, 1,047 passed. The 9 failures are
`PaletteContrastTest`, which needs Compose on that hand-made classpath and is not touched here.

## Backlog item 12: music that remembers, and a cover beside the map

- **Recent searches survive a restart.** `data/RecentSearches.kt` writes the last five searches to the app's private preferences
  (`source/PrefsRecentStore`) on every change and reads them back cleaned: blank, repeated, control-character and overlong lines
  go. A store that throws keeps them in memory. Each row has a cross (64 px) that removes it for good.
- **Maps & music shows the cover.** The cover moved to `ui/screens/MediaParts.kt` (`Cover`), so Media and the split screen draw it
  by the same rules: the cover sent with this track, else the placeholder, never the last song's. It is read through a derived
  state, so a position tick does not redraw it. A 120 px cover sits beside a 192 px title (3 lines of 32 sp end above the artist;
  the buttons start at y 392).
- **The split screen's song bar seeks.** `SeekBar` (also used by Media now) sends one seek once the finger rests 150 ms. The knob
  shows the finger meanwhile, a live stream takes none, and a track change drops a pending seek. A live stream reads "Live" there
  too, not "0:00".
- Tests: `data/RecentSearchesTest` (6) and `ui/screens/SeekBarTest` (3), both run here and passing.
- Unverified here: how the split screen looks with a real cover and a three-line title (no screenshot, since Robolectric cannot run
  in this container), and a finger drag on the device.

## Backlog item 8: the music gets louder with the road

- **Rules:** `data/LouderWithSpeed.kt`, pure, with the clock given in.
  - Low adds up to 2 steps of a 15-step scale (from 50 and 90 km/h) and High up to 4 (50, 70, 90, 110 km/h), scaled to the unit's
    range, with at least one level on a coarse scale. A band is left only 8 km/h below its edge, so a speed on the edge does not
    pump the music.
  - One level at a time, at most one every 1.5 s.
  - Any other change (the knob, Meg's "volume 12", another app) is the new base at once, with no jump: the boost reached at that
    speed is absorbed and only a faster speed adds again. At a standstill the volume is exactly the base.
  - Mute stays mute. A call, Meg or a turn prompt speaking (the audio arbiter's `playing`), no speed, or the simulator freeze it.
  - Switched off while raised, the music goes back to the base once.
  - Start-up volume (`startLevel`): once per cold start, scaled from the 30-step choice, and it only lowers.
- **Wiring:** `MusicVolumeByDriving` (`MusicVolume.kt`, one call in CockpitApp, off in snapshot mode).
  - It ticks once a second with the car's speed from `SpeedFeed`: the adapter, else the GPS, never the simulator.
  - It holds the GPS while the setting is on (without an adapter that is the only speed).
  - Start-up volume runs at the first composition, before Meg can speak (`StartVolumeOnce`).
- **The switch is real:** the Sound screen's switch is this same setting. "Speed-sensitive volume", which only stored a mock value,
  is now "Louder with speed" and turns it on at Low (or keeps High). It is also on the real unit's Sound page, which has no demo
  DSP, and it has no demo mark. Settings > Driving lists "Louder with speed" and "Start-up volume" (`Built.DRIVING`); the reminder
  rows (item 7) stay hidden. The settings team's `nothingUnbuiltIsListed` now says exactly that.
- **Lite:** the same loop. The speed is the GPS's, and the switch is on the Driving page (Lite has no Sound screen).
- **Tests:** `data/LouderWithSpeedTest` (11, including a 5,000-step storm), run here and passing. `MusicVolumeTest` (Robolectric,
  the real loop against AudioManager) is the lead's to run.

Gate in this container for items 12 and 8:
- Passed: the unit-test compile, detekt (app, vehicle), `:vehicle:test`, `assembleDebug`, `assembleDemo`, `assembleLite`.
- Pure tests with JUnit directly: 1,110 ran, 1,101 passed. The 9 failures are `PaletteContrastTest`, which needs Compose UI on
  that classpath.
- Gradle's unit-test task, Robolectric and lint are blocked (Maven 429): no suite time from me.

## Drive findings, "what's playing" end to end, like, and backlog 23

- **Drive findings (team qa-drive):**
  - The split card is named by the player that plays.
  - A live stream shows no "0:00", on Split and Media alike.
  - A build without the listener shows "Music controls" with keys, never "Nothing playing".
  - "Open YouTube Music" uses the lead's fix.
  - The Home tile is team home's.
- **"What's playing" in the real app:** `daily/DailyWhatsPlayingTest` goes through MainActivity, Meg's text input, the host's
  `playingFacts` (fixed by the lead) and recorded sessions.
- **Like** (the weakest music row against YouTube Music in Android Auto, agreed with the lead):
  - Thumbs on Media and in the split card's head, shown only when the player takes ratings.
  - Up is lit from the session (the metadata's thumbs rating, or YouTube Music's own "Undo like" toggle). A second tap sends that
    toggle back (`unlike`).
  - Down is the player's dislike (YouTube Music skips).
- **Backlog 23, press play once, hear music:**
  - After Meg's "play", her "Playing." waits until music is heard: media audio only, polled every 250 ms (`PlayWait`, pure rule
    `PlayWatch`), at most 5 s.
  - With silence, YouTube Music opens if installed ("Nothing started, so I opened YouTube Music."), else "Nothing started playing.".
  - YouTube Music opens only after silence, so two players never start together.
  - Meg's files: `MegEffects.startingMusic` (flag) and two lines in `MegController.done()`, reusing MapWait's hold.
- **Fixed in passing:** `soundPlaying()` counted Meg's own voice and the turn prompts (`isMusicActive`), so a "pause" with no
  session could be claimed while she spoke. It now counts players' media audio only.

Gate here:
- Passed: compile, detekt, `:vehicle:test`, and the Debug, Demo and Lite assembles.
- Pure tests with JUnit directly: 1,198 ran, 1,189 passed. The 9 failures are `PaletteContrastTest`, which needs Compose UI on that
  classpath.
- Not run: the Robolectric tests (DailyWhatsPlayingTest, DailyPressPlayTest, the MediaDailyTest additions) and lint, which are for
  the lead's gate (Maven 429 here).

## qa-monkey 14: louder with speed climbed over restarts

The rule was made per composition, and a new one took the raised level for the driver's own. Three restarts on the motorway left
the music at the top of the scale (12, 20, 28, 30).

- The rule is now one per process (`LouderOnce`).
- It keeps the driver's base and the level it last set in the app's preferences (`LouderWithSpeed.Memory`). A new process whose
  unit level is still the one it set resumes from the kept base. Any other level means the driver changed it meanwhile, and that is
  the base.
- Switched off in a new process while still raised, the music goes back to the kept base.
- A call holds everything: the boost neither moves during it nor takes the call's level for the driver's.
- Tests:
  - `data/LouderWithSpeedTest`: three restarts; a change made while Cockpit was gone; a call during the boost. Pure, run here,
    passing.
  - `monkey/LouderRestartTest`: QA's two motorway tests, taken with their helpers.

## Still weak

- Press play: the 5 s limit is a guess for a warm YouTube Music; a cold start on the S24 may need longer (then she would open it
  while it was already starting: never two players, but a needless screen).

- Louder with speed, device-only: how one step sounds on the unit's amplifier, and the GPS speed's lag at a light (without an
  adapter the music comes back a second or two after the car stops). The phone's own volume keys change the base at the next
  tick (once a second), not on the instant.

- Audio, device-only: how YouTube Music really ducks under our focus, the timing on real speakers, and the head unit's routing
  of the two usages. A sentence repeated after an urgent prompt starts from its beginning: on the phone's voice that is exact;
  on the cloud voice it is fetched again (prefetch does not cover a replay).
- The phone's voice can only change volume at a sentence's start, so a duck that arrives mid-sentence takes effect from her
  next sentence (the cloud voice changes at once).

- Shuffle and repeat cannot be read from a player through the platform API; a player that was already shuffling shows off until
  the chip is used. Reading the compat extra binder would fix it and needs the androidx media library.
- If a paused player is on screen and another, already listed session starts playing without the list order changing, the
  screen may keep the paused one until the next list change. Listening to every listed controller would close it.
- Library rows give no "starting..." state, and a failed play after the library settled is silent.
- A library row tap that YouTube Music refuses after the library loaded is still silent (a search has its fallback, a row has none).
- Covers are scaled on the main thread inside the metadata callback (one cover per track change; a frame may drop on a slow unit).
- A queue tap at the exact moment the track advances can land one row off (the window moves with the track).
- A cover swapped for another of the same size on the same track keeps the first picture (the reuse check is text and size).
- Queue row numbers count within the 50-row window, not the player's whole queue.
- The compact engine slider (44 px) is still under the 56 px floor; the card has no more room without a redesign of the Sound
  screen's bottom row.
- Covers sent only as a URI (`METADATA_KEY_ART_URI`) are not loaded (it would need a content resolver read off the main thread).
- Meg now refuses a media command when no player is there; a player whose session has no title can no longer be told to play.
  That is the honest answer (nothing would have happened), but she could open YouTube Music instead.

## Touched outside my area

- `voice/core/LocalGrammar.kt`: "skip N seconds / minutes" is a seek (`RX_SEEK_SKIP`), with its test.
- `voice/android/MegController.kt`: `MegHost.playSearch(query, pkg)` (default false); `MegEffects.kt` tries it before opening
  YouTube Music's search screen. CockpitApp's host delegates media, control and playSearch to `data/MegMedia`.


- `CockpitApp.kt`: Meg's `media()` / `control()` return false when no player is there (she said "done" to a command that went
  nowhere); the Allow access button opens `MediaListener.accessPage()` then the list page.
- `CockpitApp.kt`: `MusicApp.onSearch` starts YouTube Music's play-from-search screen.
- `source/SessionMediaSource.kt` `MediaListener`: a companion with the access page intents only; NavWatch forwarding untouched.

## Requests to other teams

- **Settings / data (P0, done by the lead in 0a0191f, merged):** Demo data is on by default (`Settings.demoData = true`). On the S24, with YouTube Music playing, Media
  and Home show the demo queue and play / pause drive the demo while the real music plays on. Prefer the real session whenever
  one is present, or default Demo data to off on the demo build.
- **Home:** the media tile still draws the placeholder cover; `MediaState.art` is there to draw (see `Cover` in MediaScreen.kt).
- **Architecture owner:** `RadioScreen.kt` imports DebugHooks without using it; removing the import needs the ARCH-02 KNOWN entry
  removed from `ArchitectureRulesTest` (not ours to edit).
- **Maps (split screen):** `SplitScreen.kt` reads `media?.needsAccess`, a snapshot of the moment; with nothing playing it keeps
  the "allow access" prompt after the grant. Collect `media.accessNeeded` (a StateFlow now) as MediaRoute does.
- **Components:** `SegSlider` keys its touch handling on the callback object, so any caller that builds a new lambda per
  recomposition loses drags (we fixed ours). Keying on `Unit` with `rememberUpdatedState` inside would fix every caller.

## Build gate status (this container)

Maven Central answers 429 for `org.robolectric:nativeruntime-dist-compat:1.0.16.jar` here (curl sees the same), and changing the
project's or the machine's repositories is not allowed, so every task that resolves the unit-test classpath is blocked. Pushed at
the lead's request; the lead runs the full gate where the artifact is cached.

| Step | Result |
|---|---|
| `:app:detektDebug` | passed |
| `:vehicle:detektMain`, `:vehicle:test` | passed |
| `:app:assembleDebug`, `:app:assembleDemo` | passed |
| `:app:compileDebugUnitTestKotlin` (all tests, new ones included, compile) | passed |
| `:app:testDebugUnitTest` | blocked (429 on the Robolectric runtime jar): the new tests have not run yet |
| `:app:lintDebug`, `:app:lintRelease` | blocked (lint models the unit-test classpath, same jar) |

Everyday QA round (d73b00c): unit tests not run here, for the same reason. `compileDebugUnitTestKotlin`, `:app:detektDebug`,
`:vehicle:detektMain`, `:vehicle:test`, `assembleDebug` and `assembleDemo` passed. New tests: `source/MediaDailyTest` (23 journeys,
recorded fixtures only, no network), `source/YtmFixtures`, and the grammar case in `data/MediaHardeningTest`.

The new tests are `data/MediaHardeningTest`, `source/SessionMediaSourceControlTest` and `film/MediaShots` (opt-in screenshots of
every media state, day and night, with `-PphoneShot=<dir>`). The designer's screenshot pass waits on the same jar.
