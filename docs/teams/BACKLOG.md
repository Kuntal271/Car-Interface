# Backlog

Written by the product manager, read by everyone. For one driver: a 2015 EcoSport in Indian traffic, English, Hindi and Hinglish, a Samsung
S24 (demo build and Cockpit Lite) today, an Android 11 head unit later. Base of this page: `3ce4d46`, 23 December 2026. "Checked" means read in
that code, unless it says run. Minutes are for one builder, tests included. The full text of finished items is in this file's history (`git
show 3ce4d46:docs/teams/BACKLOG.md`).

Every item also keeps to these:
- Nothing it adds covers the screen or Meg. What it has to say goes through her voice, the notice band or a card in place.
- Phrases work in English and Hinglish, offline. A new phrase gets a `LocalGrammar` test and a line in `ActForms`.
- With no reading, no permission or no network the screen says so in words. It never shows an invented figure.
- What Cockpit says on its own waits for a near turn, a call and Meg (`TurnHold`, `TurnNear`).
- Nothing here has run on the head unit or with a real adapter.

## Open, in one list

| What | Who | State |
|---|---|---|
| 16 "Hey Meg" in a loud car: 9 of 30 made calls in loud noise | speech | Waits for the owner's recordings (question 1) |
| 31 The bumps you know · 33 Take another way · 35 "Stop" while she is talking · 36 When to leave · 38 How far this tank goes, in Lite | see "The round after this one" | Proposed |
| Places suggested from the recent ones while typing, offline | maps | Proposed by the PM's night verdict |
| The parked spot as a "P" on our map | maps | Proposed by the PM's night verdict |

The night of 24 December built 32, 34 and 37 from this page, the PM's five in [findings/night/pm-verdict.md](findings/night/pm-verdict.md), and most
of the night review in [findings/night](findings/night). The sections below are kept for their accept lines, built items included.

## This round

### 26. "Set this as home" (maps 30, meg's phrases 15)

- **Driver:** parked at the door, says "set this as home", "yeh mera ghar hai", "save this as work", or taps "Here" when setting Home or Work.
- **Accept:**
  - Saves the position of a fix no older than 10 s; with none, or only approximate location, she says why and saves nothing.
  - Home already saved: she asks before replacing it, and "no" changes nothing.
  - The next "take me home" goes to that point with no search request. "Set the destination to home" still navigates.
  - Nothing is sent: the place is called "Home", not looked up by its position.
- **Lite:** the same.

### 18. Which lane to be in (maps, 30)

- **Driver:** sees small lane arrows under the next turn, the right ones bright, where the map knows them.
- **Accept:** only the next turn's lanes, only within 1 km of it, nothing when the router sends none. Up to six lanes fit the card with two lines
  of text. Tested on the two of our eight recorded Bengaluru routes that have lanes, so expect to see it seldom.
- **Lite:** the same.

### 15. The best brain for her, measured (meg 60, lead's calls)

- **Driver:** gets the right action more often, no slower.
- **Accept:** `tencent/hy4-flash` and at least four others through `MegBenchTest` and `ScreenBenchTest`, three runs each. Right answers, false claims,
  median and 90th percentile to the first sentence, and the cost of 40 turns a day. Switch only for 2 more right answers, no added false claim and
  at most 100 ms more. If nothing wins, say so and stay. Settings names the company behind the model.
- **Lite:** the same.

### 29. New words offline (meg, 60)

- **Driver:** says it their own way with no signal, and she still does it.
- **Why:** on phrases she had never seen, 38 of 100 were understood on the unit, 9 wrong. The sets fixed since score over 90 and prove little.
- **Accept:** qa-voice writes and scores a fourth set before meg sees it. Report that first score as it is. Then fix by kind of word, not by line, and
  score a fifth unseen set: at least 55 of 100 right, at most 4 wrong, none of 50 traps taken.
- **Lite:** the same.

### 27. Trips with names (core, 60)

- **Driver:** reads "Home to Work, 48 min" in Trips instead of "Tue 09:05". Asks "how long does it take to work?" and gets their own usual time.
- **Accept:**
  - The start and end of a recorded trip are matched on the unit, within 200 m, to Home, Work or a place driven to. No request is made.
  - No match, no position or an old trip: the day and time, as now. Never a guess.
  - The usual time needs 3 trips between the same two places in the same hours; fewer, and she says she doesn't know yet.
  - Forgetting recent places removes their names from old trips too. Trips exported to a file carry no positions.
- **Lite:** the same. In the full app a trip has a position only when the GPS had one.

### 28. The odometer in the fuel form (car, 35)

- **Driver:** enters the odometer with the litres, and the mileage is right even when some drives were not recorded.
- **Accept:** optional: left empty, it saves as today. Starts from the last reading plus the recorded distance since; a dash with no earlier one. Lower
  than the last is refused in words. Two fills with odometers and no trips give the right km/L. Targets 56 or more, nothing overlaps.
- **Lite:** the same, and it matters most there.

### 19. Smoothness you can read on the phone (settings, 30)

- **Driver:** opens Settings > About on the S24 and reads "Smooth: 99 of 100 frames under 10 ms".
- **Accept:** in Demo and Lite, the last minute of use before the page was opened: median, 99th percentile, the slowest screen by name, and whether
  effects were reduced. "Not enough yet" under 300 frames. Nothing new runs while the page is closed.
- **Lite:** the same.

### 30. Which ears she has, and a quicker final text (speech, 60)

- **Driver:** sees in Settings whether she last heard online or with the phone, and why; and waits less before she acts.
- **Accept:** the Hearing row gives the last turn's ears and the reason for a fallback (no internet, refused key, today's limit). Final text after the
  last word on the recorded answers: median 1.2 s for sentences with a name (1.77 now), and none of the 32 sentences with a pause cut short.
- **Lite:** the same.

## The round after this one

Ranked by what the driver gets on the road. None needs an account, a key, a payment, a new permission or new data leaving the unit. One builder
each, so all eight can run at once; 32 and 33 both touch the map and merge in that order.

| # | Feature | Builder | Min |
|---|---|---|---|
| 31 | The bumps you know | car, dots by maps | 90 |
| 32 | A location someone sent you | settings | 60 |
| 33 | Take another way | maps | 30 trial + 60 |
| 34 | One good start | core | 60 |
| 35 | "Stop" while she is talking | speech | 90 |
| 36 | When to leave | meg | 75 |
| 37 | The music carries on | media | 60 |
| 38 | How far this tank goes, in Lite | home | 60 |

### 31. The bumps you know (car 60, maps 30)

- **Driver:** says "speed breaker here", "yahan gaddha hai", or taps a button on the map. Next time, 150 m before it: "Speed breaker ahead."
- **Why:** unmarked speed breakers and potholes on the daily route, at night, damage tyres and wheels here. No free map knows them well, and the driver
  passes the same ones every day.
- **Accept:**
  - Marks the fix nearest to the moment she was called, not to the end of the sentence, with the direction of travel. No fresh fix, no mark, and
    she says so.
  - Warned once per pass, only when driving the same way (within 45 degrees), about 6 s ahead at the present speed, never from a parallel road
    more than 25 m away. A second mark within 40 m updates the first.
  - Two marks close together give one line. It is a short line, and waits for a spoken turn rather than talking over it.
  - "It's gone" within 30 s of a warning removes it; all are listed and can be cleared in Settings > Maps. Kept on the unit, in the copy.
  - Works with no route and no network. Small dots on the map.
- **Lite:** the same.

### 32. A location someone sent you (settings, 60)

- **Driver:** taps the location a friend sent in WhatsApp, picks Cockpit, and is asked "Drive here?" with the route on our map.
- **Why:** in India directions arrive as a pin, not as an address. Today such a pin can only go to Google Maps.
- **Checked:** the manifest has no `geo:` handler; `onNewIntent` looks only for the HOME key.
- **Accept:**
  - `geo:12.97,77.59`, `geo:0,0?q=12.97,77.59(Label)`, and Google Maps links that carry coordinates in them open the ask card with the label.
  - A tap on Drive starts the route; while guiding, it offers "Go there" or "Add as a stop". Nothing starts by itself.
  - A short link (maps.app.goo.gl) says it can only be opened in Google Maps, and does that. We ask no new server.
  - Hostile input (no numbers, 10 MB, off the earth, markup in the label) does nothing or says why, and never crashes.
  - Cockpit never becomes the only choice: Android's own chooser decides.
- **Not known:** what WhatsApp really sends on a tap. First step: read it on the S24. If it is no `geo:` address or link with coordinates, stop.
- **Lite:** the same. On the head unit it helps only when the message is on the unit.

### 33. Take another way (maps, 30 for the trial, then 60)

- **Driver:** sees a jam ahead and says "take another way", "doosra raasta lo", or taps it on the map. She says "Another way, 6 minutes longer. Shall
  I?"
- **Why:** the driver sees the jam before our map ever will.
- **Checked:** no alternative routes anywhere in the code. Tried today against the live router: it offers a second route on 1 of 3 Bengaluru trips.
  Forcing a detour past the next 1.5 km got clear of that road on 1 of 3, for 6 minutes more; on the others most of the same road stayed in.
- **Trial first:** 10 recorded trips, at most 4 requests each. Build it only if at least 6 of 10 get a route that shares under 30 % of the next 2 km
  and costs under 15 minutes. If not, report the figures and drop it; Google's traffic view stays the answer.
- **Accept:** the guided route stays until the driver says yes. "No other good way" when there is none. The extra time is the router's, never called
  a saving or a jam avoided. Stops stay in. A reroute later does not pull the car back onto the road just left.
- **Lite:** the same.

### 34. One good start (core, 60)

- **Driver:** starts the car and hears one thing, not several: "Good morning. Heading to Work? It usually takes you 48 minutes at this hour. And the
  PUC runs out on Friday."
- **Why:** service reminders, missed reminders and the usual trip each speak by themselves within the first half minute, each opening her panel.
- **Checked:** `CarWatch` runs `alerts`, `routines` and `reminders` apart, 8 and 17 seconds after start; `MegReminders` has its own look.
- **Accept:**
  - One turn, at most three parts and 25 words of facts, in this order: something wrong with the car, missed reminders, the trip, the paper that
    runs out. The question comes last, and "yes" starts the route.
  - Nothing to say: she says nothing. Once per start of the unit, not after a short stop at a petrol pump.
  - A safety alert is never held back for it. "Usual trips" or "Car alerts" off leaves that part out.
  - The time is from item 27 or left out. In the language the driver last used.
- **Lite:** the same, without the car's part.

### 35. "Stop" while she is talking (speech, 90)

- **Driver:** says "Meg, stop", "bas" or "ruko" while she talks, and she stops. "Hey Meg" over her voice also works.
- **Why:** anyone would do it with a person. Today only a tap or the steering key can cut in.
- **Checked:** `MegController` pauses the wake word while she speaks, so that her own voice cannot wake her.
- **Accept:**
  - Measured with recordings of her own voice mixed in at three levels: she never stops or wakes herself in 30 minutes of her own talk; "Meg, stop"
    is caught in 24 of 30 with music off. Silent within 0.5 s.
  - Heard on the unit only: no sound goes out until "Hey Meg" is confirmed.
  - If the microphone cannot be shared with her voice on a device, it falls back to today's way and nothing else changes.
  - Below the bar, ship nothing and report the figures.
- **Not known:** echo in a real cabin. The S24 and the head unit will differ.
- **Lite:** the same.

### 36. When to leave (meg, 75)

- **Driver:** "When should I leave to reach the airport by 6?" "Leave by 4:35. Shall I remind you?" At 4:35 she does, and offers the route.
- **Why:** the question behind every trip in Bengaluru, and Cockpit already has the parts: the route, the driver's own times, reminders.
- **Checked:** no such phrase in the grammar; `ArrivalTime`, `DriveTimes` and `ReminderBook` exist.
- **Accept:**
  - The router's time stretched by the driver's own drives for the hour of leaving, plus 10 minutes, rounded down to 5. She says where it comes from:
    "from your drives" or "without traffic, so leave a margin".
  - Too late already: she says so and offers to start now. "By 6" is the next 6 o'clock; the time is repeated back.
  - Yes sets one reminder that offers the route. A new answer for the same place replaces it. One route request, only when asked.
  - No network and never driven there: she says she can't tell.
- **Lite:** the same.

### 37. The music carries on (media, 60)

- **Driver:** starts the car and the song that was playing when it was switched off goes on, at the start-up volume.
- **Why:** every car stereo since the cassette does this. With Cockpit each drive begins in silence and a tap.
- **Checked:** nothing remembers that music was playing; `PlayWatch` and the start-up volume exist.
- **Accept:**
  - Only if music was playing in the last 2 minutes before the unit went off, and less than 24 hours ago. Paused by the driver stays paused.
  - Waits for the start-up volume and until she has finished item 34's line. Uses the same check for real sound as "press play once"; after one failed
    try it stays quiet and says nothing.
  - Never over a call, another app's sound, or the radio. Only on a cold start, never on coming back to the app.
  - On the phone builds it stays off, since a phone is not switched off with the car. "Don't start music by yourself" turns it off for good.
- **Lite:** head-unit build only.

### 38. How far this tank goes, in Lite (home, 60)

- **Driver:** sees "310 km on this tank, about 90 left" on Home, and hears once at about 50 left: "You usually fill up around now."
- **Why:** Lite has no fuel gauge, so it says nothing about fuel at all. The log and the kilometres are already there.
- **Checked:** `FuelStats` has `kmSinceLast` and `kmPerL`; the tile shows only the mileage.
- **Accept:**
  - What is left comes from the litres of the last fill and the driver's own mileage, and only after three fills. Before that, the distance alone.
  - Marked "about, from your fill-ups"; never a percentage or a gauge. Not shown when the last fill was a small one (under half the usual litres).
  - The odometer of item 28 corrects the distance. Said once per tank, not near a turn, and follows "Car alerts".
  - In the full app the car's own reading wins, and this is not shown.
- **Lite:** made for it.

### What I would remove

**Done, 25 December 2026 (the owner said yes). The invented stand-in screens in the demo:** the radio, the phone and the projection screen, and the pretend equaliser, balance, fader and subwoofer. They
show made-up stations, calls and links, and move sliders that change no sound. That was useful before there was a real app. Now the owner tests
real features next to fakes on the S24 and has to know which is which. Keep the engine sound, the volume and "Louder with speed", which are real. It takes
about 45 minutes (design), and `ScreenGate`-style tests should prove that no way leads to a removed screen. With item 34, the separate start-up
announcements go too.

**Next in line,** not in the eight: a turn told by what stands there ("after the petrol pump"), which needs a trial of what the map's tiles hold; what a
drive cost, from the driver's own rupees per kilometre; directions spoken in Hindi.

## For the owner

Each can be answered with yes or no. None is built before the answer.

1. **"Hey Meg" in your voice.** Will you record yourself saying it 20 times in the car, kept on your phone? She misses most calls in loud noise, and
   only made-up voices were tested.
2. **Who is calling.** May Cockpit read your phone's call notification, so that Meg can say who it is and you can say "pick up" or "cut it"? Today it
   promises to read only Google Maps' card.
3. **"Tell Mom when I'll be there."** May Meg put your arrival time into a text message that you send yourself with one tap?
4. **Rain ahead.** May Cockpit ask the weather service with your rough position every 30 minutes while it is on screen, without you speaking? Today it
   asks only when you talk to her.
5. **Messages read aloud.** May Meg read you new WhatsApp messages when you say so? She would need access to your message notifications, and the text goes
   to the voice company.
6. **One "Hey Meg", several wishes.** May she keep listening for 5 seconds after each command? What is said then, passengers included, would go to the
   speech company.
7. **Live jams on our own map.** Shall we ask TomTom for a written agreement and a price? None of the five providers we read allows it on an ordinary
   plan.
8. **Steadier maps.** Shall we get a price for our own route and search server? Both run on free public servers that may refuse us any day.

Answered: the online recogniser is the default (yes, 23 December). Contacts' names as hints: closed, they added nothing when measured.

## State of the art check

First made on 22 December with sources, which are in this file's history; updated here from what was built and measured since.

| Part | We use today | Gap a driver feels | What closes it |
|---|---|---|---|
| Hearing | Microsoft MAI Transcribe through OpenRouter, the phone's own without internet | A wait of about 1.8 s after a sentence with a name | 30 |
| Wake phrase | Vosk with a contest against common words, on the unit | Loud car: 9 of 30 made calls | Question 1, then a model trained for it |
| Chat model | `tencent/hy4-flash` | None found: best or level with seven newer ones on 23 Dec (docs/VOICE.md) | Measure again in some months |
| Her voice | Gemini's Leda through OpenRouter | She cannot be interrupted by voice | 35 |
| Maps, routing | MapLibre, OSRM; stops, kept areas, times from own drives | No jams on our map, no other way round one | 33, question 7 |
| Music | Any player's session, search, thumbs, louder with speed | None at the start with "Carry on with the music" on | Done |
| Car data | Standard OBD, read only | No tyre pressure or doors; nothing on fuel in Lite | 38; adapter and Canbox |
| Home, gauges | Chosen tiles and shortcuts, six looks | Tiles change, their places do not | Later, if the owner misses it |
| Night look | The real sunset, or the headlights through the Canbox | No change in a tunnel | Canbox |
| Smoothness | Compiled ahead, effects reduced under load | Unknown: never measured on a device | 19, G-15 |
| Screen control | Reads the screen's items; the chat's model | Slow, sometimes gives up | 15 |
| Trips, fuel | Automatic trips, totals, score, fuel log | Times instead of names; mileage off when a drive is missed | 27, 28 |

## Done, by number

The code and the tests name items by these numbers.

0 online hearing · 1 Home and Work · 2 service dates · 3 speed on the map · 4 say that again · 5 cover on Home · 6 Driving page · 7 speed and break
reminders · 8 louder with speed · 9 timed reminders · 10 where you parked · 11 week and month in Trips · 12 music that remembers · 13 a copy of
everything · 14 stops on our own map · 17 kept map areas, and the route over a restart · 20 Ready to drive · 21 shortcuts that do something · 22 the
first drive adds up · 23 press play once · 25 Google's traffic view, and arrival times from the driver's own drives · 15 her brain, measured · 18 lanes · 19 smoothness on the phone · 26 "set this as
home" · 27 trips with names · 28 the odometer in the fuel form · 29 new words offline · 30 which ears she has · 32 a location someone sent · 34 one
good start · 37 the music carries on (off until switched on). There is no 24.
