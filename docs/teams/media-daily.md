# Media: what a driver does with music every day, and the test that walks it

The owner's set-up: Samsung S24, the demo build (with `-PdemoListener` for their real YouTube Music, or without it, which cannot
read other apps' players), Meg by voice. Each journey below is walked end to end through the real chain as far as the JVM goes:
Meg's words as speech recognition hands them over → `LocalGrammar` → the cockpit's host (`data/MegMedia.kt`, what CockpitApp's
MegHost calls) → the real `SessionMediaSource` → the player's session (a real `MediaController` over a recording binder), with
the device state set up first. Unless named otherwise, tests are in `source/MediaDailyTest.kt`.

The rule under all of them: Meg says "done" only when the player got the control. Her reply is decided by the host's true / false:
a true is a control that reached a player, and a false sends nothing she could take credit for.

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 1 | "Pause", "next song", "previous song", "gaana band karo", "agla gaana" | YouTube Music playing | `pause, next song, previous, gaana band karo and agla gaana reach YouTube Music as spoken` |
| 2 | "Hey Meg, pause the music please" (wake word and filler) | YouTube Music playing | `hey Meg with filler words still pauses` |
| 3 | "Skip 30 seconds" with the cockpit behind YouTube Music | nobody watching the state (no tick) | `skip 30 seconds with the cockpit behind YouTube Music seeks from where the song really is`; the phrase itself: `MediaHardeningTest` "skip 30 seconds is a seek..." |
| 4 | "Play Arijit Singh on YouTube Music" | YouTube Music is the player | `play Arijit Singh on YouTube Music goes to its session and nothing comes to the front` |
| 5 | "Play some ... Arijit" (a pause mid-sentence) | YouTube Music is the player | `play some Arijit, said with a pause, still searches Arijit` |
| 6 | "Like this song", twice | YouTube Music's thumbs (a toggle that reads "Undo like" once liked) | `like this song uses YouTube Music's own thumbs up, and a song already liked is not un-liked` |
| 7 | "Shuffle on", "repeat this song" | YouTube Music | `shuffle on and repeat this song are sent and shown` |
| 8 | Glance at Media: title, artist, length, cover, "Playing from YouTube Music" | a real YouTube Music song | `a real YouTube Music song shows its title, artist, length, cover and the app's own name` |
| 9 | The next song starts: its cover arrives a moment later | text-only update, then one with art | `the cover arriving in a second update shows then, and the next song without one never shows the old one` |
| 10 | An ad plays; "skip 30 seconds" | ad metadata, play / pause only | `an ad is labelled, and skipping it is the player's choice, not a crash` |
| 11 | Live radio; "go back 10 seconds", "play from the beginning", "pause" | duration -1, position -1, no seek | `a live radio stream shows Live, cannot be sought, and never shows a minus-one position` |
| 12 | A music video (no album, no length) | YouTube Music video upload | `a music video without album or length plays and pauses like a song` |
| 13 | Signed out of YouTube Music | STATE_ERROR "Sign in to YouTube Music" | `signed out of YouTube Music, the screen says sign in, and play is not claimed as playing` |
| 14 | Spotify instead of YouTube Music: "next song", "play Arijit on YouTube Music", "like this" | Spotify's real action set | `Spotify instead of YouTube Music, controls go to Spotify...` |
| 15 | Two players: YouTube Music paused, Spotify playing; "pause" | both sessions listed | `YouTube Music paused and Spotify playing, the one playing is the one Meg pauses` |
| 16 | Demo data on (the default) with YouTube Music playing | demo on, real session | `demo data on never hides the real YouTube Music` |
| 17 | "Pause" / "next song" with nothing playing at all | no session, no sound | `no session and nothing playing, pause and next are not claimed` |
| 18 | "Pause" / "next" before notification access was given | access off, music playing | `access not given, music playing, pause and next go out as media keys...` |
| 19 | "Play" before access was given | access off, silence | `access not given, nothing playing, play goes out as a media key...` |
| 20 | Access revoked in Settings mid-drive, then "next song" | revoked, app resumed | `access revoked mid-drive, noticed at the next resume, then the keys take over` |
| 21 | The phone demo without the listener: the Media screen's controls | listener not in the build | `the phone demo without the listener asks for no access and works by keys` |
| 22 | Tapping play / pause seven times fast | YouTube Music not answering in between | `a storm of play-pause taps ends where the taps say, each sent once` |
| 23 | Dragging the seek bar past the end | YouTube Music | `a seek tap goes to the player clamped to the song` |
| 24 | "What's playing", "which app is this", "umm what's next", "agla gaana kaunsa hai", "how much of this song is left" | YouTube Music with its queue, 1:14 into Kesariya | `YouTube Music with its queue - what's playing, which app, what's next and how much is left` |
| 25 | "Kis app se chal raha hai", "what's next", "who sings this" | Spotify, which shares no queue | `Spotify without a queue is named, and what's next is not guessed` |
| 26 | Asking while the cockpit is behind YouTube Music (Meg's own thread, no screen ticking) | YouTube Music 30 s on from its last report | `Meg asking from her own thread, with the cockpit behind YouTube Music, gets the position as it is now` |
| 27 | "What's playing" before notification access | access off | `no access, she says why and names no song` |
| 28 | "Ye kaunsa gaana hai" with nothing playing | no session | `nothing playing at all, in Hinglish` |

The same questions without Android, in `data/MediaFactsTest.kt`, covering every state: Hinglish phrasings, paused, no queue, a live
stream, an ad, no player, no access, the build without the listener, the demo player, and hostile text. That file also holds the
one line her chat model gets.

Older journeys with their own tests (`source/SessionMediaSourceControlTest.kt`, `SessionMediaSourceAccessTest.kt`): access granted
with nothing playing clears the card; a player dying hands over to the live one; a silent new session does not replace a paused
song; long queues and the row a tap plays; buffering shows as playing.

## Real session shapes (fixtures: `source/YtmFixtures.kt`)

From a YouTube Music capture on Android 16 (github.com/Osasuwu/like-current-song/issues/93), a Spotify `dumpsys media_session`
(community.home-assistant.io, Spotify TV), media3's `MediaSessionLegacyStub` / `LegacyConversions` and the PlaybackState reference.
No personal data. Marked in the file: observed, documented, or inferred.

- YouTube Music [observed]: TITLE, ARTIST, ALBUM, ALBUM_ARTIST, DURATION in ms, ALBUM_ART bitmap, USER_RATING, a video-size extra;
  no MEDIA_ID; thumbs as custom actions `thumbs_up_action` ("Like" / "Undo like") and `thumbs_down_action`; rating type thumbs.
  Its session is Google's own player library, not media3.
- Music video [observed]: no album, no duration.
- Live stream [documented, media3]: DURATION -1, position -1, speed 0 while PLAYING, no ACTION_SEEK_TO.
- Ad [inferred]: "Advertisement", short, play / pause only, the compat `android.media.metadata.ADVERTISEMENT` flag (or none).
- Signed out [documented, Android Automotive]: STATE_ERROR with a sign-in message (the code is compat-only).
- Spotify [observed]: actions 2368383 (no rating, no search, no queue item), active item -1, `spotify:track:` media ids.

Inferred values (YouTube Music's exact action set, its ad behaviour, queue size) should be confirmed with
`adb shell dumpsys media_session` on the S24.

## Bugs this round found

In my area, each now with its test above:
- **The phone demo without the listener asked for access it could never get.** It declared no listener, but the Media screen
  showed "Allow access" (a dead end), and every control did nothing. It now says the build cannot see other players and offers
  a Controls tab: previous, play / pause and next as media keys. Meg's play, pause and skip work the same way.
- **With no access, every control did nothing.** Before access is given (or after it is revoked mid-drive), play / pause / next /
  previous now go out as the system's media keys, which reach the app that played last, the way a steering-wheel button does.
  Meg claims a pause or a skip only while some app is playing sound (`AudioManager.isMusicActive`).
- **"Play X" always threw the driver into YouTube Music.** When YouTube Music is the player and takes searches, the search now
  goes to its session and nothing comes to the front (the map stays).
- **Ads were shown as songs.** The compat ad flag is now read: the badge says "Ad".
- **Meg's media host could not be tested.** The host's media logic moved to `data/MegMedia.kt`, so the chain from her words to
  the player is a JVM test.

Outside my area, fixed with a line or two (listed under "Touched outside my area" in docs/teams/media.md):
- **"Skip 30 seconds" was not understood on the phone.** Only "skip ahead 30 seconds" / "forward 30 seconds" were. It went to the
  chat model, which can answer without seeking (the "set the destination" pattern). `LocalGrammar` now takes "skip N seconds /
  minutes"; "skip" alone is still the next song.


## Audio coordination (Meg, Cockpit's turn prompts and the music)

One arbiter (`data/AudioArbiter.kt`, Android side `source/CockpitAudio.kt`) holds the music's focus for both of Cockpit's voices.
The tests run the real prompt chain (NavState -> NavPrompts -> NavVoice) and Meg's sentences through it, in
`source/AudioDailyTest.kt`; the arbiter's own cases are in `data/AudioArbiterTest.kt`; the platform focus is in
`source/CockpitAudioTest.kt` (Robolectric).

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 29 | "Hey Meg, joke sunao" with a turn due in 300 m | music playing, guiding | `music playing, Hey Meg joke sunao with a turn due in 300 m - one duck...` |
| 30 | Meg talks as the car reaches a turn ("now") | guiding, Meg mid-sentence | `a turn now while Meg talks cuts in, and she says that sentence again after it` |
| 31 | Meg talks past a turn that was waiting to be announced | the car moved on to the next step | `a prompt for a turn she talked past is never said late` |
| 32 | A phone call while Meg talks | call takes the audio | `a phone call while Meg talks stops her, and nothing more is said over it` |
| 33 | Google Maps speaks while Meg talks | Maps' voice ducks others | `Google Maps speaking while Meg talks makes her quieter, and back after` |
| 34 | Muting the guidance while it talks | Meg waiting | `muting the turn voice mid-prompt stops it and Meg goes on` |

Device-only: how YouTube Music really ducks on the S24 and the head unit, the timing on real speakers, and whether the head
unit's audio routes USAGE_ASSISTANT and USAGE_ASSISTANCE_NAVIGATION_GUIDANCE the way the phone does.


## Music that remembers, and louder with the road (backlog 12 and 8)

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 35 | Finds last night's searches after the car was switched off | new process, store on disk | `data/RecentSearchesTest` "five searches survive a new process, newest first" |
| 36 | Takes one search off the list with its cross | after a restart too | `data/RecentSearchesTest` "the cross removes one, and it stays removed after a restart" |
| 37 | Drags the song bar on Maps & music | YouTube Music playing | `ui/screens/SeekBarTest` "a drag of twenty moves sends one seek..." |
| 38 | Touches the bar on a live radio stream | stream, no length | `ui/screens/SeekBarTest` "a live stream takes no seek..." |
| 39 | "Louder with speed" on Low, drives at 95, stops at a light | adapter connected | `MusicVolumeTest` "on Low at 95 the music is two steps of 15 louder, and back exactly at the light" |
| 40 | Turns the music down at speed | Low, at 95 | `data/LouderWithSpeedTest` "a change by the driver at speed is the new base, with no jump..." |
| 41 | "Hey Meg, volume 8" at the light, then drives | Low | `data/LouderWithSpeedTest` "Meg's volume 8 at a standstill is the base the next boost starts from" |
| 42 | A call, or Meg talking, at speed | Low | `data/LouderWithSpeedTest` "mute, a call or Meg speaking, the simulator and no speed reading change nothing" |
| 43 | Starts the car with the volume left at the top | Start-up volume 12 | `MusicVolumeTest` "start-up volume lowers once per cold start and never raises" |

Device-only: how the steps sound on the unit's amplifier and on the S24, and the GPS speed's lag at a light (Lite, and the phone
without an adapter).


## Thumbs on screen (state of the art: "like", chosen as the weakest music row against YouTube Music in Android Auto)

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 44 | Taps the thumbs up on Media or Maps & music, then again | YouTube Music playing, its toggle "Like" / "Undo like" | `source/MediaDailyTest` "the thumbs show what YouTube Music says, and the thumbs up tapped again takes the like off" |
| 45 | Looks at a song liked earlier | the metadata's thumbs rating says liked | `source/MediaDailyTest` "a liked rating in the metadata lights the thumb too" |
| 46 | Spotify plays | no thumbs offered | `source/MediaDailyTest` "Spotify without thumbs shows none" |

The rule behind them, pure: `data/MediaHardeningTest` "YouTube Music's like toggle". Device-only: whether YouTube Music on the S24
updates its toggle's label at once after a tap (the thumb lights when it does, not before).


## Press play once, hear music (backlog 23), and "what's playing" in the real app

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 47 | "What's playing", "ye kaunsa gaana hai" (paused), "which app is this", "who sings this" | the real app, YouTube Music / Spotify sessions | `daily/DailyWhatsPlayingTest` |
| 48 | "What's playing" before notification access | access off, a song plays | `daily/DailyWhatsPlayingTest` "withoutAccessSheSaysWhyAndNamesNoSong" |
| 49 | "Play music", YouTube Music paused | session there | `daily/DailyPressPlayTest` "playingIsSaidOnceTheMusicIsHeard" |
| 50 | "Gaana chalao", no session, nothing wakes in 5 s | access off, YouTube Music installed | `daily/DailyPressPlayTest` "silenceForFiveSecondsOpensYouTubeMusicAndSheSaysSo" |
| 51 | "Play", nothing wakes, no YouTube Music | access off | `daily/DailyPressPlayTest` "withoutYouTubeMusicSheSaysNothingStarted" |
| 52 | "Pause" while only Meg's own voice is sounding | no session | `source/MediaDailyTest` "Meg's own voice is not music..." |

The rule, pure: `data/PlayWatchTest`. Device-only: how fast YouTube Music on the S24 starts after a media key (the 5 s limit is
generous for a warm app; a cold start of YouTube Music may need longer).
