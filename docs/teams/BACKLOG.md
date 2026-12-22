# Backlog

Written by the product manager, read by everyone. Ranked by what the owner gets per hour of work: a 2015 EcoSport in Indian traffic,
English, Hindi and Hinglish, an Android 11 head unit later, a Samsung S24 (demo build and Cockpit Lite) today. "Checked" says where
in the code (at `9dcce62`) the gap was seen: by reading, not by running (Maven Central refused this container, so nothing was built).
Sizes are minutes for one builder, tests included.

Every item also keeps to these:
- Nothing it adds covers the screen or Meg. What it has to say goes through her voice, the notice band or a card in place.
- Phrases work in English and Hinglish, offline. A new phrase gets a `LocalGrammar` test and a line in `ActForms`.
- With no reading, no permission or no network the screen says so in words. It never shows an invented figure.

## Where it stands (22:45 UTC)

Read on the builders' own branches against the criteria below; the merged tree was not pushed yet. Reading is not running: the lead's full
gate decides whether the tests pass.

| Item | State | Still missing |
|---|---|---|
| 1 Home and Work | Built (maps `a336d41`) | Nothing in the criteria. The place under "Home" is 14 sp; the smallest size elsewhere is 18 |
| 2 Service dates | Built (car `7bbb16a`) | "Insurance renewed for one year" is asked back instead of noted: the word "year" counts as a date. "Done in October" is stored, and said back, as 1 October |
| 5 Cover on Home | Built (home `122aec6`), greeting by the hour in Lite too | Nothing |
| 6 Driving page | Built (settings `115dd00`) | Rows stay hidden until their feature is in, which is better than asked. The merge must keep media's two rows in `Built.DRIVING` |
| 8 Louder with speed | Built (media `37b19c8`) | Nothing in the criteria |
| 12 Music remembers | Built (media `37b19c8`) | Nothing |
| 13 Copy of everything | **Not accepted yet** (settings `115dd00`) | See the first fix below |
| 0, 3, 10, 11, 4 | In work | |
| 7, 9, 14 to 19 | Open | |

## Fixes before features

| Rank | What | What the owner would notice | Builder |
|---|---|---|---|
| 1 | Item 13: a copy takes the phone's connection and demo setting with it (`CopyMerge.settings`). A copy from Demo puts the unit on "Simulator" with demo data; one from Lite ends on "Simulator" too | The head unit stops reading the car and shows an invented drive, right after "Bring a copy in" | settings |
| 2 | Item 13: the copy's list of blocked apps replaces the unit's | A bank app blocked in the car is open to Meg again. The two lists must be joined | settings |
| 3 | Item 13: Home, Work and recent places come in only after a restart, and a route started before it writes the old recents back | "Take me home" says nothing is saved, just after the copy said it was | settings, maps |
| 4 | Voice 1, 2, 33: "no thanks", "airport, no wait, the station", "jaldi chalo" start a route, or replace the running one | She drives them somewhere they did not ask for | meg |
| 5 | Voice 7, 31, 39: "phone kaat do" rings someone; "I need to go home" does not go home | Wrong calls and dead ends in plain speech | meg |
| 6 | G-10: CRED, MobiKwik, Groww and others are not blocked, nor is any installed later | | core, in work |
| 7 | Voice 41, 42: "close this app" closes Hotstar, "chat band karo" closes ChatGPT | | meg |
| 8 | G-13: a drive nobody ends keeps the GPS on; offline it asked the free router 1,029 times | | maps, before 14 |
| 9 | Drive 10: two taps on "Save fill-up" log it twice | Mileage is wrong from the first tank | design, with item 11 |
| 10 | G-08: if the "Hey Meg" model will not install, it is downloaded again every minute | | speech, before 16 |

The guard's findings are in `findings/guard.md` on `claude/team-guard`, the drive's and the voice's likewise on their branches. A fix is done
when the finder's own test is green.

**Shown by a test, not only read** (22:42 UTC): fixes 1 and 2, three red tests of three on settings `115dd00`; the source is in
`findings/pm.md`, for settings to take over. Item 2's "for one year" was run on car `7bbb16a`: it is read as an unreadable date.

**For item 13 to be accepted:** the connection, the demo setting and the recording switch are never taken from a copy, in any direction;
blocked apps are joined; places work at once, without a restart; and a test brings a Demo copy and a Lite copy into a unit on its own adapter.

## Next picks

Chosen for what the owner notices on the first drive; none needs their decision.

| Pick | Builder | Min | Done when |
|---|---|---|---|
| 20. Ready to drive: one page that says what is allowed, what is missing and what that costs | settings | 75 | Microphone, precise location, contacts and calls, music access, over other apps, "Hey Meg" model, internet: each row reads the real state on return, one button fixes it, refused for good leads to the app's own page. Nothing pops up by itself |
| 21. Shortcuts that do something: Go home, Go to work, Call a contact | home | 60 | Chosen in Settings > Home; the route starts from the saved place, not saved opens the search; a call says why when it cannot; a deleted contact shows "Missing"; the contact stays on the unit |
| 22. The first drive adds up | core | 45 | With no rpm, stops cost no idling points and give no such tip; Lite's splash names no vehicle services; the demo history has no drive from later today |
| 23. Press play once, hear music | media | 45 | "Playing" only once sound is heard, within 5 s; else YouTube Music opens or she says nothing started. Never two players |

## Round 1

| # | Item | Builder | Min | Needs |
|---|---|---|---|---|
| 0 | She hears you right (the owner's wish) | speech | 90 + 90 | measure first |
| 1 | "Take me home" really goes home | maps | 60 | |
| 2 | Service dates that can be true | car | 60 | |
| 3 | Your speed on the map | maps | 30 | after 1 |
| 4 | "Say that again" | meg | 30 | |
| 5 | The real cover on Home | home | 30 | |
| 6 | A Driving page in Settings | settings | 30 | first to merge |
| 7 | Over your speed, and time for a break | car | 60 | 6, after 2 |
| 8 | The music gets louder with the road | media | 60 | 6 |
| 9 | "Remind me in 20 minutes" | meg | 90 | after 4 |
| 10 | It knows where you parked | core | 60 | |
| 11 | The week and the month in Trips | design | 60 | |
| 12 | Music that remembers, and a cover beside the map | media | 30 | |
| 13 | Take everything with you to the car | settings | 90 | after 1, 6 |
| 14 | Stops on our own map | maps | 90 | after 3 |
| 15 | The best brain for her, measured | meg | 60 | after 4 |
| 16 | "Hey Meg" heard the first time | speech | 60 | after 0 |
| 17 | The map without signal | maps | 60 | after 14 |
| 18 | Which lane to be in | maps | 30 | after 3 |
| 19 | Smoothness you can read on the phone | settings | 30 | after 13 |

**Order.** Item 0 is first; it has that number because 1 to 14 were already handed out. Seven more can start now without sharing files: 1 maps, 2 car, 4 meg, 5 home, 6 settings, 10 core, 11 design. Media starts with
12 and takes 8 once 6 is merged. Only item 6 edits `Settings.kt`; only meg edits `LocalGrammar`, `MegCommand` and `Planner`, so where
another item needs a phrase it lists it under "Meg's part".

**What the owner can try today.** The S24 has no adapter and Demo drives a simulator, so items 7, 8 and 10 show themselves in Lite. The
others work in both.

### 0. She hears you right (speech, 90 to measure, 90 to build)

- **Driver:** speaks as they would to a person, in English, Hindi or both at once, with the windows down and music on. The words appear
  while they talk, and they are the right words.
- **Why:** the owner, through the lead: "Stt model that we are using is not very good, are you sure its sota". It is not a chosen model:
  it is whatever recogniser the phone has, set to `en-IN`. Every other thing Meg does starts here.
- **A choice, not a switch-over:** the owner asked for better recognition, and has not agreed to their voice going to a speech company. So
  Settings > Meg > Hearing offers **Phone** (as today, the default) and **Best (online)**. Installing or updating never changes it.
- **Checked:** `SpeechInput.kt` is Android's `SpeechRecognizer` with no hints and one result. docs/VOICE.md 2.1 picked ElevenLabs Scribe
  v2 Realtime with Deepgram Nova-3 as the other candidate; 2.4 asks for a bake-off. Neither was done.

**Part A, measure.** Both vendors' current streaming models, over one set that stays in the repository as a test:
- At least 120 commands: English, Hindi and Hinglish in equal parts. 30 or more carry a contact, a song or artist, or a Bengaluru place.
  Each clean, with road noise and with music, at 10 dB and 5 dB.
- A command passes when `LocalGrammar` gives the intended command with the intended name, whatever script it was written in. Report
  that, the word error rate and the times, per language and per noise level, for each candidate.
- Say what the voices are. Made voices with mixed-in noise are not this driver in this car, and Android's recogniser cannot run in the
  container: "better than today" stays unproven until the owner reads the same 20 lines to both on the S24.

**Part B, build. Accept** (with Best chosen, except the first):
- **Phone is untouched:** on a new install, after an update and with a damaged setting it is Phone, and no audio goes to the speech company.
  A test proves that no request is made.
- **Right words:** the chosen one passes 95 % clean, 90 % at 10 dB and 80 % at 5 dB, and no language is more than 5 points under the
  average. Of the names, 85 % at 10 dB. If none gets there, report the figures; the bar is not lowered to fit.
- **Quick:** from the end of speech to the final text, median 1.0 s and 95th percentile 1.8 s, with audio fed at real speed. First live
  words within 1.0 s of the first word. A pause inside an unfinished sentence still does not cut the driver off.
- **No lost first word:** "Hey Meg volume up", in one breath, gives "volume up". The audio since the wake phrase is handed over.
- **No network:** with no connection at the start, or none open within 300 ms, today's recogniser listens, and no speech is lost to the
  wait. If it drops in mid-sentence, the audio kept in memory is sent once more, or decoded on the unit; only then does she ask again.
  Android 11 cannot take recorded audio into its own recogniser, so that one can only help from the start of a turn. One turn never
  runs a command twice.
- **Private:** audio leaves only between the wake phrase (or a tap) and the end of the sentence, never while she waits for her name.
  Beside Best, before it is tapped, Settings names the company it goes to and what is sent, in plain words. One tap goes back to Phone. Nothing is written
  to disk, and no log holds audio or words.
- **Hints:** her name, app names and places from a fixed list only. The driver's contacts are not sent (see "For the owner"); names are
  matched on the unit by `ContactMatch`, in Latin and Devanagari.
- **Cost:** shown in docs/VOICE.md with its sum, and the day's use is capped so that a stuck microphone cannot run up a bill.
- **Settings:** the field for the choice, Phone by default, is added with item 6.
- **Lite:** the same.

**Cost to expect:** 40 turns a day of 8 s each is 2.7 hours a month. At the vendors' own list prices on 22 Dec 2026, name hints included:

| Recogniser | Price | A month |
|---|---|---|
| ElevenLabs Scribe v2 Realtime | $0.27 an hour | about $0.70 |
| Deepgram Nova-3 multilingual | $0.0071 a minute (promotional; $0.0105 before) | about $1.15 to $1.70 |
| Deepgram Flux multilingual | $0.0091 a minute | about $1.45 |

Published Hinglish tests lean to ElevenLabs over Deepgram, but they disagree on others and some are run by vendors. Part A decides.
Sources: [ElevenLabs](https://elevenlabs.io/pricing/api), [Deepgram](https://deepgram.com/pricing).

### 1. "Take me home" really goes home (maps, 60)

- **Driver:** taps Home or Work at the top of the place search, or says "take me home", "ghar chalo", "navigate to work". The first
  time, the button reads "Set home" and offers the recent places and the search. A row's Home / Work buttons save it.
- **Why:** the daily drive, and today it can go wrong. The phrase becomes a navigation to the word "home"; on our own map that word
  goes to the place search, first within about 100 km and then anywhere, and the best match is driven to: any place with "Home" in its
  name can win.
- **Checked:** `LocalGrammar.goHome` gives `Navigate("home")`; `OpenMapsNavigator.navigate` passes it to `PlaceFinder.find` as it is.
  `NavStore` keeps the drive under way and five recents, nothing saved by name.
- **Accept:**
  - With Home saved, `navigate("home")` routes to its exact position and makes no search request. The same for "work" and "office".
  - With Home not saved, no search request and no route from our map. The trip goes to Google Maps, as a place not found does, and
    she says that home isn't saved here yet and where to save it.
  - "Home Centre" and "Work Cafe" are still searched as names.
  - Saved places survive a restart; a damaged line is dropped. Saving, replacing and removing each work by touch, targets 56 or more.
- **Meg's part:** one more `MapMiss` value with its English and Hinglish sentence.
- **Lite:** the same.

### 2. Service dates that can be true (car, 60)

- **Driver:** taps an item in Service and sets the month and day it was done, or, for insurance and PUC, the date it runs out. Says
  "insurance renewed last month" or "oil change done in October" and hears the date she noted.
- **Why:** on day one all six items read "Never recorded", and the only button records today. The owner's papers have other dates, so
  every reminder after that is wrong. A lapsed PUC or insurance is a fine.
- **Checked:** `ServicePanel` has only Done; `MegCar.markServiced` stores `now`; `ServicePhrases.parse` ignores any date said.
- **Accept:**
  - By touch: a past date in steps (day, month), never in the future; "Runs out on" for insurance and PUC. The row, the Home tile and
    "what's due?" all follow it.
  - "insurance renewed last month", "oil change done in October", "PUC 3 din pehle karwaya" store that date, not today, and her reply
    names it. A date she cannot read is asked for or left to the screen; it is never stored as today.
  - "Oil change done" with no date is still today. Records saved by the old version still load.
- **Meg's part:** an optional date on `MarkServiced`. Car writes the date phrases in `ServiceTalk.kt`.
- **Lite:** the same, on its Service screen.

### 3. Your speed on the map (maps, 30)

- **Driver:** sees the car's speed, large, at the bottom left of Maps & music while moving.
- **Why:** with the map open there is no speed anywhere on the screen, in either app. It is the one number every driver looks for.
- **Checked:** `SplitScreen.kt` and `SplitMapParts.kt` read `speedMps` only to stop typing.
- **Accept:** the adapter's speed, else the GPS's (`SpeedPick` has the rule), in the chosen unit; never the simulator's, which would be
  a false speed on a real map. A dash once the reading is older than 5 s, never the last value. Clear of the trip bar, the Google Maps button and the attribution in every state. Amber above
  the driver's own limit once item 7 is in. A new reading recomposes the number alone.
- **Lite:** the same, from the GPS.

### 4. "Say that again" (meg, 30)

- **Driver:** a truck passes while she talks. "Say that again", "what did you say", "phir se bolo": she says it again.
- **Why:** the most natural thing to say to a person in a noisy cabin.
- **Checked:** no phrase for it in the grammar; "dobara chalao" is the song's restart and must stay so.
- **Accept:** repeats her last spoken reply or alert word for word, offline, without running its command a second time. After an open
  question it asks the question again and still takes the answer. With nothing said yet she says so. "Dobara bajao" still restarts
  the song.
- **Lite:** the same.

### 5. The real cover on Home (home, 30)

- **Driver:** sees the album cover of the song on Home, as on the Media screen.
- **Why:** it is the largest thing on the first screen, and it is the same drawn placeholder for every song. Media asked for this.
- **Checked:** `PlayingCard` draws `AlbumArt`; `MediaState.art` is there, `NowPlaying` does not carry it.
- **Accept:** the cover sent with this track; the placeholder when there is none; never the last song's cover after a skip. The card
  does not redraw on a position tick. With nothing playing, the line names what this build can really play (now "Bluetooth, USB or
  radio", also in Lite).
- **Lite:** the same.

### 6. A Driving page in Settings (settings, 30)

- **Driver:** finds one page, "Driving", with four rows: Speed reminder (Off, 60, 80, 100, 120), Break reminder (Off, 2 h, 3 h),
  Louder with speed (Off, Low, High) and Start-up volume (Leave it, or a level).
- **Why:** items 7 and 8 need a place, and one builder adding all four fields keeps the others out of `Settings.kt`.
- **Accept:** the four fields survive a restart; a damaged value falls back to its default; defaults are Off, 2 h, Off, Leave it.
  Limits show round figures in mph. Every page still fits the list. The APK is not handed over with this page and without 7 and 8: a
  row that does nothing must not reach the owner.
- **Meg's part:** she changes these like every other setting, with the lead's work on settings by voice.
- **Lite:** the same page.

### 7. Over your speed, and time for a break (car, 60)

- **Driver:** above the chosen speed for 5 s, hears "You're over 100" once. After two hours at the wheel: "Two hours of driving. A chai
  stop would do you good." Then "find chai nearby" works as it does today.
- **Why:** the only speed mark today is a fixed 120 in the drive score, told after the drive. Useful care, from speed alone.
- **Checked:** `CarAlerts` has engine, battery, fuel, faults and service; nothing about speed or time driven.
- **Accept:**
  - Said once per episode; again only after 5 km/h under the limit and at least 5 minutes. Off by default. A single spike says nothing.
  - The break counts driving time; a stop of 10 minutes or more starts it again. Said once per 2 h.
  - Neither speaks during a turn, a call or a spoken direction within 10 s of the turn. "Car alerts" off silences both.
  - Pure rules with a clock given in. Never from the simulator.
- **Lite:** the same, from the GPS. A tunnel neither ends nor starts an episode.

### 8. The music gets louder with the road (media, 60)

- **Driver:** switches on "Louder with speed"; at 90 the music is a step or two louder, and at the light it is back.
- **Why:** the Sound screen has this switch today, and it changes nothing. It is a standard feature of real car stereos.
- **Checked:** `MockAudioSettings.setSpeedVolume` only stores the value; Lite has no Sound screen at all.
- **Accept:**
  - Low adds up to 2 steps of 15 above 50 km/h, High up to 4, scaled to the unit's range. It moves one step at a time.
  - A change by the driver or Meg becomes the new base at once. Back at a standstill the volume is exactly the base.
  - Mute stays mute. Nothing moves with no speed reading, from the simulator, during a call, or while she speaks.
  - Start-up volume is applied once per cold start, before the first sound from Cockpit, and only lowers.
  - The Sound screen's switch is this same setting, with no "Demo" mark on it.
- **Lite:** the same, from the GPS; its switch is on the Driving page.

### 9. "Remind me in 20 minutes" (meg, 90)

- **Driver:** "remind me in 20 minutes to call Rahul", "remind me at 6 to pick up the cake", "20 minute baad yaad dilana". Later:
  "what are my reminders?", "cancel the reminder". She says it at the time: "You asked me to remind you: call Rahul."
- **Why:** the first thing people ask an assistant while driving. She has to refuse today.
- **Checked:** `ActForms` tells the model "there are no timed reminders"; "remind me about X" only reads a note back.
- **Accept:**
  - Relative and clock times, in both languages. "At 6" means the next 6 o'clock, and her answer names the time she set.
  - Said through the same path as car alerts: never over a turn or a call; a notification when no screen hosts her.
  - Survives a restart. One that came due while Cockpit was off is said at the next start, with its time; after 12 h it is dropped
    from speech and stays in the list as missed.
  - No time said: she asks "When?" once. Reminders are listed and deleted on Meg's notes page.
- **Lite:** the same. With the app closed nothing can sound; she says it at the next start, and the notes page says so.

### 10. It knows where you parked (core, 60)

- **Driver:** never says a word on parking. Later: "where did I park?" and hears "You parked 40 minutes ago, 300 metres from here",
  with a "Walk there" button that opens Google Maps.
- **Why:** today it works only if the driver remembered to tell her. The position is already known when a trip ends.
- **Checked:** `Compound.recall` reads notes alone; `TripRecord` has no position.
- **Accept:**
  - Saved when a recorded trip ends, from a fix no older than 2 minutes; no fix, nothing saved, and she says she doesn't know. Hook on
    the saved trip, not inside `TripRecorder` (item 11 edits `Trips.kt`).
  - One position is kept, in the app's own files; the next trip replaces it. "Forget where I parked" deletes it.
  - A note about parking newer than the position is said first ("level 3"), then the distance.
  - Never from the simulator. The position leaves the unit only when the driver taps "Walk there".
- **Meg's part:** the reply when there is a position; "Walk there" is an answer she offers, not a window.
- **Lite:** the same, and better: its GPS runs for the whole trip.

### 11. The week and the month in Trips (design, 60)

- **Driver:** taps Week or a new Month tab and sees the total: distance, time at the wheel, number of drives, average score, fuel
  spend. All times follow the 12-hour clock when that is chosen.
- **Why:** the Week tab filters the list and adds nothing up. Trip and fuel times are 24-hour whatever Settings says; three teams noted it.
- **Checked:** `TripFilter` has All and Week with no totals; `TripFmt` calls `Fmt.clock` without the format.
- **Accept:** totals equal the sum of the listed trips; demo trips are marked. Fuel spend shows only with a priced fill in that
  period. Empty periods say so. The chosen clock shows in Trips, the fuel log and Home's Last trip tile. "7:05 PM" fits everywhere
  "19:05" did, on the 1280 x 800 canvas.
- **Lite:** the same.

### 12. Music that remembers, and a cover beside the map (media, 30)

- **Driver:** finds the last searches again after the car was switched off, sees the cover beside the map, and can drag its song bar.
- **Why:** the searches live in saved screen state, which an ignition cycle does not keep, and on the unit every drive starts with one.
  The music side of Maps & music has no cover, and its bar looks like a slider but does nothing.
- **Checked:** `SearchHistory` is `rememberSaveable` only; `SplitMusic.Track` has a `SegSlider` without a callback and no picture.
- **Accept:** five searches survive a new process, cleaned on reading; one long press or a cross removes one. The cover follows the
  track with item 5's rules. A drag sends one seek; a live stream takes none. Title, cover and buttons never overlap with a
  three-line title.
- **Lite:** the same.

### 13. Take everything with you to the car (settings, 90)

- **Driver:** Settings > About > "Save a copy" writes one file to a USB stick or Downloads. On the head unit, "Bring a copy in" shows
  what is inside ("84 trips, 12 fill-ups, 6 notes") and adds it.
- **Why:** the owner is filling the S24 now and will drive with the head unit. Demo, Lite and the full app each have their own data,
  and an uninstall loses all of it.
- **Checked:** `allowBackup` is false; the only export is trips as CSV, and nothing reads a file back.
- **Accept:**
  - Holds settings, saved and recent places, notes, Meg's navigations, reminders, fuel, service and real trips. No key, no demo record,
    no OBD address unless the receiving app has car data.
  - A round trip into an empty app gives equal data. Into a used one it adds without duplicates; the newer service record wins.
  - A cut, foreign, newer or 50 MB file changes nothing and says why. Lite's settings never switch car data on or off.
  - The save step says that the file is readable and holds places and notes. Nothing is sent anywhere by Cockpit.
- **Lite:** the same, in both directions.

### 14. Stops on our own map (maps, 90)

- **Driver:** on the way, "add a petrol pump": the route on our map goes through the nearest one ahead, and guiding never stops.
- **Why:** any stop today throws the whole trip to Google Maps, in the middle of the drive.
- **Checked:** `OpenMapsNavigator.navigate` returns false when there are stops; `OpenRoute.route` asks for two points.
- **Accept:**
  - Up to three stops, in the order said, in one route request. A kind of place picks the one that adds least distance, not one behind.
  - She names the stop and the added minutes once the new route is there. If it fails, the old route goes on and she says so.
  - Arriving at a stop says so and carries on to the destination. A reroute and a restart keep the stops left. A stop can be removed
    by touch.
  - Google Maps takes the trip only when our map had no route at all.
- **Meg's part:** the reply with the name and the minutes.
- **Lite:** the same.

### 15. The best brain for her, measured (meg, 60)

- **Driver:** gets the right action more often and no slower, from whichever model really is best this month.
- **Why:** the model was picked on our own 59 questions (55 to 56 right) and nothing newer has been tried against it since.
- **Checked:** `MegBrain.MODEL` is `tencent/hy4-flash`, for the chat and for screen control. `MegBenchTest` and `ScreenBenchTest` exist.
  OpenRouter, already connected, lists newer small models today: Claude Haiku 5.5, GPT-6 Luna, DeepSeek V4.1 Flash, Gemini 3.5 Flash-Lite.
- **Accept:** hy4-flash and at least four others through both benches, three runs each. Report right answers, false claims, median and
  90th percentile to the first sentence, and the cost of 40 turns a day. Switch only for at least 2 more right answers, no added false
  claim, and a median no more than 100 ms slower. Chat and screen control may get different models. If nothing beats it, say so and stay.
  Settings and docs name the company whose model it is, since the talk, and with screen control the screen, goes there.
- **Lite:** the same.

### 16. "Hey Meg" heard the first time (speech, 60)

- **Driver:** says it once, not twice.
- **Why:** 3 of 12 recorded calls were missed. Every other thing she does waits behind this one.
- **Checked:** docs/VOICE.md 3.2: 9 of 12 caught, on Vosk's small general model. `WakePhrase` lists 6 wrong wakes in 282 clips.
- **Accept:** sherpa-onnx keyword spotting (free phrases, no training) against Vosk on the same clips, plus at least 100 made calls with
  road noise and music. Switch only if it catches clearly more with no more wrong wakes per hour. Report processor load, memory and the
  size added to the APK, and check the licence of the model as well as of the code. "Hey girl" and the other choices go on working, or Vosk
  stays for them. Everything stays on the unit. If it does not win, the finding is the result.
- **Lite:** the same.

### 17. The map without signal (maps, 60)

- **Driver:** taps "Keep this area" once on Wi-Fi, and Bengaluru, or the ghat road on Sunday, draws without signal. A restart in a dead
  zone carries on with the route it had.
- **Why:** highways and basements have no signal. Today only roads already seen are kept, and after a restart the route itself is gone.
- **Checked:** `MapLibreSurface` has a 256 MB cache of what was drawn and no area download; `NavStore` keeps the destination, not the route.
- **Accept:** each download is started by the driver and stays within OpenFreeMap's rule (3,000 tiles, 50 MB); a larger area is refused
  with the size it can take. Shows progress, survives a lost connection, can be deleted, and lists its size. Day and night looks both
  work. A route younger than 2 hours guides again after a restart with no network; off the route she says a new one needs signal.
- **Lite:** the same.

### 18. Which lane to be in (maps, 30)

- **Driver:** sees small lane arrows under the turn, the right ones bright, where the map knows them.
- **Checked:** the router already sends lanes and `parseRoute` drops them. Two of our eight recorded Bengaluru routes have any, so it will
  show seldom.
- **Accept:** the lanes of the next turn, only within 1 km of it; nothing when there are none, never a guess. Up to six lanes fit the
  card. Tested on the two recorded routes.
- **Lite:** the same.

### 19. Smoothness you can read on the phone (settings, 30)

- **Driver:** opens Settings > About on the S24, later on the unit, and reads "Smooth: 99 of 100 frames under 8 ms".
- **Why:** the 10 ms target has never been measured on a real device. The meter exists, but only debug builds show it.
- **Checked:** `AboutPage` shows `DeveloperGroup` only when `BuildConfig.DEBUG`.
- **Accept:** in Demo and Lite: median and 99th percentile over the last minute of use, the slowest screen by name, and whether effects
  were reduced to keep up. No cost while the page is closed beyond the meter that runs today.
- **Lite:** the same.

## State of the art check

The owner: "I want every bit of application to be sota". Looked up on 22 Dec 2026 for an Android 11 head unit in India. "(search)" marks a
figure taken from a search summary, not read on the page itself. Nothing was measured for this table.

| Part | We use today | Best available now | The gap a driver feels | What closes it |
|---|---|---|---|---|
| Hearing | Android's own recogniser, `en-IN` | Streaming cloud models: [ElevenLabs Scribe](https://elevenlabs.io/pricing/api), [Deepgram](https://deepgram.com/pricing). No neutral Hinglish test covers them all (search) | Wrong words, above all names and Hinglish | **Now:** item 0. **Owner:** Sarvam needs an account |
| Wake phrase | Vosk small Indian English, two checks, on the unit | A detector trained for the phrase; [sherpa-onnx](https://k2-fsa.github.io/sherpa/onnx/kws/index.html) takes any phrase untrained | Saying it twice: 9 of 12 caught | **Now:** item 16. **Later:** train one on real recordings from this car |
| Chat model | `tencent/hy4-flash`, 55 to 56 of 59, median 0.9 s | Changes monthly; [voice rankings](https://www.regal.ai/listicles/best-llms-for-voice-ai-agents) disagree (search) | Unknown: nothing newer was tried | **Now:** item 15 |
| Her voice, delay | ElevenLabs v4 Turbo, first sound in 0.3 s, about 1.0 s for a chat answer | The same family; faster ones ([Flash v2.5](https://www.stork.ai/blog/text-to-speech-api-phone-calls-test-2026), search) act less | Small. Quality is at the top; the wait is mostly the chat | **Now:** items 0 and 15 shorten the wait. Keep the voice |
| Maps, routing | MapLibre, OpenFreeMap, OSRM's free server. No traffic, no lanes, no saved areas | Google Maps for Indian traffic; [Mapbox](https://www.mapbox.com/pricing): traffic, offline, 1,000 trips a month free | The biggest gap: arrival times ignore traffic, and there is no detour round a jam | **Now:** items 1, 3, 14, 17, 18, and Google Maps one tap away. **Owner:** traffic, question 4 |
| Music control | Any player's media session, YouTube Music search | Android Auto's browsing of each app's own library. Players [choose who may browse](https://developer.android.com/media/legacy/audio/mediabrowserservice) | Playlists not always listed | **Now:** items 5, 8, 12. **Later:** more players' libraries, where they allow it |
| Car data, warnings | Standard OBD, read only; heat, battery, fuel, faults | Maker-specific readings, as [OBD Fusion](https://apps.apple.com/my/app/id650684932) sells for Ford (search); tyre pressure | No tyre pressure, no doors until the Canbox is linked | **Now:** items 2, 7. **Owner:** adapter, Canbox link, tyre sensors |
| Home, gauges | Fixed frame, chosen tiles, six looks | Rival launchers offer free placement of widgets ([comparison](https://bestappsforandroid.com/best-car-launcher-apps-for-android/), search) | Tiles change, their places do not | **Now:** item 5. **Later:** resizing, if the owner misses it |
| Night look, motion | Sunset from the time zone, or the headlights through the Canbox | The car's own light signal, or a light sensor | Colours up to half an hour off; no change in a tunnel | **Now:** sunset from the real position (next in line). **Owner:** Canbox |
| Start-up, smoothness | Compiled ahead with [profiles](https://developer.android.com/topic/performance/baselineprofiles/overview), effects reduced under load | The same method | Unknown: never measured on a real device | **Now:** item 19. **Owner:** ten minutes with the unit |
| Screen control | Reads the screen's items, picture when needed; same model as the chat | Models trained for phones reach [87 % on AndroidWorld](https://benchlm.ai/benchmarks/androidworld), by their maker's own count (search) | Slow, sometimes gives up. Never run on the unit | **Now:** item 15 |
| Trips, fuel | Automatic trips, score, fuel log by voice | No neutral comparison found | No totals, no place names; a drive with Lite closed is missed | **Now:** items 7, 10, 11. **Next:** odometer in the form, trips with names |

**In short.** Her voice is at the top. Hearing, the wake phrase, the chat model and the offline map can move now. Traffic, tyre pressure
and the car's own signals cannot reach the state of the art without the owner.

## Next in line

Not specified yet; each was seen missing in the code. They move up as round 1 lands.

- **Odometer in the fuel form** (car, 30): voice takes it, the form does not. In Lite a drive with the app closed is not recorded, so
  without the odometer the mileage comes out too low.
- **"Set this as home"** (maps, 30): saves where the car stands; today Home is picked from a search or a recent place.
- **Trips with names** (core, 60): "Home to Work" from the saved places of item 1, matched on the unit.
- **Night colours at the real sunset** (home, 30): from the last known position; today the middle of India stands in for it.
- **"Text Mom when I'll be there"** (meg, 45): the arrival time in a message the driver sends with a tap; see the first question below.

## For the owner

Not to be built before an answer.

- **Make Best the default for hearing?** Better recognition means that what you say after "Hey Meg", and anything else heard in the car
  until you finish, goes to a speech company (ElevenLabs or Deepgram, whichever measures best), for about $1 to $2 a month. Until you say
  yes it is a choice in Settings, off. You can try it there first.
- **Your contacts' names as hints.** Hearing "Call Aarav" gets easier if the speech company is given your contacts' names. That sends
   names from your phone book off the unit, so it is not done. Item 0 reports the gain, measured with invented names. Yes or no?

1. **Arrival time to a contact.** May Meg put your arrival time, or your live position, into a message you send yourself? The time
   alone says less than the position.
2. **Weather on the clock and Home.** She already asks a weather service (Open-Meteo, no key) with the car's rough position when you
   talk to her. Showing the weather all the time means asking about every 30 minutes without you speaking. Is that all right?
3. **Reading messages aloud.** "Read my WhatsApp" as messages arrive needs access to private messages. Today she can only look at the
   screen when you ask.
4. **Live traffic and speed limits.** Both need a paid service or an account. Without one our map has neither, and item 7 uses the
   limit you choose. Mapbox gives one car traffic, turn guidance and offline maps within its free allowance (1,000 trips a month, then
   $0.08 each), but it needs your account, and your position and destinations go to Mapbox. This is the largest single step up we found.
   Do you want to open one?
5. **A recogniser from another company** (Sarvam is built for mixed Indian speech). It needs a new account and key. Only worth asking
   if item 0 misses its bar.
6. **Map search and routes for daily use.** They run on free public servers with no guarantee. A paid or own server would be steadier.
